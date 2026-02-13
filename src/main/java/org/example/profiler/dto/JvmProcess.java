package org.example.profiler.dto;

public record JvmProcess(
        String pid,
        String displayName
) {}
