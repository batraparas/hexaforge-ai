package com.hexaforge.cli.report;

import com.hexaforge.core.model.BenchmarkReport;
import com.hexaforge.core.model.BenchmarkScenarioResult;
import com.hexaforge.core.port.out.ReportWriterPort;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link ReportWriterPort} implementation exporting benchmark results as Markdown and pretty-printed JSON.
 */
public class BenchmarkReportWriter implements ReportWriterPort {

    private final ObjectMapper objectMapper;

    public BenchmarkReportWriter() {
        this(
            JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .build()
        );
    }

    public BenchmarkReportWriter(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public void writeMarkdown(BenchmarkReport report, Path outputFile) {
        Objects.requireNonNull(report, "report must not be null");
        Objects.requireNonNull(outputFile, "outputFile must not be null");

        StringBuilder md = new StringBuilder();
        md.append("# HexaForge AI Benchmark Report\n\n");
        md.append("## Summary\n\n");
        md.append("- **Target:** `").append(escapeMarkdown(report.target())).append("`\n");
        md.append("- **Timestamp:** `").append(report.generatedAt()).append("`\n");
        md.append("- **Active Provider:** `").append(escapeMarkdown(report.activeProvider())).append("`\n");
        md.append("- **Privacy Mode:** `").append(escapeMarkdown(report.privacyMode())).append("`\n");
        md.append("- **Parity Status:** `").append(report.parityStatus()).append("`\n\n");

        md.append("## Scenario Comparison\n\n");
        md.append("| Scenario | Requests | p50 (ms) | p95 (ms) | p99 (ms) | Avg (ms) | RPS | DB Queries | Cache Hit |\n");
        md.append("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");
        for (BenchmarkScenarioResult scenario : report.scenarios()) {
            md.append(String.format(
                Locale.ROOT,
                "| %s | %d | %.2f | %.2f | %.2f | %.2f | %.2f | %d | %.1f%% |%n",
                escapeMarkdown(scenario.scenario()),
                scenario.requests(),
                scenario.p50Ms(),
                scenario.p95Ms(),
                scenario.p99Ms(),
                scenario.avgMs(),
                scenario.rps(),
                scenario.dbQueryCount(),
                scenario.cacheHitRatio() * 100.0
            ));
        }

        md.append("\n## Latency Improvements vs Baseline\n\n");
        md.append(String.format(
            Locale.ROOT,
            "- **DB Refactor Improvement:** %.1f%%%n",
            report.dbImprovementPct()
        ));
        md.append(String.format(
            Locale.ROOT,
            "- **Cache Layer Improvement:** %.1f%%%n",
            report.cacheImprovementPct()
        ));

        try {
            ensureParentDirectory(outputFile);
            Files.writeString(outputFile, md.toString(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to write Markdown benchmark report: " + outputFile, ex);
        }
    }

    @Override
    public void writeJson(BenchmarkReport report, Path outputFile) {
        Objects.requireNonNull(report, "report must not be null");
        Objects.requireNonNull(outputFile, "outputFile must not be null");

        try {
            ensureParentDirectory(outputFile);
            String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(report);
            Files.writeString(outputFile, json + System.lineSeparator(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to write JSON benchmark report: " + outputFile, ex);
        }
    }

    private static void ensureParentDirectory(Path outputFile) throws IOException {
        Path parent = outputFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    private static String escapeMarkdown(String value) {
        return value == null ? "" : value.replace("|", "\\|");
    }
}
