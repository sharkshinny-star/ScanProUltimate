package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfToolsEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The organiser's preview: moves, turns and removals on the shared list, how they undo, and that the PDF written is the
 * preview's pages in its order with its turns (a PDFBox round trip, no OpenCV). Each page's width tells which page it is.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OrganizerPreviewStateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    private fun pages(n: Int) = (0 until n).map { ThumbnailPageModel(it) }
    private fun ids(list: List<ThumbnailPageModel>) = list.map { it.index }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "organizer-preview-test").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun movingAPageUpOrDownSwapsItWithItsNeighbourAndStopsAtTheEnds() {
        val start = pages(4)
        assertEquals(listOf(1, 0, 2, 3), ids(movePageBy("organize", start, 1, -1)))
        assertEquals(listOf(0, 2, 1, 3), ids(movePageBy("organize", start, 1, 1)))
        assertEquals(ids(start), ids(movePageBy("organize", start, 0, -1)))
        assertEquals(ids(start), ids(movePageBy("organize", start, 3, 1)))
    }

    @Test
    fun aMoveStepsOverRemovedPagesSoThePreviewAndTheListAgree() {
        val start = keepPage(pages(4), 1, kept = false) // 0, (1), 2, 3
        val moved = movePageBy("organize", start, 2, -1) // 2 goes before 0
        assertEquals(listOf(2, 1, 0, 3), ids(moved))
        assertEquals(listOf(2, 0, 3), ids(resultOf("organize", moved)))
    }

    @Test
    fun turningIsInQuartersBothWaysAndWrapsAround() {
        var list = pages(2)
        list = turnPageBy(list, 0, 1)
        assertEquals(90, list[0].rotation)
        list = turnPageBy(turnPageBy(list, 0, -1), 0, -1)
        assertEquals(270, list[0].rotation)
        assertEquals(0, list[1].rotation)
    }

    @Test
    fun movedBadgesNameWhereAPageWasAndIgnoreShiftsFromRemovals() {
        val moved = movePageBy("organize", pages(5), 4, -1) // 0 1 2 4 3
        assertEquals(mapOf(4 to 5, 3 to 4), movedFrom(resultOf("organize", moved)))
        // Removing page 0 only shifts the others up: nothing moved.
        assertTrue(movedFrom(resultOf("organize", keepPage(pages(3), 0, kept = false))).isEmpty())
    }

    @Test
    fun removedPagesComeBackWithRestoreAndUndoStepsBackThroughTheStack() {
        // The organiser records the list before each change and Undo puts the last one back.
        val stack = mutableListOf<List<ThumbnailPageModel>>()
        var now = pages(3)
        fun change(next: List<ThumbnailPageModel>) { stack.add(now); now = next }
        change(keepPage(now, 1, kept = false))
        assertEquals(listOf(0, 2), ids(resultOf("organize", now)))
        assertEquals(listOf(1), ids(removedOf("organize", now)))
        change(keepPage(now, 1, kept = true)) // Restore
        assertEquals(listOf(0, 1, 2), ids(resultOf("organize", now)))
        change(movePageBy("organize", now, 0, 1))
        now = stack.removeLast() // Undo the move
        now = stack.removeLast() // Undo the restore: page 1 is removed again
        assertEquals(listOf(0, 2), ids(resultOf("organize", now)))
    }

    @Test
    fun eachToolOffersOnlyWhatItCanSave() {
        assertEquals(PreviewCapabilities(canMove = true, canRotate = true, canRemove = true), previewCapabilitiesFor("organize"))
        assertEquals(PreviewCapabilities(canMove = false, canRotate = true, canRemove = false), previewCapabilitiesFor("rotate"))
        assertEquals(PreviewCapabilities(canMove = false, canRotate = false, canRemove = true), previewCapabilitiesFor("delete"))
        // Rotate keeps every page whatever its tick; the others keep the ticked ones.
        assertEquals(3, resultOf("rotate", pages(3).map { it.copy(selected = false) }).size)
        assertEquals(0, resultOf("delete", pages(3).map { it.copy(selected = false) }).size)
    }

    @Test
    fun theSavedPdfIsThePreviewsPagesInItsOrderWithItsTurns() {
        val source = pdf("source.pdf", listOf(100f, 200f, 300f, 400f, 500f))
        var list = pages(5)
        list = movePageBy("organize", list, 4, -1)   // 0 1 2 4 3
        list = movePageBy("organize", list, 4, -1)   // 0 1 4 2 3
        list = turnPageBy(list, 2, 1)                // page 2 turned a quarter clockwise
        list = keepPage(list, 1, kept = false)       // page 1 removed
        val preview = resultOf("organize", list)
        val out = File(dir, "out.pdf")
        runBlocking { PdfToolsEngine.organizePages(context, source, pageSpecsOf("organize", list), out) }
        PDDocument.load(out).use { doc ->
            assertEquals(preview.size, doc.numberOfPages)
            preview.forEachIndexed { position, page ->
                val saved = doc.getPage(position)
                assertEquals("page ${position + 1} is the preview's", (page.index + 1) * 100, saved.mediaBox.width.toInt())
                assertEquals("page ${position + 1} turn", page.rotation, saved.rotation)
            }
        }
        assertEquals(listOf(0, 4, 2, 3), ids(preview))
    }

    @Test
    fun deletingPagesWritesTheRemainingPagesInOrder() {
        val source = pdf("delete.pdf", listOf(100f, 200f, 300f))
        val list = keepPage(pages(3), 0, kept = false)
        val out = File(dir, "deleted.pdf")
        runBlocking { PdfToolsEngine.organizePages(context, source, pageSpecsOf("delete", list), out) }
        PDDocument.load(out).use { doc ->
            assertEquals(listOf(200, 300), (0 until doc.numberOfPages).map { doc.getPage(it).mediaBox.width.toInt() })
        }
    }

    private fun pdf(name: String, widths: List<Float>): Uri {
        val file = File(dir, name)
        PDDocument().use { d -> widths.forEach { d.addPage(PDPage(PDRectangle(it, 100f))) }; d.save(file) }
        return Uri.fromFile(file)
    }
}
