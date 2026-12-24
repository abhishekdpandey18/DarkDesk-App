# Contributing to DarkDesk (Android App)

Thank you for contributing to DarkDesk!

## Development Setup

- Open the project in Android Studio or build via CLI with JDK 21+.
- Never hardcode API keys or credentials; use `.env` / Secrets Panel.
- Never modify `debug.keystore`, `debug.keystore.base64`, or signing configurations.

## Versioning Mandate (Zero Drift)

All in-product version strings live in **one** place:
- `app/src/main/java/com/example/AppVersion.kt`
- Synced with `gradle/libs.versions.toml` (`darkdeskVersionCode`, `darkdeskVersionName`, `darkdeskAppArchive`)

Do **not** hardcode `v1.x` or `v2.x` strings inside Kotlin UI literals or XML resources. `VersionParityTest` enforces this automatically in CI.

## Verification Checklist

Before opening a pull request:

```bash
./gradlew :app:testDebugUnitTest --no-daemon
./gradlew :app:assembleDebug --no-daemon
```

Keep PRs focused, include unit tests for protocol or error-handling changes, and follow Samsung One UI 7 anti-clutter guidelines (1–3 word labels, live dynamic subtitles only, `48.dp+` touch targets).

## Licensing

By contributing, you agree your contributions are dual-licensed under `MIT OR Apache-2.0`.
