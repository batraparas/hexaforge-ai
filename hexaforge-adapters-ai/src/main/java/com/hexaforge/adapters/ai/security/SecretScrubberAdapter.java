package com.hexaforge.adapters.ai.security;

import com.hexaforge.core.model.RedactionResult;
import com.hexaforge.core.port.out.SecretScrubberPort;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic regex and optional Shannon-entropy scrubber for secrets, credentials, and PII.
 */
public class SecretScrubberAdapter implements SecretScrubberPort {

    private static final String REDACTED_PREFIX = "[REDACTED_";
    private static final double HIGH_ENTROPY_THRESHOLD = 3.8d;
    private static final int HIGH_ENTROPY_MIN_LENGTH = 20;

    private static final Pattern BEARER_PATTERN = Pattern.compile(
        "(?i)\\bBearer\\s+[A-Za-z0-9\\-._~+/]+=*"
    );
    private static final Pattern JWT_PATTERN = Pattern.compile(
        "\\beyJ[A-Za-z0-9_-]*\\.eyJ[A-Za-z0-9_-]*\\.[A-Za-z0-9_-]+\\b"
    );
    private static final Pattern API_KEY_PATTERN = Pattern.compile(
        "(?<![A-Za-z0-9_])(?:sk-[A-Za-z0-9_-]{12,}|ghp_[A-Za-z0-9]{16,}|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{20,}|xox[baprs]-[A-Za-z0-9-]{10,})(?![A-Za-z0-9_])"
    );
    private static final Pattern JDBC_URL_PATTERN = Pattern.compile(
        "(?i)\\bjdbc:[a-z0-9:]+://[^\\s\"';]+"
    );
    private static final Pattern PASSWORD_ASSIGNMENT_PATTERN = Pattern.compile(
        "(?i)((?:[\"']?)\\b(?:password|passwd|pwd|secret|api_key|apikey|client_secret|access_token)\\b(?:[\"']?)\\s*[:=]\\s*)(?:\"([^\"\\r\\n]+)\"|'([^'\\r\\n]+)'|([^\\s\"',;}\\])(]+))"
    );
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
        "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b"
    );
    private static final Pattern SQL_CLAUSE_PATTERN = Pattern.compile(
        "(?i)\\bVALUES\\s*\\([^\"`;)]*\\)|\\bWHERE\\b[^\"`;\\r\\n]*|\\bSET\\s+[A-Za-z_][A-Za-z0-9_.]*\\s*=[^\"`;\\r\\n]*"
    );
    private static final Pattern SQL_SINGLE_QUOTED_PATTERN = Pattern.compile(
        "'([^'\\r\\n]+)'"
    );
    private static final Pattern QUOTED_TOKEN_PATTERN = Pattern.compile(
        "([\"'])([^\\s\"']{20,})\\1"
    );
    private static final Pattern ASSIGNED_TOKEN_PATTERN = Pattern.compile(
        "([:=]\\s*)([A-Za-z0-9+/=_.-]{20,})"
    );
    private static final Pattern JAVA_PACKAGE_OR_CLASS_PATTERN = Pattern.compile(
        "^[a-z_][a-z0-9_]*(\\.[a-zA-Z0-9_$]+)+$"
    );
    private static final Pattern LOWERCASE_SLASH_PATH_PATTERN = Pattern.compile(
        "^[a-z0-9_.-]+(?:/[a-z0-9_.-]+){2,}$"
    );

    @Override
    public RedactionResult scrub(String input, boolean strict) {
        if (input == null || input.isEmpty()) {
            return new RedactionResult("", 0, List.of());
        }

        String current = input;
        int totalReplacements = 0;
        Set<String> matchedRules = new LinkedHashSet<>();

        RuleOutcome outcome;

        outcome = replaceSimple(current, BEARER_PATTERN, "[REDACTED_BEARER]", "BEARER_TOKEN");
        current = outcome.text;
        totalReplacements += outcome.count;
        if (outcome.count > 0) {
            matchedRules.add("BEARER_TOKEN");
        }

        outcome = replaceSimple(current, JWT_PATTERN, "[REDACTED_JWT]", "JWT");
        current = outcome.text;
        totalReplacements += outcome.count;
        if (outcome.count > 0) {
            matchedRules.add("JWT");
        }

        outcome = replaceSimple(current, API_KEY_PATTERN, "[REDACTED_API_KEY]", "API_KEY");
        current = outcome.text;
        totalReplacements += outcome.count;
        if (outcome.count > 0) {
            matchedRules.add("API_KEY");
        }

        outcome = replaceSimple(current, JDBC_URL_PATTERN, "[REDACTED_JDBC_URL]", "JDBC_URL");
        current = outcome.text;
        totalReplacements += outcome.count;
        if (outcome.count > 0) {
            matchedRules.add("JDBC_URL");
        }

        outcome = replacePasswordAssignments(current);
        current = outcome.text;
        totalReplacements += outcome.count;
        if (outcome.count > 0) {
            matchedRules.add("PASSWORD_ASSIGNMENT");
        }

        outcome = replaceSimple(current, EMAIL_PATTERN, "[REDACTED_EMAIL]", "EMAIL");
        current = outcome.text;
        totalReplacements += outcome.count;
        if (outcome.count > 0) {
            matchedRules.add("EMAIL");
        }

        outcome = replaceSqlLiterals(current);
        current = outcome.text;
        totalReplacements += outcome.count;
        if (outcome.count > 0) {
            matchedRules.add("SQL_LITERAL");
        }

        if (strict) {
            outcome = replaceHighEntropy(current);
            current = outcome.text;
            totalReplacements += outcome.count;
            if (outcome.count > 0) {
                matchedRules.add("HIGH_ENTROPY");
            }
        }

        return new RedactionResult(current, totalReplacements, new ArrayList<>(matchedRules));
    }

    private static RuleOutcome replaceSimple(
        String text,
        Pattern pattern,
        String placeholder,
        String ruleName
    ) {
        Matcher matcher = pattern.matcher(text);
        StringBuilder sb = new StringBuilder();
        int count = 0;
        while (matcher.find()) {
            String matched = matcher.group();
            if (matched.contains(REDACTED_PREFIX)) {
                continue;
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(placeholder));
            count++;
        }
        matcher.appendTail(sb);
        return new RuleOutcome(count == 0 ? text : sb.toString(), count);
    }

    private static RuleOutcome replacePasswordAssignments(String text) {
        Matcher matcher = PASSWORD_ASSIGNMENT_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder();
        int count = 0;
        while (matcher.find()) {
            String prefix = matcher.group(1);
            String doubleQuoted = matcher.group(2);
            String singleQuoted = matcher.group(3);
            String unquoted = matcher.group(4);

            String value;
            String replacementValue;
            if (doubleQuoted != null) {
                value = doubleQuoted;
                replacementValue = "\"[REDACTED_PASSWORD]\"";
            } else if (singleQuoted != null) {
                value = singleQuoted;
                replacementValue = "'[REDACTED_PASSWORD]'";
            } else {
                value = unquoted;
                replacementValue = "[REDACTED_PASSWORD]";
            }

            if (shouldSkipPasswordValue(value, unquoted != null, text, matcher.end())) {
                continue;
            }

            matcher.appendReplacement(sb, Matcher.quoteReplacement(prefix + replacementValue));
            count++;
        }
        matcher.appendTail(sb);
        return new RuleOutcome(count == 0 ? text : sb.toString(), count);
    }

    private static boolean shouldSkipPasswordValue(
        String value,
        boolean unquoted,
        String fullText,
        int matchEnd
    ) {
        if (value == null || value.isEmpty() || value.contains(REDACTED_PREFIX)) {
            return true;
        }
        if (unquoted) {
            String lower = value.toLowerCase(Locale.ROOT);
            if (lower.equals("null") || lower.equals("true") || lower.equals("false")) {
                return true;
            }
            if (matchEnd < fullText.length() && fullText.charAt(matchEnd) == '(') {
                return true;
            }
        }
        return false;
    }

    private static RuleOutcome replaceSqlLiterals(String text) {
        Matcher clauseMatcher = SQL_CLAUSE_PATTERN.matcher(text);
        StringBuilder outer = new StringBuilder();
        int totalCount = 0;
        while (clauseMatcher.find()) {
            String clause = clauseMatcher.group();
            Matcher literalMatcher = SQL_SINGLE_QUOTED_PATTERN.matcher(clause);
            StringBuilder inner = new StringBuilder();
            int clauseCount = 0;
            while (literalMatcher.find()) {
                String value = literalMatcher.group(1);
                if (value.contains(REDACTED_PREFIX)) {
                    continue;
                }
                literalMatcher.appendReplacement(inner, Matcher.quoteReplacement("'[REDACTED_SQL_LITERAL]'"));
                clauseCount++;
            }
            literalMatcher.appendTail(inner);
            if (clauseCount > 0) {
                clauseMatcher.appendReplacement(outer, Matcher.quoteReplacement(inner.toString()));
                totalCount += clauseCount;
            }
        }
        clauseMatcher.appendTail(outer);
        return new RuleOutcome(totalCount == 0 ? text : outer.toString(), totalCount);
    }

    private static RuleOutcome replaceHighEntropy(String text) {
        int count = 0;

        Matcher quotedMatcher = QUOTED_TOKEN_PATTERN.matcher(text);
        StringBuilder quotedSb = new StringBuilder();
        while (quotedMatcher.find()) {
            String quote = quotedMatcher.group(1);
            String token = quotedMatcher.group(2);
            if (isHighEntropySecret(token)) {
                quotedMatcher.appendReplacement(
                    quotedSb,
                    Matcher.quoteReplacement(quote + "[REDACTED_HIGH_ENTROPY]" + quote)
                );
                count++;
            }
        }
        quotedMatcher.appendTail(quotedSb);
        String afterQuoted = count == 0 ? text : quotedSb.toString();

        Matcher assignedMatcher = ASSIGNED_TOKEN_PATTERN.matcher(afterQuoted);
        StringBuilder assignedSb = new StringBuilder();
        int assignedCount = 0;
        while (assignedMatcher.find()) {
            String prefix = assignedMatcher.group(1);
            String token = assignedMatcher.group(2);
            if (isHighEntropySecret(token)) {
                assignedMatcher.appendReplacement(
                    assignedSb,
                    Matcher.quoteReplacement(prefix + "[REDACTED_HIGH_ENTROPY]")
                );
                assignedCount++;
            }
        }
        assignedMatcher.appendTail(assignedSb);
        count += assignedCount;
        String finalResult = assignedCount == 0 ? afterQuoted : assignedSb.toString();

        return new RuleOutcome(finalResult, count);
    }

    private static boolean isHighEntropySecret(String token) {
        if (token == null || token.length() < HIGH_ENTROPY_MIN_LENGTH || token.contains(REDACTED_PREFIX)) {
            return false;
        }
        String lower = token.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return false;
        }
        if (JAVA_PACKAGE_OR_CLASS_PATTERN.matcher(token).matches()) {
            return false;
        }
        if (isLikelyFileOrEndpointPath(token, lower)) {
            return false;
        }
        return shannonEntropy(token) >= HIGH_ENTROPY_THRESHOLD;
    }

    private static boolean isLikelyFileOrEndpointPath(String token, String lower) {
        if (lower.startsWith("/") || lower.startsWith("./") || lower.startsWith("src/")
            || lower.startsWith("samples/") || lower.startsWith("docs/")
            || lower.startsWith("hexaforge-")) {
            return true;
        }
        if (lower.endsWith(".java") || lower.endsWith(".xml") || lower.endsWith(".yml")
            || lower.endsWith(".yaml") || lower.endsWith(".json") || lower.endsWith(".md")
            || lower.endsWith(".properties") || lower.endsWith(".txt") || lower.endsWith(".sql")) {
            return true;
        }
        return LOWERCASE_SLASH_PATH_PATTERN.matcher(token).matches();
    }

    static double shannonEntropy(String value) {
        Map<Character, Integer> frequencies = new HashMap<>();
        for (int i = 0; i < value.length(); i++) {
            frequencies.merge(value.charAt(i), 1, Integer::sum);
        }
        double length = value.length();
        double entropy = 0.0d;
        for (int freq : frequencies.values()) {
            double p = freq / length;
            entropy -= p * (Math.log(p) / Math.log(2.0d));
        }
        return entropy;
    }

    private record RuleOutcome(String text, int count) {
    }
}
