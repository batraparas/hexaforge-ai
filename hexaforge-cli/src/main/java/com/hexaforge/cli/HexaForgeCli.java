package com.hexaforge.cli;

import com.hexaforge.adapters.ai.config.EgressGuard;
import com.hexaforge.adapters.ai.config.FallbackJsonParser;
import com.hexaforge.adapters.ai.providers.HttpLlmAdvisorAdapter;
import com.hexaforge.adapters.ai.security.SecretScrubberAdapter;
import com.hexaforge.adapters.analysis.JavaParserCodeScanner;
import com.hexaforge.adapters.sandbox.HttpLoadRunner;
import com.hexaforge.adapters.sandbox.HttpSandboxRunner;
import com.hexaforge.adapters.sandbox.SafePatchPathValidator;
import com.hexaforge.cli.report.BenchmarkReportWriter;
import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.BenchmarkReport;
import com.hexaforge.core.model.BenchmarkScenarioResult;
import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.FindingSeverity;
import com.hexaforge.core.model.JsonDiffEntry;
import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.model.ParityStatus;
import com.hexaforge.core.model.PrivacyMode;
import com.hexaforge.core.model.ProviderType;
import com.hexaforge.core.model.VerificationResult;
import com.hexaforge.core.port.out.SecretScrubberPort;
import com.hexaforge.core.service.AuditService;
import com.hexaforge.core.service.BenchmarkService;
import com.hexaforge.core.service.SuggestRefactorService;
import com.hexaforge.core.service.VerifyService;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Picocli entrypoint and composition root for HexaForge AI.
 */
@Command(
    name = "hexaforge",
    mixinStandardHelpOptions = true,
    version = "0.1.0-SNAPSHOT",
    description = "Local-first Hexagonal refactoring, golden-master verification, and benchmarking CLI.",
    subcommands = {
        HexaForgeCli.AuditCommand.class,
        HexaForgeCli.SuggestCommand.class,
        HexaForgeCli.VerifyCommand.class,
        HexaForgeCli.BenchCommand.class,
        HexaForgeCli.ApplyCommand.class
    }
)
public class HexaForgeCli implements Callable<Integer> {

    private static final ObjectMapper JSON_MAPPER = JsonMapper.builder()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .build();

    @Spec
    private CommandSpec spec;

    public static void main(String[] args) {
        int exitCode = execute(args);
        System.exit(exitCode);
    }

    /**
     * Executes the CLI with {@code args} and returns the Picocli exit code without terminating the JVM.
     */
    public static int execute(String... args) {
        return new CommandLine(new HexaForgeCli()).execute(args);
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(System.out);
        return 0;
    }

    @Command(
        name = "audit",
        mixinStandardHelpOptions = true,
        description = "Run static Hexagonal Architecture and read-path performance audit."
    )
    static class AuditCommand implements Callable<Integer> {

        @Option(names = "--target", required = true, description = "Target source directory to audit.")
        private Path target;

        @Option(
            names = "--max-method-lines",
            defaultValue = "35",
            description = "Maximum allowed lines per method (default: 35)."
        )
        private int maxMethodLines;

        @Option(names = "--json", description = "Emit AuditReport as pretty-printed JSON.")
        private boolean json;

        @Override
        public Integer call() {
            try {
                if (!Files.isDirectory(target)) {
                    System.err.println("Target directory does not exist or is not a directory: " + target);
                    return 1;
                }
                AuditService service = new AuditService(new JavaParserCodeScanner(maxMethodLines));
                AuditReport report = service.audit(target);
                if (json) {
                    System.out.println(toPrettyJson(report));
                } else {
                    printAuditSummary(report);
                }
                return 0;
            } catch (Exception ex) {
                System.err.println("Audit failed: " + ex.getMessage());
                return 1;
            }
        }

