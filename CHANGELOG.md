# Changelog

All notable changes to **DarkDesk** (Android App) are documented in this file.

### Versioning Convention
- **Major prompt / feature milestones:** `v2.3` -> `v2.4` -> `v2.5` -> `v2.6` -> `v2.7` (`2.7.0`)
- **Slight improvements, UI polish, docs & patches:** `v2.7.1`, `v2.7.2`, ...

## [2.7.0] - 2026-12-24
### Added
- Multi-module Gradle architecture split: `:core:protocol` (pure JVM single-source `AppVersion` & v2.7 command/abort contracts), `:core:transport` (L1 `TrustedHostCache`, TLS 1.3 `SSLSessionContext` resumption, 3-lane Happy Eyeballs `FastPathTrustConnect`), and `:feature:command-deck` (`MacroButtonUiState`, `MacroButtonController`, finite-pulse `MacroActionCard`, ANSI `LivePtyTerminalSheet` with `Stop (Ctrl+C)`, and dedicated `CommandHistoryScreen`).
- Dedicated **History** tab in adaptive bottom nav / sidebar rail with status badges, tabular-numeral durations, 1-tap **Re-run**, **Copy Output**, and live PTY inspection.
- `0x5A CommandAbort` (`SIGINT`/`SIGTERM`/`SIGKILL`) and extended `0x53`/`0x54` fields (`exec_id`, `biometric_verified`, `requires_root`, `aborted`).
- Biometric elevation gate (`Elevated / Sudo` toggle in Macro Studio editor) prompting native `BiometricPrompt` before dispatching elevated macros.
- Automated suites: `MacroButtonGlowResetTest`, `FastPathTrustConnectTest`, `ProtocolV27ParityTest`, and multi-module `VersionParityTest`.

### Fixed
- Permanently eliminated the stuck macro button glow bug by replacing persistent `RUNNING` highlight with a deterministic `Idle -> Firing (250ms) -> Idle` finite `Animatable` pulse, `3s` hard watchdog timeout, `finally` reset, and `ON_STOP` lifecycle cleanup.

### Changed
- Upgraded single-source versioning to `v2.7.0` (`versionCode = 270`, `versionName = "2.7.0"`, strict `Protocol v2.7` host contract).
- Updated `README.md`, `SECURITY.md`, and CI artifact naming to `darkdesk-v2.7.0-apks`.

## [2.6.2] - 2026-12-24
### Added
- Dual-wire frame codec (`core/protocol/Frame.kt`) matching `crates/darkdesk-protocol/src/frame.rs` with first-byte auto-detection (`0x7B` `'{'` newline-delimited KDE-style JSON `NetworkPacket` with `64 KB` line guard vs canonical binary `[1-byte opcode][2-byte big-endian length][payload]` with `16 MB` max-frame cap).
- Stateless UDP `5901` broadcast discovery (`core/transport/LanUdpTcpLinkProvider.kt`) with active Wi-Fi `Network` binding, `MulticastLock` + `WifiLock(WIFI_MODE_FULL_LOW_LATENCY)`, IPv4 subnet broadcast calculation, and loopback self-test.
- 1-tap **Broadcast** pill action in `HostConnectionSheet` and `"UDP 5901 Loopback"` + `"Dual-Wire Frame"` checks in `HardwareSelfTest`.
- Automated `DualWireFrameTest` and `ProtocolV26GoldenVectorTest` verification suites.

### Changed
- Upgraded single-source versioning to `v2.6.2` (`versionCode = 262`, `versionName = "2.6.2"`, `Protocol v2.6` backward compatible with `2.3`–`2.6` hosts).
- Upgraded toolchain to **Kotlin `2.5.0`** and **Compose BOM `2026.12.00`** while keeping pinned SDK levels and protected signing configs.
- Updated `README.md`, `SECURITY.md`, and CI artifact naming to `darkdesk-v2.6.2-apks`.

## [2.5.0] - 2026-12-24
### Added
- KDE Connect–inspired 4-pillar core (`core/protocol`, `core/security`, `core/transport`, `core/plugin`): `PreTlsIdentity`, `PeerIdentity`, `PayloadTransferInfo`, `LinkProvider` → `DarkDeskDevice`, out-of-band resumable `PayloadStreamer`, and role-gated `DarkDeskPluginRegistry`.
- 3-phase mutual-TLS identity correlation (**CVE-2025-66270** defense) aborting immediately on pre/post-TLS `device_id` or `protocol_version` mismatch.
- Time-dependent pairing verification (**CVE-2025-32898** defense) enforcing a 30-minute timestamp freshness window and rotating 6-digit codes via `SHA-256(pubKeyA || pubKeyB || timestamp)`.
- Security and parity test suites: `ProtocolV25ParityTest`, `TlsHandshakeSecurityTest`, and `PayloadStreamerTest`, plus ADR `0003-kde-4-pillar-protocol-v25.md`.

