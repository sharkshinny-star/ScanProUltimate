package com.example.scanpro.data

import android.net.Uri
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The order of saving a scan (after-scan journey, problem 15): the document, its pages and its PDF are on disk and
 * shareable first; the text is read afterwards, updates the document in place, and a failure of that never touches
 * what was saved.
 */
class ScanTextAfterSaveTest : RepositoryTestBase() {
    private val invoice = "INVOICE\nAcme Traders Pvt Ltd\nInvoice No 4471\nDate 12/03/2026\nTotal 4,500.00"
    private val pdfBuilds = mutableListOf<String>()

    @Before fun standIns() {
        repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF image only") }
        repository.pdfWriter = { pages, destination, _ ->
            val text = pages.joinToString("|") { it.ocrText }
            pdfBuilds += text
            destination.writeText("%PDF with text layer: $text")
        }
    }

    private fun photos(vararg names: String): List<Uri> = names.map { Uri.fromFile(File(context.cacheDir, it).apply { writeText("raw $it") }) }

    private suspend fun saveDeferred(title: String? = null, vararg names: String = arrayOf("a.jpg", "b.jpg")): ScanDocument =
        repository.importImages(photos(*names), PdfQuality.BALANCED, autoTitle = true, title = title, deferText = true)

    @Test fun theDocumentIsSavedAndShareableBeforeAnyTextIsRead() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred()
        assertEquals("no page was read to save it", 0, ocr.calls)
        assertTrue("the PDF is on disk", File(doc.pdfPath).isFile)
        assertEquals("%PDF image only", File(doc.pdfPath).readText())
        assertEquals(2, repository.loadDocument(doc.id)!!.pages.size)
        assertTrue("its pages are on disk", doc.pages.all { File(it.imagePath).isFile && File(it.sourcePath).isFile })
        assertTrue("no text yet", doc.pages.all { it.ocrText.isBlank() })
        assertTrue("the text is still to be read", repository.hasPendingText(doc.id))
        // Share as PDF works now: the PDF is current, nothing has to be rebuilt first.
        assertTrue(repository.ensurePdf(doc.id).hasCurrentPdfFile())
        assertTrue("the name is the date-based one", !doc.title.contains("Acme"))
    }

    @Test fun readingTheTextLaterAddsTextTheNameAndTheTextLayer() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred()
        assertEquals(0, repository.finishScanText(doc.id))
        val done = repository.loadDocument(doc.id)!!
        assertEquals(2, ocr.calls)
        assertTrue("text saved on every page", done.pages.all { it.ocrText == invoice })
        assertTrue("named from the text: ${done.title}", done.title.contains("Acme Traders"))
        assertNotEquals(doc.title, done.title)
        assertFalse(repository.hasPendingText(doc.id))
        // The PDF now has its text layer, built beside the old file and renamed over it: never half written.
        assertEquals("%PDF with text layer: $invoice|$invoice", File(done.pdfPath).readText())
        assertFalse("no stale or partial file left", File(done.pdfPath + ".stale").exists() || File(done.pdfPath + ".partial").exists())
        assertTrue("found by its text", repository.search("Acme").any { it.id == doc.id })
    }

    /** F965: the page signed while the scan's text was read was saved without text, and nothing ever read it again. */
    @Test fun aPageSignedWhileTheTextIsReadGetsItsTextOnTheNextTry() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred()
        val first = doc.pages.minByOrNull { it.position }!!
        ocr.beforeRead = { call -> if (call == 2) runBlocking { repository.stampSignature(doc.id, first.id, android.graphics.Bitmap.createBitmap(20, 10, android.graphics.Bitmap.Config.ARGB_8888)) } }
        assertEquals("the signed page counts as not read", 1, repository.finishScanText(doc.id))
        assertTrue("and is waited for", repository.hasPendingText(doc.id))
        ocr.beforeRead = {}
        assertEquals(0, repository.finishScanText(doc.id))
        val done = repository.loadDocument(doc.id)!!
        assertTrue(done.pages.all { it.ocrText == invoice })
        assertEquals("the signature stays", 1, done.pages.first { it.id == first.id }.annotations.size)
        assertFalse(repository.hasPendingText(doc.id))
    }

    @Test fun aNameTheUserTypedBeforeSavingIsKept() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred(title = "Flat lease")
        repository.finishScanText(doc.id)
        assertEquals("Flat lease", repository.loadDocument(doc.id)!!.title)
        assertTrue(repository.loadDocument(doc.id)!!.pages.all { it.ocrText.isNotBlank() })
    }

    @Test fun aNameChangedOnTheSheetWhileTheTextWasBeingReadIsKept() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred()
        repository.rename(doc.id, "My own name")
        repository.finishScanText(doc.id)
        val done = repository.loadDocument(doc.id)!!
        assertEquals("My own name", done.title)
        assertTrue("the text still arrived", done.pages.all { it.ocrText == invoice })
    }

    @Test fun aFailedReadLeavesTheSavedDocumentIntactAndIsTriedAgain() = runBlocking {
        ocr.failing = true
        val doc = saveDeferred()
        assertEquals("both pages could not be read", 2, repository.finishScanText(doc.id))
        val after = repository.loadDocument(doc.id)!!
        assertEquals(doc.title, after.title)
        assertEquals(2, after.pages.size)
        assertEquals("%PDF image only", File(after.pdfPath).readText())
        assertTrue("still waiting for its text", repository.hasPendingText(doc.id))
        // The retry, with the reader working again, finishes it.
        ocr.failing = false
        ocr.text = invoice
        assertEquals(0, repository.finishScanText(doc.id))
        assertTrue(repository.loadDocument(doc.id)!!.pages.all { it.ocrText == invoice })
        assertFalse(repository.hasPendingText(doc.id))
    }

    @Test fun onePageThatCannotBeReadDoesNotLoseTheOthers() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred()
        val first = doc.pages.minByOrNull { it.position }!!
        ocr.failFor = { it.absolutePath == first.imagePath }
        assertEquals(1, repository.finishScanText(doc.id))
        val partial = repository.loadDocument(doc.id)!!.pages.sortedBy { it.position }
        assertEquals("", partial[0].ocrText)
        assertEquals(invoice, partial[1].ocrText)
        assertTrue("the failed page is read on the next try", repository.hasPendingText(doc.id))
        ocr.failFor = { false }
        assertEquals(0, repository.finishScanText(doc.id))
        assertTrue(repository.loadDocument(doc.id)!!.pages.all { it.ocrText == invoice })
    }

    @Test fun aStopKeepsThePagesReadSoFarAndTheNextRunCarriesOn() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred(null, *Array(25) { "p$it.jpg" })
        // The work is stopped (job time limit, app killed) while reading page 13.
        ocr.beforeRead = { call -> if (call == 13) throw kotlinx.coroutines.CancellationException("stopped") }
        try {
            repository.finishScanText(doc.id)
            org.junit.Assert.fail("the stop must reach the caller")
        } catch (_: kotlinx.coroutines.CancellationException) {
        }
        val kept = repository.loadDocument(doc.id)!!.pages.sortedBy { it.position }
        assertEquals("pages 1 to 10 were saved as they were read", 10, kept.count { it.ocrText == invoice })
        assertTrue(kept.take(10).all { it.ocrText == invoice })
        assertTrue("still waiting for the rest", repository.hasPendingText(doc.id))
        // The next run reads only the 15 pages without text.
        ocr.beforeRead = {}
        val callsBefore = ocr.calls
        assertEquals(0, repository.finishScanText(doc.id))
        assertEquals(15, ocr.calls - callsBefore)
        assertTrue(repository.loadDocument(doc.id)!!.pages.all { it.ocrText == invoice })
        assertFalse(repository.hasPendingText(doc.id))
    }

    @Test fun theAutomaticNameStillComesFromTheTextAfterAStoppedRun() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred(null, *Array(12) { "n$it.jpg" })
        ocr.beforeRead = { call -> if (call == 11) throw kotlinx.coroutines.CancellationException("stopped") }
        try { repository.finishScanText(doc.id) } catch (_: kotlinx.coroutines.CancellationException) {}
        assertTrue("not renamed by a partial run", !repository.loadDocument(doc.id)!!.title.contains("Acme"))
        ocr.beforeRead = {}
        assertEquals(0, repository.finishScanText(doc.id))
        assertTrue(repository.loadDocument(doc.id)!!.title.contains("Acme"))
    }

    @Test fun aNameTheUserTypedIsKeptEvenWhenTheRunIsResumed() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred("My title", *Array(12) { "t$it.jpg" })
        ocr.beforeRead = { call -> if (call == 11) throw kotlinx.coroutines.CancellationException("stopped") }
        try { repository.finishScanText(doc.id) } catch (_: kotlinx.coroutines.CancellationException) {}
        ocr.beforeRead = {}
        repository.finishScanText(doc.id)
        assertEquals("My title", repository.loadDocument(doc.id)!!.title)
    }

    @Test fun aModelStillDownloadingStopsTheRunAtOnceAndKeepsTheWait() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred(null, "a.jpg", "b.jpg", "c.jpg")
        ocr.readFailure = com.example.scanpro.core.text.UserFacingException(com.example.scanpro.R.string.msg_ocr_model_downloading, "Devanagari")
        val result = repository.readScanText(doc.id)
        assertTrue(result.modelNotReady)
        assertFalse(result.needsPlayServices)
        assertEquals("the other pages were not tried: they would fail the same way", 1, ocr.calls)
        assertTrue(repository.hasPendingText(doc.id))
        ocr.readFailure = null
        assertEquals(0, repository.finishScanText(doc.id))
    }

    @Test fun missingPlayServicesIsToldApartFromADownload() = runBlocking {
        val doc = saveDeferred(null, "a.jpg", "b.jpg")
        ocr.readFailure = RuntimeException("recognition failed", com.example.scanpro.core.text.UserFacingException(com.example.scanpro.R.string.msg_ocr_needs_play_services))
        val result = repository.readScanText(doc.id)
        assertTrue(result.needsPlayServices)
        assertFalse(result.modelNotReady)
        assertEquals(1, ocr.calls)
    }

    @Test fun playServicesTurnedOffAreToldApartFromMissingOnes() = runBlocking {
        val doc = saveDeferred(null, "a.jpg", "b.jpg")
        ocr.readFailure = RuntimeException("recognition failed", com.example.scanpro.core.text.UserFacingException(com.example.scanpro.R.string.msg_ocr_play_services_off))
        val result = repository.readScanText(doc.id)
        assertTrue(result.playServicesOff)
        assertFalse(result.needsPlayServices)
        assertFalse(result.modelNotReady)
        assertEquals("the other page was not tried: it would fail the same way", 1, ocr.calls)
    }

    @Test fun givingUpKeepsTheDocumentAsSavedAndStopsWaiting() = runBlocking {
        ocr.failing = true
        val doc = saveDeferred()
        repository.finishScanText(doc.id)
        repository.giveUpPendingText(doc.id)
        assertFalse(repository.hasPendingText(doc.id))
        assertEquals(0, repository.finishScanText(doc.id))
        assertEquals(2, repository.loadDocument(doc.id)!!.pages.size)
    }

    @Test fun textRecognisedForAPageEditedMeanwhileIsNotWrittenOverIt() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred(names = arrayOf("only.jpg"))
        val page = doc.pages.single()
        // The user corrected the page's text before the background read got to it.
        repository.updatePageOcrText(doc.id, page.id, "typed by hand")
        repository.finishScanText(doc.id)
        assertEquals("typed by hand", repository.loadDocument(doc.id)!!.pages.single().ocrText)
        assertEquals("a corrected page is not read again", 0, ocr.calls)
    }

    @Test fun aDocumentDeletedBeforeItsTextIsReadEndsTheWaitQuietly() = runBlocking {
        ocr.text = invoice
        val doc = saveDeferred()
        repository.deleteForever(doc.id)
        assertEquals(0, repository.finishScanText(doc.id))
    }

    @Test fun savingWithoutDeferringReadsTheTextFirstAsBefore() = runBlocking {
        ocr.text = invoice
        val doc = repository.importImages(photos("x.jpg"), PdfQuality.BALANCED, autoTitle = true, mode = ScanMode.DOCUMENT)
        assertEquals(1, ocr.calls)
        assertTrue(doc.title.contains("Acme Traders"))
        assertFalse(repository.hasPendingText(doc.id))
    }

    private suspend fun saveTextScan(causes: MutableList<TextFailure>, vararg names: String = arrayOf("a.jpg", "b.jpg")): ScanDocument =
        repository.importImages(photos(*names), PdfQuality.BALANCED, autoTitle = true, mode = ScanMode.TEXT, onTextFailure = { causes += it })

    @Test fun aTextScanWhoseModelIsStillDownloadingIsReadLater() = runBlocking {
        ocr.readFailure = com.example.scanpro.core.text.UserFacingException(com.example.scanpro.R.string.msg_ocr_model_downloading, "Latin")
        val causes = mutableListOf<TextFailure>()
        val doc = saveTextScan(causes)
        assertEquals(listOf(TextFailure.MODEL_NOT_READY), causes)
        assertEquals("the scan is saved all the same", 2, repository.loadDocument(doc.id)!!.pages.size)
        assertTrue("its text is still to be read", repository.hasPendingText(doc.id))
        ocr.readFailure = null
        ocr.text = invoice
        assertEquals(0, repository.readScanText(doc.id).failed)
        assertTrue(repository.loadDocument(doc.id)!!.pages.all { it.ocrText == invoice })
        assertFalse(repository.hasPendingText(doc.id))
    }

    @Test fun aModelStillDownloadingIsWaitedForEvenAfterAnotherFailure() = runBlocking {
        ocr.beforeRead = { call ->
            if (call == 1) throw IllegalStateException("recognition failed")
            throw com.example.scanpro.core.text.UserFacingException(com.example.scanpro.R.string.msg_ocr_model_downloading, "Latin")
        }
        val causes = mutableListOf<TextFailure>()
        val doc = saveTextScan(causes)
        assertEquals(listOf(TextFailure.MODEL_NOT_READY), causes)
        assertTrue(repository.hasPendingText(doc.id))
    }

    @Test fun aTextScanWithoutPlayServicesIsSavedAndNotWaitedFor() = runBlocking {
        ocr.readFailure = com.example.scanpro.core.text.UserFacingException(com.example.scanpro.R.string.msg_ocr_needs_play_services)
        val causes = mutableListOf<TextFailure>()
        val doc = saveTextScan(causes)
        assertEquals(listOf(TextFailure.NO_PLAY_SERVICES), causes)
        assertEquals(2, repository.loadDocument(doc.id)!!.pages.size)
        assertFalse(repository.hasPendingText(doc.id))
    }

    @Test fun aTextScanThatFailedForAnotherReasonSaysSoAndIsNotWaitedFor() = runBlocking {
        ocr.failing = true
        val causes = mutableListOf<TextFailure>()
        val doc = saveTextScan(causes)
        assertEquals(listOf(TextFailure.OTHER), causes)
        assertFalse(repository.hasPendingText(doc.id))
    }

    @Test fun aBlankTextScanThatWasReallyReadReportsNoFailure() = runBlocking {
        ocr.text = ""
        val causes = mutableListOf<TextFailure>()
        val doc = saveTextScan(causes)
        assertEquals(emptyList<TextFailure>(), causes)
        assertEquals(2, ocr.calls)
        assertFalse(repository.hasPendingText(doc.id))
    }

    private fun ScanDocument.hasCurrentPdfFile() = File(pdfPath).isFile && !File("$pdfPath.stale").exists()
}
