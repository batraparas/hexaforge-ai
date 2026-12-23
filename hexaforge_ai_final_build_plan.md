# Antigravity IDE Final Build Plan: `hexaforge-ai`

## 1. Objective & Core Promise
Build an open-source Java CLI + Spring Boot tool (`hexaforge-ai`) using **Java 21+**, **Spring Boot 4.2.1**, and **Spring AI 2.1.1** that:
1. **Audits** legacy Spring Boot APIs and lengthy controllers/services for Hexagonal Architecture violations, N+1/query bottlenecks, and Java anti-patterns.
2. **Suggests concrete, minimal code changes** (via Spring AI) to refactor toward Hexagonal Architecture, add pluggable L1/L2 caching, and apply clean Java practices—**without altering business logic**.
3. **Verifies behavior in a sandbox** using golden-master request/response capture, replay, and JSON diff checks before any change is accepted.
4. **Benchmarks before/after performance** (`baseline` → `refactored-db` → `refactored-cache`, targeting patterns like `~700ms → ~70ms DB → ~12ms cache`) and outputs Markdown + JSON comparison reports.

### Privacy & Provider Portability
- **Default (`LOCAL_ONLY` mode):** Runs locally with Ollama (`http://localhost:11434`, `pull-model-strategy: never`). `EgressGuard` blocks non-loopback hosts at startup.
- **Opt-in Remote (`ALLOW_REMOTE` mode):** Supports any model or cloud API (OpenAI, Anthropic Claude, Google GenAI / Vertex AI, Amazon Bedrock, Azure OpenAI, Mistral, DeepSeek, Groq, vLLM, or corporate LLM proxies) when explicitly enabled via `--allow-egress` / `HEXAFORGE_ALLOW_EGRESS=true`.
- **Mandatory Pre-Flight Redaction:** `SecretScrubber` masks tokens, API keys, JDBC passwords, connection strings, PII, and SQL literals before any prompt leaves the process—even in `ALLOW_REMOTE` mode.

---

## 2. Repository Structure (Self-Compliant Hexagonal)
```text
hexaforge-ai/
├── README.md
├── docs/architecture.md
├── pom.xml                             # Spring Boot 4.2.1 parent + Spring AI 2.1.1 BOM
├── docker/
│   ├── sandbox.Dockerfile              # Isolated JVM + Testcontainers-ready runner
│   └── compose.yml                     # Optional Postgres + Redis + Ollama stack
├── hexaforge-core/                     # Pure domain & use cases (ZERO Spring / AI imports)
│   ├── model/                          # AuditFindings, ChangePlan, CodeSuggestion, BenchmarkDelta
│   ├── port/in/                        # AuditApiUseCase, SuggestRefactorUseCase, VerifyUseCase, BenchUseCase
│   └── port/out/                       # CodeScannerPort, LlmAdvisorPort, SecretScrubberPort,
│                                       # SandboxRunnerPort, ReportWriterPort
├── hexaforge-adapters-ai/              # Spring AI suggestion engine + provider portability
│   ├── config/                         # ProviderRouterConfig, EgressGuard, FallbackJsonParser
│   ├── security/                       # SecretScrubberAdapter (regex + entropy masking)
│   ├── tools/                          # @Tool methods (getArchViolations, getMethodMetrics, getAstSlice)
│   └── providers/                      # Maven profiles / conditional beans:
│       ├── ollama/                     # Default zero-egress adapter
│       ├── openai-compatible/          # OpenAI, Azure, DeepSeek, Groq, vLLM, corporate gateways
│       ├── anthropic/                  # Optional Anthropic Claude starter
│       ├── google-genai/               # Optional Google GenAI / Vertex AI starter
│       └── bedrock/                    # Optional Amazon Bedrock starter
├── hexaforge-adapters-analysis/        # JavaParser/AST scanner, ArchUnit rules, query/N+1 heuristics
├── hexaforge-adapters-sandbox/         # Golden-master recorder, replay harness, load runner
├── hexaforge-cli/                      # Picocli / Spring Shell CLI (audit, suggest, apply, verify, bench)
└── samples/legacy-order-api/           # Deliberately slow ~700ms sample API + refactored reference branch
```

---

## 3. Role of Spring AI: The Code Suggestion Engine
Spring AI is **not** just a chat wrapper—it is the **structured suggestion engine** grounded by deterministic static analysis:

1. **On-demand codebase inspection (`@Tool` calling):** Uses Spring AI's tool loop so the model fetches exact ArchUnit violations, method metrics, and bounded AST slices instead of dumping whole repos into a prompt.
2. **Typed, actionable patch proposals (Structured Output):** Uses `ChatClient.call().entity(ChangePlan.class)` (with fallback JSON extraction/validation for smaller local models) to emit machine-readable refactor suggestions:
   ```java
   public record ChangePlan(
       String targetEndpoint,
       List<CodeSuggestion> suggestions
   ) {
       public record CodeSuggestion(
           String id,
           String category,          // HEXAGONAL_SPLIT, QUERY_OPT, CACHE_LAYER, JAVA_CLEANUP
           String filePath,
           String riskLevel,         // LOW, MEDIUM, HIGH
           String whyItHelps,
           String businessLogicNote, // Invariants that must stay untouched
           String unifiedDiff        // Proposed patch for review + sandbox replay
       ) {}
   }
   ```