        private static void printAuditSummary(AuditReport report) {
            System.out.println("HexaForge Audit Summary");
            System.out.println("  Target        : " + report.targetPath());
            System.out.println("  Files Scanned : " + report.filesScanned());
            System.out.println("  Findings      : " + report.findings().size()
                + " (HIGH=" + report.countBySeverity(FindingSeverity.HIGH)
                + ", MEDIUM=" + report.countBySeverity(FindingSeverity.MEDIUM)
                + ", LOW=" + report.countBySeverity(FindingSeverity.LOW) + ")");
            if (report.findings().isEmpty()) {
                System.out.println("No findings detected.");
                return;
            }
            System.out.println();
            System.out.printf("%-7s | %-6s | %-22s | %-45s | %s%n",
                "ID", "Sev", "Category", "Location", "Message");
            System.out.println("-".repeat(120));
            for (AuditFinding finding : report.findings()) {
                String location = finding.filePath() + ":" + finding.startLine();
                String message = finding.message().replaceAll("\\s+", " ").trim();
                System.out.printf("%-7s | %-6s | %-22s | %-45s | %s%n",
                    finding.id(),
                    finding.severity(),
                    finding.category(),
                    truncateMiddle(location, 45),
                    message);
            }
        }
    }

    @Command(
        name = "suggest",
        mixinStandardHelpOptions = true,
        description = "Scrub secrets, enforce egress policy, and request a JSON ChangePlan."
    )
    static class SuggestCommand implements Callable<Integer> {

        @Option(names = "--target", required = true, description = "Target source directory to analyze.")
        private Path target;

        @Option(names = "--endpoint", defaultValue = "", description = "Optional endpoint hint.")
        private String endpoint;

        @Option(
            names = "--provider",
            defaultValue = "ollama",
            description = "LLM provider or preset: ollama | gemini | openai | groq | openai-compatible."
        )
        private String provider;

        @Option(
            names = "--base-url",
            description = "LLM provider base URL (defaults automatically per --provider preset)."
        )
        private String baseUrl;

        @Option(
            names = "--model",
            description = "Model identifier (defaults automatically per --provider preset)."
        )
        private String model;

        @Option(
            names = "--allow-egress",
            description = "Allow outbound LLM requests to non-loopback hosts."
        )
        private boolean allowEgress;

        @Option(
            names = "--allowed-hosts",
            defaultValue = "",
            description = "Comma-separated host allowlist when --allow-egress is enabled."
        )
        private String allowedHosts;

        @Option(
            names = "--timeout",
            defaultValue = "60",
            description = "HTTP timeout in seconds (default: 60)."
        )
        private int timeoutSeconds;

        @Override
        public Integer call() {
            try {
                if (!Files.isDirectory(target)) {
                    System.err.println("Target directory does not exist or is not a directory: " + target);
                    return 1;
                }
                if (timeoutSeconds <= 0) {
                    System.err.println("--timeout must be > 0");
                    return 1;
                }

                ProviderPreset preset = resolveProviderPreset(provider);
                String effectiveBaseUrl = isBlank(baseUrl) ? preset.defaultBaseUrl() : baseUrl;
                String effectiveModel = isBlank(model) ? preset.defaultModel() : model;
                boolean envAllowEgress = "true".equalsIgnoreCase(readEnvOrDotEnv("HEXAFORGE_ALLOW_EGRESS"));
                PrivacyMode privacyMode = (allowEgress || envAllowEgress)
                    ? PrivacyMode.ALLOW_REMOTE
                    : PrivacyMode.LOCAL_ONLY;
                URI baseUri = parseUri(effectiveBaseUrl, "--base-url");
                String apiKey = readEnvOrDotEnv("HEXAFORGE_LLM_API_KEY");
                List<String> hostAllowlist = parseCsv(allowedHosts);

                LlmConfig config = new LlmConfig(
                    preset.providerType(),
                    privacyMode,
                    baseUri,
                    effectiveModel,
                    apiKey,
                    hostAllowlist,
                    true,
                    Duration.ofSeconds(timeoutSeconds)
                );

                SecretScrubberPort scrubber = new SecretScrubberAdapter();
                HttpLlmAdvisorAdapter advisor = new HttpLlmAdvisorAdapter(
                    new EgressGuard(),
                    scrubber,
                    new FallbackJsonParser()
                );
                SuggestRefactorService service = new SuggestRefactorService(
                    new JavaParserCodeScanner(),
                    scrubber,
                    advisor
                );

                ChangePlan plan = service.suggest(target, endpoint, config);
                System.out.println(toPrettyJson(plan));
                return 0;
            } catch (Exception ex) {
                System.err.println("Suggest failed: " + ex.getMessage());
                return 1;
            }
        }
    }

