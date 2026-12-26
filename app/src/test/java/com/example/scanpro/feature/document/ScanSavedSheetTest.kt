package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onFirst
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.intelligence.BusinessCard
import com.example.scanpro.intelligence.DocumentIntelligenceEngine
import com.example.scanpro.intelligence.DocumentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The "scan saved" sheet: smart action by document type, one-tap Copy text / Add pages, Scan another. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi", application = Application::class)
class ScanSavedSheetTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private val receiptText = "BLUE BOTTLE COFFEE\nLatte 4.50\nCroissant 3.20\nSubtotal 7.70\nTax 0.67\nTotal $8.37\nThank you\n03/10/2026"

    private fun document(text: String) = ScanDocument(
        id = "d1", title = "Receipt Blue Bottle Coffee", createdAt = 0L, updatedAt = 0L, pdfPath = "",
        pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = text)), sizeBytes = 182_000L
    )

    private val copied = mutableListOf<String>()
    private var addedPages = 0
    private var scannedAnother = 0
    private var dismissed = 0
    private val renamed = mutableListOf<String>()
    private var sharedPdf = 0
    private var folderAsked = 0
    private var signed = 0

    private val current = mutableStateOf<ScanDocument?>(null)
    private var reading by mutableStateOf(false)

    private fun show(document: ScanDocument, highlight: ScanHighlight?, folderAndSign: Boolean = true) = compose.setContent {
        current.value = document
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            ScanSavedSheet(
                document = current.value!!, busy = false, onRename = { renamed += it }, readingText = reading,
                onSharePdf = { sharedPdf++ }, onShareJpg = {}, onSaveToDevice = {}, onSaveToDrive = {}, onPrint = {},
                onDismiss = { dismissed++ },
                highlight = highlight,
                onCopy = { copied += it },
                onAddPages = { addedPages++ },
                onScanAnother = { scannedAnother++ },
                onChooseFolder = if (folderAndSign) ({ folderAsked++ }) else null,
                onSign = if (folderAndSign) ({ signed++ }) else null
            )
        }
    }

    /** The name is plain text until it is tapped (F904). */
    private fun openName() {
        compose.onNodeWithTag(SCAN_SAVED_RENAME_TAG).performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** Everything but the name, Share as PDF, the quick actions and Done is under More (owner's decision, 2026-12-17; F904). */
    private fun openMore() {
        compose.onNodeWithTag(SCAN_SAVED_MORE_TAG).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun bounds(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aReceiptShowsItsTotalAndCopiesIt() {
        val insights = DocumentIntelligenceEngine.analyze(receiptText)
        val highlight = scanHighlight(insights, null, receiptText)
        assertEquals(ScanHighlight.Bill(DocumentKind.RECEIPT, "$8.37", "03/10/2026"), highlight)
        show(document(receiptText), highlight)
        compose.onNodeWithText(app.getString(R.string.saved_searchable), substring = true).assertExists()
        compose.onAllNodesWithText(app.getString(R.string.doc_saved_total, "$8.37"), substring = true).assertCountEquals(0)
        compose.onNodeWithText(app.getString(R.string.doc_saved_copy_text)).performClick()
        assertEquals(receiptText, copied.last())
        assertEquals("copying keeps the sheet open", 0, dismissed)
        openMore()
        compose.onNodeWithText(app.getString(R.string.doc_saved_total, "$8.37"), substring = true).assertExists()
        capture("scan_saved_receipt")
        compose.onNodeWithText(app.getString(R.string.doc_saved_copy_total)).performScrollTo().performClick()
        assertEquals(listOf(receiptText, "$8.37"), copied)
    }

    @Test
    fun aBusinessCardOffersAddToContacts() {
        val card = BusinessCard(name = "Priya Raman", company = "Acme Labs", phones = listOf("+91 98450 12345"))
        val highlight = scanHighlight(DocumentIntelligenceEngine.analyze("x"), card, "Priya Raman\nAcme Labs")
        assertEquals(ScanHighlight.Contact("Priya Raman", "Acme Labs"), highlight)
        show(document("Priya Raman\nAcme Labs\n+91 98450 12345"), highlight)
        openMore()
        compose.onNodeWithText("Priya Raman · Acme Labs").assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_add_to_contacts)).assertExists()
        capture("scan_saved_card")
    }

    @Test
    fun aPageWithNoTextOffersNoCopyText() {
        show(document(""), null)
        compose.onAllNodesWithText(app.getString(R.string.doc_saved_copy_text)).assertCountEquals(0)
        compose.onNodeWithText(app.getString(R.string.doc_share_as_pdf)).assertExists()
        openMore()
        compose.onNodeWithText(app.getString(R.string.doc_saved_add_pages)).assertExists()
    }

    @Test
    fun scanAnotherAndAddPagesLeaveTheSheet() {
        show(document("Some letter text"), null)
        compose.onAllNodesWithText(app.getString(R.string.doc_saved_copy_total)).assertCountEquals(0)
        openMore()
        compose.onNodeWithText(app.getString(R.string.doc_saved_add_pages)).performScrollTo().performClick()
        assertEquals(1, addedPages)
        assertEquals(1, dismissed)
    }

    @Test
    fun scanAnother() {
        show(document(""), null)
        // No text read: nothing to search or copy, so no Searchable badge.
        compose.onAllNodesWithText(app.getString(R.string.saved_searchable), substring = true).assertCountEquals(0)
        // Done and Scan another are pinned below the scrolling options (U11), so neither needs scrolling or More options.
        compose.onNodeWithText(app.getString(R.string.common_done)).assertExists()
        compose.onNodeWithText(app.getString(R.string.scan_code_scan_another)).performClick()
        assertEquals(1, scannedAnother)
        assertEquals(1, dismissed)
    }

    private val openThumbnail = SemanticsMatcher("thumbnail opens the document") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == app.getString(R.string.msg_open)
    }

    @Test
    fun tappingTheThumbnailKeepsATypedName() {
        show(document("").copy(title = "Scan 1"), null)
        openName()
        compose.onNode(hasSetTextAction()).performTextReplacement("Bill")
        compose.onNode(openThumbnail).performClick()
        compose.waitForIdle()
        assertEquals(listOf("Bill"), renamed)
        assertEquals(1, dismissed)
    }

    @Test
    fun tappingTheThumbnailWithTheNameUnchangedDoesNotRename() {
        show(document("").copy(title = "Scan 1"), null)
        compose.onNode(openThumbnail).performClick()
        compose.waitForIdle()
        assertEquals(emptyList<String>(), renamed)
        assertEquals(1, dismissed)
    }

    /** The folder is shown with the name and changed from the sheet, which stays open for it. */
    @Test
    fun theFolderRowShowsWhereTheScanIsAndOpensThePickerWithoutClosingTheSheet() {
        show(document(""), null)
        openMore()
        compose.onNodeWithText(app.getString(R.string.scan_review_folder_label)).assertExists()
        compose.onNodeWithText(app.getString(R.string.lib_no_folder)).assertExists()
        compose.onNodeWithTag(SCAN_SAVED_FOLDER_TAG).performScrollTo().performClick()
        assertEquals(1, folderAsked)
        assertEquals("choosing a folder keeps the sheet open", 0, dismissed)
    }

    @Test
    fun aScanSavedIntoAFolderShowsThatFolder() {
        show(document("").copy(folderName = "Tax 2026"), null)
        openMore()
        compose.onNodeWithText("Tax 2026").assertExists()
        compose.onAllNodesWithText(app.getString(R.string.lib_no_folder)).assertCountEquals(0)
        capture("scan_saved_folder_row")
    }

    /** Sign sits with the other follow-ups and opens the signing tool once the sheet has closed. */
    @Test
    fun signIsAQuickActionAndLeavesTheSheet() {
        show(document(""), null)
        compose.onNodeWithText(app.getString(R.string.doc_sign)).performScrollTo().performClick()
        assertEquals(1, signed)
        assertEquals(1, dismissed)
    }

    @Test
    fun withoutAFolderPickerOrSigningToolNeitherIsOffered() {
        show(document(""), null, folderAndSign = false)
        openMore()
        compose.onAllNodesWithText(app.getString(R.string.scan_review_folder_label)).assertCountEquals(0)
        compose.onAllNodesWithText(app.getString(R.string.doc_sign)).assertCountEquals(0)
    }

    /** Sharing the PDF stays one tap, with the folder row and Sign added. */
    @Test
    fun shareAsPdfIsStillOneTap() {
        show(document("Some letter text"), null)
        compose.onNodeWithText(app.getString(R.string.doc_share_as_pdf)).performClick()
        assertEquals(1, sharedPdf)
        assertEquals(1, dismissed)
    }

    /**
     * The smallest phone at twice the text size, with a long folder name: every row stays inside the 320 dp width, the
     * folder row keeps a bounded height (two lines of name at most), the options scroll down to Sign, and Done stays
     * pinned on screen under them.
     */
    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2.0f)
    fun fitsAt320dpWithDoubleTextAndScrollsToSign() {
        show(document("Some letter text").copy(folderName = "Household bills and insurance papers for the flat in Bengaluru 2026"), null)
        compose.waitForIdle()
        val density = app.resources.displayMetrics.density
        val width = 320f * density
        val height = 640f * density
        val share = bounds(app.getString(R.string.doc_share_as_pdf))
        assertTrue("Share as PDF inside the screen: $share", share.left >= 0f && share.right <= width)
        val done = bounds(app.getString(R.string.common_done))
        assertTrue("Done is pinned on screen: $done", done.left >= 0f && done.right <= width && done.bottom <= height)
        openMore()
        compose.onNodeWithTag(SCAN_SAVED_FOLDER_TAG).performScrollTo()
        compose.waitForIdle()
        val folder = compose.onNodeWithTag(SCAN_SAVED_FOLDER_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("folder row inside the screen: $folder", folder.left >= 0f && folder.right <= width)
        assertTrue("folder row at least 48 dp tall: $folder", folder.height >= 48f * density - 1f)
        // A label line and two lines of name at 200 %: far less than this; an unbounded name would be many lines.
        assertTrue("folder row height is bounded: $folder", folder.height <= 160f * density)
        compose.onNodeWithText(app.getString(R.string.doc_sign)).performScrollTo()
        compose.waitForIdle()
        val sign = bounds(app.getString(R.string.doc_sign))
        assertTrue("Sign inside the screen after scrolling: $sign", sign.left >= 0f && sign.right <= width && sign.bottom <= done.top + 1f)
        val doneAfter = bounds(app.getString(R.string.common_done))
        assertEquals("Done does not move when the options scroll", done.top, doneAfter.top, 1f)
        capture("scan_saved_320dp_2x_folder_sign")
        compose.onNodeWithText(app.getString(R.string.doc_share_as_pdf)).performScrollTo().performClick()
        assertEquals("still one tap to share", 1, sharedPdf)
    }

    /** The first view of the sheet: the name, Share as PDF, Copy text when there is text, Scan another, Done and one More options row; nothing else. */
    @Test
    fun theSheetShowsOnlyTheEssentialsUntilMoreOptionsIsOpened() {
        show(document("Some letter text"), null)
        compose.onNodeWithText("Receipt Blue Bottle Coffee").assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_share_as_pdf)).assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_saved_copy_text)).assertExists()
        compose.onNodeWithText(app.getString(R.string.common_done)).assertExists()
        compose.onNodeWithText(app.getString(R.string.common_more)).assertExists()
        compose.onNodeWithText(app.getString(R.string.saved_to_phone)).assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_sign)).assertExists()
        compose.onNodeWithText(app.getString(R.string.scan_code_scan_another)).assertExists()
        for (hidden in listOf(
            R.string.scan_review_folder_label, R.string.doc_share_as_jpg,
            R.string.doc_save_to_google_drive, R.string.doc_print,
            R.string.doc_saved_add_pages
        )) compose.onAllNodesWithText(app.getString(hidden)).assertCountEquals(0)
        openMore()
        for (shown in listOf(
            R.string.scan_review_folder_label, R.string.doc_share_as_jpg,
            R.string.doc_save_to_google_drive, R.string.doc_print,
            R.string.doc_saved_add_pages
        )) compose.onNodeWithText(app.getString(shown)).performScrollTo().assertExists()
        // Scan another is beside Done, once: it is no longer repeated under More options.
        compose.onAllNodesWithText(app.getString(R.string.scan_code_scan_another)).assertCountEquals(1)
    }

    /** The text is read after the save: the name the text gives shows in an untouched field, and is not written back as the old one. */
    @Test
    fun anUntouchedNameFollowsTheTitleTheTextGivesAndIsNotWrittenBack() {
        show(document("").copy(title = "Scan 2026-12-17 10-31"), null)
        compose.onNodeWithText("Scan 2026-12-17 10-31").assertExists()
        current.value = current.value!!.copy(title = "Invoice Acme Traders")
        compose.waitForIdle()
        compose.onNodeWithText("Invoice Acme Traders").assertExists()
        compose.onNodeWithText(app.getString(R.string.common_done)).performClick()
        compose.waitForIdle()
        assertEquals("closing the sheet does not rename the document back", emptyList<String>(), renamed)
        assertEquals(1, dismissed)
    }

    @Test
    fun aNameTheUserTypedIsKeptWhenTheTextGivesAnotherTitle() {
        show(document("").copy(title = "Scan 2026-12-17 10-31"), null)
        openName()
        compose.onNode(hasSetTextAction()).performTextReplacement("Flat lease")
        current.value = current.value!!.copy(title = "Invoice Acme Traders")
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.common_done)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("Flat lease"), renamed)
    }

    /** A quiet "Reading text…" shows while the text is read, and gives way to the Searchable chip when it is there. */
    @Test
    fun readingTextShowsQuietlyThenGivesWayToTheSearchableChip() {
        reading = true
        show(document(""), null)
        compose.onNodeWithTag(SCAN_SAVED_READING_TAG).assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_reading_text)).assertExists()
        compose.onAllNodesWithText(app.getString(R.string.saved_searchable), substring = true).assertCountEquals(0)
        compose.onAllNodesWithText(app.getString(R.string.doc_saved_copy_text)).assertCountEquals(0)
        // W2-I: Share as PDF now waits for the text (see ScanSavedShareWaitTest); "Share now" does not.
        compose.onNodeWithText(app.getString(R.string.doc_share_as_pdf)).performClick()
        assertEquals(0, sharedPdf)
        compose.onNodeWithText(app.getString(R.string.ux3_share_now)).performClick()
        assertEquals(1, sharedPdf)
    }

    @Test
    fun theReadingIndicatorGoesAndTheChipAndCopyTextComeOnceTheTextIsThere() {
        reading = true
        show(document(""), null)
        current.value = current.value!!.copy(pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "Some letter text")))
        reading = false
        compose.waitForIdle()
        compose.onAllNodesWithTag(SCAN_SAVED_READING_TAG).assertCountEquals(0)
        compose.onNodeWithText(app.getString(R.string.saved_searchable), substring = true).assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_saved_copy_text)).assertExists()
    }

    /** Bounded at the smallest phone and twice the text size: the reading line, Copy text and More options stay inside the width. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2.0f)
    fun theReadingLineAndEssentialsFitAt320dpWithDoubleText() {
        reading = true
        show(document(""), null)
        compose.waitForIdle()
        val density = app.resources.displayMetrics.density
        val width = 320f * density
        val reading = compose.onNodeWithTag(SCAN_SAVED_READING_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("reading line inside the screen: $reading", reading.left >= 0f && reading.right <= width)
        assertTrue("reading line is one bounded row: $reading", reading.height <= 64f * density)
        // At twice the text size on the smallest phone the quick actions are rows of their own: More is a short scroll away.
        compose.onNodeWithTag(SCAN_SAVED_MORE_TAG).performScrollTo()
        compose.waitForIdle()
        val more = compose.onNodeWithTag(SCAN_SAVED_MORE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("More options inside the screen: $more", more.left >= 0f && more.right <= width && more.height >= 48f * density - 1f)
        for (id in listOf(R.string.doc_share_as_pdf, R.string.common_done)) {
            val b = bounds(app.getString(id))
            assertTrue("${app.getString(id)} inside the screen: $b", b.left >= 0f && b.right <= width)
        }
    }

    @Test
    fun highlightRules() {
        // A plain letter, or a receipt with no total line, gets no smart action.
        assertNull(scanHighlight(DocumentIntelligenceEngine.analyze("Dear Sir, thank you for your letter."), null, "Dear Sir"))
        val noTotal = "Receipt\nCash\nThank you"
        assertNull(scanHighlight(DocumentIntelligenceEngine.analyze(noTotal), null, noTotal))
        // The grand total wins over a subtotal; amount due counts.
        assertEquals("1,250.00", DocumentIntelligenceEngine.total("Subtotal 1,100.00\nGST 150.00\nGrand Total 1,250.00"))
        assertEquals("₹ 540", DocumentIntelligenceEngine.total("Items 3\nAmount due ₹ 540"))
        assertTrue(DocumentIntelligenceEngine.total("Sub-total 9.99") == null)
    }

    /** TalkBack announces "Scan saved" when the sheet appears. */
    @Test
    fun theScanSavedHeadingIsAnAssertiveLiveRegion() {
        show(document("Hello"), null)
        val node = compose.onAllNodesWithText(app.getString(R.string.doc_scan_saved), useUnmergedTree = true).onFirst().fetchSemanticsNode()
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Assertive, node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion))
    }

    /** The saving line under the title (Files, an open document) is read politely when it changes. */
    @Test
    fun theSavingLineIsAPoliteLiveRegion() {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { com.example.scanpro.core.designsystem.TitleWithStatus("Files", "Saving scan: page 2 of 3…") }
        }
        val node = compose.onNodeWithText("Saving scan: page 2 of 3…").fetchSemanticsNode()
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Polite, node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion))
    }
}
