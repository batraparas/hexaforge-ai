package com.hexaforge.core.port.out;

import com.hexaforge.core.model.RedactionResult;

/**
 * Outbound port for scrubbing secrets, credentials, and PII before outbound LLM calls.
 */
public interface SecretScrubberPort {

    RedactionResult scrub(String input, boolean strict);
}
