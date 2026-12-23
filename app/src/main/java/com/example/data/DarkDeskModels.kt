package com.example.data

import androidx.compose.runtime.Immutable
import com.example.network.DarkDeskProtocol
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.HapticProfile
import com.example.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ResolutionPreset(val id: String, val label: String, val width: Int, val height: Int) {
    MATCH_DEVICE("match", "Native", 0, 0),
    HD_720P("720p", "720p", 1280, 720),
    FHD_1080P("1080p", "1080p", 1920, 1080),
    QHD_1440P("1440p", "1440p", 2560, 1440),
    CUSTOM("custom", "Custom", 1920, 1200);

    companion object {
        fun fromId(id: String?): ResolutionPreset = entries.firstOrNull { it.id == id } ?: MATCH_DEVICE
    }
}

enum class VideoCodecOption(val id: String, val label: String, val mimeType: String) {
    H264("h264", "H.264 (AVC)", "video/avc"),
    H265("h265", "H.265 (HEVC)", "video/hevc");

    companion object {
        fun fromId(id: String?): VideoCodecOption = entries.firstOrNull { it.id == id } ?: H264
    }
}

enum class InputMode(val id: String, val label: String) {
    TOUCH("touch", "Direct touch"),
    TRACKPAD("trackpad", "Trackpad");

    companion object {
        fun fromId(id: String?): InputMode = entries.firstOrNull { it.id == id } ?: TOUCH
    }
}

enum class PressureCurve(val id: String, val label: String) {
    LINEAR("linear", "Linear"),
    SOFT("soft", "Soft"),
    FIRM("firm", "Firm");

    fun mapPressure(raw: Float): Float {
        val clamped = raw.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> clamped
            SOFT -> kotlin.math.sqrt(clamped.toDouble()).toFloat()
            FIRM -> clamped * clamped
        }
    }

    companion object {
        fun fromId(id: String?): PressureCurve = entries.firstOrNull { it.id == id } ?: LINEAR
    }
}

@Immutable
data class TrustedHost(
    val id: String,
    val name: String,
    val ipAddress: String,
    val videoPort: Int = DarkDeskProtocol.DEFAULT_VIDEO_PORT,
    val controlPort: Int = DarkDeskProtocol.DEFAULT_CONTROL_PORT,
    val audioPort: Int = DarkDeskProtocol.DEFAULT_AUDIO_PORT,
    val pin: String = "",
    val lastConnectedMillis: Long = System.currentTimeMillis(),
    val sha256Pin: String = "",
    val enabledPlugins: Set<String> = DarkDeskPlugin.defaultIds(),
    val tlsEnabled: Boolean = true,
    val accessRole: AccessRole = AccessRole.STANDARD
)

@Immutable
data class ReceivedFileItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val uriString: String,
    val receivedAtMillis: Long
)

@Immutable
data class FileTransferProgress(
    val filename: String,
    val receivedChunks: Int,
    val totalChunks: Int
) {
    val fraction: Float get() = if (totalChunks <= 0) 0f else (receivedChunks.toFloat() / totalChunks).coerceIn(0f, 1f)
}

