package com.example.scanpro.data

import android.net.Uri
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanMode
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The name the review shows before saving is the name saving would give: one rule for both (and so for both scanners,
 * whose pages share the review), read from the first page only, at preview size.
 */
class ScanNamePreviewTest : RepositoryTestBase() {
    private val invoice = "INVOICE\nAcme Traders Pvt Ltd\nInvoice No 4471\nDate 12/03/2026\nTotal 4,500.00"
    private val passport = "REPUBLIC OF INDIA\nPASSPORT\nSurname RAMAN\nGiven names PRIYA\nDate of birth 02/04/1990\nPassport No Z1234567"
    private val cutOuts = mutableListOf<Pair<File, CropQuad>>()

    @Before fun standIns() {
        repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF fake") }
        repository.titlePreviewRenderer = { source, crop, destination ->
            cutOuts += source to crop
            destination.writeText("cut out")
        }
    }

    private fun photo(name: String) = File(context.cacheDir, name).apply { writeText("raw $name") }

    @Test fun theNameShownIsTheNameSavingGives() = runBlocking {
        ocr.text = invoice
        val shown = repository.suggestScanTitle(photo("a.jpg"), CropQuad.DEFAULT, ScanMode.DOCUMENT, autoTitle = true)
        val saved = repository.importImages(listOf(Uri.fromFile(photo("b.jpg"))), PdfQuality.BALANCED, autoTitle = true)
        assertTrue("a name from the page text: $shown", shown.contains("Acme Traders"))
        assertEquals(saved.title, shown)
    }

    /** Privacy: an ID document is named by its type only, before saving as after. */
    @Test fun anIdDocumentIsNamedByTypeOnly() = runBlocking {
        ocr.text = passport
        val shown = repository.suggestScanTitle(photo("id.jpg"), CropQuad.DEFAULT, ScanMode.DOCUMENT, autoTitle = true)
        assertEquals("ID – Passport", shown)
        assertFalse(shown.contains("RAMAN") || shown.contains("Z1234567") || shown.contains("1990"))
    }

    @Test fun aCardScannedAsAnIdCardGetsNothingItSaysInItsName() = runBlocking {
        ocr.text = "RAVI KUMAR\n12 Mar 2026"
        val shown = repository.suggestScanTitle(photo("card.jpg"), CropQuad.DEFAULT, ScanMode.ID_CARD, autoTitle = true)
        assertTrue("mode and date: $shown", shown.startsWith(context.getString(ScanMode.ID_CARD.labelRes) + " 20"))
    }

    @Test fun thePageIsCutOutWithItsOutlineAndTheScratchPictureIsRemoved() = runBlocking {
        val outline = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.12f), NormalizedPoint(0.88f, 0.9f), NormalizedPoint(0.12f, 0.92f))
        val page = photo("c.jpg")
        repository.suggestScanTitle(page, outline, ScanMode.DOCUMENT, autoTitle = true)
        assertEquals(listOf(page to outline), cutOuts)
        assertEquals("one read, of the first page only", 1, ocr.calls)
        assertTrue("nothing left in the scratch folder", File(context.cacheDir, "name-preview").listFiles().orEmpty().isEmpty())
    }

    @Test fun withAutomaticTitlesOffNothingIsReadAndTheNameIsModeAndDate() = runBlocking {
        ocr.text = invoice
        val shown = repository.suggestScanTitle(photo("d.jpg"), CropQuad.DEFAULT, ScanMode.ID_CARD, autoTitle = false)
        assertEquals(0, ocr.calls)
        assertTrue(cutOuts.isEmpty())
        assertTrue("mode and date: $shown", shown.startsWith(context.getString(ScanMode.ID_CARD.labelRes) + " 20"))
    }

    @Test fun aPageThatCannotBeReadStillGetsTheFallbackName() = runBlocking {
        ocr.failing = true
        val shown = repository.suggestScanTitle(photo("e.jpg"), CropQuad.DEFAULT, ScanMode.DOCUMENT, autoTitle = true)
        assertTrue("the scan-and-date name: $shown", shown.isNotBlank() && !shown.contains("Acme"))
        val missing = repository.suggestScanTitle(File(context.cacheDir, "gone.jpg"), CropQuad.DEFAULT, ScanMode.DOCUMENT, autoTitle = true)
        assertTrue(missing.isNotBlank())
    }

    @Test fun onlyAPatternWithTextNeedsThePage() {
        assertTrue(titleReadsPageText(autoTitle = true, pattern = ""))
        assertTrue(titleReadsPageText(autoTitle = true, pattern = "{Text} – {date}"))
        assertFalse(titleReadsPageText(autoTitle = true, pattern = "{mode} {date}"))
        assertFalse(titleReadsPageText(autoTitle = false, pattern = ""))
    }

    /** The save says which page it is on, in order, so a long scan does not look stuck. */
    @Test fun savingReportsEachPageBeforeItIsDrawn() = runBlocking {
        val seen = mutableListOf<String>()
        val pages = listOf("p1.jpg", "p2.jpg", "p3.jpg").map { Uri.fromFile(photo(it)) }
        repository.importImages(pages, PdfQuality.BALANCED, autoTitle = false, onPage = { page, of ->
            seen += "$page/$of after ${renders.count { it.file.name.startsWith("page_") }} drawn"
        })
        assertEquals(listOf("1/3 after 0 drawn", "2/3 after 1 drawn", "3/3 after 2 drawn", "4/3 after 3 drawn"), seen)
    }

    /** A typed name or folder longer than the limit is never cut in the middle of an emoji. */
    @Test fun aLongTypedNameAndFolderAreCutAtAWholeCharacter() = runBlocking {
        val saved = repository.importImages(
            listOf(Uri.fromFile(photo("emoji.jpg"))), PdfQuality.BALANCED, autoTitle = false,
            title = "a".repeat(119) + "\uD83D\uDE00tail", folder = "b".repeat(79) + "\uD83D\uDE00tail"
        )
        assertEquals("a".repeat(119), saved.title)
        assertEquals("b".repeat(79), saved.folderName)
    }
}
