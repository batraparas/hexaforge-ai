package com.hexaforge.adapters.ai.config;

import com.hexaforge.core.model.LlmConfig;
import com.hexaforge.core.model.PrivacyMode;
import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Enforces outbound network egress policy before any LLM provider call is attempted.
 */
public class EgressGuard {

    private static final Set<String> LOOPBACK_HOSTS = Set.of(
        "localhost",
        "127.0.0.1",
        "::1",
        "[::1]"
    );

    /**
     * Validates {@code config} against scheme, credential, privacy-mode, and host-allowlist rules.
     *
     * @throws EgressBlockedException when any egress policy invariant is violated
     */
    public void validate(LlmConfig config) {
        Objects.requireNonNull(config, "config must not be null");
        URI baseUrl = config.baseUrl();
        if (baseUrl == null) {
            throw new EgressBlockedException("LLM baseUrl must not be null");
        }

        String scheme = baseUrl.getScheme();
        if (scheme == null
            || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new EgressBlockedException(
                "Blocked non-HTTP(S) LLM baseUrl scheme: " + scheme
            );
        }

        if (baseUrl.getRawUserInfo() != null || baseUrl.getUserInfo() != null) {
            throw new EgressBlockedException(
                "Blocked LLM baseUrl containing embedded userInfo credentials"
            );
        }

        String host = baseUrl.getHost();
        if (host == null || host.isBlank()) {
            throw new EgressBlockedException(
                "Blocked LLM baseUrl with missing or blank host: " + baseUrl
            );
        }

        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (config.privacyMode() == PrivacyMode.LOCAL_ONLY) {
            if (!LOOPBACK_HOSTS.contains(normalizedHost)) {
                throw new EgressBlockedException(
                    "Egress blocked in LOCAL_ONLY mode for non-loopback host: " + host
                );
            }
            return;
        }

        if (config.privacyMode() == PrivacyMode.ALLOW_REMOTE && !config.allowedHosts().isEmpty()) {
            boolean allowed = config.allowedHosts().stream()
                .filter(Objects::nonNull)
                .map(entry -> entry.trim().toLowerCase(Locale.ROOT))
                .anyMatch(entry -> !entry.isEmpty() && entry.equals(normalizedHost));
            if (!allowed) {
                throw new EgressBlockedException(
                    "Egress blocked in ALLOW_REMOTE mode; host '" + host + "' is not in allowedHosts"
                );
            }
        }
    }
}
