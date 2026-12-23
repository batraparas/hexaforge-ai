# HexaForge AI — Resumable Progress Ledger

> **For recovery after power cut or model exhaustion:**
> Read `AGENTS.md`, `docs/PLAN.md`, and the table below. Resume from the first item that is not `DONE`.

## Current State

- **Active Branch:** `main`
- **Last Completed Milestone:** PR 1 (`feat/scaffold-maven-core`) — Maven wrapper, multi-module root POM, pure `hexaforge-core`, ArchUnit & unit tests passing (8/8)
- **Next Action:** Start PR 2 (`feat/sample-legacy-order-api`).

## Milestone Ledger

| PR # | Branch | Title | Status | PR URL / Commit | Notes |
| ---- | ------ | ----- | ------ | --------------- | ----- |
| 0 | `main` | Initial docs, plan, security policy & public repo | DONE | `99d330d` | Created public repo `batraparas/hexaforge-ai` |
| 1 | `feat/scaffold-maven-core` | Multi-module Maven + Maven wrapper + pure `hexaforge-core` + ArchUnit | DONE | PR #1 | Spring Boot 4.2.1 parent, Spring AI 2.1.1 BOM, 8/8 tests green |
| 2 | `feat/sample-legacy-order-api` | Sample `legacy-order-api` (~700ms / ~70ms / ~12ms modes) | PENDING | — | Zero external DB required for local tests |
| 3 | `feat/analysis-adapter-audit` | JavaParser AST scanner & Hexagonal/N+1 audit rules | PENDING | — | Implements `CodeScannerPort` |
| 4 | `feat/ai-adapter-security` | Spring AI engine, `EgressGuard`, `SecretScrubber`, `@Tool`s, contract tests | PENDING | — | Ollama default + stubbed OpenAI-compatible tests |
| 5 | `feat/sandbox-verify` | Golden-master record/replay + semantic JSON diff | PENDING | — | Fails closed on unallowlisted drift |
| 6 | `feat/bench-cli-reports` | Benchmark engine, Markdown/JSON reports, Picocli CLI, Docker files | PENDING | — | `audit`, `suggest`, `apply`, `verify`, `bench` |
| 7 | `ci/github-actions-hardening` | GitHub Actions CI + README polish | PENDING | — | Full test + ArchUnit + security verification |

## Local Environment Notes

- **OS:** Windows (PowerShell 5.1)
- **Java:** Temurin OpenJDK `21.0.13.1` (`JAVA_HOME` set)
- **Maven:** Not pre-installed globally — PR 1 bundles `./mvnw` / `mvnw.cmd`
- **GitHub CLI (`gh`):** Authenticated as `batraparas` (`repo`, `read:org`, `gist`, `workflow`)
- **Docker:** Installed (`docker.exe`)
- **Ollama:** Not installed locally (tests use local stubbed HTTP servers for Ollama & OpenAI-compatible wire contracts)

## Verification Log

_(Updated after each PR)_