3. **Human-in-the-loop safety:** Spring AI only *suggests* diffs; developers approve/select hunks, and the sandbox replay + benchmark gate decide if the change is safe and faster.

---

## 4. End-to-End Pipeline
- **Stage 1 — `audit` (`hexaforge-adapters-analysis`):** AST + ArchUnit scan flags framework leakage in domain code, long methods, sequential downstream calls, N+1/missing projections, and read-heavy endpoints missing cache boundaries.
- **Stage 2 — `suggest` (`hexaforge-adapters-ai`):** Scrubs secrets → checks `EgressGuard` → calls active Spring AI provider with bounded slices + `@Tool`s → outputs `ChangePlan` JSON + readable diff preview.
- **Stage 3 — `verify` (`hexaforge-adapters-sandbox`):** Records golden-master responses (status codes, normalized JSON bodies, headers, side-effect logs) from baseline API → applies approved diff in an isolated sandbox → replays requests and **fails on any unallowlisted semantic drift**.
- **Stage 4 — `bench` (`hexaforge-core` + CLI):** Runs warm-up + steady-state load across `baseline`, `refactored-db`, and `refactored-cache` → exports `benchmark-report.md` and `benchmark-report.json` with p50/p95/p99 latency, RPS, delta %, DB query count, cache hit ratio, active AI provider, and parity status (`PASS` / `DIFF_DETECTED`).

---

## 5. Configuration & Provider Profiles
- **Default Maven build:** Includes only `spring-ai-starter-model-ollama` (lightweight, zero-egress).
- **Optional Maven profiles:** `-Popenai`, `-Panthropic`, `-Pgoogle-genai`, `-Pbedrock`, or `-Pall-providers`.
- **`application.yml` defaults:**
```yaml
hexaforge:
  ai:
    provider: ollama                 # ollama | openai-compatible | anthropic | google-genai | bedrock
    privacy-mode: LOCAL_ONLY         # LOCAL_ONLY | ALLOW_REMOTE
    allowed-hosts: []                # Optional allowlist for corporate proxies
    redaction: strict                # strict | basic
    timeout-seconds: 60

spring:
  ai:
    ollama:
      base-url: http://localhost:11434
      init:
        pull-model-strategy: never
      chat:
        options:
          model: qwen2.5-coder:7b
          temperature: 0.1
    openai:
      base-url: ${HEXAFORGE_LLM_BASE_URL:https://api.openai.com}
      api-key: ${HEXAFORGE_LLM_API_KEY:}
      chat:
        options:
          model: ${HEXAFORGE_LLM_MODEL:gpt-4o-mini}
          temperature: 0.1
```

---

## 6. CLI Quickstart
```bash
# Local-only zero-egress mode (default)
hexaforge audit   --target ./samples/legacy-order-api
hexaforge suggest --target ./samples/legacy-order-api
hexaforge verify  --target ./samples/legacy-order-api
hexaforge bench   --target ./samples/legacy-order-api --out ./benchmark-report.md

# Bring your own cloud API / corporate proxy
HEXAFORGE_LLM_API_KEY=sk-... \
hexaforge suggest --target ./samples/legacy-order-api \
  --provider openai-compatible \
  --base-url https://api.openai.com \
  --model gpt-4o-mini \
  --allow-egress
```

---

## 7. Implementation Order for Antigravity IDE
1. Scaffold multi-module Maven project (`Java 21`, `Spring Boot 4.2.1`, `Spring AI 2.1.1` BOM, optional provider profiles).
2. Build `samples/legacy-order-api` (~700ms baseline) + refactored reference branch (~70ms DB, ~12ms cache).
3. Implement `CodeScannerPort` + ArchUnit checks and CLI `audit`.
4. Implement `LlmAdvisorPort`, `SecretScrubberAdapter`, `EgressGuard`, `AnalysisTools` (`@Tool`), and `SpringAiAdvisorAdapter` (defaulting to Ollama + mock OpenAI-compatible contract test).
5. Implement `SandboxRunnerPort` (record/replay + JSON diff) and CLI `verify`.
6. Implement `BenchmarkUseCase` + Markdown/JSON exporter and CLI `bench`.
7. Add GitHub Actions CI running unit tests, ArchUnit self-compliance checks (`hexaforge-core` stays framework-free), egress-block tests, redaction tests, and the sample benchmark.

---

## 8. Acceptance Criteria
- `hexaforge-core` has zero imports from Spring, Spring AI, or any LLM SDK.
- Startup fails in `LOCAL_ONLY` mode if configured with a non-loopback host.
- Secrets, JDBC passwords, and bearer tokens are masked before reaching `ChatClient`.
- Contract tests pass against both local Ollama and a stubbed OpenAI-compatible endpoint.
- Any semantic diff in sandbox replay blocks auto-apply.