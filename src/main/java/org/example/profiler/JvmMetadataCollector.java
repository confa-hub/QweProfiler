package org.example.profiler;

import javax.management.MBeanServerConnection;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.RuntimeMXBean;
import java.util.List;

public class JvmMetadataCollector {

    private final MBeanServerConnection mbean;

    public JvmMetadataCollector(MBeanServerConnection mbean) {
        this.mbean = mbean;
    }

    public MemoryUsage getHeapUsage() throws Exception {
        MemoryMXBean mem = java.lang.management.ManagementFactory.newPlatformMXBeanProxy(
                mbean, java.lang.management.ManagementFactory.MEMORY_MXBEAN_NAME, MemoryMXBean.class
        );
        return mem.getHeapMemoryUsage();
    }

    public MemoryUsage getNonHeapUsage() throws Exception {
        MemoryMXBean mem = java.lang.management.ManagementFactory.newPlatformMXBeanProxy(
                mbean, java.lang.management.ManagementFactory.MEMORY_MXBEAN_NAME, MemoryMXBean.class
        );
        return mem.getNonHeapMemoryUsage();
    }

    public int getThreadCount() throws Exception {
        ThreadMXBean threads = java.lang.management.ManagementFactory.newPlatformMXBeanProxy(
                mbean, java.lang.management.ManagementFactory.THREAD_MXBEAN_NAME, ThreadMXBean.class
        );
        return threads.getThreadCount();
    }

    public List<GarbageCollectorMXBean> getGCs() throws Exception {
        return java.lang.management.ManagementFactory.getPlatformMXBeans(GarbageCollectorMXBean.class);
    }

    public long getUptime() throws Exception {
        RuntimeMXBean runtime = java.lang.management.ManagementFactory.newPlatformMXBeanProxy(
                mbean, java.lang.management.ManagementFactory.RUNTIME_MXBEAN_NAME, RuntimeMXBean.class
        );
        return runtime.getUptime();
    }
}
