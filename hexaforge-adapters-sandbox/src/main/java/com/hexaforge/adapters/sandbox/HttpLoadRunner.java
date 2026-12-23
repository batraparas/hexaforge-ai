package com.hexaforge.adapters.sandbox;

import com.hexaforge.core.model.BenchmarkScenarioResult;
import com.hexaforge.core.port.out.LoadRunnerPort;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

/**
 * {@link LoadRunnerPort} implementation executing warmup and bounded-concurrency measured HTTP
 * requests while collecting latency percentiles, RPS, DB query counts, and cache hit ratios.
 */
public class HttpLoadRunner implements LoadRunnerPort {

    public static final String HEADER_DB_QUERIES = "X-HexaForge-Db-Queries";
    public static final String HEADER_CACHE_HIT = "X-HexaForge-Cache-Hit";

    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public HttpLoadRunner() {
        this(SandboxHttpSupport.defaultHttpClient(), SandboxHttpSupport.DEFAULT_REQUEST_TIMEOUT);
    }

    public HttpLoadRunner(HttpClient httpClient) {
        this(httpClient, SandboxHttpSupport.DEFAULT_REQUEST_TIMEOUT);
    }

    public HttpLoadRunner(HttpClient httpClient, Duration requestTimeout) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout must not be null");
    }

    @Override
    public BenchmarkScenarioResult runScenario(
        String scenarioName,
        URI baseUrl,
        List<String> paths,
        int warmupRequests,
        int measuredRequests,
        int concurrency
    ) {
        Objects.requireNonNull(scenarioName, "scenarioName must not be null");
        Objects.requireNonNull(baseUrl, "baseUrl must not be null");
        Objects.requireNonNull(paths, "paths must not be null");
        if (scenarioName.isBlank()) {
            throw new IllegalArgumentException("scenarioName must not be blank");
        }
        if (paths.isEmpty()) {
            throw new IllegalArgumentException("paths must not be empty");
        }
        if (warmupRequests < 0) {
            throw new IllegalArgumentException("warmupRequests must be >= 0");
        }
        if (measuredRequests <= 0) {
            throw new IllegalArgumentException("measuredRequests must be > 0");
        }
        if (concurrency <= 0) {
            throw new IllegalArgumentException("concurrency must be > 0");
        }

        List<URI> targetUris = paths.stream()
            .map(path -> SandboxHttpSupport.resolveTargetUri(baseUrl, path))
            .toList();

        if (warmupRequests > 0) {
            executeBatch(targetUris, warmupRequests, concurrency);
        }

        long suiteStartNanos = System.nanoTime();
        List<RequestSample> samples = executeBatch(targetUris, measuredRequests, concurrency);
        long totalWallNanos = Math.max(1L, System.nanoTime() - suiteStartNanos);

        return summarize(scenarioName, samples, totalWallNanos);
    }

    private List<RequestSample> executeBatch(List<URI> targetUris, int requestCount, int concurrency) {
        Semaphore permits = new Semaphore(concurrency);
        List<Future<RequestSample>> futures = new ArrayList<>(requestCount);

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < requestCount; i++) {
                URI targetUri = targetUris.get(i % targetUris.size());
                futures.add(executor.submit(() -> {
                    permits.acquire();
                    try {
                        return executeSingle(targetUri);
                    } finally {
                        permits.release();
                    }
                }));
            }

            List<RequestSample> samples = new ArrayList<>(requestCount);
            for (Future<RequestSample> future : futures) {
                samples.add(future.get());
            }
            return samples;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Load runner interrupted", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            throw new IllegalStateException("Load runner request failed", cause);
        }
    }

    private RequestSample executeSingle(URI targetUri) {
        HttpRequest request = SandboxHttpSupport.buildGetRequest(targetUri, requestTimeout);
        long startNanos = System.nanoTime();
        HttpResponse<Void> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP request interrupted for " + targetUri, ex);
        } catch (IOException ex) {
            throw new IllegalStateException("HTTP request failed for " + targetUri + ": " + ex.getMessage(), ex);
        }
        double latencyMs = (System.nanoTime() - startNanos) / 1_000_000.0;

        if (response.statusCode() >= 500) {
            throw new IllegalStateException(
                "Load runner received HTTP " + response.statusCode() + " from " + targetUri
            );
        }

        Integer dbQueries = parseDbQueries(response.headers().firstValue(HEADER_DB_QUERIES));
        Boolean cacheHit = parseCacheHit(response.headers().firstValue(HEADER_CACHE_HIT));
        return new RequestSample(latencyMs, dbQueries, cacheHit);
    }

    private static Integer parseDbQueries(Optional<String> headerValue) {
        if (headerValue.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(headerValue.get().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Boolean parseCacheHit(Optional<String> headerValue) {
        return headerValue.map(value -> "true".equalsIgnoreCase(value.trim())).orElse(null);
    }

    private static BenchmarkScenarioResult summarize(
        String scenarioName,
        List<RequestSample> samples,
        long totalWallNanos
    ) {
        int count = samples.size();
        double[] latencies = new double[count];
        double latencySum = 0.0;
        long dbQuerySum = 0L;
        int dbQuerySamples = 0;
        int cacheHitCount = 0;
        int cacheSamples = 0;

        for (int i = 0; i < count; i++) {
            RequestSample sample = samples.get(i);
            latencies[i] = sample.latencyMs();
            latencySum += sample.latencyMs();
            if (sample.dbQueries() != null) {
                dbQuerySum += sample.dbQueries();
                dbQuerySamples++;
            }
            if (sample.cacheHit() != null) {
                cacheSamples++;
                if (sample.cacheHit()) {
                    cacheHitCount++;
                }
            }
        }

        Arrays.sort(latencies);
        double p50Ms = percentile(latencies, 50.0);
        double p95Ms = percentile(latencies, 95.0);
        double p99Ms = percentile(latencies, 99.0);
        double avgMs = latencySum / count;
        double rps = count / (totalWallNanos / 1_000_000_000.0);
        int avgDbQueries = dbQuerySamples == 0 ? 0 : (int) Math.round((double) dbQuerySum / dbQuerySamples);
        double cacheHitRatio = cacheSamples == 0 ? 0.0 : (double) cacheHitCount / cacheSamples;

        return new BenchmarkScenarioResult(
            scenarioName,
            count,
            p50Ms,
            p95Ms,
            p99Ms,
            avgMs,
            rps,
            avgDbQueries,
            cacheHitRatio
        );
    }

    private static double percentile(double[] sortedValues, double percentile) {
        int index = (int) Math.ceil((percentile / 100.0) * sortedValues.length) - 1;
        int bounded = Math.min(sortedValues.length - 1, Math.max(0, index));
        return sortedValues[bounded];
    }

    private record RequestSample(double latencyMs, Integer dbQueries, Boolean cacheHit) {
    }
}
