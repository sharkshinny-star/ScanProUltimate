package com.example.scanpro.feature.document

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import com.example.scanpro.model.AnnotationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C3: the document screen's state transitions and what its Saver keeps, without a screen. */
class DocumentScreenStateTest {
    private fun state(selected: String? = "p0") = DocumentScreenState(mutableStateOf(selected), DocumentDialogs())

    private fun saveAndRestore(dialogs: DocumentDialogs): DocumentDialogs {
        val saver = DocumentDialogs.Saver
        val saved = with(saver) { SaverScope { true }.save(dialogs) }
        return saver.restore(requireNotNull(saved))!!
    }

    @Test fun tapSelectsThePageAndOpensThePreview() {
        val ui = state()
        ui.openPreview("p2")
        assertEquals("p2", ui.selectedPageId)
        assertTrue(ui.dialogs.previewOpen)
        assertFalse(ui.dialogs.pageSheetOpen)
    }

    @Test fun longPressSelectsThePageAndOpensItsOptions() {
        val ui = state()
        ui.openPageOptions("p1")
        assertEquals("p1", ui.selectedPageId)
        assertTrue(ui.dialogs.pageSheetOpen)
        assertFalse(ui.dialogs.previewOpen)
    }

    @Test fun ocrEditSelectsThePage() {
        val ui = state()
        ui.openOcrEdit("p3")
        assertEquals("p3", ui.selectedPageId)
        assertTrue(ui.dialogs.ocrEditOpen)
    }

    @Test fun newMarkupOpensTheEditorInThatModeAndClosingForgetsIt() {
        val dialogs = DocumentDialogs()
        dialogs.openNewMarkup(AnnotationType.HIGHLIGHT)
        assertTrue(dialogs.markupOpen)
        assertEquals(AnnotationType.HIGHLIGHT.name, dialogs.markupNew)
        dialogs.closeMarkup()
        assertFalse(dialogs.markupOpen)
        assertNull(dialogs.markupNew)
        dialogs.openNewMarkup(AnnotationType.REDACT)
        assertEquals(AnnotationType.REDACT.name, dialogs.markupNew)
    }

    @Test fun closeAllClosesEverything() {
        val dialogs = DocumentDialogs().apply {
            previewOpen = true; pageSheetOpen = true; cropOpen = true; adjustmentsOpen = true; signatureOpen = true
            penOpen = true; annotationTextOpen = true; openNewMarkup(AnnotationType.REDACT); watermarkOpen = true
            editTextOpen = true; eraserOpen = true; bookSplitOpen = true; ocrEditOpen = true; deletePageOpen = true
        }
        dialogs.closeAll()
        val closed = DocumentDialogs()
        assertEquals(snapshot(closed), snapshot(dialogs))
    }

    @Test fun saverKeepsEveryFlag() {
        val dialogs = DocumentDialogs().apply {
            cropOpen = true; previewOpen = true; openNewMarkup(AnnotationType.HIGHLIGHT); deletePageOpen = true
        }
        assertEquals(snapshot(dialogs), snapshot(saveAndRestore(dialogs)))
        assertEquals(snapshot(DocumentDialogs()), snapshot(saveAndRestore(DocumentDialogs())))
    }

    private fun snapshot(d: DocumentDialogs): List<Any?> = listOf(
        d.previewOpen, d.pageSheetOpen, d.cropOpen, d.adjustmentsOpen, d.signatureOpen, d.penOpen, d.annotationTextOpen,
        d.markupOpen, d.markupNew, d.watermarkOpen, d.editTextOpen, d.eraserOpen, d.bookSplitOpen, d.ocrEditOpen,
        d.deletePageOpen
    )
}