    @Command(
        name = "verify",
        mixinStandardHelpOptions = true,
        description = "Run golden-master HTTP replay and semantic JSON diff verification."
    )
    static class VerifyCommand implements Callable<Integer> {

        @Option(names = "--baseline", required = true, description = "Baseline service base URL.")
        private String baseline;

        @Option(names = "--candidate", required = true, description = "Candidate service base URL.")
        private String candidate;

        @Option(names = "--paths", required = true, description = "Comma-separated endpoint paths.")
        private String pathsCsv;

        @Option(
            names = "--allow-volatile",
            defaultValue = "",
            description = "Comma-separated volatile JSON paths to ignore (e.g. $.timestamp)."
        )
        private String allowVolatileCsv;

        @Option(
            names = "--fail-on-diff",
            negatable = true,
            defaultValue = "true",
            description = "Return exit code 1 when semantic diff or error is detected (default: true)."
        )
        private boolean failOnDiff;

        @Override
        public Integer call() {
            try {
                URI baselineUri = parseUri(baseline, "--baseline");
                URI candidateUri = parseUri(candidate, "--candidate");
                List<String> paths = parseCsv(pathsCsv);
                Set<String> allowedVolatile = Set.copyOf(parseCsv(allowVolatileCsv));

                VerifyService service = new VerifyService(new HttpSandboxRunner());
                VerificationResult result = service.verify(baselineUri, candidateUri, paths, allowedVolatile);

                System.out.println("Parity Status    : " + result.status());
                System.out.println("Matched Requests : " + result.matchedRequests() + "/" + result.totalRequests());
                System.out.println("Summary          : " + result.summary());
                for (JsonDiffEntry diff : result.diffs()) {
                    System.out.printf("  DIFF [%s] %s: expected=%s actual=%s%n",
                        diff.diffType(), diff.jsonPath(), diff.expectedValue(), diff.actualValue());
                }

                if (result.status() == ParityStatus.ERROR) {
                    return 1;
                }
                if (result.status() == ParityStatus.DIFF_DETECTED && failOnDiff) {
                    return 1;
                }
                return 0;
            } catch (Exception ex) {
                System.err.println("Verify failed: " + ex.getMessage());
                return 1;
            }
        }
    }

    @Command(
        name = "bench",
        mixinStandardHelpOptions = true,
        description = "Benchmark baseline and refactored HTTP scenarios and export Markdown/JSON reports."
    )
    static class BenchCommand implements Callable<Integer> {

        @Option(names = "--target", required = true, description = "Target label for report metadata.")
        private String target;

        @Option(names = "--baseline", required = true, description = "Baseline scenario base URL.")
        private String baseline;

        @Option(names = "--refactored-db", description = "Refactored DB scenario base URL.")
        private String refactoredDb;

        @Option(names = "--refactored-cache", description = "Refactored cache scenario base URL.")
        private String refactoredCache;

        @Option(names = "--paths", required = true, description = "Comma-separated endpoint paths.")
        private String pathsCsv;

        @Option(names = "--warmup", defaultValue = "2", description = "Warmup requests per scenario.")
        private int warmup;

        @Option(names = "--requests", defaultValue = "10", description = "Measured requests per scenario.")
        private int requests;

        @Option(names = "--concurrency", defaultValue = "2", description = "Concurrent worker permits.")
        private int concurrency;

        @Option(
            names = "--out",
            defaultValue = "benchmark-report.md",
            description = "Markdown report output file (default: benchmark-report.md)."
        )
        private Path out;

        @Option(names = "--json-out", description = "Optional JSON report output file.")
        private Path jsonOut;

