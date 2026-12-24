package com.darkdesk.protocol

/**
 * Single source of truth for mandatory DarkDesk in-product version branding,
 * strict Protocol v2.7 wire constants, and shared port / capability constants.
 *
 * Versioning scheme:
 * - Major prompt / feature series: `v2.4` -> `v2.5` -> `v2.6` -> `v2.7` (`2.7.0`)
 * - Iterative refinements / docs / patches: `v2.7.1`, `v2.7.2`, ...
 */
object AppVersion {
    const val APP_NAME = "DarkDesk"
    const val APP_SERIES_VERSION = "v2.7"
    const val APP_VERSION = "v2.7.0"
    const val SEMVER = "2.7.0"
    const val APP_PLATFORM = "Android App"
    const val DISPLAY_TITLE = "$APP_NAME $APP_VERSION"
    const val COMPANION_TITLE = "Companion · $APP_VERSION"
    const val APP_FULL_TITLE = DISPLAY_TITLE
    const val APP_ABOUT_TITLE = "$APP_FULL_TITLE ($APP_PLATFORM)"
    const val CLIENT_VERSION_NUMBER = SEMVER
    const val PROTOCOL_VERSION = "2.7"
    const val LEGACY_COMPAT_PROTOCOL_VERSION = "2.7"
    val SUPPORTED_PROTOCOLS: Set<String> = setOf("2.7")
    const val PROTOCOL_LABEL = "Protocol v$PROTOCOL_VERSION"
    const val PAIRING_MAX_DRIFT_SECONDS = 30L * 60L

    // Shared Protocol v2.7 ports & proximity discovery
    const val VIDEO_PORT = 5900
    const val CONTROL_PORT = 5901
    const val UDP_DISCOVERY_PORT = 5901
    const val AUDIO_PORT = 5902
    const val WEBCAM_PORT = 5903
    const val BEACON_UDP_PORT = 5904
    const val SFTP_BRIDGE_PORT = 5904
    const val WEB_PANEL_PORT = 5905
    const val WEB_PANEL_URL = "http://127.0.0.1:$WEB_PANEL_PORT"
    const val BLE_PROXIMITY_SERVICE_UUID = "7a4d2b10-5901-4d61-b2c8-000000002100"
    const val BEACON_MULTICAST_GROUP = "239.255.77.88"

    val V27_INCOMING_CAPABILITIES: List<String> = listOf(
        "darkdesk.command_deck.output",
        "darkdesk.command_deck.pty",
        "darkdesk.command_deck.history",
        "darkdesk.shade_deck.sync",
        "darkdesk.companion.telemetry",
        "darkdesk.companion.clipboard",
        "darkdesk.companion.notifications",
        "darkdesk.companion.media",
        "darkdesk.display.stream",
        "darkdesk.bundle.transfer"
    )

    val V27_OUTGOING_CAPABILITIES: List<String> = listOf(
        "darkdesk.command_deck.exec",
        "darkdesk.command_deck.abort",
        "darkdesk.command_deck.elevated",
        "darkdesk.shade_deck.sync",
        "darkdesk.companion.input",
        "darkdesk.companion.clipboard",
        "darkdesk.companion.notifications",
        "darkdesk.companion.media",
        "darkdesk.display.control",
        "darkdesk.bundle.transfer"
    )

    // Preserved capability aliases for existing callers across modules
    val V25_INCOMING_CAPABILITIES: List<String> = V27_INCOMING_CAPABILITIES
    val V25_OUTGOING_CAPABILITIES: List<String> = V27_OUTGOING_CAPABILITIES

    val V23_CANONICAL_CAPABILITIES: List<String> = listOf(
        "auto_control",
        "on_demand_display",
        "mega_shade_12",
        "two_way_macros",
        "live_cmd_output",
        "bundle_transfer",
        "fast_path_tls_resume",
        "pty_abort_v27",
        "biometric_elevation"
    )

    val V21_CANONICAL_CAPABILITIES: List<String> = listOf(
        "control_plane",
        "ble_wake",
        "on_demand_display",
        "two_way_macros",
        "shade_sync",
        "bundle_transfer"
    )

    const val GITHUB_REPO = "abhishekdpandey18/DarkDesk-App"
    const val GITHUB_RELEASES_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    const val GITHUB_RELEASES_URL = "https://github.com/$GITHUB_REPO/releases"

    /**
     * Strict v2.7 protocol compatibility check (accepts `2.7`, `2.7.x`, `v2.7`, `v2.7.x`).
     */
    fun isProtocolSupported(rawVersion: String?): Boolean {
        if (rawVersion.isNullOrBlank()) return false
        val cleaned = rawVersion.trim().removePrefix("v").removePrefix("V")
        val majorMinor = cleaned.split('.').take(2).joinToString(".")
        return majorMinor in SUPPORTED_PROTOCOLS
    }
}
