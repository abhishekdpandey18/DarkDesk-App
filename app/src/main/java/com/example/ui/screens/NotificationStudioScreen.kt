package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Speed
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.DarkDeskViewModel
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeButtonDensity
import com.example.data.ShadeButtonShape
import com.example.data.ShadeGridLayout
import com.example.data.ShadeLockMode
import com.example.data.ShadeLockScreenPolicy
import com.example.data.ShadePreset
import com.example.data.ShadeStatMetric
import com.example.data.ShadeTintMode
import com.example.ui.components.NotificationShadePreviewCard
import com.example.ui.components.OneUiCardGroup
import com.example.ui.components.OneUiGroupDivider
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiSettingRow
import com.example.ui.components.OneUiSwitchRow
import com.example.ui.components.PillButtonVariant
import com.example.ui.components.ShadeSlotPickerSheet
import com.example.ui.components.shadeVectorIcon
import com.example.ui.theme.DarkDeskThemeTokens

private data class EditingSlotTarget(val isCollapsed: Boolean, val index: Int)

/**
 * DarkDesk v2.0 Notification Panel Studio with a pinned live 1:1 One UI 7 Shade Preview,
 * direct slot editing & reordering, live stats strip customizer, Lock & Privacy controls,
 * and 1-tap layout presets.
 */
