package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeActionCategory
import com.example.data.ShadeActionSpec
import com.example.data.UnifiedMacro
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Compact One UI bottom sheet for assigning any built-in PC control action or
 * synced v1.9 macro to a Notification Shade slot, reordering it, or test-firing it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShadeSlotPickerSheet(
    slotTitle: String,
    currentActionId: String,
    macros: List<UnifiedMacro>,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onTestFire: (String) -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by remember { mutableStateOf<ShadeActionCategory?>(null) }

    val allActions = remember(macros) { ShadeActionCatalog.allAvailable(macros) }
    val filtered = remember(allActions, selectedCategory) {
        if (selectedCategory == null) allActions
        else allActions.filter { it.category == selectedCategory }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.bgSurface,
        contentColor = c.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = slotTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = c.textPrimary
                )
                OneUiPillButton(
                    text = "Test",
                    leadingIcon = Icons.Rounded.PlayArrow,
                    variant = PillButtonVariant.SECONDARY,
                    onClick = { onTestFire(currentActionId) },
                    testTag = "slot_picker_test_btn"
                )
            }

            // Quick reorder pills
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OneUiPillButton(
                    text = "Move Left",
                    leadingIcon = Icons.Rounded.ArrowBack,
                    variant = PillButtonVariant.GHOST,
                    enabled = canMoveLeft,
                    onClick = onMoveLeft,
                    testTag = "slot_move_left"
                )
                OneUiPillButton(
                    text = "Move Right",
                    leadingIcon = Icons.Rounded.ArrowForward,
                    variant = PillButtonVariant.GHOST,
                    enabled = canMoveRight,
                    onClick = onMoveRight,
                    testTag = "slot_move_right"
                )
            }

            // Category filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CategoryFilterChip("All", selectedCategory == null) { selectedCategory = null }
                ShadeActionCategory.entries.forEach { cat ->
                    CategoryFilterChip(cat.label, selectedCategory == cat) { selectedCategory = cat }
                }
            }

            // Action catalog list
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { spec ->
                    ActionCatalogRow(
                        spec = spec,
                        selected = spec.id == currentActionId,
                        onClick = {
                            onSelect(spec.id)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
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

@Composable
private fun ActionCatalogRow(
    spec: ShadeActionSpec,
    selected: Boolean,
    onClick: () -> Unit
) {
    val c = DarkDeskThemeTokens.colors
    val tint = parseOptionalHexColor(spec.colorHex, c.accentContent)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) c.accentSoft else c.bgSurfaceInteractive,
        border = if (selected) BorderStroke(1.dp, c.accentBorder) else null,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = if (c.isLight) 0.14f else 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = shadeVectorIcon(spec.iconKey),
                    contentDescription = null,
                    tint = if (c.isLight) c.textPrimary else tint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.fullLabel,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${spec.category.label} · 0x${spec.opcodeByte.toUByte().toString(16).uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary,
                    maxLines = 1
                )
            }
            if (spec.isSensitive) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = "Protected action",
                    tint = c.statusWarning,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = c.accentContent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
