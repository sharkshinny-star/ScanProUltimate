package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A1: [SegmentedChoice] is side-by-side pills for two or three options at normal text, and option cards at 4+ options or large text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ChoiceCardsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun ruleSwitchesToCardsAtFourOptionsOrLargeText() {
        assertFalse(choiceUsesCards(3, 1.0f))
        assertFalse(choiceUsesCards(3, 1.15f))
        assertTrue(choiceUsesCards(3, 1.2f))
        assertTrue(choiceUsesCards(4, 1.0f))
    }

    private fun render(labels: List<String>, fontScale: Float) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme { SegmentedChoice(labels.map { it to it }, labels.first(), {}) }
            }
        }
    }

    private fun tops(labels: List<String>) = labels.map { rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot }

    @Test fun threeOptionsAtNormalTextAreSideBySide() {
        val labels = listOf("JPG", "PNG", "WebP")
        render(labels, 1.0f)
        val b = tops(labels)
        assertEquals(b[0].top, b[1].top, 1f)
        assertTrue(b[1].left > b[0].right - 1f)
    }

    @Test fun threeOptionsAtFontScale12BecomeCards() {
        val labels = listOf("JPG", "PNG", "WebP")
        render(labels, 1.2f)
        val b = tops(labels)
        assertTrue("stacked: ${b[1].top} vs ${b[0].bottom}", b[1].top >= b[0].bottom - 1f)
    }

    @Test fun fourOptionsAtNormalTextBecomeCards() {
        val labels = listOf("Auto", "A4", "Letter", "Legal")
        render(labels, 1.0f)
        val b = tops(labels)
        assertTrue(b[1].top >= b[0].bottom - 1f)
        assertTrue(b.all { it.height / 3f >= 48f * 0.99f })
    }
}
