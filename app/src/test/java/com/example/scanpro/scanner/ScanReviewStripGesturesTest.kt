package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.REVIEW_ACTION_ROW_TAG
import com.example.scanpro.scanner.ui.REVIEW_MENU_REORDER_TAG
import com.example.scanpro.scanner.ui.REVIEW_PAGE_AREA_TAG
import com.example.scanpro.scanner.ui.REVIEW_REORDER_ROW_TAG
import com.example.scanpro.scanner.ui.REVIEW_SUMMARY_LINE_TAG
import com.example.scanpro.scanner.ui.REVIEW_ZOOM_TAG
import com.example.scanpro.scanner.ui.ReviewZoomScale
import com.example.scanpro.scanner.ui.SCAN_TIP_GOT_IT_TAG
import com.example.scanpro.scanner.ui.SCAN_TIP_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The review's gestures (2026-12-20), on the real screen at 360×640 with no OpenCV: a thumbnail dragged along the strip
 * or swiped up off it, double-tap zoom on the page and on the Save step's preview, the two tips, and where the strip sits.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class ScanReviewStripGesturesTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val pages = mutableStateListOf<Uri>()
    private val quads = mutableStateMapOf<String, CropQuad>()
    private val filters = mutableStateMapOf<String, PageFilter>()
    private var index by mutableIntStateOf(0)
    private var processing by mutableStateOf(false)
    private var asked = 0

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    /** [real] pages have a photo behind them (the big preview needs one); the others are only names, enough for the strip. */
    private fun show(count: Int, real: Boolean = false, tips: Boolean = false) {
        if (!tips) listOf("scan_tip_review_reorder", "scan_tip_review_swipe_remove").forEach { FirstRunHints.markSeen(app, it) }
        pages.addAll((0 until count).map { if (real) photo("p$it") else Uri.parse("file:///nowhere/p$it.jpg") })
        pages.forEach { quads[it.toString()] = CropQuad.DEFAULT }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = pages, quads = quads, filters = filters,
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {}, index = index, processing = processing,
                    onIndexChange = { index = it }, onAdd = { asked++ }, onBack = {}, onDone = {}, onRetake = {},
                    name = "", suggestedName = "Receipt Blue Bottle Coffee 2026-12-20", onNameChange = {},
                    folder = "Work", folders = listOf("Work"), onFolderChange = {},
                    saveAsImages = false, onSaveAsImagesChange = {}
                )
            }
        }
        if (real) waitForPage() else compose.waitForIdle()
    }

    /** The page is decoded off the main thread a moment after the screen (or the next page) appears. */
    private fun waitForPage() {
        compose.waitForReviewPage()
        compose.waitUntil(10_000) { exists(REVIEW_ZOOM_TAG) }
        compose.waitForIdle()
    }

    private fun thumb(n: Int) = compose.onNodeWithContentDescription(app.getString(R.string.scan_review_page_n, n))
    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun bounds(tag: String) = compose.onNode(hasTestTag(tag), useUnmergedTree = true).getUnclippedBoundsInRoot()
    private fun zoomBox() = compose.onAllNodes(hasTestTag(REVIEW_ZOOM_TAG), useUnmergedTree = true).onFirst()
    private fun zoomScale(): Float = zoomBox().fetchSemanticsNode().config[ReviewZoomScale]

    @Test fun addAnotherPageEndsTheStripAndTheReorderRow() {
        show(3)
        val add = app.getString(R.string.scan_review_add_another_page)
        val inStrip = compose.onNodeWithContentDescription(add).getUnclippedBoundsInRoot()
        assertTrue("strip cell $inStrip", (inStrip.bottom - inStrip.top).value in 47.5f..60f && (inStrip.right - inStrip.left).value in 47.5f..60f)
        compose.onNodeWithContentDescription(add).performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.scan_review_more)).performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(REVIEW_MENU_REORDER_TAG)).performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(REVIEW_REORDER_ROW_TAG)).performScrollToNode(hasContentDescription(add))
        val inRow = compose.onNodeWithContentDescription(add).getUnclippedBoundsInRoot()
        assertTrue("row cell $inRow", (inRow.bottom - inRow.top).value in 95f..97f && inRow.right.value <= 360.5f)
        compose.onNodeWithContentDescription(add).performClick()
        assertEquals(2, asked)
    }

    private fun dragLater(n: Int) = thumb(n).performTouchInput {
        down(center)
        advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
        // One thumbnail and its gap are 56 dp (112 px here); a little further, in steps like a finger.
        repeat(5) { moveBy(Offset(30f, 0f)) }
        up()
    }

    private fun swipeUp(n: Int) = thumb(n).performTouchInput {
        down(center)
        // 40 dp (80 px here) past the touch slop removes; a little further, in steps like a finger.
        repeat(8) { moveBy(Offset(0f, -20f)) }
        up()
    }

    @Test
    fun `a thumbnail dragged past its neighbour changes the order and the order survives recomposition`() {
        show(3)
        val (a, b, c) = pages.toList()
        dragLater(1)
        compose.runOnIdle { assertEquals(listOf(b, a, c), pages.toList()) }
        // Another page chosen and back: the whole screen recomposes around the same list.
        thumb(3).performClick()
        compose.runOnIdle { assertEquals(2, index) }
        thumb(1).performClick()
        compose.runOnIdle {
            assertEquals(listOf(b, a, c), pages.toList())
            assertEquals(0, index)
        }
        // The numbers follow the places, not the pages: there is still a "Page 1", "Page 2" and "Page 3".
        (1..3).forEach { thumb(it).assertExists() }
    }

    @Test
    fun `dragging works with two pages`() {
        show(2)
        val (a, b) = pages.toList()
        dragLater(1)
        compose.runOnIdle { assertEquals(listOf(b, a), pages.toList()) }
    }

    @Test
    fun `the first of fifty pages can be dragged later`() {
        show(50)
        val before = pages.toList()
        dragLater(1)
        compose.runOnIdle {
            assertEquals(50, pages.size)
            assertEquals(listOf(before[1], before[0]), pages.take(2))
            assertEquals(before.drop(2), pages.drop(2))
        }
    }

    @Test
    fun `a thumbnail swiped up is removed with a message and Undo puts it back where it was`() {
        show(3)
        val (a, b, c) = pages.toList()
        swipeUp(2)
        compose.waitForIdle()
        assertEquals(listOf(a, c), pages.toList())
        // The page that was showing still shows.
        assertEquals(0, index)
        compose.onNode(hasText(app.getString(R.string.scan_status_page_removed, 2))).assertExists()
        compose.onNode(hasText(app.getString(R.string.common_undo)) and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals(listOf(a, b, c), pages.toList())
    }

    @Test
    fun `a save takes the Undo of a removed page away, as the page would not be in the saved document`() {
        show(3)
        val (a, _, c) = pages.toList()
        swipeUp(2)
        compose.waitForIdle()
        val undo = hasText(app.getString(R.string.common_undo)) and hasClickAction()
        compose.onNode(undo).assertExists()
        compose.runOnIdle { processing = true }
        compose.waitForIdle()
        compose.onNode(undo).assertDoesNotExist()
        assertEquals(listOf(a, c), pages.toList())
    }

    @Test
    fun `a thumbnail whose swipe is cut short by a save goes back to its place`() {
        show(3)
        val at = thumb(2).fetchSemanticsNode().positionInRoot.y
        thumb(2).performTouchInput { down(center); repeat(5) { moveBy(Offset(0f, -20f)) } }
        compose.waitForIdle()
        assertTrue("the thumbnail follows the finger", thumb(2).fetchSemanticsNode().positionInRoot.y < at - 10f)
        compose.runOnIdle { processing = true }
        compose.waitForIdle()
        assertEquals(at, thumb(2).fetchSemanticsNode().positionInRoot.y, 0.5f)
        assertEquals(3, pages.size)
    }

    @Test
    fun `a short swipe up removes nothing`() {
        show(3)
        val before = pages.toList()
        thumb(2).performTouchInput { down(center); repeat(3) { moveBy(Offset(0f, -20f)) }; up() }
        compose.waitForIdle()
        assertEquals(before, pages.toList())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `remove page is a screen reader action and removes that page`() {
        show(3)
        val (a, b, _) = pages.toList()
        thumb(3).performCustomAccessibilityActionWithLabel(app.getString(R.string.tools_page_remove))
        compose.waitForIdle()
        assertEquals(listOf(a, b), pages.toList())
        compose.onNode(hasText(app.getString(R.string.scan_status_page_removed, 3))).assertExists()
    }

    @Test
    fun `the last page left cannot be swiped away`() {
        show(1)
        val before = pages.toList()
        swipeUp(1)
        compose.waitForIdle()
        assertEquals(before, pages.toList())
        val actions = thumb(1).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        assertFalse("no Remove page action on the only page: $actions", app.getString(R.string.tools_page_remove) in actions)
    }

    @Test
    fun `double-tap zooms the page and a second double-tap returns to fit`() {
        show(3, real = true)
        assertEquals(1f, zoomScale(), 0.001f)
        zoomBox().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        assertEquals(2.5f, zoomScale(), 0.001f)
        zoomBox().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        assertEquals(1f, zoomScale(), 0.001f)
    }

    @Test
    fun `a swipe does not turn the page while zoomed and does at fit and the next page opens at fit`() {
        show(3, real = true)
        zoomBox().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        zoomBox().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals("zoomed: the swipe pans", 0, index)
        assertEquals(2.5f, zoomScale(), 0.001f)
        zoomBox().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        zoomBox().performTouchInput { swipeLeft() }
        compose.waitUntil(10_000) { index == 1 }
        waitForPage()
        assertEquals("at fit: the swipe turns the page", 1, index)
        assertEquals(1f, zoomScale(), 0.001f)
    }

    @Test
    fun `the Save step's preview zooms and its pager only turns the page at fit`() {
        show(3, real = true)
        compose.onNode(hasTestTag(REVIEW_SUMMARY_LINE_TAG), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        fun shows(n: Int) = compose.onAllNodes(hasText(app.getString(R.string.viewer_page_of, n, 3))).fetchSemanticsNodes().isNotEmpty()
        assertTrue(shows(1))
        zoomBox().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        assertEquals(2.5f, zoomScale(), 0.001f)
        zoomBox().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertTrue("zoomed: still page 1", shows(1))
        zoomBox().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        assertEquals(1f, zoomScale(), 0.001f)
        zoomBox().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertTrue("at fit: the pager turned to page 2", shows(2))
    }

    // ---- where the strip and its tips sit -------------------------------------------------------------------------

    private fun DpRect.h() = bottom - top
    private fun DpRect.w() = right - left

    private fun checkStripLayout() {
        show(12, real = true, tips = true)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val page = bounds(REVIEW_PAGE_AREA_TAG)
        val actions = bounds(REVIEW_ACTION_ROW_TAG)
        val thumbs = (1..4).map { thumb(it).getUnclippedBoundsInRoot() }
        thumbs.forEach { t ->
            assertTrue("thumbnail $t is a 48 dp target", t.w() >= 48.dp && t.h() >= 48.dp)
            assertEquals("thumbnail height is fixed", 56f, t.h().value, 0.5f)
            assertTrue("thumbnail $t inside the screen $root", t.left >= root.left - 0.5.dp && t.right <= root.right + 0.5.dp)
            assertTrue("thumbnail $t under the page $page and over the actions $actions", t.top >= page.bottom - 0.5.dp && t.bottom <= actions.top + 0.5.dp)
        }
        thumbs.zipWithNext().forEach { (l, r) -> assertTrue("thumbnails do not overlap: $l $r", l.right <= r.left + 0.5.dp) }
        assertTrue("the page keeps a real height with the strip under it: $page", page.h() >= 180.dp)
        // Both tips, one after the other, whole, inside the page area and so clear of the thumbnails.
        listOf(R.string.scan_tip_review_reorder, R.string.scan_tip_review_swipe_remove).forEach { text ->
            compose.waitUntil(5_000) { compose.onAllNodes(hasText(app.getString(text))).fetchSemanticsNodes().isNotEmpty() }
            val tip = bounds(SCAN_TIP_TAG)
            assertTrue("tip $tip inside the page area $page", tip.left >= page.left - 0.5.dp && tip.right <= page.right + 0.5.dp && tip.top >= page.top - 0.5.dp)
            assertTrue("tip $tip clear of the thumbnails ${thumbs[0]}", tip.bottom <= thumbs[0].top + 0.5.dp)
            assertTrue("Got it is a 48 dp target", bounds(SCAN_TIP_GOT_IT_TAG).h() >= 48.dp)
            compose.onNode(hasTestTag(SCAN_TIP_GOT_IT_TAG), useUnmergedTree = true).performClick()
            compose.waitForIdle()
        }
        assertFalse("each tip shows once", exists(SCAN_TIP_TAG))
        assertFalse(FirstRunHints.isUnseen(app, "scan_tip_review_swipe_remove"))
        // The gestures still work with the strip scrolled to its start, in this size and language.
        val before = pages.toList()
        swipeUp(2)
        compose.waitForIdle()
        assertEquals(before - before[1], pages.toList())
    }

    @Test fun stripLayoutAt360x640() { FirstRunHints.reset(app); checkStripLayout() }

    @Test @Config(fontScale = 2.0f) fun stripLayoutAt200PercentText() { FirstRunHints.reset(app); checkStripLayout() }

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun stripLayoutInTamil() { FirstRunHints.reset(app); checkStripLayout() }

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2.0f) fun stripLayoutInTamilAt200PercentText() { FirstRunHints.reset(app); checkStripLayout() }

    /** The system takes the touch (a system gesture, the palm) with the thumbnail far enough up to go: nobody let go. */
    @Test
    fun `a swipe whose touch is cancelled removes nothing and the thumbnail goes back`() {
        show(3)
        val before = pages.toList()
        val place = thumb(2).fetchSemanticsNode().positionInRoot
        thumb(2).performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(0f, -20f)) }
            cancel()
        }
        compose.waitForIdle()
        assertEquals(before, pages.toList())
        compose.onNode(hasText(app.getString(R.string.scan_status_page_removed, 2))).assertDoesNotExist()
        assertEquals(place, thumb(2).fetchSemanticsNode().positionInRoot)
        // The next swipe still works.
        swipeUp(2)
        compose.waitForIdle()
        assertEquals(before - before[1], pages.toList())
    }
}