@Immutable
data class DarkDeskSettings(
    val resolutionPreset: ResolutionPreset = ResolutionPreset.MATCH_DEVICE,
    val customWidth: Int = 1920,
    val customHeight: Int = 1200,
    val refreshRateHz: Int = 60,
    val videoCodec: VideoCodecOption = VideoCodecOption.H264,
    val bitrateMbps: Int = 16,
    val adaptiveBitrate: Boolean = true,
    val audioReceiverEnabled: Boolean = true,
    val audioVolume: Float = 0.85f,
    val defaultInputMode: InputMode = InputMode.TOUCH,
    val pressureCurve: PressureCurve = PressureCurve.LINEAR,
    val palmRejection: Boolean = true,
    val hapticFeedback: Boolean = true,
    val autoSyncClipboard: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val oledBurnInProtection: Boolean = true,
    val edgeBarOnLeft: Boolean = true,
    val accentPreset: AccentPreset = AccentPreset.CYAN,
    val showTelemetryOverlay: Boolean = true,
    val autoReconnect: Boolean = true,
    val autoConnectOnUsbPlugIn: Boolean = true,
    val tlsPreferred: Boolean = true,
    val clipboardPaused: Boolean = false,
    val pingToneUri: String = "",
    val safTreeUri: String = "",
    // v1.7 preferences
    val themeMode: ThemeMode = ThemeMode.DARK,
    val customAccentHex: String = "",
    val hapticProfile: HapticProfile = HapticProfile.SUBTLE,
    val onboardingCompleted: Boolean = false,
    val gameModeEnabled: Boolean = false,
    val nightFilterEnabled: Boolean = false,
    val nightFilterWarmth: Float = 0.25f,
    val autoRotateResolution: Boolean = true,
    val kritaProfileEnabled: Boolean = false,
    val inactivityTimeoutMin: Int = 15,
    val keyRotationDays: Int = 30,
    val requireVpnOnPublicWifi: Boolean = false,
    val biometricCompanionGate: Boolean = false,
    val appLockEnabled: Boolean = false,
    val crashReportingEnabled: Boolean = false,
    val photoBackupEnabled: Boolean = false,
    val folderSyncEnabled: Boolean = false,
    val dndSyncEnabled: Boolean = false,
    val haEndpoint: String = "",
    val dockOrder: String = "display,presenter,terminal,devops,sensors,focus,remote,vault,security,panic",
    val alertThresholds: AlertThresholds = AlertThresholds()
) {
    val resolvedResolutionLabel: String
        get() = when (resolutionPreset) {
            ResolutionPreset.MATCH_DEVICE -> "Native"
            ResolutionPreset.HD_720P -> "1280×720"
            ResolutionPreset.FHD_1080P -> "1920×1080"
            ResolutionPreset.QHD_1440P -> "2560×1440"
            ResolutionPreset.CUSTOM -> "${customWidth}×${customHeight}"
        }
}

@Immutable
data class MacroShortcut(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val iconKey: String,
    val keycode: Int,
    val modifiers: Byte,
    val comboDisplay: String,
    val colorHex: String = ""
)

object LinuxKeyCodes {
    const val KEY_ESC = 1
    const val KEY_ENTER = 28
    const val KEY_BACKSPACE = 14
    const val KEY_TAB = 15
    const val KEY_SPACE = 57
    const val KEY_C = 46
    const val KEY_V = 47
    const val KEY_X = 45
    const val KEY_Z = 44
    const val KEY_A = 30
    const val KEY_S = 31
    const val KEY_F = 33
    const val KEY_W = 17
    const val KEY_T = 20
    const val KEY_L = 38
    const val KEY_SYSRQ = 99
    const val KEY_MUTE = 113

    val namedKeys: List<Pair<String, Int>> = listOf(
        "Z" to KEY_Z, "C" to KEY_C, "V" to KEY_V, "X" to KEY_X,
        "A" to KEY_A, "S" to KEY_S, "T" to KEY_T, "W" to KEY_W,
        "F" to KEY_F, "L" to KEY_L, "TAB" to KEY_TAB, "ESC" to KEY_ESC,
        "SPACE" to KEY_SPACE, "ENTER" to KEY_ENTER, "PRINT" to KEY_SYSRQ, "MUTE" to KEY_MUTE
    )

    val availableIcons: List<String> = listOf(
        "undo", "copy", "paste", "workspace", "mute", "screenshot", "terminal", "lock", "bolt"
    )

    fun keyCodeForName(name: String): Int =
        namedKeys.firstOrNull { it.first.equals(name.trim(), ignoreCase = true) }?.second ?: KEY_SPACE

    fun formatCombo(modifiers: Byte, keyName: String): String {
        val parts = mutableListOf<String>()
        if ((modifiers.toInt() and DarkDeskProtocol.MOD_CTRL.toInt()) != 0) parts += "CTRL"
        if ((modifiers.toInt() and DarkDeskProtocol.MOD_SUPER.toInt()) != 0) parts += "SUPER"
        if ((modifiers.toInt() and DarkDeskProtocol.MOD_ALT.toInt()) != 0) parts += "ALT"
        if ((modifiers.toInt() and DarkDeskProtocol.MOD_SHIFT.toInt()) != 0) parts += "SHIFT"
        parts += keyName.uppercase()
        return parts.joinToString("+")
    }

