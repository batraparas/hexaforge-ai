package com.hexaforge.adapters.ai.tools;

import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.FindingCategory;
import com.hexaforge.core.model.FindingSeverity;
import com.hexaforge.core.port.out.SecretScrubberPort;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Bounded Spring AI tools exposing audit findings, metrics, and path-validated AST code slices.
 */
public class AnalysisTools {

    public static final int MAX_SLICE_LINES = 80;

    private final AuditReport auditReport;
    private final Path workspaceRoot;
    private final SecretScrubberPort secretScrubber;
    private final boolean strictRedaction;

    public AnalysisTools(
        AuditReport auditReport,
        Path workspaceRoot,
        SecretScrubberPort secretScrubber
    ) {
        this(auditReport, workspaceRoot, secretScrubber, true);
    }

    public AnalysisTools(
        AuditReport auditReport,
        Path workspaceRoot,
        SecretScrubberPort secretScrubber,
        boolean strictRedaction
    ) {
        this.auditReport = Objects.requireNonNull(auditReport, "auditReport must not be null");
        this.workspaceRoot = Objects.requireNonNull(workspaceRoot, "workspaceRoot must not be null");
        this.secretScrubber = Objects.requireNonNull(secretScrubber, "secretScrubber must not be null");
        this.strictRedaction = strictRedaction;
    }

    @Tool(description = "Returns a formatted summary of architecture and performance audit violations.")
    public String getArchViolations() {
        List<AuditFinding> findings = auditReport.findings();
        if (findings.isEmpty()) {
            return "No architecture or performance violations found.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Audit violations (").append(findings.size()).append("):\n");
        for (AuditFinding finding : findings) {
            sb.append("- [").append(finding.severity()).append("] ")
                .append(finding.category()).append(" (").append(finding.rule()).append(") ")
                .append(finding.filePath()).append(':')
                .append(finding.startLine()).append('-').append(finding.endLine())
                .append(" — ").append(finding.message());
            if (finding.recommendation() != null && !finding.recommendation().isBlank()) {
                sb.append(" | Recommendation: ").append(finding.recommendation());
            }
            sb.append('\n');
        }
        return secretScrubber.scrub(sb.toString(), strictRedaction).redactedText();
    }

    @Tool(description = "Returns counts of audit findings grouped by category and severity.")
    public String getMethodMetrics() {
        Map<FindingCategory, Long> byCategory = new EnumMap<>(FindingCategory.class);
        Map<FindingSeverity, Long> bySeverity = new EnumMap<>(FindingSeverity.class);

        for (FindingCategory category : FindingCategory.values()) {
            byCategory.put(category, 0L);
        }
        for (FindingSeverity severity : FindingSeverity.values()) {
            bySeverity.put(severity, 0L);
        }

        for (AuditFinding finding : auditReport.findings()) {
            byCategory.merge(finding.category(), 1L, Long::sum);
            bySeverity.merge(finding.severity(), 1L, Long::sum);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Files scanned: ").append(auditReport.filesScanned()).append('\n');
        sb.append("Total findings: ").append(auditReport.findings().size()).append('\n');
        sb.append("By category:\n");
        byCategory.forEach((category, count) ->
            sb.append("  ").append(category).append(": ").append(count).append('\n')
        );
        sb.append("By severity:\n");
        bySeverity.forEach((severity, count) ->
            sb.append("  ").append(severity).append(": ").append(count).append('\n')
        );
        return sb.toString();
    }

    @Tool(description = "Reads a bounded source code slice (max 80 lines) from a workspace-relative path.")
    public String getAstSlice(
        @ToolParam(description = "Workspace-relative path to the source file") String relativePath,
        @ToolParam(description = "1-indexed start line") int startLine,
        @ToolParam(description = "1-indexed end line (capped at 80 lines from startLine)") int endLine
    ) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new SecurityException("relativePath must not be null or blank");
        }
        if (relativePath.startsWith("/") || relativePath.startsWith("\\")) {
            throw new SecurityException("Absolute path is not allowed: " + relativePath);
        }

        Path requested = Path.of(relativePath);
        if (requested.isAbsolute()) {
            throw new SecurityException("Absolute path is not allowed: " + relativePath);
        }

        Path realRoot;
        try {
            realRoot = workspaceRoot.toRealPath();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to resolve workspaceRoot: " + workspaceRoot, ex);
        }

        Path normalizedTarget = realRoot.resolve(requested).normalize();
        if (!normalizedTarget.startsWith(realRoot)) {
            throw new SecurityException("Path traversal outside workspaceRoot blocked: " + relativePath);
        }

        if (!Files.exists(normalizedTarget)) {
            throw new IllegalArgumentException("Source file does not exist: " + relativePath);
        }

        Path realTarget;
        try {
            realTarget = normalizedTarget.toRealPath();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to resolve target path: " + relativePath, ex);
        }

        if (!realTarget.startsWith(realRoot)) {
            throw new SecurityException("Canonical path escapes workspaceRoot: " + relativePath);
        }
        if (!Files.isRegularFile(realTarget)) {
            throw new IllegalArgumentException("Target path is not a regular file: " + relativePath);
        }

        List<String> lines;
        try {
            lines = Files.readAllLines(realTarget, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read source file: " + relativePath, ex);
        }

        if (lines.isEmpty()) {
            return "";
        }

        int effectiveStart = Math.max(1, startLine);
        if (effectiveStart > lines.size()) {
            return "";
        }
        int requestedEnd = Math.max(effectiveStart, endLine);
        int effectiveEnd = Math.min(lines.size(), Math.min(requestedEnd, effectiveStart + MAX_SLICE_LINES - 1));

        StringBuilder slice = new StringBuilder();
        for (int lineNum = effectiveStart; lineNum <= effectiveEnd; lineNum++) {
            slice.append(lineNum).append(": ").append(lines.get(lineNum - 1)).append('\n');
        }
        return secretScrubber.scrub(slice.toString(), strictRedaction).redactedText();
    }
}
