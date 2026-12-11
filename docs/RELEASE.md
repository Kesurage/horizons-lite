# Release notes & signing

## v0.1.0-horizons (first horizons-lite build)

Based on CodeLove 1.3.0 (commit 610587b) with:

- horizons framework + Don't-Starve-like starter game template
- typed new-file creation with auto-structure
- BYOK AI assistant (DeepSeek, Gemini, GLM, OpenRouter, Ollama, custom) with
  Talk / Build modes and agent file writes ("full access")
- new identity: `com.kesurage.horizonslite` (installs alongside CodeLove)

## Signing

`signing/horizons-release.jks` is the release key for this personal project
(PKCS12, alias `horizons`, store/key password `horizonslite2026` — same values
live in `.github/workflows/build-apk.yml`). It is committed ON PURPOSE so every
CI build produces the same signature and updates install over each other.

Consequences: anyone with repo access can build a signed horizons-lite APK.
If you ever want private signing, delete the keystore, generate a new one,
and move the four `CODELOVE_RELEASE_*` values into GitHub Actions secrets.

## Update channel

The in-app updater checks GitHub Releases of `Kesurage/horizons-lite`
(latest release → APK download). Publish updates by tagging:

```bash
git tag v0.1.1 && git push origin v0.1.1   # CI builds + attaches the APK
```

Bump `app.version_code` / `app.version_name` in `gradle.properties` first
(version_code must increase for Android updates).
