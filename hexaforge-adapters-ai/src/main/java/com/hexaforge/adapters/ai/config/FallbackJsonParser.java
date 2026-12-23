package com.hexaforge.adapters.ai.config;

import com.hexaforge.core.model.ChangePlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Extracts a structured {@link ChangePlan} from raw JSON, markdown-fenced JSON,
 * or prose-wrapped LLM responses.
 */
public class FallbackJsonParser {

    private static final Pattern FENCE_PATTERN = Pattern.compile(
        "```(?:json|JSON)?\\s*([\\s\\S]*?)```"
    );

    private final ObjectMapper objectMapper;

    public FallbackJsonParser() {
        this(JsonMapper.builder().build());
    }

    public FallbackJsonParser(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    /**
     * Parses {@code rawResponse} into a validated {@link ChangePlan}.
     *
     * @throws IllegalArgumentException if no valid {@link ChangePlan} JSON can be extracted
     */
    public ChangePlan parse(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new IllegalArgumentException("LLM response must not be null or blank");
        }

        String trimmed = rawResponse.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            ChangePlan direct = tryParse(trimmed);
            if (direct != null) {
                return direct;
            }
        }

        Matcher fenceMatcher = FENCE_PATTERN.matcher(rawResponse);
        while (fenceMatcher.find()) {
            String block = fenceMatcher.group(1);
            ChangePlan fromBlock = tryParseCandidates(block);
            if (fromBlock != null) {
                return fromBlock;
            }
        }

        ChangePlan fromProse = tryParseCandidates(rawResponse);
        if (fromProse != null) {
            return fromProse;
        }

        throw new IllegalArgumentException("Failed to extract valid ChangePlan JSON from LLM response");
    }

    private ChangePlan tryParseCandidates(String text) {
        for (String candidate : extractJsonObjectCandidates(text)) {
            ChangePlan parsed = tryParse(candidate);
            if (parsed != null) {
                return parsed;
            }
        }
        return null;
    }

    private ChangePlan tryParse(String json) {
        try {
            ChangePlan plan = objectMapper.readValue(json, ChangePlan.class);
            if (plan == null || plan.targetEndpoint() == null || plan.targetEndpoint().isBlank()) {
                return null;
            }
            return plan;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    static List<String> extractJsonObjectCandidates(String text) {
        List<String> candidates = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return candidates;
        }

        int depth = 0;
        int startIndex = -1;
        boolean inString = false;
        boolean escaped = false;

        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (ch == '\\') {
                    escaped = true;
                } else if (ch == '"') {
                    inString = false;
                }
                continue;
            }

            if (ch == '"') {
                if (depth > 0) {
                    inString = true;
                }
            } else if (ch == '{') {
                if (depth == 0) {
                    startIndex = i;
                }
                depth++;
            } else if (ch == '}' && depth > 0) {
                depth--;
                if (depth == 0 && startIndex >= 0) {
                    candidates.add(text.substring(startIndex, i + 1));
                    startIndex = -1;
                }
            }
        }
        return candidates;
    }
}
