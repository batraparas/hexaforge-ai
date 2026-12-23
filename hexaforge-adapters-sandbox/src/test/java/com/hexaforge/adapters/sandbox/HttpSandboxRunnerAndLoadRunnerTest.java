package com.hexaforge.adapters.sandbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.hexaforge.core.model.BenchmarkScenarioResult;
import com.hexaforge.core.model.JsonDiffEntry;
import com.hexaforge.core.model.ParityStatus;
import com.hexaforge.core.model.VerificationResult;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HttpSandboxRunnerAndLoadRunnerTest {

    private HttpServer baselineServer;
    private HttpServer candidateServer;
    private URI baselineBaseUrl;
    private URI candidateBaseUrl;

    @BeforeEach
    void setUpServers() throws IOException {
        baselineServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        candidateServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        // 1. Matching semantic payload (reordered keys)
        baselineServer.createContext("/api/orders/1001", exchange ->
            respondJson(
                exchange,
                200,
                """
                {"orderId":"1001","total":125.50,"items":[{"sku":"A1","qty":2}]}
                """,
                "7",
                "false"
            )
        );
        candidateServer.createContext("/api/orders/1001", exchange ->
            respondJson(
                exchange,
                200,
                """
                {"items":[{"qty":2,"sku":"A1"}],"total":125.5,"orderId":"1001"}
                """,
                "2",
                "false"
            )
        );

        // 2. Semantic drift payload
        baselineServer.createContext("/api/orders/drift", exchange ->
            respondJson(exchange, 200, "{\"orderId\":\"drift\",\"total\":100.00}", null, null)
        );
        candidateServer.createContext("/api/orders/drift", exchange ->
            respondJson(exchange, 200, "{\"orderId\":\"drift\",\"total\":99.00}", null, null)
        );

        // 3. Volatile timestamp payload
        baselineServer.createContext("/api/orders/volatile", exchange ->
            respondJson(
                exchange,
                200,
                "{\"orderId\":\"1002\",\"timestamp\":\"2026-01-01T00:00:00Z\"}",
                null,
                null
            )
        );
        candidateServer.createContext("/api/orders/volatile", exchange ->
            respondJson(
                exchange,
                200,
                "{\"orderId\":\"1002\",\"timestamp\":\"2026-12-23T18:30:00Z\"}",
                null,
                null
            )
        );

        // 4. Load runner endpoint with alternating cache hits
        AtomicInteger counter = new AtomicInteger();
        candidateServer.createContext("/api/orders/bench", exchange -> {
            int n = counter.incrementAndGet();
            try {
                Thread.sleep(5);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            boolean hit = (n % 2 == 0);
            respondJson(
                exchange,
                200,
                "{\"orderId\":\"bench\"}",
                hit ? "0" : "2",
                hit ? "true" : "false"
            );
        });

        baselineServer.start();
        candidateServer.start();

        baselineBaseUrl = URI.create("http://127.0.0.1:" + baselineServer.getAddress().getPort());
        candidateBaseUrl = URI.create("http://127.0.0.1:" + candidateServer.getAddress().getPort());
    }

    @AfterEach
    void tearDownServers() {
        if (baselineServer != null) {
            baselineServer.stop(0);
        }
        if (candidateServer != null) {
            candidateServer.stop(0);
        }
    }

    @Test
    void passesWhenEndpointsMatchSemantically() {
        HttpSandboxRunner runner = new HttpSandboxRunner();

        VerificationResult result = runner.verifyParity(
            baselineBaseUrl,
            candidateBaseUrl,
            List.of("/api/orders/1001"),
            Set.of()
        );

        assertThat(result.status()).isEqualTo(ParityStatus.PASS);
        assertThat(result.isSafeToApply()).isTrue();
        assertThat(result.totalRequests()).isEqualTo(1);
        assertThat(result.matchedRequests()).isEqualTo(1);
        assertThat(result.diffs()).isEmpty();
    }

    @Test
    void detectsSemanticDriftAndBlocksAutoApply() {
        HttpSandboxRunner runner = new HttpSandboxRunner();

        VerificationResult result = runner.verifyParity(
            baselineBaseUrl,
            candidateBaseUrl,
            List.of("/api/orders/drift"),
            Set.of()
        );

        assertThat(result.status()).isEqualTo(ParityStatus.DIFF_DETECTED);
        assertThat(result.isSafeToApply()).isFalse();
        assertThat(result.matchedRequests()).isZero();
        assertThat(result.diffs())
            .extracting(JsonDiffEntry::jsonPath, JsonDiffEntry::diffType)
            .containsExactly(org.assertj.core.groups.Tuple.tuple("$.total", "VALUE_MISMATCH"));
    }

    @Test
    void passesWhenVolatileTimestampIsAllowlisted() {
        HttpSandboxRunner runner = new HttpSandboxRunner();

        VerificationResult result = runner.verifyParity(
            baselineBaseUrl,
            candidateBaseUrl,
            List.of("/api/orders/volatile"),
            Set.of("$.timestamp")
        );

        assertThat(result.status()).isEqualTo(ParityStatus.PASS);
        assertThat(result.isSafeToApply()).isTrue();
        assertThat(result.diffs()).isEmpty();
    }

    @Test
    void failsClosedOnIoError() {
        HttpSandboxRunner runner = new HttpSandboxRunner();
        URI unreachable = URI.create("http://127.0.0.1:1");

        VerificationResult result = runner.verifyParity(
            baselineBaseUrl,
            unreachable,
            List.of("/api/orders/1001"),
            Set.of()
        );

        assertThat(result.status()).isEqualTo(ParityStatus.ERROR);
        assertThat(result.isSafeToApply()).isFalse();
    }

    @Test
    void loadRunnerComputesLatencyRpsDbQueriesAndCacheHitRatio() {
        HttpLoadRunner loadRunner = new HttpLoadRunner();

        BenchmarkScenarioResult result = loadRunner.runScenario(
            "refactored-cache",
            candidateBaseUrl,
            List.of("/api/orders/bench"),
            2,
            10,
            4
        );

        assertThat(result.scenario()).isEqualTo("refactored-cache");
        assertThat(result.requests()).isEqualTo(10);
        assertThat(result.p50Ms()).isPositive();
        assertThat(result.p95Ms()).isGreaterThanOrEqualTo(result.p50Ms());
        assertThat(result.p99Ms()).isGreaterThanOrEqualTo(result.p95Ms());
        assertThat(result.avgMs()).isPositive();
        assertThat(result.rps()).isPositive();
        assertThat(result.dbQueryCount()).isEqualTo(1);
        assertThat(result.cacheHitRatio()).isEqualTo(0.5);
    }

    private static void respondJson(
        com.sun.net.httpserver.HttpExchange exchange,
        int statusCode,
        String body,
        String dbQueriesHeader,
        String cacheHitHeader
    ) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        if (dbQueriesHeader != null) {
            exchange.getResponseHeaders().set(HttpLoadRunner.HEADER_DB_QUERIES, dbQueriesHeader);
        }
        if (cacheHitHeader != null) {
            exchange.getResponseHeaders().set(HttpLoadRunner.HEADER_CACHE_HIT, cacheHitHeader);
        }
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
