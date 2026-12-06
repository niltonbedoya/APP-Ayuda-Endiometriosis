package com.ayudaendo.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Client improvements S3: the pastel green look keeps WCAG 2.2 AA contrast in both themes. */
class ThemeContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertText(fg: Color, bg: Color, what: String) =
        assertTrue("$what: ${contrast(fg, bg)} < 4.5", contrast(fg, bg) >= 4.5)

    private fun assertGraphic(fg: Color, bg: Color, what: String) =
        assertTrue("$what: ${contrast(fg, bg)} < 3.0", contrast(fg, bg) >= 3.0)

    @Test
    fun theLightBackgroundIsPastelGreenAndCardsAreWhite() {
        assertEquals(MareaPalette.Meadow, LightColors.background)
        assertEquals(Color.White, LightColors.surface)
        val bg = LightColors.background
        assertTrue("pastel green: green channel leads", bg.green > bg.red && bg.green > bg.blue)
        assertTrue("pastel: light", bg.luminance() > 0.8f)
    }

    @Test
    fun textAndRingDaysKeepAaContrastInBothThemes() {
        listOf(LightColors to LightStatusColors, DarkColors to DarkStatusColors).forEach { (scheme, status) ->
            assertText(scheme.onBackground, scheme.background, "onBackground")
            assertText(scheme.onSurfaceVariant, scheme.background, "onSurfaceVariant on background")
            assertText(scheme.onSurface, scheme.surface, "onSurface")
            assertText(scheme.onSurfaceVariant, scheme.surface, "onSurfaceVariant on surface")
            assertText(scheme.primary, scheme.background, "primary on background")
            assertGraphic(status.ringDay, scheme.background, "ring day segment")
            assertGraphic(scheme.outline, scheme.background, "outline")
        }
    }
}
