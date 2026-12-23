package com.hexaforge.core.service;

import com.hexaforge.core.model.BenchmarkReport;
import com.hexaforge.core.model.BenchmarkScenarioResult;
import com.hexaforge.core.model.ParityStatus;
import com.hexaforge.core.model.PrivacyMode;
import com.hexaforge.core.port.in.BenchUseCase;
import com.hexaforge.core.port.out.LoadRunnerPort;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Use-case service that executes benchmark scenarios and computes relative latency improvements.
 */
public final class BenchmarkService implements BenchUseCase {

    private final LoadRunnerPort loadRunnerPort;

    public BenchmarkService(LoadRunnerPort loadRunnerPort) {
        this.loadRunnerPort = Objects.requireNonNull(loadRunnerPort, "loadRunnerPort must not be null");
    }

    @Override
    public BenchmarkReport benchmark(
        String target,
        Map<String, URI> scenarioUrls,
        List<String> paths,
        int warmupRequests,
        int measuredRequests,
        int concurrency,
        String activeProvider,
        PrivacyMode privacyMode,
        ParityStatus parityStatus
    ) {
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(scenarioUrls, "scenarioUrls must not be null");
        Objects.requireNonNull(paths, "paths must not be null");
        Objects.requireNonNull(activeProvider, "activeProvider must not be null");
        Objects.requireNonNull(privacyMode, "privacyMode must not be null");
        Objects.requireNonNull(parityStatus, "parityStatus must not be null");
        if (warmupRequests < 0) {
            throw new IllegalArgumentException("warmupRequests must be >= 0");
        }
        if (measuredRequests <= 0) {
            throw new IllegalArgumentException("measuredRequests must be > 0");
        }
        if (concurrency <= 0) {
            throw new IllegalArgumentException("concurrency must be > 0");
        }

        List<String> safePaths = List.copyOf(paths);
        List<BenchmarkScenarioResult> scenarios = new ArrayList<>(scenarioUrls.size());
        for (Map.Entry<String, URI> entry : scenarioUrls.entrySet()) {
            scenarios.add(loadRunnerPort.runScenario(
                entry.getKey(),
                entry.getValue(),
                safePaths,
                warmupRequests,
                measuredRequests,
                concurrency
            ));
        }

        Optional<BenchmarkScenarioResult> baseline = findScenario(scenarios, "baseline");
        double dbImprovementPct = baseline
            .flatMap(base -> findScenario(scenarios, "refactored-db")
                .map(db -> computeImprovementPct(base, db)))
            .orElse(0.0);
        double cacheImprovementPct = baseline
            .flatMap(base -> findScenario(scenarios, "refactored-cache")
                .map(cache -> computeImprovementPct(base, cache)))
            .orElse(0.0);

        return new BenchmarkReport(
            target,
            Instant.now(),
            activeProvider,
            privacyMode.name(),
            parityStatus,
            scenarios,
            dbImprovementPct,
            cacheImprovementPct
        );
    }

    private Optional<BenchmarkScenarioResult> findScenario(
        List<BenchmarkScenarioResult> scenarios,
        String scenarioName
    ) {
        return scenarios.stream()
            .filter(result -> result.scenario().equalsIgnoreCase(scenarioName))
            .findFirst();
    }

    private double computeImprovementPct(BenchmarkScenarioResult baseline, BenchmarkScenarioResult candidate) {
        double baselineLatency;
        double candidateLatency;
        if (baseline.p50Ms() > 0.0) {
            baselineLatency = baseline.p50Ms();
            candidateLatency = candidate.p50Ms() > 0.0 ? candidate.p50Ms() : candidate.avgMs();
        } else if (baseline.avgMs() > 0.0) {
            baselineLatency = baseline.avgMs();
            candidateLatency = candidate.avgMs();
        } else {
            return 0.0;
        }
        return ((baselineLatency - candidateLatency) / baselineLatency) * 100.0;
    }
}
