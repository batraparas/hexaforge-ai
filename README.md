# HexaForge AI

**Audit, refactor, verify, and benchmark legacy Spring Boot APIs with Hexagonal Architecture discipline — local-first, zero-egress by default, and provider-portable.**

[![CI](https://github.com/batraparas/hexaforge-ai/actions/workflows/ci.yml/badge.svg)](https://github.com/batraparas/hexaforge-ai/actions/workflows/ci.yml)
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

## Quickstart

> Requires **Java 21+**. Maven is bundled via `./mvnw` (`mvnw.cmd` on Windows).

```bash
# Build and run all 60 unit, ArchUnit, egress, redaction, sandbox, and CLI tests
./mvnw test

# Package the executable CLI JAR
./mvnw package -pl hexaforge-cli -am -DskipTests

# Local-only zero-egress workflow (default)
java -jar hexaforge-cli/target/hexaforge-cli-0.1.0-SNAPSHOT.jar audit   --target ./samples/legacy-order-api
java -jar hexaforge-cli/target/hexaforge-cli-0.1.0-SNAPSHOT.jar suggest --target ./samples/legacy-order-api
java -jar hexaforge-cli/target/hexaforge-cli-0.1.0-SNAPSHOT.jar apply   --target ./samples/legacy-order-api --diff-file ./change.patch
java -jar hexaforge-cli/target/hexaforge-cli-0.1.0-SNAPSHOT.jar verify  --baseline http://localhost:8080/api/v1/baseline --candidate http://localhost:8080/api/v1/refactored-cache --paths /orders/ORD-1001
java -jar hexaforge-cli/target/hexaforge-cli-0.1.0-SNAPSHOT.jar bench   --target legacy-order-api --baseline http://localhost:8080/api/v1/baseline --refactored-db http://localhost:8080/api/v1/refactored-db --refactored-cache http://localhost:8080/api/v1/refactored-cache --paths /orders/ORD-1001 --out ./benchmark-report.md

# Opt-in remote OpenAI-compatible provider
HEXAFORGE_LLM_API_KEY=sk-... \
java -jar hexaforge-cli/target/hexaforge-cli-0.1.0-SNAPSHOT.jar suggest \
  --target ./samples/legacy-order-api \
  --provider openai-compatible \
  --base-url https://api.openai.com \
  --model gpt-4o-mini \
  --allow-egress
```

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
