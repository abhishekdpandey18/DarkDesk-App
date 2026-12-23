package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Samsung One UI grouped Focus Block container.
 *
 * Floating `#171717` surface card with `26.dp` squircle corners over `#000000` OLED canvas.
 * Section subheaders sit outside and directly above (`13.sp`, SemiBold, indented `24.dp`).
 */
@Composable
fun OneUiCardGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    containerColor: Color = DarkDeskThemeTokens.colors.bgSurface,
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 1.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = DarkDeskThemeTokens.colors.textSecondary,
                modifier = Modifier.padding(start = 24.dp, bottom = 8.dp)
            )
        }

        val resolvedBorder = when {
            borderColor != Color.Transparent -> BorderStroke(borderWidth, borderColor)
            DarkDeskThemeTokens.colors.isLight -> BorderStroke(borderWidth, DarkDeskThemeTokens.colors.borderDivider)
            else -> null
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(DarkDeskThemeTokens.FocusBlockCorner),
            color = containerColor,
            border = resolvedBorder,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    }
}

/**
 * Inset hairline divider inside a [OneUiCardGroup]. Never touches the card edges.
 */
@Composable
fun OneUiGroupDivider(
    modifier: Modifier = Modifier,
    hasLeadingIcon: Boolean = true
) {
    val startInset = if (hasLeadingIcon) {
        DarkDeskThemeTokens.DividerIconInset
    } else {
        DarkDeskThemeTokens.DividerInset
    }
    HorizontalDivider(
        modifier = modifier.padding(start = startInset, end = DarkDeskThemeTokens.DividerInset),
        thickness = DarkDeskThemeTokens.DividerThickness,
        color = DarkDeskThemeTokens.colors.borderDivider
    )
}
