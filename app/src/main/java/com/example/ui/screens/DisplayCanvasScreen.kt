package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppVersion
import com.example.DarkDeskViewModel
import com.example.V17HubSheet
import com.example.core.ui.DarkDeskMotion
import com.example.core.ui.LocalMotionPolicy
import com.example.data.InputMode
import com.example.media.MediaCodecVideoDecoder
import com.example.network.ConnectionState
import com.example.network.DarkDeskProtocol
import com.example.network.TelemetrySnapshot
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiSlider
import com.example.ui.components.PillButtonVariant
import kotlinx.coroutines.flow.StateFlow
import com.example.ui.components.VersionPill
import com.example.ui.components.macroIconForKey
import com.example.ui.theme.DarkDeskThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class CanvasStrokeSegment(
    val start: Offset,
    val end: Offset,
    val pressure: Float,
    val isStylus: Boolean
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DisplayCanvasScreen(viewModel: DarkDeskViewModel) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val macros by viewModel.macros.collectAsStateWithLifecycle()
    val macroFeedback by viewModel.lastMacroFeedback.collectAsStateWithLifecycle()
    val v17State by viewModel.v17State.collectAsStateWithLifecycle()

    val view = LocalView.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val motion = LocalMotionPolicy.current
    val coroutineScope = rememberCoroutineScope()

    val isLocalTest = connectionState is ConnectionState.LocalTestMode
    val reconnectingState = connectionState as? ConnectionState.Reconnecting

    var inputMode by remember { mutableStateOf(settings.defaultInputMode) }
    var stylusEnabled by remember { mutableStateOf(true) }
    var showTelemetry by remember { mutableStateOf(settings.showTelemetryOverlay) }
    var showControlDock by remember { mutableStateOf(false) }
    var showMacroBar by remember { mutableStateOf(false) }
    var dimFactor by remember { mutableFloatStateOf(1f) }
    var blackoutMode by remember { mutableStateOf(false) }
    var decoderError by remember { mutableStateOf<String?>(null) }

    // Draggable Telemetry HUD position offset
    var hudOffsetX by remember { mutableFloatStateOf(0f) }
    var hudOffsetY by remember { mutableFloatStateOf(0f) }

    // Subtle OLED Burn-In pixel shift (cycles ±3px)
    var burnInShiftX by remember { mutableIntStateOf(0) }
    var burnInShiftY by remember { mutableIntStateOf(0) }
    LaunchedEffect(settings.oledBurnInProtection) {
        if (!settings.oledBurnInProtection) {
            burnInShiftX = 0; burnInShiftY = 0
            return@LaunchedEffect
        }
        val pattern = listOf(0 to 0, 2 to 1, 3 to -1, -2 to -2, -3 to 1, 1 to 2)
        var i = 0
        while (isActive) {
            delay(15_000L)
            i = (i + 1) % pattern.size
            burnInShiftX = pattern[i].first
            burnInShiftY = pattern[i].second
        }
    }

    // Input tracking state
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var cursorNormX by remember { mutableFloatStateOf(0.5f) }
    var cursorNormY by remember { mutableFloatStateOf(0.5f) }
    var lastTouchX by remember { mutableFloatStateOf(0f) }
    var lastTouchY by remember { mutableFloatStateOf(0f) }
    var twoFingerDownTimeMs by remember { mutableStateOf(0L) }
    var lastStylusPressure by remember { mutableFloatStateOf(0f) }
    var lastStylusTilt by remember { mutableFloatStateOf(0f) }
    var lastStrokePoint by remember { mutableStateOf<Offset?>(null) }
    var isStylusDown by remember { mutableStateOf(false) }
    val testStrokes = remember { mutableStateListOf<CanvasStrokeSegment>() }

    // Hardware decoder bound to SurfaceView lifecycle
    val decoder = remember(settings.videoCodec, settings.refreshRateHz) {
        MediaCodecVideoDecoder(
            mimeType = settings.videoCodec.mimeType,
            width = if (settings.resolutionPreset.width > 0) settings.resolutionPreset.width else 1920,
            height = if (settings.resolutionPreset.height > 0) settings.resolutionPreset.height else 1080,
            targetFrameRate = settings.refreshRateHz,
            onDecoderError = { msg -> decoderError = msg }
        )
    }

    // Drain lock-free NalRingBuffer directly onto hardware MediaCodec
    LaunchedEffect(decoder, isLocalTest) {
        if (!isLocalTest) {
            launch(Dispatchers.Default) {
                val ring = viewModel.videoRingBuffer
                while (isActive) {
                    if (!decoder.isActive()) {
                        delay(4L)
                        continue
                    }
                    val nal = ring.poll()
                    if (nal != null) {
                        decoder.decodeFrame(nal)
                    } else {
                        delay(1L)
                    }
                }
            }
        }
    }

    LaunchedEffect(macroFeedback) {
        if (macroFeedback != null) {
            delay(1_400L)
            viewModel.clearMacroFeedback()
        }
    }

    DisposableEffect(decoder) {
        onDispose {
            decoder.requestStop()
            decoder.stop()
        }
    }

    DisposableEffect(view, settings.keepScreenAwake, settings.refreshRateHz) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        val previousKeepAwake = view.keepScreenOn
        view.keepScreenOn = settings.keepScreenAwake

        val previousRefreshRate = window?.attributes?.preferredRefreshRate ?: 0f
        if (window != null && settings.refreshRateHz > 0) {
            window.attributes = window.attributes.apply {
                preferredRefreshRate = settings.refreshRateHz.toFloat()
            }
        }

        onDispose {
            view.keepScreenOn = previousKeepAwake
            if (window != null) {
                window.attributes = window.attributes.apply {
                    preferredRefreshRate = previousRefreshRate
                }
            }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler {
        when {
            blackoutMode -> blackoutMode = false
            showControlDock || showMacroBar -> {
                showControlDock = false
                showMacroBar = false
            }
            else -> viewModel.minimizeCanvas()
        }
    }

    val accentColor = DarkDeskThemeTokens.colors.accent
    val connectingState = connectionState as? ConnectionState.Connecting
    val errorState = connectionState as? ConnectionState.Error
    val transportLabel = when (val s = connectionState) {
        is ConnectionState.Connected -> if (s.isTlsActive) "TLS-Pinned" else s.host.connectionMode.label.uppercase()
        is ConnectionState.Reconnecting -> s.target.connectionMode.label.uppercase()
        is ConnectionState.Connecting -> "CONNECTING"
        is ConnectionState.Error -> "ERROR"
        is ConnectionState.LocalTestMode -> "LOCAL TEST"
        else -> "STANDBY"
    }

    val macroAlignment = if (settings.edgeBarOnLeft) Alignment.CenterStart else Alignment.CenterEnd
    val dockAlignment = if (settings.edgeBarOnLeft) Alignment.CenterEnd else Alignment.CenterStart

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { canvasSize = it }
    ) {
        // 1. Display Surface
        if (isLocalTest) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = 64.dp.toPx()
                val gridColor = Color(0xFF15181C)
                var x = step
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }

                testStrokes.forEach { seg ->
                    val widthPx = (3f + seg.pressure * 14f).dp.toPx() / density
                    drawLine(
                        color = if (seg.isStylus) accentColor else Color(0xFFFAFAFA).copy(alpha = 0.72f),
                        start = seg.start,
                        end = seg.end,
                        strokeWidth = widthPx.coerceIn(2f, 24f),
                        cap = StrokeCap.Round
                    )
                }

                val cx = cursorNormX * size.width
                val cy = cursorNormY * size.height
                drawCircle(accentColor.copy(alpha = 0.25f), radius = 18.dp.toPx(), center = Offset(cx, cy))
                drawCircle(accentColor, radius = 5.dp.toPx(), center = Offset(cx, cy))
                drawLine(accentColor.copy(alpha = 0.55f), Offset(cx - 24.dp.toPx(), cy), Offset(cx + 24.dp.toPx(), cy), 1.5f)
                drawLine(accentColor.copy(alpha = 0.55f), Offset(cx, cy - 24.dp.toPx()), Offset(cx, cy + 24.dp.toPx()), 1.5f)
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                decoderError = null
                                coroutineScope.launch(Dispatchers.Default) {
                                    decoder.start(holder.surface)
                                }
                            }
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                decoder.requestStop()
                                decoder.stop()
                            }
                        })
                    }
                }
            )
        }

        // 2. Unified Touch / Precision Trackpad / Stylus Input Layer (remains active even in Blackout Mode!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInteropFilter { event ->
                    if (event.pointerCount <= 0) return@pointerInteropFilter false
                    val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                    val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                    val toolType = event.getToolType(0)
                    val isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS ||
                        toolType == MotionEvent.TOOL_TYPE_ERASER

                    if (!isStylus && settings.palmRejection && isStylusDown) {
                        return@pointerInteropFilter true
                    }

                    val actionCode = when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> DarkDeskProtocol.ACTION_DOWN
                        MotionEvent.ACTION_MOVE -> DarkDeskProtocol.ACTION_MOVE
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> DarkDeskProtocol.ACTION_UP
                        MotionEvent.ACTION_HOVER_MOVE -> DarkDeskProtocol.ACTION_HOVER
                        else -> DarkDeskProtocol.ACTION_CANCEL
                    }

                    if (isStylus && stylusEnabled) {
                        isStylusDown = actionCode == DarkDeskProtocol.ACTION_DOWN || actionCode == DarkDeskProtocol.ACTION_MOVE
                        val xNorm = (event.x / w).coerceIn(0f, 1f)
                        val yNorm = (event.y / h).coerceIn(0f, 1f)
                        val pressure = settings.pressureCurve.mapPressure(event.pressure)
                        val tilt = event.getAxisValue(MotionEvent.AXIS_TILT)
                        cursorNormX = xNorm; cursorNormY = yNorm
                        lastStylusPressure = pressure; lastStylusTilt = tilt
                        viewModel.sendStylus(xNorm, yNorm, event.pressure, tilt, actionCode)

                        if (isLocalTest && !blackoutMode) {
                            val pt = Offset(event.x, event.y)
                            if (actionCode == DarkDeskProtocol.ACTION_MOVE && lastStrokePoint != null) {
                                testStrokes.add(CanvasStrokeSegment(lastStrokePoint!!, pt, pressure, true))
                                if (testStrokes.size > 400) testStrokes.removeAt(0)
                            }
                            lastStrokePoint = if (actionCode == DarkDeskProtocol.ACTION_UP) null else pt
                        }
                    } else if (inputMode == InputMode.TRACKPAD) {
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                lastTouchX = event.x; lastTouchY = event.y
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                if (event.pointerCount == 2) twoFingerDownTimeMs = System.currentTimeMillis()
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                // Quick 2-finger tap sends right-click
                                if (event.pointerCount == 2 && System.currentTimeMillis() - twoFingerDownTimeMs < 220L) {
                                    viewModel.sendPointer(cursorNormX, cursorNormY, DarkDeskProtocol.ACTION_RIGHT_CLICK, 1)
                                }
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val dx = (event.x - lastTouchX) / w
                                val dy = (event.y - lastTouchY) / h
                                lastTouchX = event.x; lastTouchY = event.y
                                if (event.pointerCount >= 2) {
                                    viewModel.sendPointer(dx, dy, DarkDeskProtocol.ACTION_SCROLL, 1)
                                } else {
                                    cursorNormX = (cursorNormX + dx * 1.45f).coerceIn(0f, 1f)
                                    cursorNormY = (cursorNormY + dy * 1.45f).coerceIn(0f, 1f)
                                    viewModel.sendPointer(cursorNormX, cursorNormY, DarkDeskProtocol.ACTION_MOVE, 0)
                                }
                            }
                            MotionEvent.ACTION_UP -> {
                                viewModel.sendPointer(cursorNormX, cursorNormY, DarkDeskProtocol.ACTION_UP, 0)
                            }
                        }
                    } else {
                        val xNorm = (event.x / w).coerceIn(0f, 1f)
                        val yNorm = (event.y / h).coerceIn(0f, 1f)
                        cursorNormX = xNorm; cursorNormY = yNorm
                        viewModel.sendPointer(xNorm, yNorm, actionCode, event.getPointerId(0).toByte())

                        if (isLocalTest && !blackoutMode) {
                            val pt = Offset(event.x, event.y)
                            if (actionCode == DarkDeskProtocol.ACTION_MOVE && lastStrokePoint != null) {
                                testStrokes.add(CanvasStrokeSegment(lastStrokePoint!!, pt, 0.35f, false))
                                if (testStrokes.size > 400) testStrokes.removeAt(0)
                            }
                            lastStrokePoint = if (actionCode == DarkDeskProtocol.ACTION_UP) null else pt
                        }
                    }
                    true
                }
        )

        // 2b. Warm Night Filter Overlay (non-blocking tint)
        if (settings.nightFilterEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFF9800).copy(alpha = (settings.nightFilterWarmth * 0.42f).coerceIn(0.05f, 0.30f)))
            )
        }

        // 3. Dimmer / Blackout Mode Scrim
        if (blackoutMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = DarkDeskThemeTokens.colors.bgSurface.copy(alpha = 0.72f),
                    modifier = Modifier
                        .padding(bottom = 26.dp)
                        .clickable { blackoutMode = false }
                ) {
                    Text(
                        text = "Screen Off · Tap",
                        style = MaterialTheme.typography.labelSmall,
                        color = DarkDeskThemeTokens.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
        } else if (dimFactor < 0.99f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (1f - dimFactor).coerceIn(0f, 0.78f)))
            )
        }

        // 4. Translucent Connecting / Reconnecting / Error overlays
        if (connectingState != null && !blackoutMode) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = DarkDeskThemeTokens.colors.bgSurfaceElevated.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(burnInShiftX, burnInShiftY) }
            ) {
                Text(
                    text = "Connecting · ${connectingState.target.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = DarkDeskThemeTokens.colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        } else if (reconnectingState != null && !blackoutMode) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = DarkDeskThemeTokens.colors.bgSurfaceElevated.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.statusWarning.copy(alpha = 0.65f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(burnInShiftX, burnInShiftY) }
            ) {
                Text(
                    text = "Reconnecting ${reconnectingState.secondsLeft}s",
                    style = MaterialTheme.typography.labelLarge,
                    color = DarkDeskThemeTokens.colors.statusWarning,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        } else if (errorState != null && !blackoutMode) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = DarkDeskThemeTokens.colors.bgSurfaceElevated.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.statusError.copy(alpha = 0.6f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Connection Failed",
                        style = MaterialTheme.typography.titleMedium,
                        color = DarkDeskThemeTokens.colors.statusError
                    )
                    Text(
                        text = errorState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DarkDeskThemeTokens.colors.textPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OneUiPillButton(
                            text = "Back",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.closeCanvasAndDisconnect() }
                        )
                        OneUiPillButton(
                            text = "Retry",
                            onClick = { viewModel.retryActiveHost() }
                        )
                    }
                }
            }
        }

        // 5. Isolated Draggable Live Telemetry HUD Pill (prevents FPS ticks from recomposing SurfaceView)
        if (showTelemetry && !blackoutMode) {
            TelemetryHudPill(
                telemetryFlow = viewModel.telemetry,
                transportLabel = transportLabel,
                isLocalTest = isLocalTest,
                isReconnecting = reconnectingState != null,
                inputModeLabel = inputMode.label,
                lastStylusPressure = lastStylusPressure,
                lastStylusTilt = lastStylusTilt,
                hudOffsetX = hudOffsetX,
                hudOffsetY = hudOffsetY,
                burnInShiftX = burnInShiftX,
                burnInShiftY = burnInShiftY,
                onDrag = { dx, dy ->
                    hudOffsetX += dx
                    hudOffsetY += dy
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 18.dp)
            )
        }

        // Macro feedback toast pill
        AnimatedVisibility(
            visible = macroFeedback != null && !blackoutMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = DarkDeskThemeTokens.colors.accentSoft,
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.accentBorder)
            ) {
                Text(
                    text = "Sent ${macroFeedback.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        if (decoderError != null && !isLocalTest && !blackoutMode) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DarkDeskThemeTokens.colors.statusErrorContainer,
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.statusError.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Decoder Error", style = MaterialTheme.typography.titleMedium, color = DarkDeskThemeTokens.colors.statusError)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(decoderError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = DarkDeskThemeTokens.colors.textPrimary)
                }
            }
        }

        if (isLocalTest && testStrokes.isNotEmpty() && !blackoutMode) {
            OneUiPillButton(
                text = "Clear",
                variant = PillButtonVariant.SECONDARY,
                onClick = { testStrokes.clear() },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, bottom = 22.dp)
            )
        }

        // Edge Macro Handle
        if (!showMacroBar && !blackoutMode) {
            Box(
                modifier = Modifier
                    .align(macroAlignment)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 112.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showMacroBar = true
                    }
                    .semantics { contentDescription = "Open Edge Macro Bar" }
                    .testTag("edge_macro_handle"),
                contentAlignment = if (settings.edgeBarOnLeft) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = 6.dp, height = 74.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentColor.copy(alpha = 0.72f))
                )
            }
        }

        // Edge Control Dock Handle
        if (!showControlDock && !blackoutMode) {
            Box(
                modifier = Modifier
                    .align(dockAlignment)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 112.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showControlDock = true
                    }
                    .semantics { contentDescription = "Open Control Dock" }
                    .testTag("edge_dock_handle"),
                contentAlignment = if (settings.edgeBarOnLeft) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = 6.dp, height = 74.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(DarkDeskThemeTokens.colors.textPrimary.copy(alpha = 0.6f))
                )
            }
        }

        // Slide-out Edge Macro Bar
        AnimatedVisibility(
            visible = showMacroBar && !blackoutMode,
            enter = slideInHorizontally(
                initialOffsetX = { if (settings.edgeBarOnLeft) -it else it },
                animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springOffsetSpec()
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { if (settings.edgeBarOnLeft) -it else it },
                animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springOffsetSpec()
            ),
            modifier = Modifier
                .align(macroAlignment)
                .padding(horizontal = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = DarkDeskThemeTokens.colors.bgSurfaceElevated.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider),
                modifier = Modifier.width(86.dp)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { showMacroBar = false },
                        modifier = Modifier.semantics { contentDescription = "Close Edge Macro Bar" }
                    ) {
                        Icon(Icons.Rounded.Close, null, tint = DarkDeskThemeTokens.colors.textSecondary, modifier = Modifier.size(20.dp))
                    }
                    macros.forEach { macro ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    if (settings.hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.triggerMacro(macro)
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(macroIconForKey(macro.iconKey), macro.label, tint = accentColor, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(macro.label.take(7), style = MaterialTheme.typography.labelSmall, color = DarkDeskThemeTokens.colors.textPrimary, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Slide-out Control Dock with mandatory AppVersion header + live connection badge
        AnimatedVisibility(
            visible = showControlDock && !blackoutMode,
            enter = slideInHorizontally(
                initialOffsetX = { if (settings.edgeBarOnLeft) it else -it },
                animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springOffsetSpec()
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { if (settings.edgeBarOnLeft) it else -it },
                animationSpec = if (motion.reduceMotion) snap() else DarkDeskMotion.springOffsetSpec()
            ),
            modifier = Modifier
                .align(dockAlignment)
                .padding(horizontal = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = DarkDeskThemeTokens.colors.bgSurfaceElevated.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider),
                modifier = Modifier
                    .width(282.dp)
                    .fillMaxHeight(0.90f)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = AppVersion.APP_FULL_TITLE,
                                style = MaterialTheme.typography.titleMedium,
                                color = DarkDeskThemeTokens.colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            VersionPill(text = transportLabel, accentTinted = true)
                        }
                        IconButton(
                            onClick = { showControlDock = false },
                            modifier = Modifier.semantics { contentDescription = "Close Control Dock" }
                        ) {
                            Icon(Icons.Rounded.Close, null, tint = DarkDeskThemeTokens.colors.textSecondary)
                        }
                    }

                    DockToggleTile(
                        icon = if (inputMode == InputMode.TRACKPAD) Icons.Rounded.Mouse else Icons.Rounded.TouchApp,
                        label = if (inputMode == InputMode.TRACKPAD) "Trackpad" else "Direct Touch",
                        active = inputMode == InputMode.TRACKPAD,
                        onClick = {
                            inputMode = if (inputMode == InputMode.TOUCH) InputMode.TRACKPAD else InputMode.TOUCH
                        }
                    )
                    DockToggleTile(Icons.Rounded.Draw, "Stylus", stylusEnabled) { stylusEnabled = !stylusEnabled }
                    DockToggleTile(Icons.Rounded.ContentPasteGo, "Clipboard", settings.autoSyncClipboard) {
                        viewModel.updateSettings { it.copy(autoSyncClipboard = !it.autoSyncClipboard) }
                    }
                    DockToggleTile(Icons.Rounded.Speed, "Telemetry", showTelemetry) { showTelemetry = !showTelemetry }
                    DockToggleTile(Icons.Rounded.ViewSidebar, "Edge Bar", showMacroBar) { showMacroBar = !showMacroBar }
                    DockToggleTile(Icons.Rounded.DarkMode, "Screen Off", blackoutMode) {
                        blackoutMode = true
                        showControlDock = false
                    }
                    DockToggleTile(Icons.Rounded.Keyboard, "Keyboard", false) {
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        @Suppress("DEPRECATION")
                        imm?.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
                    }
                    DockToggleTile(Icons.Rounded.Slideshow, "Presenter", false) {
                        showControlDock = false
                        viewModel.openPresenterMode()
                    }
                    DockToggleTile(Icons.Rounded.Lock, "Lock Host", false) {
                        viewModel.lockDesktop()
                    }
                    DockToggleTile(Icons.Rounded.Speed, "Game Mode", settings.gameModeEnabled) {
                        viewModel.updateSettings { it.copy(gameModeEnabled = !it.gameModeEnabled) }
                    }
                    DockToggleTile(Icons.Rounded.BrightnessLow, "Night Filter", settings.nightFilterEnabled) {
                        viewModel.updateSettings { it.copy(nightFilterEnabled = !it.nightFilterEnabled) }
                    }
                    DockToggleTile(Icons.Rounded.TouchApp, "Spotlight", v17State.cursorHighlightOn) {
                        viewModel.toggleCursorHighlight()
                    }
                    DockToggleTile(
                        Icons.Rounded.DarkMode,
                        if (v17State.recordingActive) "Stop Rec (${v17State.recordingElapsedSec}s)" else "Record",
                        v17State.recordingActive
                    ) {
                        viewModel.toggleHostRecording()
                    }
                    DockToggleTile(Icons.Rounded.Slideshow, "Screenshot", false) {
                        viewModel.requestHostScreenshot()
                    }
                    DockToggleTile(Icons.Rounded.ViewSidebar, "PiP", false) {
                        showControlDock = false
                        viewModel.requestPipMode()
                    }
                    DockToggleTile(Icons.Rounded.Keyboard, "Input Tools", false) {
                        showControlDock = false
                        viewModel.openHubSheet(V17HubSheet.INPUT_TOOLS)
                    }
                    DockToggleTile(Icons.Rounded.PowerSettingsNew, "Panic Lock", false) {
                        showControlDock = false
                        viewModel.triggerPanicLock("canvas_dock")
                    }

                    // Independent Audio Volume Slider (Port 5902)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(DarkDeskThemeTokens.colors.bgSurfaceInteractive)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.VolumeUp, null, tint = accentColor, modifier = Modifier.size(18.dp))
                            Text("Audio ${(settings.audioVolume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = DarkDeskThemeTokens.colors.textPrimary)
                        }
                        OneUiSlider(
                            value = settings.audioVolume,
                            valueRange = 0f..1f,
                            onValueChange = { viewModel.setAudioVolume(it) },
                            testTag = "dock_audio_volume_slider"
                        )
                    }

                    // Brightness Dimmer Slider
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(DarkDeskThemeTokens.colors.bgSurfaceInteractive)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.BrightnessLow, null, tint = accentColor, modifier = Modifier.size(18.dp))
                            Text("Dimmer ${(dimFactor * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = DarkDeskThemeTokens.colors.textPrimary)
                        }
                        OneUiSlider(
                            value = dimFactor,
                            valueRange = 0.22f..1f,
                            onValueChange = { dimFactor = it }
                        )
                    }

                    OneUiPillButton(
                        text = "Minimize",
                        variant = PillButtonVariant.SECONDARY,
                        leadingIcon = Icons.Rounded.KeyboardArrowDown,
                        onClick = { showControlDock = false; viewModel.minimizeCanvas() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OneUiPillButton(
                        text = "Disconnect",
                        variant = PillButtonVariant.DESTRUCTIVE,
                        leadingIcon = Icons.Rounded.PowerSettingsNew,
                        onClick = { showControlDock = false; coroutineScope.launch { viewModel.closeCanvasAndDisconnect() } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun DockToggleTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (active) DarkDeskThemeTokens.colors.accentSoft else DarkDeskThemeTokens.colors.bgSurfaceInteractive,
        border = if (active) BorderStroke(1.dp, DarkDeskThemeTokens.colors.accentBorder) else null,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) DarkDeskThemeTokens.colors.accentContent else DarkDeskThemeTokens.colors.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TelemetryHudPill(
    telemetryFlow: StateFlow<TelemetrySnapshot>,
    transportLabel: String,
    isLocalTest: Boolean,
    isReconnecting: Boolean,
    inputModeLabel: String,
    lastStylusPressure: Float,
    lastStylusTilt: Float,
    hudOffsetX: Float,
    hudOffsetY: Float,
    burnInShiftX: Int,
    burnInShiftY: Int,
    onDrag: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    val accentColor = DarkDeskThemeTokens.colors.accent
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = DarkDeskThemeTokens.colors.bgSurfaceElevated.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider),
        modifier = modifier
            .offset {
                IntOffset(
                    (hudOffsetX + burnInShiftX).roundToInt(),
                    (hudOffsetY + burnInShiftY).roundToInt()
                )
            }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
            .testTag("draggable_telemetry_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isReconnecting -> DarkDeskThemeTokens.colors.statusWarning
                            isLocalTest -> accentColor
                            else -> DarkDeskThemeTokens.colors.statusSuccess
                        }
                    )
            )
            Text(
                text = if (isLocalTest) {
                    "LOCAL TEST · $inputModeLabel · P=${"%.2f".format(lastStylusPressure)} T=${"%.2f".format(lastStylusTilt)}"
                } else {
                    "$transportLabel · ${telemetry.codec} · ${telemetry.fps} FPS · ${telemetry.latencyMs}ms (±${telemetry.jitterMs}) · ${"%.1f".format(telemetry.bitrateMbps)} Mbps"
                },
                style = MaterialTheme.typography.labelSmall,
                color = DarkDeskThemeTokens.colors.textPrimary
            )
        }
    }
}
