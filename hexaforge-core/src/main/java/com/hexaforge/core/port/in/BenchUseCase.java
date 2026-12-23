package com.hexaforge.core.port.in;

import com.hexaforge.core.model.BenchmarkReport;
import com.hexaforge.core.model.ParityStatus;
import com.hexaforge.core.model.PrivacyMode;
import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * Inbound port for executing comparative latency and throughput benchmarks.
 */
public interface BenchUseCase {

    BenchmarkReport benchmark(
        String target,
        Map<String, URI> scenarioUrls,
        List<String> paths,
        int warmupRequests,
        int measuredRequests,
        int concurrency,
        String activeProvider,
        PrivacyMode privacyMode,
        ParityStatus parityStatus
    );
}
