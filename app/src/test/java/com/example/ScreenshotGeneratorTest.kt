package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ui.DarkDeskAppShell
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.DarkDeskTheme
import com.example.ui.theme.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Automated UI render check & PNG screenshot updater for `docs/screenshots/`.
 *
 * Uses Robolectric NATIVE Skia rendering directly from live Jetpack Compose views.
 * Runs as a UI smoke test during `:app:testDebugUnitTest`, and writes PNG files when
 * `-Ddarkdesk.captureScreenshots=true` or `DARKDESK_CAPTURE_SCREENSHOTS=true` is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xhdpi")
class ScreenshotGeneratorTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `render core One UI 7 screens and optionally save README screenshots`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DarkDeskViewModel(app)
        var themeMode by mutableStateOf(ThemeMode.DARK)
        var hostView: View? = null

        try {
            vm.updateSettings {
                it.copy(
                    onboardingCompleted = true,
                    autoConnectOnUsbPlugIn = false
                )
            }
            composeRule.setContent {
                hostView = LocalView.current.rootView
                DarkDeskTheme(
                    accentPreset = AccentPreset.CYAN,
                    themeMode = themeMode
                ) {
                    DarkDeskAppShell(viewModel = vm)
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Shadows.shadowOf(app.mainLooper).idle()
                vm.settings.value.onboardingCompleted && (hostView?.width ?: 0) > 0
            }
            composeRule.waitForIdle()

            val shouldWriteFiles = System.getProperty("darkdesk.captureScreenshots") == "true" ||
                System.getenv("DARKDESK_CAPTURE_SCREENSHOTS") == "true"
            val outDir = File("docs/screenshots").let {
                if (File("app").isDirectory) it else File("../docs/screenshots")
            }

            fun capture(filename: String) {
                composeRule.waitForIdle()
                Shadows.shadowOf(app.mainLooper).idle()
                val view = checkNotNull(hostView) { "Root View unavailable" }
                val w = view.width.coerceAtLeast(780)
                val h = view.height.coerceAtLeast(1688)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                composeRule.runOnUiThread {
                    view.measure(
                        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                    )
                    view.layout(0, 0, w, h)
                    view.draw(Canvas(bitmap))
                }
                assertTrue("Rendered bitmap for $filename should be non-empty", bitmap.width > 100 && bitmap.height > 100)
                if (shouldWriteFiles) {
                    outDir.mkdirs()
                    FileOutputStream(File(outDir, filename)).use { fos ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
                    }
                }
            }

            // 1. Connect (AMOLED Dark)
            composeRule.onNodeWithTag("bottom_tab_command_deck").performClick()
            capture("01-connect-dark.png")

            // 2. Connect (One UI 7 Light)
            composeRule.runOnUiThread { themeMode = ThemeMode.LIGHT }
            capture("02-connect-light.png")

            // Back to AMOLED Dark
            composeRule.runOnUiThread { themeMode = ThemeMode.DARK }

            // 3. Companion Hub
            composeRule.onNodeWithTag("bottom_tab_companion").performClick()
            capture("03-companion-dark.png")

            // 4. Macro Studio
            composeRule.onNodeWithTag("bottom_tab_macros").performClick()
            capture("04-macros-dark.png")

            // 5. Notification Panel Control Deck Studio
            composeRule.runOnUiThread { vm.openNotificationStudio() }
            capture("05-shade-studio-dark.png")
            composeRule.runOnUiThread { vm.closeNotificationStudio() }

            // 6. Settings & Version Branding
            composeRule.onNodeWithTag("bottom_tab_settings").performClick()
            capture("06-settings-dark.png")
        } finally {
            val onCleared = vm.javaClass.getDeclaredMethod("onCleared")
            onCleared.isAccessible = true
            onCleared.invoke(vm)
        }
    }
}
