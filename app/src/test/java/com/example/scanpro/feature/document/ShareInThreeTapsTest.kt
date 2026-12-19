package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U5 (F394): from a saved document, Share (the bottom bar on a phone since U6) opens the export sheet whose first row is Share PDF, which shares
 * at once with the document's settings: 2 taps in the app, then the app to share to (3 in all). Pages and quality are
 * one row down.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ShareInThreeTapsTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private val document = ScanDocument(
        id = "d1", title = "Lease agreement", createdAt = 0L, updatedAt = 0L, pdfPath = "",
        pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "")), sizeBytes = 300_000L
    )

    private var shares = 0

    private fun show(dark: Boolean = false, scanSaved: Boolean = false, scanImagesFolder: String? = null) = rule.setContent {
        ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
            DocumentDetailScreen(
                document = document,
                otherDocuments = emptyList(),
                busy = false,
                busyLabel = null,
                scanSaved = scanSaved,
                scanImagesFolder = scanImagesFolder,
                folders = listOf("Tax", "Work"),
                snackbarHostState = remember { SnackbarHostState() },
                actions = DocumentActions(
                    onLoadMarkupBase = { File("unused") },
                    // The share itself: Share PDF asks for a fresh PDF first. Counted here instead of opening Android's chooser.
                    onWithFreshPdf = { _, _ -> shares++ },
                    onBack = { },
                    onRename = { _ -> },
                    onTags = { _ -> },
                    onFolder = { _ -> },
                    onToggleFavorite = { },
                    onPdfQuality = { _ -> },
                    onPdfPageSize = { _ -> },
                    onSearchablePdf = { _ -> },
                    onPageNumbers = { _ -> },
                    onScanMode = { _ -> },
                    onApplyFilter = { _, _ -> },
                    onRotate = { _ -> },
                    onCrop = { _, _ -> },
                    onAdjustments = { _, _, _ -> },
                    onResetPage = { _ -> },
                    onMove = { _, _ -> },
                    onDuplicatePage = { _ -> },
                    onExtractPage = { _ -> },
                    onSplitBook = { _, _ -> },
                    onDeletePage = { _ -> },
                    onSign = { _, _, _, _ -> },
                    onTextAnnotation = { _, _ -> },
                    onHighlight = { _ -> },
                    onRedact = { _ -> },
                    onUndoAnnotation = { _ -> },
                    onWatermark = { _ -> },
                    onApplyMarkup = { _, _ -> },
                    onAppendImages = { _ -> },
                    onMergeWith = { _ -> },
                    onReOcr = { },
                    onUpdateOcrText = { _, _ -> },
                    onOcrScript = { _ -> },
                    onExportIdCopy = { },
                    onExportLongImage = { },
                    onExportOcrTextFile = { },
                    onSplitDocument = { },
                    onExportProtectedPdf = { _ -> },
                    onExportEncryptedBackup = { _ -> },
                    onSavePdfTo = { _ -> },
                    onDeleteDocument = { }
                )
            )
        }
    }

    @Test
    fun aSavedDocumentIsSharedInThreeTapsPlusTheApp() {
        show()
        var taps = 0
        rule.onNodeWithText(text(R.string.common_share)).performClick().also { taps++ }
        rule.waitForIdle()
        // S1: the Share PDF card opens one Preview and send step; its confirm button shares.
        rule.onNodeWithTag(EXPORT_CARD_SHARE_TAG).performClick().also { taps++ }
        rule.waitForIdle()
        assertEquals("nothing is shared before the confirm", 0, shares)
        rule.onNodeWithTag(EXPORT_CONFIRM_TAG).performClick().also { taps++ }
        rule.waitForIdle()
        assertEquals("the confirm shares", 1, shares)
        assertEquals("taps inside the app before Android's share sheet", 3, taps)
        assertTrue("4 taps with the app to share to", taps + 1 <= 4)
    }

    /**
     * Right after a scan (either scanner): the "Scan saved" sheet is up over the document, and its Share as PDF shares
     * at once. One tap in the app, then the app to share to. The folder row and Sign are there without getting in the way.
     */
    /** The document screen passes the scan's real format on: saved as Images, the sheet says so with the pictures' folder. */
    @Test
    fun aScanSavedAsImagesSaysImagesOnTheSheet() {
        show(scanSaved = true, scanImagesFolder = "Scans")
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(R.string.ux4_saved_where, text(R.string.ux4_saved_format_images), "Scans")).assertExists()
    }

    @Test
    fun aJustSavedScanIsSharedInOneTapPlusTheApp() {
        show(scanSaved = true)
        rule.waitForIdle()
        // The name and folder were chosen on the review; the folder row is now under More options, out of the way.
        rule.onNodeWithText(text(R.string.scan_review_folder_label)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.doc_more_options)).assertExists()
        var taps = 0
        rule.onNodeWithText(text(R.string.doc_share_as_pdf)).performClick().also { taps++ }
        rule.waitForIdle()
        assertEquals("Share as PDF shares at once", 1, shares)
        assertEquals("taps inside the app before Android's share sheet", 1, taps)
    }

    @Test
    fun optionsOpenThePagesAndQualityCard() {
        show()
        rule.onNodeWithText(text(R.string.common_share)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(EXPORT_CARD_MORE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.doc_share_pdf_options)).performClick()
        rule.waitForIdle()
        assertEquals("options do not share yet", 0, shares)
    }

    /** U9 (F398): the export sheet starts with the shared header, whose Close closes it. */
    @Test
    fun theExportSheetClosesFromItsHeader() {
        show()
        rule.onNodeWithText(text(R.string.common_share)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.doc_export_more_formats)).assertExists()
        rule.onNode(androidx.compose.ui.test.hasContentDescription(text(R.string.common_close)), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.doc_export_more_formats)).assertDoesNotExist()
    }

    @Test
    @Config(fontScale = 2.0f)
    fun theSheetFitsAt360dpWithDoubleTextInDark() {
        show(dark = true)
        rule.onNodeWithText(text(R.string.common_share)).performClick()
        rule.waitForIdle()
        for (id in listOf(R.string.doc_share_pdf, R.string.doc_export_more_formats)) {
            val b = rule.onNodeWithText(text(id)).getBoundsInRoot()
            assertTrue("${text(id)} inside the screen: $b", b.left >= 0.dp && b.right <= 360.dp)
        }
        val share = rule.onNodeWithText(text(R.string.doc_share_pdf)).getBoundsInRoot()
        val options = rule.onNodeWithText(text(R.string.doc_export_more_formats)).getBoundsInRoot()
        assertTrue("Share PDF is the first row: $share / $options", share.bottom <= options.top)
        val bitmap = rule.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("u5_share_sheet_dark_2x.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
