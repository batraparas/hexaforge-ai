package com.hexaforge.core.model;

import java.util.Objects;

/**
 * Semantic JSON difference entry discovered during golden-master replay.
 */
public record JsonDiffEntry(
    String jsonPath,
    String expectedValue,
    String actualValue,
    String diffType
) {
    public JsonDiffEntry {
        Objects.requireNonNull(jsonPath, "jsonPath must not be null");
        Objects.requireNonNull(diffType, "diffType must not be null");
    }
}
