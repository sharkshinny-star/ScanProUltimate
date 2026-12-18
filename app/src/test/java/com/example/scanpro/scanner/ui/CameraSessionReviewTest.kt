package com.example.scanpro.scanner.ui

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.prefs.ScannerPrefs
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
    fun `a session without the file resumes as before`() {
        val dir = temp.newFolder("session")
        val pages = listOf(Uri.fromFile(File(dir, "raw_1.jpg")))
        assertEquals(emptyMap<String, CropQuad>(), resumedPageValues(pages, readSessionReviewState(dir)) { it.quad })
    }

    private fun sessionPhotosUris(dir: File, pages: List<Uri>) = pages.map { Uri.fromFile(File(dir, it.lastPathSegment!!)) }
}
