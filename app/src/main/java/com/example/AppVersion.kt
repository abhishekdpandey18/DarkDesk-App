package com.example

/**
 * Single source of truth for mandatory DarkDesk v2.2 in-product version branding,
 * Protocol v2.1 wire constants, and shared BLE/UDP proximity constants.
 */
object AppVersion {
    const val APP_NAME = "DarkDesk"
    const val APP_VERSION = "v2.2"
    const val APP_PLATFORM = "Android App"
    const val APP_FULL_TITLE = "$APP_NAME $APP_VERSION"
    const val APP_ABOUT_TITLE = "$APP_FULL_TITLE ($APP_PLATFORM)"
    const val CLIENT_VERSION_NUMBER = "2.2.0"
    const val PROTOCOL_VERSION = "2.1"
    const val PROTOCOL_LABEL = "Protocol v$PROTOCOL_VERSION"

    // Shared Protocol v2.1 ports & proximity discovery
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

    val V21_CANONICAL_CAPABILITIES: List<String> = listOf(
        "control_plane",
        "ble_wake",
        "on_demand_display",
        "two_way_macros",
        "shade_sync",
        "bundle_transfer"
    )

    const val GITHUB_REPO = "abhishekdpandey18/DarkDesk"
    const val GITHUB_RELEASES_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    const val GITHUB_RELEASES_URL = "https://github.com/$GITHUB_REPO/releases"
}
