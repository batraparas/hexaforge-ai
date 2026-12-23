package com.hexaforge.core.model;

import java.util.Map;
import java.util.Objects;

/**
 * Captured HTTP request/response snapshot for golden-master verification.
 */
public record HttpSnapshot(
    String method,
    String path,
    int statusCode,
    Map<String, String> headers,
    String body,
    long latencyMs
) {
    public HttpSnapshot {
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(path, "path must not be null");
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }
}
