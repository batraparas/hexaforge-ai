package com.hexaforge.core.model;

import java.util.Objects;

/**
 * Measured latency, throughput, database query, and cache metrics for a single benchmark scenario.
 */
public record BenchmarkScenarioResult(
    String scenario,
    int requests,
    double p50Ms,
    double p95Ms,
    double p99Ms,
    double avgMs,
    double rps,
    int dbQueryCount,
    double cacheHitRatio
) {
    public BenchmarkScenarioResult {
        Objects.requireNonNull(scenario, "scenario must not be null");
    }
}
