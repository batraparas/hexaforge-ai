# HexaForge AI — Development Plan & PR Roadmap

This plan breaks the build into focused, reviewable, feature-wise pull requests merged into `main`.

## Workflow Pattern

1. **Plan & Design (Higher model):** Define architecture, port contracts, security invariants, and test criteria.
2. **Implement (Lower model / `flash` subagent):** Build the feature cleanly on a dedicated feature branch.
3. **Review & Test (Higher model):** Inspect diff, check Hexagonal/security invariants, run `./mvnw test`, fix any issues.
4. **PR & Merge:** Push branch, open PR via `gh pr create`, verify, squash-merge to `main`, and update `docs/PROGRESS.md`.

## Planned Pull Requests

| # | Branch | Scope | Key Acceptance Criteria |
| - | ------ | ----- | ----------------------- |
| 0 | `main` (initial) | Repo setup, docs, `AGENTS.md`, license, security policy | Public repo created on GitHub, initial push complete |
| 1 | `feat/scaffold-maven-core` | Maven wrapper (`mvnw`), root `pom.xml` (Java 21, Spring Boot 4.2.1, Spring AI 2.1.1 BOM, optional provider profiles), `hexaforge-core` domain/ports/services, ArchUnit test | `./mvnw test` passes; `hexaforge-core` has zero Spring/AI imports |
| 2 | `feat/sample-legacy-order-api` | `samples/legacy-order-api` with `baseline` (~700ms), `refactored-db` (~70ms), and `refactored-cache` (~12ms) modes + parity tests | Identical JSON contract across modes; latency tiers clearly reproducible |
| 3 | `feat/analysis-adapter-audit` | `hexaforge-adapters-analysis` with JavaParser AST scanner, Hexagonal/N+1/sequential/cache rules, unit tests | Detects seeded violations in `samples/legacy-order-api` accurately |
| 4 | `feat/ai-adapter-security` | `hexaforge-adapters-ai`: `EgressGuard`, `SecretScrubberAdapter`, `AnalysisTools`, `FallbackJsonParser`, `SpringAiAdvisorAdapter`, Ollama + OpenAI-compatible contract tests | Non-loopback blocked in `LOCAL_ONLY`; secrets masked before LLM; mock HTTP contract tests pass |
| 5 | `feat/sandbox-verify` | `hexaforge-adapters-sandbox`: golden-master record/replay, semantic JSON diff with volatile allowlist, safe diff path validator | Drift yields `DIFF_DETECTED` and blocks auto-apply; traversal rejected |
| 6 | `feat/bench-cli-reports` | Benchmark runner (p50/p95/p99, RPS, delta %, DB query count, cache hit ratio), Markdown + JSON writers, Picocli CLI (`audit`, `suggest`, `apply`, `verify`, `bench`), Docker files | End-to-end CLI works cleanly; reports generated |
| 7 | `ci/github-actions-hardening` | `.github/workflows/ci.yml`, README polish with verified output, final v1.0 milestone ledger | CI workflow valid and mirrors local `./mvnw test` + ArchUnit + security checks |
