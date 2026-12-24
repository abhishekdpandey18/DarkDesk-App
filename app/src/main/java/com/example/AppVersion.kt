package com.example

/**
 * Compatibility bridge forwarding directly to the canonical single-source [com.darkdesk.protocol.AppVersion]
 * inside `:core:protocol` so zero duplicate version literals exist anywhere in `:app`.
 */
object AppVersion {
    const val APP_NAME = com.darkdesk.protocol.AppVersion.APP_NAME
    const val APP_SERIES_VERSION = com.darkdesk.protocol.AppVersion.APP_SERIES_VERSION
    const val APP_VERSION = com.darkdesk.protocol.AppVersion.APP_VERSION
    const val SEMVER = com.darkdesk.protocol.AppVersion.SEMVER
    const val APP_PLATFORM = com.darkdesk.protocol.AppVersion.APP_PLATFORM
    const val DISPLAY_TITLE = com.darkdesk.protocol.AppVersion.DISPLAY_TITLE
    const val COMPANION_TITLE = com.darkdesk.protocol.AppVersion.COMPANION_TITLE
    const val APP_FULL_TITLE = com.darkdesk.protocol.AppVersion.APP_FULL_TITLE
    const val APP_ABOUT_TITLE = com.darkdesk.protocol.AppVersion.APP_ABOUT_TITLE
    const val CLIENT_VERSION_NUMBER = com.darkdesk.protocol.AppVersion.CLIENT_VERSION_NUMBER
    const val PROTOCOL_VERSION = com.darkdesk.protocol.AppVersion.PROTOCOL_VERSION
    const val LEGACY_COMPAT_PROTOCOL_VERSION = com.darkdesk.protocol.AppVersion.LEGACY_COMPAT_PROTOCOL_VERSION
    val SUPPORTED_PROTOCOLS: Set<String> get() = com.darkdesk.protocol.AppVersion.SUPPORTED_PROTOCOLS
    const val PROTOCOL_LABEL = com.darkdesk.protocol.AppVersion.PROTOCOL_LABEL
    const val PAIRING_MAX_DRIFT_SECONDS = com.darkdesk.protocol.AppVersion.PAIRING_MAX_DRIFT_SECONDS

    const val VIDEO_PORT = com.darkdesk.protocol.AppVersion.VIDEO_PORT
    const val CONTROL_PORT = com.darkdesk.protocol.AppVersion.CONTROL_PORT
    const val UDP_DISCOVERY_PORT = com.darkdesk.protocol.AppVersion.UDP_DISCOVERY_PORT
    const val AUDIO_PORT = com.darkdesk.protocol.AppVersion.AUDIO_PORT
    const val WEBCAM_PORT = com.darkdesk.protocol.AppVersion.WEBCAM_PORT
    const val BEACON_UDP_PORT = com.darkdesk.protocol.AppVersion.BEACON_UDP_PORT
    const val SFTP_BRIDGE_PORT = com.darkdesk.protocol.AppVersion.SFTP_BRIDGE_PORT
    const val WEB_PANEL_PORT = com.darkdesk.protocol.AppVersion.WEB_PANEL_PORT
    const val WEB_PANEL_URL = com.darkdesk.protocol.AppVersion.WEB_PANEL_URL
    const val BLE_PROXIMITY_SERVICE_UUID = com.darkdesk.protocol.AppVersion.BLE_PROXIMITY_SERVICE_UUID
    const val BEACON_MULTICAST_GROUP = com.darkdesk.protocol.AppVersion.BEACON_MULTICAST_GROUP

    val V25_INCOMING_CAPABILITIES: List<String> get() = com.darkdesk.protocol.AppVersion.V27_INCOMING_CAPABILITIES
    val V25_OUTGOING_CAPABILITIES: List<String> get() = com.darkdesk.protocol.AppVersion.V27_OUTGOING_CAPABILITIES
    val V23_CANONICAL_CAPABILITIES: List<String> get() = com.darkdesk.protocol.AppVersion.V23_CANONICAL_CAPABILITIES
    val V21_CANONICAL_CAPABILITIES: List<String> get() = com.darkdesk.protocol.AppVersion.V21_CANONICAL_CAPABILITIES

    const val GITHUB_REPO = com.darkdesk.protocol.AppVersion.GITHUB_REPO
    const val GITHUB_RELEASES_API = com.darkdesk.protocol.AppVersion.GITHUB_RELEASES_API
    const val GITHUB_RELEASES_URL = com.darkdesk.protocol.AppVersion.GITHUB_RELEASES_URL
}
