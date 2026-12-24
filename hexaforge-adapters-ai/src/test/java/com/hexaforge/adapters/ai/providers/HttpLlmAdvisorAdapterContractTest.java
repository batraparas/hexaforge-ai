package com.hexaforge.adapters.ai.providers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hexaforge.adapters.ai.config.EgressBlockedException;
import com.hexaforge.adapters.ai.config.EgressGuard;
import com.hexaforge.adapters.ai.config.FallbackJsonParser;
import com.hexaforge.adapters.ai.security.SecretScrubberAdapter;
import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.FindingCategory;
import com.hexaforge.core.model.FindingSeverity;
import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.model.PrivacyMode;
import com.hexaforge.core.model.ProviderType;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class HttpLlmAdvisorAdapterContractTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private HttpServer server;
    private int port;

    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastAuthHeader = new AtomicReference<>();
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();

    private HttpLlmAdvisorAdapter adapter;

    @BeforeEach
    void setUp() throws IOException {
        requestCount.set(0);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();

        String planJson = """
            {
              "targetEndpoint": "/api/orders/{id}",
              "suggestions": [
                {
                  "id": "SUG-1",
                  "category": "SEQUENTIAL_IO",
                  "filePath": "src/main/java/OrderService.java",
                  "riskLevel": "LOW",
                  "whyItHelps": "Runs independent read ports concurrently",
                  "businessLogicNote": "Preserves exact response contract",
                  "unifiedDiff": "--- a/OrderService.java\\n+++ b/OrderService.java\\n@@ -1,1 +1,1 @@\\n-old();\\n+new();"
                }
              ]
            }
            """;

        server.createContext("/api/chat", exchange -> {
            recordRequest(exchange);
            String response = objectMapper.writeValueAsString(
                Map.of("message", Map.of("role", "assistant", "content", planJson))
            );
            respondJson(exchange, 200, response);
        });

        server.createContext("/v1/chat/completions", exchange -> {
            recordRequest(exchange);
            String fencedPlan = "Here is the plan:\n```json\n" + planJson + "\n```";
            String response = objectMapper.writeValueAsString(
                Map.of(
                    "choices",
                    List.of(Map.of("message", Map.of("role", "assistant", "content", fencedPlan)))
                )
            );
            respondJson(exchange, 200, response);
        });

        server.start();

        adapter = new HttpLlmAdvisorAdapter(
            new EgressGuard(),
            new SecretScrubberAdapter(),
            new FallbackJsonParser(objectMapper)
        );
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void callsLocalOllamaEndpointScrubsSecretsAndParsesChangePlan() {
        String rawSecret = "sk-ollama-secret-1234567890abcdef";
        String rawPassword = "VerySecretPassword!";
        AuditReport report = sampleReport(rawSecret);

        LlmConfig config = new LlmConfig(
            ProviderType.OLLAMA,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://127.0.0.1:" + port),
            "qwen2.5-coder:7b",
            null,
            List.of(),
            true,
            Duration.ofSeconds(5)
        );

        ChangePlan plan = adapter.proposeChanges(
            report,
            "/api/orders/{id}",
            config,
            "password=" + rawPassword
        );

        assertThat(requestCount.get()).isEqualTo(1);
        assertThat(lastPath.get()).isEqualTo("/api/chat");
        assertThat(lastRequestBody.get())
            .doesNotContain(rawSecret)
            .doesNotContain(rawPassword)
            .contains("[REDACTED_API_KEY]")
            .contains("[REDACTED_PASSWORD]");

        JsonNode reqJson = objectMapper.readTree(lastRequestBody.get());
        assertThat(reqJson.path("model").asString("")).isEqualTo("qwen2.5-coder:7b");
        assertThat(reqJson.path("stream").asBoolean(true)).isFalse();
        assertThat(reqJson.path("format").asString("")).isEqualTo("json");

        assertThat(plan.targetEndpoint()).isEqualTo("/api/orders/{id}");
        assertThat(plan.suggestions()).hasSize(1);
        assertThat(plan.suggestions().get(0).category()).isEqualTo("SEQUENTIAL_IO");
    }

    @Test
    void callsOpenAiCompatibleEndpointWithBearerHeaderAndParsesFencedChangePlan() {
        String rawJwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.signature1234567890";
        AuditReport report = sampleReport(rawJwt);

        LlmConfig config = new LlmConfig(
            ProviderType.OPENAI_COMPATIBLE,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://127.0.0.1:" + port),
            "local-vllm-model",
            "local-dev-key",
            List.of(),
            true,
            Duration.ofSeconds(5)
        );

        ChangePlan plan = adapter.proposeChanges(
            report,
            "/api/orders/{id}",
            config,
            "Authorization: Bearer tok_openai_secret_123456"
        );

        assertThat(requestCount.get()).isEqualTo(1);
        assertThat(lastPath.get()).isEqualTo("/v1/chat/completions");
        assertThat(lastAuthHeader.get()).isEqualTo("Bearer local-dev-key");
        assertThat(lastRequestBody.get())
            .doesNotContain(rawJwt)
            .doesNotContain("tok_openai_secret_123456")
            .contains("[REDACTED_JWT]")
            .contains("[REDACTED_BEARER]");

        assertThat(plan.targetEndpoint()).isEqualTo("/api/orders/{id}");
        assertThat(plan.suggestions()).hasSize(1);
        assertThat(plan.suggestions().get(0).id()).isEqualTo("SUG-1");
    }

    @Test
    void blocksNonLoopbackHostInLocalOnlyWithoutHittingNetwork() {
        LlmConfig remoteConfig = new LlmConfig(
            ProviderType.OPENAI_COMPATIBLE,
            PrivacyMode.LOCAL_ONLY,
            URI.create("https://api.openai.com"),
            "gpt-4o-mini",
            "sk-should-never-be-sent-123456",
            List.of(),
            true,
            Duration.ofSeconds(5)
        );

        assertThatThrownBy(() -> adapter.proposeChanges(
            sampleReport("clean"),
            "/api/orders/{id}",
            remoteConfig,
            "clean context"
        ))
            .isInstanceOf(EgressBlockedException.class)
            .hasMessageContaining("LOCAL_ONLY");

        assertThat(requestCount.get()).isZero();
    }

    private void recordRequest(HttpExchange exchange) throws IOException {
        requestCount.incrementAndGet();
        lastPath.set(exchange.getRequestURI().getPath());
        lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
        lastRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void resolvesOpenAiCompatibleChatCompletionsUrlsWithoutDuplicateV1() {
        assertThat(HttpLlmAdvisorAdapter.resolveOpenAiChatCompletionsEndpoint(
            URI.create("https://api.openai.com")))
            .hasToString("https://api.openai.com/v1/chat/completions");
        assertThat(HttpLlmAdvisorAdapter.resolveOpenAiChatCompletionsEndpoint(
            URI.create("https://generativelanguage.googleapis.com/v1beta/openai")))
            .hasToString("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions");
        assertThat(HttpLlmAdvisorAdapter.resolveOpenAiChatCompletionsEndpoint(
            URI.create("https://api.groq.com/openai/v1/")))
            .hasToString("https://api.groq.com/openai/v1/chat/completions");
    }

    private static void respondJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static AuditReport sampleReport(String secretText) {
        return new AuditReport(
            "/workspace/sample",
            Instant.now(),
            3,
            List.of(
                new AuditFinding(
                    "F-1",
                    FindingCategory.SEQUENTIAL_IO,
                    FindingSeverity.HIGH,
                    "src/main/java/OrderService.java",
                    10,
                    30,
                    "SEQUENTIAL_IO",
                    "Sequential downstream calls",
                    "String token = \"" + secretText + "\";",
                    "Parallelize independent reads"
                )
            )
        );
    }
}
