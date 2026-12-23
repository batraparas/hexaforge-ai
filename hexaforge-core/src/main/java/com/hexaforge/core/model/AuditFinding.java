package com.hexaforge.core.model;

import java.util.Objects;

/**
 * Single architecture or performance finding detected by static analysis.
 */
public record AuditFinding(
    String id,
    FindingCategory category,
    FindingSeverity severity,
    String filePath,
    int startLine,
    int endLine,
    String rule,
    String message,
    String codeSlice,
    String recommendation
) {
    public AuditFinding {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(severity, "severity must not be null");
        Objects.requireNonNull(filePath, "filePath must not be null");
        Objects.requireNonNull(rule, "rule must not be null");
        Objects.requireNonNull(message, "message must not be null");
    }
}
