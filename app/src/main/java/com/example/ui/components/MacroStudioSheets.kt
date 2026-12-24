package com.example.ui.components

import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.LinuxKeyCodes
import com.example.data.MacroActionType
import com.example.data.MacroCardSpan
import com.example.data.MacroExecutionState
import com.example.data.MacroOutputMode
import com.example.data.UnifiedMacro
import com.example.data.UnifiedMacroPresets
import com.example.network.DarkDeskProtocol
import com.example.services.QsTileHelper
import com.example.ui.theme.DarkDeskThemeTokens
import java.util.UUID

/**
 * Full-featured Two-Way Macro Studio editor supporting both KEY_CHORD and HOST_COMMAND macros,
 * curated icons/monograms, 8 One UI swatches, multi-surface placement, and API 33+ "Add to Shade".
 */
@Composable
fun UnifiedMacroEditorDialog(
    existing: UnifiedMacro?,
    onDismiss: () -> Unit,
    onSave: (UnifiedMacro) -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    val context = LocalContext.current

    var label by remember(existing) { mutableStateOf(existing?.label ?: "") }
    var actionType by remember(existing) { mutableStateOf(existing?.type ?: MacroActionType.KEY_CHORD) }
    var iconKey by remember(existing) { mutableStateOf(existing?.iconKey ?: "terminal") }
    var monogram by remember(existing) { mutableStateOf(existing?.monogram ?: "") }
    var colorHex by remember(existing) { mutableStateOf(existing?.colorHex ?: "#00E5FF") }

    // Key chord fields
    var modifiers by remember(existing) { mutableIntStateOf(existing?.modifiers?.toInt() ?: DarkDeskProtocol.MOD_CTRL.toInt()) }
    var selectedKeyName by remember(existing) {
        mutableStateOf(LinuxKeyCodes.namedKeys.firstOrNull { it.second == existing?.keycode }?.first ?: "T")
    }
    var stepDelayMs by remember(existing) { mutableStateOf((existing?.stepDelayMs ?: 0).toString()) }

    // Host command fields
    var command by remember(existing) { mutableStateOf(existing?.command ?: "") }
    var scriptPath by remember(existing) { mutableStateOf(existing?.scriptPath ?: "") }
    var cwd by remember(existing) { mutableStateOf(existing?.cwd ?: "") }
    var timeoutStr by remember(existing) { mutableStateOf((existing?.timeoutSeconds ?: 30).toString()) }
    var requireConfirm by remember(existing) { mutableStateOf(existing?.requireConfirm ?: false) }
    var outputMode by remember(existing) { mutableStateOf(existing?.outputMode ?: MacroOutputMode.LIVE_SHEET) }

    // Surface placement
    var showInCompanion by remember(existing) { mutableStateOf(existing?.showInCompanion ?: true) }
    var showInEdgeBar by remember(existing) { mutableStateOf(existing?.showInEdgeBar ?: true) }
    var showInWidget by remember(existing) { mutableStateOf(existing?.showInWidget ?: false) }
    var qsSlot by remember(existing) { mutableIntStateOf(existing?.qsSlot ?: 0) }

    // v2.3.1 Command Deck card styling
    var category by remember(existing) { mutableStateOf(existing?.category ?: "System") }
    var cardSpan by remember(existing) { mutableStateOf(existing?.span ?: MacroCardSpan.ONE_BY_ONE) }
    var emoji by remember(existing) { mutableStateOf(existing?.emoji ?: "") }
    var badgeOverride by remember(existing) { mutableStateOf(existing?.badgeOverride ?: "") }
    var borderGlow by remember(existing) { mutableStateOf(existing?.borderGlow ?: false) }
    var hapticStrength by remember(existing) { mutableIntStateOf(existing?.hapticStrength ?: 1) }
    var requiresRoot by remember(existing) { mutableStateOf(existing?.requiresRoot ?: false) }

    val comboPreview = LinuxKeyCodes.formatCombo(modifiers.toByte(), selectedKeyName)
    val isValid = label.trim().isNotEmpty() && when (actionType) {
        MacroActionType.KEY_CHORD -> true
        MacroActionType.HOST_COMMAND -> command.trim().isNotEmpty() || scriptPath.trim().isNotEmpty()
    }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.accentContent,
        unfocusedBorderColor = c.borderDivider,
        focusedContainerColor = c.bgSurfaceInteractive,
        unfocusedContainerColor = c.bgSurfaceInteractive,
        focusedTextColor = c.textPrimary,
        unfocusedTextColor = c.textPrimary,
        focusedLabelColor = c.accentContent,
        unfocusedLabelColor = c.textSecondary,
        cursorColor = c.accentContent
    )

    OneUiBottomDialog(
        title = if (existing == null) "New Macro" else "Edit Macro",
        onDismissRequest = onDismiss,
        confirmText = "Save",
        confirmEnabled = isValid,
        onConfirm = {
            if (isValid) {
                onSave(
                    UnifiedMacro(
                        id = existing?.id ?: "mac_${UUID.randomUUID().toString().take(8)}",
                        label = label.trim().take(28),
                        type = actionType,
                        iconKey = iconKey,
                        monogram = monogram.trim().take(2),
                        colorHex = colorHex,
                        keycode = LinuxKeyCodes.keyCodeForName(selectedKeyName),
                        modifiers = modifiers.toByte(),
                        keyChord = comboPreview,
                        stepDelayMs = (stepDelayMs.toIntOrNull() ?: 0).coerceIn(0, 500),
                        command = command.trim(),
                        scriptPath = scriptPath.trim(),
                        cwd = cwd.trim(),
                        timeoutSeconds = (timeoutStr.toIntOrNull() ?: 30).coerceIn(5, 300),
                        requireConfirm = requireConfirm,
                        outputMode = outputMode,
                        showInCompanion = showInCompanion,
                        showInEdgeBar = showInEdgeBar,
                        showInWidget = showInWidget,
                        qsSlot = qsSlot,
                        category = category.trim().ifBlank { "System" },
                        span = cardSpan,
                        badgeOverride = badgeOverride.trim().uppercase().take(4),
                        emoji = emoji.trim().take(4),
                        borderGlow = borderGlow,
                        hapticStrength = hapticStrength,
                        order = existing?.order ?: 0,
                        updatedAtMs = System.currentTimeMillis(),
                        pendingHostApproval = existing?.pendingHostApproval ?: (actionType == MacroActionType.HOST_COMMAND),
                        requiresRoot = requiresRoot
                    )
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Mode Switch: Key Chord vs Host Command
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MacroActionType.entries.forEach { mode ->
                    OneUiPillButton(
                        text = mode.displayLabel,
                        variant = if (actionType == mode) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                        onClick = { actionType = mode },
                        modifier = Modifier.weight(1f),
                        testTag = "macro_type_${mode.id}"
                    )
                }
            }

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label") },
                placeholder = { Text("Deploy App") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = tfColors,
                modifier = Modifier.fillMaxWidth().testTag("macro_label_input")
            )

            if (actionType == MacroActionType.KEY_CHORD) {
                Text("Modifiers", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                Text("Key · $comboPreview", style = MaterialTheme.typography.labelMedium, color = c.accentContent)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LinuxKeyCodes.namedKeys.forEach { (keyName, _) ->
                        HubChip(keyName, selected = selectedKeyName == keyName) { selectedKeyName = keyName }
                    }
                }
                OutlinedTextField(
                    value = stepDelayMs,
                    onValueChange = { stepDelayMs = it.filter(Char::isDigit).take(3) },
                    label = { Text("Step Delay (ms)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Command") },
                    placeholder = { Text("git status -sb") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth().testTag("macro_command_input")
                )
                OutlinedTextField(
                    value = scriptPath,
                    onValueChange = { scriptPath = it },
                    label = { Text("Script Path") },
                    placeholder = { Text("~/.config/darkdesk/scripts/run.sh") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cwd,
                        onValueChange = { cwd = it },
                        label = { Text("CWD") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = tfColors,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = timeoutStr,
                        onValueChange = { timeoutStr = it.filter(Char::isDigit).take(3) },
                        label = { Text("Timeout (s)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        colors = tfColors,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Output Mode", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MacroOutputMode.entries.forEach { mode ->
                        HubChip(mode.label, selected = outputMode == mode) { outputMode = mode }
                    }
                }
                ToggleLine("Require Confirm", requireConfirm) { requireConfirm = it }
            }

            // Icon + Monogram + Color Swatches
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Icon", style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.weight(1f))
                OutlinedTextField(
                    value = monogram,
                    onValueChange = { monogram = it.take(2) },
                    label = { Text("Monogram") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = tfColors,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                UnifiedMacroPresets.curatedIcons.forEach { key ->
                    val selected = iconKey == key && monogram.isBlank()
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) c.accentSoft else c.bgSurfaceInteractive)
                            .clickable {
                                iconKey = key
                                monogram = ""
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = macroIconForKey(key),
                            contentDescription = key,
                            tint = if (selected) c.accentContent else c.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Text("Color", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UnifiedMacroPresets.oneUiSwatches.forEach { (name, hex) ->
                    val swatchColor = parseOptionalHexColor(hex, c.accent)
                    val selected = colorHex.equals(hex, ignoreCase = true)
                    Surface(
                        onClick = { colorHex = hex },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) swatchColor.copy(alpha = 0.22f) else c.bgSurfaceInteractive
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(swatchColor))
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) c.textPrimary else c.textSecondary
                            )
                        }
                    }
                }
            }

            // Command Deck Category, Size Span, Badge, Glow & Haptics
            Text("Category", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                UnifiedMacroPresets.defaultCategories.filter { it != "All" }.forEach { cat ->
                    HubChip(cat, selected = category.equals(cat, ignoreCase = true)) { category = cat }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = emoji,
                    onValueChange = { emoji = it.take(4) },
                    label = { Text("Emoji") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = tfColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = badgeOverride,
                    onValueChange = { badgeOverride = it.uppercase().take(4) },
                    label = { Text("Badge") },
                    placeholder = { Text("CMD") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = tfColors,
                    modifier = Modifier.weight(1f)
                )
            }

            Text("Card Size", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MacroCardSpan.entries.forEach { sp ->
                    HubChip(sp.label, selected = cardSpan == sp) { cardSpan = sp }
                }
            }

            Text("Haptics", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Off", 1 to "Soft", 2 to "Strong").forEach { (level, labelText) ->
                    HubChip(labelText, selected = hapticStrength == level) { hapticStrength = level }
                }
            }

            ToggleLine("Border Glow", borderGlow) { borderGlow = it }
            if (actionType == MacroActionType.HOST_COMMAND) {
                ToggleLine("Elevated / Sudo", requiresRoot) { requiresRoot = it }
            }

            // Multi-surface placement + Quick Settings Slot (1..4)
            Text("Surfaces", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HubChip("Companion", selected = showInCompanion) { showInCompanion = !showInCompanion }
                HubChip("Edge Bar", selected = showInEdgeBar) { showInEdgeBar = !showInEdgeBar }
                HubChip("Widget", selected = showInWidget) { showInWidget = !showInWidget }
            }

            Text("Shade Tile Slot", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "None", 1 to "Slot 1", 2 to "Slot 2", 3 to "Slot 3", 4 to "Slot 4").forEach { (slot, title) ->
                    HubChip(title, selected = qsSlot == slot) { qsSlot = slot }
                }
            }

            if (qsSlot in 1..4) {
                OneUiPillButton(
                    text = "Add to Shade",
                    variant = PillButtonVariant.SECONDARY,
                    onClick = {
                        QsTileHelper.requestAddToShade(context, qsSlot, label.ifBlank { "DarkDesk $qsSlot" }) { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "macro_add_to_shade_button"
                )
            }
        }
    }
}

@Composable
private fun ToggleLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = DarkDeskThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = if (c.isLight) c.accentContent else c.accent
            )
        )
    }
}

