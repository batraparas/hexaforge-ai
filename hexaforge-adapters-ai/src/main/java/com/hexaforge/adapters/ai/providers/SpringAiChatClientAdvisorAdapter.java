package com.hexaforge.adapters.ai.providers;

import com.hexaforge.adapters.ai.config.EgressGuard;
import com.hexaforge.adapters.ai.config.FallbackJsonParser;
import com.hexaforge.adapters.ai.tools.AnalysisTools;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.port.out.LlmAdvisorPort;
import com.hexaforge.core.port.out.SecretScrubberPort;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.template.NoOpTemplateRenderer;
import org.springframework.ai.template.TemplateRenderer;

/**
 * {@link LlmAdvisorPort} backed by Spring AI {@link ChatClient} with bounded {@link AnalysisTools}
 * registration, unconditional egress checks, and secret scrubbing.
 */
public class SpringAiChatClientAdvisorAdapter implements LlmAdvisorPort {

    private static final TemplateRenderer NO_OP_TEMPLATE_RENDERER = new NoOpTemplateRenderer();

    private final ChatClient chatClient;
    private final EgressGuard egressGuard;
    private final SecretScrubberPort secretScrubber;
    private final FallbackJsonParser fallbackJsonParser;
    private final BiFunction<AuditReport, Boolean, AnalysisTools> toolsFactory;

    public SpringAiChatClientAdvisorAdapter(
        ChatClient.Builder chatClientBuilder,
        EgressGuard egressGuard,
        SecretScrubberPort secretScrubber,
        FallbackJsonParser fallbackJsonParser
    ) {
        this(
            chatClientBuilder,
            egressGuard,
            secretScrubber,
            fallbackJsonParser,
            (Function<AuditReport, AnalysisTools>) null
        );
    }

    public SpringAiChatClientAdvisorAdapter(
        ChatClient.Builder chatClientBuilder,
        EgressGuard egressGuard,
        SecretScrubberPort secretScrubber,
        FallbackJsonParser fallbackJsonParser,
        Path workspaceRoot
    ) {
        this(
            chatClientBuilder,
            egressGuard,
            secretScrubber,
            fallbackJsonParser,
            createWorkspaceToolsFactory(
                Objects.requireNonNull(workspaceRoot, "workspaceRoot must not be null"),
                Objects.requireNonNull(secretScrubber, "secretScrubber must not be null")
            )
        );
    }

    public SpringAiChatClientAdvisorAdapter(
        ChatClient.Builder chatClientBuilder,
        EgressGuard egressGuard,
        SecretScrubberPort secretScrubber,
        FallbackJsonParser fallbackJsonParser,
        Function<AuditReport, AnalysisTools> toolsFactory
    ) {
        this(
            chatClientBuilder,
            egressGuard,
            secretScrubber,
            fallbackJsonParser,
            toolsFactory != null
                ? (report, strict) -> toolsFactory.apply(report)
                : createDefaultToolsFactory(Objects.requireNonNull(secretScrubber, "secretScrubber must not be null"))
        );
    }

    private SpringAiChatClientAdvisorAdapter(
        ChatClient.Builder chatClientBuilder,
        EgressGuard egressGuard,
        SecretScrubberPort secretScrubber,
        FallbackJsonParser fallbackJsonParser,
        BiFunction<AuditReport, Boolean, AnalysisTools> toolsFactory
    ) {
        this.chatClient = Objects.requireNonNull(chatClientBuilder, "chatClientBuilder must not be null").build();
        this.egressGuard = Objects.requireNonNull(egressGuard, "egressGuard must not be null");
        this.secretScrubber = Objects.requireNonNull(secretScrubber, "secretScrubber must not be null");
        this.fallbackJsonParser = Objects.requireNonNull(
            fallbackJsonParser,
            "fallbackJsonParser must not be null"
        );
        this.toolsFactory = Objects.requireNonNull(toolsFactory, "toolsFactory must not be null");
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
        String userPrompt = AdvisorPromptSupport.buildScrubbedUserPrompt(
            secretScrubber,
            auditReport,
            endpointHint,
            scrubbedContext,
            strict
        );

        AuditReport effectiveReport = auditReport != null
            ? auditReport
            : new AuditReport(".", Instant.now(), 0, List.of());
        AnalysisTools analysisTools = Objects.requireNonNull(
            toolsFactory.apply(effectiveReport, strict),
            "toolsFactory must not return null"
        );

        String content = chatClient.prompt()
            .templateRenderer(NO_OP_TEMPLATE_RENDERER)
            .system(AdvisorPromptSupport.SYSTEM_PROMPT)
            .user(userPrompt)
            .tools(analysisTools)
            .call()
            .content();

        return fallbackJsonParser.parse(content);
    }

    private static BiFunction<AuditReport, Boolean, AnalysisTools> createWorkspaceToolsFactory(
        Path workspaceRoot,
        SecretScrubberPort secretScrubber
    ) {
        return (report, strict) -> new AnalysisTools(report, workspaceRoot, secretScrubber, strict);
    }

    private static BiFunction<AuditReport, Boolean, AnalysisTools> createDefaultToolsFactory(
        SecretScrubberPort secretScrubber
    ) {
        return (report, strict) -> {
            String targetPath = report.targetPath();
            Path root = targetPath == null || targetPath.isBlank() ? Path.of(".") : Path.of(targetPath);
            return new AnalysisTools(report, root, secretScrubber, strict);
        };
    }
}
