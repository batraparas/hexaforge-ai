# HexaForge AI — Architecture

## Design Philosophy

HexaForge AI practices what it preaches: the repository itself is a **strict Hexagonal Architecture** (Ports & Adapters) multi-module Maven project.

```mermaid
flowchart LR
  CLI["hexaforge-cli<br/>(Picocli + Spring Boot)"]
  Core["hexaforge-core<br/>(Pure Java 21 Domain + Use Cases)"]
  Analysis["hexaforge-adapters-analysis<br/>(JavaParser AST + Heuristics)"]
  AI["hexaforge-adapters-ai<br/>(Spring AI + EgressGuard + SecretScrubber)"]
  Sandbox["hexaforge-adapters-sandbox<br/>(Golden-Master + Semantic JSON Diff)"]

  CLI --> Core
  CLI --> Analysis
  CLI --> AI
  CLI --> Sandbox
  Analysis --> Core
  AI --> Core
  Sandbox --> Core
```

### Dependency Rule (Enforced by ArchUnit)
- `hexaforge-core` **MUST** have zero imports from `org.springframework.*`, `org.springframework.ai.*`, `com.openai.*`, `com.anthropic.*`, `com.google.*`, `software.amazon.*`, or CLI/HTTP libraries.
- All adapters depend inward on `hexaforge-core` port interfaces (`port.in` / `port.out`).
- `hexaforge-cli` is the composition root wiring adapters to use cases.

## Module Responsibilities

### 1. `hexaforge-core`
- **Domain models (`com.hexaforge.core.model`):** immutable Java 21 `record`s (`AuditFinding`, `AuditReport`, `ChangePlan`, `CodeSuggestion`, `FindingSeverity`, `FindingCategory`, `PrivacyMode`, `ProviderType`, `LlmConfig`, `HttpSnapshot`, `JsonDiffEntry`, `VerificationResult`, `ParityStatus`, `BenchmarkScenarioResult`, `BenchmarkReport`, `RedactionResult`).
- **Inbound ports (`com.hexaforge.core.port.in`):** `AuditApiUseCase`, `SuggestRefactorUseCase`, `VerifyUseCase`, `BenchUseCase`.
- **Outbound ports (`com.hexaforge.core.port.out`):** `CodeScannerPort`, `LlmAdvisorPort`, `SecretScrubberPort`, `SandboxRunnerPort`, `ReportWriterPort`, `LoadRunnerPort`.
- **Use-case services (`com.hexaforge.core.service`):** pure orchestration enforcing invariants (e.g., always redact before sending to `LlmAdvisorPort`, fail verification on any unallowlisted semantic diff).

### 2. `hexaforge-adapters-analysis`
- Uses **JavaParser** to parse Java source trees safely (bounded file size, canonical path checks).
- Rules:
  - `HEXAGONAL_LEAKAGE`: Spring/JPA/JDBC/Web imports inside domain/model packages, or repository/JDBC access directly inside `@RestController`.
  - `LONG_METHOD`: Methods exceeding configurable line/statement threshold.
  - `SEQUENTIAL_IO`: Multiple downstream/repository calls inside a single read method.
  - `N_PLUS_ONE_QUERY`: Repository/DB/HTTP calls nested inside loops (`for`, `forEach`, `while`, `stream().map`).
  - `MISSING_CACHE_BOUNDARY`: Read-heavy `@GetMapping` endpoint paths lacking `@Cacheable` or cache port abstraction.

### 3. `hexaforge-adapters-ai`
- **`EgressGuard`:**
  - `LOCAL_ONLY` (default): permits only loopback hosts (`localhost`, `127.0.0.1`, `::1`, `[::1]`) and rejects everything else at startup and before outbound calls.
  - `ALLOW_REMOTE`: requires explicit `--allow-egress` / `HEXAFORGE_ALLOW_EGRESS=true`. Supports optional `allowed-hosts` allowlist. Always rejects non-`http`/`https` schemes and embedded credentials in URLs.
- **`SecretScrubberAdapter`:**
  - Masks Bearer tokens, JWTs, OpenAI/GitHub/AWS/Google/Slack API keys, JDBC passwords & connection URLs, email/SSN/phone-like PII, and quoted SQL literals.
  - Optional strict mode adds Shannon-entropy masking for high-entropy assignment values.
- **`AnalysisTools` (`@Tool`):**
  - Bounded inspection tools: `getArchViolations`, `getMethodMetrics`, `getAstSlice` (canonical path traversal protection + max line/byte cap).
- **`FallbackJsonParser`:**
  - Extracts valid `ChangePlan` JSON from markdown-fenced or prose-wrapped responses from smaller local models and validates required fields.
- **`ProviderRouterConfig` & `SpringAiAdvisorAdapter`:**
  - Default Maven build includes **only** `spring-ai-starter-model-ollama` (`pull-model-strategy: never`).
  - Optional profiles: `-Popenai`, `-Panthropic`, `-Pgoogle-genai`, `-Pbedrock`, `-Pall-providers`.

### 4. `hexaforge-adapters-sandbox`
- **Golden-master capture & replay:** captures HTTP status, selected headers, and body using Java 21 `HttpClient`.
- **Semantic JSON diff engine:** compares normalized JSON trees (ignoring object key order), supports configurable volatile-field allowlist (e.g., `$.timestamp`, `$.traceId`), flags `DIFF_DETECTED` on any unallowlisted change.
- **Safe patch validation:** validates unified diffs so target paths cannot escape `--target` root or touch `.git/`.

### 5. `hexaforge-cli`
- Picocli commands: `audit`, `suggest`, `apply`, `verify`, `bench`.
- Exit codes: `0` success, `1` error/blocked/diff detected (`--fail-on-diff`), `2` invalid CLI usage.

### 6. `samples/legacy-order-api`
- Self-contained Spring Boot API with three runnable modes:
  - `baseline` (~700ms latency: sequential downstream delays + N+1 order item loop + no cache)
  - `refactored-db` (~70ms latency: batched lookup + parallelized read ports)
  - `refactored-cache` (~12ms latency: L1/cache boundary on identical domain response)
- Guarantees identical JSON response payload across all three modes for deterministic golden-master verification and benchmarking.
