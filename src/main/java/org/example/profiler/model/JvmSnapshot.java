package org.example.profiler.model;

import java.lang.management.MemoryUsage;
import java.util.List;
import java.util.Map;

public record JvmSnapshot(
        long uptimeMillis,
        String vmName,
        String vmVersion,
        MemoryUsage heap,
        MemoryUsage nonHeap,
        int threadCount,
        int daemonThreadCount,
        double processCpuLoad,
        Map<String, GcStats> gcStats,
        List<ThreadMetric> topThreads // <--- Новое поле
) {}