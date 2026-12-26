package com.hexaforge.adapters.ai.providers;

import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.port.out.SecretScrubberPort;

/**
 * Shared prompt construction and unconditional secret-scrubbing helpers for LLM advisor adapters.
 */
final class AdvisorPromptSupport {

    static final String SYSTEM_PROMPT = """
        You are HexaForge AI, a senior Java 21 & Hexagonal Architecture refactoring advisor.
        Rules:
        - Preserve all existing logging, metrics, tracing, and error-handling behavior in every diff.
        - If a refactor changes retry or failure behavior (for example, hoisting parsing or serialization out of a loop), mention a focused regression test for invalid input in businessLogicNote (or propose it as a suggestion).
        - Prefer accurate PR/commit classification: use fix: rather than perf: when observable failure or retry behavior changes.
        Return ONLY valid JSON matching this schema:
        {
          "targetEndpoint": "<endpoint path>",
          "suggestions": [
            {
              "id": "<id>",
              "category": "<category>",
              "filePath": "<relative path>",
              "riskLevel": "<LOW|MEDIUM|HIGH>",
              "whyItHelps": "<concise rationale>",
              "businessLogicNote": "<how exact domain behavior is preserved>",
              "unifiedDiff": "<unified diff patch>"
            }
          ]
        }
        """;

    private AdvisorPromptSupport() {
    }

    static String buildScrubbedUserPrompt(
        SecretScrubberPort secretScrubber,
        AuditReport auditReport,
        String endpointHint,
        String scrubbedContext,
        boolean strict
    ) {
        String safeContext = scrub(secretScrubber, scrubbedContext, strict);
        String safeHint = scrub(secretScrubber, endpointHint, strict);
        String safeAuditSummary = summarizeAndScrubAuditReport(secretScrubber, auditReport, strict);
        return buildUserPrompt(safeHint, safeAuditSummary, safeContext);
    }

    private static String scrub(SecretScrubberPort secretScrubber, String raw, boolean strict) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return secretScrubber.scrub(raw, strict).redactedText();
    }

    private static String summarizeAndScrubAuditReport(
        SecretScrubberPort secretScrubber,
        AuditReport report,
        boolean strict
    ) {
        if (report == null) {
            return "No audit report supplied.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Target path: ").append(report.targetPath()).append('\n');
        sb.append("Files scanned: ").append(report.filesScanned()).append('\n');
        sb.append("Findings: ").append(report.findings().size()).append('\n');
        for (AuditFinding finding : report.findings()) {
            sb.append("- [").append(finding.severity()).append("] ")
                .append(finding.category()).append(" (").append(finding.rule()).append(") ")
                .append(finding.filePath()).append(':')
                .append(finding.startLine()).append('-').append(finding.endLine())
                .append(" — ").append(finding.message()).append('\n');
            if (finding.codeSlice() != null && !finding.codeSlice().isBlank()) {
                sb.append(finding.codeSlice()).append('\n');
            }
        }
        return scrub(secretScrubber, sb.toString(), strict);
    }

    private static String buildUserPrompt(String safeHint, String safeAuditSummary, String safeContext) {
        StringBuilder sb = new StringBuilder();
        if (!safeHint.isBlank()) {
            sb.append("Endpoint hint: ").append(safeHint).append("\n\n");
        }
        if (!safeAuditSummary.isBlank()) {
            sb.append("Audit summary:\n").append(safeAuditSummary).append("\n");
        }
        if (!safeContext.isBlank()) {
            sb.append("Context:\n").append(safeContext);
        }
        return sb.toString();
    }
}
