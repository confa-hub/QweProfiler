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

    // Состояние для расчета дельты CPU
    private Map<Long, Long> prevThreadCpuTimes = new HashMap<>();
    private long prevTimestampNs = 0;

    public MetricsCollector(MBeanServerConnection connection) throws IOException {
        this.memory = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.MEMORY_MXBEAN_NAME, MemoryMXBean.class);
        this.threads = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.THREAD_MXBEAN_NAME, ThreadMXBean.class);
        this.runtime = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.RUNTIME_MXBEAN_NAME, RuntimeMXBean.class);
        this.os = ManagementFactory.newPlatformMXBeanProxy(connection, ManagementFactory.OPERATING_SYSTEM_MXBEAN_NAME, OperatingSystemMXBean.class);
        this.gcs = ManagementFactory.getPlatformMXBeans(connection, GarbageCollectorMXBean.class);

        // Включаем мониторинг времени CPU, если он выключен
        if (threads.isThreadCpuTimeSupported() && !threads.isThreadCpuTimeEnabled()) {
            threads.setThreadCpuTimeEnabled(true);
        }
    }

    public JvmSnapshot capture() {
        // 1. Базовые метрики (как раньше)
        Map<String, GcStats> gcMap = new HashMap<>();
        for (GarbageCollectorMXBean gc : gcs) {
            gcMap.put(gc.getName(), new GcStats(gc.getCollectionCount(), gc.getCollectionTime()));
        }

        double cpuLoad = os.getProcessCpuLoad();
        if (cpuLoad < 0) cpuLoad = 0.0;

        // 2. Расчет Top Threads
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
                threadMetrics // Передаем список
        );
    }

    private List<ThreadMetric> calculateThreadMetrics() {
        long currentTimestampNs = System.nanoTime();
        long[] ids = threads.getAllThreadIds();

        // Получаем информацию о потоках (Имя, Статус) и их CPU время
        ThreadInfo[] threadInfos = threads.getThreadInfo(ids);
        long[] currentCpuTimes = new long[ids.length];

        // Запрашиваем время CPU для каждого ID
        for (int i = 0; i < ids.length; i++) {
            currentCpuTimes[i] = threads.getThreadCpuTime(ids[i]);
        }

        // Если это первый запуск, мы не можем посчитать дельту, просто сохраняем состояние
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

            if (info == null || currentCpu == -1) continue; // Поток мог умереть

            // Берем предыдущее значение
            long prevCpu = prevThreadCpuTimes.getOrDefault(id, 0L);

            // Если поток новый, prevCpu будет 0, дельта будет огромной.
            // Игнорируем скачок для новых потоков, считаем загрузку 0 в первый такт.
            if (!prevThreadCpuTimes.containsKey(id)) {
                prevCpu = currentCpu;
            }

            long cpuDeltaNs = currentCpu - prevCpu;
            if (cpuDeltaNs < 0) cpuDeltaNs = 0; // На всякий случай

            // Формула: (CPU_Delta / Time_Delta) * 100
            double load = (double) cpuDeltaNs / timeDeltaNs * 100.0;

            // Корректировка: иногда из-за многоядерности или точности таймера может быть > 100% на одном ядре
            // Но мы оставим как есть, это честно.

            metrics.add(new ThreadMetric(
                    id,
                    info.getThreadName(),
                    info.getThreadState(),
                    currentCpu,
                    load
            ));
        }

        // Сортируем: сверху самые нагруженные
        metrics.sort((a, b) -> Double.compare(b.cpuLoadPercent(), a.cpuLoadPercent()));

        // Сохраняем состояние для следующего такта
        saveState(ids, currentCpuTimes, currentTimestampNs);

        // Возвращаем Топ-20, чтобы не забивать память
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