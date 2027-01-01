package com.example.scanpro.scanner.ui

import android.content.Context
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.prefs.ScannerPrefs
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.model.ScanMode
import kotlinx.coroutines.launch
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** C3: the camera screen's state holder: its operations and what it saves across rotation and process death. */
@RunWith(RobolectricTestRunner::class)
class CameraScannerStateTest {

    private val scope = SaverScope { true }
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var prefs: ScannerPrefs

    @Before
    fun clearPrefs() {
        context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = ScannerPrefs(context)
    }

    private fun newState() = CameraScannerState(prefs)

    private fun roundTrip(state: CameraScannerState, fresh: () -> CameraScannerState = { newState() }): CameraScannerState {
        val saver: Saver<CameraScannerState, Any> = CameraScannerState.saver(fresh)
        val saved = with(saver) { scope.save(state) }!!
        return saver.restore(saved)!!
    }

    @Test
    fun `a new screen starts idle, on the camera, in the folder Files was showing`() {
        val state = CameraScannerState(prefs, initialFolder = "Receipts")
        assertFalse(state.capturing)
        assertFalse(state.processing)
        assertFalse(state.completed)
        assertFalse(state.reviewing)
        assertEquals(0, state.reviewIndex)
        assertEquals(-1, state.retakeIndex)
        assertFalse(state.returnToReview)
        assertFalse(state.confirmQuit)
        assertEquals("", state.documentName)
        assertEquals("Receipts", state.documentFolder)
    }

    @Test
    fun `retaking means a retake index inside the pages`() {
        val state = newState()
        assertFalse(state.isRetaking(3))
        state.retakeIndex = 2
        assertTrue(state.isRetaking(3))
        assertFalse(state.isRetaking(2))
    }

    @Test
    fun `opening the review shows the page asked for`() {
        val state = newState()
        state.openReviewAt(4)
        assertTrue(state.reviewing)
        assertEquals(4, state.reviewIndex)
    }

    @Test
    fun `add page and back leave the review for the camera and come back on Done`() {
        val state = newState()
        state.openReviewAt(1)
        state.retakeIndex = 1
        state.leaveReviewForCamera()
        assertFalse(state.reviewing)
        assertTrue(state.returnToReview)
        assertEquals(-1, state.retakeIndex)
    }

    @Test
    fun `back while retaking drops the retake and shows the review`() {
        val state = newState()
        state.retakeIndex = 0
        state.backToReviewFromRetake()
        assertTrue(state.reviewing)
        assertEquals(-1, state.retakeIndex)
    }

    @Test
    fun `the page being retaken keeps its place when another is removed or put back (F293)`() {
        val state = newState()
        state.retakeIndex = 2
        state.shiftRetakeAfterRemoval(3)
        assertEquals(2, state.retakeIndex)
        state.shiftRetakeAfterRemoval(0)
        assertEquals(1, state.retakeIndex)
        state.shiftRetakeAfterInsert(0)
        assertEquals(2, state.retakeIndex)
        state.shiftRetakeAfterInsert(3)
        assertEquals(2, state.retakeIndex)
        state.shiftRetakeAfterRemoval(2)
        assertEquals(-1, state.retakeIndex)
        // No retake: an Undo leaves it at none.
        state.shiftRetakeAfterInsert(0)
        assertEquals(-1, state.retakeIndex)
    }

    /** F886: with a book spread cut in two, Retake and the review were one page off for every page behind it. */
    @Test
    fun `what points at a page stays on it when a spread before it becomes two pages`() {
        val state = newState()
        state.retakeIndex = 3
        state.reviewIndex = 3
        state.shiftAfterSplit(3) // the page itself: its first half
        assertEquals(3 to 3, state.retakeIndex to state.reviewIndex)
        state.shiftAfterSplit(1)
        assertEquals(4 to 4, state.retakeIndex to state.reviewIndex)
        state.shiftAfterSplit(6)
        assertEquals(4 to 4, state.retakeIndex to state.reviewIndex)
        state.retakeIndex = -1
        state.shiftAfterSplit(0)
        assertEquals(-1 to 5, state.retakeIndex to state.reviewIndex)
    }

