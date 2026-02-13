//package org.example.profiler.jmx;
//
//import com.sun.management.OperatingSystemMXBean;
//import org.example.profiler.model.GcStats;
//import org.example.profiler.model.JvmSnapshot;
//
//import java.lang.management.GarbageCollectorMXBean;
//import java.lang.management.MemoryMXBean;
//import java.lang.management.RuntimeMXBean;
//import java.lang.management.ThreadMXBean;
//import java.util.HashMap;
//import java.util.List;
//import java.util.Map;
//
//public class JvmMetricsCollector {
//
//    private final MemoryMXBean memory;
//    private final ThreadMXBean threads;
//    private final RuntimeMXBean runtime;
//    private final OperatingSystemMXBean os;
//    private final List<GarbageCollectorMXBean> gcs;
//
//   public JvmMetricsCollector(
//            MemoryMXBean memory,
//            ThreadMXBean threads,
//            RuntimeMXBean runtime,
//            OperatingSystemMXBean os,
//            List<GarbageCollectorMXBean> gcs
//    ) {
//        this.memory = memory;
//        this.threads = threads;
//        this.runtime = runtime;
//        this.os = os;
//        this.gcs = gcs;
//    }
//
//    public JvmSnapshot snapshot() {
//        Map<String, GcStats> gcMap = new HashMap<>();
//
//        for (GarbageCollectorMXBean gc : gcs) {
//            gcMap.put(
//                    gc.getName(),
//                    new GcStats(
//                            gc.getCollectionCount(),
//                            gc.getCollectionTime()
//                    )
//            );
//        }
//
//        double cpu = os.getProcessCpuLoad();
//        if (cpu < 0) cpu = 0.0;
//
//        return new JvmSnapshot(
//                runtime.getUptime(),
//                runtime.getVmName(),
//                runtime.getVmVersion(),
//                memory.getHeapMemoryUsage(),
//                memory.getNonHeapMemoryUsage(),
//                threads.getThreadCount(),
//                threads.getDaemonThreadCount(),
//                cpu,
//                gcMap
//        );
//    }
//}
//
