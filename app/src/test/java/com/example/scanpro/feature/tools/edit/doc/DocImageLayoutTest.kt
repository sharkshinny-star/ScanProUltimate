package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.doc.DocEditTool
import com.example.scanpro.imaging.doc.DocImage
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.ImageLock
import com.example.scanpro.imaging.doc.image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A picture in hand on the real screen at 360 by 640 dp (pattern: FilesTopBarLayoutTest): a tap on it puts a frame round
 * it with four corner handles of 48 dp, and the picture bar where the formatting bar goes: one row 48 dp high (never
 * taller at text size 2) with Replace, Delete and Done, each 48 dp square, whole inside the bar and apart. A drag moves
 * it, a corner drag resizes it with its proportions kept, Delete takes it off, and a picture that cannot be changed
 * says so.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class DocImageLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val box = DocRect(150f, 300f, 350f, 450f)
    private val locked = DocRect(400f, 300f, 500f, 380f)
    private val vm = DocEditViewModel().also { vm ->
        vm.begin("file:///a.pdf")
        vm.loaded(DocEditTestKit.model().let { m ->
            m.copy(pages = m.pages.map { p -> if (p.index != 0) p else p.copy(images = listOf(DocImage(0, box), DocImage(1, locked, ImageLock.CLIPPED))) })
        })
    }
    private val density = 3f
    private var scale = 1f

    private fun show(fontScale: Float, source: DocPageSource = DocEditTestKit.FakePages()) {
        // The screen measures words with the PDF library's standard fonts: ready before the first one is asked for.
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme {
                    DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {}, source = source)
                }
            }
        }
        rule.waitForIdle()
        scale = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().size.width / 595f
    }

    private fun tapPage(x: Float, y: Float) { rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(x * scale, y * scale)) }; rule.waitForIdle() }
    private fun text(id: Int) = context.getString(id)
    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    protected fun pictureInHandHolds(fontScale: Float) {
        show(fontScale)
        rule.onNodeWithTag(DOC_IMAGE_BAR_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DOC_IMAGE_TAG + "0_0").assertExists()
        tapPage(box.centreX, box.centreY)
        assertEquals(0 to 0, vm.picture)
        val screen = bounds(DOC_SCREEN_TAG)
        val bar = bounds(DOC_IMAGE_BAR_TAG)
        assertEquals("bar height ${bar.height}", 48f * density, bar.height, 1f)
        assertTrue("bar $bar in $screen", bar.left >= screen.left && bar.right <= screen.right && bar.bottom <= screen.bottom + 0.5f)
        val buttons = listOf(R.string.doc_image_replace, R.string.doc_image_delete, R.string.common_done).map { id ->
            val b = rule.onNodeWithContentDescription(text(id)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("${text(id)}: ${b.width} x ${b.height}", b.width >= 48f * density - 1f && b.height >= 48f * density - 1f)
            assertTrue("${text(id)} $b inside the bar $bar", b.left >= bar.left - 1f && b.right <= bar.right + 1f && b.top >= bar.top - 1f && b.bottom <= bar.bottom + 1f)
            b
        }.sortedBy { it.left }
        buttons.zipWithNext { a, b -> assertTrue("$a over $b", a.right <= b.left + 1f) }
        // The frame is the picture's box on the page, and each corner has a handle of 48 dp whose middle is near that corner.
        val page = bounds(DOC_PAGE_TAG + 0)
        val frame = bounds(DOC_IMAGE_FRAME_TAG)
        assertEquals(page.left + box.left * scale, frame.left, 2f); assertEquals(page.top + box.top * scale, frame.top, 2f)
        assertEquals(box.width * scale, frame.width, 2f); assertEquals(box.height * scale, frame.height, 2f)
        for (corner in 0..3) {
            val handle = bounds(DOC_IMAGE_HANDLE_TAG + corner)
            assertEquals("handle $corner", 48f * density, handle.width, 1f); assertEquals(48f * density, handle.height, 1f)
            val cx = if (corner % 2 == 0) frame.left else frame.right
            val cy = if (corner < 2) frame.top else frame.bottom
            assertTrue("handle $corner $handle at corner $cx, $cy", handle.contains(Offset(cx, cy)))
        }
        // The bar does not cover the page's list: the list ends where the bar begins.
        assertTrue(bounds(DOC_LIST_TAG).bottom <= bar.top + 1f)
    }

    @Test fun pictureInHandHoldsAtTextSize1() = pictureInHandHolds(1f)
    @Test fun pictureInHandHoldsAtTextSize2() = pictureInHandHolds(2f)

    @Test fun aDragMovesThePictureAndACornerDragResizesItInProportion() {
        show(1f)
        tapPage(box.centreX, box.centreY)
        rule.onNodeWithTag(DOC_IMAGE_FRAME_TAG).performTouchInput {
            down(center); moveBy(Offset(30f * scale, 0f)); moveBy(Offset(30f * scale, 45f * scale)); up()
        }
        rule.waitForIdle()
        val moved = vm.model!!.image(0, 0)!!.rect
        assertEquals(box.width, moved.width, 0.5f); assertEquals(box.height, moved.height, 0.5f)
        assertTrue("moved right and down: $moved", moved.left > box.left + 20f && moved.top > box.top + 20f)
        assertTrue(vm.canUndo)
        // The bottom right handle, dragged outwards along the diagonal.
        rule.onNodeWithTag(DOC_IMAGE_HANDLE_TAG + DocImageMove.BOTTOM_RIGHT).performTouchInput {
            down(center); moveBy(Offset(20f * scale, 15f * scale)); moveBy(Offset(40f * scale, 30f * scale)); up()
        }
        rule.waitForIdle()
        val resized = vm.model!!.image(0, 0)!!.rect
        assertTrue("larger: $resized", resized.width > moved.width + 20f)
        assertEquals(box.width / box.height, resized.width / resized.height, 0.01f)
        assertEquals(moved.left, resized.left, 0.5f); assertEquals(moved.top, resized.top, 0.5f)
        // Two steps, each taken back by Undo; the picture stays in hand.
        rule.runOnIdle { vm.undo() }
        assertEquals(moved, vm.model!!.image(0, 0)!!.rect)
        rule.runOnIdle { vm.undo() }
        assertEquals(box, vm.model!!.image(0, 0)!!.rect)
        assertEquals(0 to 0, vm.picture)
    }

    /** Page pictures in which the words above the picture have grown by [dy] points. */
    private class GrownPages(private val dy: Float, private val pages: DocPageSource = DocEditTestKit.FakePages()) : DocPageSource by pages {
        override suspend fun editedPage(page: Int, model: DocModel, original: DocModel, widthPx: Int) =
            DocEditTool.Preview(Bitmap.createBitmap(8, 11, Bitmap.Config.ARGB_8888), emptyMap(), mapOf(0 to dy))
    }

    private fun settle() { repeat(6) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(300L); Thread.sleep(60L) }; rule.waitForIdle() }

    private fun assertBox(what: String, expected: DocRect, tag: String) {
        val page = bounds(DOC_PAGE_TAG + 0)
        val b = bounds(tag)
        assertEquals("$what left", page.left + expected.left * scale, b.left, 2f); assertEquals("$what top", page.top + expected.top * scale, b.top, 2f)
        assertEquals("$what width", expected.width * scale, b.width, 2f); assertEquals("$what height", expected.height * scale, b.height, 2f)
    }

    @Test fun aPictureTheTextPushedDownIsTakenHoldOfWhereItIsSeenAndStaysWhereItIsDropped() {
        val dy = 120f
        show(1f, GrownPages(dy))
        rule.runOnIdle { vm.typed(0, 1, DocEditTestKit.FIRST + " again") }
        settle()
        val seen = box.copy(top = box.top + dy, bottom = box.bottom + dy)
        assertBox("picture", seen, DOC_IMAGE_TAG + "0_0")
        // Where it was is no longer the picture; where it is seen is.
        tapPage(box.centreX, box.top + 20f)
        assertNull(vm.picture)
        tapPage(seen.centreX, seen.bottom - 20f)
        assertEquals(0 to 0, vm.picture)
        assertBox("frame", seen, DOC_IMAGE_FRAME_TAG)
        assertEquals("taking it in hand changes nothing", box, vm.model!!.image(0, 0)!!.rect)
        rule.onNodeWithTag(DOC_IMAGE_FRAME_TAG).performTouchInput {
            down(center); moveBy(Offset(30f * scale, 0f)); moveBy(Offset(10f * scale, 25f * scale)); up()
        }
        rule.waitForIdle()
        val dropped = vm.model!!.image(0, 0)!!.rect
        assertTrue("from where it was seen: $dropped", dropped.top > seen.top + 5f && dropped.top < seen.top + 26f && dropped.left > box.left + 5f)
        assertBox("frame after the drop", dropped, DOC_IMAGE_FRAME_TAG)
        settle()
        assertBox("frame after the re-cut", dropped, DOC_IMAGE_FRAME_TAG)
    }

    @Test fun deleteTakesThePictureOffAndDoneLetsItGo() {
        show(1f)
        tapPage(box.centreX, box.centreY)
        rule.onNodeWithContentDescription(text(R.string.common_done)).performClick()
        rule.waitForIdle()
        assertNull(vm.picture)
        rule.onNodeWithTag(DOC_IMAGE_BAR_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DOC_IMAGE_FRAME_TAG).assertDoesNotExist()
        tapPage(box.centreX, box.centreY)
        rule.onNodeWithContentDescription(text(R.string.doc_image_delete)).performClick()
        rule.waitForIdle()
        assertTrue(vm.model!!.image(0, 0)!!.deleted)
        rule.onNodeWithTag(DOC_IMAGE_BAR_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DOC_IMAGE_TAG + "0_0").assertDoesNotExist()
        // Where it was is blank page again: a touch there finds no picture.
        assertNull(imageAt(vm.model!!.pages[0], box.centreX, box.centreY))
        rule.runOnIdle { vm.undo() }
        rule.waitForIdle()
        assertFalse(vm.model!!.image(0, 0)!!.deleted)
        rule.onNodeWithTag(DOC_IMAGE_TAG + "0_0").assertExists()
    }

    @Test fun aPictureThatCannotBeChangedSaysSoAndWordsStillTakeTheCursor() {
        show(1f)
        tapPage(locked.centreX, locked.centreY)
        assertNull(vm.picture)
        rule.onNodeWithText(text(R.string.doc_image_locked)).assertIsDisplayed()
        rule.onNodeWithTag(DOC_IMAGE_BAR_TAG).assertDoesNotExist()
        // A picture in hand is let go when words are tapped: the cursor goes there and the formatting bar comes.
        tapPage(box.centreX, box.centreY)
        assertEquals(0 to 0, vm.picture)
        tapPage(73f, 107f)
        assertNull(vm.picture)
        assertEquals(1, vm.focus?.blockId)
        rule.onNodeWithTag(DOC_FORMAT_BAR_TAG).assertExists()
    }
}

/** The same in Tamil (the longest descriptions and the tallest script). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class DocImageTamilLayoutTest : DocImageLayoutTest()
