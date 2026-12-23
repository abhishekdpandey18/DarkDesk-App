package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Samsung One UI 7 Dark Palette (Default AMOLED)
val BgCanvas = Color(0xFF000000)
val BgSurface = Color(0xFF17171A)
val BgSurfaceElevated = Color(0xFF1C1C20)
val BgSurfaceInteractive = Color(0xFF222226)
val BgSurfacePressed = Color(0xFF2E2E34)
val BgSurfaceSubtle = Color(0xFF0E0E11)

// Samsung One UI 7 Light Palette (crisp surface separation & WCAG AA+ text contrast)
val LightBgCanvas = Color(0xFFF1F2F6)
val LightBgSurface = Color(0xFFFFFFFF)
val LightBgSurfaceElevated = Color(0xFFFFFFFF)
val LightBgSurfaceInteractive = Color(0xFFE3E5EC)
val LightBgSurfacePressed = Color(0xFFD3D6E0)
val LightBgSurfaceSubtle = Color(0xFFE8EAF0)
val LightTextPrimary = Color(0xFF121317)
val LightTextSecondary = Color(0xFF4C4F59)
val LightTextTertiary = Color(0xFF666A75)
val LightBorderDivider = Color(0xFFD5D8E2)
val LightSwitchTrackOff = Color(0xFFB3B7C3)

val AccentCyan = Color(0xFF00E5FF)
val AccentCyanPressed = Color(0xFF00B8CC)
val AccentCyanSoft = Color(0x2400E5FF)
val AccentCyanBorder = Color(0x4D00E5FF)
val AccentCyanOnLight = Color(0xFF006B7D)
val TextOnCyan = Color(0xFF001418)

val PresetBlue = Color(0xFF3E91FF)
val PresetBluePressed = Color(0xFF2272DB)
val PresetBlueOnLight = Color(0xFF1659B8)
val PresetGreen = Color(0xFF00E676)
val PresetGreenPressed = Color(0xFF00B85E)
val PresetGreenOnLight = Color(0xFF00763B)

val TextPrimary = Color(0xFFFAFAFA)
val TextSecondary = Color(0xFF9A9AA2)
val TextTertiary = Color(0xFF64646C)
val BorderDivider = Color(0xFF26262B)
val SwitchTrackOff = Color(0xFF3A3A40)

val StatusSuccess = Color(0xFF00E676)
val StatusSearching = Color(0xFF3E91FF)
val StatusWarning = Color(0xFFFFB300)
val StatusError = Color(0xFFFF5252)
val StatusErrorContainer = Color(0xFF331416)
val LightStatusErrorContainer = Color(0xFFFFE5E7)

enum class ThemeMode(val id: String, val label: String) {
    DARK("dark", "Dark"),
    LIGHT("light", "Light");

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class HapticProfile(val id: String, val label: String) {
    STRONG("strong", "Strong"),
    SUBTLE("subtle", "Subtle"),
    OFF("off", "Off");

    companion object {
        fun fromId(id: String?): HapticProfile = entries.firstOrNull { it.id == id } ?: SUBTLE
    }
}

/**
 * User-selectable accent presets. Default is [CYAN] (#00E5FF).
 */
enum class AccentPreset(
    val id: String,
    val label: String,
    val primary: Color,
    val pressed: Color,
    val soft: Color,
    val border: Color,
    val onAccent: Color,
    val onLightContent: Color
) {
    CYAN(
        id = "cyan",
        label = "Cyan",
        primary = AccentCyan,
        pressed = AccentCyanPressed,
        soft = AccentCyanSoft,
        border = AccentCyanBorder,
        onAccent = TextOnCyan,
        onLightContent = AccentCyanOnLight
    ),
    BLUE(
        id = "blue",
        label = "One UI Blue",
        primary = PresetBlue,
        pressed = PresetBluePressed,
        soft = Color(0x243E91FF),
        border = Color(0x4D3E91FF),
        onAccent = Color(0xFF04142B),
        onLightContent = PresetBlueOnLight
    ),
    GREEN(
        id = "green",
        label = "Neon Green",
        primary = PresetGreen,
        pressed = PresetGreenPressed,
        soft = Color(0x2400E676),
        border = Color(0x4D00E676),
        onAccent = Color(0xFF001F0F),
        onLightContent = PresetGreenOnLight
    );

    companion object {
        fun fromId(id: String?): AccentPreset = entries.firstOrNull { it.id == id } ?: CYAN
    }
}

fun parseHexColorOrNull(hex: String): Color? {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or rgb)
}

fun computeOnAccent(accent: Color): Color =
    if (accent.luminance() > 0.42f) Color(0xFF001418) else Color(0xFFFAFAFA)

/**
 * Computes the WCAG contrast ratio (1..21) between two opaque colors.
 */
fun contrastRatio(foreground: Color, background: Color): Float {
    val l1 = foreground.luminance()
    val l2 = background.luminance()
    val lighter = maxOf(l1, l2)
    val darker = minOf(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/**
 * Darkens a vivid accent color until it achieves at least [minContrast] on [LightBgSurface]
 * so custom hex accents remain crisp and readable as text/icon foregrounds in light mode.
 */
fun computeAccessibleAccentForLight(accent: Color, minContrast: Float = 4.6f): Color {
    var candidate = accent
    var steps = 0
    while (contrastRatio(candidate, LightBgSurface) < minContrast && steps < 20) {
        candidate = Color(
            red = candidate.red * 0.86f,
            green = candidate.green * 0.86f,
            blue = candidate.blue * 0.86f,
            alpha = 1f
        )
        steps++
    }
    return candidate
}

@Immutable
data class DarkDeskExtendedColors(
    val isLight: Boolean = false,
    val bgCanvas: Color = BgCanvas,
    val bgSurface: Color = BgSurface,
    val bgSurfaceElevated: Color = BgSurfaceElevated,
    val bgSurfaceInteractive: Color = BgSurfaceInteractive,
    val bgSurfacePressed: Color = BgSurfacePressed,
    val bgSurfaceSubtle: Color = BgSurfaceSubtle,
    val borderDivider: Color = BorderDivider,
    val switchTrackOff: Color = SwitchTrackOff,
    val textPrimary: Color = TextPrimary,
    val textSecondary: Color = TextSecondary,
    val textTertiary: Color = TextTertiary,
    /** Filled accent used for solid CTA backgrounds, switch tracks, and active slider fills. */
    val accent: Color = AccentCyan,
    /** High-contrast foreground accent used for text, icons, and badges on surface/canvas backgrounds. */
    val accentContent: Color = AccentCyan,
    val accentPressed: Color = AccentCyanPressed,
    val accentSoft: Color = AccentCyanSoft,
    val accentBorder: Color = AccentCyanBorder,
    val textOnAccent: Color = TextOnCyan,
    val statusSuccess: Color = StatusSuccess,
    val statusSearching: Color = StatusSearching,
    val statusWarning: Color = StatusWarning,
    val statusError: Color = StatusError,
    val statusErrorContainer: Color = StatusErrorContainer,
    val accentPreset: AccentPreset = AccentPreset.CYAN
)
