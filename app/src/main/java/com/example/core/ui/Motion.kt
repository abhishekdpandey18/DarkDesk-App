package com.example.core.ui

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

/**
 * Shared One UI 7 motion contract for DarkDesk v1.7.2.
 *
 * Rules:
 * - Non-bouncy damped springs (no overshoot) across the whole app.
 * - Transitions run 150–300 ms; nothing decorative exceeds 400 ms.
 * - Always consult [LocalMotionPolicy] to respect system "Remove animations",
 *   Battery Saver, and low-RAM devices.
 */
object DarkDeskMotion {
    const val SPRING_DAMPING: Float = Spring.DampingRatioNoBouncy
    const val SPRING_STIFFNESS: Float = Spring.StiffnessMediumLow

    const val DURATION_FAST_MS: Int = 150
    const val DURATION_MEDIUM_MS: Int = 220
    const val DURATION_SLOW_MS: Int = 300
    const val MAX_DECORATIVE_MS: Int = 400

    val EaseOutDecelerate = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    fun springFloatSpec(
        visibilityThreshold: Float = 0.001f
    ) = spring<Float>(
        dampingRatio = SPRING_DAMPING,
        stiffness = SPRING_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun springDpSpec(
        visibilityThreshold: Dp? = null
    ) = spring<Dp>(
        dampingRatio = SPRING_DAMPING,
        stiffness = SPRING_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun springOffsetSpec() = spring<IntOffset>(
        dampingRatio = SPRING_DAMPING,
        stiffness = SPRING_STIFFNESS
    )

    fun <T> tweenSpec(durationMs: Int = DURATION_MEDIUM_MS): TweenSpec<T> {
        val clamped = durationMs.coerceIn(0, MAX_DECORATIVE_MS)
        return tween(durationMillis = clamped, easing = EaseOutDecelerate)
    }
}

/**
 * Runtime motion policy derived from OS accessibility and power state.
 */
@Immutable
data class MotionPolicy(
    val reduceMotion: Boolean = false,
    val powerSave: Boolean = false,
    val lowRam: Boolean = false
) {
    /** Whether non-essential fade/shimmer transitions should run. */
    val allowDecorativeMotion: Boolean
        get() = !reduceMotion && !powerSave && !lowRam

    /** Whether continuous repeating pulses (status dot, Find Phone ring) should animate. */
    val allowContinuousPulse: Boolean
        get() = !reduceMotion && !powerSave && !lowRam

    /** Effective transition duration (0 ms when animations are disabled). */
    fun effectiveDurationMs(requestedMs: Int): Int =
        if (reduceMotion) 0 else requestedMs.coerceIn(0, DarkDeskMotion.MAX_DECORATIVE_MS)
}

val LocalMotionPolicy = staticCompositionLocalOf { MotionPolicy() }

/**
 * Reads system animation scale, Battery Saver, and low-RAM status once per composition lifecycle.
 */
@Composable
fun rememberMotionPolicy(): MotionPolicy {
    val context = LocalContext.current
    return remember(context) { readMotionPolicy(context) }
}

fun readMotionPolicy(context: Context): MotionPolicy {
    val animScale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        )
    }.getOrDefault(1.0f)

    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    return MotionPolicy(
        reduceMotion = animScale == 0f,
        powerSave = powerManager?.isPowerSaveMode == true,
        lowRam = activityManager?.isLowRamDevice == true
    )
}
