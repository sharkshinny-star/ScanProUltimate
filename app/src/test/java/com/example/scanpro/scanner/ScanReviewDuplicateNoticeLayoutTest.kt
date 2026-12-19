package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.ScanReviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R153: the real review screen shows a bounded Keep/Remove notice for a page that repeats an earlier one, and never deletes unasked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewDuplicateNoticeLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val pages = mutableStateListOf<Uri>()

    /** A page with a few dark bars; [seed] moves them. */
    private fun photo(name: String, seed: Int): Uri {
        val bmp = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(245, 245, 245))
        val p = Paint().apply { color = Color.rgb(30, 30, 30) }
        val rnd = java.util.Random(seed.toLong())
        for (i in 0 until 14) { val t = 20f + i * 26f; val l = 20f + rnd.nextInt(60); c.drawRect(l, t, l + 40f + rnd.nextInt(180), t + 10f, p) }
        val file = folder.newFile("$name.jpg")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return Uri.fromFile(file)
    }

    private fun show(vararg seeds: Int, index: Int = seeds.lastIndex) {
        pages.clear()
        seeds.forEachIndexed { i, seed -> pages += photo("p$i", seed) }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = pages,
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = index, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}
                )
            }
        }
        compose.waitForIdle()
    }

    private val notice get() = app.getString(R.string.scan_duplicate_notice, 3, 1)

    // 2026-12-17: a repeat shows as the chip "Duplicate?" in the top bar; its sheet has the sentence, Keep and Remove.
    private val chipTag = com.example.scanpro.scanner.ui.REVIEW_NOTE_CHIP_TAG
    private fun chipNodes() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true)
    private fun waitForChip() = compose.waitUntil(10_000) { chipNodes().fetchSemanticsNodes().isNotEmpty() }
    private fun waitForNotice() {
        waitForChip()
        compose.onNode(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(notice).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun repeatedPageShowsABoundedChipWhoseSheetHasTheNoticeAndSaveStaysOnScreen() {
        show(1, 2, 1)
        waitForChip()
        val chip = compose.onNode(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("chip $chip", chip.right - chip.left <= 240.dp && chip.bottom - chip.top <= 40.dp)
        compose.onAllNodesWithText(notice).assertCountEquals(0)
        compose.onNodeWithText(app.getString(R.string.scan_duplicate_chip), useUnmergedTree = true).assertExists()
        waitForNotice()
        val b = compose.onNodeWithText(notice).getUnclippedBoundsInRoot()
        val keep = compose.onNode(hasText(app.getString(R.string.scan_quality_keep_as_is)) and hasClickAction()).getUnclippedBoundsInRoot()
        val remove = compose.onNode(hasText(app.getString(R.string.scan_duplicate_remove)) and hasClickAction()).getUnclippedBoundsInRoot()
        assertTrue("notice $b", b.right - b.left <= 360.dp && b.bottom - b.top <= 120.dp)
        assertTrue("buttons $keep $remove", keep.bottom - keep.top >= 47.5.dp && remove.bottom - remove.top >= 47.5.dp && remove.right <= 360.dp)
        // Keep takes the chip away for this page.
        compose.onNode(hasText(app.getString(R.string.scan_quality_keep_as_is)) and hasClickAction()).performClick()
        compose.waitUntil(5_000) { chipNodes().fetchSemanticsNodes().isEmpty() }
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val save = compose.onNode(hasText(app.getString(R.string.scan_review_save_all, 3), substring = true) and hasClickAction()).getUnclippedBoundsInRoot()
        assertTrue("Save $save outside $root", save.bottom <= root.bottom && save.right <= root.right)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun chipAndNoticeStayBoundedAtLargeFont() {
        show(1, 2, 1)
        waitForChip()
        val chip = compose.onNode(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("chip $chip", chip.right - chip.left <= 260.dp && chip.bottom - chip.top <= 40.dp)
        waitForNotice()
        val b = compose.onNodeWithText(notice).getUnclippedBoundsInRoot()
        assertTrue("notice $b", b.right - b.left <= 360.dp && b.bottom - b.top <= 300.dp)
    }

    // UI standards pass 2026-12-11: Remove takes the page out at once and offers Undo (no confirmation while other
    // pages are left); Undo puts it back where it was, and its photo is still there.
    @Test
    fun removeOffersUndoWhichPutsThePageBack() {
        show(1, 2, 1)
        waitForNotice()
        val third = pages[2]
        compose.onNode(hasText(app.getString(R.string.scan_duplicate_remove)) and hasClickAction()).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.scan_review_delete_confirm)).assertCountEquals(0)
        assertEquals(2, pages.size)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.common_undo)).fetchSemanticsNodes().isNotEmpty() }
        // The message names the page that went (2026-12-19).
        compose.onNodeWithText(app.getString(R.string.scan_status_page_removed, 3)).assertExists()
        compose.onNode(hasText(app.getString(R.string.common_undo)) and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals(3, pages.size)
        assertEquals(third, pages[2])
        assertTrue("the photo is kept until the Undo time is over", java.io.File(third.path!!).exists())
    }

    // Without Undo the message goes after its time and only then is the photo deleted.
    @Test
    fun removeWithoutUndoDeletesThePhotoWhenTheMessageGoes() {
        show(1, 2, 1)
        waitForNotice()
        val third = pages[2]
        compose.onNode(hasText(app.getString(R.string.scan_duplicate_remove)) and hasClickAction()).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.common_undo)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(java.io.File(third.path!!).exists())
        compose.mainClock.advanceTimeBy(15_000)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.common_undo)).fetchSemanticsNodes().isEmpty() }
        val deadline = System.currentTimeMillis() + 5_000
        while (java.io.File(third.path!!).exists() && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertTrue("photo deleted after the message went", !java.io.File(third.path!!).exists())
        assertEquals(2, pages.size)
    }

    // S11 (R1-c): the Delete button itself removes the page at once with no question; the photo exists while Undo shows
    // and is gone after the message ends.
    @Test
    fun deleteButtonRemovesAtOnceAndKeepsThePhotoOnlyWhileUndoShows() {
        show(1, 2, 3, index = 1)
        val second = pages[1]
        compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_ACTION_DELETE_TAG)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.common_undo)).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(app.getString(R.string.scan_review_delete_confirm)).assertCountEquals(0)
        assertEquals(2, pages.size)
        assertTrue("photo still there while Undo shows", java.io.File(second.path!!).exists())
        compose.mainClock.advanceTimeBy(15_000)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.common_undo)).fetchSemanticsNodes().isEmpty() }
        val deadline = System.currentTimeMillis() + 5_000
        while (java.io.File(second.path!!).exists() && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertTrue("photo gone after Undo time", !java.io.File(second.path!!).exists())
    }

    // The last page still asks first: removing it closes the review, which cannot be undone.
    @Test
    fun theLastPageStillAsksFirst() {
        show(1)
        compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_ACTION_DELETE_TAG)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.scan_review_delete_confirm)).assertExists()
        assertEquals(1, pages.size)
    }

    @Test
    fun differentPagesShowNoNotice() {
        show(1, 2, 3)
        compose.waitForIdle()
        Thread.sleep(1_500)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.scan_duplicate_notice, 3, 1)).assertCountEquals(0)
        compose.onAllNodesWithText(app.getString(R.string.scan_duplicate_notice, 3, 2)).assertCountEquals(0)
        chipNodes().assertCountEquals(0)
    }
}
