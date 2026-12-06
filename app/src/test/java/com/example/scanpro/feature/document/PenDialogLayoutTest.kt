package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R61: on a 360 dp phone the Pen dialog's row of colour swatches and width chips ran off the screen (the last chip was
 * cut), and the swatches had no click action, so TalkBack could not choose a colour. The real dialog is rendered at
 * 360 dp with 2x font; every chip must lie inside the screen, and a swatch must be selectable through its semantics.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class PenDialogLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun show(fontScale: Float = 2f) {
        rule.setContent {
            val base = LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme { PenDialog(imagePath = "/nonexistent/page.jpg", onDismiss = {}, onApply = {}) }
            }
        }
    }

    @Test fun everyWidthChipFitsOnA360dpScreen() {
        show()
        val screenWidth = 360f * ctx.resources.displayMetrics.density
        val row = rule.onNodeWithTag(PEN_TOOLS_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("tool row $row is wider than the screen", row.right <= screenWidth + 1f)
        assertTrue("tool row $row should wrap its chips, not stretch", row.height < 400f * ctx.resources.displayMetrics.density)
        for (label in listOf(R.string.doc_brush_fine, R.string.doc_brush_medium, R.string.doc_pen_bold)) {
            val chip = rule.onNodeWithText(ctx.getString(label)).fetchSemanticsNode().boundsInRoot
            assertTrue("${ctx.getString(label)} chip $chip is cut off at the screen edge", chip.left >= 0f && chip.right <= screenWidth + 1f)
        }
    }

    @Test fun aSwatchIsChosenThroughItsClickAction() {
        show(fontScale = 1f)
        val red = rule.onNodeWithContentDescription(ctx.getString(R.string.doc_pen_red))
        red.assertIsNotSelected()
        assertTrue(red.fetchSemanticsNode().config.contains(SemanticsActions.OnClick))
        assertTrue(red.fetchSemanticsNode().config.contains(SemanticsProperties.Role))
        // What TalkBack's double tap does.
        red.performSemanticsAction(SemanticsActions.OnClick)
        red.assertIsSelected()
        rule.onNodeWithContentDescription(ctx.getString(R.string.doc_pen_blue)).assertIsNotSelected()
    }
}
