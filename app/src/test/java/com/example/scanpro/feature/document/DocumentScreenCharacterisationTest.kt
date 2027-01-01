package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.speech.tts.TextToSpeech
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowToast
import java.io.File

/**
 * C3 (2026-12-12): pins what the document screen's dialogs, sheets and page selection do today, written before their
 * state moved into [DocumentScreenState], so the move can be checked against it. A wide window, so the whole chip row
 * is laid out and Add page, Split and Merge sit in the grid rather than the phone's bottom bar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-mdpi", application = Application::class)
class DocumentScreenCharacterisationTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val applied = mutableListOf<List<PageAnnotation>>()
    private val duplicated = mutableListOf<String>()

    private var onScreen by mutableStateOf(true)
    private var readingText by mutableStateOf(false)

    private fun show(pageCount: Int = 2, others: List<DocumentSummary> = emptyList(), text: String = "") {
        val image = folder.newFile("p.jpg").also { file ->
            Bitmap.createBitmap(425, 550, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
                .let { bitmap -> file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        }
        val doc = ScanDocument(
            id = "doc0", title = "Letter", createdAt = 0L, updatedAt = 0L, pdfPath = File(folder.root, "doc0.pdf").path,
            sizeBytes = 1000L, isFavorite = false, folderName = "",
            pages = List(pageCount) { i ->
                ScanPage(id = "p$i", documentId = "doc0", position = i, sourcePath = image.path, imagePath = image.path, ocrText = text)
            }
        )
        compose.setContent {
            if (onScreen) ScanProTheme(themeMode = ThemeMode.LIGHT) {
                DocumentDetailScreen(
                    document = doc,
                    otherDocuments = others,
                    busy = false,
                    busyLabel = null,
                    snackbarHostState = SnackbarHostState(),
                    readingText = readingText,
                    actions = DocumentActions(
                        onBack = {},
                        onRename = {},
                        onTags = {},
                        onFolder = {},
                        onToggleFavorite = {},
                        onPdfQuality = {},
                        onPdfPageSize = {},
                        onSearchablePdf = {},
                        onPageNumbers = {},
                        onScanMode = {},
                        onApplyFilter = { _, _ -> },
                        onRotate = {},
                        onCrop = { _, _ -> },
                        onAdjustments = { _, _, _ -> },
                        onResetPage = {},
                        onMove = { _, _ -> },
                        onDuplicatePage = { duplicated += it },
                        onExtractPage = {},
                        onSplitBook = { _, _ -> },
                        onDeletePage = {},
                        onSign = { _, _, _, _ -> },
                        onTextAnnotation = { _, _ -> },
                        onHighlight = {},
                        onRedact = {},
                        onUndoAnnotation = {},
                        onWatermark = {},
                        onLoadMarkupBase = { image },
                        onApplyMarkup = { _, list -> applied += list },
                        onAppendImages = {},
                        onMergeWith = {},
                        onReOcr = {},
                        onUpdateOcrText = { _, _ -> },
                        onOcrScript = {},
                        onExportIdCopy = {},
                        onExportLongImage = {},
                        onExportOcrTextFile = {},
                        onSplitDocument = {},
                        onExportProtectedPdf = {},
                        onExportEncryptedBackup = {},
                        onWithFreshPdf = { _, _ -> },
                        onSavePdfTo = {},
                        onDeleteDocument = {}
                    )
                )
            }
        }
        compose.waitForIdle()
    }

    /** Strip thumbnail [index] (U31): a tap makes its page the large one, a long press opens its tools. */
    private fun pageCell(index: Int): SemanticsNodeInteraction = compose.onAllNodes(hasTestTag(DOC_PAGE_CELL_TAG))[index]

    /** The large current page: a tap shows the finished page, a long press opens the page tools. */
    private fun largePage(): SemanticsNodeInteraction = compose.onNodeWithTag(DOC_LARGE_PAGE_TAG)

    /** How many nodes show [text]. */
    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    /** The ⋮ menu's item [label] (Split and Merge moved there, U31). */
    private fun menuItem(label: String): SemanticsNodeInteraction {
        compose.onNodeWithContentDescription(app.getString(R.string.doc_more_options)).performClick()
        compose.waitForIdle()
        return compose.onNodeWithText(label)
    }

    private fun pageOf(n: Int, count: Int) = app.getString(R.string.viewer_page_of, n, count)

    private fun other(id: String) =
        DocumentSummary(id = id, title = "Other $id", createdAt = 0L, updatedAt = 0L, pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 1L)

    @Test fun tappingTheLargePageOpensItsPreviewAndBackClosesIt() {
        show()
        // A tap on a strip thumbnail only makes that page the large one (U31); nothing opens.
        pageCell(1).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithText(pageOf(2, 2)).assertDoesNotExist()
        largePage().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithText(pageOf(2, 2)).assertExists()
        // The top bar has a Back button too; this is the preview's own.
        compose.onNode(hasContentDescription(app.getString(R.string.common_back)) and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(pageOf(2, 2)).assertDoesNotExist()
    }

    @Test fun longPressOpensPageOptionsForThatPage() {
        show()
        pageCell(1).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        // The sheet's heading names the page pressed, and its tools act on that page.
        compose.onNodeWithText(pageOf(2, 2)).assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_duplicate)).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf("p1"), duplicated)
        // Each tool closes the sheet first.
        compose.onNodeWithText(pageOf(2, 2)).assertDoesNotExist()
    }

    @Test fun pageToolsAreListedOnceOnThePagesTab() {
        show()
        // Crop, Clean up, Rotate and Pen are the chips under the page and also the first four of the page sheet's six big
        // tiles (S2), and each appears once in each place and nowhere else in the sheet.
        pageCell(1).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        for (id in listOf(R.string.doc_crop, R.string.doc_clean_up, R.string.doc_rotate, R.string.doc_pen)) {
            assertEquals("${app.getString(id)} once as a chip and once as a tile", 2, shown(app.getString(id)))
        }
    }

    @Test fun highlightOpensTheEditorWithANewHighlight() {
        show()
        compose.onNodeWithText(app.getString(R.string.doc_highlight)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.common_apply)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(listOf(AnnotationType.HIGHLIGHT)), applied.map { list -> list.map { it.type } })
    }

    @Test fun afterACancelledHighlightRedactOpensInRedactMode() {
        show()
        compose.onNodeWithText(app.getString(R.string.doc_highlight)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.common_cancel)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.doc_redact)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.common_apply)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(listOf(AnnotationType.REDACT)), applied.map { list -> list.map { it.type } })
    }

    @Test fun splitAndMergeAreOffForOnePageAndNoOtherDocuments() {
        show(pageCount = 1)
        menuItem(app.getString(R.string.doc_split)).assertIsNotEnabled()
        compose.onNodeWithText(app.getString(R.string.doc_merge)).assertIsNotEnabled()
    }

    @Test fun splitAndMergeAreOnForTwoPagesAndAnotherDocument() {
        show(pageCount = 2, others = listOf(other("doc1")))
        menuItem(app.getString(R.string.doc_split)).assertIsEnabled()
        compose.onNodeWithText(app.getString(R.string.doc_merge)).assertIsEnabled()
    }

    @Test fun splitConfirmClosesOnCancel() {
        show()
        val message = app.getString(R.string.doc_split_into_message, "Letter")
        menuItem(app.getString(R.string.doc_split)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(message).assertExists()
        compose.onNodeWithText(app.getString(R.string.common_cancel)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(message).assertDoesNotExist()
    }

    @Test fun mergeSheetClosesFromItsHeader() {
        show(others = listOf(other("doc1")))
        val title = app.getString(R.string.doc_merge_with_another)
        menuItem(app.getString(R.string.doc_merge)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(title).assertExists()
        // S9: a sheet with no lonely Cancel; its X closes it.
        compose.onNodeWithText(app.getString(R.string.common_cancel)).assertDoesNotExist()
        compose.onNodeWithContentDescription(app.getString(R.string.common_close)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(title).assertDoesNotExist()
    }

    /** The merge picker shows the 12 newest documents, but its search box finds any document, however old. */
    @Test fun mergeSearchFindsAnOldDocumentAndKeepsItWhenPicked() {
        val old = other("old").copy(title = "Rent agreement 2021")
        show(others = List(60) { other("n$it") } + old)
        menuItem(app.getString(R.string.doc_merge)).performClick()
        compose.waitForIdle()
        fun rows() = compose.onAllNodes(hasTestTag("merge_candidate"))
        fun search() = compose.onNode(hasSetTextAction() and hasText(app.getString(R.string.doc_search_documents)))
        rows().assertCountEquals(12)
        search().performTextInput("rent")
        compose.waitForIdle()
        rows().assertCountEquals(1)
        compose.onNodeWithText(old.title).performSemanticsAction(SemanticsActions.OnClick)
        // With the text cleared again, the picked document stays, above the 12 newest.
        search().performTextClearance()
        compose.waitForIdle()
        rows().assertCountEquals(13)
        compose.onNodeWithText(old.title).assertExists()
        compose.onNodeWithTag(MERGE_CONFIRM_TAG).assertIsEnabled()
        // Text that matches many documents lists 50 of them.
        search().performTextInput("other")
        compose.waitForIdle()
        rows().assertCountEquals(50)
    }

    @Test fun detailsFromTheMenuCloseOnClose() {
        show()
        val pagesLine = app.getString(R.string.doc_details_pages, 2)
        compose.onNodeWithContentDescription(app.getString(R.string.doc_more_options)).performClick()
        compose.waitForIdle()
        // The Insights tab is now called Details too (U9): the menu item is the one that is not a tab.
        compose.onAllNodes(hasText(app.getString(R.string.doc_details)) and !hasRole(Role.Tab)).onFirst().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(pagesLine).assertExists()
        compose.onNodeWithText(app.getString(R.string.common_close)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(pagesLine).assertDoesNotExist()
    }

    /** Opens the Text tab of a long document and taps Read aloud; the engine has not answered yet.
     *  Tests scroll before it answers: Robolectric's engine is done with a text as soon as it is given one. */
    private fun startReadAloud(): ShadowTextToSpeech {
        ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.getDefault())
        show(pageCount = 12, text = List(12) { "A line of the letter." }.joinToString("\n"))
        tab(R.string.doc_tab_text).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.doc_read_aloud)).performClick()
        compose.waitForIdle()
        return shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
    }

    private fun tab(label: Int) = compose.onNode(hasText(app.getString(label)) and hasRole(Role.Tab))

    @Test fun aBlankPageSaysItsTextIsStillBeingRead() {
        readingText = true
        show(pageCount = 1)
        tab(R.string.doc_tab_text).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.doc_reading_text)).assertExists()
        compose.onNodeWithText(app.getString(R.string.doc_no_text_recognized)).assertDoesNotExist()
        compose.runOnIdle { readingText = false }
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.doc_reading_text)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.doc_no_text_recognized)).assertExists()
    }

    private fun scrollText(index: Int) {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)).performScrollToIndex(index)
        compose.waitForIdle()
    }

    @Test fun readAloudGoesOnWhileTheTextIsScrolled() {
        val engine = startReadAloud()
        scrollText(10)
        compose.onNodeWithText(app.getString(R.string.doc_read_aloud_stop)).assertDoesNotExist()
        assertFalse("stopped by scrolling", engine.isShutdown)
        scrollText(0)
        compose.onNodeWithText(app.getString(R.string.doc_read_aloud_stop)).assertExists()
        scrollText(10)
        compose.runOnIdle { engine.onInitListener.onInit(TextToSpeech.SUCCESS) }
        assertTrue("reads on with the chip scrolled away", engine.spokenTextList.isNotEmpty())
    }

    @Test fun leavingTheDocumentStopsReadAloud() {
        val engine = startReadAloud()
        assertFalse(engine.isShutdown)
        onScreen = false
        compose.waitForIdle()
        assertTrue(engine.isShutdown)
    }

    @Test fun readAloudStopsOnAnotherTab() {
        val engine = startReadAloud()
        assertFalse(engine.isShutdown)
        tab(R.string.doc_tab_insights).performClick()
        compose.waitForIdle()
        assertTrue(engine.isShutdown)
        tab(R.string.doc_tab_text).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.doc_read_aloud)).assertExists()
    }

    @Test fun readAloudSaysItIsUnavailableWhileItsChipIsScrolledAway() {
        val engine = startReadAloud()
        scrollText(10)
        compose.runOnIdle { engine.onInitListener.onInit(TextToSpeech.ERROR) }
        compose.waitForIdle()
        assertEquals(app.getString(R.string.doc_read_aloud_unavailable), ShadowToast.getTextOfLatestToast())
        scrollText(0)
        compose.onNodeWithText(app.getString(R.string.doc_read_aloud)).assertExists()
    }
}

private fun hasRole(role: Role) = SemanticsMatcher("has role $role") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role) == role }
