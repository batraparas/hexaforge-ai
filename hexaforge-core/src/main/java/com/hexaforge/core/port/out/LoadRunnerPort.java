package com.hexaforge.core.port.out;

import com.hexaforge.core.model.BenchmarkScenarioResult;
import java.net.URI;
import java.util.List;

/**
 * Outbound port for running load tests against a target scenario endpoint.
 */
public interface LoadRunnerPort {

    BenchmarkScenarioResult runScenario(
        String scenarioName,
        URI baseUrl,
        List<String> paths,
        int warmupRequests,
        int measuredRequests,
        int concurrency
    );
}
