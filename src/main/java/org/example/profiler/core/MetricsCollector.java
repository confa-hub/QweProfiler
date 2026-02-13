package org.example.profiler.core;

import com.sun.management.OperatingSystemMXBean;
import org.example.profiler.model.GcStats;
import org.example.profiler.model.JvmSnapshot;
import org.example.profiler.model.ThreadMetric;

import javax.management.MBeanServerConnection;
import java.io.IOException;
import java.lang.management.*;
import java.util.*;
import java.util.stream.Collectors;

public class MetricsCollector {

    private final MemoryMXBean memory;
    private final ThreadMXBean threads;
    private final RuntimeMXBean runtime;
    private final OperatingSystemMXBean os;
    private final List<GarbageCollectorMXBean> gcs;
    // 1. Добавляем поле
    private final ClassLoadingMXBean classLoading;

    private Map<Long, Long> prevThreadCpuTimes = new HashMap<>();
    private long prevTimestampNs = 0;

    public MetricsCollector(MBeanServerConnection connection) throws IOException {
        this.memory = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.MEMORY_MXBEAN_NAME, MemoryMXBean.class);
        this.threads = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.THREAD_MXBEAN_NAME, ThreadMXBean.class);
        this.runtime = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.RUNTIME_MXBEAN_NAME, RuntimeMXBean.class);
        this.os = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.OPERATING_SYSTEM_MXBEAN_NAME, OperatingSystemMXBean.class);
        this.gcs = ManagementFactory.getPlatformMXBeans(connection, GarbageCollectorMXBean.class);

        // 2. Инициализируем бин загрузки классов
        this.classLoading = ManagementFactory.newPlatformMXBeanProxy(
                connection, ManagementFactory.CLASS_LOADING_MXBEAN_NAME, ClassLoadingMXBean.class);

        if (threads.isThreadCpuTimeSupported() && !threads.isThreadCpuTimeEnabled()) {
            threads.setThreadCpuTimeEnabled(true);
        }
    }

    // 3. Добавляем геттер, который ты вызываешь в GraphsScreen
    public int getLoadedClassCount() {
        return classLoading.getLoadedClassCount();
    }

    public JvmSnapshot capture() {
        Map<String, GcStats> gcMap = new HashMap<>();
        for (GarbageCollectorMXBean gc : gcs) {
            gcMap.put(gc.getName(), new GcStats(gc.getCollectionCount(), gc.getCollectionTime()));
        }

        double cpuLoad = os.getProcessCpuLoad();
        if (cpuLoad < 0) cpuLoad = 0.0;

        List<ThreadMetric> threadMetrics = calculateThreadMetrics();

        return new JvmSnapshot(
                runtime.getUptime(),
                runtime.getVmName(),
                runtime.getVmVersion(),
                memory.getHeapMemoryUsage(),
                memory.getNonHeapMemoryUsage(),
                threads.getThreadCount(),
                threads.getDaemonThreadCount(),
                cpuLoad,
                gcMap,
                threadMetrics
        );
    }

    private List<ThreadMetric> calculateThreadMetrics() {
        long currentTimestampNs = System.nanoTime();
        long[] ids = threads.getAllThreadIds();

        ThreadInfo[] threadInfos = threads.getThreadInfo(ids);
        long[] currentCpuTimes = new long[ids.length];

        for (int i = 0; i < ids.length; i++) {
            currentCpuTimes[i] = threads.getThreadCpuTime(ids[i]);
        }

        if (prevTimestampNs == 0) {
            saveState(ids, currentCpuTimes, currentTimestampNs);
            return Collections.emptyList();
        }

        long timeDeltaNs = currentTimestampNs - prevTimestampNs;
        List<ThreadMetric> metrics = new ArrayList<>();

        for (int i = 0; i < ids.length; i++) {
            long id = ids[i];
            long currentCpu = currentCpuTimes[i];
            ThreadInfo info = threadInfos[i];

            if (info == null || currentCpu == -1) continue;

            long prevCpu = prevThreadCpuTimes.getOrDefault(id, 0L);

            if (!prevThreadCpuTimes.containsKey(id)) {
                prevCpu = currentCpu;
            }

            long cpuDeltaNs = currentCpu - prevCpu;
            if (cpuDeltaNs < 0) cpuDeltaNs = 0;

            double load = (double) cpuDeltaNs / timeDeltaNs * 100.0;

            metrics.add(new ThreadMetric(
                    id,
                    info.getThreadName(),
                    info.getThreadState(),
                    currentCpu,
                    load
            ));
        }

        metrics.sort((a, b) -> Double.compare(b.cpuLoadPercent(), a.cpuLoadPercent()));

        saveState(ids, currentCpuTimes, currentTimestampNs);

        return metrics.stream().limit(20).collect(Collectors.toList());
    }

    private void saveState(long[] ids, long[] cpuTimes, long timestamp) {
        prevThreadCpuTimes.clear();
        for (int i = 0; i < ids.length; i++) {
            prevThreadCpuTimes.put(ids[i], cpuTimes[i]);
        }
        prevTimestampNs = timestamp;
    }
}