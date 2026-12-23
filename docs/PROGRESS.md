# HexaForge AI — Resumable Progress Ledger

> **For recovery after power cut or model exhaustion:**
> Read `AGENTS.md`, `docs/PLAN.md`, and the table below. Resume from the first item that is not `DONE`.

## Current State

- **Active Branch:** `main`
- **Last Completed Milestone:** PR 7 (`ci/github-actions-hardening`) — all 7 planned PRs completed!
- **Next Action:** Optional: cut `v0.1.0` GitHub release or add additional Spring AI provider adapters (Anthropic / Google GenAI / Bedrock).

## Milestone Ledger

| PR # | Branch | Title | Status | PR URL / Commit | Notes |
| ---- | ------ | ----- | ------ | --------------- | ----- |
| 0 | `main` | Initial docs, plan, security policy & public repo | DONE | `99d330d` | Created public repo `batraparas/hexaforge-ai` |
| 1 | `feat/scaffold-maven-core` | Multi-module Maven + Maven wrapper + pure `hexaforge-core` + ArchUnit | DONE | [#1](https://github.com/batraparas/hexaforge-ai/pull/1) (`1303303`) | Spring Boot 4.2.1 parent, Spring AI 2.1.1 BOM, 8/8 tests green |
| 2 | `feat/sample-legacy-order-api` | Sample `legacy-order-api` (~700ms / ~70ms / ~12ms modes) | DONE | [#2](https://github.com/batraparas/hexaforge-ai/pull/2) (`d3b7f6e`) | Byte-for-byte JSON parity, `7 -> 2 -> 0` DB queries, 3/3 integration tests green |
| 3 | `feat/analysis-adapter-audit` | JavaParser AST scanner & Hexagonal/N+1 audit rules | DONE | [#3](https://github.com/batraparas/hexaforge-ai/pull/3) (`3f1a008`) | `SafeSourceWalker` + 5 AST rules, 4/4 tests green |
| 4 | `feat/ai-adapter-security` | Spring AI engine, `EgressGuard`, `SecretScrubber`, `@Tool`s, contract tests | DONE | [#4](https://github.com/batraparas/hexaforge-ai/pull/4) (`6bda287`) | Zero cloud SDKs in default build; 16/16 tests green |
| 5 | `feat/sandbox-verify` | Golden-master record/replay + semantic JSON diff | DONE | [#5](https://github.com/batraparas/hexaforge-ai/pull/5) (`07e7890`) | Fails closed on drift; 14/14 tests green |
| 6 | `feat/bench-cli-reports` | Benchmark engine, Markdown/JSON reports, Picocli CLI, Docker files | DONE | [#6](https://github.com/batraparas/hexaforge-ai/pull/6) (`e7283cb`) | Executable fat JAR + 9/9 CLI/report tests green |
| 7 | `ci/github-actions-hardening` | GitHub Actions CI + README polish | DONE | PR #7 | Tests, ArchUnit, zero-egress SDK check, JAR build, smoke test |

## Local Environment Notes

- **OS:** Windows (PowerShell 5.1)
- **Java:** Temurin OpenJDK `21.0.13.1` (`JAVA_HOME` set)
- **Maven:** Not pre-installed globally — PR 1 bundles `./mvnw` / `mvnw.cmd`
- **GitHub CLI (`gh`):** Authenticated as `batraparas` (`repo`, `read:org`, `gist`, `workflow`)
- **Docker:** Installed (`docker.exe`)
- **Ollama:** Not installed locally (tests use local stubbed HTTP servers for Ollama & OpenAI-compatible wire contracts)

## Verification Log

- **Full reactor `./mvnw.cmd test`:** **54/54 tests passing** across 7 modules (`hexaforge-core`: 8, `hexaforge-adapters-analysis`: 4, `hexaforge-adapters-ai`: 16, `hexaforge-adapters-sandbox`: 14, `hexaforge-cli`: 9, `legacy-order-api`: 3).
- **Executable CLI JAR:** `java -jar hexaforge-cli/target/hexaforge-cli-0.1.0-SNAPSHOT.jar --help` exits `0`.
