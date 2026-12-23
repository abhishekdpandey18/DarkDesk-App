# Changelog

All notable changes to **DarkDesk** (Android App) are documented in this file.

## [2.2.0] - 2026-12-24
### Added
- Centralized single-source-of-truth versioning in `AppVersion.kt` (`v2.2`, `Protocol v2.1`) synced with `gradle/libs.versions.toml` (`versionCode = 22`, `versionName = "2.2.0"`, archive `DarkDesk-App-v2.2`).
- `SyncLoopGuard` and `SyncAckTracker` in `Protocol.kt` with deterministic `0x59` `SyncAck`, monotonic `updated_at_ms` conflict resolution, and equal-timestamp SHA-256 tie-breaking to eliminate `0x50`/`0x55` echo loops.
- `ProtocolV22ParityTest` covering branding, 16 MB frame cap, mid-frame EOF errors, UTF-8 multi-byte code-point truncation, `NaN`/`Infinity` coordinate sanitization, and `SyncAck` echo suppression.
- Updated GitHub Actions CI & tag-driven Release workflow (`.github/workflows/android-ci.yml`) running unit tests, Android Lint, debug/release builds, and SHA-256 checksum generation.

### Fixed
- Raised `MAX_VIDEO_FRAME_BYTES` to `16 MB` (`16 * 1024 * 1024`) with bounded 4-byte length validation and explicit `EOFException` handling.
- Fixed IEEE 754 `Float.NaN` and `±Infinity` slipping through Kotlin `.coerceIn(...)` on `Pointer` (`0x01`), `Stylus` (`0x02`), `MediaCommand` (`0x0B`), `MediaState` (`0x0A`), and `PresenterEvent` (`0x15`) codecs.
- Fixed UTF-8 filename truncation splitting multi-byte code points near `FileChunk` (`0x07`) 255-byte header limits and wrapped `ControlStreamDecoder.feed` compaction in `try/finally` with a 2 MB accumulation guard.
- Resolved launch USB loopback auto-connect race condition in `DarkDeskViewModel` so manual/QR connections are never hijacked mid-handshake.

## [2.1.0] - 2026-12-24
### Added
- Protocol v2.1 wire extensions: canonical handshake (`0x00`), decoupled `DisplaySessionControl` (`0x57`), `ScriptBundlePush` (`0x58`), and `SyncAck` (`0x59`).
- `BundleManager` for portable `.darkdesk` ZIP archives with SHA-256 `manifest.json` verification, selective Merge/Replace restore, and `scripts/` sync.
- Multi-cycle QR & TLS stress tests (`QrClientConnectionStressTest`, `QrUiAndServiceStabilityTest`) and Conscrypt `--add-opens` test JVM arguments for JDK 25 compatibility.

## [2.0.0]
### Added
- Customizable Notification Shade Control Deck (`0x55`, `0x56`) with One UI 7 Shade Studio, live preview, and lock-screen privacy guard.

## [1.9.0]
### Added
- Bidirectional Macro Studio & Quick Settings tiles (`0x50`–`0x54`) with live script output sheets and offline sync queue.

## [1.8.0]
### Added
- Hardware `MediaCodec` H.265 -> H.264 fallback, low-latency `WifiLock` (`SessionTransportGuard`), Hardware Self-Test diagnostics, and GitHub Releases semantic version checker.

## [1.6.0] - [1.7.0]
### Added
- Mutual-TLS 1.3/1.2 pairing (`AndroidKeyStore`), ecosystem suite (`0x10`–`0x1D`), and productivity/DevOps hub (`0x20`–`0x4C`).

## [1.0.0] - [1.5.0]
### Added
- Initial wireless/USB virtual display receiver, PCM 48 kHz audio channel, stylus input, and Companion telemetry (`0x01`–`0x0F`).
