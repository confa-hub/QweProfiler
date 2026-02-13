package org.example.profiler.model;


public class GcStats {
    private final long collections;
    private final long totalTimeMillis;

    public GcStats(long collections, long totalTimeMillis) {
        this.collections = collections;
        this.totalTimeMillis = totalTimeMillis;
    }

    public long getCollections() {
        return collections;
    }

    public long getTotalTimeMillis() {
        return totalTimeMillis;
    }
}
