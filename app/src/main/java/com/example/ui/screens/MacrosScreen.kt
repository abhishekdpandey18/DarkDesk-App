package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.DarkDeskViewModel
import com.example.data.CompanionActionButton
import com.example.data.CompanionPresets
import com.example.data.LinuxKeyCodes
import com.example.data.MacroShortcut
import com.example.network.DarkDeskProtocol
import com.example.ui.components.OneUiBottomDialog
import com.example.ui.components.OneUiCardGroup
import com.example.ui.components.OneUiGroupDivider
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiScaffold
import com.example.ui.components.OneUiSettingRow
import com.example.ui.components.PillButtonVariant
import com.example.ui.components.macroIconForKey
import com.example.ui.components.parseOptionalHexColor
import com.example.ui.theme.DarkDeskThemeTokens
import java.util.UUID

@Composable
fun MacrosScreen(viewModel: DarkDeskViewModel) {
    val macros by viewModel.macros.collectAsStateWithLifecycle()
    val deckButtons by viewModel.companionActions.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    var editingMacro by remember { mutableStateOf<MacroShortcut?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editingAction by remember { mutableStateOf<CompanionActionButton?>(null) }
    var showActionEditor by remember { mutableStateOf(false) }

    OneUiScaffold(
        title = "Macros",
        subtitle = "${macros.size} keys · ${deckButtons.size} deck",
        topBarActions = {
            IconButton(
                onClick = { viewModel.resetMacrosToDefault() },
                modifier = Modifier
                    .testTag("macros_reset_button")
                    .semantics { contentDescription = "Reset macros to defaults" }
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    tint = DarkDeskThemeTokens.colors.textPrimary
                )
            }
        },
        floatingActionButton = {
            OneUiPillButton(
                text = "Add",
                onClick = {
                    editingMacro = null
                    showEditor = true
                },
                leadingIcon = Icons.Rounded.Add,
                testTag = "add_macro_fab"
            )
        }
    ) {
        item(key = "macro_preview_strip") {
            OneUiCardGroup(title = "Edge Bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    macros.forEach { macro ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.triggerMacro(macro, showToastIfDisconnected = true)
                                }
                                .testTag("macro_preview_chip_${macro.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = macroIconForKey(macro.iconKey),
                                    contentDescription = null,
                                    tint = DarkDeskThemeTokens.colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = macro.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = DarkDeskThemeTokens.colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "macro_list_group") {
            OneUiCardGroup(title = "Edge Keys") {
                macros.forEachIndexed { index, macro ->
                    if (index > 0) OneUiGroupDivider(hasLeadingIcon = true)
                    OneUiSettingRow(
                        title = macro.label,
                        subtitle = macro.comboDisplay,
                        useMonospaceSubtitle = true,
                        leadingIcon = macroIconForKey(macro.iconKey),
                        onClick = {
                            editingMacro = macro
                            showEditor = true
                        },
                        testTag = "macro_item_row_${macro.id}",
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.moveMacro(index, -1) },
                                    enabled = index > 0,
                                    modifier = Modifier.semantics { contentDescription = "Move ${macro.label} up" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = null,
                                        tint = if (index > 0) DarkDeskThemeTokens.colors.textSecondary
                                        else DarkDeskThemeTokens.colors.textTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.moveMacro(index, 1) },
                                    enabled = index < macros.lastIndex,
                                    modifier = Modifier.semantics { contentDescription = "Move ${macro.label} down" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                        tint = if (index < macros.lastIndex) DarkDeskThemeTokens.colors.textSecondary
                                        else DarkDeskThemeTokens.colors.textTertiary,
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
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        tint = DarkDeskThemeTokens.colors.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.deleteMacro(macro.id) },
                                    modifier = Modifier.semantics { contentDescription = "Delete ${macro.label}" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = DarkDeskThemeTokens.colors.statusError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
        item(key = "companion_deck_header_group") {
            OneUiCardGroup(title = "Deck") {
                deckButtons.forEachIndexed { index, button ->
                    if (index > 0) OneUiGroupDivider(hasLeadingIcon = true)
                    val tint = parseOptionalHexColor(
                        button.colorHex,
                        if (button.isDestructive) DarkDeskThemeTokens.colors.statusError
                        else DarkDeskThemeTokens.colors.accent
                    )
                    OneUiSettingRow(
                        title = button.label,
                        subtitle = if (button.isDestructive) "${button.actionId} · confirms" else button.actionId,
                        useMonospaceSubtitle = true,
                        leadingIcon = macroIconForKey(button.iconKey),
                        leadingIconTint = tint,
                        leadingContainerColor = tint.copy(alpha = 0.14f),
                        onClick = {
                            editingAction = button
                            showActionEditor = true
                        },
                        testTag = "deck_item_row_${button.id}",
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.moveCompanionAction(index, -1) },
                                    enabled = index > 0,
                                    modifier = Modifier.semantics { contentDescription = "Move ${button.label} up" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = null,
                                        tint = if (index > 0) DarkDeskThemeTokens.colors.textSecondary
                                        else DarkDeskThemeTokens.colors.textTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.moveCompanionAction(index, 1) },
                                    enabled = index < deckButtons.lastIndex,
                                    modifier = Modifier.semantics { contentDescription = "Move ${button.label} down" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                        tint = if (index < deckButtons.lastIndex) DarkDeskThemeTokens.colors.textSecondary
                                        else DarkDeskThemeTokens.colors.textTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.deleteCompanionAction(button.id) },
                                    modifier = Modifier.semantics { contentDescription = "Delete ${button.label}" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = DarkDeskThemeTokens.colors.statusError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    )
                }
                OneUiGroupDivider(hasLeadingIcon = false)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OneUiPillButton(
                        text = "Add Action",
                        leadingIcon = Icons.Rounded.Add,
                        variant = PillButtonVariant.SECONDARY,
                        onClick = {
                            editingAction = null
                            showActionEditor = true
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "add_deck_button"
                    )
                    OneUiPillButton(
                        text = "Defaults",
                        variant = PillButtonVariant.GHOST,
                        onClick = viewModel::resetCompanionActionsToDefault,
                        testTag = "reset_deck_button"
                    )
                }
            }
        }
    }

    if (showEditor) {
        MacroEditorDialog(
            existing = editingMacro,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                viewModel.addOrUpdateMacro(saved)
                showEditor = false
            }
        )
    }

    if (showActionEditor) {
        CompanionActionEditorDialog(
            existing = editingAction,
            onDismiss = { showActionEditor = false },
            onSave = { saved ->
                viewModel.addOrUpdateCompanionAction(saved)
                showActionEditor = false
            }
        )
    }
}

@Composable
private fun CompanionActionEditorDialog(
    existing: CompanionActionButton?,
    onDismiss: () -> Unit,
    onSave: (CompanionActionButton) -> Unit
) {
    var label by remember(existing) { mutableStateOf(existing?.label ?: "") }
    var actionId by remember(existing) { mutableStateOf(existing?.actionId ?: "LOCK_SCREEN") }
    var selectedIcon by remember(existing) { mutableStateOf(existing?.iconKey ?: "bolt") }
    var colorHex by remember(existing) { mutableStateOf(existing?.colorHex ?: "") }

    val sanitizedId = DarkDeskProtocol.sanitizeActionId(actionId)
    val isValid = label.trim().isNotEmpty() && DarkDeskProtocol.isValidActionId(sanitizedId)

    OneUiBottomDialog(
        title = if (existing == null) "Add Action" else "Edit Action",
        onDismissRequest = onDismiss,
        confirmText = "Save",
        confirmEnabled = isValid,
        onConfirm = {
            if (isValid) {
                onSave(
                    CompanionActionButton(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        actionId = sanitizedId,
                        label = label.trim(),
                        iconKey = selectedIcon,
                        colorHex = colorHex,
                        isDestructive = sanitizedId in CompanionPresets.destructiveActionIds
                    )
                )
            }
        }
    ) {
        val tfColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DarkDeskThemeTokens.colors.accent,
            unfocusedBorderColor = DarkDeskThemeTokens.colors.borderDivider,
            focusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
            unfocusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
            focusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
            unfocusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
            focusedLabelColor = DarkDeskThemeTokens.colors.accent,
            unfocusedLabelColor = DarkDeskThemeTokens.colors.textSecondary,
            cursorColor = DarkDeskThemeTokens.colors.accent
        )
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text("Label") },
            placeholder = { Text("Lock Screen") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = tfColors,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = actionId,
            onValueChange = { actionId = it.uppercase() },
            label = { Text("Action ID") },
            placeholder = { Text("CUSTOM_BACKUP") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = tfColors,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompanionPresets.allowlistedActionIds.forEach { (id, presetLabel) ->
                val selected = sanitizedId == id
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) DarkDeskThemeTokens.colors.accentSoft
                    else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            actionId = id
                            if (label.isBlank()) label = presetLabel
                        }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = id,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) DarkDeskThemeTokens.colors.accent
                            else DarkDeskThemeTokens.colors.textPrimary
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text("Icon", style = MaterialTheme.typography.labelMedium, color = DarkDeskThemeTokens.colors.textSecondary)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompanionPresets.availableIcons.forEach { iconKey ->
                val selected = selectedIcon == iconKey
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) DarkDeskThemeTokens.colors.accentSoft
                            else DarkDeskThemeTokens.colors.bgSurfaceInteractive
                        )
                        .clickable { selectedIcon = iconKey },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = macroIconForKey(iconKey),
                        contentDescription = iconKey,
                        tint = if (selected) DarkDeskThemeTokens.colors.accent else DarkDeskThemeTokens.colors.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text("Color", style = MaterialTheme.typography.labelMedium, color = DarkDeskThemeTokens.colors.textSecondary)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompanionPresets.accentSwatches.forEach { (name, hex) ->
                val selected = colorHex == hex
                val swatch = parseOptionalHexColor(hex, DarkDeskThemeTokens.colors.accent)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) swatch.copy(alpha = 0.18f) else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { colorHex = hex }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) swatch else DarkDeskThemeTokens.colors.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroEditorDialog(
    existing: MacroShortcut?,
    onDismiss: () -> Unit,
    onSave: (MacroShortcut) -> Unit
) {
    var label by remember(existing) { mutableStateOf(existing?.label ?: "") }
    var selectedIcon by remember(existing) { mutableStateOf(existing?.iconKey ?: "bolt") }
    var modifiers by remember(existing) { mutableIntStateOf(existing?.modifiers?.toInt() ?: DarkDeskProtocol.MOD_CTRL.toInt()) }
    var selectedKeyName by remember(existing) {
        val initial = LinuxKeyCodes.namedKeys.firstOrNull { it.second == existing?.keycode }?.first ?: "Z"
        mutableStateOf(initial)
    }

    val comboPreview = LinuxKeyCodes.formatCombo(modifiers.toByte(), selectedKeyName)
    val isValid = label.trim().isNotEmpty()

    OneUiBottomDialog(
        title = if (existing == null) "New Macro" else "Edit Macro",
        onDismissRequest = onDismiss,
        confirmText = "Save",
        confirmEnabled = isValid,
        onConfirm = {
            if (isValid) {
                val keycode = LinuxKeyCodes.keyCodeForName(selectedKeyName)
                onSave(
                    MacroShortcut(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        label = label.trim(),
                        iconKey = selectedIcon,
                        keycode = keycode,
                        modifiers = modifiers.toByte(),
                        comboDisplay = comboPreview
                    )
                )
            }
        }
    ) {
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text("Label") },
            placeholder = { Text("Terminal") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = DarkDeskThemeTokens.colors.accent,
                unfocusedBorderColor = DarkDeskThemeTokens.colors.borderDivider,
                focusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                unfocusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                focusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
                unfocusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
                focusedLabelColor = DarkDeskThemeTokens.colors.accent,
                unfocusedLabelColor = DarkDeskThemeTokens.colors.textSecondary,
                cursorColor = DarkDeskThemeTokens.colors.accent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("macro_label_input")
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text("Modifiers", style = MaterialTheme.typography.labelMedium, color = DarkDeskThemeTokens.colors.textSecondary)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "Ctrl" to DarkDeskProtocol.MOD_CTRL.toInt(),
                "Super" to DarkDeskProtocol.MOD_SUPER.toInt(),
                "Alt" to DarkDeskProtocol.MOD_ALT.toInt(),
                "Shift" to DarkDeskProtocol.MOD_SHIFT.toInt()
            ).forEach { (name, bit) ->
                val active = (modifiers and bit) != 0
                OneUiPillButton(
                    text = name,
                    variant = if (active) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                    onClick = { modifiers = modifiers xor bit },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text("Key", style = MaterialTheme.typography.labelMedium, color = DarkDeskThemeTokens.colors.textSecondary)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LinuxKeyCodes.namedKeys.forEach { (keyName, _) ->
                val selected = selectedKeyName == keyName
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) DarkDeskThemeTokens.colors.accentSoft else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { selectedKeyName = keyName }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = keyName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) DarkDeskThemeTokens.colors.accent else DarkDeskThemeTokens.colors.textPrimary
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text("Icon", style = MaterialTheme.typography.labelMedium, color = DarkDeskThemeTokens.colors.textSecondary)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LinuxKeyCodes.availableIcons.forEach { iconKey ->
                val selected = selectedIcon == iconKey
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) DarkDeskThemeTokens.colors.accentSoft
                            else DarkDeskThemeTokens.colors.bgSurfaceInteractive
                        )
                        .clickable { selectedIcon = iconKey },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = macroIconForKey(iconKey),
                        contentDescription = iconKey,
                        tint = if (selected) DarkDeskThemeTokens.colors.accent else DarkDeskThemeTokens.colors.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Combo",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DarkDeskThemeTokens.colors.textSecondary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = comboPreview,
                    style = MaterialTheme.typography.labelSmall,
                    color = DarkDeskThemeTokens.colors.accent
                )
            }
        }
    }
}
