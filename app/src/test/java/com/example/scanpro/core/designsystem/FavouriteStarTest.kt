package com.example.scanpro.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.scanpro.model.AccentPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * D6: one amber for the favourite star everywhere. It is the default theme's own pair (so that theme's list stars look
 * as before) and, as an icon, keeps 3:1 (WCAG SC 1.4.11) on every surface a star sits on, in every colour theme.
 */
class FavouriteStarTest {

    private fun ratio(fg: Color, bg: Color): Double {
        val a = fg.luminance().toDouble()
        val b = bg.luminance().toDouble()
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    @Test fun theDefaultThemeKeepsItsListStar() {
        assertEquals(paletteScheme(AccentPalette.INDIGO, dark = false).tertiary, FavouriteStar.colour(dark = false))
        assertEquals(paletteScheme(AccentPalette.INDIGO, dark = true).tertiary, FavouriteStar.colour(dark = true))
    }

    @Test fun theStarStandsOutOnEveryCardInEveryTheme() {
        val failures = mutableListOf<String>()
        AccentPalette.entries.forEach { palette ->
            listOf(false, true).forEach { dark ->
                val s = paletteScheme(palette, dark)
                val star = FavouriteStar.colour(dark)
                listOf(
                    "surface (Document top bar)" to s.surface,
                    "surfaceContainerLow (list card)" to s.surfaceContainerLow,
                    "surfaceContainerLowest (grid badge)" to s.surfaceContainerLowest,
                    "surfaceContainerHighest (dark grid page)" to s.surfaceContainerHighest,
                    "secondaryContainer (selected card)" to s.secondaryContainer,
                ).forEach { (name, bg) ->
                    val r = ratio(star, bg)
                    if (r < 3.0) failures += "%s %s %s %.2f".format(palette, if (dark) "dark" else "light", name, r)
                }
            }
        }
        assertTrue("star below 3:1:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
