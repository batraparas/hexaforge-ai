package com.hexaforge.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Outcome of pre-flight secret and PII scrubbing on outbound LLM text.
 */
public record RedactionResult(
    String redactedText,
    int replacementCount,
    List<String> matchedRuleNames
) {
    public RedactionResult {
        Objects.requireNonNull(redactedText, "redactedText must not be null");
        matchedRuleNames = matchedRuleNames == null ? List.of() : List.copyOf(matchedRuleNames);
    }
}
