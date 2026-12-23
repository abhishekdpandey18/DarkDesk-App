# DarkDesk v2.0

Low-latency Android extended display, stylus tablet, remote terminal, two-way macro studio, customizable Notification Shade Control Deck, and Linux companion suite built with **Kotlin**, **Jetpack Compose**, and **Material 3** (Samsung One UI 7 Dark & Light themes).

- **App Version:** `v2.0` (`versionCode 20`, `versionName 2.0.0`)
- **Protocol Compatibility:** `Protocol v1.9` (backward compatible with v1.3–v1.8)
- **Repository:** [abhishekdpandey18/DarkDesk](https://github.com/abhishekdpandey18/DarkDesk)

## Highlights

- **Hardware-Accelerated Display (`5900`)**: Dynamic `MediaCodecList` low-latency decoder negotiation with automatic H.265 (HEVC) → H.264 (AVC) fallback and live telemetry.
- **Control & Companion (`5901`)**: Touch/stylus input, Air Mouse, presenter remote, clipboard sync, macros, Docker/systemd DevOps, PTY terminal, encrypted AES-256-GCM vault, per-device access roles, and system health metrics.
- **Low-Latency Audio (`5902`)**: PCM 48 kHz streaming via `AudioTrack` with proper `AudioFocus` handling.
- **Mutual-Auth TLS 1.3 / 1.2**: `AndroidKeyStore` EC P-256 identity with 6-digit SHA-256 pairing verification and certificate pinning.
- **Real-Hardware Transport Guard**: Acquires `WIFI_MODE_FULL_LOW_LATENCY` lock during active sessions and detects VPN/unprotected Wi-Fi and USB ADB loopback tunnels.
- **1-Tap Hardware Self-Test**: `Settings → Diagnostics → Run` probes real video decoders, TLS Keystore, network/VPN state, USB tunnel, audio buffer, sensors, permissions, and protocol handshake, with a sanitized copyable report.
- **Live GitHub Releases Checker**: `Settings → About → Updates` compares semantic versions directly against GitHub Releases.
- **One UI 7 Light & Dark**: AMOLED Dark default and high-contrast WCAG-AA Light mode with non-bouncy spring motion (`≤ 400 ms`) honoring system animation and power-saver settings.

## Quick Start (Linux Host + USB or Wi-Fi)

1. Start the bundled Linux host daemon:
   ```bash
   python3 linux_host/darkdesk_host.py
   ```
2. Optional wired USB tunnel (lowest latency):
   ```bash
   adb reverse tcp:5900 tcp:5900 && adb reverse tcp:5901 tcp:5901 && adb reverse tcp:5902 tcp:5902
   ```
3. Open **DarkDesk v1.8** on Android, tap **Scan QR** or pick a discovered host over mDNS (`_darkdesk._tcp.`).
4. Run **Settings → Diagnostics → Self-Test** to verify decoder, network, TLS, and permissions on your device.

## Ports

| Port | Channel |
| --- | --- |
| `5900` | H.265 / H.264 Video Stream |
| `5901` | Control, Companion & Telemetry (`0x01`–`0x4C`) |
| `5902` | Low-Latency PCM Audio |
| `5903` | Webcam Feed |
| `5904` | SAF File Bridge |
| `5905` | Host Web Panel (`http://127.0.0.1:5905`) |

## Build & Test

```bash
# Run JVM & Robolectric unit tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug
```

### Release Signing Environment Variables

Release builds read signing credentials from environment variables (never committed to source control):

- `KEYSTORE_PATH` — path to your upload `.jks` keystore
- `STORE_PASSWORD` — keystore password
- `KEY_PASSWORD` — key alias password (`upload`)

## Permissions

DarkDesk requests dangerous permissions strictly on demand when the corresponding plugin is enabled (Camera, Microphone, Calendar, SMS, Phone/Call Log, Notifications, DND Policy). No broad storage permissions are used; file sharing relies on Android's Storage Access Framework and Photo Picker.

## License

MIT © 2026 Abhishek Pandey
