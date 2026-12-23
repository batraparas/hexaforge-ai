package com.hexaforge.adapters.ai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hexaforge.adapters.ai.security.SecretScrubberAdapter;
import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.FindingCategory;
import com.hexaforge.core.model.FindingSeverity;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.annotation.Tool;

class AnalysisToolsTest {

    @TempDir
    Path tempDir;

    @Test
    void formatsViolationsAndMetricsAndAnnotatesTools() throws NoSuchMethodException {
        AuditReport report = new AuditReport(
            tempDir.toString(),
            Instant.now(),
            4,
            List.of(
                new AuditFinding(
                    "F-1",
                    FindingCategory.N_PLUS_ONE_QUERY,
                    FindingSeverity.HIGH,
                    "src/OrderService.java",
                    12,
                    24,
                    "N_PLUS_ONE",
                    "Loop queries DB using Bearer tok_1234567890abcdef",
                    "",
                    "Batch repository lookup"
                ),
                new AuditFinding(
                    "F-2",
                    FindingCategory.MISSING_CACHE_BOUNDARY,
                    FindingSeverity.MEDIUM,
                    "src/OrderController.java",
                    30,
                    45,
                    "MISSING_CACHE",
                    "Endpoint lacks cache boundary",
                    "",
                    "Add cache port"
                )
            )
        );

        AnalysisTools tools = new AnalysisTools(report, tempDir, new SecretScrubberAdapter());

        String violations = tools.getArchViolations();
        assertThat(violations)
            .contains("N_PLUS_ONE_QUERY")
            .contains("MISSING_CACHE_BOUNDARY")
            .contains("[REDACTED_BEARER]")
            .doesNotContain("tok_1234567890abcdef");

        String metrics = tools.getMethodMetrics();
        assertThat(metrics)
            .contains("Files scanned: 4")
            .contains("Total findings: 2")
            .contains("N_PLUS_ONE_QUERY: 1")
            .contains("MISSING_CACHE_BOUNDARY: 1")
            .contains("HIGH: 1")
            .contains("MEDIUM: 1");

        for (Method method : List.of(
            AnalysisTools.class.getMethod("getArchViolations"),
            AnalysisTools.class.getMethod("getMethodMetrics"),
            AnalysisTools.class.getMethod("getAstSlice", String.class, int.class, int.class)
        )) {
            assertThat(method.isAnnotationPresent(Tool.class)).isTrue();
        }
    }

    @Test
    void readsBoundedAstSliceAndScrubsSecrets() throws IOException {
        Path sourceFile = tempDir.resolve("src/main/java/OrderService.java");
        Files.createDirectories(sourceFile.getParent());

        List<String> lines = new ArrayList<>();
        lines.add("package com.example;");
        lines.add("String apiKey = \"sk-test-1234567890abcdef\";");
        for (int i = 3; i <= 120; i++) {
            lines.add("int line" + i + " = " + i + ";");
        }
        Files.write(sourceFile, lines, StandardCharsets.UTF_8);

        AuditReport report = new AuditReport(tempDir.toString(), Instant.now(), 1, List.of());
        AnalysisTools tools = new AnalysisTools(report, tempDir, new SecretScrubberAdapter());

        String slice = tools.getAstSlice("src/main/java/OrderService.java", 1, 150);

        assertThat(slice)
            .contains("1: package com.example;")
            .contains("[REDACTED_API_KEY]")
            .doesNotContain("sk-test-1234567890abcdef")
            .contains("80: int line80 = 80;")
            .doesNotContain("81: int line81 = 81;");
    }

    @Test
    void rejectsPathTraversalAndAbsoluteEscapesWithSecurityException() {
        AuditReport report = new AuditReport(tempDir.toString(), Instant.now(), 0, List.of());
        AnalysisTools tools = new AnalysisTools(report, tempDir, new SecretScrubberAdapter());

        assertThatThrownBy(() -> tools.getAstSlice("../../etc/passwd", 1, 10))
            .isInstanceOf(SecurityException.class);

        assertThatThrownBy(() -> tools.getAstSlice("/etc/passwd", 1, 10))
            .isInstanceOf(SecurityException.class);

        assertThatThrownBy(() -> tools.getAstSlice(tempDir.resolve("outside.java").toAbsolutePath().toString(), 1, 10))
            .isInstanceOf(SecurityException.class);
    }
}
