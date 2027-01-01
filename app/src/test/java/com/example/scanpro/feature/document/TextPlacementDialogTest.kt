package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.BlankAreaFinder
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.TextPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * S3 on the real Add text step: the box is dropped clear of the page's words and ink, typing goes straight into it,
 * a drag moves it, the colour row works, and what Add hands on is exactly the box shown. UI-3 at 360 x 640 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class TextPlacementDialogTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    // Words across the top 60% of the page, a dark ink block (a stamp) at the lower left.
    private val words = (0 until 12).map { i -> OcrWord("word", 0.08f, 0.05f + i * 0.05f, 0.92f, 0.08f + i * 0.05f) }
    private val stamp = BlankAreaFinder.Area(0.05f, 0.75f, 0.4f, 0.9f)
    private var added: Pair<String, TextPlacement>? = null

    private fun page(): File = folder.newFile("page.png").also { file ->
        val bitmap = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
        words.forEach { canvas.drawRect(it.left * 600, it.top * 800, it.right * 600, it.bottom * 800, paint) }
        canvas.drawRect(stamp.left * 600, stamp.top * 800, stamp.right * 600, stamp.bottom * 800, paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show() {
        val file = page()
        rule.setContent {
            MaterialTheme {
                TextPlacementDialog(loadPage = { file }, words = words, annotations = emptyList(), onDismiss = {}, onAdd = { t, p -> added = t to p })
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(TEXT_PLACE_BOX_TAG).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    /** The box shown, as shares of the page shown. */
    private fun shownBox(): BlankAreaFinder.Area {
        val page = rule.onNodeWithTag(TEXT_PLACE_PAGE_TAG).fetchSemanticsNode().boundsInRoot
        val box = rule.onNodeWithTag(TEXT_PLACE_BOX_TAG).fetchSemanticsNode().boundsInRoot
        return BlankAreaFinder.Area(
            (box.left - page.left) / page.width, (box.top - page.top) / page.height,
            (box.right - page.left) / page.width, (box.bottom - page.top) / page.height
        )
    }

    private fun assertClear(area: BlankAreaFinder.Area) {
        (words.map { BlankAreaFinder.Area(it.left, it.top, it.right, it.bottom) } + stamp).forEach {
            assertFalse("$area over $it", area.overlaps(it))
        }
    }

    @Test fun dropsTheTextClearOfWordsAndInkAndAddsExactlyWhatIsShown() {
        show()
        rule.onNodeWithTag(TEXT_PLACE_FIELD_TAG).performTextInput("Paid in full")
        rule.waitForIdle()
        assertClear(shownBox())
        rule.onNodeWithContentDescription(ctx.getString(R.string.doc_pen_red)).performClick()
        val shown = shownBox()
        rule.onNodeWithTag(TEXT_PLACE_ADD_TAG).performClick()
        rule.waitForIdle()
        val (text, placement) = assertNotNull(added).let { added!! }
        assertEquals("Paid in full", text)
        assertEquals(0xFFC62828.toInt(), placement.color)
        val tolerance = 0.01f
        assertEquals(shown.left, placement.x, tolerance)
        assertEquals(shown.top, placement.y, tolerance)
        assertEquals(shown.width, placement.width, tolerance)
        assertEquals(shown.height, placement.height, tolerance)
        assertClear(BlankAreaFinder.Area(placement.x, placement.y, placement.x + placement.width, placement.y + placement.height))
    }

    @Test fun aDragMovesTheBoxAndItStaysThere() {
        show()
        rule.onNodeWithTag(TEXT_PLACE_FIELD_TAG).performTextInput("Note")
        rule.waitForIdle()
        val before = shownBox()
        rule.onNodeWithTag(TEXT_PLACE_BOX_TAG).performTouchInput {
            down(center)
            moveBy(Offset(-10f, -10f))
            moveBy(Offset(-30f, -30f))
            up()
        }
        rule.waitForIdle()
        val after = shownBox()
        assertTrue("moved up and left: $before -> $after", after.left < before.left && after.top < before.top)
        rule.onNodeWithTag(TEXT_PLACE_FIELD_TAG).performTextInput(" more")
        rule.waitForIdle()
        assertEquals("typing does not move a box placed by hand", after.top, shownBox().top, 0.002f)
    }

    /** TalkBack and Switch Access choose a colour through the click action, not through a touch on the circle. */
    @Test fun aColourIsChosenThroughItsAccessibilityAction() {
        show()
        rule.onNodeWithTag(TEXT_PLACE_FIELD_TAG).performTextInput("Hi")
        val black = rule.onNodeWithContentDescription(ctx.getString(R.string.doc_pen_black))
        val red = rule.onNodeWithContentDescription(ctx.getString(R.string.doc_pen_red))
        black.assertIsSelected()
        red.assertIsNotSelected()
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        red.assertIsSelected()
        black.assertIsNotSelected()
        rule.onNodeWithTag(TEXT_PLACE_FIELD_TAG).assertIsFocused() // the keyboard stays up
    }

    private fun assertUi3() {
        show()
        rule.onNodeWithTag(TEXT_PLACE_FIELD_TAG).performTextInput("Hi")
        rule.waitForIdle()
        val d = rule.density.density
        val add = rule.onNodeWithTag(TEXT_PLACE_ADD_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("Add on screen: $add", add.left >= 0f && add.right / d <= 360.5f && add.bottom / d <= 640.5f)
        listOf(R.string.doc_smaller, R.string.doc_larger, R.string.doc_pen_black, R.string.common_cancel).forEach { id ->
            val b = rule.onNodeWithContentDescription(ctx.getString(id)).fetchSemanticsNode().boundsInRoot
            assertTrue("${ctx.getString(id)} 48 dp: $b", b.width / d >= 47.5f && b.height / d >= 47.5f)
        }
        val page = rule.onNodeWithTag(TEXT_PLACE_PAGE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("the page keeps room: ${page.height / d} dp", page.height / d >= 200f)
    }

    @Test fun ui3English() = assertUi3()

    @Test @Config(fontScale = 2.0f) fun ui3EnglishLargeText() = assertUi3()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun ui3Tamil() = assertUi3()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f) fun ui3TamilLargeText() = assertUi3()
}
