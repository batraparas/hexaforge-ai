package com.hexaforge.adapters.sandbox;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Objects;

/**
 * Shared HTTP client and URI resolution helpers for sandbox verification and load testing.
 */
final class SandboxHttpSupport {

    static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private SandboxHttpSupport() {
    }

    static HttpClient defaultHttpClient() {
        return HttpClient.newBuilder()
            .connectTimeout(DEFAULT_CONNECT_TIMEOUT)
            .build();
    }

    static URI resolveTargetUri(URI baseUrl, String path) {
        Objects.requireNonNull(baseUrl, "baseUrl must not be null");
        Objects.requireNonNull(path, "path must not be null");

        String base = baseUrl.toString();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }

        String normalizedPath = path.trim();
        if (!normalizedPath.isEmpty() && !normalizedPath.startsWith("/")) {
            normalizedPath = "/" + normalizedPath;
        }
        return URI.create(base + normalizedPath);
    }

    static HttpRequest buildGetRequest(URI targetUri, Duration requestTimeout) {
        return HttpRequest.newBuilder(targetUri)
            .timeout(requestTimeout)
            .GET()
            .build();
    }
}
