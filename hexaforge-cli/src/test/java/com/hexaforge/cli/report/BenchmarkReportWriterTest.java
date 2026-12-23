package com.hexaforge.cli.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.hexaforge.core.model.BenchmarkReport;
import com.hexaforge.core.model.BenchmarkScenarioResult;
import com.hexaforge.core.model.ParityStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class BenchmarkReportWriterTest {

    @TempDir
    Path tempDir;

    @Test
    void writesMarkdownAndPrettyJsonReportsWithExpectedMetrics() throws Exception {
        BenchmarkReportWriter writer = new BenchmarkReportWriter();
        BenchmarkReport report = new BenchmarkReport(
            "samples/legacy-order-api",
            Instant.parse("2026-01-01T00:00:00Z"),
            "ollama",
            "LOCAL_ONLY",
            ParityStatus.PASS,
            List.of(
                new BenchmarkScenarioResult("baseline", 20, 700.50, 740.00, 760.00, 705.25, 2.80, 7, 0.0),
                new BenchmarkScenarioResult("refactored-db", 20, 70.00, 78.00, 82.00, 71.50, 27.90, 2, 0.0),
                new BenchmarkScenarioResult("refactored-cache", 20, 12.00, 15.00, 18.00, 12.50, 160.00, 0, 0.95)
            ),
            90.0,
            98.3
        );

        Path mdFile = tempDir.resolve("nested/reports/benchmark-report.md");
        Path jsonFile = tempDir.resolve("nested/reports/benchmark-report.json");

        writer.writeMarkdown(report, mdFile);
        writer.writeJson(report, jsonFile);

        assertThat(mdFile).exists();
        assertThat(jsonFile).exists();

        String markdown = Files.readString(mdFile, StandardCharsets.UTF_8);
        assertThat(markdown)
            .contains("samples/legacy-order-api")
            .contains("2026-01-01T00:00:00Z")
            .contains("ollama")
            .contains("LOCAL_ONLY")
            .contains("PASS")
            .contains("| Scenario | Requests | p50 (ms) | p95 (ms) | p99 (ms) | Avg (ms) | RPS | DB Queries | Cache Hit |")
            .contains("| baseline | 20 | 700.50 | 740.00 | 760.00 | 705.25 | 2.80 | 7 | 0.0% |")
            .contains("| refactored-db | 20 | 70.00 | 78.00 | 82.00 | 71.50 | 27.90 | 2 | 0.0% |")
            .contains("| refactored-cache | 20 | 12.00 | 15.00 | 18.00 | 12.50 | 160.00 | 0 | 95.0% |")
            .contains("90.0%")
            .contains("98.3%");

        String json = Files.readString(jsonFile, StandardCharsets.UTF_8);
        assertThat(json).contains("\n");

        ObjectMapper mapper = JsonMapper.builder().build();
        JsonNode root = mapper.readTree(json);
        assertThat(root.path("target").asString("")).isEqualTo("samples/legacy-order-api");
        assertThat(root.path("activeProvider").asString("")).isEqualTo("ollama");
        assertThat(root.path("privacyMode").asString("")).isEqualTo("LOCAL_ONLY");
        assertThat(root.path("parityStatus").asString("")).isEqualTo("PASS");
        assertThat(root.path("dbImprovementPct").asDouble()).isEqualTo(90.0);
        assertThat(root.path("cacheImprovementPct").asDouble()).isEqualTo(98.3);
        assertThat(root.path("scenarios")).hasSize(3);
        assertThat(root.path("scenarios").path(2).path("scenario").asString("")).isEqualTo("refactored-cache");
    }
}
