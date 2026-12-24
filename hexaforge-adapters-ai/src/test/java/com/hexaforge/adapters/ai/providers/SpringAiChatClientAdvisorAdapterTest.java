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
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

class SpringAiChatClientAdvisorAdapterTest {

    private static final String VALID_PLAN_JSON = """
        {
          "targetEndpoint": "/api/orders/{id}",
          "suggestions": [
            {
              "id": "SUG-1",
              "category": "SEQUENTIAL_IO",
              "filePath": "src/main/java/OrderService.java",
              "riskLevel": "LOW",
              "whyItHelps": "Parallelizes independent downstream reads",
              "businessLogicNote": "Preserves exact JSON contract",
              "unifiedDiff": "--- a/OrderService.java\\n+++ b/OrderService.java\\n@@ -1,1 +1,1 @@\\n-old();\\n+new();"
            }
          ]
        }
        """;

    @TempDir
    Path tempDir;

    private StubChatModel stubChatModel;
    private SpringAiChatClientAdvisorAdapter adapter;

    @BeforeEach
    void setUp() {
        stubChatModel = new StubChatModel(VALID_PLAN_JSON);
        adapter = new SpringAiChatClientAdvisorAdapter(
            ChatClient.builder(stubChatModel),
            new EgressGuard(),
            new SecretScrubberAdapter(),
            new FallbackJsonParser(),
            tempDir
        );
    }

    @Test
    void blocksNonLoopbackHostInLocalOnlyWithoutCallingChatModel() {
        LlmConfig remoteConfig = new LlmConfig(
            ProviderType.OPENAI_COMPATIBLE,
            PrivacyMode.LOCAL_ONLY,
            URI.create("https://api.openai.com"),
            "gpt-4o-mini",
            "sk-proj-should-never-leave-123456",
            List.of(),
            true,
            Duration.ofSeconds(5)
        );

        assertThatThrownBy(() -> adapter.proposeChanges(
            sampleReport("clean slice"),
            "/api/orders/{id}",
            remoteConfig,
            "clean context"
        ))
            .isInstanceOf(EgressBlockedException.class)
            .hasMessageContaining("LOCAL_ONLY");

        assertThat(stubChatModel.callCount.get()).isZero();
    }

    @Test
    void scrubsSecretsBeforePromptReachesChatModel() {
        String apiKey = "sk-proj-secretkey1234567890abcdef";
        String bearer = "Bearer tok_secret_bearer_987654";
        String password = "SuperSecretPassword123";

        ChangePlan plan = adapter.proposeChanges(
            sampleReport("String key = \"" + apiKey + "\";"),
            "/api/orders/{id}",
            localConfig(),
            "Authorization: " + bearer + "\npassword=" + password
        );

        assertThat(stubChatModel.callCount.get()).isEqualTo(1);
        Prompt prompt = stubChatModel.lastPrompt.get();
        assertThat(prompt).isNotNull();

        String promptContents = prompt.getContents();
        assertThat(promptContents)
            .doesNotContain(apiKey)
            .doesNotContain("tok_secret_bearer_987654")
            .doesNotContain(password)
            .contains("[REDACTED_API_KEY]")
            .contains("[REDACTED_BEARER]")
            .contains("[REDACTED_PASSWORD]");
        assertThat(plan.targetEndpoint()).isEqualTo("/api/orders/{id}");
    }

    @Test
    void attachesAnalysisToolsCallbacksToPromptChatOptions() {
        adapter.proposeChanges(
            sampleReport("clean slice"),
            "/api/orders/{id}",
            localConfig(),
            "clean context"
        );

        assertThat(stubChatModel.callCount.get()).isEqualTo(1);
        Prompt prompt = stubChatModel.lastPrompt.get();
        assertThat(prompt).isNotNull();
        assertThat(prompt.getOptions()).isInstanceOf(ToolCallingChatOptions.class);

        ToolCallingChatOptions toolOptions = (ToolCallingChatOptions) prompt.getOptions();
        List<String> toolNames = toolOptions.getToolCallbacks().stream()
            .map(callback -> callback.getToolDefinition().name())
            .toList();

        assertThat(toolNames).containsExactlyInAnyOrder(
            "getArchViolations",
            "getMethodMetrics",
            "getAstSlice"
        );
    }

    @Test
    void parsesMarkdownFencedJsonResponseIntoChangePlan() {
        stubChatModel.responseText.set(
            "Here is the refactoring proposal:\n```json\n" + VALID_PLAN_JSON + "\n```\nLet me know if needed."
        );

        ChangePlan plan = adapter.proposeChanges(
            sampleReport("clean slice"),
            "/api/orders/{id}",
            localConfig(),
            "clean context"
        );

        assertThat(stubChatModel.callCount.get()).isEqualTo(1);
        assertThat(plan.targetEndpoint()).isEqualTo("/api/orders/{id}");
        assertThat(plan.suggestions()).hasSize(1);
        assertThat(plan.suggestions().get(0).id()).isEqualTo("SUG-1");
        assertThat(plan.suggestions().get(0).category()).isEqualTo("SEQUENTIAL_IO");
        assertThat(plan.suggestions().get(0).riskLevel()).isEqualTo("LOW");
    }

    private static LlmConfig localConfig() {
        return new LlmConfig(
            ProviderType.OLLAMA,
            PrivacyMode.LOCAL_ONLY,
            URI.create("http://127.0.0.1:11434"),
            "qwen2.5-coder:7b",
            null,
            List.of(),
            true,
            Duration.ofSeconds(5)
        );
    }

    private static AuditReport sampleReport(String codeSlice) {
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
                    codeSlice,
                    "Parallelize independent reads"
                )
            )
        );
    }

    private static final class StubChatModel implements ChatModel {

        private final AtomicInteger callCount = new AtomicInteger();
        private final AtomicReference<Prompt> lastPrompt = new AtomicReference<>();
        private final AtomicReference<String> responseText;

        private StubChatModel(String initialResponse) {
            this.responseText = new AtomicReference<>(initialResponse);
        }

        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().build();
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            callCount.incrementAndGet();
            lastPrompt.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(responseText.get()))));
        }
    }
}
