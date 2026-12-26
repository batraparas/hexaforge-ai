# HexaForge AI — Resumable Progress Ledger

> **For recovery after power cut or model exhaustion:**
> Read `AGENTS.md`, `docs/PLAN.md`, and the table below. Resume from the first item that is not `DONE`.

## Current State

- **Active Branch:** `main`
- **Last Completed Milestone:** `v0.2.0` released across Maven Central (`io.github.batraparas`), GitHub Releases, GHCR, GitHub Packages, Homebrew tap, and Scoop bucket; real OSS PR [HackermanMe/spring-flashapi#60](https://github.com/HackermanMe/spring-flashapi/pull/60) **MERGED** (Spring Boot 3.4.1, 3.5.16, 4.2.0 CI green).
- **Next Action:** List `hexaforge-ai` in relevant public awesome-lists / registries (`spring-ai-community/awesome-spring-ai`, etc.).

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
| 7 | `ci/github-actions-hardening` | GitHub Actions CI + README polish | DONE | [#7](https://github.com/batraparas/hexaforge-ai/pull/7) (`5d895a0`) | Tests, ArchUnit, zero-egress SDK check, JAR build, smoke test |
| 8 | `feat/java-antipattern-rules` | 5 deterministic `JAVA_ANTIPATTERN` AST rules | DONE | [#8](https://github.com/batraparas/hexaforge-ai/pull/8) (`5f63ca5`) | `field-injection`, `empty-catch-block`, `print-stack-trace`, `unchecked-optional-get`, `string-concat-in-loop` |
| 9 | `feat/spring-ai-chatclient-tools` | Spring AI `ChatClient` + `@Tool` loop adapter | DONE | [#9](https://github.com/batraparas/hexaforge-ai/pull/9) (`7d89084`) | `SpringAiChatClientAdvisorAdapter`, `AdvisorPromptSupport`, 4/4 stubbed `ChatModel` tests green |
| 10 | `docs/update-readme` | README update (JAVA_ANTIPATTERN rules, `apply`, Spring AI table) | DONE | [#10](https://github.com/batraparas/hexaforge-ai/pull/10) (`e4cb658`) | Updated docs & test counts |
| 11 | `fix/real-world-audit-signal` | Real OSS audit validation & signal-to-noise fixes | DONE | [#11](https://github.com/batraparas/hexaforge-ai/pull/11) (`601cde3`) | PetClinic `27→16`, RealWorld `40→31` findings; 61/61 tests green |
| 12 | `fix/skip-mvn-and-openai-url` | Skip `.mvn/`, ignore collection accessors, fix Gemini URL | DONE | [#12](https://github.com/batraparas/hexaforge-ai/pull/12) (`6c6995a`) | Live Google AI Studio `suggest` verified end-to-end |
| 13 | `feat/dx-presets-and-launcher` | `hexaforge` launcher scripts, provider presets, `.env.local` | DONE | [#13](https://github.com/batraparas/hexaforge-ai/pull/13) (`2e0df61`) | Real OSS PR: [spring-flashapi#60](https://github.com/HackermanMe/spring-flashapi/pull/60) |
| 14 | `docs/live-demo-and-usage` | Live `docs/DEMO.md` + streamlined `README.md` usage guide | DONE | [#14](https://github.com/batraparas/hexaforge-ai/pull/14) (`8cb644f`) | Real measured bench: `785.84ms → 99.97ms → 6.35ms` (`PASS`) |
| 15 | `ci/fix-dep-check` | Fix `dependency:list` step in CI | DONE | [#15](https://github.com/batraparas/hexaforge-ai/pull/15) (`c46739f`) | CI green |
| 16–17 | `feat/release-and-packaging` / `ci/fix-release-token` | Release workflow (`v0.1.0` / `v0.1.1`) | DONE | [#16](https://github.com/batraparas/hexaforge-ai/pull/16), [#17](https://github.com/batraparas/hexaforge-ai/pull/17) | GitHub Releases, GHCR, GitHub Packages, Homebrew/Scoop |
| 18 | `ci/strict-quality-security-gates` | E2E verify/bench, Docker build, Gitleaks, Dependabot | DONE | [#18](https://github.com/batraparas/hexaforge-ai/pull/18) (`b5a3433`) | Both strict CI jobs green |
| 29 | `feat/maven-central-publishing` | Switch `groupId` to `io.github.batraparas` & publish `v0.2.0` | DONE | [#29](https://github.com/batraparas/hexaforge-ai/pull/29) (`70cbe3c`) | Deployment `572312e5-3530-46b8-94cc-dfc7af23527d` validated on Central |
| 30 | `docs/add-install-channels` | Install channels table & Maven Central/Release badges | DONE | [#30](https://github.com/batraparas/hexaforge-ai/pull/30) (`78c5ff0`) | All 6 install channels documented |
| 31 | `docs/mark-flashapi-merged` | Mark `spring-flashapi#60` merged | DONE | PR #31 | Passed Spring Boot 3.4.1 / 3.5.16 / 4.2.0 CI |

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
