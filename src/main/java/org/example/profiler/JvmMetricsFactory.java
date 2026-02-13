//package org.example.profiler;
//
//import java.lang.management.GarbageCollectorMXBean;
//import com.sun.management.OperatingSystemMXBean;
//import java.lang.management.ThreadMXBean;
//
//
//
//import javax.management.MBeanServerConnection;
//import javax.management.remote.JMXConnector;
//import java.io.IOException;
//import java.lang.management.ManagementFactory;
//import java.lang.management.MemoryMXBean;
//import java.lang.management.RuntimeMXBean;
//import java.util.List;
//
//public class JvmMetricsFactory {
//    public static JvmMetricsCollector create(JMXConnector connector) throws IOException {
//        MBeanServerConnection mbsc = connector.getMBeanServerConnection();
//
//        MemoryMXBean memory =
//                ManagementFactory.newPlatformMXBeanProxy(
//                        mbsc,
//                        ManagementFactory.MEMORY_MXBEAN_NAME,
//                        MemoryMXBean.class
//                );
//
//        ThreadMXBean threads =
//                ManagementFactory.newPlatformMXBeanProxy(
//                        mbsc,
//                        ManagementFactory.THREAD_MXBEAN_NAME,
//                        ThreadMXBean.class
//                );
//
//        RuntimeMXBean runtime =
//                ManagementFactory.newPlatformMXBeanProxy(
//                        mbsc,
//                        ManagementFactory.RUNTIME_MXBEAN_NAME,
//                        RuntimeMXBean.class
//                );
//
//        OperatingSystemMXBean os =
//                ManagementFactory.newPlatformMXBeanProxy(
//                        mbsc,
//                        ManagementFactory.OPERATING_SYSTEM_MXBEAN_NAME,
//                        OperatingSystemMXBean.class
//                );
//
//        List<GarbageCollectorMXBean> gcs =
//                ManagementFactory.getPlatformMXBeans(
//                        mbsc,
//                        GarbageCollectorMXBean.class
//                );
//
//        JvmMetricsCollector collector =
//                new JvmMetricsCollector(memory, threads, runtime, os, gcs);
//        return collector;
//    }
//}