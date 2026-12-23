package com.hexaforge.adapters.sandbox;

import com.hexaforge.core.model.JsonDiffEntry;
import com.hexaforge.core.model.ParityStatus;
import com.hexaforge.core.model.VerificationResult;
import com.hexaforge.core.port.out.SandboxRunnerPort;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * {@link SandboxRunnerPort} implementation using Java 21 {@link HttpClient} to capture
 * baseline and candidate responses and compare status codes and semantic JSON bodies.
 */
public class HttpSandboxRunner implements SandboxRunnerPort {

    private final HttpClient httpClient;
    private final SemanticJsonDiffer jsonDiffer;
    private final Duration requestTimeout;

    public HttpSandboxRunner() {
        this(
            SandboxHttpSupport.defaultHttpClient(),
            new SemanticJsonDiffer(),
            SandboxHttpSupport.DEFAULT_REQUEST_TIMEOUT
        );
    }

    public HttpSandboxRunner(HttpClient httpClient, SemanticJsonDiffer jsonDiffer) {
        this(httpClient, jsonDiffer, SandboxHttpSupport.DEFAULT_REQUEST_TIMEOUT);
    }

    public HttpSandboxRunner(
        HttpClient httpClient,
        SemanticJsonDiffer jsonDiffer,
        Duration requestTimeout
    ) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.jsonDiffer = Objects.requireNonNull(jsonDiffer, "jsonDiffer must not be null");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout must not be null");
    }

    @Override
    public VerificationResult verifyParity(
        URI baselineBaseUrl,
        URI candidateBaseUrl,
        List<String> paths,
        Set<String> allowedVolatileJsonPaths
    ) {
        Objects.requireNonNull(baselineBaseUrl, "baselineBaseUrl must not be null");
        Objects.requireNonNull(candidateBaseUrl, "candidateBaseUrl must not be null");
        Objects.requireNonNull(paths, "paths must not be null");

        if (paths.isEmpty()) {
            return new VerificationResult(
                ParityStatus.ERROR,
                0,
                0,
                List.of(),
                "No paths provided for golden-master verification."
            );
        }

        Set<String> allowedPaths = allowedVolatileJsonPaths == null
            ? Set.of()
            : Set.copyOf(allowedVolatileJsonPaths);

        int totalRequests = paths.size();
        int matchedRequests = 0;
        List<JsonDiffEntry> allDiffs = new ArrayList<>();

        for (String path : paths) {
            HttpResponse<String> baselineResp;
            HttpResponse<String> candidateResp;
            try {
                baselineResp = sendGet(SandboxHttpSupport.resolveTargetUri(baselineBaseUrl, path));
                candidateResp = sendGet(SandboxHttpSupport.resolveTargetUri(candidateBaseUrl, path));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return new VerificationResult(
                    ParityStatus.ERROR,
                    totalRequests,
                    matchedRequests,
                    allDiffs,
                    "Verification interrupted while requesting " + path + ": " + ex.getMessage()
                );
            } catch (IOException | RuntimeException ex) {
                return new VerificationResult(
                    ParityStatus.ERROR,
                    totalRequests,
                    matchedRequests,
                    allDiffs,
                    "I/O error verifying path " + path + ": " + ex.getMessage()
                );
            }

            if (baselineResp.statusCode() != candidateResp.statusCode()) {
                allDiffs.add(new JsonDiffEntry(
                    path + " [status]",
                    String.valueOf(baselineResp.statusCode()),
                    String.valueOf(candidateResp.statusCode()),
                    "STATUS_MISMATCH"
                ));
                continue;
            }

            List<JsonDiffEntry> bodyDiffs = jsonDiffer.diff(
                baselineResp.body(),
                candidateResp.body(),
                allowedPaths
            );
            if (bodyDiffs.isEmpty()) {
                matchedRequests++;
            } else {
                allDiffs.addAll(bodyDiffs);
            }
        }

        if (allDiffs.isEmpty()) {
            return new VerificationResult(
                ParityStatus.PASS,
                totalRequests,
                matchedRequests,
                List.of(),
                "Golden-master parity passed for " + matchedRequests + "/" + totalRequests + " endpoint(s)."
            );
        }

        return new VerificationResult(
            ParityStatus.DIFF_DETECTED,
            totalRequests,
            matchedRequests,
            allDiffs,
            "Detected " + allDiffs.size() + " unallowlisted diff(s); matched "
                + matchedRequests + "/" + totalRequests + " endpoint(s)."
        );
    }

    private HttpResponse<String> sendGet(URI targetUri) throws IOException, InterruptedException {
        HttpRequest request = SandboxHttpSupport.buildGetRequest(targetUri, requestTimeout);
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
