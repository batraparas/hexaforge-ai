package com.hexaforge.adapters.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.FindingCategory;
import com.hexaforge.core.model.FindingSeverity;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.assertj.core.groups.Tuple;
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

    @Test
    void detectsAllFiveJavaAntipatternRules(@TempDir Path tempDir) throws IOException {
        Path serviceFile = tempDir.resolve("src/main/java/com/example/order/OrderProcessor.java");
        Files.createDirectories(serviceFile.getParent());
        Files.writeString(
                serviceFile,
                """
                package com.example.order;

                import jakarta.inject.Inject;
                import java.util.List;
                import java.util.Optional;
                import org.springframework.beans.factory.annotation.Autowired;

                public class OrderProcessor {

                    @Autowired
                    private PaymentGateway paymentGateway;

                    @Inject
                    private Optional<String> defaultCurrency;

                    public String process(List<String> items, Optional<String> customerId) {
                        Optional<String> localNote = Optional.of("vip");
                        String summary = "";
                        for (String item : items) {
                            summary += item;
                        }
                        var suffix = "";
                        int idx = 0;
                        while (idx < 2) {
                            suffix += "!";
                            idx++;
                        }
                        try {
                            return paymentGateway.charge(
                                    customerId.get(),
                                    defaultCurrency.get(),
                                    localNote.get())
                                    + summary
                                    + suffix;
                        } catch (IllegalStateException ignored) {
                        } catch (RuntimeException ex) {
                            ex.printStackTrace();
                        }
                        return "";
                    }
                }
                """,
                StandardCharsets.UTF_8);

        AuditReport report = scanner.scan(tempDir);

        List<AuditFinding> antipatterns =
                report.findings().stream()
                        .filter(f -> f.category() == FindingCategory.JAVA_ANTIPATTERN)
                        .toList();

        assertThat(antipatterns)
                .extracting(AuditFinding::rule, AuditFinding::severity)
                .containsExactlyInAnyOrder(
                        Tuple.tuple("field-injection", FindingSeverity.MEDIUM),
                        Tuple.tuple("field-injection", FindingSeverity.MEDIUM),
                        Tuple.tuple("string-concat-in-loop", FindingSeverity.LOW),
                        Tuple.tuple("string-concat-in-loop", FindingSeverity.LOW),
                        Tuple.tuple("unchecked-optional-get", FindingSeverity.MEDIUM),
                        Tuple.tuple("unchecked-optional-get", FindingSeverity.MEDIUM),
                        Tuple.tuple("unchecked-optional-get", FindingSeverity.MEDIUM),
                        Tuple.tuple("empty-catch-block", FindingSeverity.HIGH),
                        Tuple.tuple("print-stack-trace", FindingSeverity.LOW));
        assertThat(antipatterns)
                .allSatisfy(finding -> assertThat(finding.recommendation()).isNotBlank());
    }

    @Test
    void scansCleanIdiomaticJavaWithZeroAntipatternFindings(@TempDir Path tempDir)
            throws IOException {
        Path serviceFile =
                tempDir.resolve("src/main/java/com/example/order/CleanOrderProcessor.java");
        Files.createDirectories(serviceFile.getParent());
        Files.writeString(
                serviceFile,
                """
                package com.example.order;

                import java.util.List;
                import java.util.Optional;
                import java.util.logging.Logger;

                public class CleanOrderProcessor {

                    private static final Logger LOG =
                            Logger.getLogger(CleanOrderProcessor.class.getName());

                    private final PaymentGateway paymentGateway;

                    public CleanOrderProcessor(PaymentGateway paymentGateway) {
                        this.paymentGateway = paymentGateway;
                    }

                    public String process(
                            List<String> items,
                            Optional<String> customerId,
                            Optional<String> couponCode) {
                        StringBuilder sb = new StringBuilder();
                        int totalLength = 0;
                        for (String item : items) {
                            sb.append(item);
                            totalLength += item.length();
                        }
                        String label = "count=";
                        label += totalLength;

                        String customer = customerId.orElseThrow();
                        String coupon = "";
                        if (couponCode.isPresent()) {
                            coupon = couponCode.get();
                        }

                        Optional<String> region = Optional.of("US");
                        String regionValue = "default";
                        if (!region.isEmpty()) {
                            regionValue = region.get();
                        }

                        try {
                            return paymentGateway.charge(customer, coupon, regionValue)
                                    + sb
                                    + label;
                        } catch (RuntimeException ex) {
                            LOG.warning("Charge failed: " + ex.getMessage());
                            throw ex;
                        }
                    }
                }
                """,
                StandardCharsets.UTF_8);

        AuditReport report = scanner.scan(tempDir);

        assertThat(report.filesScanned()).isEqualTo(1);
        assertThat(report.findings()).isEmpty();
    }

    @Test
    void avoidsRealWorldFalsePositivesFromOssScans(@TempDir Path tempDir) throws IOException {
        Path sourceDir = tempDir.resolve("src/main/java/com/example/web");
        Files.createDirectories(sourceDir);
        Files.writeString(
                sourceDir.resolve("OssRegressionSample.java"),
                """
                package com.example.web;

                import java.util.List;
                import java.util.Optional;
                import org.springframework.stereotype.Controller;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PostMapping;

                @Controller
                public class OssRegressionSample {

                    private final TagMapper tagMapper;
                    private final ArticleService articleService;
                    private final CommentService commentService;

                    public OssRegressionSample(
                            TagMapper tagMapper,
                            ArticleService articleService,
                            CommentService commentService) {
                        this.tagMapper = tagMapper;
                        this.articleService = articleService;
                        this.commentService = commentService;
                    }

                    @GetMapping("/new")
                    public String initCreationForm() {
                        return "form";
                    }

                    @PostMapping("/comments")
                    public void createComment(String slug, String body) {
                        articleService.findBySlug(slug);
                        commentService.save(slug, body);
                    }

                    public void attachTags(List<String> tags) {
                        for (String tag : tags) {
                            Optional.ofNullable(tagMapper.findTag(tag))
                                    .orElseGet(() -> tagMapper.insertTag(tag));
                        }
                    }
                }
                """,
                StandardCharsets.UTF_8);

        AuditReport report = scanner.scan(tempDir);

        assertThat(report.findings())
                .noneMatch(f -> f.rule().equals("missing-cache-boundary"));
        assertThat(report.findings())
                .noneMatch(f -> f.rule().equals("sequential-downstream-calls"));
        assertThat(report.findings())
                .filteredOn(f -> f.rule().equals("n-plus-one-loop-call"))
                .hasSize(2)
                .allMatch(f -> f.message().contains("tagMapper."));
    }

    @Test
    void parsesJava22PlusUnnamedVariablesWithoutSkippingFile(@TempDir Path tempDir) throws IOException {
        Path sourceDir = tempDir.resolve("src/main/java/com/example/modern");
        Files.createDirectories(sourceDir);
        Files.writeString(
                sourceDir.resolve("ModernJavaHandler.java"),
                """
                package com.example.modern;

                public class ModernJavaHandler {
                    public void handle(String input) {
                        try {
                            var _ = input.trim();
                        } catch (IllegalArgumentException _) {
                            // empty catch should still be detected
                        }
                    }
                }
                """,
                StandardCharsets.UTF_8);

        AuditReport report = scanner.scan(tempDir);

        assertThat(report.filesScanned()).isEqualTo(1);
        assertThat(report.findings())
                .anyMatch(f -> f.rule().equals("empty-catch-block"));
    }

    @Test
    void avoidsForEachIterableMatcherAndReportsFalsePositives(@TempDir Path tempDir) throws IOException {
        Path sourceDir = tempDir.resolve("src/main/java/com/example/service");
        Files.createDirectories(sourceDir);
        Files.writeString(
                sourceDir.resolve("LoopFalsePositiveSample.java"),
                """
                package com.example.service;

                import java.util.List;
                import java.util.regex.Matcher;
                import java.util.regex.Pattern;

                public class LoopFalsePositiveSample {
                    private final RoleRepository roleRepository;

                    public LoopFalsePositiveSample(RoleRepository roleRepository) {
                        this.roleRepository = roleRepository;
                    }

                    public void process(String input, List<String> reports) {
                        for (String role : roleRepository.findAllRoles()) {
                            reports.add(role);
                        }
                        Matcher matcher = Pattern.compile("a+").matcher(input);
                        while (matcher.find()) {
                            reports.add(matcher.group());
                        }
                    }
                }
                """,
                StandardCharsets.UTF_8);

        AuditReport report = scanner.scan(tempDir);

        assertThat(report.findings())
                .noneMatch(f -> f.rule().equals("n-plus-one-loop-call"));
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
