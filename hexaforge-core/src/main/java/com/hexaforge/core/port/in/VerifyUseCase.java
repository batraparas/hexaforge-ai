package com.hexaforge.core.port.in;

import com.hexaforge.core.model.VerificationResult;
import java.net.URI;
import java.util.List;
import java.util.Set;

/**
 * Inbound port for golden-master parity verification between baseline and candidate APIs.
 */
public interface VerifyUseCase {

    VerificationResult verify(
        URI baselineBaseUrl,
        URI candidateBaseUrl,
        List<String> paths,
        Set<String> allowedVolatileJsonPaths
    );
}