@Composable
fun NotificationStudioScreen(
    viewModel: DarkDeskViewModel,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val c = DarkDeskThemeTokens.colors
    val config by viewModel.notificationDeckConfig.collectAsStateWithLifecycle()
    val liveState by viewModel.notificationDeckLiveState.collectAsStateWithLifecycle()
    val macros by viewModel.unifiedMacros.collectAsStateWithLifecycle()

    var previewExpanded by remember { mutableStateOf(true) }
    var previewLocked by remember { mutableStateOf(false) }
    var editingSlot by remember { mutableStateOf<EditingSlotTarget?>(null) }

    val statusSubtitle = when {
        !config.enabled -> "Off"
        config.isShadeLocked -> "Locked · ${config.lockMode.label}"
        else -> "Active · ${config.gridLayout.capacity} Buttons"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .testTag("notif_studio_back")
                    .semantics { contentDescription = "Back" }
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = c.textPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notification Panel",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.accentContent,
                    maxLines = 1
                )
            }
            OneUiPillButton(
                text = "Test Shade",
                leadingIcon = Icons.Rounded.Send,
                variant = PillButtonVariant.SECONDARY,
                onClick = {
                    val posted = viewModel.pushNotificationDeckNow(force = true)
                    val msg = if (posted) "Posted to shade" else "Grant notification permission"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
                testTag = "push_to_shade_top"
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        // Pinned Real-Time 1:1 Shade Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            NotificationShadePreviewCard(
                config = config,
                liveState = liveState,
                macros = macros,
                previewExpanded = previewExpanded,
                previewLocked = previewLocked,
                onToggleExpanded = { previewExpanded = it },
                onTogglePreviewLocked = { previewLocked = it },
                onTapCollapsedSlot = { idx -> editingSlot = EditingSlotTarget(isCollapsed = true, index = idx) },
                onTapExpandedSlot = { idx -> editingSlot = EditingSlotTarget(isCollapsed = false, index = idx) },
                onFooterToggleLock = { viewModel.toggleShadeLock() },
                onFooterRefresh = { viewModel.pushNotificationDeckNow(force = true) }
            )
        }

        // Scrollable Customization Cards
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Instant 1-Tap Presets
            item(key = "studio_presets") {
                OneUiCardGroup(title = "Presets") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShadePreset.entries.forEach { preset ->
                            StudioChip(
                                label = preset.label,
                                selected = config.activePresetId == preset.id,
                                onClick = { viewModel.applyNotificationPreset(preset) },
                                testTag = "shade_preset_${preset.id}"
                            )
                        }
                    }
                }
            }

            // Master Controls
            item(key = "studio_master") {
                OneUiCardGroup(title = "Shade Deck") {
                    OneUiSwitchRow(
                        title = "Notification Deck",
                        subtitle = if (config.enabled) "Active · ${config.gridLayout.label}" else "Off",
                        leadingIcon = Icons.Rounded.NotificationsActive,
                        checked = config.enabled,
                        onCheckedChange = { on -> viewModel.updateNotificationDeckConfig { it.copy(enabled = on) } },
                        testTag = "switch_notif_deck"
                    )
                    OneUiGroupDivider(hasLeadingIcon = true)
                    OneUiSwitchRow(
                        title = "Persistent",
                        subtitle = if (config.persistent) "Pinned" else "Dismissible",
                        checked = config.persistent,
                        onCheckedChange = { p -> viewModel.updateNotificationDeckConfig { it.copy(persistent = p) } },
                        testTag = "switch_notif_persistent"
                    )
                    OneUiGroupDivider(hasLeadingIcon = true)
                    OneUiSwitchRow(
                        title = "Auto-Show",
                        checked = config.autoShowOnConnect,
                        onCheckedChange = { a -> viewModel.updateNotificationDeckConfig { it.copy(autoShowOnConnect = a) } },
                        testTag = "switch_notif_autoshow"
                    )
                    OneUiGroupDivider(hasLeadingIcon = true)
                    OneUiSettingRow(
                        title = "Push to Shade",
                        leadingIcon = Icons.Rounded.Send,
                        onClick = {
                            val posted = viewModel.pushNotificationDeckNow(force = true)
                            val msg = if (posted) "Shade updated" else "Enable notifications"
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        },
                        testTag = "push_to_shade_row"
                    )
                }
            }

            // Grid Geometry & Visual Style
            item(key = "studio_geometry") {
                OneUiCardGroup(title = "Button Grid") {
                    StudioChipSection(
                        title = "Collapsed Slots",
                        items = listOf(0, 1, 2, 3),
                        selected = config.collapsedCount,
                        labelOf = { "$it" },
                        onSelect = { count -> viewModel.updateNotificationDeckConfig { it.copy(collapsedCount = count) } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Expanded Grid",
                        items = ShadeGridLayout.entries,
                        selected = config.gridLayout,
                        labelOf = { it.label },
                        onSelect = { layout -> viewModel.updateNotificationDeckConfig { it.copy(gridLayout = layout, activePresetId = "custom") } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Button Density",
                        items = ShadeButtonDensity.entries,
                        selected = config.buttonDensity,
                        labelOf = { it.label },
                        onSelect = { density -> viewModel.updateNotificationDeckConfig { it.copy(buttonDensity = density) } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    OneUiSwitchRow(
                        title = "Icon + Label",
                        subtitle = if (config.showLabels) "Labels On" else "Icon Only",
                        leadingIcon = Icons.Rounded.Tune,
                        checked = config.showLabels,
                        onCheckedChange = { show -> viewModel.updateNotificationDeckConfig { it.copy(showLabels = show) } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Button Shape",
                        items = ShadeButtonShape.entries,
                        selected = config.buttonShape,
                        labelOf = { it.label },
                        onSelect = { shape -> viewModel.updateNotificationDeckConfig { it.copy(buttonShape = shape) } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Tint Theme",
                        items = ShadeTintMode.entries,
                        selected = config.tintMode,
                        labelOf = { it.label },
                        onSelect = { mode -> viewModel.updateNotificationDeckConfig { it.copy(tintMode = mode) } }
                    )
                }
            }

            // Reorder Expanded Slots
            item(key = "studio_reorder") {
                val activeSlots = config.effectiveExpandedSlots()
                OneUiCardGroup(title = "Slot Order") {
                    activeSlots.forEachIndexed { idx, actionId ->
                        if (idx > 0) OneUiGroupDivider(hasLeadingIcon = true)
                        val spec = ShadeActionCatalog.resolve(actionId, macros)
                        OneUiSettingRow(
                            title = spec.fullLabel,
                            subtitle = "Slot ${idx + 1} · ${spec.category.label}",
                            leadingIcon = shadeVectorIcon(spec.iconKey),
                            onClick = { editingSlot = EditingSlotTarget(isCollapsed = false, index = idx) },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { viewModel.swapNotificationExpandedSlots(idx, idx - 1) },
                                        enabled = idx > 0,
                                        modifier = Modifier.semantics { contentDescription = "Move ${spec.fullLabel} up" }
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowUpward,
                                            contentDescription = null,
                                            tint = if (idx > 0) c.textSecondary else c.textTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.swapNotificationExpandedSlots(idx, idx + 1) },
                                        enabled = idx < activeSlots.lastIndex,
                                        modifier = Modifier.semantics { contentDescription = "Move ${spec.fullLabel} down" }
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowDownward,
                                            contentDescription = null,
                                            tint = if (idx < activeSlots.lastIndex) c.textSecondary else c.textTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // Live Stats Bar Customizer
            item(key = "studio_stats") {
                OneUiCardGroup(title = "Live Stats") {
                    OneUiSwitchRow(
                        title = "Stats Row",
                        subtitle = "${config.statMetrics.size}/4 metrics",
                        leadingIcon = Icons.Rounded.Speed,
                        checked = config.showStatsRow,
                        onCheckedChange = { on -> viewModel.updateNotificationDeckConfig { it.copy(showStatsRow = on) } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Metrics",
                            style = MaterialTheme.typography.titleSmall,
                            color = c.textPrimary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ShadeStatMetric.entries.forEach { metric ->
                                StudioChip(
                                    label = metric.label,
                                    selected = metric in config.statMetrics,
                                    onClick = { viewModel.toggleNotificationStatMetric(metric) }
                                )
                            }
                        }
                    }
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Refresh",
                        items = listOf(1, 2, 5, 10),
                        selected = config.refreshIntervalSec,
                        labelOf = { if (it == 10) "Eco 10s" else "${it}s" },
                        onSelect = { sec -> viewModel.updateNotificationDeckConfig { it.copy(refreshIntervalSec = sec) } }
                    )
                }
            }

            // Shade Lock & Privacy Controls
            item(key = "studio_lock") {
                OneUiCardGroup(title = "Lock Shade") {
                    OneUiSwitchRow(
                        title = "Shade Lock",
                        subtitle = if (config.isShadeLocked) "Locked · ${config.lockMode.label}" else "Unlocked",
                        leadingIcon = Icons.Rounded.Lock,
                        checked = config.isShadeLocked,
                        onCheckedChange = { viewModel.toggleShadeLock(it) },
                        testTag = "switch_shade_lock"
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Lock Mode",
                        items = ShadeLockMode.entries,
                        selected = config.lockMode,
                        labelOf = { it.label },
                        onSelect = { mode -> viewModel.updateNotificationDeckConfig { it.copy(lockMode = mode) } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Lock Screen",
                        items = ShadeLockScreenPolicy.entries,
                        selected = config.lockScreenPolicy,
                        labelOf = { it.label },
                        onSelect = { policy -> viewModel.updateNotificationDeckConfig { it.copy(lockScreenPolicy = policy) } }
                    )
                    OneUiGroupDivider(hasLeadingIcon = false)
                    StudioChipSection(
                        title = "Auto-Lock",
                        items = listOf(0, 1, 5),
                        selected = config.autoLockMinutes,
                        labelOf = { if (it == 0) "Off" else "${it}m" },
                        onSelect = { min -> viewModel.updateNotificationDeckConfig { it.copy(autoLockMinutes = min) } }
                    )
                }
            }

            item(key = "studio_bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    editingSlot?.let { target ->
        val list = if (target.isCollapsed) config.effectiveCollapsedSlots() else config.effectiveExpandedSlots()
        val currentId = list.getOrNull(target.index) ?: "lock_pc"
        ShadeSlotPickerSheet(
            slotTitle = if (target.isCollapsed) "Quick Slot ${target.index + 1}" else "Slot ${target.index + 1}",
            currentActionId = currentId,
            macros = macros,
            canMoveLeft = target.index > 0,
            canMoveRight = target.index < list.lastIndex,
            onMoveLeft = {
                if (!target.isCollapsed) {
                    viewModel.swapNotificationExpandedSlots(target.index, target.index - 1)
                    editingSlot = target.copy(index = target.index - 1)
                }
            },
            onMoveRight = {
                if (!target.isCollapsed) {
                    viewModel.swapNotificationExpandedSlots(target.index, target.index + 1)
                    editingSlot = target.copy(index = target.index + 1)
                }
            },
            onTestFire = { id ->
                val slotKey = if (target.isCollapsed) "c_${target.index}" else "e_${target.index}"
                viewModel.executeNotificationDeckAction(id, slotKey, confirmed = true)
            },
            onSelect = { actionId ->
                if (target.isCollapsed) {
                    viewModel.assignNotificationCollapsedSlot(target.index, actionId)
                } else {
                    viewModel.assignNotificationExpandedSlot(target.index, actionId)
                }
            },
            onDismiss = { editingSlot = null }
        )
    }
}

@Composable
private fun <T> StudioChipSection(
    title: String,
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = c.textPrimary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { item ->
                StudioChip(
                    label = labelOf(item),
                    selected = item == selected,
                    onClick = { onSelect(item) }
                )
            }
        }
    }
}

@Composable
private fun StudioChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String? = null
) {
    val c = DarkDeskThemeTokens.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) c.accentSoft else c.bgSurfaceInteractive,
        border = if (selected) BorderStroke(1.dp, c.accentBorder) else null,
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) c.accentContent else c.textPrimary,
                maxLines = 1
            )
        }
    }
}
