package com.hexaforge.core.service;

import com.hexaforge.core.model.ParityStatus;
import com.hexaforge.core.model.VerificationResult;
import com.hexaforge.core.port.in.VerifyUseCase;
import com.hexaforge.core.port.out.SandboxRunnerPort;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Use-case service that enforces fail-closed golden-master parity verification.
 */
public final class VerifyService implements VerifyUseCase {

    private final SandboxRunnerPort sandboxRunnerPort;

    public VerifyService(SandboxRunnerPort sandboxRunnerPort) {
        this.sandboxRunnerPort = Objects.requireNonNull(sandboxRunnerPort, "sandboxRunnerPort must not be null");
    }

    @Override
    public VerificationResult verify(
        URI baselineBaseUrl,
        URI candidateBaseUrl,
        List<String> paths,
        Set<String> allowedVolatileJsonPaths
    ) {
        Objects.requireNonNull(baselineBaseUrl, "baselineBaseUrl must not be null");
        Objects.requireNonNull(candidateBaseUrl, "candidateBaseUrl must not be null");
        Objects.requireNonNull(paths, "paths must not be null");
        Set<String> safeAllowedPaths = allowedVolatileJsonPaths == null
            ? Set.of()
            : Set.copyOf(allowedVolatileJsonPaths);

        VerificationResult result = sandboxRunnerPort.verifyParity(
            baselineBaseUrl,
            candidateBaseUrl,
            List.copyOf(paths),
            safeAllowedPaths
        );

        // Fail closed if any unallowlisted semantic diff is present.
        if (result.status() == ParityStatus.PASS && !result.diffs().isEmpty()) {
            return new VerificationResult(
                ParityStatus.DIFF_DETECTED,
                result.totalRequests(),
                result.matchedRequests(),
                result.diffs(),
                result.summary()
            );
        }
        return result;
    }
}
