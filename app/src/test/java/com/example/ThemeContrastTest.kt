package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.BgCanvas
import com.example.ui.theme.BgSurface
import com.example.ui.theme.LightBgCanvas
import com.example.ui.theme.LightBgSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.LightTextTertiary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.computeAccessibleAccentForLight
import com.example.ui.theme.contrastRatio
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {

    @Test
    fun lightMode_textColors_meetWcagAA() {
        assertTrue(
            "Light primary text must exceed 4.5:1 on white",
            contrastRatio(LightTextPrimary, LightBgSurface) >= 4.5f
        )
        assertTrue(
            "Light secondary text must exceed 4.5:1 on white",
            contrastRatio(LightTextSecondary, LightBgSurface) >= 4.5f
        )
        assertTrue(
            "Light secondary text must exceed 4.5:1 on light canvas",
            contrastRatio(LightTextSecondary, LightBgCanvas) >= 4.5f
        )
        assertTrue(
            "Light tertiary text must exceed 4.5:1 on white",
            contrastRatio(LightTextTertiary, LightBgSurface) >= 4.5f
        )
    }

    @Test
    fun lightMode_allAccentPresets_meetWcagAA() {
        for (preset in AccentPreset.entries) {
            val onWhite = contrastRatio(preset.onLightContent, LightBgSurface)
            val onCanvas = contrastRatio(preset.onLightContent, LightBgCanvas)
            assertTrue(
                "${preset.label} onLightContent on white should be >= 4.5:1 (was $onWhite)",
                onWhite >= 4.5f
            )
            assertTrue(
                "${preset.label} onLightContent on canvas should be >= 4.5:1 (was $onCanvas)",
                onCanvas >= 4.5f
            )
            val onFilledBtn = contrastRatio(preset.onAccent, preset.primary)
            assertTrue(
                "${preset.label} filled button text should be >= 4.5:1 (was $onFilledBtn)",
                onFilledBtn >= 4.5f
            )
        }
    }

    @Test
    fun lightMode_customBrightAccent_isDarkenedToMeetWcagAA() {
        val brightYellow = Color(0xFFFFFF00)
        val brightCyan = Color(0xFF00FFFF)
        val accessibleYellow = computeAccessibleAccentForLight(brightYellow)
        val accessibleCyan = computeAccessibleAccentForLight(brightCyan)

        assertTrue(contrastRatio(accessibleYellow, LightBgSurface) >= 4.5f)
        assertTrue(contrastRatio(accessibleCyan, LightBgSurface) >= 4.5f)
    }

    @Test
    fun darkMode_textAndAccents_remainHighContrast() {
        assertTrue(contrastRatio(TextPrimary, BgCanvas) >= 12f)
        assertTrue(contrastRatio(TextSecondary, BgSurface) >= 4.5f)
        for (preset in AccentPreset.entries) {
            assertTrue(
                "${preset.label} dark mode accent on card should be >= 4.5:1",
                contrastRatio(preset.primary, BgSurface) >= 4.5f
            )
        }
    }
}
