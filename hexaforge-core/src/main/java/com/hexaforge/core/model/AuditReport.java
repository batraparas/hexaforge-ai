package com.hexaforge.core.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Aggregated static audit result for a scanned codebase directory.
 */
public record AuditReport(
    String targetPath,
    Instant generatedAt,
    int filesScanned,
    List<AuditFinding> findings
) {
    public AuditReport {
        Objects.requireNonNull(targetPath, "targetPath must not be null");
        Objects.requireNonNull(generatedAt, "generatedAt must not be null");
        findings = findings == null ? List.of() : List.copyOf(findings);
    }

    /**
     * Counts findings matching the given severity.
     */
    public long countBySeverity(FindingSeverity severity) {
        Objects.requireNonNull(severity, "severity must not be null");
        return findings.stream()
            .filter(finding -> finding.severity() == severity)
            .count();
    }
}
