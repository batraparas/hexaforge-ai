package com.hexaforge.core.port.out;

import com.hexaforge.core.model.VerificationResult;
import java.net.URI;
import java.util.List;
import java.util.Set;

/**
 * Outbound port for executing golden-master capture/replay verification.
 */
public interface SandboxRunnerPort {

    VerificationResult verifyParity(
        URI baselineBaseUrl,
        URI candidateBaseUrl,
        List<String> paths,
        Set<String> allowedVolatileJsonPaths
    );
}
