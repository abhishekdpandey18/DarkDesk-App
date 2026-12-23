package com.example.services

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppVersion
import com.example.data.DarkDeskDataStore
import com.example.data.UnifiedMacro
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.PerfectedMacroGrid
import com.example.ui.components.PillButtonVariant
import com.example.ui.theme.DarkDeskTheme
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Translucent One UI 7 bottom-sheet overlay launched by the "DarkDesk Deck" Quick Settings tile
 * (or when a shade tile macro requires confirmation), letting users fire macros over any app.
 */
class TransparentOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dataStore = DarkDeskDataStore(applicationContext)
        val confirmId = intent?.getStringExtra(EXTRA_CONFIRM_MACRO_ID)

        setContent {
            val settings by dataStore.settingsFlow.collectAsStateWithLifecycle(initialValue = com.example.data.DarkDeskSettings())
            val macros by dataStore.unifiedMacrosFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            val pinnedMacros = remember(macros) {
                macros.filter { it.qsSlot in 1..4 || it.showInCompanion }.ifEmpty { macros }
            }
            var pendingConfirm by remember(macros, confirmId) {
                mutableStateOf(if (!confirmId.isNullOrBlank()) macros.firstOrNull { it.id == confirmId } else null)
            }

            DarkDeskTheme(
                themeMode = settings.themeMode,
                accentPreset = settings.accentPreset,
                customAccentHex = settings.customAccentHex,
                hapticProfile = settings.hapticProfile
            ) {
                val c = DarkDeskThemeTokens.colors
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { finish() },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = c.bgSurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { /* consume sheet taps */ }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 18.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "DarkDesk Deck",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = c.textPrimary
                                    )
                                    Text(
                                        text = if (QsTileBridge.isHostConnected()) "${AppVersion.APP_FULL_TITLE} · Online" else "Host Offline",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.textSecondary
                                    )
                                }
                                IconButton(onClick = { finish() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close overlay",
                                        tint = c.textSecondary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))

                            val confirming = pendingConfirm
                            if (confirming != null) {
                                ConfirmCard(
                                    macro = confirming,
                                    onCancel = {
                                        if (!confirmId.isNullOrBlank()) finish() else pendingConfirm = null
                                    },
                                    onConfirm = {
                                        executeAndFinish(confirming, confirmed = true)
                                    }
                                )
                            } else {
                                PerfectedMacroGrid(
                                    macros = pinnedMacros.take(9),
                                    executionStates = emptyMap(),
                                    enabled = true,
                                    onTrigger = { macro ->
                                        if (macro.requireConfirm) {
                                            pendingConfirm = macro
                                        } else {
                                            executeAndFinish(macro, confirmed = false)
                                        }
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }

    private fun executeAndFinish(macro: UnifiedMacro, confirmed: Boolean) {
        val bridge = QsTileBridge.onExecuteMacro
        if (bridge == null || !QsTileBridge.isHostConnected()) {
            Toast.makeText(this, "Open DarkDesk to connect", Toast.LENGTH_SHORT).show()
        } else {
            bridge.invoke(macro, confirmed, "overlay_deck")
            Toast.makeText(this, "Sent ${macro.label}", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        const val EXTRA_CONFIRM_MACRO_ID = "extra_confirm_macro_id"
    }
}

@Composable
private fun ConfirmCard(
    macro: UnifiedMacro,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Run ${macro.label}?",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = c.textPrimary
        )
        Text(
            text = macro.detailSubtitle,
            style = MaterialTheme.typography.labelMedium,
            color = c.textSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OneUiPillButton(
                text = "Cancel",
                variant = PillButtonVariant.SECONDARY,
                onClick = onCancel,
                modifier = Modifier.weight(1f)
            )
            OneUiPillButton(
                text = "Run",
                variant = PillButtonVariant.PRIMARY,
                onClick = onConfirm,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
