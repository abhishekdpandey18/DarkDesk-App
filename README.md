<div align="center">

# DarkDesk

**Low-latency Android extended display, stylus tablet, decoupled companion hub, two-way Macro Studio & Notification Shade Control Deck for Linux**

[![Download APK](https://img.shields.io/badge/Download_APK-v2.7.0-00E5FF?style=for-the-badge&logo=android&logoColor=white)](https://github.com/abhishekdpandey18/DarkDesk-App/releases/latest)
[![Protocol](https://img.shields.io/badge/Protocol-v2.7-3E91FF?style=for-the-badge)](core/protocol/src/main/kotlin/com/darkdesk/protocol/AppVersion.kt)
[![Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-00E676?style=for-the-badge&logo=jetpackcompose&logoColor=white)](app/build.gradle.kts)
[![Vibecoded](https://img.shields.io/badge/Built-Vibecoded_with_AI-FF9800?style=for-the-badge)](#about--origin)
[![License](https://img.shields.io/badge/License-MIT%20OR%20Apache--2.0-9A9AA2?style=for-the-badge)](LICENSE)

*Built in Kotlin + Jetpack Compose with Samsung One UI 7 Dark & Light design tokens.*

[Download APK](#download-apk) • [About & Origin](#about--origin) • [Screenshots](#screenshots) • [Architecture](#architecture) • [Build & Test](#build--verify) • [Changelog](CHANGELOG.md)

</div>

---

## Download APK

Anyone can download, install, and modify the ready-to-use APK directly from **GitHub Releases**:

- **Latest Release Page:** [GitHub Releases (`v2.7.0`)](https://github.com/abhishekdpandey18/DarkDesk-App/releases/latest)
- **Direct APK Download:** [`DarkDesk-App-v2.7.0-debug.apk`](https://github.com/abhishekdpandey18/DarkDesk-App/releases/latest/download/DarkDesk-App-v2.7.0-debug.apk) (`SHA256SUMS.txt` included on the release page)

```bash
# Optional install over USB/ADB
adb install -r DarkDesk-App-v2.7.0-debug.apk
```

*Requires Android 7.0+ (API 24+). Allow installation from unknown sources on your phone to sideload.*

---

## About & Origin

> **Transparency Note:** **DarkDesk** is a **vibecoded** project — the codebase was heavily built and iterated through AI-assisted coding rather than hand-written line by line. Every product idea, feature set, One UI 7 aesthetic choice, and companion workflow was conceived, selected, and directed by **Abhishek Pandey** ([@abhishekdpandey18](https://github.com/abhishekdpandey18)).

---

## Highlights

- **Hardened Protocol v2.1 Wire Engine (`0x00`–`0x59`)** — Big-endian `[1-byte type][2-byte length][payload]` control framing and 4-byte `16 MB` bounded media framing, `EOFException` mid-frame detection, code-point-safe UTF-8 truncation, `NaN`/`Infinity` coordinate sanitization, and `0x59 SyncAck` + monotonic `updated_at_ms` echo suppression.
- **Portable `.darkdesk` Bundles (`BundleManager`)** — Export and restore ZIP configuration bundles (`manifest.json` with SHA-256 verification, sanitized `settings.json`, `macros.json`, `shade_deck.json`, and `scripts/*`) with Zip-Slip path guards and `0x58 ScriptBundlePush`.
- **Hardware-Accelerated Extended Display (`Port 5900`)** — Dynamic `MediaCodecList` low-latency negotiation with automatic H.265 (HEVC) → H.264 (AVC) fallback and live telemetry.
- **Low-Latency Audio & Mutual-TLS (`5901` / `5902`)** — PCM 48 kHz `AudioTrack` output (`AudioFocus`), `AndroidKeyStore` EC P-256 pairing with 6-digit SHA-256 verification, and `WIFI_MODE_FULL_LOW_LATENCY` lock (`SessionTransportGuard`).
- **One UI 7 Companion, Macros & Shade Studio** — 1:1 live Notification Panel Control Deck (`RemoteViews` + lock-screen privacy guard), Quick Settings tiles, live Host telemetry, DevOps/PTY sheets, and encrypted vault.

---

## Screenshots

*Rendered directly from live Jetpack Compose views (`DarkDesk v2.7.0`) via `ScreenshotGeneratorTest`.*

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/01-connect-dark.png" width="230" alt="Connect Dark Mode" />
      <br /><sub><b>Connect (AMOLED Dark)</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/02-connect-light.png" width="230" alt="Connect Light Mode" />
      <br /><sub><b>Connect (One UI 7 Light)</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/03-companion-dark.png" width="230" alt="Companion Dashboard" />
      <br /><sub><b>Companion Hub</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/04-macros-dark.png" width="230" alt="Macro Studio" />
      <br /><sub><b>Macro Studio</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/05-shade-studio-dark.png" width="230" alt="Notification Shade Control Deck Studio" />
      <br /><sub><b>Notification Shade Studio</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/06-settings-dark.png" width="230" alt="Display & Audio Settings" />
      <br /><sub><b>Display & Audio Settings</b></sub>
    </td>
  </tr>
</table>

---

## Architecture

```mermaid
flowchart LR
    Phone["DarkDesk v2.7.0 (Android App)"]
    PC["DarkDesk Host (Rust v2.7)"]

    Phone -- "Happy Eyeballs (USB / Cached IP + TLS 1.3 Resume / UDP 5901)" --> PC
    Phone <-- "Port 5901 · Dual-Wire Control, Macros (0x50–0x54), Abort (0x5A), SyncAck (0x59)" --> PC
    PC == "Port 5900 · H.265 / H.264 NAL Stream (0x57 Control)" ==> Phone
    PC -. "Port 5902 · PCM 48 kHz Audio Stream" .-> Phone
```

### Channel Map

| Port | Channel | Wire Framing |
| --- | --- | --- |
| `5900` | Video Display (`H.265` / `H.264`) | `[4-byte length][NAL payload]` (16 MB max) |
| `5901` | Control, Companion, Macros & Shade (`0x00`–`0x59`) | `[1-byte type][2-byte length][payload]` |
| `5902` | Low-Latency PCM Audio | `[4-byte length][PCM frame]` |
| `5903` | Webcam Feed | Aux media channel |
| `5904` | UDP Presence Beacon & SAF File Bridge | Discovery / SAF bridge |
| `5905` | Host Web Panel | `http://127.0.0.1:5905` |

---

## Versioning & Screenshot Sync

DarkDesk follows strict semantic release tracks across `gradle/libs.versions.toml`, `AppVersion.kt`, `README.md`, `CHANGELOG.md`, and `docs/screenshots/`:

| Change Type | Version Progression | `versionCode` Scheme | Example |
| --- | --- | --- | --- |
| **Major Prompt / Feature Update** | `v2.1` → `v2.2` → `v2.3` | `<major><minor>00` | `2.2.0`, `2.3.0` |
| **Slight Improvement / Polish / Patch** | `v2.2.1` → `v2.2.2` → `v2.2.3` | `<major><minor><patch>` | `2.2.1` (`2201`), `2.2.2` (`2202`) |

### Refresh Screenshots After Any UI / Version Change

```bash
./scripts/update-screenshots.sh
```

This runs `ScreenshotGeneratorTest` using Robolectric Native Skia rendering and overwrites `docs/screenshots/01-*.png`..`06-*.png` directly from the current Compose UI and `AppVersion`.

---

## Build & Verify

```bash
# Run all 15 unit test suites (JVM + Robolectric UI/service verification)
./gradlew :app:testDebugUnitTest --stacktrace

# Build versioned Debug APK (app/build/outputs/apk/debug/DarkDesk-App-v2.7.0-debug.apk)
./gradlew :app:assembleDebug

# Optional wired USB tunnel for lowest latency
adb reverse tcp:5900 tcp:5900 && adb reverse tcp:5901 tcp:5901 && adb reverse tcp:5902 tcp:5902
```

### Release Signing Environment Variables

Release builds read upload keystore credentials strictly from environment variables (never committed):

- `KEYSTORE_PATH` — path to your `.jks` upload keystore
- `STORE_PASSWORD` — keystore password
- `KEY_PASSWORD` — key alias password (`upload`)

---

## Troubleshooting

- **Conscrypt `InaccessibleObjectException` on JDK 17–25 tests:** Handled automatically via `--add-opens` in [`app/build.gradle.kts`](app/build.gradle.kts#L70-L84).
- **QR connection interrupted when local port `5900` is listening:** Guarded in [`DarkDeskViewModel.kt`](app/src/main/java/com/example/DarkDeskViewModel.kt) via `@Volatile didAutoUsbConnect` checks before and after USB probing.
- **No video frames on connect:** Verify `adb reverse` port forwards or LAN mDNS firewall rules for ports `5900–5902`.

---

## License

MIT © 2026 Abhishek Pandey — see [LICENSE](LICENSE).
