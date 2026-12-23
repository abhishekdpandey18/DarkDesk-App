# DarkDesk v2.2

Low-latency Android extended display, stylus tablet, decoupled companion remote, two-way Macro Studio, customizable Notification Shade Control Deck, and `.darkdesk` portable bundle manager built with **Kotlin**, **Jetpack Compose**, and **Material 3** (Samsung One UI 7 Dark & Light).

- **App Version:** `v2.2` (`versionCode 22`, `versionName 2.2.0`)
- **Wire Protocol:** `Protocol v2.1` (`0x00`–`0x59`, backward compatible with v1.3–v2.0 hosts)
- **Repository:** [abhishekdpandey18/DarkDesk](https://github.com/abhishekdpandey18/DarkDesk)

## Decoupled Protocol v2.1 Architecture

```mermaid
flowchart LR
    Phone["DarkDesk v2.2 (Android)"]
    PC["DarkDesk Host v2.2 (Linux)"]
    Phone -- "BLE / UDP 5904 Beacon + mDNS + USB ADB" --> PC
    Phone <-- "Port 5901 · mTLS Control, Macros (0x50), Shade (0x55), SyncAck (0x59)" --> PC
    PC == "Port 5900 · On-Demand H.265/H.264 NAL (0x57 START/STOP)" ==> Phone
    PC -. "Port 5902 · Optional PCM 48kHz Audio" .-> Phone
```

## Highlights

- **Hardened Framing Engine (`Protocol.kt`)**: Big-endian control framing (`[1-byte type][2-byte length][payload]`) and 4-byte length-prefixed video/audio framing capped at `16 MB`, `EOFException` mid-frame detection, code-point-safe UTF-8 truncation, `NaN`/`Infinity` float sanitization, and `SyncLoopGuard` + `0x59 SyncAck` echo suppression.
- **Portable `.darkdesk` Bundles (`BundleManager.kt`)**: Exports & validates ZIP archives (`manifest.json` with SHA-256 checksums, secret-free `settings.json`, `macros.json`, `shade_deck.json`, and `scripts/*`) with Zip-Slip path checking and `0x58 ScriptBundlePush`.
- **Hardware Display & Audio**: `MediaCodecList` hardware low-latency negotiation with H.265 -> H.264 fallback and PCM 48 kHz playback (`AudioTrack`).
- **One UI 7 Companion & Shade**: Custom Notification Panel Deck (`RemoteViews`), Quick Settings tiles (`DarkDeskQsTiles`), mutual-TLS `AndroidKeyStore` identity with 6-digit SHA-256 verification, and 1-tap Self-Test diagnostics.

## Ports

| Port | Channel |
| --- | --- |
| `5900` | On-Demand H.265 / H.264 Video Stream (`0x57`) |
| `5901` | Control, Companion, Macros & Shade Sync (`0x00`–`0x59`) |
| `5902` | Low-Latency PCM Audio |
| `5903` | Webcam Feed |
| `5904` | UDP Proximity Beacon & SAF File Bridge |
| `5905` | Host Web Panel (`http://127.0.0.1:5905`) |

## Build & Verify (v2.2.0)

```bash
# Run full JVM & Robolectric test suites
./gradlew :app:testDebugUnitTest --stacktrace

# Run Android Lint checks
./gradlew :app:lintDebug

# Build versioned Debug APK (app/build/outputs/apk/debug/DarkDesk-App-v2.2-debug.apk)
./gradlew :app:assembleDebug
```

### Release Signing Environment Variables

Release builds read upload signing credentials from environment variables (never committed):

- `KEYSTORE_PATH` — path to your `.jks` upload keystore
- `STORE_PASSWORD` — keystore password
- `KEY_PASSWORD` — key alias password (`upload`)

## Troubleshooting

- **Conscrypt `InaccessibleObjectException` on JDK 17–25 tests**: Configured automatically via `--add-opens` in `app/build.gradle.kts` (`testOptions.unitTests.all`).
- **QR Scan hangs when local port 5900 is open**: Fixed in `DarkDeskViewModel` via `didAutoUsbConnect` race guard so launch USB probing never overrides manual/QR sessions.
- **No video frames on connect**: Ensure host uses Protocol v2.1 `0x57` (`DisplaySessionControl`) or v1.x/v2.0 compatibility mode and check ADB reverse (`adb reverse tcp:5900 tcp:5900 && adb reverse tcp:5901 tcp:5901`).

## License

MIT © 2026 Abhishek Pandey ([LICENSE](LICENSE))
