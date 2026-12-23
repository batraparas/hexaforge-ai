package com.hexaforge.adapters.ai.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.model.PrivacyMode;
import com.hexaforge.core.model.ProviderType;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class EgressGuardTest {

    private final EgressGuard egressGuard = new EgressGuard();

    @Test
    void allowsLoopbackHostsInLocalOnlyMode() {
        for (String uri : List.of(
            "http://localhost:11434",
            "http://127.0.0.1:11434",
            "http://[::1]:11434",
            "https://LOCALHOST:8443"
        )) {
            LlmConfig config = config(PrivacyMode.LOCAL_ONLY, uri, List.of());
            assertThatCode(() -> egressGuard.validate(config)).doesNotThrowAnyException();
        }
    }

    @Test
    void blocksNonLoopbackHostsInLocalOnlyMode() {
        for (String uri : List.of(
            "https://api.openai.com",
            "http://192.168.1.50:11434",
            "https://ollama.internal.corp"
        )) {
            LlmConfig config = config(PrivacyMode.LOCAL_ONLY, uri, List.of());
            assertThatThrownBy(() -> egressGuard.validate(config))
                .isInstanceOf(EgressBlockedException.class)
                .hasMessageContaining("LOCAL_ONLY");
        }
    }

    @Test
    void blocksNonHttpSchemesAndMissingHostAndEmbeddedCredentials() {
        LlmConfig fileScheme = config(PrivacyMode.ALLOW_REMOTE, "file:///etc/passwd", List.of());
        assertThatThrownBy(() -> egressGuard.validate(fileScheme))
            .isInstanceOf(EgressBlockedException.class)
            .hasMessageContaining("scheme");

        LlmConfig ftpScheme = config(PrivacyMode.ALLOW_REMOTE, "ftp://localhost:21", List.of());
        assertThatThrownBy(() -> egressGuard.validate(ftpScheme))
            .isInstanceOf(EgressBlockedException.class)
            .hasMessageContaining("scheme");

        LlmConfig embeddedCreds = config(
            PrivacyMode.LOCAL_ONLY,
            "http://admin:secret@localhost:11434",
            List.of()
        );
        assertThatThrownBy(() -> egressGuard.validate(embeddedCreds))
            .isInstanceOf(EgressBlockedException.class)
            .hasMessageContaining("userInfo");

        LlmConfig blankHost = config(PrivacyMode.LOCAL_ONLY, "http:///api/chat", List.of());
        assertThatThrownBy(() -> egressGuard.validate(blankHost))
            .isInstanceOf(EgressBlockedException.class)
            .hasMessageContaining("host");
    }

    @Test
    void enforcesAllowedHostsInAllowRemoteMode() {
        LlmConfig allowed = config(
            PrivacyMode.ALLOW_REMOTE,
            "https://API.OpenAI.com/v1",
            List.of("api.openai.com", "openrouter.ai")
        );
        assertThatCode(() -> egressGuard.validate(allowed)).doesNotThrowAnyException();

        LlmConfig blocked = config(
            PrivacyMode.ALLOW_REMOTE,
            "https://untrusted.example.com",
            List.of("api.openai.com")
        );
        assertThatThrownBy(() -> egressGuard.validate(blocked))
            .isInstanceOf(EgressBlockedException.class)
            .hasMessageContaining("allowedHosts");

        LlmConfig emptyAllowlist = config(
            PrivacyMode.ALLOW_REMOTE,
            "https://api.openai.com",
            List.of()
        );
        assertThatCode(() -> egressGuard.validate(emptyAllowlist)).doesNotThrowAnyException();
    }

    private static LlmConfig config(PrivacyMode mode, String baseUrl, List<String> allowedHosts) {
        return new LlmConfig(
            ProviderType.OLLAMA,
            mode,
            URI.create(baseUrl),
            "qwen2.5-coder:7b",
            null,
            allowedHosts,
            true,
            Duration.ofSeconds(10)
        );
    }
}
