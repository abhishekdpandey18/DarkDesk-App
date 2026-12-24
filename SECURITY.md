# Security Policy

## Supported Versions

| Version | Supported | Protocol |
| --- | --- | --- |
| `v2.7.x` | Yes | Protocol v2.7 (strict) |
| `< v2.7.0` | No | Upgrade required |

## Security Model

- **3-Phase Mutual TLS (`TLSv1.3` / `TLSv1.2`)**: Pre-TLS target validation, EC P-256 certificate pinning (no silent insecure fallback), and post-TLS encrypted identity correlation aborting immediately on mismatch (**CVE-2025-66270**).
- **Time-Dependent Pairing Verification**: Pairing requests carry Unix timestamps (30-minute max drift) and compute rotating 6-digit codes via `SHA-256(pubKeyA || pubKeyB || timestamp)` (**CVE-2025-32898**).
- **Out-of-Band `PayloadStreamer`**: Uses constant-time bearer tokens, bounded 64 KB buffers, streaming SHA-256 verification, and canonical root-directory path-traversal jailing.
- **Biometric / 2-Tap Protection**: Sensitive Notification Shade and Macro buttons require `BiometricPrompt` (with device credential/PIN fallback) or explicit two-tap confirmation.
- **Lock-Screen Redaction**: `KeyguardManager` hides sensitive labels and controls on locked screens.
- **Frame & Archive Bounds**: Video/audio frames enforce a strict `16 MB` ceiling (`MAX_FRAME_CAP_BYTES`), `NaN`/`Inf` floats are sanitized, and `.darkdesk` ZIP imports enforce path-traversal jailing (`Zip-Slip` protection).
- **Secret Handling**: Pairing tokens and key material are cleared with `SecretBuffer.wipe(...)` immediately after use.

## Reporting a Vulnerability

Please report security issues privately via GitHub Security Advisories at:
https://github.com/abhishekdpandey18/DarkDesk-App/security/advisories

Do not open public issues for unpatched security vulnerabilities.
