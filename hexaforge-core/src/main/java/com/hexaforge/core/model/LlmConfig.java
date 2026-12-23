package com.hexaforge.core.model;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable configuration for outbound LLM advisor calls.
 */
public record LlmConfig(
    ProviderType provider,
    PrivacyMode privacyMode,
    URI baseUrl,
    String model,
    String apiKey,
    List<String> allowedHosts,
    boolean strictRedaction,
    Duration timeout
) {
    private static final Set<String> LOOPBACK_HOSTS = Set.of(
        "localhost",
        "127.0.0.1",
        "::1",
        "[::1]"
    );

    public LlmConfig {
        Objects.requireNonNull(provider, "provider must not be null");
        Objects.requireNonNull(privacyMode, "privacyMode must not be null");
        Objects.requireNonNull(baseUrl, "baseUrl must not be null");
        Objects.requireNonNull(model, "model must not be null");
        Objects.requireNonNull(timeout, "timeout must not be null");
        if (model.isBlank()) {
            throw new IllegalArgumentException("model must not be blank");
        }
        allowedHosts = allowedHosts == null ? List.of() : List.copyOf(allowedHosts);
    }

    /**
     * Returns true when {@code baseUrl} targets a loopback host.
     */
    public boolean isLoopbackBaseUrl() {
        String host = baseUrl.getHost();
        if (host == null || host.isBlank()) {
            return false;
        }
        return LOOPBACK_HOSTS.contains(host.toLowerCase(Locale.ROOT));
    }
}
