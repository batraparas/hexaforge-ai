package com.hexaforge.adapters.sandbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.hexaforge.core.model.JsonDiffEntry;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SemanticJsonDifferTest {

    private final SemanticJsonDiffer differ = new SemanticJsonDiffer();

    @Test
    void reorderedObjectKeysAndEquivalentNumbersPass() {
        String expected = """
            {
              "orderId": "ORD-1001",
              "total": 42.50,
              "active": true,
              "customer": {
                "tier": "GOLD",
                "id": 7
              }
            }
            """;
        String actual = """
            {
              "customer": {
                "id": 7.0,
                "tier": "GOLD"
              },
              "active": true,
              "total": 42.5,
              "orderId": "ORD-1001"
            }
            """;

        List<JsonDiffEntry> diffs = differ.diff(expected, actual);
        assertThat(diffs).isEmpty();
    }

    @Test
    void detectsNumericAndStringDrift() {
        String expected = """
            {"orderId": "ORD-1001", "total": 42.50, "status": "CONFIRMED"}
            """;
        String actual = """
            {"orderId": "ORD-1001", "total": 43.00, "status": "PENDING"}
            """;

        List<JsonDiffEntry> diffs = differ.diff(expected, actual);
        assertThat(diffs)
            .extracting(JsonDiffEntry::jsonPath, JsonDiffEntry::diffType)
            .containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("$.total", "VALUE_MISMATCH"),
                org.assertj.core.groups.Tuple.tuple("$.status", "VALUE_MISMATCH")
            );
    }

    @Test
    void detectsNestedMissingExtraTypeAndArraySizeDiffs() {
        String expected = """
            {
              "customer": {"id": 1, "legacyNote": "keep"},
              "items": [1, 2],
              "flag": true
            }
            """;
        String actual = """
            {
              "customer": {"id": 1, "addedField": "surprise"},
              "items": [1, 2, 3],
              "flag": "true"
            }
            """;

        List<JsonDiffEntry> diffs = differ.diff(expected, actual);
        assertThat(diffs)
            .extracting(JsonDiffEntry::jsonPath, JsonDiffEntry::diffType)
            .containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("$.customer.legacyNote", "MISSING"),
                org.assertj.core.groups.Tuple.tuple("$.customer.addedField", "EXTRA"),
                org.assertj.core.groups.Tuple.tuple("$.items", "SIZE_MISMATCH"),
                org.assertj.core.groups.Tuple.tuple("$.flag", "TYPE_MISMATCH")
            );
    }

    @Test
    void ignoresAllowlistedVolatileJsonPaths() {
        String expected = """
            {
              "orderId": "ORD-1001",
              "timestamp": "2026-01-01T00:00:00Z",
              "items": [
                {"sku": "SKU-1", "traceId": "aaa"}
              ]
            }
            """;
        String actual = """
            {
              "orderId": "ORD-1001",
              "timestamp": "2026-12-23T18:00:00Z",
              "items": [
                {"sku": "SKU-1", "traceId": "bbb"}
              ]
            }
            """;

        List<JsonDiffEntry> diffs = differ.diff(
            expected,
            actual,
            Set.of("$.timestamp", "$.items[*].traceId")
        );
        assertThat(diffs).isEmpty();
    }

    @Test
    void fallsBackToExactStringComparisonForNonJson() {
        assertThat(differ.diff("plain-text-ok", "plain-text-ok")).isEmpty();

        List<JsonDiffEntry> textDiffs = differ.diff("plain-text-1", "plain-text-2");
        assertThat(textDiffs).hasSize(1);
        assertThat(textDiffs.get(0)).isEqualTo(
            new JsonDiffEntry("$", "plain-text-1", "plain-text-2", "VALUE_MISMATCH")
        );

        List<JsonDiffEntry> mixedDiffs = differ.diff("{\"a\":1}", "not-json");
        assertThat(mixedDiffs).hasSize(1);
        assertThat(mixedDiffs.get(0).diffType()).isEqualTo("VALUE_MISMATCH");
    }
}
