package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * E05: on a saved document, Redact and Highlight used to drop a fixed bar across the middle of the page at once. They
 * now open the mark-up editor with the new band selected; nothing is added until Apply, and Cancel adds nothing.
 * A wide window so the whole chip row is laid out (it scrolls on a phone).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-mdpi", application = Application::class)
class DocumentMarkupChipTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var quickRedactions = 0
    private var quickHighlights = 0
    private val applied = mutableListOf<List<PageAnnotation>>()

    private fun show() {
        val page = folder.newFile("p0.jpg").also { file ->
            Bitmap.createBitmap(850, 1100, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
                .let { bitmap -> file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        }
        val doc = ScanDocument(
            id = "doc0", title = "Letter", createdAt = 0L, updatedAt = 0L, pdfPath = File(folder.root, "doc0.pdf").path,
            sizeBytes = 1000L, isFavorite = false, folderName = "",
            pages = listOf(ScanPage(id = "p0", documentId = "doc0", position = 0, sourcePath = page.path, imagePath = page.path))
        )
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                DocumentDetailScreen(
                    document = doc,
                    otherDocuments = emptyList(),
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
                        onDuplicatePage = {},
                        onExtractPage = {},
                        onSplitBook = { _, _ -> },
                        onDeletePage = {},
                        onSign = { _, _, _, _ -> },
                        onTextAnnotation = { _, _ -> },
                        onHighlight = { quickHighlights++ },
                        onRedact = { quickRedactions++ },
                        onUndoAnnotation = {},
                        onWatermark = {},
                        onLoadMarkupBase = { page },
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

    @Test fun redactOpensTheEditorAndAddsTheBoxOnlyOnApply() {
        show()
        compose.onNodeWithText(app.getString(R.string.doc_redact)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.doc_edit_markup)).assertExists()
        assertEquals(0, quickRedactions)
        assertEquals(0, applied.size)
        compose.onNodeWithText(app.getString(R.string.common_apply)).performClick()
        compose.waitForIdle()
        assertEquals(1, applied.size)
        assertEquals(listOf(AnnotationType.REDACT), applied.single().map { it.type })
    }

    @Test fun cancelAddsNothing() {
        show()
        compose.onNodeWithText(app.getString(R.string.doc_highlight)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.common_cancel)).performClick()
        compose.waitForIdle()
        assertEquals(0, quickHighlights)
        assertEquals(0, applied.size)
        compose.onNodeWithText(app.getString(R.string.doc_edit_markup)).assertDoesNotExist()
    }

    /** E20: on a 360 dp phone the chip row fades its end while chips are hidden, and stops once scrolled to the end. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun onAPhoneTheRowShowsThereIsMore() {
        show()
        val row = compose.onNodeWithTag(DOC_MARKUP_ROW_TAG)
        val node = row.fetchSemanticsNode()
        val density = app.resources.displayMetrics.density
        assertTrue("row ${node.boundsInRoot} wider than the screen", node.boundsInRoot.right <= 360f * density + 1f)
        assertTrue("row ${node.boundsInRoot} should wrap its chips' height", node.boundsInRoot.height < 80f * density)
        assertEquals(true, node.config[FadesEnd])
        row.performScrollToIndex(6)
        compose.waitForIdle()
        assertEquals(false, row.fetchSemanticsNode().config[FadesEnd])
    }
}
