# Security Policy

## Core Security Guarantees

HexaForge AI is designed to be safe for enterprise codebases and sensitive APIs:

1. **Zero-Egress Default (`LOCAL_ONLY`):** Non-loopback LLM endpoints are rejected by `EgressGuard` before any network call is attempted.
2. **Pre-Flight Secret Redaction (`SecretScrubber`):** Bearer tokens, JWTs, API keys, JDBC passwords/URLs, PII, and SQL literals are masked before entering any prompt payload — in both `LOCAL_ONLY` and `ALLOW_REMOTE` modes.
3. **Human-in-the-Loop Patching:** AI suggestions never auto-apply blindly; semantic drift in golden-master replay fails verification.
4. **Workspace Containment:** File reads for AST slicing and patch targets validate canonical paths stay within the configured `--target` root.
5. **Minimal Default Supply Chain:** Only Ollama starter dependencies are included in the default Maven build; cloud LLM SDKs are opt-in Maven profiles.

## Supported Versions

| Version | Supported |
| ------- | --------- |
| `main` / 0.x | Yes |

## Reporting a Vulnerability

Please do **not** open a public issue with exploit details for security vulnerabilities.
Instead, use GitHub Security Advisories (**Security → Report a vulnerability**) or contact the maintainer privately. Include steps to reproduce, affected module, and impact assessment.
