package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Full-screen AMOLED Find My Phone overlay (`0x16`) overriding silent mode.
 */
@Composable
fun FindPhoneOverlay(onStop: () -> Unit) {
    val colors = DarkDeskThemeTokens.colors
    val motion = LocalMotionPolicy.current
    BackHandler { onStop() }
    val pulse = if (motion.allowContinuousPulse) {
        rememberInfiniteTransition(label = "find_pulse").animateFloat(
            initialValue = 0.94f,
            targetValue = 1.10f,
            animationSpec = infiniteRepeatable(
                animation = DarkDeskMotion.tweenSpec(DarkDeskMotion.MAX_DECORATIVE_MS),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_scale"
        ).value
    } else 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .padding(28.dp)
            .testTag("find_phone_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(124.dp)
                    .graphicsLayer {
                        scaleX = pulse
                        scaleY = pulse
                    }
                    .background(colors.statusError.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = "Ringing",
                    tint = colors.statusError,
                    modifier = Modifier.size(56.dp)
                )
            }
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "Find Phone",
                style = MaterialTheme.typography.headlineLarge,
                color = colors.textPrimary
            )
            Spacer(modifier = Modifier.height(40.dp))
            Button(
                onClick = onStop,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.statusError,
                    contentColor = colors.textPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 60.dp)
                    .testTag("stop_find_phone_button")
            ) {
                Text("Stop Ringing", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
