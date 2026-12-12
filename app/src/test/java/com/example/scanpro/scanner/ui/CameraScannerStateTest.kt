package com.example.scanpro.scanner.ui

import android.content.Context
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.prefs.ScannerPrefs
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        state.setDetectMode(DetectMode.AUTO)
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
    fun `the first detect mode is Manual and is saved once; a saved choice is kept`() {
        assertEquals(DetectMode.MANUAL, firstDetectMode(prefs, freshInstall = true))
        assertEquals("MANUAL", prefs.getString("detect", null))
        prefs.edit { putString("detect", "AUTO") }
        assertEquals(DetectMode.AUTO, firstDetectMode(prefs, freshInstall = false))
        assertEquals("AUTO", prefs.getString("detect", null))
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
}
