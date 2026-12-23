package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.network.DarkDeskProtocol
import com.example.network.QrPairingPayload
import com.example.ui.theme.DarkDeskThemeTokens
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bottom-anchored CameraX + ML Kit QR pairing sheet with JSON payload paste fallback.
 * Reads `{ip, video_port, ctrl_port, pin, host_name, version}` from DarkDesk Host v1.3.
 */
@Composable
fun QrPairingDialog(
    onDismiss: () -> Unit,
    onPaired: (QrPairingPayload) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var usePasteTab by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            errorMsg = "Camera denied"
            usePasteTab = true
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = DarkDeskThemeTokens.colors.bgSurfaceElevated,
                border = BorderStroke(1.dp, DarkDeskThemeTokens.colors.borderDivider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = DarkDeskThemeTokens.colors.accentContent
                            )
                            Text(
                                text = "Scan QR",
                                style = MaterialTheme.typography.titleLarge,
                                color = DarkDeskThemeTokens.colors.textPrimary
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.semantics { contentDescription = "Close QR scanner" }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = DarkDeskThemeTokens.colors.textSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OneUiPillButton(
                            text = "Camera",
                            variant = if (!usePasteTab) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                            onClick = { usePasteTab = false; errorMsg = null },
                            modifier = Modifier.weight(1f),
                            testTag = "qr_mode_camera_btn"
                        )
                        OneUiPillButton(
                            text = "Paste JSON",
                            variant = if (usePasteTab) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                            onClick = { usePasteTab = true; errorMsg = null },
                            modifier = Modifier.weight(1f),
                            testTag = "qr_mode_paste_btn"
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (!usePasteTab) {
                        if (hasCameraPermission) {
                            CameraQrPreviewBox(
                                lifecycleOwner = lifecycleOwner,
                                onQrDetected = { raw ->
                                    val parsed = DarkDeskProtocol.parseQrPairingPayload(raw)
                                    if (parsed != null) {
                                        onPaired(parsed)
                                    } else {
                                        errorMsg = "Invalid QR JSON"
                                    }
                                }
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(DarkDeskThemeTokens.colors.bgCanvas),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Rounded.CameraAlt,
                                        contentDescription = null,
                                        tint = DarkDeskThemeTokens.colors.textSecondary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Camera Required",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = DarkDeskThemeTokens.colors.textPrimary,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OneUiPillButton(
                                        text = "Allow",
                                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                                    )
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = pasteText,
                            onValueChange = { pasteText = it; errorMsg = null },
                            label = { Text("JSON Payload") },
                            placeholder = { Text("{\"ip\":\"192.168.1.42\",\"pin\":\"1234\"}") },
                            minLines = 3,
                            maxLines = 5,
                            shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DarkDeskThemeTokens.colors.accentContent,
                                unfocusedBorderColor = DarkDeskThemeTokens.colors.borderDivider,
                                focusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                                unfocusedContainerColor = DarkDeskThemeTokens.colors.bgSurfaceInteractive,
                                focusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
                                unfocusedTextColor = DarkDeskThemeTokens.colors.textPrimary,
                                focusedLabelColor = DarkDeskThemeTokens.colors.accentContent,
                                unfocusedLabelColor = DarkDeskThemeTokens.colors.textSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("qr_paste_input")
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OneUiPillButton(
                            text = "Connect",
                            onClick = {
                                val parsed = DarkDeskProtocol.parseQrPairingPayload(pasteText)
                                if (parsed != null) {
                                    onPaired(parsed)
                                } else {
                                    errorMsg = "Invalid JSON"
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "qr_paste_connect_btn"
                        )
                    }

                    if (errorMsg != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = errorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DarkDeskThemeTokens.colors.statusError
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraQrPreviewBox(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    onQrDetected: (String) -> Unit
) {
    val context = LocalContext.current
    val previewView = remember { PreviewView(context) }
    val scanner = remember { BarcodeScanning.getClient() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val handledOnce = remember { AtomicBoolean(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        providerFuture.addListener({
            runCatching {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imgAnalysis ->
                        imgAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (mediaImage == null || handledOnce.get()) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            val inputImage = InputImage.fromMediaImage(
                                mediaImage,
                                imageProxy.imageInfo.rotationDegrees
                            )
                            scanner.process(inputImage)
                                .addOnSuccessListener { barcodes ->
                                    val rawValue = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                    if (rawValue != null && handledOnce.compareAndSet(false, true)) {
                                        onQrDetected(rawValue)
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        }
                    }

                cameraProvider.unbindAll()
                boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }
        }, mainExecutor)

        onDispose {
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            scanner.close()
            analysisExecutor.shutdown()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(DarkDeskThemeTokens.colors.bgCanvas)
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = androidx.compose.ui.graphics.Color.Transparent,
            border = BorderStroke(2.dp, DarkDeskThemeTokens.colors.accent.copy(alpha = 0.85f)),
            modifier = Modifier
                .size(168.dp)
                .align(Alignment.Center)
        ) {}
        if (boundCamera?.cameraInfo?.hasFlashUnit() == true) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = DarkDeskThemeTokens.colors.bgCanvas.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                IconButton(
                    onClick = {
                        val next = !torchOn
                        torchOn = next
                        runCatching { boundCamera?.cameraControl?.enableTorch(next) }
                    },
                    modifier = Modifier
                        .testTag("qr_torch_toggle")
                        .semantics { contentDescription = "Toggle flashlight" }
                ) {
                    Icon(
                        imageVector = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        contentDescription = null,
                        tint = if (torchOn) DarkDeskThemeTokens.colors.accent else DarkDeskThemeTokens.colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
