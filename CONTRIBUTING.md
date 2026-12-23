# Contributing to HexaForge AI

Thanks for helping make Java modernization safer and faster!

## Branch & PR Workflow

1. Create a focused feature branch off `main` (e.g., `feat/analysis-adapter-audit`).
2. Keep `hexaforge-core` **100% free** of Spring, Spring AI, and LLM SDK imports — ArchUnit enforces this in CI.
3. Write unit tests for all new behavior, including security edge cases (egress blocks, redaction, path traversal, semantic drift).
4. Run `./mvnw test` locally before opening a pull request.
5. Update `docs/PROGRESS.md` when completing a milestone.
6. Squash-merge PRs into `main` after review and passing checks.

## Commit Style

Use Conventional Commits:
- `feat: ...`
- `fix: ...`
- `docs: ...`
- `test: ...`
- `ci: ...`
- `chore: ...`

## Security Rules

- Never commit real API keys, tokens, or credentials (even in tests — use clearly synthetic placeholders).
- Never bypass `EgressGuard` or `SecretScrubber` in adapter code.
- Validate canonical file paths before reading/writing under `--target`.