/**
 * Live stdout / stderr terminal output sheet for HOST_COMMAND macros (`0x54`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacroOutputSheet(
    macro: UnifiedMacro,
    executionState: MacroExecutionState?,
    onCopy: (String) -> Unit,
    onRerun: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    val outputText = buildString {
        if (!executionState?.stdout.isNullOrBlank()) {
            appendLine(executionState?.stdout?.trimEnd())
        }
        if (!executionState?.stderr.isNullOrBlank()) {
            if (isNotEmpty()) appendLine()
            appendLine("[stderr]")
            appendLine(executionState?.stderr?.trimEnd())
        }
        if (isEmpty()) append("No output yet.")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgSurfaceElevated,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SheetHeaderRow(title = macro.label, actionLabel = "Re-run", onAction = onRerun)
            Text(
                text = executionState?.summaryText?.ifBlank { macro.detailSubtitle } ?: macro.detailSubtitle,
                style = MaterialTheme.typography.labelMedium,
                color = c.accentContent
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (c.isLight) Color(0xFF16181F) else Color(0xFF0A0B0E),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = outputText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = Color(0xFFE6EDF3),
                    modifier = Modifier
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OneUiPillButton(
                    text = "Copy Output",
                    variant = PillButtonVariant.SECONDARY,
                    onClick = { onCopy(outputText) },
                    modifier = Modifier.weight(1f)
                )
                OneUiPillButton(
                    text = "Close",
                    variant = PillButtonVariant.PRIMARY,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Floating "Run Custom Cmd" bottom sheet streaming stdout/stderr directly over `0x53`/`0x54`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickRunCommandSheet(
    executionState: MacroExecutionState?,
    isConnected: Boolean,
    onRunCommand: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    var commandText by remember { mutableStateOf("") }
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.accentContent,
        unfocusedBorderColor = c.borderDivider,
        focusedContainerColor = c.bgSurfaceInteractive,
        unfocusedContainerColor = c.bgSurfaceInteractive,
        focusedTextColor = c.textPrimary,
        unfocusedTextColor = c.textPrimary,
        focusedLabelColor = c.accentContent,
        unfocusedLabelColor = c.textSecondary,
        cursorColor = c.accentContent
    )
    val presets = remember {
        listOf("uname -a", "uptime", "git status -sb", "df -h /")
    }
    val outputText = buildString {
        if (!executionState?.stdout.isNullOrBlank()) appendLine(executionState?.stdout?.trimEnd())
        if (!executionState?.stderr.isNullOrBlank()) {
            if (isNotEmpty()) appendLine()
            appendLine("[stderr]")
            appendLine(executionState?.stderr?.trimEnd())
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgSurfaceElevated,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetHeaderRow(
                title = "Quick Run",
                actionLabel = if (isConnected) "Run" else "Offline",
                onAction = {
                    val trimmed = commandText.trim()
                    if (isConnected && trimmed.isNotEmpty()) onRunCommand(trimmed)
                }
            )
            OutlinedTextField(
                value = commandText,
                onValueChange = { commandText = it },
                label = { Text("Shell Command") },
                placeholder = { Text("systemctl status") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = tfColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_run_input")
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    HubChip(preset, selected = commandText == preset) { commandText = preset }
                }
            }
            if (executionState != null) {
                Text(
                    text = executionState.summaryText.ifBlank { "Ready" },
                    style = MaterialTheme.typography.labelMedium,
                    color = c.accentContent
                )
            }
            if (outputText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (c.isLight) Color(0xFF16181F) else Color(0xFF0A0B0E),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = outputText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = Color(0xFFE6EDF3),
                        modifier = Modifier
                            .padding(14.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (outputText.isNotBlank()) {
                    OneUiPillButton(
                        text = "Copy",
                        variant = PillButtonVariant.SECONDARY,
                        onClick = { onCopy(outputText) },
                        modifier = Modifier.weight(1f)
                    )
                }
                OneUiPillButton(
                    text = "Run Cmd",
                    variant = PillButtonVariant.PRIMARY,
                    onClick = {
                        val trimmed = commandText.trim()
                        if (isConnected && trimmed.isNotEmpty()) onRunCommand(trimmed)
                    },
                    enabled = isConnected && commandText.trim().isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    testTag = "quick_run_submit_button"
                )
            }
        }
    }
}
