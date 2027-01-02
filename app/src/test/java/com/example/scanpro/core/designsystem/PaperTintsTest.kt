package com.example.scanpro.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.scanpro.model.AccentPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The little colour each paper's card takes (F1062): steady, readable in every theme, and only a hint in dark. */
class PaperTintsTest {
    private fun ratio(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }
    /** One paper for each of the colours. */
    private val keys: List<String> = (0 until 400).map { "doc-$it" }.distinctBy { PaperTints.indexFor(it) }

    @Test fun aPaperKeepsItsColourAndAllSixAreUsed() {
        assertEquals(PaperTints.indexFor("doc-17"), PaperTints.indexFor("doc-17"))
        assertEquals(PaperTints.count, keys.size)
        assertEquals(PaperTints.count, keys.map { PaperTints.on(Color.White, it, dark = false) }.distinct().size)
    }

    @Test fun wordsOnATintedCardReadInEveryTheme() {
        AccentPalette.entries.forEach { palette ->
            listOf(false, true).forEach { dark ->
                val s = paletteScheme(palette, dark)
                keys.forEach { key ->
                    val card = PaperTints.on(s.surfaceContainerLow, key, dark)
                    assertTrue("$palette dark=$dark: the name on its card", ratio(s.onSurface, card) >= 4.5f)
                    assertTrue("$palette dark=$dark: the small line on its card", ratio(s.onSurfaceVariant, card) >= 4.5f)
                }
            }
        }
    }

    @Test fun inDarkTheCardStaysCloseToTheCalmGrey() {
        AccentPalette.entries.forEach { palette ->
            val grey = paletteScheme(palette, dark = true).surfaceContainerLow
            keys.forEach { key ->
                val card = PaperTints.on(grey, key, dark = true)
                assertNotEquals("it does take a hint of colour", grey, card)
                assertTrue("$palette: hardly lighter or darker than the grey card", kotlin.math.abs(card.luminance() - grey.luminance()) < 0.03f)
            }
        }
    }

    @Test fun inLightTheCardIsAPaleColourNotAStrongOne() {
        keys.forEach { key -> assertTrue(PaperTints.on(Color.White, key, dark = false).luminance() > 0.78f) }
    }
}
