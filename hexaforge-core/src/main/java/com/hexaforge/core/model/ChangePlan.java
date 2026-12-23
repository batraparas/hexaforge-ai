package com.hexaforge.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Structured refactoring plan proposed by the AI advisor.
 */
public record ChangePlan(
    String targetEndpoint,
    List<CodeSuggestion> suggestions
) {
    public ChangePlan {
        Objects.requireNonNull(targetEndpoint, "targetEndpoint must not be null");
        suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
    }

    /**
     * Individual proposed patch with rationale and business-logic preservation note.
     */
    public record CodeSuggestion(
        String id,
        String category,
        String filePath,
        String riskLevel,
        String whyItHelps,
        String businessLogicNote,
        String unifiedDiff
    ) {
        public CodeSuggestion {
            Objects.requireNonNull(id, "id must not be null");
            Objects.requireNonNull(category, "category must not be null");
            Objects.requireNonNull(filePath, "filePath must not be null");
            Objects.requireNonNull(riskLevel, "riskLevel must not be null");
            Objects.requireNonNull(whyItHelps, "whyItHelps must not be null");
            Objects.requireNonNull(businessLogicNote, "businessLogicNote must not be null");
            Objects.requireNonNull(unifiedDiff, "unifiedDiff must not be null");
        }
    }
}
