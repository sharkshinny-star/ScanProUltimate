package com.example.scanpro.feature.viewer

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import com.example.scanpro.core.designsystem.OwnColours
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The markup toolbar and popover at 360 dp, 1x and 2x font: inside the screen, 48 dp targets, nothing clipped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ViewerMarkupLayoutTest {
    private val DpRect.width: Dp get() = right - left
    private val DpRect.height: Dp get() = bottom - top

    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    private fun show(fontScale: Float, markup: ViewerMarkup, popover: MarkupTool?) {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (popover != null) MarkupPopover(markup, popover, onClearPage = {}, onDismiss = {})
                            MarkupToolbar(markup, onTool = { markup.tool = it }, onPopover = {})
                        }
                    }
                }
            }
        }
    }

    private fun check(fontScale: Float) {
        val markup = ViewerMarkup()
        show(fontScale, markup, MarkupTool.PEN)
        val width = 360.dp
        for (tag in listOf("viewer_markup_pen", "viewer_markup_highlighter", "viewer_markup_eraser", "viewer_markup_undo", "viewer_markup_redo", "viewer_markup_eye")) {
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag is at least 48 dp wide at $fontScale x: ${b.width}", b.width >= 48.dp)
            assertTrue("$tag is at least 48 dp tall at $fontScale x: ${b.height}", b.height >= 48.dp)
            assertTrue("$tag is inside the screen", b.left >= 0.dp && b.right <= width)
        }
        val bar = rule.onNodeWithTag(MARKUP_TOOLBAR_TAG).getUnclippedBoundsInRoot()
        assertTrue("toolbar fits 360 dp: ${bar.width}", bar.left >= 0.dp && bar.right <= width)
        val pop = rule.onNodeWithTag(MARKUP_POPOVER_TAG).getUnclippedBoundsInRoot()
        assertTrue("popover fits 360 dp: ${pop.left} to ${pop.right}", pop.left >= 0.dp && pop.right <= width)
        assertTrue("popover sits above the toolbar", pop.bottom <= bar.top + 1.dp)
        // Every swatch and size is a 48 dp target.
        for (name in listOf("Red", "Blue", "Thin", "Thick")) {
            val b = rule.onNodeWithContentDescription(name).getUnclippedBoundsInRoot()
            assertTrue("$name target is 48 dp: ${b.width} x ${b.height}", b.width >= 48.dp && b.height >= 48.dp)
        }
    }

    @Test fun fitsAtNormalFont() = check(1f)

    @Test
    fun anyColourIsOfferedAndTheOwnColoursStayInsideTheScreen() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        (1..7).forEach { OwnColours.add(context, OwnColours.PEN, it * 0x102030) }
        assertEquals("the newest few are kept", OwnColours.MAX, OwnColours.read(context, OwnColours.PEN).size)
        assertEquals("the highlighter has its own", 0, OwnColours.read(context, OwnColours.HIGHLIGHTER).size)
        val markup = ViewerMarkup()
        show(2f, markup, MarkupTool.PEN)
        val any = rule.onNodeWithTag(MARKUP_ANY_COLOUR_TAG).getUnclippedBoundsInRoot()
        assertTrue("$any", any.width >= 48.dp && any.height >= 48.dp && any.left >= 0.dp && any.right <= 360.dp)
        // The palette itself is not opened here: a dialog that holds a text field never goes idle in Robolectric
        // (BUILD_AND_TEST.md). What it does when a colour is used: that colour goes first, once.
        OwnColours.add(context, OwnColours.PEN, 0x12AB34)
        OwnColours.add(context, OwnColours.PEN, 0x12AB34)
        assertEquals(1, OwnColours.read(context, OwnColours.PEN).count { it == 0xFF12AB34.toInt() })
        assertEquals(0xFF12AB34.toInt(), OwnColours.read(context, OwnColours.PEN).first())
    }

    @Test fun fitsAtDoubleFont() = check(2f)

    @Test
    fun eraserPopoverOffersEraseStrokesAndClearPageAt2xFont() {
        val markup = ViewerMarkup()
        show(2f, markup, MarkupTool.ERASER)
        val pop = rule.onNodeWithTag(MARKUP_POPOVER_TAG).getUnclippedBoundsInRoot()
        assertTrue(pop.right <= 360.dp && pop.left >= 0.dp)
        for (tag in listOf("viewer_markup_erase_strokes", "viewer_markup_clear_page")) {
            assertTrue(rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().height >= 48.dp)
        }
    }

    @Test
    fun choosingTheUndoRedoAndEyeButtonsWorks() {
        val markup = ViewerMarkup()
        markup.add(markup.newStroke(0, listOf(0.1f, 0.1f, 0.5f, 0.5f, 0.9f, 0.2f)))
        show(1f, markup, null)
        rule.onNodeWithTag("viewer_markup_undo").performClick()
        assertEquals(0, markup.strokes.size)
        rule.onNodeWithTag("viewer_markup_redo").performClick()
        assertEquals(1, markup.strokes.size)
        rule.onNodeWithTag("viewer_markup_eye").performClick()
        assertEquals(false, markup.visible)
        rule.onNodeWithTag("viewer_markup_highlighter").performClick()
        assertEquals(MarkupTool.HIGHLIGHTER, markup.tool)
    }
}
