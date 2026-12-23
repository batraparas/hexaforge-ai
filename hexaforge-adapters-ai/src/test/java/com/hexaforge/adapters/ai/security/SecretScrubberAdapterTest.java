package com.hexaforge.adapters.ai.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.hexaforge.core.model.RedactionResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class SecretScrubberAdapterTest {

    private final SecretScrubberAdapter scrubber = new SecretScrubberAdapter();

    @Test
    void masksAllKnownSecretAndPiiPatternsDeterministically() {
        String bearerToken = "tok_live_9876543210abcdef";
        String jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyLTQyIn0.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c";
        String openAiKey = "sk-proj-TestKey1234567890abcdef";
        String githubKey = "ghp_1234567890abcdefABCDEF1234";
        String awsKey = "AKIAIOSFODNN7EXAMPLE";
        String googleKey = "AIzaSyA1234567890abcdefghijklmnop";
        String slackKey = "xoxb-123456789012-abcdef123456";
        String jdbcUrl = "jdbc:postgresql://prod-db.internal:5432/orders?ssl=true";
        String dbPass = "SuperSecretDbPass99!";
        String email = "alice.developer@corp.example.com";
        String ssn = "123-45-6789";

        String payload = String.join("\n",
            "Authorization: Bearer " + bearerToken,
            "jwt_header=" + jwt,
            "openai=" + openAiKey,
            "github=" + githubKey,
            "aws=" + awsKey,
            "google=" + googleKey,
            "slack=" + slackKey,
            "url=\"" + jdbcUrl + "\"",
            "password=\"" + dbPass + "\"",
            "contact=" + email,
            "SELECT * FROM customers WHERE ssn = '" + ssn + "'",
            "INSERT INTO audit (id, note) VALUES ('42', 'confidential-note')"
        );

        RedactionResult result = scrubber.scrub(payload, false);

        assertThat(result.redactedText())
            .contains("[REDACTED_BEARER]")
            .contains("[REDACTED_JWT]")
            .contains("[REDACTED_API_KEY]")
            .contains("[REDACTED_JDBC_URL]")
            .contains("[REDACTED_PASSWORD]")
            .contains("[REDACTED_EMAIL]")
            .contains("WHERE ssn = '[REDACTED_SQL_LITERAL]'")
            .contains("VALUES ('[REDACTED_SQL_LITERAL]', '[REDACTED_SQL_LITERAL]')");

        for (String rawSecret : List.of(
            bearerToken, jwt, openAiKey, githubKey, awsKey, googleKey, slackKey,
            jdbcUrl, dbPass, email, ssn, "confidential-note"
        )) {
            assertThat(result.redactedText()).doesNotContain(rawSecret);
        }

        assertThat(result.replacementCount()).isGreaterThanOrEqualTo(13);
        assertThat(result.matchedRuleNames()).containsExactlyInAnyOrder(
            "BEARER_TOKEN",
            "JWT",
            "API_KEY",
            "JDBC_URL",
            "PASSWORD_ASSIGNMENT",
            "EMAIL",
            "SQL_LITERAL"
        );
    }

    @Test
    void strictModeMasksHighEntropySecretsWhilePreservingJavaPackageAndPaths() {
        String highEntropy = "Ab9xK2mPqR7vTz4wN8yL3cHj5dFg";
        String input = """
            package com.hexaforge.core.service;
            String path = "samples/legacy-order-api/src/main/java/OrderService.java";
            String customAuth = "%s";
            """.formatted(highEntropy);

        RedactionResult nonStrict = scrubber.scrub(input, false);
        assertThat(nonStrict.redactedText()).contains(highEntropy);
        assertThat(nonStrict.matchedRuleNames()).doesNotContain("HIGH_ENTROPY");

        RedactionResult strict = scrubber.scrub(input, true);
        assertThat(strict.redactedText())
            .doesNotContain(highEntropy)
            .contains("[REDACTED_HIGH_ENTROPY]")
            .contains("com.hexaforge.core.service")
            .contains("samples/legacy-order-api/src/main/java/OrderService.java");
        assertThat(strict.matchedRuleNames()).contains("HIGH_ENTROPY");
        assertThat(strict.replacementCount()).isEqualTo(1);
    }
}
