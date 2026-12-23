package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppVersion
import com.example.DarkDeskViewModel
import com.example.data.MacroOutputMode
import com.example.data.UnifiedMacro
import com.example.network.ConnectionState
import com.example.services.QsTileHelper
import com.example.ui.components.MacroOutputSheet
import com.example.ui.components.OneUiBottomDialog
import com.example.ui.components.OneUiCardGroup
import com.example.ui.components.OneUiGroupDivider
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiScaffold
import com.example.ui.components.OneUiSettingRow
import com.example.ui.components.PerfectedMacroGrid
import com.example.ui.components.PillButtonVariant
import com.example.ui.components.UnifiedMacroEditorDialog
import com.example.ui.components.macroIconForKey
import com.example.ui.components.parseOptionalHexColor
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * DarkDesk v1.9 Unified Two-Way Macro Studio featuring:
 * - Perfected One UI 7 squircle macro grid (`KEY_CHORD` + `HOST_COMMAND`)
 * - Bidirectional sync status & offline queue badge
 * - 1-tap Quick Settings Deck ("Add to Shade") launcher
 * - Live stdout/stderr output sheet & destructive confirmation dialog
 */
@Composable
fun MacrosScreen(viewModel: DarkDeskViewModel) {
    val c = DarkDeskThemeTokens.colors
    val context = LocalContext.current

    val macros by viewModel.unifiedMacros.collectAsStateWithLifecycle()
    val syncQueue by viewModel.macroSyncQueue.collectAsStateWithLifecycle()
    val execStates by viewModel.macroExecutionStates.collectAsStateWithLifecycle()
    val lastSyncMs by viewModel.macroLastSyncMs.collectAsStateWithLifecycle()
    val connState by viewModel.connectionState.collectAsStateWithLifecycle()

    val isOnline = connState is ConnectionState.Connected || connState is ConnectionState.LocalTestMode
    val shadeCount = remember(macros) { macros.count { it.qsSlot in 1..4 } }

    var editingMacro by remember { mutableStateOf<UnifiedMacro?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var outputMacro by remember { mutableStateOf<UnifiedMacro?>(null) }
    var confirmingMacro by remember { mutableStateOf<UnifiedMacro?>(null) }

    val syncStatusText = remember(isOnline, syncQueue.size, lastSyncMs) {
        when {
            syncQueue.isNotEmpty() -> "Offline · ${syncQueue.size} queued"
            lastSyncMs != null -> "Synced · Live"
            isOnline -> "Synced · Ready"
            else -> "Offline · Local"
        }
    }

    OneUiScaffold(
        title = "Macros",
        subtitle = "Macros · ${AppVersion.APP_FULL_TITLE}",
        topBarActions = {
            IconButton(
                onClick = { viewModel.syncMacrosNow() },
                modifier = Modifier
                    .testTag("macros_sync_button")
                    .semantics { contentDescription = "Sync macros" }
            ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, tint = c.textPrimary)
            }
            IconButton(
                onClick = { viewModel.resetUnifiedMacrosToDefault() },
                modifier = Modifier
                    .testTag("macros_reset_button")
                    .semantics { contentDescription = "Reset macros to defaults" }
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = c.textPrimary)
            }
        },
        floatingActionButton = {
            OneUiPillButton(
                text = "New Macro",
                leadingIcon = Icons.Rounded.Add,
                onClick = {
                    editingMacro = null
                    showEditor = true
                },
                testTag = "add_macro_fab"
            )
        }
    ) {
        // Status & Quick Settings Shade Card
        item(key = "macro_studio_status") {
            OneUiCardGroup(title = "Sync & Shade") {
                OneUiSettingRow(
                    title = "Sync Macros",
                    subtitle = syncStatusText,
                    leadingIcon = Icons.Rounded.Sync,
                    onClick = { viewModel.syncMacrosNow() },
                    trailing = {
                        OneUiPillButton(
                            text = "Sync",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.syncMacrosNow() },
                            testTag = "macro_sync_pill"
                        )
                    }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "DarkDesk Deck",
                    subtitle = "$shadeCount Shade Tiles",
                    leadingIcon = Icons.Rounded.GridView,
                    onClick = {
                        QsTileHelper.requestAddToShade(context, slot = 0, label = "DarkDesk Deck") { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    trailing = {
                        OneUiPillButton(
                            text = "Add to Shade",
                            variant = PillButtonVariant.GHOST,
                            onClick = {
                                QsTileHelper.requestAddToShade(context, slot = 0, label = "DarkDesk Deck") { msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            testTag = "pin_deck_to_shade_button"
                        )
                    }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Shade Deck",
                    subtitle = "Notification Panel",
                    leadingIcon = Icons.Rounded.Tune,
                    onClick = { viewModel.openNotificationStudio() },
                    testTag = "macros_shade_deck_row",
                    trailing = {
                        OneUiPillButton(
                            text = "Customize",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.openNotificationStudio() },
                            testTag = "macros_open_notif_studio_button"
                        )
                    }
                )
            }
        }

        // Empty state or Perfected One UI Macro Grid
        item(key = "macro_studio_grid") {
            if (macros.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = c.bgSurface,
                    border = BorderStroke(1.dp, c.borderDivider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = c.accentContent,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "No Macros",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = c.textPrimary
                        )
                        OneUiPillButton(
                            text = "New Macro",
                            leadingIcon = Icons.Rounded.Add,
                            onClick = {
                                editingMacro = null
                                showEditor = true
                            }
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Quick Deck",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    PerfectedMacroGrid(
                        macros = macros,
                        executionStates = execStates,
                        enabled = true,
                        onTrigger = { macro ->
                            if (macro.requireConfirm) {
                                confirmingMacro = macro
                            } else {
                                viewModel.executeUnifiedMacro(macro, confirmed = false, sourceSurface = "macro_studio")
                                if (macro.outputMode == MacroOutputMode.LIVE_SHEET) {
                                    outputMacro = macro
                                }
                            }
                        },
                        onViewOutput = { macro -> outputMacro = macro }
                    )
                }
            }
        }

        // Reorder & Edit Catalog List
        if (macros.isNotEmpty()) {
            item(key = "macro_studio_list") {
                OneUiCardGroup(title = "Catalog") {
                    macros.forEachIndexed { index, macro ->
                        if (index > 0) OneUiGroupDivider(hasLeadingIcon = true)
                        val tint = parseOptionalHexColor(macro.colorHex, c.accentContent)
                        val exec = execStates[macro.id]
                        val dynamicSub = when {
                            exec != null && exec.summaryText.isNotBlank() -> "${macro.type.badgeLabel} · ${exec.summaryText}"
                            macro.qsSlot in 1..4 -> "${macro.type.badgeLabel} · Slot ${macro.qsSlot} · ${macro.detailSubtitle}"
                            else -> "${macro.type.badgeLabel} · ${macro.detailSubtitle}"
                        }
                        OneUiSettingRow(
                            title = macro.label,
                            subtitle = dynamicSub,
                            useMonospaceSubtitle = true,
                            leadingIcon = macroIconForKey(macro.iconKey),
                            leadingIconTint = tint,
                            leadingContainerColor = tint.copy(alpha = 0.14f),
                            onClick = {
                                editingMacro = macro
                                showEditor = true
                            },
                            testTag = "macro_item_row_${macro.id}",
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { viewModel.moveUnifiedMacro(index, -1) },
                                        enabled = index > 0,
                                        modifier = Modifier.semantics { contentDescription = "Move ${macro.label} up" }
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowUpward,
                                            contentDescription = null,
                                            tint = if (index > 0) c.textSecondary else c.textTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.moveUnifiedMacro(index, 1) },
                                        enabled = index < macros.lastIndex,
                                        modifier = Modifier.semantics { contentDescription = "Move ${macro.label} down" }
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowDownward,
                                            contentDescription = null,
                                            tint = if (index < macros.lastIndex) c.textSecondary else c.textTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            editingMacro = macro
                                            showEditor = true
                                        },
                                        modifier = Modifier.semantics { contentDescription = "Edit ${macro.label}" }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = c.accentContent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteUnifiedMacro(macro.id) },
                                        modifier = Modifier.semantics { contentDescription = "Delete ${macro.label}" }
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = c.statusError,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        item(key = "macro_bottom_spacer") {
            Spacer(modifier = Modifier.height(72.dp))
        }
    }

    if (showEditor) {
        UnifiedMacroEditorDialog(
            existing = editingMacro,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                viewModel.saveUnifiedMacro(saved)
                showEditor = false
            }
        )
    }

    val pending = confirmingMacro
    if (pending != null) {
        OneUiBottomDialog(
            title = "Run ${pending.label}?",
            onDismissRequest = { confirmingMacro = null },
            confirmText = "Run",
            onConfirm = {
                confirmingMacro = null
                viewModel.executeUnifiedMacro(pending, confirmed = true, sourceSurface = "macro_studio")
                if (pending.outputMode == MacroOutputMode.LIVE_SHEET) {
                    outputMacro = pending
                }
            }
        ) {
            Text(
                text = pending.detailSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
        }
    }

    val out = outputMacro
    if (out != null) {
        MacroOutputSheet(
            macro = out,
            executionState = execStates[out.id],
            onCopy = { txt -> viewModel.copyTextToClipboard("macro output", txt) },
            onRerun = { viewModel.executeUnifiedMacro(out, confirmed = true, sourceSurface = "macro_studio") },
            onDismiss = { outputMacro = null }
        )
    }
}
