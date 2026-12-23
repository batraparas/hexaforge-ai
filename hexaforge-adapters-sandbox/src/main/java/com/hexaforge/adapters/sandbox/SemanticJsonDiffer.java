package com.hexaforge.adapters.sandbox;

import com.hexaforge.core.model.JsonDiffEntry;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Compares two JSON payloads structurally while ignoring object key ordering and
 * skipping allowlisted volatile JSON paths. Falls back to exact string comparison
 * when either payload is not valid JSON.
 */
public class SemanticJsonDiffer {

    private static final Pattern SIMPLE_KEY_PATTERN = Pattern.compile("[a-zA-Z_][a-zA-Z0-9_-]*");
    private static final Pattern INDEX_SEGMENT_PATTERN = Pattern.compile("\\[\\d+]");

    private final ObjectMapper objectMapper;

    public SemanticJsonDiffer() {
        this(
            JsonMapper.builder()
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .build()
        );
    }

    public SemanticJsonDiffer(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    public List<JsonDiffEntry> diff(String expectedBody, String actualBody) {
        return diff(expectedBody, actualBody, Set.of());
    }

    public List<JsonDiffEntry> diff(
        String expectedBody,
        String actualBody,
        Set<String> allowedVolatileJsonPaths
    ) {
        Set<String> allowed = allowedVolatileJsonPaths == null
            ? Set.of()
            : Set.copyOf(allowedVolatileJsonPaths);

        if (isAllowedPath("$", allowed)) {
            return List.of();
        }

        JsonNode expectedNode = tryParseJson(expectedBody);
        JsonNode actualNode = tryParseJson(actualBody);

        if (expectedNode == null || actualNode == null) {
            if (Objects.equals(expectedBody, actualBody)) {
                return List.of();
            }
            return List.of(new JsonDiffEntry("$", expectedBody, actualBody, "VALUE_MISMATCH"));
        }

        List<JsonDiffEntry> diffs = new ArrayList<>();
        compareNodes("$", expectedNode, actualNode, allowed, diffs);
        return List.copyOf(diffs);
    }

    private JsonNode tryParseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            return (node == null || node.isMissingNode()) ? null : node;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private void compareNodes(
        String path,
        JsonNode expected,
        JsonNode actual,
        Set<String> allowed,
        List<JsonDiffEntry> diffs
    ) {
        if (isAllowedPath(path, allowed)) {
            return;
        }

        if (expected.isNull() && actual.isNull()) {
            return;
        }

        if (expected.isObject() && actual.isObject()) {
            compareObjects(path, expected, actual, allowed, diffs);
            return;
        }

        if (expected.isArray() && actual.isArray()) {
            compareArrays(path, expected, actual, allowed, diffs);
            return;
        }

        if (expected.isNumber() && actual.isNumber()) {
            if (!numbersEqual(expected, actual)) {
                diffs.add(new JsonDiffEntry(path, expected.toString(), actual.toString(), "VALUE_MISMATCH"));
            }
            return;
        }

        if (expected.isBoolean() && actual.isBoolean()) {
            if (expected.booleanValue() != actual.booleanValue()) {
                diffs.add(new JsonDiffEntry(path, expected.toString(), actual.toString(), "VALUE_MISMATCH"));
            }
            return;
        }

        if (expected.isString() && actual.isString()) {
            if (!Objects.equals(expected.asString(), actual.asString())) {
                diffs.add(new JsonDiffEntry(path, expected.asString(), actual.asString(), "VALUE_MISMATCH"));
            }
            return;
        }

        diffs.add(new JsonDiffEntry(path, formatNode(expected), formatNode(actual), "TYPE_MISMATCH"));
    }

    private void compareObjects(
        String path,
        JsonNode expected,
        JsonNode actual,
        Set<String> allowed,
        List<JsonDiffEntry> diffs
    ) {
        TreeSet<String> allKeys = new TreeSet<>(expected.propertyNames());
        allKeys.addAll(actual.propertyNames());

        for (String key : allKeys) {
            String childPath = appendObjectKey(path, key);
            if (isAllowedPath(childPath, allowed)) {
                continue;
            }
            boolean inExpected = expected.has(key);
            boolean inActual = actual.has(key);
            if (inExpected && !inActual) {
                diffs.add(new JsonDiffEntry(childPath, formatNode(expected.get(key)), null, "MISSING"));
            } else if (!inExpected && inActual) {
                diffs.add(new JsonDiffEntry(childPath, null, formatNode(actual.get(key)), "EXTRA"));
            } else {
                compareNodes(childPath, expected.get(key), actual.get(key), allowed, diffs);
            }
        }
    }

    private void compareArrays(
        String path,
        JsonNode expected,
        JsonNode actual,
        Set<String> allowed,
        List<JsonDiffEntry> diffs
    ) {
        if (expected.size() != actual.size()) {
            diffs.add(new JsonDiffEntry(
                path,
                String.valueOf(expected.size()),
                String.valueOf(actual.size()),
                "SIZE_MISMATCH"
            ));
        }

        int commonSize = Math.min(expected.size(), actual.size());
        for (int i = 0; i < commonSize; i++) {
            compareNodes(path + "[" + i + "]", expected.get(i), actual.get(i), allowed, diffs);
        }
    }

    private static boolean numbersEqual(JsonNode expected, JsonNode actual) {
        try {
            BigDecimal left = expected.decimalValue();
            BigDecimal right = actual.decimalValue();
            return left.compareTo(right) == 0;
        } catch (ArithmeticException | NumberFormatException ex) {
            return Double.compare(expected.doubleValue(), actual.doubleValue()) == 0;
        }
    }

    private static boolean isAllowedPath(String path, Set<String> allowed) {
        if (allowed.isEmpty()) {
            return false;
        }
        if (allowed.contains(path)) {
            return true;
        }
        String wildcardPath = INDEX_SEGMENT_PATTERN.matcher(path).replaceAll("[*]");
        return !wildcardPath.equals(path) && allowed.contains(wildcardPath);
    }

    private static String appendObjectKey(String basePath, String key) {
        if (SIMPLE_KEY_PATTERN.matcher(key).matches()) {
            return basePath + "." + key;
        }
        return basePath + "['" + key.replace("'", "\\'") + "']";
    }

    private static String formatNode(JsonNode node) {
        if (node == null) {
            return null;
        }
        return node.isString() ? node.asString() : node.toString();
    }
}
