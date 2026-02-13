package org.example.profiler.model;

public record ThreadMetric(
        long id,
        String name,
        Thread.State state,
        long cpuTimeTotalNs, // общее время (для справки)
        double cpuLoadPercent // посчитанная нагрузка (0.0 - 100.0)
) {}
