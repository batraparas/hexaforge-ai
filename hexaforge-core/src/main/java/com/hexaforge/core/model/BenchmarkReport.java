package com.hexaforge.core.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * End-to-end benchmark comparison report across baseline and refactored scenarios.
 */
public record BenchmarkReport(
    String target,
    Instant generatedAt,
    String activeProvider,
    String privacyMode,
    ParityStatus parityStatus,
    List<BenchmarkScenarioResult> scenarios,
    double dbImprovementPct,
    double cacheImprovementPct
) {
    public BenchmarkReport {
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(generatedAt, "generatedAt must not be null");
        Objects.requireNonNull(activeProvider, "activeProvider must not be null");
        Objects.requireNonNull(privacyMode, "privacyMode must not be null");
        Objects.requireNonNull(parityStatus, "parityStatus must not be null");
        scenarios = scenarios == null ? List.of() : List.copyOf(scenarios);
    }
}
