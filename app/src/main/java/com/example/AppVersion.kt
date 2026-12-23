package com.example

/**
 * Single source of truth for mandatory DarkDesk v1.7.2 in-product version branding
 * and Protocol v1.7 constants.
 */
object AppVersion {
    const val APP_NAME = "DarkDesk"
    const val APP_VERSION = "v1.7.2"
    const val APP_FULL_TITLE = "$APP_NAME $APP_VERSION"
    const val CLIENT_VERSION_NUMBER = "1.7.2"
    const val PROTOCOL_VERSION = "1.7"

    // Protocol v1.7 ports
    const val VIDEO_PORT = 5900
    const val CONTROL_PORT = 5901
    const val AUDIO_PORT = 5902
    const val WEBCAM_PORT = 5903
    const val SFTP_BRIDGE_PORT = 5904
    const val WEB_PANEL_PORT = 5905
    const val WEB_PANEL_URL = "http://127.0.0.1:$WEB_PANEL_PORT"

    const val GITHUB_REPO = "abhishekdpandey18/DarkDesk"
    const val GITHUB_RELEASES_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    const val GITHUB_RELEASES_URL = "https://github.com/$GITHUB_REPO/releases"
}
