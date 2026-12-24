# ADR 0001: Single-Module Domain Package Architecture

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

DarkDesk Android spans protocol framing, security/mTLS, parallel transport auto-connect, Companion telemetry, Mega Notification Shade, Command Deck macros, on-demand display streaming, and `.darkdesk` bundle import/export.

## Decision

Maintain a single `:app` Gradle module with strict domain-oriented packages (`core/error`, `core/perf`, `core/ui`, `network`, `security`, `media`, `services`, `data`, `ui`, `widgets`), rather than splitting into Gradle subprojects or adding a Wear OS module at this stage.

## Consequences

- Preserves fast incremental builds and verified signing/KSP/Compose configurations.
- Keeps domain boundaries clear and R8 rules explicit.
- Allows future extraction of pure-JVM `Protocol` sources without wire-format changes.
