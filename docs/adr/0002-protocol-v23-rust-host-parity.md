# ADR 0002: Protocol v2.3 Wire Parity with Rust Host

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

DarkDesk App v2.4.0 must interoperate seamlessly with DarkDesk Host (Rust) v2.4 while remaining backward-compatible with v2.1, v2.2, and v2.3 host handshakes.

## Decision

Keep Protocol v2.3 (`0x00`–`0x59`) as the canonical wire version across the v2.4.0 release:
- `buildV23Handshake` emits `version = "2.4.0"`, `companion_version = "2.4.0"`, and `protocol_version = "2.3"`.
- `buildV21Handshake` remains pinned to `"2.1"` without `companion_version` for golden-vector parity.
- All framed media streams enforce `MAX_FRAME_CAP_BYTES = 16 MB`, `readFully`, and IEEE 754 `NaN`/`Infinity` clamping.
- Typed `DarkDeskError` and `DarkDeskResult` wrappers prevent uncaught exceptions on malformed streams or I/O failures.

## Consequences

- Zero wire-breaking changes for existing desktop hosts.
- Deterministic parity verified on every CI run by `ProtocolV24ParityTest` and `VersionParityTest`.
