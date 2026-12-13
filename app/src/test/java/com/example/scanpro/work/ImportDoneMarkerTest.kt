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
}
