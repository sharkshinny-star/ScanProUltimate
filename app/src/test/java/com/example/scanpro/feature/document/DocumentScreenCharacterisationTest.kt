package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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

    private fun show(pageCount: Int = 2, others: List<DocumentSummary> = emptyList()) {
        val image = folder.newFile("p.jpg").also { file ->
            Bitmap.createBitmap(425, 550, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
                .let { bitmap -> file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        }
        val doc = ScanDocument(
            id = "doc0", title = "Letter", createdAt = 0L, updatedAt = 0L, pdfPath = File(folder.root, "doc0.pdf").path,
            sizeBytes = 1000L, isFavorite = false, folderName = "",
            pages = List(pageCount) { i ->
                ScanPage(id = "p$i", documentId = "doc0", position = i, sourcePath = image.path, imagePath = image.path)
            }
        )
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                DocumentDetailScreen(
                    document = doc,
                    otherDocuments = others,
                    busy = false,
                    busyLabel = null,
                    snackbarHostState = SnackbarHostState(),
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

    /** The clickable part of page cell [index] (the one with a long-press action). */
    private fun pageCell(index: Int): SemanticsNodeInteraction =
        compose.onAllNodes(hasAnyAncestor(hasTestTag(DOC_PAGE_CELL_TAG)) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))[index]

    private fun pageOf(n: Int, count: Int) = app.getString(R.string.viewer_page_of, n, count)

    private fun other(id: String) =
        DocumentSummary(id = id, title = "Other $id", createdAt = 0L, updatedAt = 0L, pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 1L)

    @Test fun tappingAPageOpensItsPreviewAndBackClosesIt() {
        show()
        compose.onNodeWithText(pageOf(2, 2)).assertDoesNotExist()
        pageCell(1).performSemanticsAction(SemanticsActions.OnClick)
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
        // A single page is drawn large, so Split and Merge sit below the fold and are not composed until scrolled to.
        compose.onNode(androidx.compose.ui.test.hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(androidx.compose.ui.test.hasText(app.getString(R.string.doc_split)))
        compose.onNodeWithText(app.getString(R.string.doc_split)).assertIsNotEnabled()
        compose.onNodeWithText(app.getString(R.string.doc_merge)).assertIsNotEnabled()
    }

    @Test fun splitAndMergeAreOnForTwoPagesAndAnotherDocument() {
        show(pageCount = 2, others = listOf(other("doc1")))
        compose.onNodeWithText(app.getString(R.string.doc_split)).assertIsEnabled()
        compose.onNodeWithText(app.getString(R.string.doc_merge)).assertIsEnabled()
    }

    @Test fun splitConfirmClosesOnCancel() {
        show()
        val message = app.getString(R.string.doc_split_into_message, "Letter")
        compose.onNodeWithText(app.getString(R.string.doc_split)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(message).assertExists()
        compose.onNodeWithText(app.getString(R.string.common_cancel)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(message).assertDoesNotExist()
    }

    @Test fun mergeDialogClosesOnCancel() {
        show(others = listOf(other("doc1")))
        val title = app.getString(R.string.doc_merge_with_another)
        compose.onNodeWithText(app.getString(R.string.doc_merge)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(title).assertExists()
        compose.onNodeWithText(app.getString(R.string.common_cancel)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(title).assertDoesNotExist()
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
}

private fun hasRole(role: Role) = SemanticsMatcher("has role $role") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role) == role }
