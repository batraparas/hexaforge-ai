package com.hexaforge.adapters.ai.providers;

import com.hexaforge.adapters.ai.config.EgressGuard;
import com.hexaforge.adapters.ai.config.FallbackJsonParser;
import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.model.ProviderType;
import com.hexaforge.core.port.out.LlmAdvisorPort;
import com.hexaforge.core.port.out.SecretScrubberPort;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link LlmAdvisorPort} implementation over Java 21 {@link HttpClient} supporting Ollama
 * and OpenAI-compatible chat completions with unconditional egress validation and scrubbing.
 */
public class HttpLlmAdvisorAdapter implements LlmAdvisorPort {

    private static final String SYSTEM_PROMPT = """
        You are HexaForge AI, a senior Java 21 & Hexagonal Architecture refactoring advisor.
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

    private final EgressGuard egressGuard;
    private final SecretScrubberPort secretScrubber;
    private final FallbackJsonParser fallbackJsonParser;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpLlmAdvisorAdapter(
        EgressGuard egressGuard,
        SecretScrubberPort secretScrubber,
        FallbackJsonParser fallbackJsonParser
    ) {
        this(
            egressGuard,
            secretScrubber,
            fallbackJsonParser,
            JsonMapper.builder().build(),
            HttpClient.newHttpClient()
        );
    }

    public HttpLlmAdvisorAdapter(
        EgressGuard egressGuard,
        SecretScrubberPort secretScrubber,
        FallbackJsonParser fallbackJsonParser,
        ObjectMapper objectMapper,
        HttpClient httpClient
    ) {
        this.egressGuard = Objects.requireNonNull(egressGuard, "egressGuard must not be null");
        this.secretScrubber = Objects.requireNonNull(secretScrubber, "secretScrubber must not be null");
        this.fallbackJsonParser = Objects.requireNonNull(
            fallbackJsonParser,
            "fallbackJsonParser must not be null"
        );
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
    }

    @Override
    public ChangePlan proposeChanges(
        AuditReport auditReport,
        String endpointHint,
        LlmConfig config,
        String scrubbedContext
    ) {
        Objects.requireNonNull(config, "config must not be null");
        egressGuard.validate(config);

        boolean strict = config.strictRedaction();
        String safeContext = scrub(scrubbedContext, strict);
        String safeHint = scrub(endpointHint, strict);
        String safeAuditSummary = summarizeAndScrubAuditReport(auditReport, strict);

        String userPrompt = buildUserPrompt(safeHint, safeAuditSummary, safeContext);

        return switch (config.provider()) {
            case OLLAMA -> callOllama(config, userPrompt);
            case OPENAI_COMPATIBLE -> callOpenAiCompatible(config, userPrompt);
            case ANTHROPIC, GOOGLE_GENAI, BEDROCK -> throw new UnsupportedOperationException(
                "Provider " + config.provider()
                    + " is not enabled on the HTTP wire adapter; use OLLAMA or OPENAI_COMPATIBLE"
            );
        };
    }

    private ChangePlan callOllama(LlmConfig config, String userPrompt) {
        URI endpoint = resolveEndpoint(config.baseUrl(), "/api/chat");
        Map<String, Object> payload = Map.of(
            "model", config.model(),
            "stream", false,
            "format", "json",
            "messages", List.of(
                Map.of("role", "system", "content", SYSTEM_PROMPT),
                Map.of("role", "user", "content", userPrompt)
            )
        );

        String responseBody = sendJsonPost(endpoint, payload, config, false);
        JsonNode root = objectMapper.readTree(responseBody);
        String content = root.path("message").path("content").asString("");
        if (content.isBlank()) {
            throw new IllegalStateException("Ollama response did not contain message.content");
        }
        return fallbackJsonParser.parse(content);
    }

    private ChangePlan callOpenAiCompatible(LlmConfig config, String userPrompt) {
        URI endpoint = resolveEndpoint(config.baseUrl(), "/v1/chat/completions");
        Map<String, Object> payload = Map.of(
            "model", config.model(),
            "messages", List.of(
                Map.of("role", "system", "content", SYSTEM_PROMPT),
                Map.of("role", "user", "content", userPrompt)
            )
        );

        String responseBody = sendJsonPost(endpoint, payload, config, true);
        JsonNode root = objectMapper.readTree(responseBody);
        String content = root.path("choices").path(0).path("message").path("content").asString("");
        if (content.isBlank()) {
            throw new IllegalStateException(
                "OpenAI-compatible response did not contain choices[0].message.content"
            );
        }
        return fallbackJsonParser.parse(content);
    }

    private String sendJsonPost(
        URI endpoint,
        Map<String, Object> payload,
        LlmConfig config,
        boolean includeBearerAuth
    ) {
        String requestJson = objectMapper.writeValueAsString(payload);
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(endpoint)
            .timeout(config.timeout())
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8));

        if (includeBearerAuth && config.apiKey() != null && !config.apiKey().isBlank()) {
            builder.header("Authorization", "Bearer " + config.apiKey().trim());
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling LLM endpoint " + endpoint, ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to call LLM endpoint " + endpoint, ex);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException(
                "LLM endpoint " + endpoint + " returned HTTP " + response.statusCode()
                    + ": " + response.body()
            );
        }
        return response.body();
    }

    private String scrub(String raw, boolean strict) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return secretScrubber.scrub(raw, strict).redactedText();
    }

    private String summarizeAndScrubAuditReport(AuditReport report, boolean strict) {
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
        return scrub(sb.toString(), strict);
    }

    private String buildUserPrompt(String safeHint, String safeAuditSummary, String safeContext) {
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

    private static URI resolveEndpoint(URI baseUrl, String pathSuffix) {
        String base = baseUrl.toString();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return URI.create(base + pathSuffix);
    }
}
