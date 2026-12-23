package com.example

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.readMotionPolicy
import com.example.services.BiometricAuthHelper
import com.example.ui.DarkDeskAppShell
import com.example.ui.components.DarkDeskSplashOverlay
import com.example.ui.theme.DarkDeskTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: DarkDeskViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel = ViewModelProvider(this)[DarkDeskViewModel::class.java]
        viewModel.handleIncomingShareIntent(intent)

        viewModel.onRequestBiometricUnlock = { onVerified, onError ->
            BiometricAuthHelper.authenticate(
                activity = this,
                title = "Verify Identity",
                onSuccess = onVerified,
                onError = onError
            )
        }

        viewModel.onRequestPipMode = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    val params = PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9))
                        .build()
                    enterPictureInPictureMode(params)
                }
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val splashDelayMs = remember {
                if (readMotionPolicy(this@MainActivity).reduceMotion) 0L else 300L
            }
            var showSplash by remember { mutableStateOf(splashDelayMs > 0L) }

            LaunchedEffect(splashDelayMs) {
                if (splashDelayMs > 0L) {
                    delay(splashDelayMs)
                    showSplash = false
                }
            }

            DarkDeskTheme(
                accentPreset = settings.accentPreset,
                themeMode = settings.themeMode,
                customAccentHex = settings.customAccentHex,
                hapticProfile = settings.hapticProfile
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    DarkDeskAppShell(viewModel = viewModel)
                    DarkDeskSplashOverlay(visible = showSplash)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::viewModel.isInitialized) {
            viewModel.handleIncomingShareIntent(intent)
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (::viewModel.isInitialized) {
            viewModel.touchUserActivity()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::viewModel.isInitialized && viewModel.settings.value.autoRotateResolution) {
            val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
            viewModel.onOrientationChanged(isLandscape)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::viewModel.isInitialized && event.action == KeyEvent.ACTION_DOWN) {
            if (viewModel.isPresenterOpen.value) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP -> {
                        viewModel.sendPresenterEvent("prev")
                        return true
                    }
                    KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        viewModel.sendPresenterEvent("next")
                        return true
                    }
                }
            }
            // Global hardware keyboard shortcuts: Alt+1..5 switch tabs, Ctrl+Shift+P Panic Lock
            if (event.isAltPressed && event.keyCode in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_5) {
                viewModel.requestTabSwitch(event.keyCode - KeyEvent.KEYCODE_1)
                return true
            }
            if (event.isCtrlPressed && event.isShiftPressed && event.keyCode == KeyEvent.KEYCODE_P) {
                viewModel.triggerPanicLock("hotkey")
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        if (::viewModel.isInitialized) {
            viewModel.onRequestBiometricUnlock = null
            viewModel.onRequestPipMode = null
        }
        super.onDestroy()
    }
}
