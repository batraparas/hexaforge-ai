package com.hexaforge.adapters.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.FindingCategory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JavaParserCodeScannerTest {

    private final JavaParserCodeScanner scanner = new JavaParserCodeScanner();

    @Test
    void scansLegacyOrderApiAndDetectsAllFiveCategories() {
        Path sampleDir = resolveLegacyOrderApiDir();
        AuditReport report = scanner.scan(sampleDir);

        assertThat(report.filesScanned()).isGreaterThanOrEqualTo(10);
        assertThat(report.findings()).isNotEmpty();

        Set<FindingCategory> detectedCategories =
                report.findings().stream()
                        .map(AuditFinding::category)
                        .collect(Collectors.toSet());

        assertThat(detectedCategories)
                .contains(
                        FindingCategory.HEXAGONAL_LEAKAGE,
                        FindingCategory.LONG_METHOD,
                        FindingCategory.N_PLUS_ONE_QUERY,
                        FindingCategory.SEQUENTIAL_IO,
                        FindingCategory.MISSING_CACHE_BOUNDARY);

        for (int i = 0; i < report.findings().size(); i++) {
            AuditFinding finding = report.findings().get(i);
            assertThat(finding.id()).isEqualTo(String.format("HF-%03d", i + 1));
            assertThat(finding.filePath()).doesNotContain("\\");
            assertThat(finding.message()).isNotBlank();
            assertThat(finding.recommendation()).isNotBlank();
            assertThat(finding.codeSlice().split("\n", -1).length).isLessThanOrEqualTo(15);
        }
    }

    @Test
    void scansCleanHexagonalDomainClassWithZeroFindings(@TempDir Path tempDir) throws IOException {
        Path domainFile = tempDir.resolve("src/main/java/com/example/order/domain/Order.java");
        Files.createDirectories(domainFile.getParent());
        Files.writeString(
                domainFile,
                """
                package com.example.order.domain;

                import java.math.BigDecimal;
                import java.util.List;

                public record Order(String id, List<String> itemIds, BigDecimal total) {
                    public boolean isEmpty() {
                        return switch (itemIds.size()) {
                            case 0 -> true;
                            default -> false;
                        };
                    }
                }
                """,
                StandardCharsets.UTF_8);

        AuditReport report = scanner.scan(tempDir);

        assertThat(report.filesScanned()).isEqualTo(1);
        assertThat(report.findings()).isEmpty();
    }

    @Test
    void skipsMalformedJavaFileWithoutCrashingScan(@TempDir Path tempDir) throws IOException {
        Path srcDir = tempDir.resolve("src/main/java/com/example/domain");
        Files.createDirectories(srcDir);

        Files.writeString(
                srcDir.resolve("Broken.java"),
                "package com.example.domain; public class Broken { this is not valid java @@@",
                StandardCharsets.UTF_8);

        Files.writeString(
                srcDir.resolve("LeakyEntity.java"),
                """
                package com.example.domain;

                import jakarta.persistence.Entity;

                @Entity
                public class LeakyEntity {
                }
                """,
                StandardCharsets.UTF_8);

        AuditReport report = scanner.scan(tempDir);

        assertThat(report.filesScanned()).isEqualTo(1);
        assertThat(report.findings())
                .hasSize(1)
                .first()
                .satisfies(
                        finding -> {
                            assertThat(finding.category()).isEqualTo(FindingCategory.HEXAGONAL_LEAKAGE);
                            assertThat(finding.rule()).isEqualTo("hexagonal-domain-import");
                            assertThat(finding.filePath())
                                    .isEqualTo("src/main/java/com/example/domain/LeakyEntity.java");
                        });
    }

    @Test
    void safeSourceWalkerIgnoresTargetAndTestDirectories(@TempDir Path tempDir) throws IOException {
        Path mainFile = tempDir.resolve("src/main/java/com/example/App.java");
        Path targetFile = tempDir.resolve("target/generated-sources/Generated.java");
        Path testFile = tempDir.resolve("src/test/java/com/example/AppTest.java");
        Path nestedTestFile = tempDir.resolve("sub-module/src/test/java/com/example/SubTest.java");
        Path gitFile = tempDir.resolve(".git/hooks/Hook.java");

        for (Path file : List.of(mainFile, targetFile, testFile, nestedTestFile, gitFile)) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "public class Dummy {}", StandardCharsets.UTF_8);
        }

        List<Path> walked = SafeSourceWalker.walkJavaFiles(tempDir);

        assertThat(walked).containsExactly(mainFile.toRealPath());
    }

    private static Path resolveLegacyOrderApiDir() {
        List<Path> candidates =
                List.of(
                        Path.of("../samples/legacy-order-api"),
                        Path.of("samples/legacy-order-api"));
        for (Path candidate : candidates) {
            if (Files.isDirectory(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        throw new IllegalStateException(
                "Could not locate samples/legacy-order-api from working directory "
                        + Path.of("").toAbsolutePath());
    }
}
