# ADR 0003: KDE-Inspired 4-Pillar Core & Protocol v2.5 Security Parity

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

DarkDesk App v2.5.0 aligns with DarkDesk Host (Rust) v2.5 security guarantees while remaining backward-compatible with Protocol v2.3 hosts. It must eliminate identity-confusion (**CVE-2025-66270**) and stale pairing-code (**CVE-2025-32898**) attack surfaces and prevent large file/bundle transfers from blocking control traffic on Port 5901.

## Decision

Organize the single `:app` module around four UI-agnostic pillars:
1. **Protocol (`core/protocol`):** Pre-TLS minimal identity, post-TLS encrypted identity, capability lists, and `PayloadTransferInfo` descriptors supporting both `Protocol v2.5` and `Protocol v2.3`.
2. **Security (`core/security`):** 3-phase mutual-TLS correlation aborting immediately on pre/post-TLS `device_id` or `protocol_version` mismatch (**CVE-2025-66270**), constant-time SPKI SHA-256 pinning, and 30-minute expiring pairing codes hashed over `SHA-256(pubKeyA || pubKeyB || timestamp)` (**CVE-2025-32898**).
3. **Transport (`core/transport`):** Pluggable `LinkProvider`s (`USB` > `LAN` > `BLE`) promoting links inside `DarkDeskDevice` without dropping state, plus an out-of-band resumable `PayloadStreamer` with bounded 64 KB buffers, constant-time bearer tokens, streaming SHA-256 verification, and canonical path-traversal jailing.
4. **Plugin Registry (`core/plugin`):** Dual-peer capability intersection gated by `DeviceRole` (`ADMIN`, `STANDARD`, `VIEWER`, `GUEST`).

## Consequences

- Security invariants are enforced directly in unit-tested domain classes (`TlsHandshakeSecurityTest`, `PayloadStreamerTest`, `ProtocolV25ParityTest`).
- Zero breaking changes for existing Protocol v2.3 desktop hosts.
