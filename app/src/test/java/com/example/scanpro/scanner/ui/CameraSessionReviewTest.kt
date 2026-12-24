package com.example.scanpro.scanner.ui

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.prefs.ScannerPrefs
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PenInk
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.readSessionReviewState
import com.example.scanpro.scanner.writeSessionReviewState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * R332 (r1_bugs B4/S16): a scan picked up again (Continue, Undo after Discard) gets back each page's outline, look and
 * adjustments and the scan's mode, name and folder, as the camera left them.
 */
@RunWith(RobolectricTestRunner::class)
class CameraSessionReviewTest {
    @get:Rule val temp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var prefs: ScannerPrefs

    @Before
    fun clearPrefs() {
        context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = ScannerPrefs(context)
    }

    private val quad = CropQuad(NormalizedPoint(0.2f, 0.1f), NormalizedPoint(0.8f, 0.1f), NormalizedPoint(0.8f, 0.9f), NormalizedPoint(0.2f, 0.9f))

    @Test
    fun `the review edits written by one camera screen come back on the next`() {
        val dir = temp.newFolder("session")
        val pages = listOf("raw_1.jpg", "id_2.jpg", "raw_3.jpg").map { Uri.fromFile(File(dir, it).apply { writeText(it) }) }
        val inked = PageAdjustments(brightness = 0.1f, penInk = PenInk.BOTH)
        val before = CameraScannerState(prefs, initialMode = ScanMode.ID_CARD.name).apply {
            documentName = "Passport"
            documentFolder = "Travel"
            idKind = IdCardKind.ONE_SIDE
            idComposite = pages[1].toString()
            bookLayout = 2
        }
        val state = sessionReviewStateOf(
            pages,
            quads = mapOf(pages[0].toString() to quad),
            filters = mapOf(pages[2].toString() to PageFilter.ORIGINAL),
            adjustments = mapOf(pages[0].toString() to inked),
            scanState = before,
            sessionFilter = PageFilter.entries.last(),
            fallbackFilter = PageFilter.ORIGINAL,
            fallbackAdjustments = PageAdjustments(enhance = false),
        )
        assertTrue(writeSessionReviewState(dir, state))

        // The app was closed; the scan is picked up again (the photos keep their file names).
        val review = readSessionReviewState(dir)!!
        assertEquals(ScanMode.ID_CARD, review.mode)
        val resumed = sessionPhotosUris(dir, pages)
        assertEquals(mapOf(pages[0].toString() to quad), resumedPageValues(resumed, review) { it.quad })
        assertEquals(mapOf(pages[2].toString() to PageFilter.ORIGINAL), resumedPageValues(resumed, review) { it.filter })
        assertEquals(PenInk.BOTH, resumedPageValues(resumed, review) { it.adjustments }[pages[0].toString()]!!.penInk)
        assertEquals(PageFilter.entries.last(), review.sessionFilter)

        val after = CameraScannerState(prefs, initialMode = review.mode!!.name)
        applyResumedReview(after, review, resumed)
        assertEquals(ScanMode.ID_CARD, after.scanMode)
        assertEquals("Passport", after.documentName)
        assertEquals("Travel", after.documentFolder)
        assertEquals(IdCardKind.ONE_SIDE, after.idKind)
        assertEquals(pages[1].toString(), after.idComposite)
        assertEquals(2, after.bookLayout)
        // The mode's introduction is not shown over the review of a scan taken in that mode already.
        after.offerIntro()
        assertEquals(null, after.introMode)
    }

    @Test
    fun `a two-sided ID card picked up again knows how it lies on its page`() {
        val dir = temp.newFolder("session")
        val pages = listOf(Uri.fromFile(File(dir, "id_1.jpg").apply { writeText("page") }))
        val sheet = IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.FILL, copies = 2, edges = false)
        val before = CameraScannerState(prefs, initialMode = ScanMode.ID_CARD.name).apply { idSheet = sheet }
        fun kept() = sessionReviewStateOf(
            pages, emptyMap(), emptyMap(), emptyMap(), before, sessionFilter = null, fallbackFilter = null, fallbackAdjustments = null
        )
        // The sides are out again (one is being shot again): there is no page to describe.
        assertEquals(null, kept().idSheet)
        before.idComposite = pages[0].toString()
        assertTrue(writeSessionReviewState(dir, kept()))
        val after = CameraScannerState(prefs, initialMode = ScanMode.ID_CARD.name)
        applyResumedReview(after, readSessionReviewState(dir)!!, pages)
        assertEquals(pages[0].toString(), after.idComposite)
        assertEquals(sheet, after.idSheet)
        // A layout this version cannot read is left out, and the rest still comes back.
        val other = CameraScannerState(prefs, initialMode = ScanMode.ID_CARD.name)
        applyResumedReview(other, kept().copy(idSheet = "ROUND|FILL|2"), pages)
        assertEquals(null, other.idSheet)
        assertEquals(pages[0].toString(), other.idComposite)
    }

    @Test
    fun `a scan picked up again keeps its format, Images or PDF`() {
        val dir = temp.newFolder("session")
        val pages = listOf(Uri.fromFile(File(dir, "raw_1.jpg").apply { writeText("page") }))
        fun resumedAsImages(kept: Boolean?, remembered: Boolean): Boolean {
            val before = CameraScannerState(prefs, initialMode = ScanMode.DOCUMENT.name).apply { saveAsImages = kept == true }
            val state = sessionReviewStateOf(
                pages, emptyMap(), emptyMap(), emptyMap(), before, sessionFilter = null, fallbackFilter = null, fallbackAdjustments = null
            )
            assertTrue(writeSessionReviewState(dir, if (kept == null) state.copy(saveAsImages = null) else state))
            val after = CameraScannerState(prefs, initialMode = ScanMode.DOCUMENT.name)
            applyResumedReview(after, readSessionReviewState(dir)!!, pages, rememberedSaveAsImages = remembered)
            return after.saveAsImages
        }
        // The scan's own choice wins over the one remembered from another scan.
        assertEquals(true, resumedAsImages(kept = true, remembered = false))
        assertEquals(false, resumedAsImages(kept = false, remembered = true))
        // Kept by a version that did not write the format: the remembered one, as on a new scan.
        assertEquals(true, resumedAsImages(kept = null, remembered = true))
        assertEquals(false, resumedAsImages(kept = null, remembered = false))
    }

    @Test
    fun `a session without the file resumes as before`() {
        val dir = temp.newFolder("session")
        val pages = listOf(Uri.fromFile(File(dir, "raw_1.jpg")))
        assertEquals(emptyMap<String, CropQuad>(), resumedPageValues(pages, readSessionReviewState(dir)) { it.quad })
    }

    private fun sessionPhotosUris(dir: File, pages: List<Uri>) = pages.map { Uri.fromFile(File(dir, it.lastPathSegment!!)) }
}