    fun defaultMacros(): List<MacroShortcut> = listOf(
        MacroShortcut("macro_undo", "Undo", "undo", KEY_Z, DarkDeskProtocol.MOD_CTRL, "CTRL+Z"),
        MacroShortcut("macro_copy", "Copy", "copy", KEY_C, DarkDeskProtocol.MOD_CTRL, "CTRL+C"),
        MacroShortcut("macro_paste", "Paste", "paste", KEY_V, DarkDeskProtocol.MOD_CTRL, "CTRL+V"),
        MacroShortcut("macro_workspace", "Workspace", "workspace", KEY_TAB, DarkDeskProtocol.MOD_SUPER, "SUPER+TAB"),
        MacroShortcut("macro_mute", "Mute", "mute", KEY_MUTE, DarkDeskProtocol.MOD_NONE, "MUTE"),
        MacroShortcut("macro_shot", "Screenshot", "screenshot", KEY_SYSRQ, DarkDeskProtocol.MOD_NONE, "PRINT"),
        MacroShortcut("macro_term", "Terminal", "terminal", KEY_T, (DarkDeskProtocol.MOD_CTRL.toInt() or DarkDeskProtocol.MOD_ALT.toInt()).toByte(), "CTRL+ALT+T")
    )
}

object MacroJsonSerializer {
    fun encode(macros: List<MacroShortcut>): String {
        val array = JSONArray()
        macros.forEach { m ->
            array.put(
                JSONObject()
                    .put("id", m.id)
                    .put("label", m.label)
                    .put("iconKey", m.iconKey)
                    .put("keycode", m.keycode)
                    .put("modifiers", m.modifiers.toInt())
                    .put("comboDisplay", m.comboDisplay)
                    .put("colorHex", m.colorHex)
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<MacroShortcut> {
        if (raw.isNullOrBlank()) return LinuxKeyCodes.defaultMacros()
        return try {
            val array = JSONArray(raw)
            val result = mutableListOf<MacroShortcut>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                result += MacroShortcut(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    label = obj.optString("label", "Macro"),
                    iconKey = obj.optString("iconKey", "bolt"),
                    keycode = obj.optInt("keycode", LinuxKeyCodes.KEY_SPACE),
                    modifiers = obj.optInt("modifiers", 0).toByte(),
                    comboDisplay = obj.optString("comboDisplay", "SPACE"),
                    colorHex = obj.optString("colorHex", "")
                )
            }
            if (result.isEmpty()) LinuxKeyCodes.defaultMacros() else result
        } catch (_: Exception) {
            LinuxKeyCodes.defaultMacros()
        }
    }
}

object TrustedHostJsonSerializer {
    fun encode(hosts: List<TrustedHost>): String {
        val array = JSONArray()
        hosts.forEach { h ->
            array.put(
                JSONObject()
                    .put("id", h.id)
                    .put("name", h.name)
                    .put("ipAddress", h.ipAddress)
                    .put("videoPort", h.videoPort)
                    .put("controlPort", h.controlPort)
                    .put("audioPort", h.audioPort)
                    .put("pin", h.pin)
                    .put("lastConnectedMillis", h.lastConnectedMillis)
                    .put("sha256Pin", h.sha256Pin)
                    .put("enabledPlugins", JSONArray(h.enabledPlugins.toList()))
                    .put("tlsEnabled", h.tlsEnabled)
                    .put("accessRole", h.accessRole.id)
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<TrustedHost> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val result = mutableListOf<TrustedHost>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val ip = obj.optString("ipAddress", "")
                if (ip.isBlank()) continue
                val pluginsJson = obj.optJSONArray("enabledPlugins")
                val plugins = if (pluginsJson != null) {
                    buildSet {
                        for (j in 0 until pluginsJson.length()) {
                            val id = pluginsJson.optString(j)
                            if (id.isNotBlank()) add(id)
                        }
                    }
                } else {
                    DarkDeskPlugin.defaultIds()
                }
                result += TrustedHost(
                    id = obj.optString("id", ip),
                    name = obj.optString("name", ip),
                    ipAddress = ip,
                    videoPort = obj.optInt("videoPort", DarkDeskProtocol.DEFAULT_VIDEO_PORT),
                    controlPort = obj.optInt("controlPort", DarkDeskProtocol.DEFAULT_CONTROL_PORT),
                    audioPort = obj.optInt("audioPort", DarkDeskProtocol.DEFAULT_AUDIO_PORT),
                    pin = obj.optString("pin", ""),
                    lastConnectedMillis = obj.optLong("lastConnectedMillis", 0L),
                    sha256Pin = obj.optString("sha256Pin", ""),
                    enabledPlugins = plugins,
                    tlsEnabled = obj.optBoolean("tlsEnabled", true),
                    accessRole = AccessRole.fromId(obj.optString("accessRole"))
                )
            }
            result.sortedByDescending { it.lastConnectedMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