    /** F886: Done straight after the last Book shot saved the spread as one uncut page. */
    @Test
    fun `Done waits for the spreads still being cut, and only for those of its pages`() = kotlinx.coroutines.test.runTest {
        val splits = SpreadSplits()
        val cut = kotlinx.coroutines.CompletableDeferred<Unit>()
        var joiningWhenCut = false
        val job = backgroundScope.launch { cut.await(); joiningWhenCut = splits.joining }
        splits.started("spread", job)
        assertFalse("a spread that was removed is nobody's page", splits.pending(listOf("other")))
        assertTrue(splits.pending(listOf("other", "spread")))
        var goesOn = false
        val done = launch { splits.join(listOf("other", "spread")); goesOn = true }
        testScheduler.runCurrent()
        assertTrue(splits.joining && !goesOn)
        cut.complete(Unit)
        done.join()
        assertTrue("the cut pages may land while Done waits", joiningWhenCut)
        assertTrue(goesOn && !splits.joining)
        assertFalse(splits.pending(listOf("spread")))
    }

    @Test
    fun `saves exactly the fields the screen kept in rememberSaveable`() {
        val state = CameraScannerState(prefs, initialFolder = "Work")
        val saved = with(CameraScannerState.saver { newState() }) { scope.save(state) }
        // mapSaver stores key, value, key, value…
        @Suppress("UNCHECKED_CAST")
        val keys = (saved as List<Any?>).filterIndexed { i, _ -> i % 2 == 0 }.toSet()
        assertEquals(CameraScannerState.SAVED_KEYS, keys)
    }

