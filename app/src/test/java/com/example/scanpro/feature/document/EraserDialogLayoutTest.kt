package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
 * R147: the Eraser dialog's "Brush" label and Fine/Medium/Wide chips sat in a plain Row, which at 360 dp with large
 * text ran off the screen (the same fault the Pen dialog had, R61). The real dialog is rendered at 360 dp with
 * normal and 2x font; the chips and the Erase button must lie inside the screen, each chip label on one line, and the
 * row must stay bounded.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class EraserDialogLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    // The font scale comes from @Config: a Compose Dialog resets LocalDensity, so overriding it in the test has no effect.
    private fun show() {
        rule.setContent { MaterialTheme { EraserDialog(imagePath = "/nonexistent/page.jpg", onDismiss = {}, onApply = {}) } }
    }

    private fun check(fontScale: Float) {
        show()
        val density = ctx.resources.displayMetrics.density
        val screenWidth = 360f * density
        val row = rule.onNodeWithTag(ERASER_TOOLS_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("brush row $row is wider than the screen", row.left >= 0f && row.right <= screenWidth + 1f)
        assertTrue("brush row $row should wrap its chips, not stretch", row.height < 200f * density)
        for (label in listOf(R.string.doc_brush_fine, R.string.doc_brush_medium, R.string.doc_brush_wide, R.string.doc_erase)) {
            val text = ctx.getString(label)
            val box = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            assertTrue("$text $box is cut off at the screen edge", box.left >= 0f && box.right <= screenWidth + 1f)
            // A chip is one 20 sp line plus padding; two lines at this font scale would be at least 20 sp * fontScale taller.
            assertTrue("$text $box wraps onto several lines", box.height < (20f * fontScale + 24f) * density)
        }
    }

    @Config(fontScale = 1f)
    @Test fun brushChipsAndEraseFitAtNormalText() = check(1f)

    @Config(fontScale = 2f)
    @Test fun brushChipsAndEraseFitAtDoubleText() = check(2f)
}
