package com.example.scanpro.a11y

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.example.scanpro.core.designsystem.paletteBrand
import com.example.scanpro.core.designsystem.paletteScheme
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.core.designsystem.TileTone
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R132: text and icon colours meet WCAG AA (4.5:1) on the colour they are drawn on, in every colour theme, light and
 * dark, read from the theme tokens. Borders and other graphics meet 3:1. (Dynamic colour is the system's own scheme.)
 */
class ThemeContrastTest {
    private fun ratio(foreground: Color, background: Color): Double {
        val top = foreground.compositeOver(background)
        val a = top.luminance() + 0.05
        val b = background.luminance() + 0.05
        return maxOf(a, b) / minOf(a, b)
    }

    private fun check(failures: MutableList<String>, name: String, foreground: Color, background: Color, minimum: Double = 4.5) {
        val value = ratio(foreground, background)
        if (value < minimum) failures += "$name %.2f:1 (needs %.1f:1)".format(value, minimum)
    }

    @Test fun everyThemeMeetsAA() {
        val failures = ArrayList<String>()
        for (palette in AccentPalette.entries) for (dark in listOf(false, true)) {
            val s = paletteScheme(palette, dark)
            val tag = "$palette ${if (dark) "dark" else "light"}"
            fun c(name: String, f: Color, b: Color, min: Double = 4.5) = check(failures, "$tag $name", f, b, min)
            c("onPrimary on primary", s.onPrimary, s.primary)
            c("onPrimaryContainer on primaryContainer", s.onPrimaryContainer, s.primaryContainer)
            c("onSecondary on secondary", s.onSecondary, s.secondary)
            c("onSecondaryContainer on secondaryContainer", s.onSecondaryContainer, s.secondaryContainer)
            c("onTertiary on tertiary", s.onTertiary, s.tertiary)
            c("onTertiaryContainer on tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer)
            c("onError on error", s.onError, s.error)
            c("onErrorContainer on errorContainer", s.onErrorContainer, s.errorContainer)
            c("onSurface on surface", s.onSurface, s.surface)
            c("onSurfaceVariant on surface", s.onSurfaceVariant, s.surface)
            c("onSurfaceVariant on surfaceVariant", s.onSurfaceVariant, s.surfaceVariant)
            c("onSurfaceVariant on surfaceContainerHigh", s.onSurfaceVariant, s.surfaceContainerHigh)
            c("onBackground on background", s.onBackground, s.background)
            c("inverseOnSurface on inverseSurface", s.inverseOnSurface, s.inverseSurface)
            c("primary on surface (links, text buttons)", s.primary, s.surface)
            c("error on surface", s.error, s.surface)
            c("outline on surface (borders)", s.outline, s.surface, 3.0)
            // Audit row 23: the Tools panels sit on surfaceContainerLow; their names, subtitles and the small pin icon.
            c("onSurface on surfaceContainerLow (tool names)", s.onSurface, s.surfaceContainerLow)
            c("onSurfaceVariant on surfaceContainerLow (panel subtitles)", s.onSurfaceVariant, s.surfaceContainerLow)
            c("primary on surfaceContainerLow (pin icon)", s.primary, s.surfaceContainerLow, 3.0)
            c("primary on surfaceContainerHigh (pin icon on chips)", s.primary, s.surfaceContainerHigh, 3.0)
            val brand = paletteBrand(palette, dark)
            c("onGradient on gradientStart", brand.onGradient, brand.gradientStart)
            c("onGradient on gradientEnd", brand.onGradient, brand.gradientEnd)
            c("onGradientMuted on gradientStart", brand.onGradientMuted, brand.gradientStart)
            c("onGradientMuted on gradientEnd", brand.onGradientMuted, brand.gradientEnd)
        }
        assertTrue("${failures.size} contrast failures:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** Audit row 23: the tinted icon tiles (tools, Home) are outside the theme roles; their icon must reach 4.5:1. */
    @Test fun tileTonesMeetAA() {
        val failures = ArrayList<String>()
        val tones = mapOf(
            "Indigo" to TileTone.Indigo, "Teal" to TileTone.Teal, "Amber" to TileTone.Amber, "Rose" to TileTone.Rose,
            "Violet" to TileTone.Violet, "Sky" to TileTone.Sky, "Coral" to TileTone.Coral, "Slate" to TileTone.Slate
        )
        tones.forEach { (name, tone) ->
            check(failures, "$name light", tone.lightContent, tone.lightContainer)
            check(failures, "$name dark", tone.darkContent, tone.darkContainer)
        }
        assertTrue("${failures.size} contrast failures:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
