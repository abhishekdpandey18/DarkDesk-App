package com.example

/**
 * Single source of truth for mandatory DarkDesk in-product version branding,
 * Protocol v2.3 wire constants, and shared BLE/UDP proximity constants.
 *
 * Versioning scheme:
 * - Major prompt / feature series: `v2.2` (`2.2.0`) -> `v2.3` (`2.3.0`) -> `v2.4` (`2.4.0`)
 * - Iterative refinements / docs / patches: `v2.4.1`, `v2.4.2`, ...
 */
object AppVersion {
    const val APP_NAME = "DarkDesk"
    const val APP_SERIES_VERSION = "v2.4"
    const val APP_VERSION = "v2.4.0"
    const val SEMVER = "2.4.0"
    const val APP_PLATFORM = "Android App"
    const val DISPLAY_TITLE = "$APP_NAME $APP_VERSION"
    const val COMPANION_TITLE = "Companion · $APP_VERSION"
    const val APP_FULL_TITLE = DISPLAY_TITLE
    const val APP_ABOUT_TITLE = "$APP_FULL_TITLE ($APP_PLATFORM)"
    const val CLIENT_VERSION_NUMBER = SEMVER
    const val PROTOCOL_VERSION = "2.3"
    const val PROTOCOL_LABEL = "Protocol v$PROTOCOL_VERSION"

    // Shared Protocol v2.3 ports & proximity discovery
    const val VIDEO_PORT = 5900
    const val CONTROL_PORT = 5901
    const val AUDIO_PORT = 5902
    const val WEBCAM_PORT = 5903
    const val BEACON_UDP_PORT = 5904
    const val SFTP_BRIDGE_PORT = 5904
    const val WEB_PANEL_PORT = 5905
    const val WEB_PANEL_URL = "http://127.0.0.1:$WEB_PANEL_PORT"
    const val BLE_PROXIMITY_SERVICE_UUID = "7a4d2b10-5901-4d61-b2c8-000000002100"
    const val BEACON_MULTICAST_GROUP = "239.255.77.88"

    val V23_CANONICAL_CAPABILITIES: List<String> = listOf(
        "auto_control",
        "on_demand_display",
        "mega_shade_12",
        "two_way_macros",
        "live_cmd_output",
        "bundle_transfer"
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
}
