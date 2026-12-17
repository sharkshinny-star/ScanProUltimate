package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.ScanReviewScreen
import com.example.scanpro.scanner.ui.cameraErrorText
import com.example.scanpro.core.designsystem.ScanProTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T54-06/07 (T52c): at twice the text size, on Original, the Enhance row grows to hold its hint and the switch is
 * shown disabled, in the scanner's review and in the Document screen's page sheet, at phone width.
 * T54-08: the camera error messages leave out the ML Kit scanner when Google Play services are missing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class, fontScale = 2.0f)
class EnhanceRowLargeFontTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val hint get() = app.getString(R.string.scan_review_enhance_original)

    private fun photo(name: String): File = folder.newFile("$name.jpg").also { file ->
        Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.LTGRAY) }
            .let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
    }

    private fun assertHintInsideRowAndSwitchDisabled() {
        val row = compose.onNodeWithTag("review_enhance", useUnmergedTree = true)
        row.assertIsNotEnabled()
        val r = row.fetchSemanticsNode().boundsInRoot
        val h = compose.onNodeWithText(hint, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        assertTrue("row ${r.height / d} dp at least 48", r.height / d >= 47.5f)
        assertTrue("hint $h inside row $r", h.top >= r.top - 0.5f && h.bottom <= r.bottom + 0.5f && h.right <= r.right + 0.5f)
        assertTrue("row within 360 dp: $r", r.right / d <= 360.5f)
    }

    @Test fun reviewRowHoldsItsHintAtLargeTextAndIsDisabledOnOriginal() {
        val page = Uri.fromFile(photo("r"))
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(page) },
                    quads = remember { mutableStateMapOf(page.toString() to CropQuad.DEFAULT) },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}
                )
            }
        }
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("review_enhance", useUnmergedTree = true).fetchSemanticsNode() }.isSuccess }
        // 2026-12-17: in the review Enhance is a switch chip beside the filter tiles: no hint line, so the chip is greyed
        // and says why to screen readers; it stays 72 dp tall (level with the tiles) and inside the phone width.
        val chip = compose.onNodeWithTag("review_enhance", useUnmergedTree = true)
        chip.assertIsNotEnabled()
        chip.assert(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, hint))
        val r = chip.fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        assertTrue("chip ${r.height / d} dp tall", r.height / d in 71.5f..72.5f)
        assertTrue("chip within 360 dp: $r", r.left >= 0f && r.right / d <= 360.5f)
    }

    @Test fun documentSheetRowHoldsItsHintAtLargeTextAndIsDisabledOnOriginal() {
        val file = photo("d")
        val doc = ScanDocument(
            id = "doc0", title = "Letter", createdAt = 0L, updatedAt = 0L, pdfPath = File(folder.root, "doc0.pdf").path,
            sizeBytes = 1000L, isFavorite = false, folderName = "",
            pages = listOf(ScanPage(id = "p0", documentId = "doc0", position = 0, sourcePath = file.path, imagePath = file.path, filter = PageFilter.ORIGINAL))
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
                        onHighlight = {},
                        onRedact = {},
                        onUndoAnnotation = {},
                        onWatermark = {},
                        onLoadMarkupBase = { file },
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
                        onWithFreshPdf = { _, _ -> },
                        onSavePdfTo = {},
                        onDeleteDocument = {}
                    )
                )
            }
        }
        compose.waitForIdle()
        // Long-press the page to open its sheet.
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).onFirst().performTouchInput { longClick() }
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("review_enhance", useUnmergedTree = true).fetchSemanticsNode() }.isSuccess }
        compose.onNodeWithTag("review_enhance", useUnmergedTree = true).performScrollTo()
        assertHintInsideRowAndSwitchDisabled()
    }

    @Test fun cameraErrorsLeaveOutTheScannerWithoutPlayServices() {
        val errors = listOf(R.string.scan_error_camera_open, R.string.scan_error_camera_stopped, R.string.scan_error_detector_unavailable)
        for (id in errors) {
            assertEquals(id, cameraErrorText(id, scannerAvailable = true))
            val plain = app.getString(cameraErrorText(id, scannerAvailable = false))
            assertTrue(plain, "ML Kit" !in plain && plain.endsWith("import photos instead."))
        }
        // Other messages are left as they are.
        assertEquals(R.string.scan_error_camera_dnd, cameraErrorText(R.string.scan_error_camera_dnd, scannerAvailable = false))
    }
}
