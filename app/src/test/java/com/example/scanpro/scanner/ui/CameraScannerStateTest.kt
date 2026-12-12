package com.example.scanpro.scanner.ui

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C3: the camera screen's state holder: its operations and what it saves across rotation and process death. */
class CameraScannerStateTest {

    private val scope = SaverScope { true }

    private fun roundTrip(state: CameraScannerState, fresh: () -> CameraScannerState = { CameraScannerState() }): CameraScannerState {
        val saver: Saver<CameraScannerState, Any> = CameraScannerState.saver(fresh)
        val saved = with(saver) { scope.save(state) }!!
        return saver.restore(saved)!!
    }

    @Test
    fun `a new screen starts idle, on the camera, in the folder Files was showing`() {
        val state = CameraScannerState(initialFolder = "Receipts")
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
        val state = CameraScannerState()
        assertFalse(state.isRetaking(3))
        state.retakeIndex = 2
        assertTrue(state.isRetaking(3))
        assertFalse(state.isRetaking(2))
    }

    @Test
    fun `opening the review shows the page asked for`() {
        val state = CameraScannerState()
        state.openReviewAt(4)
        assertTrue(state.reviewing)
        assertEquals(4, state.reviewIndex)
    }

    @Test
    fun `add page and back leave the review for the camera and come back on Done`() {
        val state = CameraScannerState()
        state.openReviewAt(1)
        state.retakeIndex = 1
        state.leaveReviewForCamera()
        assertFalse(state.reviewing)
        assertTrue(state.returnToReview)
        assertEquals(-1, state.retakeIndex)
    }

    @Test
    fun `back while retaking drops the retake and shows the review`() {
        val state = CameraScannerState()
        state.retakeIndex = 0
        state.backToReviewFromRetake()
        assertTrue(state.reviewing)
        assertEquals(-1, state.retakeIndex)
    }

    @Test
    fun `the page being retaken keeps its place when another is removed or put back (F293)`() {
        val state = CameraScannerState()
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
        val state = CameraScannerState(initialFolder = "Work")
        val saved = with(CameraScannerState.saver { CameraScannerState() }) { scope.save(state) }
        // mapSaver stores key, value, key, value…
        @Suppress("UNCHECKED_CAST")
        val keys = (saved as List<Any?>).filterIndexed { i, _ -> i % 2 == 0 }.toSet()
        assertEquals(CameraScannerState.SAVED_KEYS, keys)
    }

    @Test
    fun `rotation keeps the review, retake, name and folder and drops the in-flight flags`() {
        val state = CameraScannerState(initialFolder = "Work").apply {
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
}