        @Override
        public Integer call() {
            try {
                List<String> paths = parseCsv(pathsCsv);
                if (paths.isEmpty()) {
                    System.err.println("--paths must contain at least one endpoint path.");
                    return 1;
                }

                URI baselineUri = parseUri(baseline, "--baseline");
                Map<String, URI> scenarioUrls = new LinkedHashMap<>();
                scenarioUrls.put("baseline", baselineUri);
                if (refactoredDb != null && !refactoredDb.isBlank()) {
                    scenarioUrls.put("refactored-db", parseUri(refactoredDb, "--refactored-db"));
                }
                if (refactoredCache != null && !refactoredCache.isBlank()) {
                    scenarioUrls.put("refactored-cache", parseUri(refactoredCache, "--refactored-cache"));
                }

                ParityStatus parityStatus = verifyCandidates(baselineUri, scenarioUrls, paths);
                PrivacyMode privacyMode = "true".equalsIgnoreCase(System.getenv("HEXAFORGE_ALLOW_EGRESS"))
                    ? PrivacyMode.ALLOW_REMOTE
                    : PrivacyMode.LOCAL_ONLY;

                BenchmarkService benchmarkService = new BenchmarkService(new HttpLoadRunner());
                BenchmarkReport report = benchmarkService.benchmark(
                    target,
                    scenarioUrls,
                    paths,
                    warmup,
                    requests,
                    concurrency,
                    "ollama",
                    privacyMode,
                    parityStatus
                );

                BenchmarkReportWriter writer = new BenchmarkReportWriter();
                writer.writeMarkdown(report, out);
                if (jsonOut != null) {
                    writer.writeJson(report, jsonOut);
                }

                printBenchSummary(report, out, jsonOut);
                return 0;
            } catch (Exception ex) {
                System.err.println("Benchmark failed: " + ex.getMessage());
                return 1;
            }
        }

        private static ParityStatus verifyCandidates(
            URI baselineUri,
            Map<String, URI> scenarioUrls,
            List<String> paths
        ) {
            VerifyService verifyService = new VerifyService(new HttpSandboxRunner());
            ParityStatus aggregate = ParityStatus.PASS;
            for (Map.Entry<String, URI> entry : scenarioUrls.entrySet()) {
                if ("baseline".equals(entry.getKey())) {
                    continue;
                }
                VerificationResult result = verifyService.verify(
                    baselineUri,
                    entry.getValue(),
                    paths,
                    Set.of()
                );
                if (result.status() == ParityStatus.ERROR) {
                    return ParityStatus.ERROR;
                }
                if (result.status() == ParityStatus.DIFF_DETECTED) {
                    aggregate = ParityStatus.DIFF_DETECTED;
                }
            }
            return aggregate;
        }

        private static void printBenchSummary(BenchmarkReport report, Path mdOut, Path jsonOut) {
            System.out.println("HexaForge Benchmark Summary");
            System.out.println("  Target        : " + report.target());
            System.out.println("  Parity Status : " + report.parityStatus());
            for (BenchmarkScenarioResult scenario : report.scenarios()) {
                System.out.printf(
                    Locale.ROOT,
                    "  %-16s | req=%d p50=%.2fms p95=%.2fms p99=%.2fms avg=%.2fms rps=%.2f db=%d cache=%.1f%%%n",
                    scenario.scenario(),
                    scenario.requests(),
                    scenario.p50Ms(),
                    scenario.p95Ms(),
                    scenario.p99Ms(),
                    scenario.avgMs(),
                    scenario.rps(),
                    scenario.dbQueryCount(),
                    scenario.cacheHitRatio() * 100.0
                );
            }
            System.out.printf(Locale.ROOT, "  DB Improvement    : %.1f%%%n", report.dbImprovementPct());
            System.out.printf(Locale.ROOT, "  Cache Improvement : %.1f%%%n", report.cacheImprovementPct());
            System.out.println("  Markdown Report   : " + mdOut);
            if (jsonOut != null) {
                System.out.println("  JSON Report       : " + jsonOut);
            }
        }
    }

    @Command(
        name = "apply",
        mixinStandardHelpOptions = true,
        description = "Dry-run validate every target path in a unified diff patch against --target."
    )
    static class ApplyCommand implements Callable<Integer> {

        @Option(names = "--target", required = true, description = "Target root directory.")
        private Path target;

        @Option(names = "--diff-file", required = true, description = "Unified diff patch file to validate.")
        private Path diffFile;

