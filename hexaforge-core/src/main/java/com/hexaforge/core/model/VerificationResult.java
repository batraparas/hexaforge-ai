package com.hexaforge.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Golden-master parity verification summary.
 */
public record VerificationResult(
    ParityStatus status,
    int totalRequests,
    int matchedRequests,
    List<JsonDiffEntry> diffs,
    String summary
) {
    public VerificationResult {
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(summary, "summary must not be null");
        diffs = diffs == null ? List.of() : List.copyOf(diffs);
    }

    /**
     * Returns true only when parity passed with zero unallowlisted diffs.
     */
    public boolean isSafeToApply() {
        return status == ParityStatus.PASS && diffs.isEmpty();
    }
}
