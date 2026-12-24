package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppVersion
import com.example.core.ui.LocalMotionPolicy
import com.example.data.MacroCardSpan
import com.example.data.MacroExecutionState
import com.example.data.MacroRunPhase
import com.example.data.UnifiedMacro
import com.example.data.UnifiedMacroPresets
import com.example.network.ConnectionState
import com.example.network.SessionTransportMode
import com.example.network.TelemetrySnapshot
import com.example.ui.components.HubChip
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.PillButtonVariant
import com.example.ui.components.macroIconForKey
import com.example.ui.components.parseOptionalHexColor
import com.example.ui.theme.DarkDeskThemeTokens
import com.example.ui.theme.computeAccessibleAccentForLight

/**
 * Command-First landing screen for DarkDesk v2.3.1.
 *
 * Keeps host discovery tucked inside the top-bar host pill sheet while surfacing
 * live telemetry, swipeable/filterable macro categories, selectable 2/3/4-column
 * decks with flexible 1x1 / 2x1 / 2x2 command cards, an on-demand "Screen" pill,
 * and a floating "Run Custom Cmd" quick-run trigger.
 */
@Composable
fun CommandDeckHomeScreen(
    connectionState: ConnectionState,
    transportMode: SessionTransportMode,
    telemetry: TelemetrySnapshot,
    cpuPercent: Int? = null,
    ramPercent: Int? = null,
    macros: List<UnifiedMacro>,
    executionStates: Map<String, MacroExecutionState>,
    isDisplayActive: Boolean,
    onOpenHostSheet: () -> Unit,
    onToggleScreen: () -> Unit,
    onExecuteMacro: (UnifiedMacro, confirmed: Boolean) -> Unit,
    onEditMacro: (UnifiedMacro) -> Unit,
    onNewMacro: () -> Unit,
    onViewOutput: (UnifiedMacro) -> Unit,
    onOpenQuickRun: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DarkDeskThemeTokens.colors
    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var columnCount by rememberSaveable { mutableIntStateOf(3) }
    var armedMacroId by remember { mutableStateOf<String?>(null) }

    val connectedHost = (connectionState as? ConnectionState.Connected)?.host
    val isConnected = connectedHost != null

    val categories = remember(macros) {
        buildList {
            addAll(UnifiedMacroPresets.defaultCategories)
            macros.map { it.category.trim() }
                .filter { it.isNotEmpty() }
                .forEach { cat -> if (none { it.equals(cat, ignoreCase = true) }) add(cat) }
        }
    }

    val filteredMacros = remember(macros, selectedCategory) {
        val list = if (selectedCategory == "All") macros
        else macros.filter { it.category.equals(selectedCategory, ignoreCase = true) }
        list.sortedBy { it.order }
    }

    // Group filtered macros into visual rows honoring 1x1 / 2x1 / 2x2 spans
    val deckRows = remember(filteredMacros, columnCount) {
        packDeckRows(filteredMacros, columnCount.coerceIn(2, 4))
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = c.bgCanvas,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onOpenQuickRun,
                containerColor = if (c.isLight) c.accentContent else c.accent,
                contentColor = if (c.isLight) Color.White else Color(0xFF0A0B0E),
                shape = RoundedCornerShape(999.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = "Run custom command",
                        modifier = Modifier.size(18.dp)
                    )
                },
                text = {
                    Text(
                        text = "Run Cmd",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                modifier = Modifier.testTag("command_deck_quick_run_fab")
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Branding + Live Host Pill + Optional "Screen" Toggle
                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "Command Deck",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = c.textPrimary
                                )
                                Text(
                                    text = AppVersion.APP_FULL_TITLE,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // On-Demand 0x57 Display Toggle Pill
                                Surface(
                                    onClick = onToggleScreen,
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isDisplayActive) c.accentSoft else c.bgSurfaceInteractive,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isDisplayActive) c.accentContent.copy(alpha = 0.6f) else c.borderDivider
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("command_deck_screen_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DesktopWindows,
                                            contentDescription = "Extend screen",
                                            tint = if (isDisplayActive) c.accentContent else c.textPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isDisplayActive) "Live" else "Screen",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isDisplayActive) c.accentContent else c.textPrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Tappable Live Host Pill opening HostConnectionSheet
                        Surface(
                            onClick = onOpenHostSheet,
                            shape = RoundedCornerShape(18.dp),
                            color = c.bgSurfaceElevated,
                            border = BorderStroke(1.dp, c.borderDivider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("command_deck_host_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when (transportMode) {
                                                SessionTransportMode.DISPLAY_ACTIVE -> c.accent
                                                SessionTransportMode.CONTROL_ACTIVE -> c.statusSuccess
                                                SessionTransportMode.CONNECTING -> c.statusWarning
                                                SessionTransportMode.OFFLINE -> c.textSecondary.copy(alpha = 0.45f)
                                            }
                                        )
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = connectedHost?.name ?: when (transportMode) {
                                            SessionTransportMode.CONNECTING -> "Connecting…"
                                            else -> "No Host"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val liveMeta = when {
                                        isConnected -> {
                                            val rtt = telemetry.latencyMs.takeIf { it > 0 }
                                                ?: connectedHost?.latencyMs
                                            buildList {
                                                add(transportMode.badgeLabel)
                                                if (rtt != null) add("${rtt}ms")
                                                if (cpuPercent != null && cpuPercent > 0) add("CPU $cpuPercent%")
                                                if (ramPercent != null && ramPercent > 0) add("RAM $ramPercent%")
                                            }.joinToString(" · ")
                                        }
                                        else -> "Tap to switch"
                                    }
                                    Text(
                                        text = liveMeta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Open host sheet",
                                    tint = c.textSecondary
                                )
                            }
                        }
                    }
                }

                // Category tabs + Column Selector + Add Macro
                item(key = "controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            categories.forEach { cat ->
                                HubChip(
                                    label = cat,
                                    selected = selectedCategory.equals(cat, ignoreCase = true),
                                    onClick = { selectedCategory = cat }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(2, 3, 4).forEach { cols ->
                                    HubChip(
                                        label = "${cols}×",
                                        selected = columnCount == cols,
                                        onClick = { columnCount = cols }
                                    )
                                }
                            }
                            OneUiPillButton(
                                text = "New Macro",
                                variant = PillButtonVariant.SECONDARY,
                                leadingIcon = Icons.Rounded.Add,
                                onClick = onNewMacro,
                                testTag = "command_deck_new_macro_button"
                            )
                        }
                    }
                }

                // Empty State
                if (filteredMacros.isEmpty()) {
                    item(key = "empty") {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = c.bgSurfaceElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = "No macros",
                                    tint = c.accentContent,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No Macros",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.textPrimary
                                )
                                OneUiPillButton(
                                    text = "New Macro",
                                    variant = PillButtonVariant.PRIMARY,
                                    onClick = onNewMacro
                                )
                            }
                        }
                    }
                } else {
                    items(deckRows.size, key = { idx -> "row_$idx" }) { idx ->
                        val rowItems = deckRows[idx]
                        val rowWeightSum = rowItems.sumOf { it.second }.coerceAtLeast(1)
                        val maxSpanHeight = if (rowItems.any { it.first.span == MacroCardSpan.TWO_BY_TWO }) {
                            152.dp
                        } else {
                            104.dp
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { (macro, spanWeight) ->
                                val isArmed = armedMacroId == macro.id
                                CommandDeckCard(
                                    macro = macro,
                                    executionState = executionStates[macro.id],
                                    isArmed = isArmed,
                                    onClick = {
                                        if (macro.requireConfirm && !isArmed) {
                                            armedMacroId = macro.id
                                        } else {
                                            armedMacroId = null
                                            onExecuteMacro(macro, true)
                                        }
                                    },
                                    onLongPressHint = { onEditMacro(macro) },
                                    onViewOutput = { onViewOutput(macro) },
                                    modifier = Modifier
                                        .weight(spanWeight.toFloat())
                                        .height(maxSpanHeight)
                                )
                            }
                            if (rowWeightSum < columnCount) {
                                Spacer(modifier = Modifier.weight((columnCount - rowWeightSum).toFloat()))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun packDeckRows(
    macros: List<UnifiedMacro>,
    columns: Int
): List<List<Pair<UnifiedMacro, Int>>> {
    val rows = mutableListOf<MutableList<Pair<UnifiedMacro, Int>>>()
    var currentRow = mutableListOf<Pair<UnifiedMacro, Int>>()
    var usedCols = 0

    for (macro in macros) {
        val desired = macro.span.colSpan.coerceIn(1, columns)
        if (usedCols + desired > columns && currentRow.isNotEmpty()) {
            rows.add(currentRow)
            currentRow = mutableListOf()
            usedCols = 0
        }
        currentRow.add(macro to desired)
        usedCols += desired
    }
    if (currentRow.isNotEmpty()) rows.add(currentRow)
    return rows
}

@Composable
private fun CommandDeckCard(
    macro: UnifiedMacro,
    executionState: MacroExecutionState?,
    isArmed: Boolean,
    onClick: () -> Unit,
    onLongPressHint: () -> Unit,
    onViewOutput: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DarkDeskThemeTokens.colors
    val motion = LocalMotionPolicy.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed && !motion.reduceMotion) 0.94f else 1f,
        animationSpec = if (motion.reduceMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "deck_card_scale"
    )

    val phase = executionState?.phase ?: MacroRunPhase.IDLE
    val pulse = remember(macro.id) { Animatable(0f) }
    LaunchedEffect(phase, executionState?.updatedAtMs, motion.reduceMotion) {
        if (motion.reduceMotion || phase == MacroRunPhase.IDLE) {
            pulse.snapTo(0f)
        } else {
            pulse.snapTo(1f)
            val durationMs = when (phase) {
                MacroRunPhase.RUNNING -> 250
                MacroRunPhase.SUCCESS -> 300
                MacroRunPhase.ERROR -> 400
                else -> 250
            }
            pulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
            )
        }
    }
    val rawAccent = parseOptionalHexColor(macro.colorHex, c.accent)
    val accent = if (c.isLight) computeAccessibleAccentForLight(rawAccent) else rawAccent

    val borderColor = when {
        isArmed -> c.statusWarning
        phase == MacroRunPhase.RUNNING && pulse.value > 0.05f -> accent.copy(alpha = pulse.value)
        phase == MacroRunPhase.SUCCESS && pulse.value > 0.05f -> c.statusSuccess.copy(alpha = pulse.value)
        phase == MacroRunPhase.ERROR && pulse.value > 0.05f -> c.statusError.copy(alpha = pulse.value)
        macro.borderGlow -> accent.copy(alpha = 0.55f)
        else -> c.borderDivider
    }

    val topTint = when {
        isArmed -> c.statusWarning.copy(alpha = 0.16f)
        phase == MacroRunPhase.SUCCESS && pulse.value > 0.05f -> c.statusSuccess.copy(alpha = 0.14f * pulse.value)
        phase == MacroRunPhase.ERROR && pulse.value > 0.05f -> c.statusError.copy(alpha = 0.14f * pulse.value)
        macro.borderGlow -> accent.copy(alpha = if (c.isLight) 0.10f else 0.18f)
        else -> accent.copy(alpha = if (c.isLight) 0.06f else 0.11f)
    }

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag("deck_card_${macro.id}"),
        shape = RoundedCornerShape(22.dp),
        color = c.bgSurfaceElevated,
        border = BorderStroke(if (macro.borderGlow || isArmed || pulse.value > 0.05f) 1.5.dp else 1.dp, borderColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(topTint, Color.Transparent))
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        when (macro.hapticStrength) {
                            1 -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            2 -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        onClick()
                    }
                )
                .padding(12.dp)
        ) {
            // Top Row: Emoji/Icon + Badge Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = if (c.isLight) 0.14f else 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        phase == MacroRunPhase.RUNNING -> CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = accent
                        )
                        macro.emoji.isNotBlank() -> Text(
                            text = macro.emoji,
                            fontSize = 16.sp
                        )
                        macro.monogram.isNotBlank() -> Text(
                            text = macro.monogram,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                        else -> Icon(
                            imageVector = macroIconForKey(macro.iconKey),
                            contentDescription = macro.label,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (macro.requireConfirm) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Protected",
                            tint = if (isArmed) c.statusWarning else c.textSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    when (phase) {
                        MacroRunPhase.SUCCESS -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Success",
                            tint = c.statusSuccess,
                            modifier = Modifier.size(14.dp)
                        )
                        MacroRunPhase.ERROR -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Error",
                            tint = c.statusError,
                            modifier = Modifier.size(14.dp)
                        )
                        else -> Text(
                            text = if (isArmed) "TAP?" else macro.displayBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            fontWeight = FontWeight.Bold,
                            color = if (isArmed) c.statusWarning else accent
                        )
                    }
                }
            }

            // Bottom: Title + live state / edit trigger
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = macro.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subText = when {
                    isArmed -> "Tap again"
                    executionState != null && executionState.phase != MacroRunPhase.IDLE -> executionState.summaryText
                    else -> macro.category
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = subText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (isArmed) c.statusWarning else c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (executionState?.phase == MacroRunPhase.SUCCESS || executionState?.phase == MacroRunPhase.ERROR) {
                        Text(
                            text = "Log",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = accent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable(onClick = onViewOutput)
                                .padding(start = 4.dp)
                        )
                    } else {
                        Text(
                            text = "•••",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = c.textSecondary,
                            modifier = Modifier
                                .clickable(onClick = onLongPressHint)
                                .padding(start = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
