package com.example.scanpro.work

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ImportDoneMarkerTest {
    private fun session(): File = Files.createTempDirectory("session").toFile()

    @Test fun noMarkerMeansImportProceeds() {
        assertNull(ImportDoneMarker.read(session()))
    }

    @Test fun writtenMarkerIsReadBack() {
        val dir = session()
        ImportDoneMarker.write(dir, "doc-42")
        assertEquals("doc-42", ImportDoneMarker.read(dir))
    }

    @Test fun emptyOrCorruptMarkerMeansImportProceeds() {
        val dir = session()
        File(dir, ImportDoneMarker.FILE_NAME).writeText("")
        assertNull(ImportDoneMarker.read(dir))
        File(dir, ImportDoneMarker.FILE_NAME).writeText("  \n")
        assertNull(ImportDoneMarker.read(dir))
        File(dir, ImportDoneMarker.FILE_NAME).writeBytes(byteArrayOf(0, 1, 2))
        assertNull(ImportDoneMarker.read(dir))
    }

    @Test fun missingFolderIsHarmless() {
        val gone = File(session(), "nope")
        ImportDoneMarker.write(gone, "x")
        assertNull(ImportDoneMarker.read(gone))
        assertFalse(gone.exists())
    }

    // R3-M2: the "already saved" run returns the marker's document id, so the Saving screen finds the document.
    @Test fun theAlreadySavedPathReturnsTheMarkersDocumentIdInItsOutput() {
        val saved = session().also { ImportDoneMarker.write(it, "doc-42") }
        val other = session()
        assertEquals("doc-42", ImportScanWorker.alreadySavedOutput(listOf(other, saved))?.getString(ImportScanWorker.KEY_DOCUMENT_ID))
        assertNull(ImportScanWorker.alreadySavedOutput(listOf(other)))
        assertEquals("doc-9", ImportScanWorker.savedOutput("doc-9").getString(ImportScanWorker.KEY_DOCUMENT_ID))
    }
}
