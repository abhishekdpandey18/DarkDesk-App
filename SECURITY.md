# Security Policy

## Supported Versions

| Version | Supported | Protocol |
| --- | --- | --- |
| `v2.4.x` | Yes | Protocol v2.3 |
| `< v2.4.0` | No | Upgrade recommended |

## Security Model

- **Mutual TLS (`TLSv1.3` / `TLSv1.2`)**: Control channel (`5901`) uses EC P-256 certificates stored in `AndroidKeyStore` with explicit SPKI SHA-256 fingerprint pinning and no silent insecure fallback.
- **Biometric / 2-Tap Protection**: Sensitive Notification Shade and Macro buttons require `BiometricPrompt` (with device credential/PIN fallback) or explicit two-tap confirmation.
- **Lock-Screen Redaction**: `KeyguardManager` hides sensitive labels and controls on locked screens.
- **Frame & Archive Bounds**: Video/audio frames enforce a strict `16 MB` ceiling (`MAX_FRAME_CAP_BYTES`), `NaN`/`Inf` floats are sanitized, and `.darkdesk` ZIP imports enforce path-traversal jailing (`Zip-Slip` protection).
- **Secret Handling**: Pairing tokens and key material are cleared with `SecretBuffer.wipe(...)` immediately after use.

## Reporting a Vulnerability

Please report security issues privately via GitHub Security Advisories at:
https://github.com/abhishekdpandey18/DarkDesk-App/security/advisories

Do not open public issues for unpatched security vulnerabilities.
