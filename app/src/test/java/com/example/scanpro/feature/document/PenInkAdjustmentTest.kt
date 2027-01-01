package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PenInk
import com.example.scanpro.model.ScanPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W8-B: the pen-ink choice in the real Adjust dialog (no OpenCV: the page file does not exist, so no preview is made),
 * at 360 x 640 dp and 200 % font. The chips stay inside the dialog, wrap downwards, and a tap applies the choice.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PenInkAdjustmentTest {
    @get:Rule val rule = createComposeRule()

    private val page = ScanPage("p1", "d1", 0, "", "", filter = PageFilter.AUTO, adjustments = PageAdjustments(enhance = false))

    private fun show(font: Float, onConfirm: (PageAdjustments, Boolean) -> Unit) = rule.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, font)) {
            MaterialTheme { Box(Modifier.fillMaxSize()) { AdjustmentsDialog(page = page, pageCount = 3, onDismiss = {}, onConfirm = onConfirm) } }
        }
    }

    @Test fun theChoiceFitsAt200PercentFontAndAppliesWhatWasTapped() {
        var applied: PageAdjustments? = null
        var all = true
        show(2f) { a, every -> applied = a; all = every }
        val row = rule.onNodeWithTag("adjustments_pen_ink").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("row ${row.width} wider than the screen", row.width <= 360.dp)
        for (ink in PenInk.entries) {
            val chip = rule.onNodeWithTag("pen_ink_${ink.name.lowercase()}").getUnclippedBoundsInRoot()
            assertTrue("$ink chip ${chip.width} x ${chip.height}", chip.width <= row.width && chip.height in 32.dp..120.dp)
            assertTrue("$ink chip inside the row", chip.left >= row.left - 0.5.dp && chip.right <= row.right + 0.5.dp)
        }
        rule.onNodeWithTag("pen_ink_none").assertIsSelected()
        rule.onNodeWithTag("pen_ink_red").performScrollTo().performClick()
        rule.onNodeWithTag("pen_ink_red").assertIsSelected()
        rule.onNodeWithText("Apply").performClick()
        assertEquals(PenInk.RED, applied!!.penInk)
        assertFalse(all)
    }

    @Test fun theChoiceIsStoredAndOldPagesReadAsOff() {
        val adj = PageAdjustments(penInk = PenInk.BOTH, enhance = false)
        assertEquals(PenInk.BOTH, JsonCodec.decodeAdjustments(JsonCodec.encodeAdjustments(adj)).penInk)
        // A page saved before the remover existed has no "ink" key, or a key from a future version.
        assertEquals(PenInk.NONE, JsonCodec.decodeAdjustments("""{"brightness":0.1,"enhance":true}""").penInk)
        assertEquals(PenInk.NONE, JsonCodec.decodeAdjustments("""{"ink":"GREEN"}""").penInk)
        assertEquals(PenInk.NONE, JsonCodec.decodeAdjustments(null).penInk)
        assertFalse(JsonCodec.encodeAdjustments(PageAdjustments.DEFAULT).contains("ink"))
        assertFalse(PageAdjustments(penInk = PenInk.BLUE).isNeutral())
        assertTrue(PageAdjustments().isNeutral())
    }
}