        @Override
        public Integer call() {
            try {
                if (!Files.isDirectory(target)) {
                    System.err.println("Target directory does not exist or is not a directory: " + target);
                    return 1;
                }
                if (!Files.isRegularFile(diffFile)) {
                    System.err.println("Diff file does not exist or is not a regular file: " + diffFile);
                    return 1;
                }

                String diffContent = Files.readString(diffFile, StandardCharsets.UTF_8);
                SafePatchPathValidator validator = new SafePatchPathValidator();
                List<String> validatedPaths = validator.extractAndValidateUnifiedDiffPaths(target, diffContent);
                if (validatedPaths.isEmpty()) {
                    System.err.println("No patch target paths found in diff file: " + diffFile);
                    return 1;
                }

                System.out.println("Dry-run patch path validation passed (no files modified):");
                for (String path : validatedPaths) {
                    System.out.println("  [OK] " + path);
                }
                return 0;
            } catch (Exception ex) {
                System.err.println("Patch validation rejected: " + ex.getMessage());
                return 1;
            }
        }
    }

    private record ProviderPreset(ProviderType providerType, String defaultBaseUrl, String defaultModel) {}

    private static ProviderPreset resolveProviderPreset(String raw) {
        if (raw == null || raw.isBlank()) {
            return new ProviderPreset(ProviderType.OLLAMA, "http://localhost:11434", "qwen2.5-coder:7b");
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "ollama" -> new ProviderPreset(
                ProviderType.OLLAMA,
                "http://localhost:11434",
                "qwen2.5-coder:7b"
            );
            case "gemini" -> new ProviderPreset(
                ProviderType.OPENAI_COMPATIBLE,
                "https://generativelanguage.googleapis.com/v1beta/openai",
                "gemini-3.5-flash-lite"
            );
            case "openai" -> new ProviderPreset(
                ProviderType.OPENAI_COMPATIBLE,
                "https://api.openai.com",
                "gpt-4o-mini"
            );
            case "groq" -> new ProviderPreset(
                ProviderType.OPENAI_COMPATIBLE,
                "https://api.groq.com/openai",
                "llama-3.3-70b-versatile"
            );
            case "openai-compatible", "openai_compatible" -> new ProviderPreset(
                ProviderType.OPENAI_COMPATIBLE,
                "http://localhost:11434",
                "qwen2.5-coder:7b"
            );
            case "anthropic" -> new ProviderPreset(
                ProviderType.ANTHROPIC,
                "https://api.anthropic.com",
                "claude-sonnet-4-20250514"
            );
            case "google-genai", "google_genai" -> new ProviderPreset(
                ProviderType.GOOGLE_GENAI,
                "https://generativelanguage.googleapis.com",
                "gemini-3.5-flash-lite"
            );
            case "bedrock" -> new ProviderPreset(
                ProviderType.BEDROCK,
                "https://bedrock-runtime.us-east-1.amazonaws.com",
                "anthropic.claude-3-5-sonnet-20241022-v2:0"
            );
            default -> throw new IllegalArgumentException("Unsupported provider: " + raw);
        };
    }

    private static String readEnvOrDotEnv(String key) {
        String envValue = System.getenv(key);
        if (envValue != null && !envValue.isBlank()) {
            return envValue.trim();
        }
        for (String fileName : List.of(".env.local", ".env")) {
            Path candidate = Path.of(fileName);
            if (!Files.isRegularFile(candidate)) {
                continue;
            }
            try {
                for (String line : Files.readAllLines(candidate)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        continue;
                    }
                    int eq = trimmed.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String name = trimmed.substring(0, eq).trim();
                    if (!name.equals(key)) {
                        continue;
                    }
                    String value = trimmed.substring(eq + 1).trim();
                    if ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'"))) {
                        value = value.substring(1, value.length() - 1);
                    }
                    return value.isBlank() ? null : value;
                }
            } catch (Exception ignored) {
                // Ignore unreadable local dotenv files and fall back to unset.
            }
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static URI parseUri(String raw, String flagName) {
        try {
            URI uri = URI.create(raw.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                throw new IllegalArgumentException(flagName + " must include scheme and host: " + raw);
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid URI for " + flagName + ": " + raw, ex);
        }
    }

    private static List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
    }

    private static String toPrettyJson(Object value) {
        return JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
    }

    private static String truncateMiddle(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        return "..." + text.substring(text.length() - (maxLength - 3));
    }
}
