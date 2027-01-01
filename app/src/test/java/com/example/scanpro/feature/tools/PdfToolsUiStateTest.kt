package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import android.os.Parcelable
import androidx.compose.runtime.saveable.SaverScope
import com.example.scanpro.imaging.MergeOptions
import com.example.scanpro.imaging.TextExportFormat
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import java.io.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C3: the Tools screen's UI state, moved out of PdfToolsScreen into [PdfToolsUiState] with no change of behaviour. Each
 * expectation here is what the screen's own code did before the move (its openTool branches, the password prompts, the
 * failure dialog's choices), and that the state survives a rotation or the app being ended as the rememberSaveables did.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfToolsUiStateTest {
    private val file = Uri.parse("content://test/contract.pdf")

    /** Every flag of an options page, read by name, so a test can say "this one and no other". */
    private fun openPages(s: PdfToolsUiState): Set<String> = buildSet {
        if (s.showOcrDialog) add("showOcrDialog")
        if (s.showCompressDialog) add("showCompressDialog")
        if (s.showCompressImageDialog) add("showCompressImageDialog")
        if (s.showConvertImageDialog) add("showConvertImageDialog")
        if (s.showResizeImageDialog) add("showResizeImageDialog")
        if (s.showEnhanceImagePage) add("showEnhanceImagePage")
        if (s.showPassportPage) add("showPassportPage")
        if (s.showImageToTextPage) add("showImageToTextPage")
        if (s.showPdfToImagesDialog) add("showPdfToImagesDialog")
        if (s.showExtractImagesPage) add("showExtractImagesPage")
        if (s.showRepairPage) add("showRepairPage")
        if (s.showPasswordDialog) add("showPasswordDialog")
        if (s.showSplitDialog) add("showSplitDialog")
        if (s.showOrganizerSheet) add("showOrganizerSheet")
        if (s.showWatermarkDialog) add("showWatermarkDialog")
        if (s.showPageNumbersDialog) add("showPageNumbersDialog")
        if (s.showGreyscaleDialog) add("showGreyscaleDialog")
        if (s.showInvertDialog) add("showInvertDialog")
        if (s.showFlattenDialog) add("showFlattenDialog")
        if (s.showCropPdfDialog) add("showCropPdfDialog")
        if (s.showRedactDialog) add("showRedactDialog")
        if (s.showNupDialog) add("showNupDialog")
        if (s.showPdfADialog) add("showPdfADialog")
        if (s.showRedactBoxesEditor) add("showRedactBoxesEditor")
        if (s.showHeaderFooterDialog) add("showHeaderFooterDialog")
        if (s.showSanitisePage) add("showSanitisePage")
        if (s.showPdfToTextDialog) add("showPdfToTextDialog")
        if (s.showTranslatePage) add("showTranslatePage")
        if (s.straightenUri != null) add("straightenUri")
    }

    @Test fun eachToolOpensOnlyItsOwnPage() {
        val expected = mapOf(
            "compress" to "showCompressDialog",
            "pdf2img" to "showPdfToImagesDialog",
            "protect" to "showPasswordDialog",
            "repair" to "showRepairPage",
            "split" to "showSplitDialog",
            "organize" to "showOrganizerSheet",
            "extract" to "showOrganizerSheet",
            "rotate" to "showOrganizerSheet",
            DELETE_PAGES_ID to "showOrganizerSheet",
            "ocr" to "showOcrDialog",
            "page_numbers" to "showPageNumbersDialog",
            "compress_img" to "showCompressImageDialog",
            "convert_img" to "showConvertImageDialog",
            "resize_img" to "showResizeImageDialog",
            "enhance_img" to "showEnhanceImagePage",
            PASSPORT_ID to "showPassportPage",
            "img2text" to "showImageToTextPage",
            "pdf2text" to "showPdfToTextDialog",
            "pdf2excel" to "showPdfToTextDialog",
            "greyscale" to "showGreyscaleDialog",
            "invert_pdf" to "showInvertDialog",
            "flatten" to "showFlattenDialog",
            "crop_pdf" to "showCropPdfDialog",
            "redact" to "showRedactDialog",
            "redact_box" to "showRedactBoxesEditor",
            "straighten" to "straightenUri",
            "nup" to "showNupDialog",
            "pdfa" to "showPdfADialog",
            "header_footer" to "showHeaderFooterDialog",
            "sanitise" to "showSanitisePage",
            "extract_images" to "showExtractImagesPage",
            TRANSLATE_ID to "showTranslatePage",
        )
        expected.forEach { (tool, page) ->
            val s = PdfToolsUiState()
            assertTrue("$tool has a page of its own", s.showOptionsFor(tool, file))
            assertEquals("$tool opens only $page", setOf(page), openPages(s))
            // The page is opened; which tool and file is set by select(), as the screen did before the switch.
            assertNull(s.selectedTool)
        }
    }

    @Test fun stampWatermarkOpensTheWatermarkPageOnlyInItsEveryPageMode() {
        val every = PdfToolsUiState().apply { stampMode = StampMode.EVERY_PAGE }
        assertTrue(every.showOptionsFor(STAMP_WATERMARK_ID, file))
        assertEquals(setOf("showWatermarkDialog"), openPages(every))
        // "On a page" is the Edit PDF screen, opened by the screen itself.
        val onPage = PdfToolsUiState().apply { stampMode = StampMode.ON_PAGE }
        assertFalse(onPage.showOptionsFor(STAMP_WATERMARK_ID, file))
        assertEquals(emptySet<String>(), openPages(onPage))
    }

    @Test fun toolsOpenedThroughAViewModelOrLauncherAreLeftToTheScreen() {
        listOf(
            "unlock", "viewer", "fill", "crop_img", "sign", "blank_pages", "edit_pdf", "annotate", "fill_scan", "bookmarks",
            STAMP_WATERMARK_ID, ADD_SCAN_ID, "pdf_info", "merge", "img2pdf", "office",
        ).forEach { tool ->
            val s = PdfToolsUiState()
            assertFalse(tool, s.showOptionsFor(tool, file))
            assertEquals(tool, emptySet<String>(), openPages(s))
        }
    }

    @Test fun organiserOpensInTheToolsOwnMode() {
        listOf("organize", "extract", "rotate", DELETE_PAGES_ID).forEach { tool ->
            val s = PdfToolsUiState()
            s.showOptionsFor(tool, file)
            assertEquals(organiserModeFor(tool) ?: tool, s.organizerMode)
        }
    }

    @Test fun pdfToExcelChoosesExcelAndPdfToTextGoesBackToWord() {
        val s = PdfToolsUiState()
        s.showOptionsFor("pdf2excel", file)
        assertEquals(TextExportFormat.EXCEL, s.pdfTextFormat)
        s.showOptionsFor("pdf2text", file)
        assertEquals(TextExportFormat.WORD, s.pdfTextFormat)
    }

    @Test fun convertImageFromOneFileTakesThatFile() {
        val s = PdfToolsUiState()
        s.showOptionsFor("convert_img", file)
        assertEquals(listOf(file), s.pendingImageUris)
    }

    @Test fun selectSetsToolAndFile() {
        val s = PdfToolsUiState()
        s.select("compress", file)
        assertEquals("compress", s.selectedTool)
        assertEquals(file, s.pendingUri)
        assertEquals(emptySet<String>(), openPages(s))
    }

    @Test fun passwordPromptIsForTheFileAndTool() {
        val s = PdfToolsUiState()
        s.askPassword(file, "unlock")
        assertEquals("unlock", s.selectedTool)
        assertEquals(file, s.pendingUri)
        assertTrue(s.showPasswordDialog)
    }

    @Test fun organiserCountsAsOpenOnlyWithItsFileAndTool() {
        val s = PdfToolsUiState()
        s.showOrganizerSheet = true
        assertFalse(s.organiserOpen)
        s.select("rotate", file)
        assertTrue(s.organiserOpen)
        s.showOrganizerSheet = false
        assertFalse(s.organiserOpen)
    }

    @Test fun failureOffersFollowTheTool() {
        // A one-file PDF tool: all three ways on.
        assertEquals(FailureOffers(retry = true, chooseAnother = true, repair = true), failureOffers("compress", hasFile = true, hasCard = true))
        // Its file gone: no Try again and no Repair, but another file can be chosen.
        assertEquals(FailureOffers(retry = false, chooseAnother = true, repair = false), failureOffers("compress", hasFile = false, hasCard = true))
        // A picture tool is never offered Repair.
        assertFalse(failureOffers("compress_img", hasFile = true, hasCard = true).repair)
        // Repair itself is not offered Repair again.
        assertFalse(failureOffers("repair", hasFile = true, hasCard = true).repair)
        // A tool that starts from several files can only be picked again.
        assertEquals(FailureOffers(retry = false, chooseAnother = true, repair = false), failureOffers("merge", hasFile = true, hasCard = true))
        // No tile to go back to, or no tool: only Close.
        assertFalse(failureOffers("merge", hasFile = true, hasCard = false).chooseAnother)
        assertEquals(FailureOffers(retry = false, chooseAnother = false, repair = false), failureOffers(null, hasFile = false, hasCard = false))
    }

    @Test fun closingAFailureKeepsTheUnlockedCopyWhileAnEditorUsesIt() {
        assertTrue(forgetsUnlockedCopyOnFailureDismiss(formOpen = false, editorOpen = false))
        assertFalse(forgetsUnlockedCopyOnFailureDismiss(formOpen = true, editorOpen = false))
        assertFalse(forgetsUnlockedCopyOnFailureDismiss(formOpen = false, editorOpen = true))
    }

    /** Accepts only what a Bundle can hold, as the saved-state registry does. */
    private val bundleScope = SaverScope { it is Serializable || it is Parcelable }

    private fun roundTrip(s: PdfToolsUiState): PdfToolsUiState {
        val saved = with(PdfToolsUiState.Saver) { bundleScope.save(s) }!!
        return PdfToolsUiState.Saver.restore(saved)!!
    }

    @Test fun compareFromOneFileMakesItTheOriginal() {
        val s = PdfToolsUiState()
        assertTrue(s.showOptionsFor("compare", file))
        assertEquals(listOf(file, null), s.compareFiles)
    }

    @Test fun batchFromOneFileIsABatchOfOne() {
        val s = PdfToolsUiState().apply { batchTrimmed = true }
        assertTrue(s.showOptionsFor("batch", file))
        assertEquals(listOf(file), s.batchFiles)
        assertFalse(s.batchTrimmed)
    }

    private val second = Uri.parse("content://test/second.pdf")

    @Test fun mergeKeepsTheArrangedFilesUntilAResult() {
        val s = PdfToolsUiState()
        s.lastMergeInterleave = true
        s.arrangeMerge(listOf(file, second))
        // A new set of files starts file after file.
        assertFalse(s.lastMergeInterleave)
        assertEquals(listOf(file, second), s.ordering)

        s.mergeConfirmed(listOf(second, file), MergeOptions(interleave = true, reverseSecond = false))
        assertNull(s.ordering)
        assertEquals(listOf(second, file), s.lastMergeOrder)
        assertEquals(MergeOptions(interleave = true, reverseSecond = false), s.lastMergeOptions)

        // A failure's "Choose another file" brings the arranged list back instead of the picker.
        assertTrue(s.bringBackLastRun("merge"))
        assertEquals(listOf(second, file), s.ordering)

        s.forgetLastRun()
        assertNull(s.lastMergeOrder)
        assertFalse(s.lastMergeInterleave)
        assertFalse(s.bringBackLastRun("merge"))
    }

    @Test fun reverseSecondIsKeptOnlyWithAlternatePages() {
        val s = PdfToolsUiState()
        s.mergeConfirmed(listOf(file, second), MergeOptions(interleave = false, reverseSecond = false))
        assertTrue(s.lastMergeReverse)
    }

    @Test fun compareSlotsAndTheLastPair() {
        val s = PdfToolsUiState()
        // The single picker does nothing while the page is closed.
        s.fillCompareSlot(file)
        assertNull(s.compareFiles)

        s.compareFiles = listOf(file)
        s.compareSlot = 1
        s.fillCompareSlot(second)
        assertEquals(listOf(file, second), s.compareFiles)

        s.compareConfirmed(file, second)
        assertNull(s.compareFiles)
        assertEquals("compare", s.selectedTool)
        assertTrue(s.bringBackLastRun("compare"))
        assertEquals(listOf(file, second), s.compareFiles)
        // Another tool's failure brings back nothing.
        assertFalse(PdfToolsUiState().bringBackLastRun("compress"))
    }

    @Test fun imagesToPdfGoesForwardAndBackOneStep() {
        val s = PdfToolsUiState().apply { imagesToOrder = listOf(file) }
        s.imagesArranged(listOf(second, file))
        assertNull(s.imagesToOrder)
        assertEquals(listOf(second, file), s.imagesToConvert)
        s.backToImageOrder(listOf(second, file))
        assertNull(s.imagesToConvert)
        assertEquals(listOf(second, file), s.imagesToOrder)
    }

    @Test fun pickedFilesSurviveARotation() {
        val s = PdfToolsUiState().apply {
            ordering = listOf(file, second)
            lastMergeOrder = listOf(second, file)
            lastMergeInterleave = true
            lastMergeReverse = false
            imagesToOrder = listOf(file)
            imagesToConvert = listOf(second)
            compareFiles = listOf(null, second)
            compareSlot = 1
            lastCompare = listOf(file, second)
            batchFiles = listOf(file, second)
            batchTrimmed = true
            insertBase = listOf(0, 90, 2, 0)
        }
        val r = roundTrip(s)
        assertEquals(listOf(file, second), r.ordering)
        assertEquals(listOf(second, file), r.lastMergeOrder)
        assertTrue(r.lastMergeInterleave)
        assertFalse(r.lastMergeReverse)
        assertEquals(listOf(file), r.imagesToOrder)
        assertEquals(listOf(second), r.imagesToConvert)
        assertEquals(listOf(null, second), r.compareFiles)
        assertEquals(1, r.compareSlot)
        assertEquals(listOf(file, second), r.lastCompare)
        assertEquals(listOf(file, second), r.batchFiles)
        assertTrue(r.batchTrimmed)
        assertEquals(listOf(0, 90, 2, 0), r.insertBase)
    }

    @Test fun cropStagedAndClosed() {
        val s = PdfToolsUiState()
        s.cropStaged(file, "resize", "/cache/precrop_1.jpg")
        assertEquals(file, s.activeCropUri)
        assertEquals("resize", s.cropReturn)
        assertEquals("/cache/precrop_1.jpg", s.activeCropSourcePath)
        s.cropClosed()
        assertNull(s.activeCropUri)
        assertNull(s.cropReturn)
        assertNull(s.activeCropSourcePath)
    }

    @Test fun optionsSettingsAreForgottenOnlyForAnotherFile() {
        val s = PdfToolsUiState()
        // The first file: nothing kept yet to forget.
        assertFalse(s.optionsNowFor(file))
        assertEquals(file, s.optionsFor)
        // The same file again (Try again), or no file: the settings stay.
        assertFalse(s.optionsNowFor(file))
        assertFalse(s.optionsNowFor(null))
        assertEquals(file, s.optionsFor)
        // Another file: the last one's settings go.
        assertTrue(s.optionsNowFor(second))
        assertEquals(second, s.optionsFor)
    }

    @Test fun cropAndSaveStateSurvivesARotation() {
        val s = PdfToolsUiState().apply {
            cropStaged(file, "convert:2", "/cache/crop_staged_1.png")
            savingEditor = EDITOR_BOOKMARKS
            saveSourcePath = "/cache/results/out.pdf"
            optionsFor = second
        }
        val r = roundTrip(s)
        assertEquals(file, r.activeCropUri)
        assertEquals("convert:2", r.cropReturn)
        assertEquals("/cache/crop_staged_1.png", r.activeCropSourcePath)
        assertEquals(EDITOR_BOOKMARKS, r.savingEditor)
        assertEquals("/cache/results/out.pdf", r.saveSourcePath)
        assertEquals(second, r.optionsFor)
    }

    /** Add scan to PDF: the page-placement screen comes back after Android restarts the activity. */
    @Test fun scannedPagesBeingPlacedSurviveARestart() {
        val scan = ToolScanPages(
            listOf(file, second), listOf(CropQuad.DEFAULT, CropQuad.DEFAULT),
            listOf(PageFilter.AUTO, PageFilter.ORIGINAL), listOf(null, PageAdjustments(brightness = 0.25f))
        )
        val s = PdfToolsUiState().apply { selectedTool = "add_scan"; pendingUri = file; scanPlacement = scan }
        val r = roundTrip(s)
        assertEquals(scan, r.scanPlacement)
        assertTrue(r.pageUp)
    }

    @Test fun freshStateRestoresAsFresh() {
        val r = roundTrip(PdfToolsUiState())
        assertNull(r.selectedTool)
        assertNull(r.pendingUri)
        assertNull(r.pendingImageUris)
        assertEquals("organize", r.organizerMode)
        assertEquals(TextExportFormat.WORD, r.pdfTextFormat)
        assertEquals(emptySet<String>(), openPages(r))
        assertNull(r.ordering)
        assertNull(r.compareFiles)
        assertNull(r.batchFiles)
        assertNull(r.insertBase)
        assertNull(r.scanPlacement)
        assertTrue(r.lastMergeReverse)
        assertEquals(0, r.compareSlot)
        assertNull(r.activeCropSourcePath)
        assertNull(r.savingEditor)
        assertNull(r.optionsFor)
    }

    @Test fun everyFieldSurvivesARotation() {
        val other = Uri.parse("content://test/photo.jpg")
        val s = PdfToolsUiState().apply {
            select("rotate", file)
            showOptionsFor("rotate", file)
            pendingImageUris = listOf(file, other)
            officeUri = other
            straightenUri = file
            repeatPending = "compress"
            chooserTileId = "convert"
            pdfTextFormat = TextExportFormat.EXCEL
            showOcrDialog = true; showCompressDialog = true; showCompressImageDialog = true; showConvertImageDialog = true
            showResizeImageDialog = true; showEnhanceImagePage = true; showPassportPage = true; showImageToTextPage = true; showPdfToImagesDialog = true
            showExtractImagesPage = true; showRepairPage = true; showPasswordDialog = true; showSplitDialog = true
            showWatermarkDialog = true; showPageNumbersDialog = true; showGreyscaleDialog = true; showInvertDialog = true
            showFlattenDialog = true; showCropPdfDialog = true; showRedactDialog = true; showNupDialog = true
            showPdfADialog = true; showRedactBoxesEditor = true; showHeaderFooterDialog = true; showSanitisePage = true
            showPdfToTextDialog = true; showTranslatePage = true
        }
        val r = roundTrip(s)
        assertEquals("rotate", r.selectedTool)
        assertEquals(file, r.pendingUri)
        assertEquals(listOf(file, other), r.pendingImageUris)
        assertEquals(other, r.officeUri)
        assertEquals("compress", r.repeatPending)
        assertEquals("convert", r.chooserTileId)
        assertEquals(organiserModeFor("rotate") ?: "rotate", r.organizerMode)
        assertEquals(TextExportFormat.EXCEL, r.pdfTextFormat)
        assertEquals(openPages(s), openPages(r))
        assertEquals(29, openPages(r).size)
    }

    /** One value for every tool says that something fills the tab: a page whose flag is not in it would show the tools list behind it. */
    @Test fun everyPageFlagCountsAsAPageThatIsUp() {
        fun ready() = PdfToolsUiState().apply { select("organize", file); pendingImageUris = listOf(file) }
        assertFalse(PdfToolsUiState().pageUp)
        assertFalse("a chosen file alone is not a page", ready().pageUp)
        val flags = PdfToolsUiState::class.java.methods.filter { it.name.startsWith("setShow") && it.parameterTypes.contentEquals(arrayOf(Boolean::class.java)) }
        assertTrue("found ${flags.size} flags", flags.size >= 27)
        flags.forEach { flag -> assertTrue(flag.name, ready().also { flag.invoke(it, true) }.pageUp) }
        assertTrue(ready().apply { toolPageId = "split" }.pageUp)
        assertTrue(ready().apply { straightenUri = file }.pageUp)
        assertTrue(ready().apply { officeUri = file }.pageUp)
        // A flag whose file is gone draws nothing, so it must not blank the tab either.
        assertFalse(PdfToolsUiState().apply { showOrganizerSheet = true; showCompressDialog = true }.pageUp)
    }

    /** While a page's Save runs the tab is free (the job can be in the background); a cancelled or failed Save brings the same page back. */
    @Test fun aPageHiddenForItsSaveIsNotUpAndComesBackWhenNothingWasSaved() {
        val pages = listOf<Pair<String, PdfToolsUiState.() -> Unit>>(
            PAGE_WATERMARK to { showWatermarkDialog = true }, PAGE_HEADER_FOOTER to { showHeaderFooterDialog = true },
            PAGE_CROP_PDF to { showCropPdfDialog = true }, PAGE_REDACT_BOXES to { showRedactBoxesEditor = true },
            PAGE_ORGANISE to { showOrganizerSheet = true }, PAGE_STRAIGHTEN to { straightenUri = file },
            PAGE_MERGE to { ordering = listOf(file) }, PAGE_IMAGES to { imagesToConvert = listOf(file) }
        )
        pages.forEach { (page, open) ->
            val ui = PdfToolsUiState().apply { select("organize", file); open() }
            assertTrue(page, ui.pageUp)
            ui.holdWhileSaving(page)
            assertFalse(page, ui.pageUp)
            // What the screen does for SaveOutcome.REOPEN: only the hold ends.
            ui.savingEditor = null
            assertTrue("$page is back", ui.pageUp)
            ui.holdWhileSaving(page)
            ui.giveUpHeldPage()
            assertFalse("$page is closed", ui.pageUp)
        }
    }

    @Test fun scannedPagesInImagesToPdfAreRememberedUntilTheirPdfIsMade() {
        val scan = ToolScanPages(listOf(file), listOf(CropQuad.DEFAULT), listOf(PageFilter.AUTO), listOf(null))
        val ui = PdfToolsUiState().apply { imagesToOrder = listOf(file); imagesScansUsed = listOf(scan); imagesArranged(listOf(file)) }
        ui.holdWhileSaving(PAGE_IMAGES)
        // The save failed: the page is back and the next try still knows whose scan to remove from "Unsaved scans".
        ui.savingEditor = null
        assertEquals(listOf(scan), ui.imagesScansUsed)
        ui.closeHeld(PAGE_IMAGES)
        assertTrue("the next PDF does not take them for its own", ui.imagesScansUsed.isEmpty())
    }

    @Test fun scansOfAGivenUpImagesPageAreHandedBackAndOthersAreNot() {
        val scan = ToolScanPages(listOf(file), listOf(CropQuad.DEFAULT), listOf(PageFilter.AUTO), listOf(null))
        val given = mutableListOf<List<ToolScanPages>>()
        val ui = PdfToolsUiState().apply { imagesToConvert = listOf(file); imagesScansUsed = listOf(scan); onScansGivenUp = { given += it } }
        ui.giveUpHeldPage()
        assertTrue("the page is not hidden for a save: it keeps them", given.isEmpty())
        ui.holdWhileSaving(PAGE_IMAGES)
        ui.giveUpHeldPage()
        assertEquals(listOf(listOf(scan)), given)
        assertTrue(ui.imagesScansUsed.isEmpty())
    }
}
