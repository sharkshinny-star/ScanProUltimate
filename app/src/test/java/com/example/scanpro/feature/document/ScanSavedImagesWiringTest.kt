package com.example.scanpro.feature.document

import android.net.Uri
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.scanImagesFolderName
import com.example.scanpro.work.ImportRequest
import com.example.scanpro.work.ImportScanWorker
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The scan Save step's "Images (JPG)" reaches the Scan saved sheet: the picked folder's name travels in the import request
 * (so it is still there when the import runs after a restart) and is offered with the saved document.
 */
class ScanSavedImagesWiringTest : RepositoryTestBase() {
    @Test
    fun theFolderNameComesFromThePickedTree() {
        assertEquals("Scans", scanImagesFolderName("primary:Pictures/Scans"))
        assertEquals("Pictures", scanImagesFolderName("primary:Pictures"))
        assertEquals("Holiday scans", scanImagesFolderName("1A2B-3C4D:DCIM/Holiday scans/"))
        assertEquals("a storage root has no name of its own", "", scanImagesFolderName("primary:"))
        assertEquals("", scanImagesFolderName(""))
    }

    @Test
    fun theImportRequestCarriesTheImagesFolderAndKeepsItInItsFile() {
        val uris = listOf(Uri.fromFile(File(context.cacheDir, "scan/page.jpg")))
        val pdfOnly = ImportScanWorker.inputFor(uris, ScanMode.DOCUMENT, emptyList(), emptyList())
        assertNull(pdfOnly.getString(ImportScanWorker.KEY_IMAGES_FOLDER))
        val images = ImportScanWorker.inputFor(uris, ScanMode.DOCUMENT, emptyList(), emptyList(), imagesFolder = "Scans")
        assertEquals("Scans", images.getString(ImportScanWorker.KEY_IMAGES_FOLDER))
        // A folder with no name is still "saved as images": present and blank, not absent.
        assertEquals("", ImportScanWorker.inputFor(uris, ScanMode.DOCUMENT, emptyList(), emptyList(), imagesFolder = "").getString(ImportScanWorker.KEY_IMAGES_FOLDER))
        // The request written beside the scan (read again after the process was restarted) keeps it.
        val file = File(context.cacheDir, "request_${System.nanoTime()}.json")
        file.writeText(images.toJson())
        assertEquals("Scans", ImportRequest.readFile(file)?.getString(ImportScanWorker.KEY_IMAGES_FOLDER))
        assertEquals("Scans", images.toWorkData()?.let(ImportRequest::fromData)?.getString(ImportScanWorker.KEY_IMAGES_FOLDER))
    }

    @Test
    fun theSavedScanIsOfferedWithItsImagesFolderUntilTheSheetCloses() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val operations = OperationRunner(context, DocumentLibrary(repository, scope), scope, AppNotifications(context, SettingsStore(context)))
        operations.offerScanSaved("d1", "Scans")
        assertEquals("d1", operations.scanSaved.value)
        assertEquals("d1" to "Scans", operations.scanSavedImages.value)
        // Another document's sheet closing leaves it; its own clears it.
        operations.clearScanSaved("other")
        assertEquals("d1" to "Scans", operations.scanSavedImages.value)
        operations.clearScanSaved("d1")
        assertNull(operations.scanSavedImages.value)
        // The next scan, saved as a PDF only, does not inherit "Images".
        operations.offerScanSaved("d1", "Scans")
        operations.offerScanSaved("d2")
        assertNull(operations.scanSavedImages.value)
    }
}