### Changed
- Upgraded single-source versioning to `v2.5.0` (`versionCode = 250`, `versionName = "2.5.0"`, `Protocol v2.5` with backward compatibility for `Protocol v2.3` hosts).
- Updated `SECURITY.md`, `README.md`, `proguard-rules.pro`, and CI artifact naming to `darkdesk-v2.5.0-apks`.

## [2.4.0] - 2026-12-24
### Added
- Typed sealed `DarkDeskError` and `DarkDeskResult` hierarchy (`core/error`) for safe network, TLS, protocol, bundle, permission, and I/O failures without unsafe `!!` assertions.
- Deterministic `SecretBuffer` zeroization helpers for sensitive pairing tokens and PIN buffers.
- Exponential backoff with bounded jitter (`UnifiedAutoConnector.computeBackoffDelayMs`) alongside active Wi-Fi network binding and lowest-RTT race selection.
- Full repository hygiene suite: dual `MIT OR Apache-2.0` `LICENSE`, `SECURITY.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, Architecture Decision Records (`docs/adr/`), and tag-triggered `.github/workflows/release.yml`.
- Automated `ProtocolV24ParityTest` covering Rust host v2.4.0 handshake parity, `16 MB` frame cap, `NaN`/`Infinity` clamping, typed errors, buffer zeroization, and backoff jitter.

### Changed
- Upgraded single-source versioning to `v2.4.0` (`versionCode = 240`, `versionName = "2.4.0"`, archive `DarkDesk-App-v2.4.0`, `Protocol v2.3`).
- Expanded `proguard-rules.pro` keep rules for typed error and security abstractions.
- Updated `VersionParityTest` and CI artifact naming to `darkdesk-v2.4.0-apks`.

## [2.3.2] - 2026-12-24
### Added
- Single-source `SEMVER`, `DISPLAY_TITLE`, and `COMPANION_TITLE` constants in `AppVersion.kt` with automated `VersionParityTest` zero-drift scanner.
- `companion_version` field in v2.3 canonical handshake (`0x00`) preserving exact v2.1 parity.
- Explicit active Wi-Fi `Network` binding in `UnifiedAutoConnector` and live `"Host vX.Y.Z"` pill with outdated warning tint in Companion header.

### Fixed
- Eliminated remaining hardcoded `v1.x`/`v2.x` strings across widgets, notification XML layouts, Companion UI, and Protocol self-test messages.

## [2.3.1] - 2026-12-24
### Added
- Command-First `CONTROL_FIRST` auto-connect architecture, 12-button Mega Notification Shade (`6/8/9/12` grids), custom macro card spans/swatches/emojis, and Quick Run command sheet.

## [2.2.3] - 2026-12-24
### Added
- Published public GitHub Release APK (`DarkDesk-App-v2.2.3-debug.apk` + `SHA256SUMS.txt`) and added 1-click **Download APK** badge & install section to `README.md`.

### Fixed
- Pointed `AppVersion.GITHUB_REPO` to `abhishekdpandey18/DarkDesk-App` so in-app GitHub release checks resolve live releases accurately.
- Bumped version to `v2.2.3` (`versionCode = 2203`, `versionName = "2.2.3"`) and refreshed live UI screenshots.

## [2.2.2] - 2026-12-24
### Changed
- Added explicit **About & Origin** transparency note & badge in `README.md` crediting AI-assisted vibecoding while highlighting feature ideation and curation by `@abhishekdpandey18`.
- Bumped Android version to `v2.2.2` (`versionCode = 2202`, `versionName = "2.2.2"`, archive `DarkDesk-App-v2.2.2`) and refreshed live UI screenshots.

## [2.2.1] - 2026-12-24
### Added
- Automated real-Compose UI screenshot generator (`ScreenshotGeneratorTest` + `scripts/update-screenshots.sh`) rendering live Samsung One UI 7 screenshots into `docs/screenshots/`.
- Upgraded `README.md` with badges, 6-screen live UI gallery (`Connect Dark`, `Connect Light`, `Companion`, `Macros`, `Notification Shade Studio`, `Settings`), decoupled architecture diagram, and SemVer maintenance workflow.

### Changed
- Bumped Android release coordinates in `gradle/libs.versions.toml` and `AppVersion.kt` to `v2.2.1` (`versionCode = 2201`, `versionName = "2.2.1"`, APK archive `DarkDesk-App-v2.2.1`).

### Fixed
- Resolved a socket/coroutine disconnect deadlock in `DarkDeskClient` by closing active sockets (`unblockActiveSockets()`) prior to awaiting `cancelAndJoin()`.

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
