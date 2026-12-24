# HexaForge AI

**Audit, refactor, verify, and benchmark legacy Spring Boot APIs with Hexagonal Architecture discipline — local-first, zero-egress by default, and provider-portable.**

[![CI](https://github.com/batraparas/hexaforge-ai/actions/workflows/ci.yml/badge.svg)](https://github.com/batraparas/hexaforge-ai/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.batraparas/hexaforge-cli?label=Maven%20Central)](https://central.sonatype.com/artifact/io.github.batraparas/hexaforge-cli)
[![Release](https://img.shields.io/github/v/release/batraparas/hexaforge-ai)](https://github.com/batraparas/hexaforge-ai/releases/latest)
[![Java 21+](https://img.shields.io/badge/Java-21%2B-ED8B00?logo=openjdk&logoColor=white)](https://adoptium.net/)
[![Spring Boot 4.2.1](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring AI 2.1.1](https://img.shields.io/badge/Spring%20AI-2.1.1-6DB33F?logo=spring&logoColor=white)](https://spring.io/projects/spring-ai)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

---

## Why HexaForge AI?

Developers inheriting slow, tangled Spring Boot APIs face the same trap: asking an AI chat window to rewrite a 400-line controller is risky, leaks secrets, and produces diffs nobody trusts.

**HexaForge AI** turns AI-assisted refactoring into a deterministic, auditable engineering pipeline:

1. **Audit (`audit`)** — JavaParser AST + architectural rules detect Hexagonal leakage, long methods, sequential downstream calls, N+1 query patterns, missing cache boundaries, and 5 Java anti-patterns (`field-injection`, `empty-catch-block`, `print-stack-trace`, `unchecked-optional-get`, `string-concat-in-loop`).
2. **Suggest (`suggest`)** — Spring AI (`SpringAiChatClientAdvisorAdapter` with bounded `@Tool` calls: `getArchViolations`, `getMethodMetrics`, `getAstSlice`) or direct HTTP wire adapter (`HttpLlmAdvisorAdapter`) emits typed, minimal `ChangePlan` diffs. Humans review every hunk.
3. **Apply (`apply`)** — Dry-run unified diff validation via `SafePatchPathValidator` blocking traversal, symlinks, `.git`, null bytes, and absolute paths.
4. **Verify (`verify`)** — Golden-master request/response capture, replay, and deep semantic JSON diffing **fail closed** on any unallowlisted behavioral drift.
5. **Benchmark (`bench`)** — Warm-up + steady-state load runs compare `baseline → refactored-db → refactored-cache` and export Markdown + JSON reports with p50/p95/p99 latency, RPS, query counts, cache hit ratio, and parity status.

### With vs. Without Spring AI

| Capability | Requires Spring AI / LLM? | Details |
| --- | :---: | --- |
| `audit`, `apply`, `verify`, `bench` | **No** | 100% deterministic, offline Java 21 + JavaParser + `HttpClient` |
| `EgressGuard`, `SecretScrubberAdapter`, `samples/legacy-order-api` | **No** | Pure security utilities & standalone benchmark target |
| `suggest` | **Yes** | Local Ollama (`LOCAL_ONLY` default) or opt-in OpenAI-compatible remote (`--allow-egress`) |

## Security & Privacy First

- **`LOCAL_ONLY` by default:** Runs against local Ollama (`http://localhost:11434`, `pull-model-strategy: never`). `EgressGuard` fails startup/requests if any non-loopback host is configured.
- **Opt-in remote (`ALLOW_REMOTE`):** Bring your own OpenAI-compatible API, Anthropic, Google GenAI, Amazon Bedrock, Azure OpenAI, vLLM, or corporate LLM gateway via `--allow-egress` / `HEXAFORGE_ALLOW_EGRESS=true`.
- **Mandatory pre-flight redaction:** `SecretScrubber` masks bearer/JWT tokens, API keys, JDBC passwords, connection strings, PII, and SQL literals using regex + entropy checks **before any prompt leaves the process** — even in `ALLOW_REMOTE` mode.
- **Path-traversal safe:** AST slices and diff applications are strictly confined to the target workspace root.

## Repository Layout (Self-Compliant Hexagonal)

```text
hexaforge-ai/
├── hexaforge-core/               # Pure Java 21 domain & use cases (ZERO Spring/AI imports)
├── hexaforge-adapters-analysis/  # JavaParser AST scanner, Hexagonal & N+1 heuristics
├── hexaforge-adapters-ai/        # Spring AI advisor, EgressGuard, SecretScrubber, @Tool calls
├── hexaforge-adapters-sandbox/   # Golden-master recorder, replay runner, semantic JSON diff
├── hexaforge-cli/                # Picocli CLI (audit, suggest, apply, verify, bench)
├── samples/legacy-order-api/     # Deliberately slow ~700ms sample API + refactored modes
├── docker/                       # Optional sandbox Dockerfile & compose stack
└── docs/                         # Architecture, development plan, resumable progress ledger
```

## Live Demo Results

Captured live against `samples/legacy-order-api` at full latency scale — see the full walkthrough and output in [docs/DEMO.md](docs/DEMO.md):

| Scenario | p50 (ms) | p95 (ms) | RPS | DB Queries | Cache Hit | Improvement | Parity |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | :---: |
| `baseline` | 785.84 | 831.08 | 1.28 | 7 | 0.0% | — | — |
| `refactored-db` | 99.97 | 102.37 | 10.07 | 2 | 0.0% | **87.3% faster** | `PASS` |
| `refactored-cache` | 6.35 | 7.03 | 153.98 | 0 | 100.0% | **99.2% faster** | `PASS` |

## Install (`v0.2.0`)

| Channel | Command / Coordinate |
| --- | --- |
| **Homebrew (macOS/Linux)** | `brew tap batraparas/tap && brew install hexaforge` |
| **Scoop (Windows)** | `scoop bucket add hexaforge https://github.com/batraparas/scoop-bucket && scoop install hexaforge` |
| **Docker (GHCR)** | `docker run --rm -v "$(pwd):/workspace" ghcr.io/batraparas/hexaforge-ai:0.2.0 audit --target /workspace` |
| **GitHub Release JAR** | Download `hexaforge-cli.jar` + `SHA256SUMS.txt` from [v0.2.0 Release](https://github.com/batraparas/hexaforge-ai/releases/tag/v0.2.0) |
| **Maven Central** | `io.github.batraparas:hexaforge-core:0.2.0` (`hexaforge-adapters-analysis`, `hexaforge-adapters-ai`, `hexaforge-adapters-sandbox`, `hexaforge-cli`) |
| **GitHub Packages** | `https://maven.pkg.github.com/batraparas/hexaforge-ai` (`0.2.0`) |

## Quickstart

> Requires **Java 21+**. Maven is bundled via `./mvnw` (`mvnw.cmd` on Windows). The `./hexaforge` (`.\hexaforge.cmd`) launcher builds the CLI JAR automatically on first run.

### 1. Offline Commands (No API Key, No LLM Required)

```powershell
# Audit any Java / Spring Boot project
.\hexaforge.cmd audit --target .\samples\legacy-order-api

# Dry-run validate a unified diff for path traversal / .git escapes
.\hexaforge.cmd apply --target .\samples\legacy-order-api --diff-file .\change.patch

# Verify golden-master semantic JSON parity between two running endpoints
.\hexaforge.cmd verify `
  --baseline http://localhost:18080/api/v1/baseline `
  --candidate http://localhost:18080/api/v1/refactored-cache `
  --paths /orders/ORD-1001,/orders/ORD-1002

# Benchmark baseline vs refactored-db vs refactored-cache and export Markdown
.\hexaforge.cmd bench `
  --target legacy-order-api `
  --baseline http://localhost:18080/api/v1/baseline `
  --refactored-db http://localhost:18080/api/v1/refactored-db `
  --refactored-cache http://localhost:18080/api/v1/refactored-cache `
  --paths /orders/ORD-1001 `
  --out benchmark-report.md
```

### 2. AI Suggestions (`suggest`)

**Option A — Local Ollama (default, zero-egress):**
```powershell
ollama pull qwen2.5-coder:7b
.\hexaforge.cmd suggest --target .\samples\legacy-order-api
```

**Option B — Cloud preset (`gemini`, `openai`, `groq`):**

Save your key once in `.env.local` (already git-ignored, never echoed or logged):
```powershell
"HEXAFORGE_LLM_API_KEY=" + (Get-Clipboard).Trim() | Set-Content -Path .env.local -NoNewline
```

Then run a single line:
```powershell
.\hexaforge.cmd suggest --target .\samples\legacy-order-api --provider gemini --allow-egress
.\hexaforge.cmd suggest --target .\samples\legacy-order-api --provider openai --allow-egress
.\hexaforge.cmd suggest --target .\samples\legacy-order-api --provider groq   --allow-egress
```

*(On macOS/Linux, replace `.\hexaforge.cmd` with `./hexaforge`.)*

### 3. Run the Full Test Suite

```bash
./mvnw test
```

## Real-World Open-Source Validation

`hexaforge-ai` has been tested directly against real public Spring Boot repositories:

| Repository | Result | Notable Outcome |
| --- | --- | --- |
| [HackermanMe/spring-flashapi](https://github.com/HackermanMe/spring-flashapi) | `audit` + live `suggest` (`gemini-3.5-flash-lite`) | Found redundant URI parsing, JSON serialization & HMAC signing inside `WebhookDispatcher.deliver`'s retry loop → submitted [PR #60](https://github.com/HackermanMe/spring-flashapi/pull/60) (verified with `WebhookIntegrationTest`: **PASS**; `HIGH` findings in `webhook/`: `1 → 0`) |
| [gothinkster/spring-boot-realworld-example-app](https://github.com/gothinkster/spring-boot-realworld-example-app) | `audit` (93 files → 31 findings) | Flagged N+1 loop in `MyBatisArticleRepository.createNew`, `e.printStackTrace()` in `ErrorResourceSerializer`, and 6 `@Autowired` field-injection sites |
| [spring-projects/spring-petclinic](https://github.com/spring-projects/spring-petclinic) | `audit` (30 files → 16 findings) | Eliminated 11 HTML form/view cache false positives in PR #11; preserved real JSON endpoint & controller-repo findings |
| [kochetkov-ma/allure-server](https://github.com/kochetkov-ma/allure-server) | `audit` (89 files → 21 findings) | Zero crashes; surfaced loop in `ReportsWebController.bulkDelete` and `SystemSettingsService` field injection |

## Development Status

This project is actively built feature-by-feature via pull requests. See:

- [docs/PLAN.md](docs/PLAN.md) — full PR roadmap and engineering standards
- [docs/PROGRESS.md](docs/PROGRESS.md) — resumable milestone & PR ledger
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — module boundaries, ports/adapters, security model
- [AGENTS.md](AGENTS.md) — handoff guide for AI coding agents

## Contributing & Security

- Please read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
- Please report vulnerabilities responsibly via [SECURITY.md](SECURITY.md).

## License

Apache License 2.0 — see [LICENSE](LICENSE).
