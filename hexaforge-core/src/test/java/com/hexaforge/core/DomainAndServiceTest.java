package com.hexaforge.core;

import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.BenchmarkReport;
import com.hexaforge.core.model.BenchmarkScenarioResult;
import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.FindingCategory;
import com.hexaforge.core.model.FindingSeverity;
import com.hexaforge.core.model.JsonDiffEntry;
import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.model.ParityStatus;
import com.hexaforge.core.model.PrivacyMode;
import com.hexaforge.core.model.ProviderType;
import com.hexaforge.core.model.RedactionResult;
import com.hexaforge.core.model.VerificationResult;
import com.hexaforge.core.port.out.CodeScannerPort;
import com.hexaforge.core.port.out.LlmAdvisorPort;
import com.hexaforge.core.port.out.LoadRunnerPort;
import com.hexaforge.core.port.out.SandboxRunnerPort;
import com.hexaforge.core.port.out.SecretScrubberPort;
import com.hexaforge.core.service.AuditService;
import com.hexaforge.core.service.BenchmarkService;
import com.hexaforge.core.service.SuggestRefactorService;
import com.hexaforge.core.service.VerifyService;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class DomainAndServiceTest {

    @Test
    void llmConfigDetectsLoopbackHostsAndCopiesAllowedHosts() {
        List<String> mutableHosts = new ArrayList<>(List.of("localhost", "127.0.0.1"));
        LlmConfig localhostConfig = new LlmConfig(
            ProviderType.OLLAMA,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://localhost:11434"),
            "qwen2.5-coder:7b",
            null,
            mutableHosts,
            true,
            Duration.ofSeconds(60)
        );
        mutableHosts.add("evil.example.com");

        assertThat(localhostConfig.isLoopbackBaseUrl()).isTrue();
        assertThat(localhostConfig.allowedHosts()).containsExactly("localhost", "127.0.0.1");

        LlmConfig ipv4Loopback = new LlmConfig(
            ProviderType.OLLAMA,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://127.0.0.1:11434"),
            "qwen2.5-coder:7b",
            null,
            null,
            true,
            Duration.ofSeconds(30)
        );
        assertThat(ipv4Loopback.isLoopbackBaseUrl()).isTrue();
        assertThat(ipv4Loopback.allowedHosts()).isEmpty();

        LlmConfig ipv6Loopback = new LlmConfig(
            ProviderType.OLLAMA,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://[::1]:11434"),
            "qwen2.5-coder:7b",
            null,
            List.of(),
            true,
            Duration.ofSeconds(30)
        );
        assertThat(ipv6Loopback.isLoopbackBaseUrl()).isTrue();

        LlmConfig remoteConfig = new LlmConfig(
            ProviderType.OPENAI_COMPATIBLE,
            PrivacyMode.ALLOW_REMOTE,
            URI.create("https://api.openai.com/v1"),
            "gpt-4o-mini",
            "sk-test",
            List.of("api.openai.com"),
            true,
            Duration.ofSeconds(60)
        );
        assertThat(remoteConfig.isLoopbackBaseUrl()).isFalse();

        assertThatThrownBy(() -> new LlmConfig(
            null,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://localhost:11434"),
            "qwen2.5-coder:7b",
            null,
            List.of(),
            true,
            Duration.ofSeconds(30)
        )).isInstanceOf(NullPointerException.class);
    }

    @Test
    void auditReportCountsFindingsBySeverity() {
        List<AuditFinding> findings = List.of(
            new AuditFinding(
                "F-1",
                FindingCategory.N_PLUS_ONE_QUERY,
                FindingSeverity.HIGH,
                "OrderService.java",
                42,
                55,
                "N_PLUS_ONE_QUERY",
                "Repository called inside loop",
                "for (OrderItem item : items) { repo.findById(item.id()); }",
                "Batch load with findAllById"
            ),
            new AuditFinding(
                "F-2",
                FindingCategory.HEXAGONAL_LEAKAGE,
                FindingSeverity.HIGH,
                "OrderController.java",
                18,
                25,
                "HEXAGONAL_LEAKAGE",
                "Controller injects repository directly",
                "private final OrderRepository repo;",
                "Depend on inbound use case port"
            ),
            new AuditFinding(
                "F-3",
                FindingCategory.MISSING_CACHE_BOUNDARY,
                FindingSeverity.MEDIUM,
                "OrderController.java",
                30,
                40,
                "MISSING_CACHE_BOUNDARY",
                "Read endpoint lacks cache port",
                "@GetMapping(\"/orders/{id}\")",
                "Introduce cache port"
            )
        );

        AuditReport report = new AuditReport(
            "./samples/legacy-order-api",
            Instant.now(),
            12,
            findings
        );

        assertThat(report.countBySeverity(FindingSeverity.HIGH)).isEqualTo(2);
        assertThat(report.countBySeverity(FindingSeverity.MEDIUM)).isEqualTo(1);
        assertThat(report.countBySeverity(FindingSeverity.CRITICAL)).isZero();
    }

    @Test
    void verificationResultSafeToApplyAndVerifyServiceFailClosed() {
        VerificationResult cleanPass = new VerificationResult(
            ParityStatus.PASS,
            10,
            10,
            List.of(),
            "All requests matched"
        );
        assertThat(cleanPass.isSafeToApply()).isTrue();

        VerificationResult passWithDiffs = new VerificationResult(
            ParityStatus.PASS,
            10,
            9,
            List.of(new JsonDiffEntry("$.total", "100.00", "99.00", "VALUE_MISMATCH")),
            "Drift detected"
        );
        assertThat(passWithDiffs.isSafeToApply()).isFalse();

        VerificationResult diffDetected = new VerificationResult(
            ParityStatus.DIFF_DETECTED,
            10,
            9,
            List.of(new JsonDiffEntry("$.status", "CONFIRMED", "PENDING", "VALUE_MISMATCH")),
            "Drift detected"
        );
        assertThat(diffDetected.isSafeToApply()).isFalse();

        SandboxRunnerPort misbehavingSandbox = (baseline, candidate, paths, allowed) -> passWithDiffs;
        VerifyService verifyService = new VerifyService(misbehavingSandbox);
        VerificationResult enforced = verifyService.verify(
            URI.create("http://localhost:8081"),
            URI.create("http://localhost:8082"),
            List.of("/orders/1"),
            Set.of("$.timestamp")
        );
        assertThat(enforced.status()).isEqualTo(ParityStatus.DIFF_DETECTED);
        assertThat(enforced.isSafeToApply()).isFalse();
    }

    @Test
    void suggestRefactorAlwaysInvokesSecretScrubberBeforeLlmAdvisor() {
        List<String> callOrder = new ArrayList<>();
        AtomicReference<String> contextSentToLlm = new AtomicReference<>();
        AtomicReference<AuditReport> reportSentToLlm = new AtomicReference<>();

        AuditReport scannedReport = new AuditReport(
            "./samples/legacy-order-api",
            Instant.now(),
            4,
            List.of(
                new AuditFinding(
                    "F-1",
                    FindingCategory.N_PLUS_ONE_QUERY,
                    FindingSeverity.HIGH,
                    "OrderService.java",
                    10,
                    20,
                    "N_PLUS_ONE_QUERY",
                    "Loop query",
                    "String apiKey = \"sk-secret-12345\";",
                    "Batch lookup"
                )
            )
        );

        CodeScannerPort scanner = target -> {
            callOrder.add("scan");
            return scannedReport;
        };

        SecretScrubberPort scrubber = (input, strict) -> {
            callOrder.add("scrub");
            String redacted = input.replace("sk-secret-12345", "[REDACTED]");
            return new RedactionResult(redacted, 1, List.of("API_KEY"));
        };

        LlmAdvisorPort llmAdvisor = (report, endpointHint, config, scrubbedContext) -> {
            callOrder.add("proposeChanges");
            reportSentToLlm.set(report);
            contextSentToLlm.set(scrubbedContext);
            return new ChangePlan("/orders/{id}", List.of());
        };

        LlmConfig config = new LlmConfig(
            ProviderType.OLLAMA,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://localhost:11434"),
            "qwen2.5-coder:7b",
            null,
            List.of(),
            true,
            Duration.ofSeconds(60)
        );

        SuggestRefactorService service = new SuggestRefactorService(scanner, scrubber, llmAdvisor);
        ChangePlan plan = service.suggest(Path.of("samples/legacy-order-api"), "/orders/{id}", config);

        assertThat(plan.targetEndpoint()).isEqualTo("/orders/{id}");
        assertThat(callOrder).startsWith("scan", "scrub").endsWith("proposeChanges");
        assertThat(callOrder.indexOf("scrub")).isLessThan(callOrder.indexOf("proposeChanges"));
        assertThat(contextSentToLlm.get()).contains("[REDACTED]").doesNotContain("sk-secret-12345");
        assertThat(reportSentToLlm.get().findings().get(0).codeSlice())
            .contains("[REDACTED]")
            .doesNotContain("sk-secret-12345");
    }

    @Test
    void benchmarkServiceComputesDbAndCacheImprovementsRelativeToBaseline() {
        Map<String, BenchmarkScenarioResult> stubbed = Map.of(
            "baseline", new BenchmarkScenarioResult("baseline", 100, 700.0, 750.0, 800.0, 710.0, 14.0, 12, 0.0),
            "refactored-db", new BenchmarkScenarioResult("refactored-db", 100, 70.0, 85.0, 95.0, 72.0, 140.0, 2, 0.0),
            "refactored-cache", new BenchmarkScenarioResult("refactored-cache", 100, 14.0, 18.0, 24.0, 15.0, 650.0, 0, 0.96)
        );
        LoadRunnerPort loadRunner = (name, url, paths, warmup, measured, concurrency) -> stubbed.get(name);

        Map<String, URI> scenarioUrls = new LinkedHashMap<>();
        scenarioUrls.put("baseline", URI.create("http://localhost:8081"));
        scenarioUrls.put("refactored-db", URI.create("http://localhost:8082"));
        scenarioUrls.put("refactored-cache", URI.create("http://localhost:8083"));

        BenchmarkService service = new BenchmarkService(loadRunner);
        BenchmarkReport report = service.benchmark(
            "./samples/legacy-order-api",
            scenarioUrls,
            List.of("/orders/1"),
            10,
            100,
            4,
            "ollama",
            PrivacyMode.LOCAL_ONLY,
            ParityStatus.PASS
        );

        assertThat(report.scenarios()).hasSize(3);
        assertThat(report.dbImprovementPct()).isCloseTo(90.0, within(0.001));
        assertThat(report.cacheImprovementPct()).isCloseTo(98.0, within(0.001));
        assertThat(report.parityStatus()).isEqualTo(ParityStatus.PASS);
        assertThat(report.privacyMode()).isEqualTo("LOCAL_ONLY");
    }

    @Test
    void benchmarkServiceFallsBackToAvgMsAndHandlesMissingBaseline() {
        LoadRunnerPort avgOnlyRunner = (name, url, paths, warmup, measured, concurrency) -> switch (name) {
            case "baseline" -> new BenchmarkScenarioResult("baseline", 50, 0.0, 0.0, 0.0, 500.0, 20.0, 10, 0.0);
            case "refactored-db" -> new BenchmarkScenarioResult("refactored-db", 50, 0.0, 0.0, 0.0, 100.0, 100.0, 2, 0.0);
            default -> new BenchmarkScenarioResult(name, 50, 0.0, 0.0, 0.0, 50.0, 200.0, 0, 0.9);
        };

        BenchmarkService service = new BenchmarkService(avgOnlyRunner);
        BenchmarkReport report = service.benchmark(
            "target",
            Map.of(
                "baseline", URI.create("http://localhost:8081"),
                "refactored-db", URI.create("http://localhost:8082")
            ),
            List.of("/orders/1"),
            5,
            50,
            2,
            "ollama",
            PrivacyMode.LOCAL_ONLY,
            ParityStatus.PASS
        );

        assertThat(report.dbImprovementPct()).isCloseTo(80.0, within(0.001));
        assertThat(report.cacheImprovementPct()).isZero();

        BenchmarkReport withoutBaseline = service.benchmark(
            "target",
            Map.of("refactored-db", URI.create("http://localhost:8082")),
            List.of("/orders/1"),
            5,
            50,
            2,
            "ollama",
            PrivacyMode.LOCAL_ONLY,
            ParityStatus.PASS
        );
        assertThat(withoutBaseline.dbImprovementPct()).isZero();
        assertThat(withoutBaseline.cacheImprovementPct()).isZero();
    }

    @Test
    void auditServiceDelegatesToCodeScannerPort() {
        AuditReport expected = new AuditReport("samples/legacy-order-api", Instant.now(), 5, List.of());
        AuditService service = new AuditService(dir -> expected);

        AuditReport actual = service.audit(Path.of("samples/legacy-order-api"));

        assertThat(actual).isEqualTo(expected);
    }
}
