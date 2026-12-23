package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.core.ui.rememberMotionPolicy

val LocalDarkDeskColors = staticCompositionLocalOf { DarkDeskExtendedColors() }
val LocalHapticProfile = staticCompositionLocalOf { HapticProfile.SUBTLE }

fun performProfiledHaptic(
    haptic: HapticFeedback,
    profile: HapticProfile,
    emphasize: Boolean = false
) {
    when (profile) {
        HapticProfile.OFF -> return
        HapticProfile.STRONG -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        HapticProfile.SUBTLE -> haptic.performHapticFeedback(
            if (emphasize) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
        )
    }
}

object DarkDeskThemeTokens {
    val FocusBlockCorner = 26.dp
    val SheetCorner = 28.dp
    val DialogEdgeMargin = 16.dp
    val RowRippleCorner = 18.dp
    val IconContainerCorner = 13.dp
    val GroupSpacing = 14.dp
    val ScreenHorizontalPadding = 16.dp
    val DesktopMaxContentWidth = 900.dp
    val SidebarWidth = 260.dp
    val MinTouchTarget = 48.dp
    val DividerThickness = 1.dp
    val DividerInset = 22.dp
    val DividerIconInset = 64.dp

    const val SPRING_STIFFNESS = DarkDeskMotion.SPRING_STIFFNESS
    const val SPRING_DAMPING = DarkDeskMotion.SPRING_DAMPING

    val colors: DarkDeskExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDarkDeskColors.current

    val hapticProfile: HapticProfile
        @Composable
        @ReadOnlyComposable
        get() = LocalHapticProfile.current
}

val DarkDeskShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(18.dp),
    medium = RoundedCornerShape(26.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(999.dp)
)

@Composable
fun DarkDeskTheme(
    accentPreset: AccentPreset = AccentPreset.CYAN,
    themeMode: ThemeMode = ThemeMode.DARK,
    customAccentHex: String = "",
    hapticProfile: HapticProfile = HapticProfile.SUBTLE,
    content: @Composable () -> Unit
) {
    val isLight = themeMode == ThemeMode.LIGHT
    val customColor = parseHexColorOrNull(customAccentHex)
    val accentPrimary = customColor ?: accentPreset.primary
    val onAccent = if (customColor != null) computeOnAccent(customColor) else accentPreset.onAccent
    val accentPressed = if (customColor != null) customColor.copy(alpha = 0.82f) else accentPreset.pressed
    val accentSoft = accentPrimary.copy(alpha = if (isLight) 0.14f else 0.14f)
    val accentBorder = accentPrimary.copy(alpha = if (isLight) 0.36f else 0.30f)

    val colorScheme = if (isLight) {
        lightColorScheme(
            primary = accentPrimary,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            onPrimaryContainer = if (customColor != null) accentPrimary else Color(0xFF006B78),
            secondary = LightBgSurfaceInteractive,
            onSecondary = LightTextPrimary,
            secondaryContainer = LightBgSurfaceElevated,
            onSecondaryContainer = LightTextPrimary,
            tertiary = Color(0xFF00A854),
            onTertiary = Color.White,
            background = LightBgCanvas,
            onBackground = LightTextPrimary,
            surface = LightBgCanvas,
            onSurface = LightTextPrimary,
            surfaceVariant = LightBgSurface,
            onSurfaceVariant = LightTextSecondary,
            surfaceContainerLowest = LightBgSurface,
            surfaceContainerLow = LightBgSurfaceSubtle,
            surfaceContainer = LightBgSurface,
            surfaceContainerHigh = LightBgSurfaceElevated,
            surfaceContainerHighest = LightBgSurfaceInteractive,
            outline = LightBorderDivider,
            outlineVariant = LightBorderDivider,
            error = Color(0xFFD92D20),
            onError = Color.White,
            errorContainer = LightStatusErrorContainer,
            onErrorContainer = Color(0xFF7A271A)
        )
    } else {
        darkColorScheme(
            primary = accentPrimary,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            onPrimaryContainer = accentPrimary,
            secondary = BgSurfaceInteractive,
            onSecondary = TextPrimary,
            secondaryContainer = BgSurfaceElevated,
            onSecondaryContainer = TextPrimary,
            tertiary = StatusSuccess,
            onTertiary = Color(0xFF002110),
            background = BgCanvas,
            onBackground = TextPrimary,
            surface = BgCanvas,
            onSurface = TextPrimary,
            surfaceVariant = BgSurface,
            onSurfaceVariant = TextSecondary,
            surfaceContainerLowest = BgCanvas,
            surfaceContainerLow = BgSurfaceSubtle,
            surfaceContainer = BgSurface,
            surfaceContainerHigh = BgSurfaceElevated,
            surfaceContainerHighest = BgSurfaceInteractive,
            outline = BorderDivider,
            outlineVariant = BorderDivider,
            error = StatusError,
            onError = Color(0xFF2B0004),
            errorContainer = StatusErrorContainer,
            onErrorContainer = Color(0xFFFFB4AB)
        )
    }

    val extendedColors = if (isLight) {
        DarkDeskExtendedColors(
            isLight = true,
            bgCanvas = LightBgCanvas,
            bgSurface = LightBgSurface,
            bgSurfaceElevated = LightBgSurfaceElevated,
            bgSurfaceInteractive = LightBgSurfaceInteractive,
            bgSurfacePressed = LightBgSurfacePressed,
            bgSurfaceSubtle = LightBgSurfaceSubtle,
            borderDivider = LightBorderDivider,
            switchTrackOff = LightSwitchTrackOff,
            textPrimary = LightTextPrimary,
            textSecondary = LightTextSecondary,
            textTertiary = LightTextTertiary,
            accent = accentPrimary,
            accentPressed = accentPressed,
            accentSoft = accentSoft,
            accentBorder = accentBorder,
            textOnAccent = onAccent,
            statusSuccess = Color(0xFF00A854),
            statusSearching = PresetBluePressed,
            statusWarning = Color(0xFFC47F00),
            statusError = Color(0xFFD92D20),
            statusErrorContainer = LightStatusErrorContainer,
            accentPreset = accentPreset
        )
    } else {
        DarkDeskExtendedColors(
            isLight = false,
            accent = accentPrimary,
            accentPressed = accentPressed,
            accentSoft = accentSoft,
            accentBorder = accentBorder,
            textOnAccent = onAccent,
            accentPreset = accentPreset
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = isLight
            insetsController.isAppearanceLightNavigationBars = isLight
        }
    }

    val motionPolicy = rememberMotionPolicy()

    CompositionLocalProvider(
        LocalDarkDeskColors provides extendedColors,
        LocalHapticProfile provides hapticProfile,
        LocalMotionPolicy provides motionPolicy
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DarkDeskTypography,
            shapes = DarkDeskShapes,
            content = content
        )
    }
}
