package com.hexaforge.core.service;

import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.model.RedactionResult;
import com.hexaforge.core.port.in.SuggestRefactorUseCase;
import com.hexaforge.core.port.out.CodeScannerPort;
import com.hexaforge.core.port.out.LlmAdvisorPort;
import com.hexaforge.core.port.out.SecretScrubberPort;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Use-case service that scans code, scrubs secrets unconditionally, and requests refactor proposals.
 */
public final class SuggestRefactorService implements SuggestRefactorUseCase {

    private final CodeScannerPort codeScannerPort;
    private final SecretScrubberPort secretScrubberPort;
    private final LlmAdvisorPort llmAdvisorPort;

    public SuggestRefactorService(
        CodeScannerPort codeScannerPort,
        SecretScrubberPort secretScrubberPort,
        LlmAdvisorPort llmAdvisorPort
    ) {
        this.codeScannerPort = Objects.requireNonNull(codeScannerPort, "codeScannerPort must not be null");
        this.secretScrubberPort = Objects.requireNonNull(secretScrubberPort, "secretScrubberPort must not be null");
        this.llmAdvisorPort = Objects.requireNonNull(llmAdvisorPort, "llmAdvisorPort must not be null");
    }

    @Override
    public ChangePlan suggest(Path targetDirectory, String endpointHint, LlmConfig config) {
        Objects.requireNonNull(targetDirectory, "targetDirectory must not be null");
        Objects.requireNonNull(config, "config must not be null");

        AuditReport scannedReport = codeScannerPort.scan(targetDirectory);
        boolean strict = config.strictRedaction();

        String rawContext = buildContext(scannedReport, endpointHint);
        RedactionResult contextRedaction = secretScrubberPort.scrub(rawContext, strict);

        AuditReport scrubbedReport = scrubReportSlices(scannedReport, strict);
        return llmAdvisorPort.proposeChanges(
            scrubbedReport,
            endpointHint,
            config,
            contextRedaction.redactedText()
        );
    }

    private AuditReport scrubReportSlices(AuditReport report, boolean strict) {
        List<AuditFinding> scrubbedFindings = report.findings().stream()
            .map(finding -> {
                String slice = finding.codeSlice();
                if (slice == null || slice.isBlank()) {
                    return finding;
                }
                String redactedSlice = secretScrubberPort.scrub(slice, strict).redactedText();
                return new AuditFinding(
                    finding.id(),
                    finding.category(),
                    finding.severity(),
                    finding.filePath(),
                    finding.startLine(),
                    finding.endLine(),
                    finding.rule(),
                    finding.message(),
                    redactedSlice,
                    finding.recommendation()
                );
            })
            .toList();

        return new AuditReport(
            report.targetPath(),
            report.generatedAt(),
            report.filesScanned(),
            scrubbedFindings
        );
    }

    private String buildContext(AuditReport report, String endpointHint) {
        StringBuilder sb = new StringBuilder();
        sb.append("Target: ").append(report.targetPath()).append('\n');
        sb.append("Files scanned: ").append(report.filesScanned()).append('\n');
        if (endpointHint != null && !endpointHint.isBlank()) {
            sb.append("Endpoint hint: ").append(endpointHint).append('\n');
        }
        sb.append("Findings (").append(report.findings().size()).append("):\n");
        for (AuditFinding finding : report.findings()) {
            sb.append("- [").append(finding.severity()).append("] ")
                .append(finding.category()).append(" (").append(finding.rule()).append(") ")
                .append(finding.filePath()).append(':').append(finding.startLine()).append('-').append(finding.endLine())
                .append(" — ").append(finding.message()).append('\n');
            if (finding.codeSlice() != null && !finding.codeSlice().isBlank()) {
                sb.append("  Code slice:\n").append(finding.codeSlice()).append('\n');
            }
            if (finding.recommendation() != null && !finding.recommendation().isBlank()) {
                sb.append("  Recommendation: ").append(finding.recommendation()).append('\n');
            }
        }
        return sb.toString();
    }
}
