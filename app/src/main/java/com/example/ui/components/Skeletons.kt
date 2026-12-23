package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Lightweight One UI 7 skeleton card placeholders.
 *
 * Uses a GPU-only alpha pulse capped at [DarkDeskMotion.MAX_DECORATIVE_MS] and becomes
 * completely static when Remove Animations, Battery Saver, or low-RAM mode is active.
 */
@Composable
fun ConnectSkeletonCard(modifier: Modifier = Modifier) {
    val pulseAlpha = rememberSkeletonAlpha()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
        color = DarkDeskThemeTokens.colors.bgSurface,
        border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer { alpha = pulseAlpha }
                    .clip(RoundedCornerShape(DarkDeskThemeTokens.IconContainerCorner))
                    .background(DarkDeskThemeTokens.colors.bgSurfaceInteractive)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(14.dp)
                        .graphicsLayer { alpha = pulseAlpha }
                        .clip(RoundedCornerShape(999.dp))
                        .background(DarkDeskThemeTokens.colors.bgSurfaceInteractive)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.35f)
                        .height(10.dp)
                        .graphicsLayer { alpha = pulseAlpha * 0.85f }
                        .clip(RoundedCornerShape(999.dp))
                        .background(DarkDeskThemeTokens.colors.bgSurfaceInteractive)
                )
            }
        }
    }
}

@Composable
fun CompanionSkeletonGrid(modifier: Modifier = Modifier) {
    val pulseAlpha = rememberSkeletonAlpha()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(2) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(92.dp),
                        shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
                        color = DarkDeskThemeTokens.colors.bgSurface,
                        border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(18.dp)
                                .fillMaxWidth(0.6f)
                                .height(12.dp)
                                .graphicsLayer { alpha = pulseAlpha }
                                .clip(RoundedCornerShape(999.dp))
                                .background(DarkDeskThemeTokens.colors.bgSurfaceInteractive)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSkeletonAlpha(): Float {
    val motion = LocalMotionPolicy.current
    if (!motion.allowDecorativeMotion) return 0.72f
    val transition = rememberInfiniteTransition(label = "skeleton_alpha")
    return transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = DarkDeskMotion.tweenSpec(DarkDeskMotion.MAX_DECORATIVE_MS),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_pulse"
    ).value
}
