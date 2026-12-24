package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.phonepdfs.DefaultViewerContent
import com.example.scanpro.feature.phonepdfs.FOLDER_PDF_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The one main button (F788) and the default PDF viewer sheet that uses it, on a 360 x 640 dp phone at 100 % and 200 % text. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class MainButtonTest(private val scale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "font={0} {1}")
        fun params() = listOf(arrayOf<Any>(1f, "en"), arrayOf<Any>(2f, "en"), arrayOf<Any>(1f, "ta"), arrayOf<Any>(2f, "ta"))
    }

    @get:Rule val rule = createComposeRule()

    private fun show(content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("+$language")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                ScanProTheme { Surface(Modifier.fillMaxSize()) { content() } }
            }
        }
    }

    private fun str(id: Int) = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun wholeLabel(text: String) {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        // Not hasVisualOverflow: a centred label's box shrinks to its line while the paragraph keeps the offered width.
        val r = results.single()
        val widest = (0 until r.lineCount).maxOf { r.getLineRight(it) - r.getLineLeft(it) }
        assertTrue("'$text': a line of $widest in a box of ${r.size}", widest <= r.size.width + 1f && !r.didOverflowHeight)
        assertFalse("'$text' ends in dots", (0 until r.lineCount).any(r::isLineEllipsized))
        assertEquals("'$text' is laid out to its last letter", text.length, r.getLineEnd(r.lineCount - 1))
    }

    /** The fill, read just inside the left end at half height, before the label starts. */
    private fun SemanticsNodeInteraction.fill(): Color = captureToImage().toPixelMap().let { it[it.width / 40, it.height / 2] }

    @Test fun aLongLabelIsWholeAndTheFillSaysWhatItDoes() {
        var primary = Color.Unspecified; var error = Color.Unspecified
        val long = str(R.string.default_viewer_title)
        show {
            primary = MaterialTheme.colorScheme.primary; error = MaterialTheme.colorScheme.error
            Column {
                MainButton("OK", {}, Modifier.fillMaxWidth().testTag("short"))
                MainButton(long, {}, Modifier.fillMaxWidth().testTag("long"))
                MainButton("Remove", {}, Modifier.fillMaxWidth().testTag("remove"), danger = true)
            }
        }
        val one = rule.onNodeWithTag("short").getUnclippedBoundsInRoot()
        assertTrue("at least 52 dp tall", (one.bottom - one.top).value >= 51.5f)
        wholeLabel(long)
        assertEquals(primary, rule.onNodeWithTag("short").fill())
        assertEquals(error, rule.onNodeWithTag("remove").fill())
    }

    /** The dark editors' Done, Crop, Apply and Add: the label's whole line shows, and the button stays a 44 dp bar button. */
    @Test fun anEditorBarsButtonShowsItsWholeLabel() {
        val done = str(R.string.common_done)
        val hindi = "\u092A\u0942\u0930\u094D\u0923 \u0915\u0941\u0930\u094D\u0938\u0940" // marks above and below the line
        show {
            Column {
                AccentButton(done, {}, Modifier.testTag("done"))
                AccentButton(hindi, {}, Modifier.testTag("hindi"))
            }
        }
        wholeLabel(done); wholeLabel(hindi)
        for (tag in listOf("done", "hindi")) {
            val box = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            val height = (box.bottom - box.top).value
            if (scale == 1f) assertEquals(tag, 44f, height, 0.5f) else assertTrue("$tag is $height dp tall", height in 43.5f..52f)
        }
    }

    @Test fun theDefaultViewerSheetShowsItsPictureAndBothAnswers() {
        show { DefaultViewerContent({}, {}) }
        val picture = rule.onNodeWithTag(FOLDER_PDF_TAG)
        val box = picture.getUnclippedBoundsInRoot()
        assertEquals(168f, (box.right - box.left).value, 0.5f)
        assertEquals(128f, (box.bottom - box.top).value, 0.5f)
        // Something is drawn there: the folder, the page and the badge.
        val map = picture.captureToImage().toPixelMap()
        val colours = (0 until map.width step 4).flatMap { x -> (0 until map.height step 4).map { y -> map[x, y] } }.toSet()
        assertTrue("the picture is drawn (${colours.size} colours)", colours.size >= 5)
        wholeLabel(str(R.string.default_viewer_set)); wholeLabel(str(R.string.default_viewer_not_now))
        val last = rule.onNodeWithText(str(R.string.default_viewer_not_now)).performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("Not now can be reached", last.bottom.value <= 640f)
    }
}
