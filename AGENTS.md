# AGENTS.md — Handoff Guide for AI Coding Agents

If you are resuming work on `hexaforge-ai` (after a session reset, model switch, or power cut), read these files in order:

1. `docs/PROGRESS.md` — exact current state, last merged PR, and next task.
2. `docs/PLAN.md` — feature-wise PR roadmap and acceptance criteria.
3. `docs/ARCHITECTURE.md` — module boundaries, ports, and security invariants.
4. `hexaforge_ai_final_build_plan.md` — original user specification.

## Non-Negotiable Rules

- **Workflow:** Plan/review/test on the higher model, delegate focused coding slices to a lower model (`flash`), review diffs carefully, then open a PR and squash-merge to `main`.
- **Hexagonal Integrity:** `hexaforge-core` must NEVER import Spring, Spring AI, Jackson, or any cloud/LLM SDK.
- **Security Invariants:**
  - `EgressGuard` defaults to `LOCAL_ONLY` and blocks non-loopback hosts.
  - `SecretScrubber` runs before ANY prompt reaches `LlmAdvisorPort` / `ChatClient`.
  - Canonical path validation is required for AST file reads and unified diff patch targets.
  - Golden-master verification fails closed on unallowlisted semantic diffs.
- **Windows / PowerShell 5.1:** Use `;` instead of `&&` in PowerShell 5.1 commands; invoke `./mvnw.cmd` for Maven builds.
- **Always update `docs/PROGRESS.md`** before merging each PR (or immediately after) so state is never lost.
