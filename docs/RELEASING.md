# Releasing & Packaging HexaForge AI

## Automated Channels (Triggered by Pushing a `v*` Tag)

Pushing a tag such as `v0.1.0` runs [`.github/workflows/release.yml`](../.github/workflows/release.yml) and automatically publishes to:

1. **GitHub Releases** — attaches `hexaforge-cli.jar`, `hexaforge`, `hexaforge.cmd`, and `SHA256SUMS.txt`.
2. **GitHub Container Registry (GHCR)** — pushes `ghcr.io/batraparas/hexaforge-ai:<version>` and `:latest`.
3. **GitHub Packages (Maven)** — deploys `hexaforge-core`, `hexaforge-adapters-*`, and `hexaforge-cli` to `https://maven.pkg.github.com/batraparas/hexaforge-ai`.

```bash
git tag v0.1.0
git push origin v0.1.0
```

## Channels Requiring One-Time External Setup

### Maven Central (Sonatype Central Portal)
Cannot be automated without your personal Sonatype account and GPG key:
1. Create an account at [central.sonatype.com](https://central.sonatype.com/) and verify namespace `io.github.batraparas`.
2. Generate a GPG key pair (`gpg --full-generate-key`) and publish the public key to `keyserver.ubuntu.com`.
3. Add GitHub Actions repository secrets: `CENTRAL_USERNAME`, `CENTRAL_PASSWORD`, `GPG_PRIVATE_KEY`, and `GPG_PASSPHRASE`.
4. Add `central-publishing-maven-plugin` and `maven-gpg-plugin` under a `-Prelease` profile in `pom.xml`.

### Homebrew & Scoop Taps
Ready-to-use manifests are provided in:
- [`packaging/homebrew/hexaforge.rb`](../packaging/homebrew/hexaforge.rb) → copy into a public `batraparas/homebrew-tap` repo under `Formula/hexaforge.rb` (update `sha256` from the release's `SHA256SUMS.txt`).
- [`packaging/scoop/hexaforge.json`](../packaging/scoop/hexaforge.json) → copy into a public `batraparas/scoop-bucket` repo under `bucket/hexaforge.json` (update `hash` from `SHA256SUMS.txt`).
