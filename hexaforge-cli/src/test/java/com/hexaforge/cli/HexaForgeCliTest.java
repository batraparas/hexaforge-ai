package com.hexaforge.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class HexaForgeCliTest {

    private static final ObjectMapper JSON_MAPPER = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    @Test
    void helpReturnsExitCodeZero() {
        CliOutput output = runCapturingOutput("--help");

        assertThat(output.exitCode()).isZero();
        assertThat(output.stdout())
            .contains("hexaforge")
            .contains("audit")
            .contains("suggest")
            .contains("verify")
            .contains("bench")
            .contains("apply");
    }

    @Test
    void auditDetectsViolationsInSampleLegacyOrderApi() {
        Path sampleTarget = resolveSampleTarget();
        CliOutput output = runCapturingOutput("audit", "--target", sampleTarget.toString());

        assertThat(output.exitCode()).isZero();
        assertThat(output.stdout())
            .contains("HexaForge Audit Summary")
            .contains("HEXAGONAL_LEAKAGE")
            .contains("N_PLUS_ONE_QUERY");
    }

    @Test
    void suggestBlocksRemoteHostInDefaultLocalOnlyMode() {
        Path sampleTarget = resolveSampleTarget();
        CliOutput output = runCapturingOutput(
            "suggest",
            "--target", sampleTarget.toString(),
            "--base-url", "https://api.openai.com"
        );

        assertThat(output.exitCode()).isEqualTo(1);
        assertThat(output.stderr()).contains("LOCAL_ONLY");
    }

    @Test
    void suggestSucceedsAgainstLocalOllamaStub() throws Exception {
        String planJson = """
            {
              "targetEndpoint": "/api/orders/{id}",
              "suggestions": [
                {
                  "id": "SUG-1",
                  "category": "QUERY_OPT",
                  "filePath": "src/main/java/OrderController.java",
                  "riskLevel": "LOW",
                  "whyItHelps": "Batch order item lookup",
                  "businessLogicNote": "Preserves exact JSON response",
                  "unifiedDiff": "--- a/OrderController.java\\n+++ b/OrderController.java\\n@@ -1 +1 @@\\n-old();\\n+new();"
                }
              ]
            }
            """;

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/chat", exchange -> {
            String response = JSON_MAPPER.writeValueAsString(
                Map.of("message", Map.of("role", "assistant", "content", planJson))
            );
            respondJson(exchange, 200, response, null);
        });
        server.start();

        try {
            Path sampleTarget = resolveSampleTarget();
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            CliOutput output = runCapturingOutput(
                "suggest",
                "--target", sampleTarget.toString(),
                "--endpoint", "/api/orders/{id}",
                "--base-url", baseUrl
            );

            assertThat(output.exitCode()).isZero();
            JsonNode root = JSON_MAPPER.readTree(output.stdout());
            assertThat(root.path("targetEndpoint").asString("")).isEqualTo("/api/orders/{id}");
            assertThat(root.path("suggestions")).hasSize(1);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void applyRejectsPathTraversalPatch() throws Exception {
        Path patchFile = tempDir.resolve("traversal.patch");
        Files.writeString(
            patchFile,
            """
            --- a/../../etc/passwd
            +++ b/../../etc/passwd
            @@ -1 +1 @@
            -root
            +hacked
            """,
            StandardCharsets.UTF_8
        );

        CliOutput output = runCapturingOutput(
            "apply",
            "--target", tempDir.toString(),
            "--diff-file", patchFile.toString()
        );

        assertThat(output.exitCode()).isEqualTo(1);
        assertThat(output.stderr()).contains("Patch validation rejected");
    }

    @Test
    void applyValidatesSafeUnifiedDiff() throws Exception {
        Path srcDir = tempDir.resolve("src/main/java");
        Files.createDirectories(srcDir);
        Path patchFile = tempDir.resolve("safe.patch");
        Files.writeString(
            patchFile,
            """
            --- a/src/main/java/OrderService.java
            +++ b/src/main/java/OrderService.java
            @@ -1 +1 @@
            -old();
            +new();
            """,
            StandardCharsets.UTF_8
        );

        CliOutput output = runCapturingOutput(
            "apply",
            "--target", tempDir.toString(),
            "--diff-file", patchFile.toString()
        );

        assertThat(output.exitCode()).isZero();
        assertThat(output.stdout()).contains("src/main/java/OrderService.java");
    }

    @Test
    void verifyDetectsDiffAndExitsOneWhenFailOnDiffEnabled() throws Exception {
        HttpServer baseline = startStubServer("{\"id\":1,\"total\":42.0}", "7", "false");
        HttpServer candidate = startStubServer("{\"id\":1,\"total\":99.0}", "2", "false");

        try {
            CliOutput output = runCapturingOutput(
                "verify",
                "--baseline", "http://127.0.0.1:" + baseline.getAddress().getPort(),
                "--candidate", "http://127.0.0.1:" + candidate.getAddress().getPort(),
                "--paths", "/api/orders/1"
            );

            assertThat(output.exitCode()).isEqualTo(1);
            assertThat(output.stdout()).contains("DIFF_DETECTED");
        } finally {
            baseline.stop(0);
            candidate.stop(0);
        }
    }

    @Test
    void benchRunsScenariosAndWritesMarkdownAndJsonReports() throws Exception {
        String body = "{\"id\":1,\"status\":\"CONFIRMED\"}";
        HttpServer baseline = startStubServer(body, "7", "false");
        HttpServer refactoredDb = startStubServer(body, "2", "false");
        HttpServer refactoredCache = startStubServer(body, "0", "true");

        try {
            Path mdOut = tempDir.resolve("out/benchmark-report.md");
            Path jsonOut = tempDir.resolve("out/benchmark-report.json");

            CliOutput output = runCapturingOutput(
                "bench",
                "--target", "legacy-order-api",
                "--baseline", "http://127.0.0.1:" + baseline.getAddress().getPort(),
                "--refactored-db", "http://127.0.0.1:" + refactoredDb.getAddress().getPort(),
                "--refactored-cache", "http://127.0.0.1:" + refactoredCache.getAddress().getPort(),
                "--paths", "/api/orders/1",
                "--warmup", "1",
                "--requests", "4",
                "--concurrency", "2",
                "--out", mdOut.toString(),
                "--json-out", jsonOut.toString()
            );

            assertThat(output.exitCode()).isZero();
            assertThat(mdOut).exists();
            assertThat(jsonOut).exists();
            assertThat(Files.readString(mdOut, StandardCharsets.UTF_8))
                .contains("legacy-order-api")
                .contains("PASS")
                .contains("baseline")
                .contains("refactored-db")
                .contains("refactored-cache");
            JsonNode json = JSON_MAPPER.readTree(Files.readString(jsonOut, StandardCharsets.UTF_8));
            assertThat(json.path("parityStatus").asString("")).isEqualTo("PASS");
            assertThat(json.path("scenarios")).hasSize(3);
        } finally {
            baseline.stop(0);
            refactoredDb.stop(0);
            refactoredCache.stop(0);
        }
    }

    private static Path resolveSampleTarget() {
        Path relative = Path.of("../samples/legacy-order-api");
        if (Files.isDirectory(relative)) {
            return relative;
        }
        return Path.of("samples/legacy-order-api");
    }

    private static HttpServer startStubServer(String body, String dbQueries, String cacheHit) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/orders/1", exchange ->
            respondJson(
                exchange,
                200,
                body,
                Map.of(
                    "X-HexaForge-Db-Queries", dbQueries,
                    "X-HexaForge-Cache-Hit", cacheHit
                )
            )
        );
        server.start();
        return server;
    }

    private static void respondJson(
        HttpExchange exchange,
        int status,
        String body,
        Map<String, String> extraHeaders
    ) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        if (extraHeaders != null) {
            extraHeaders.forEach((k, v) -> exchange.getResponseHeaders().set(k, v));
        }
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static CliOutput runCapturingOutput(String... args) {
        PrintStream origOut = System.out;
        PrintStream origErr = System.err;
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(errBuf, true, StandardCharsets.UTF_8));
            int code = HexaForgeCli.execute(args);
            return new CliOutput(
                code,
                outBuf.toString(StandardCharsets.UTF_8),
                errBuf.toString(StandardCharsets.UTF_8)
            );
        } finally {
            System.setOut(origOut);
            System.setErr(origErr);
        }
    }

    private record CliOutput(int exitCode, String stdout, String stderr) {
    }
}
