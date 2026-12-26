package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PenInk
import com.example.scanpro.model.ScanMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** R332: the review edits kept beside a session's page order. */
class SessionReviewStateTest {
    @get:Rule val temp = TemporaryFolder()

    private val quad = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.12f), NormalizedPoint(0.88f, 0.9f), NormalizedPoint(0.12f, 0.85f))
    private val inked = PageAdjustments(brightness = 0.2f, contrast = 1.3f, removeShadows = true, penInk = PenInk.entries.last())

    private val full = SessionReviewState(
        pages = linkedMapOf(
            "raw_1.jpg" to SessionPageReview(quad, PageFilter.entries.last(), inked),
            "raw_2.jpg" to SessionPageReview(filter = PageFilter.ORIGINAL),
            "raw_3.jpg" to SessionPageReview(),
        ),
        mode = ScanMode.BOOK,
        name = "Lease",
        folder = "Home/Bills",
        sessionFilter = PageFilter.ORIGINAL,
        fallbackFilter = PageFilter.entries.last(),
        fallbackAdjustments = PageAdjustments(brightness = 0.1f),
        idKind = "PASSPORT",
        idComposite = "id_1.jpg",
        idSheet = "SIDE_BY_SIDE|FILL|2",
        bookLayout = 2,
        bookHalves = listOf("raw_2.jpg", "raw_3.jpg"),
        saveAsImages = true,
    )

    @Test
    fun `every field survives a write and a read, pen ink included`() {
        val dir = temp.newFolder("s")
        assertTrue(writeSessionReviewState(dir, full.copy(googlePages = listOf("raw_1.jpg"))))
        assertEquals(listOf("raw_1.jpg"), readSessionReviewState(dir)?.googlePages)
        assertTrue(writeSessionReviewState(dir, full))
        assertEquals(full, readSessionReviewState(dir))
        assertEquals(inked.penInk, readSessionReviewState(dir)!!.pages["raw_1.jpg"]!!.adjustments!!.penInk)
    }

    @Test
    fun `PDF picked by hand is kept apart from a file without a format`() {
        assertEquals(false, SessionReviewState.fromJson(full.copy(saveAsImages = false).toJson())!!.saveAsImages)
        assertNull(SessionReviewState.fromJson(full.copy(saveAsImages = null).toJson())!!.saveAsImages)
        assertNull(SessionReviewState.fromJson("""{"saveAsImages":"yes","pages":{}}""")!!.saveAsImages)
    }

    @Test
    fun `the write is atomic and leaves no temporary file`() {
        val dir = temp.newFolder("s")
        writeSessionReviewState(dir, full)
        writeSessionReviewState(dir, full.copy(name = "Second"))
        assertEquals("Second", readSessionReviewState(dir)!!.name)
        assertFalse(File(dir, "$SESSION_REVIEW_STATE.tmp").exists())
    }

    @Test
    fun `a session folder that is gone is never brought back`() {
        val gone = File(temp.root, "gone")
        assertFalse(writeSessionReviewState(gone, full))
        assertFalse(gone.exists())
    }

    @Test
    fun `no pages removes the file, and an old session without it reads as nothing`() {
        val dir = temp.newFolder("s")
        writeSessionReviewState(dir, full)
        assertTrue(writeSessionReviewState(dir, SessionReviewState()))
        assertFalse(File(dir, SESSION_REVIEW_STATE).exists())
        assertNull(readSessionReviewState(dir))
    }

    @Test
    fun `unknown fields, a newer version and missing fields are tolerated`() {
        val raw = """{"version":7,"future":{"x":1},"mode":"DOCUMENT","pages":{"a.jpg":{"filter":"ORIGINAL","later":true},"b.jpg":{}}}"""
        val state = SessionReviewState.fromJson(raw)!!
        assertEquals(ScanMode.DOCUMENT, state.mode)
        assertEquals(PageFilter.ORIGINAL, state.pages["a.jpg"]!!.filter)
        assertEquals(SessionPageReview(), state.pages["b.jpg"])
        assertNull(state.name); assertNull(state.folder); assertNull(state.bookLayout)
    }

    @Test
    fun `broken values are left out instead of becoming something else`() {
        val raw = """{"mode":"NO_SUCH_MODE","bookLayout":9,"pages":{"../x.jpg":{"filter":"ORIGINAL"},"a.jpg":{"crop":{"tl":{"x":0.1,"y":0.1}},"filter":"NOPE","adjustments":"x"}}}"""
        val state = SessionReviewState.fromJson(raw)!!
        assertNull(state.mode)
        assertNull(state.bookLayout)
        assertEquals(setOf("a.jpg"), state.pages.keys)
        assertEquals(SessionPageReview(), state.pages["a.jpg"])
        assertNull(SessionReviewState.fromJson("not json"))
    }

    @Test
    fun `a damaged file resumes as before`() {
        val dir = temp.newFolder("s")
        File(dir, SESSION_REVIEW_STATE).writeText("{\"pages\":")
        assertNull(readSessionReviewState(dir))
    }
}
