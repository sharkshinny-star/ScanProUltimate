package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import android.app.Application
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R107: an editor whose Save runs (Edit PDF text included) keeps its work unless the save finished. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SavingEditorTest {
    private fun changes(): EditPdfTextViewModel = EditPdfTextViewModel(SavedStateHandle()).also {
        it.begin("content://doc/1")
        it.commit(listOf(PdfTextEditor.Edit(page = 0, index = 0, text = "typed", bold = false, italic = false, size = 12f)))
    }

    @Test
    fun outcomesFollowTheSave() {
        assertEquals(SaveOutcome.WAIT, saveOutcome(running = true, hasResult = false, hasFailure = false))
        assertEquals(SaveOutcome.CLOSE, saveOutcome(false, hasResult = true, hasFailure = false))
        assertEquals("a failure is answered before the editor returns", SaveOutcome.WAIT, saveOutcome(false, false, hasFailure = true))
        assertEquals(SaveOutcome.REOPEN, saveOutcome(false, false, false))
    }

    @Test
    fun aFailedOrCancelledSaveLeavesTheEditPdfChangesInPlace() {
        val model = changes()
        // Failure on screen, then answered, then a cancelled save: the changes are never dropped.
        assertFalse(settleEditorSave(saveOutcome(false, false, true)) { model.clear() })
        assertTrue(settleEditorSave(saveOutcome(false, false, false)) { model.clear() })
        assertEquals(listOf("typed"), model.edits.map { it.text })
    }

    @Test
    fun aFinishedSaveDropsTheChanges() {
        val model = changes()
        assertTrue(settleEditorSave(saveOutcome(false, true, false)) { model.clear() })
        assertTrue(model.edits.isEmpty())
    }
}
