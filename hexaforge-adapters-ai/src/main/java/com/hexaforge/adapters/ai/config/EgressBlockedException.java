package com.hexaforge.adapters.ai.config;

/**
 * Thrown when an outbound LLM configuration violates {@link EgressGuard} policy.
 */
public class EgressBlockedException extends SecurityException {

    public EgressBlockedException(String message) {
        super(message);
    }

    public EgressBlockedException(String message, Throwable cause) {
        super(message, cause);
    }
}
