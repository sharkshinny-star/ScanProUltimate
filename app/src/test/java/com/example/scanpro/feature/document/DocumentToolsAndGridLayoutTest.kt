package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * UI audit rows 10 and 24 on the real [DocumentDetailScreen]: the Pages grid fits its columns to the width (two on a
 * phone in portrait, as before; more in landscape), and "More tools" opens the Tools tab from the phone's bottom bar
 * or, in a wide window without that bar, from the overflow menu.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class DocumentToolsAndGridLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private val document = ScanDocument(
        id = "d1", title = "Lease agreement", createdAt = 0L, updatedAt = 0L, pdfPath = "",
        pages = (0 until 6).map { ScanPage("p$it", "d1", it, "", "", ocrText = "") }, sizeBytes = 300_000L
    )

    private fun show(dark: Boolean = false, onOpenTools: (() -> Unit)?) {
        rule.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                DocumentDetailScreen(
                    document = document,
                    otherDocuments = emptyList(),
                    busy = false,
                    busyLabel = null,
                    snackbarHostState = remember { SnackbarHostState() },
                    actions = DocumentActions(
                        onLoadMarkupBase = { File("unused") },
                        onWithFreshPdf = { _, _ -> },
                        onAddPagesWithCamera = {},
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
                        onHighlight = {},
                        onRedact = {},
                        onUndoAnnotation = {},
                        onWatermark = {},
                        onApplyMarkup = { _, _ -> },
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
                        onSavePdfTo = {},
                        onOpenTools = onOpenTools,
                        onDeleteDocument = {}
                    )
                )
            }
        }
        rule.waitForIdle()
    }

    /** Distinct left edges of the page cells on screen: the number of grid columns. */
    private fun columns(): Int = rule.onAllNodesWithTag(DOC_PAGE_CELL_TAG).fetchSemanticsNodes()
        .map { (it.boundsInRoot.left / 4).toInt() }.distinct().size

    @Test
    @Config(fontScale = 2.0f)
    fun phoneBarHasMoreToolsAsFourthActionInsideTheWidth() {
        var opened = 0
        show(dark = true) { opened++ }
        val bar = rule.onNodeWithTag(DOC_ACTION_BAR_TAG).getBoundsInRoot()
        val share = rule.onNodeWithText(text(R.string.common_share)).getBoundsInRoot()
        val add = rule.onNodeWithText(text(R.string.doc_add_page)).getBoundsInRoot()
        val more = rule.onNodeWithText(text(R.string.doc_more_tools)).getBoundsInRoot()
        assertTrue("Share … Add page, then More tools: $share $add $more", share.right <= add.left && add.right <= more.left)
        assertTrue("More tools inside 360 dp at 2× text: $more", more.left >= 0.dp && more.right <= 360.dp)
        assertTrue("More tools inside the bar: $more in $bar", more.top >= bar.top && more.bottom <= bar.bottom)
        rule.onNodeWithText(text(R.string.doc_more_tools)).performClick()
        assertEquals(1, opened)
        // Row 10 on a phone in portrait: still two columns.
        assertEquals(2, columns())
    }

    // Design review 2026-12-16: at 2x text "Page options" and "Add page" wrap onto two lines and "Share" does not; the
    // icons were centred with their labels, so they sat at different heights. They now share one top line.
    @Test
    @Config(fontScale = 2.0f)
    fun barIconsSitInOneLineWhenLabelsWrap() {
        show { }
        val icons = rule.onAllNodesWithTag(DOC_BAR_ICON_TAG, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(4, icons.size)
        val tops = icons.map { it.boundsInRoot.top / rule.density.density }
        assertTrue("icon tops in dp: $tops", tops.max() - tops.min() < 0.5f)
    }

    @Test
    fun moreToolsHiddenWithoutACallback() {
        show(onOpenTools = null)
        assertTrue(rule.onAllNodesWithTag(DOC_ACTION_BAR_TAG).fetchSemanticsNodes().isNotEmpty())
        assertTrue(androidx.compose.ui.test.hasText(text(R.string.doc_more_tools)).let { m ->
            rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()
        })
    }

    @Test
    @Config(qualifiers = "w840dp-h400dp-xxhdpi")
    fun landscapeGridHasMoreColumnsAndMenuOffersMoreTools() {
        var opened = 0
        show { opened++ }
        val cols = columns()
        // 840 dp less 32 dp padding fits five 150 dp columns with 12 dp gaps.
        assertTrue("columns in landscape: $cols", cols >= 4)
        rule.onNodeWithContentDescription(text(R.string.doc_more_options)).performClick()
        rule.waitForIdle()
        // The menu is taller than a 400 dp landscape window: scroll the item into view, as a finger would.
        val item = rule.onNodeWithText(text(R.string.doc_more_tools)).performScrollTo()
        val bounds = item.getBoundsInRoot()
        assertTrue("menu item inside 840 dp: $bounds", bounds.left >= 0.dp && bounds.right <= 840.dp)
        item.performClick()
        assertEquals(1, opened)
    }
}