    @Test
    fun `the copies question, its answer and the page's layout survive a restart`() {
        val state = newState()
        state.askIdCopies(IdFinish.SAVE)
        // A second Done while it shows keeps the first.
        state.askIdCopies(IdFinish.REVIEW)
        val asking = roundTrip(state)
        assertEquals(IdFinish.SAVE, asking.idFinish)
        assertEquals(0, asking.idCopies)
        state.answerIdCopies(2)
        state.answerIdCopies(1) // a double tap: the first answer stands
        val sheet = IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.REAL, moved = mapOf(1 to (12.5f to 40f)), copies = 2, edges = false)
        state.idSheet = sheet
        val answered = roundTrip(state)
        assertEquals(2, answered.idCopies)
        assertEquals(sheet, answered.idSheet)
        assertFalse("an answer is not taken back", answered.closeIdCopies())
        assertEquals(IdFinish.SAVE, answered.endIdFinish())
        assertEquals(null, answered.idFinish)
        assertEquals(0, answered.idCopies)
    }

    @Test
    fun `closing the copies question leaves nothing to make`() {
        val state = newState()
        state.answerIdCopies(2)
        assertEquals("no question, no answer", 0, state.idCopies)
        state.askIdCopies(IdFinish.REVIEW)
        assertTrue(state.closeIdCopies())
        assertEquals(null, state.idFinish)
        assertEquals(0, state.idCopies)
    }

    @Test
    fun `rotation keeps the review, retake, name and folder and drops the in-flight flags`() {
        val state = CameraScannerState(prefs, initialFolder = "Work").apply {
            capturing = true
            processing = true
            completed = true
            openReviewAt(3)
            retakeIndex = 1
            returnToReview = true
            confirmQuit = true
            documentName = "Lease"
            documentFolder = "Home"
        }
        val restored = roundTrip(state)
        assertTrue(restored.reviewing)
        assertEquals(3, restored.reviewIndex)
        assertEquals(1, restored.retakeIndex)
        assertTrue(restored.returnToReview)
        assertTrue(restored.confirmQuit)
        assertEquals("Lease", restored.documentName)
        assertEquals("Home", restored.documentFolder)
        // These were plain `remember` before C3: a recreated screen starts them again.
        assertFalse(restored.capturing)
        assertFalse(restored.processing)
        assertFalse(restored.completed)
    }

    @Test
    fun `camera controls start from scanner_prefs, with HD on and grid, level and flash off`() {
        val fresh = newState()
        assertEquals(FlashMode.OFF, fresh.flashMode)
        assertEquals(DetectMode.MANUAL, fresh.detectMode)
        assertFalse(fresh.showGrid)
        assertFalse(fresh.showLevel)
        assertTrue(fresh.hdCapture)
        assertTrue(fresh.autoHintDue)
        assertTrue(fresh.hasFlash)
        assertTrue(fresh.hdOffered)
        assertFalse(fresh.frontCamera)
        assertEquals(1f, fresh.zoomRatio, 0f)
        assertEquals(0, fresh.exposureIndex)

        prefs.edit { putString("flash", "TORCH"); putBoolean("grid", true); putBoolean("level", true); putBoolean("hd", false); putBoolean(AUTO_HINT_SEEN, true) }
        val saved = newState()
        assertEquals(FlashMode.TORCH, saved.flashMode)
        assertTrue(saved.showGrid)
        assertTrue(saved.showLevel)
        assertFalse(saved.hdCapture)
        assertFalse(saved.autoHintDue)

        prefs.edit { putString("flash", "BRIGHT") }
        assertEquals(FlashMode.OFF, newState().flashMode)
    }

    @Test
    fun `switching flash, grid, level and detect mode is remembered between scans`() {
        val state = newState()
        state.setFlash(FlashMode.AUTO)
        state.toggleGrid()
        state.toggleLevel()
        state.changeDetectMode(DetectMode.AUTO)
        assertEquals(FlashMode.AUTO, state.flashMode)
        assertTrue(state.showGrid)
        assertTrue(state.showLevel)
        assertEquals("AUTO", prefs.getString("flash", null))
        assertTrue(prefs.getBoolean("grid", false))
        assertTrue(prefs.getBoolean("level", false))
        assertEquals("AUTO", prefs.getString("detect", null))
        state.toggleDetectEdges()
        assertEquals(DetectMode.NO_DETECT, state.detectMode)
        assertEquals("NO_DETECT", prefs.getString("detect", null))
        state.toggleDetectEdges()
        assertEquals(DetectMode.MANUAL, state.detectMode)
        state.toggleGrid()
        assertFalse(prefs.getBoolean("grid", true))
    }

    @Test
    fun `a flash the camera never answers goes off for this scan only`() {
        val state = newState()
        state.setFlash(FlashMode.ON)
        state.photoFlashOffForThisScan()
        assertEquals(FlashMode.OFF, state.flashMode)
        assertEquals(FlashMode.ON, newState().flashMode)
        // Torch picked while the photo was stuck: a steady light, not the photo flash.
        state.setFlash(FlashMode.TORCH)
        state.photoFlashOffForThisScan()
        assertEquals(FlashMode.TORCH, state.flashMode)
    }

    @Test
    fun `the Auto hint is marked seen once`() {
        val state = newState()
        state.markAutoHintSeen()
        assertFalse(state.autoHintDue)
        assertTrue(prefs.getBoolean(AUTO_HINT_SEEN, false))
        assertFalse(newState().autoHintDue)
    }

    @Test
    fun `moving the exposure slider stops the dark-room exposure (T71)`() {
        val state = newState()
        state.setExposureByUser(-2)
        assertTrue(state.exposureByUser)
        assertEquals(-2, state.exposureIndex)
    }

    @Test
    fun `a new install opens in Auto, saved once, and a later update cannot flip it`() {
        assertEquals(DetectMode.AUTO, firstDetectMode(prefs, freshInstall = true))
        assertEquals("AUTO", prefs.getString("detect", null))
        assertEquals(DetectMode.AUTO, firstDetectMode(prefs, freshInstall = false))
    }

    @Test
    fun `an update with no saved choice keeps Manual, and a saved choice is kept`() {
        assertEquals(DetectMode.MANUAL, firstDetectMode(prefs, freshInstall = false))
        assertEquals("MANUAL", prefs.getString("detect", null))
        prefs.edit { putString("detect", "NO_DETECT") }
        assertEquals(DetectMode.NO_DETECT, firstDetectMode(prefs, freshInstall = true, touchExploration = true))
        assertEquals("NO_DETECT", prefs.getString("detect", null))
    }

    @Test
    fun `rotation keeps flash, detect mode, the menu and the sliders panel and resets the camera readings`() {
        val state = newState().apply {
            flashMode = FlashMode.TORCH
            detectMode = DetectMode.NO_DETECT
            overflowOpen = true
            showAdjustments = true
            hasFlash = false
            hdOffered = false
            frontCamera = true
            zoomRatio = 2f
            maxZoomRatio = 4f
            exposureByUser = true
        }
        val restored = roundTrip(state)
        assertEquals(FlashMode.TORCH, restored.flashMode)
        assertEquals(DetectMode.NO_DETECT, restored.detectMode)
        assertTrue(restored.overflowOpen)
        assertTrue(restored.showAdjustments)
        assertTrue(restored.hasFlash)
        assertTrue(restored.hdOffered)
        assertFalse(restored.frontCamera)
        assertEquals(1f, restored.zoomRatio, 0f)
        assertEquals(1f, restored.maxZoomRatio, 0f)
        assertFalse(restored.exposureByUser)
    }

    @Test
    fun `the screen opens in the mode asked for, QR on Document's frames`() {
        assertEquals(ScanMode.DOCUMENT, newState().scanMode)
        assertFalse(newState().barcodeMode)
        val qr = CameraScannerState(prefs, initialMode = "QR")
        assertTrue(qr.barcodeMode)
        assertEquals(ScanMode.DOCUMENT, qr.scanMode)
        assertEquals(ScanMode.ID_CARD, CameraScannerState(prefs, initialMode = "ID_CARD").scanMode)
        assertEquals(ScanMode.BOOK, CameraScannerState(prefs, initialMode = "BOOK").scanMode)
        assertEquals(ScanMode.DOCUMENT, CameraScannerState(prefs, initialMode = "WHITEBOARD").scanMode)
    }

    @Test
    fun `mode tabs switch between the scan modes and QR`() {
        val state = CameraScannerState(prefs, initialMode = "QR")
        state.selectScanMode(ScanMode.BOOK)
        assertFalse(state.barcodeMode)
        assertEquals(ScanMode.BOOK, state.scanMode)
        state.selectQrMode()
        assertTrue(state.barcodeMode)
        assertEquals(ScanMode.DOCUMENT, state.scanMode)
    }

    @Test
    fun `page limit is one for a retake, two for both sides of an ID card until composed, else a hundred`() {
        val state = newState()
        assertEquals(100, state.pageLimit(retakeOfPage = null))
        assertEquals(1, state.pageLimit(retakeOfPage = 3))
        state.selectScanMode(ScanMode.ID_CARD)
        assertEquals(IdCardKind.BOTH_SIDES, state.idKind)
        assertEquals(2, state.pageLimit(retakeOfPage = null))
        state.idComposite = "file:///composite.jpg"
        // F1007: a card already on its page leaves room for both sides of the next one.
        assertEquals(3, state.pageLimit(retakeOfPage = null, cardsDone = 1))
        assertEquals(4, state.pageLimit(retakeOfPage = null, cardsDone = 2))
        assertEquals("never past the session's limit", com.example.scanpro.model.MAX_SCAN_SESSION_PAGES, state.pageLimit(retakeOfPage = null, cardsDone = 99))
        assertEquals(1, state.pageLimit(retakeOfPage = 0, cardsDone = 2))
        state.forgetCompositeIfRemoved("file:///other.jpg")
        assertEquals("file:///composite.jpg", state.idComposite)
        state.forgetCompositeIfRemoved("file:///composite.jpg")
        assertNull(state.idComposite)
        state.selectIdKind(IdCardKind.ONE_SIDE)
        assertEquals(1, state.pageLimit(retakeOfPage = null))
    }

    @Test
    fun `the ID card kind is remembered between scans`() {
        newState().selectIdKind(IdCardKind.PASSPORT)
        assertEquals("PASSPORT", prefs.getString("id_kind", null))
        assertEquals(IdCardKind.PASSPORT, newState().idKind)
    }

    @Test
    fun `book layout starts as two pages left first and the order swaps`() {
        val state = newState()
        assertEquals(1, state.bookLayout)
        state.swapBookOrder()
        assertEquals(2, state.bookLayout)
        state.chooseBookTwoPages()
        assertEquals(2, state.bookLayout)
        state.chooseBookOnePage()
        assertEquals(0, state.bookLayout)
        state.swapBookOrder()
        assertEquals(0, state.bookLayout)
        state.chooseBookTwoPages()
        assertEquals(1, state.bookLayout)
    }

    @Test
    fun `each mode's explainer shows once, ever`() {
        val state = newState()
        state.offerIntro()
        assertEquals("DOCUMENT", state.introMode)
        state.tryIntroSample()
        assertNull(state.introMode)
        assertTrue(state.trySample)
        state.offerIntro()
        assertNull(state.introMode)
        // A new screen after that does not show it again either.
        val later = newState()
        later.offerIntro()
        assertNull(later.introMode)
    }

    @Test
    fun `passport has its own explainer`() {
        val state = newState()
        state.selectScanMode(ScanMode.ID_CARD)
        state.selectIdKind(IdCardKind.PASSPORT)
        state.offerIntro()
        assertEquals(PASSPORT_INTRO, state.introMode)
        assertTrue(prefs.getBoolean(PASSPORT_INTRO_KEY, false))
    }

    @Test
    fun `rotation keeps the mode, ID card and book state and the explainer, not the sample request`() {
        val state = newState().apply {
            selectScanMode(ScanMode.ID_CARD)
            idKind = IdCardKind.ONE_SIDE
            idComposite = "file:///c.jpg"
            bookLayout = 2
            bookHalves = listOf("file:///a.jpg", "file:///b.jpg")
            introShownFor = listOf("ID_CARD")
            introMode = "ID_CARD"
            trySample = true
        }
        val restored = roundTrip(state)
        assertEquals(ScanMode.ID_CARD, restored.scanMode)
        assertFalse(restored.barcodeMode)
        assertEquals(IdCardKind.ONE_SIDE, restored.idKind)
        assertEquals("file:///c.jpg", restored.idComposite)
        assertEquals(2, restored.bookLayout)
        assertEquals(listOf("file:///a.jpg", "file:///b.jpg"), restored.bookHalves)
        assertEquals(listOf("ID_CARD"), restored.introShownFor)
        assertEquals("ID_CARD", restored.introMode)
        assertFalse(restored.trySample)

        val qr = roundTrip(CameraScannerState(prefs, initialMode = "QR"))
        assertTrue(qr.barcodeMode)
        assertNull(qr.idComposite)
        assertNull(qr.introMode)
    }

    @Test
    fun `a passport takes up to four pages, a card one or two`() {
        val state = newState()
        state.selectScanMode(ScanMode.ID_CARD)
        state.selectIdKind(IdCardKind.PASSPORT)
        assertEquals(4, IdCardKind.PASSPORT_MAX_PAGES)
        assertEquals(IdCardKind.PASSPORT_MAX_PAGES, state.pageLimit(retakeOfPage = null))
        assertEquals("a retake is one page, whatever the kind", 1, state.pageLimit(retakeOfPage = 0))
        state.selectIdKind(IdCardKind.ONE_SIDE)
        assertEquals(1, state.pageLimit(retakeOfPage = null))
        state.selectIdKind(IdCardKind.BOTH_SIDES)
        assertEquals(2, state.pageLimit(retakeOfPage = null))
    }

    @Test
    fun `One side has its own explainer, shown once, apart from Both sides and Passport`() {
        val state = newState()
        state.selectScanMode(ScanMode.ID_CARD)
        state.selectIdKind(IdCardKind.ONE_SIDE)
        state.offerIntro()
        assertEquals(ID_ONE_SIDE_INTRO, state.introMode)
        assertTrue(prefs.getBoolean(ID_ONE_SIDE_INTRO_KEY, false))
        state.introMode = null
        state.offerIntro()
        assertNull("shown once", state.introMode)
        // Both sides still has its own, not yet shown.
        state.selectIdKind(IdCardKind.BOTH_SIDES)
        state.offerIntro()
        assertEquals("ID_CARD", state.introMode)
    }

    @Test
    fun `holdProcessing holds Done and Save for the swap, releases after it and refuses a second run`() = kotlinx.coroutines.runBlocking {
        val state = newState()
        var duringFlag = false
        var nestedRan = false
        assertTrue(state.holdProcessing {
            duringFlag = state.processing
            nestedRan = state.holdProcessing { }
        })
        assertTrue("held while the pages are swapped (I2)", duringFlag)
        assertFalse("a second run is refused meanwhile", nestedRan)
        assertFalse("released afterwards", state.processing)
        // Released even when the block fails.
        try { state.holdProcessing { error("boom") } } catch (expected: IllegalStateException) { }
        assertFalse(state.processing)
        // Not run while a save is already running.
        state.processing = true
        var ran = false
        assertFalse(state.holdProcessing { ran = true })
        assertFalse(ran)
        assertTrue("the save's own hold is left alone", state.processing)
    }
}
