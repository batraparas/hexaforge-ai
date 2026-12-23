package com.hexaforge.adapters.ai.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hexaforge.core.model.ChangePlan;
import org.junit.jupiter.api.Test;

class FallbackJsonParserTest {

    private static final String VALID_JSON = """
        {
          "targetEndpoint": "/api/orders/{id}",
          "suggestions": [
            {
              "id": "SUG-1",
              "category": "N_PLUS_ONE_QUERY",
              "filePath": "src/main/java/OrderService.java",
              "riskLevel": "LOW",
              "whyItHelps": "Replaces loop query with batched lookup",
              "businessLogicNote": "Returns identical order items in same sequence",
              "unifiedDiff": "--- a/OrderService.java\\n+++ b/OrderService.java\\n@@ -1,1 +1,1 @@\\n-for (Item i : items) { load(i); }\\n+loadBatch(items);"
            }
          ]
        }
        """;

    private final FallbackJsonParser parser = new FallbackJsonParser();

    @Test
    void parsesRawJson() {
        ChangePlan plan = parser.parse(VALID_JSON);

        assertThat(plan.targetEndpoint()).isEqualTo("/api/orders/{id}");
        assertThat(plan.suggestions()).hasSize(1);
        assertThat(plan.suggestions().get(0).id()).isEqualTo("SUG-1");
        assertThat(plan.suggestions().get(0).unifiedDiff()).contains("loadBatch(items)");
    }

    @Test
    void parsesMarkdownFencedJson() {
        String fenced = """
            Here is the refactoring plan:
            ```json
            %s
            ```
            """.formatted(VALID_JSON);

        ChangePlan plan = parser.parse(fenced);
        assertThat(plan.targetEndpoint()).isEqualTo("/api/orders/{id}");
        assertThat(plan.suggestions()).hasSize(1);
    }

    @Test
    void parsesProseWrappedJsonEvenWithBracesInProseAndDiff() {
        String prose = """
            I reviewed {OrderController} and {OrderService}.
            Below is the structured output:
            %s
            Let me know if you want to apply this patch.
            """.formatted(VALID_JSON);

        ChangePlan plan = parser.parse(prose);
        assertThat(plan.targetEndpoint()).isEqualTo("/api/orders/{id}");
        assertThat(plan.suggestions()).hasSize(1);
        assertThat(plan.suggestions().get(0).category()).isEqualTo("N_PLUS_ONE_QUERY");
    }

    @Test
    void rejectsInvalidOrIncompleteResponses() {
        assertThatThrownBy(() -> parser.parse("No JSON here at all"))
            .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> parser.parse("{\"status\":\"ok\"}"))
            .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> parser.parse("   "))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
