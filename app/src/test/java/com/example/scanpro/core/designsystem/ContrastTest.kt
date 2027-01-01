package com.example.scanpro.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.example.scanpro.feature.library.HERO_DARK_END_ALPHA
import com.example.scanpro.feature.library.HERO_DARK_START_ALPHA
import com.example.scanpro.feature.library.HERO_NOTICE_DARK_ALPHA
import com.example.scanpro.feature.library.HERO_PILL_SCRIM_ALPHA
import com.example.scanpro.feature.library.heroRing
import com.example.scanpro.model.AccentPalette
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG 2.2 contrast of the text and controls the app draws, in every colour theme, light and dark (UI standards pass
 * 2026-12-11). Text needs 4.5:1 (SC 1.4.3); icons and control outlines 3:1 (SC 1.4.11). Disabled controls are exempt.
 * The hero card is checked where its gradient is lightest for its text, so both ends count.
 */
class ContrastTest {

    private fun ratio(fg: Color, bg: Color): Double {
        val a = fg.compositeOver(bg).luminance().toDouble()
        val b = bg.luminance().toDouble()
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    private data class Pair(val name: String, val fg: Color, val bg: Color, val min: Double)

    private fun pairs(palette: AccentPalette, dark: Boolean): List<Pair> {
        val s = paletteScheme(palette, dark)
        val b = paletteBrand(palette, dark)
        val out = mutableListOf(
            Pair("onSurface/surface", s.onSurface, s.surface, 4.5),
            Pair("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface, 4.5),
            Pair("onSurfaceVariant/surfaceContainerLow", s.onSurfaceVariant, s.surfaceContainerLow, 4.5),
            Pair("onSurfaceVariant/surfaceContainerHigh", s.onSurfaceVariant, s.surfaceContainerHigh, 4.5),
            Pair("onSurfaceVariant/surfaceContainerHighest", s.onSurfaceVariant, s.surfaceContainerHighest, 4.5),
            Pair("primary/surface (See all, links)", s.primary, s.surface, 4.5),
            Pair("onPrimary/primary", s.onPrimary, s.primary, 4.5),
            Pair("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5),
            Pair("onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5),
            Pair("onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer, 4.5),
            Pair("onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer, 4.5),
            Pair("error/surface", s.error, s.surface, 4.5),
            Pair("outline/surface (control edges)", s.outline, s.surface, 3.0),
        )
        if (!dark) {
            // Light hero: the gradient itself, the white Start scanning button, and the frosted mode pills.
            listOf("start" to b.gradientStart, "end" to b.gradientEnd).forEach { (end, g) ->
                out += Pair("hero text/gradient $end", b.onGradient, g, 4.5)
                // Large text can lie over both rings behind the glyph (F1049).
                val ring = heroRing(dark)
                out += Pair("hero text/rings on gradient $end", b.onGradient, ring.compositeOver(ring.compositeOver(g)), 4.5)
                out += Pair("hero pill text/pill on $end", b.onGradient, Color.Black.copy(alpha = HERO_PILL_SCRIM_ALPHA).compositeOver(g), 4.5)
                out += Pair("Start scanning label/white", b.gradientStart, Color.White, 4.5)
            }
        } else {
            // Dark hero: surfaceContainerHigh under a faint gradient; pills on surfaceContainerHighest at 65 %.
            listOf("start" to b.gradientStart.copy(alpha = HERO_DARK_START_ALPHA), "end" to b.gradientEnd.copy(alpha = HERO_DARK_END_ALPHA)).forEach { (end, g) ->
                val card = g.compositeOver(s.surfaceContainerHigh)
                out += Pair("hero text/card $end", s.onSurface, card, 4.5)
                val ring = heroRing(dark)
                out += Pair("hero text/rings on card $end", s.onSurface, ring.compositeOver(ring.compositeOver(card)), 4.5)
                out += Pair("hero pill text/pill on $end", s.onSurface, s.surfaceContainerHighest.copy(alpha = 0.65f).compositeOver(card), 4.5)
            }
            out += Pair("Start scanning label/primary", s.onPrimary, s.primary, 4.5)
            // The unsaved-scan notice in dark: the error red toned down over the page colour (audit D1).
            out += Pair("unsaved notice text/toned container", s.onErrorContainer, s.errorContainer.copy(alpha = HERO_NOTICE_DARK_ALPHA).compositeOver(s.surface), 4.5)
            // Unselected filter chips in dark use the full outline colour (audit D4).
            out += Pair("chip outline/surfaceContainerLow", s.outline, s.surfaceContainerLow, 3.0)
        }
        // The chosen tab, chip and bar item, and the chosen side of PDF | Images on its white thumb (F1049).
        out += Pair("chosen tab/thumb", s.onSecondaryContainer, if (dark) s.secondaryContainer else s.surfaceContainerLow, 4.5)
        out += Pair("other tab/track", s.onSurfaceVariant, s.surfaceContainerHigh, 4.5)
        // Marks on the white of a page, which stays white in the dark theme (F805): onPaperAccent and its second colour.
        out += Pair("mark on paper", if (dark) s.inversePrimary else s.primary, Color.White, 4.5)
        out += Pair("second mark on paper", if (dark) s.tertiaryContainer else s.tertiary, Color.White, 3.0)
        return out
    }

    @Test fun everyThemeMeetsWcagAa() {
        val failures = mutableListOf<String>()
        AccentPalette.entries.forEach { palette ->
            listOf(false, true).forEach { dark ->
                pairs(palette, dark).forEach { p ->
                    val r = ratio(p.fg, p.bg)
                    val line = "%-7s %-5s %-48s %5.2f (needs %.1f)".format(palette, if (dark) "dark" else "light", p.name, r, p.min)
                    if (r < p.min) failures += line
                }
            }
        }
        assertTrue("Below WCAG AA:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
