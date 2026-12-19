package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.doc.textBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4, the formatting bar on the real screen at 360 by 640 dp (pattern: FilesTopBarLayoutTest): absent until a block is
 * focused, then one bounded row (48 dp high, never taller at text size 2) that scrolls sideways, every button at
 * least 48 dp square and, scrolled to, fully on screen, each with a description and a selected state that follows the model.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class DocFormatBarLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }

    private fun show(fontScale: Float) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme {
                    DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {}, source = DocEditTestKit.FakePages())
                }
            }
        }
        rule.waitForIdle()
        val scale = 360f * 3f / 595f
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(73f * scale, 107f * scale)) }
        rule.waitForIdle()
    }

    private val buttons = listOf(
        R.string.doc_fmt_bold, R.string.doc_fmt_italic, R.string.doc_fmt_underline, R.string.doc_fmt_size_down, R.string.doc_fmt_size_up,
        R.string.doc_fmt_colour, R.string.doc_fmt_align_left, R.string.doc_fmt_align_centre, R.string.doc_fmt_align_right,
        R.string.doc_fmt_align_justify, R.string.doc_fmt_bullets, R.string.doc_fmt_numbers
    )

    protected fun barHolds(fontScale: Float) {
        show(fontScale)
        val bar = rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).fetchSemanticsNode().boundsInRoot
        val screen = rule.onNodeWithTag(DOC_SCREEN_TAG).fetchSemanticsNode().boundsInRoot
        val density = 3f
        assertEquals("bar height ${bar.height}", 48f * density, bar.height, 1f)
        assertTrue("bar $bar in $screen", bar.left >= screen.left && bar.right <= screen.right && bar.bottom <= screen.bottom)
        for (id in buttons) {
            val node = rule.onNodeWithContentDescription(context.getString(id))
            node.performScrollTo()
            node.assertIsDisplayed()
            val b = node.fetchSemanticsNode().boundsInRoot
            assertTrue("${context.getString(id)} ${b.width} x ${b.height}", b.width >= 48f * density - 1f && b.height >= 48f * density - 1f)
            assertTrue("${context.getString(id)} $b inside the bar $bar", b.left >= bar.left - 1f && b.right <= bar.right + 1f && b.top >= bar.top - 1f && b.bottom <= bar.bottom + 1f)
        }
    }

    @Test fun barHoldsAtTextSize1() = barHolds(1f)
    @Test fun barHoldsAtTextSize2() = barHolds(2f)

    @Test fun theBarIsOnlyThereWhileABlockIsFocused() {
        show(1f)
        rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).assertExists()
        rule.runOnIdle { vm.blur() }
        rule.waitForIdle()
        rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).assertDoesNotExist()
    }

    @Test fun buttonsDescribeThemselvesAndShowTheirStateFromTheModel() {
        show(1f)
        val bold = context.getString(R.string.doc_fmt_bold)
        fun selected() = rule.onNodeWithContentDescription(bold).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
        assertEquals(false, selected())
        rule.runOnIdle { vm.focusBlock(0, 1, selection = androidx.compose.ui.text.TextRange(0, 5)) }
        rule.onNodeWithContentDescription(bold).performClick()
        rule.waitForIdle()
        assertTrue(vm.model!!.textBlock(0, 1)!!.paragraphs.first().runs.first().style.bold)
        assertEquals(true, selected())
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_align_centre)).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(true, rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_align_centre)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
        assertEquals(false, rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_align_left)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
    }

    @Test fun theColourButtonOffersThePaletteAndTheBlocksOwnColour() {
        show(1f)
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour)).performScrollTo().performClick()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour_red)).assertIsDisplayed()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour_green)).assertIsDisplayed()
        rule.onNodeWithContentDescription(context.getString(R.string.doc_fmt_colour_red)).performClick()
        rule.waitForIdle()
        // Nothing selected: the colour is the typing style, so the model has not changed yet.
        assertEquals(0xC62828, vm.focus!!.pendingAtCursor()!!.colour)
    }
}

/** The same in Tamil (the longest descriptions and the tallest script). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class DocFormatBarTamilLayoutTest : DocFormatBarLayoutTest()
