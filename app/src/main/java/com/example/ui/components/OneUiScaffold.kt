package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Samsung One UI 7 Dark collapsible large-header scaffold tuned for zero-jank 120Hz scrolling.
 */
@Composable
fun OneUiScaffold(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    titleBadge: (@Composable () -> Unit)? = null,
    expandedHeightDp: Int = 200,
    bottomPaddingDp: Int = 88,
    headerContent: (@Composable ColumnScope.() -> Unit)? = null,
    topBarActions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val collapseRangePx = remember(density, expandedHeightDp) {
        with(density) { (expandedHeightDp - 48).coerceAtLeast(80).dp.toPx() }
    }

    val rawCollapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
        }
    }

    val motion = LocalMotionPolicy.current
    val collapseSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springFloatSpec()

    val collapseFraction by animateFloatAsState(
        targetValue = rawCollapseFraction,
        animationSpec = collapseSpec,
        label = "one_ui_header_collapse"
    )

    val toolbarTitleAlpha by animateFloatAsState(
        targetValue = if (rawCollapseFraction > 0.6f) 1f else 0f,
        animationSpec = collapseSpec,
        label = "one_ui_toolbar_title_alpha"
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = DarkDeskThemeTokens.colors.bgCanvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = bottomBar,
        floatingActionButton = floatingActionButton
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkDeskThemeTokens.colors.bgCanvas)
                .padding(innerPadding)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = DarkDeskThemeTokens.DesktopMaxContentWidth)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(
                    start = DarkDeskThemeTokens.ScreenHorizontalPadding,
                    end = DarkDeskThemeTokens.ScreenHorizontalPadding,
                    bottom = bottomPaddingDp.dp
                ),
                verticalArrangement = Arrangement.spacedBy(DarkDeskThemeTokens.GroupSpacing)
            ) {
                item(key = "one_ui_expanded_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(top = 58.dp, bottom = 14.dp)
                            .graphicsLayer {
                                alpha = (1f - collapseFraction * 1.2f).coerceIn(0f, 1f)
                                translationY = if (motion.reduceMotion) 0f else -collapseFraction * 18f
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.displayLarge,
                                color = DarkDeskThemeTokens.colors.textPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (titleBadge != null) {
                                titleBadge()
                            }
                        }
                        if (!subtitle.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyLarge,
                                color = DarkDeskThemeTokens.colors.textSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (headerContent != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            headerContent()
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                content()
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        DarkDeskThemeTokens.colors.bgCanvas.copy(
                            alpha = (0.35f + toolbarTitleAlpha * 0.62f).coerceIn(0f, 0.97f)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = DarkDeskThemeTokens.DesktopMaxContentWidth)
                        .align(Alignment.CenterHorizontally)
                        .height(58.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = DarkDeskThemeTokens.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer { alpha = toolbarTitleAlpha }
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = topBarActions
                    )
                }
            }
        }
    }
}
