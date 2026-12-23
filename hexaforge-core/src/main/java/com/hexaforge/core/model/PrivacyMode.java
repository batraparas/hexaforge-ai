package com.hexaforge.core.model;

/**
 * Controls whether outbound LLM calls are restricted to local loopback hosts.
 */
public enum PrivacyMode {
    LOCAL_ONLY,
    ALLOW_REMOTE
}
