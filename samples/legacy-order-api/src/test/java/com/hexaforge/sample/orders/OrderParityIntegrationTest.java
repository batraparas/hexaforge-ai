package com.hexaforge.sample.orders;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"hexaforge.sample.mode=baseline", "hexaforge.sample.latency-scale=0.1"})
class OrderParityIntegrationTest {

  @LocalServerPort private int port;

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @Test
  void allModesReturnByteForByteIdenticalJsonAndExpectedHeaders() throws Exception {
    for (String orderId : List.of("ORD-1001", "ORD-1002", "ORD-1003")) {
      HttpResponse<String> defaultResp = get("/api/orders/" + orderId);
      HttpResponse<String> baselineResp = get("/api/v1/baseline/orders/" + orderId);
      HttpResponse<String> dbResp = get("/api/v1/refactored-db/orders/" + orderId);
      HttpResponse<String> cacheMissResp = get("/api/v1/refactored-cache/orders/" + orderId);
      HttpResponse<String> cacheHitResp = get("/api/v1/refactored-cache/orders/" + orderId);

      assertThat(defaultResp.statusCode()).isEqualTo(200);
      assertThat(baselineResp.statusCode()).isEqualTo(200);
      assertThat(dbResp.statusCode()).isEqualTo(200);
      assertThat(cacheMissResp.statusCode()).isEqualTo(200);
      assertThat(cacheHitResp.statusCode()).isEqualTo(200);

      assertThat(dbResp.body()).isEqualTo(baselineResp.body());
      assertThat(cacheMissResp.body()).isEqualTo(baselineResp.body());
      assertThat(cacheHitResp.body()).isEqualTo(baselineResp.body());
      assertThat(defaultResp.body()).isEqualTo(baselineResp.body());

      assertThat(header(baselineResp, "X-HexaForge-Mode")).isEqualTo("baseline");
      assertThat(header(dbResp, "X-HexaForge-Mode")).isEqualTo("refactored-db");
      assertThat(header(cacheHitResp, "X-HexaForge-Mode")).isEqualTo("refactored-cache");
      assertThat(header(cacheHitResp, "X-HexaForge-Cache-Hit")).isEqualTo("true");
    }
  }

  @Test
  void unknownOrderReturns404AcrossAllModes() throws Exception {
    for (String path :
        List.of(
            "/api/orders/ORD-9999",
            "/api/v1/baseline/orders/ORD-9999",
            "/api/v1/refactored-db/orders/ORD-9999",
            "/api/v1/refactored-cache/orders/ORD-9999")) {
      HttpResponse<String> response = get(path);
      assertThat(response.statusCode()).isEqualTo(404);
    }
  }

  @Test
  void dbQueryCountDecreasesAndLatencyOrderingHoldsAcrossModes() throws Exception {
    // Warm up DispatcherServlet and populate cache for ORD-1001 so cache path measures a hit.
    get("/api/v1/baseline/orders/ORD-1001");
    get("/api/v1/refactored-db/orders/ORD-1001");
    get("/api/v1/refactored-cache/orders/ORD-1001");

    long t0 = System.nanoTime();
    HttpResponse<String> baselineResp = get("/api/v1/baseline/orders/ORD-1001");
    long baselineNanos = System.nanoTime() - t0;

    long t1 = System.nanoTime();
    HttpResponse<String> dbResp = get("/api/v1/refactored-db/orders/ORD-1001");
    long dbNanos = System.nanoTime() - t1;

    long t2 = System.nanoTime();
    HttpResponse<String> cacheHitResp = get("/api/v1/refactored-cache/orders/ORD-1001");
    long cacheNanos = System.nanoTime() - t2;

    assertThat(header(baselineResp, "X-HexaForge-Db-Queries")).isEqualTo("7");
    assertThat(header(dbResp, "X-HexaForge-Db-Queries")).isEqualTo("2");
    assertThat(header(cacheHitResp, "X-HexaForge-Db-Queries")).isEqualTo("0");
    assertThat(header(cacheHitResp, "X-HexaForge-Cache-Hit")).isEqualTo("true");

    assertThat(baselineNanos).isGreaterThan(dbNanos);
    assertThat(dbNanos).isGreaterThan(cacheNanos);
  }

  private HttpResponse<String> get(String path) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .GET()
            .build();
    return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private static String header(HttpResponse<?> response, String name) {
    return response.headers().firstValue(name).orElse(null);
  }
}
