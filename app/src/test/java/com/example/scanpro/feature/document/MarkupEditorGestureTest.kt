package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.ui.REDO_ACTION_TAG
import com.example.scanpro.core.ui.UNDO_ACTION_TAG
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * S4 on the real markup editor, with injected touches: pinch and two-finger twist on the selected box size and turn
 * it, two fingers elsewhere zoom the page, a corner drag resizes both sides, and Undo/Redo step through it all.
 * Also UI-3: at 360 x 640 dp, text 1x and 2x, English and Tamil, Apply and the bar buttons stay on screen and 48 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class MarkupEditorGestureTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private val box = PageAnnotation(id = "t", type = AnnotationType.HIGHLIGHT, x = 0.3f, y = 0.3f, width = 0.4f, height = 0.2f)
    private var applied: List<PageAnnotation>? = null

    private fun page(): File = folder.newFile("page.png").also { file ->
        Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
            .let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun show() {
        val file = page()
        rule.setContent {
            MaterialTheme { MarkupEditorDialog(initial = listOf(box), loadBase = { file }, onDismiss = {}, onApply = { applied = it }) }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(MARKUP_PAGE_TAG).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    /** Where a point given as shares of the page is, in the page node's own pixels. */
    private fun at(fx: Float, fy: Float, w: Float, h: Float): Offset {
        val fit = minOf(w / 300f, h / 400f)
        val pw = 300f * fit
        val ph = 400f * fit
        return Offset((w - pw) / 2f + fx * pw, (h - ph) / 2f + fy * ph)
    }

    private fun apply(): PageAnnotation {
        rule.onNodeWithText(ctx.getString(R.string.common_apply)).performClick()
        rule.waitForIdle()
        return applied!!.single()
    }

    @Test fun pinchOnTheBoxResizesItAndUndoRedoStepBack() {
        show()
        rule.onNodeWithTag(MARKUP_PAGE_TAG).performTouchInput {
            val c = at(0.5f, 0.4f, width.toFloat(), height.toFloat())
            pinch(c - Offset(20f, 0f), c - Offset(70f, 0f), c + Offset(20f, 0f), c + Offset(70f, 0f))
        }
        rule.waitForIdle()
        rule.onNodeWithTag(UNDO_ACTION_TAG).performClick()
        rule.waitForIdle()
        assertEquals(box, apply())
        rule.onNodeWithTag(REDO_ACTION_TAG).performClick()
        rule.waitForIdle()
        val grown = apply()
        assertTrue("pinched wider: ${grown.width}", grown.width > 0.55f)
        assertTrue("both sides grow: ${grown.height}", grown.height > 0.25f)
        assertEquals("centre kept", 0.5f, grown.x + grown.width / 2f, 0.02f)
    }

    @Test fun twoFingerTwistTurnsTheSelectedBox() {
        show()
        rule.onNodeWithTag(MARKUP_PAGE_TAG).performTouchInput {
            val c = at(0.5f, 0.4f, width.toFloat(), height.toFloat())
            val r = 40f
            down(0, c - Offset(r, 0f))
            down(1, c + Offset(r, 0f))
            for (step in 1..10) {
                val a = Math.toRadians(3.0 * step)
                val v = Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat())
                updatePointerTo(0, c - v)
                updatePointerTo(1, c + v)
                move()
            }
            up(0)
            up(1)
        }
        rule.waitForIdle()
        val turned = apply()
        assertTrue("turned about 30 degrees clockwise: ${turned.rotationDegrees}", abs(turned.rotationDegrees - 30f) < 4f)
    }

    @Test fun pinchOffTheBoxZoomsThePageAndACornerDragResizesFreely() {
        show()
        val node = rule.onNodeWithTag(MARKUP_PAGE_TAG)
        fun zoom() = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals(ctx.getString(R.string.r5a_markup_zoom, 100), zoom())
        node.performTouchInput {
            val c = at(0.5f, 0.85f, width.toFloat(), height.toFloat())
            pinch(c - Offset(15f, 0f), c - Offset(60f, 0f), c + Offset(15f, 0f), c + Offset(60f, 0f))
        }
        rule.waitForIdle()
        assertTrue("page zoomed: ${zoom()}", zoom() != ctx.getString(R.string.r5a_markup_zoom, 100))
        assertEquals("the box is untouched by a page zoom", box, apply())
    }

    @Test fun bottomRightCornerDragChangesWidthAndHeight() {
        show()
        rule.onNodeWithTag(MARKUP_PAGE_TAG).performTouchInput {
            val corner = at(0.7f, 0.5f, width.toFloat(), height.toFloat())
            down(corner)
            moveBy(Offset(30f, 0f))
            moveBy(Offset(30f, 10f))
            moveBy(Offset(0f, 50f))
            up()
        }
        rule.waitForIdle()
        val resized = apply()
        assertTrue("wider ${resized.width} and taller ${resized.height}", resized.width > 0.42f && resized.height > 0.21f)
        assertEquals("top left stays", 0.3f, resized.x, 0.01f)
        assertEquals("top left stays", 0.3f, resized.y, 0.01f)
    }

    /** F1017: with every mark deleted, a new one can still be added, and its colour chosen. */
    @Test fun aHighlightCanBeAddedAfterAllAreDeletedAndColoured() {
        show()
        rule.onNodeWithText(ctx.getString(R.string.common_delete)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MARKUP_ADD_TAG).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(ctx.getString(R.string.viewer_mk_c_green)).performClick()
        rule.waitForIdle()
        val first = apply()
        assertTrue("in the middle of the page: $first", abs(first.x + first.width / 2f - 0.5f) < 0.02f && first.y in 0.3f..0.6f)
        assertEquals("light green", 0x7CF29A, first.highlightArgb and 0xFFFFFF)
        rule.onNodeWithTag(MARKUP_ADD_TAG).performScrollTo().performClick()
        rule.onNodeWithText(ctx.getString(R.string.common_apply)).performClick()
        rule.waitForIdle()
        assertEquals(2, applied!!.size)
        assertEquals("the next one keeps the colour", 0x7CF29A, applied!![1].highlightArgb and 0xFFFFFF)
        assertTrue("not on top of the first", applied!![1].y > applied!![0].y)
    }

    @Test fun anOldHighlightStaysYellow() = assertEquals(0xFFEB3B, box.highlightArgb and 0xFFFFFF)

    private fun assertUi3() {
        show()
        val apply = rule.onNodeWithText(ctx.getString(R.string.common_apply)).fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("Apply on screen: $apply", apply.right / d <= 360.5f && apply.bottom / d <= 640.5f && apply.left >= 0f)
        listOf(UNDO_ACTION_TAG, REDO_ACTION_TAG).forEach { tag ->
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag 48 dp: $b", b.width / d >= 47.5f && b.height / d >= 47.5f && b.right / d <= 360.5f)
        }
        val back = rule.onNodeWithContentDescription(ctx.getString(R.string.common_close)).fetchSemanticsNode().touchBoundsInRoot
        assertTrue("Back 48 dp: $back", back.width / d >= 47.5f)
        val pageNode = rule.onNodeWithTag(MARKUP_PAGE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("the page keeps room: ${pageNode.height / d} dp", pageNode.height / d >= 200f)
        val add = rule.onNodeWithTag(MARKUP_ADD_TAG).fetchSemanticsNode().touchBoundsInRoot
        for (name in listOf(R.string.viewer_mk_c_yellow, R.string.viewer_mk_c_purple)) {
            val dot = rule.onNodeWithContentDescription(ctx.getString(name)).fetchSemanticsNode().boundsInRoot
            assertTrue("every colour is in sight: $dot", dot.left >= 0f && dot.right / d <= 360.5f && dot.width / d >= 47.5f)
        }
        assertTrue("+ Highlight is in sight: $add", add.left >= 0f && add.right / d <= 360.5f && add.height / d >= 47.5f)
    }

    @Test fun ui3English() = assertUi3()

    @Test @Config(fontScale = 2.0f) fun ui3EnglishLargeText() = assertUi3()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun ui3Tamil() = assertUi3()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f) fun ui3TamilLargeText() = assertUi3()

}
