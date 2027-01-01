package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.ScanReviewScreen
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U6 (F396), thumb reach: on the review screen Retake and Delete sit in the bottom row with Rotate and Save; on a
 * phone the document screen has a bottom bar (Share, Add page, Sign, More) instead of Share in the top bar.
 * 360 dp wide, text at twice the size, dark.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi", fontScale = 2.0f)
class ThumbReachTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private fun capture(name: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun inLowerThird(top: Dp, label: String) = assertTrue("$label within thumb reach: top $top", top >= 800.dp * 2 / 3)

    @Test
    fun reviewActionsAreOneRowInTheLowerHalfAndNextHasRoom() {
        val pages = mutableStateListOf(Uri.parse("file:///nowhere/a.jpg"), Uri.parse("file:///nowhere/b.jpg"))
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.DARK) {
                ScanReviewScreen(
                    pages = pages, quads = remember { mutableStateMapOf<String, CropQuad>() },
                    filters = remember { mutableStateMapOf<String, PageFilter>() }, defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = {},
                    onNameChange = {}, onFolderChange = {}
                )
            }
        }
        rule.waitForIdle()
        fun bounds(tag: String) = rule.onNodeWithTag(tag).getBoundsInRoot()
        val crop = bounds(com.example.scanpro.scanner.ui.REVIEW_ACTION_CROP_TAG)
        val filters = bounds(com.example.scanpro.scanner.ui.REVIEW_ACTION_FILTERS_TAG)
        val rotate = bounds(com.example.scanpro.scanner.ui.REVIEW_ACTION_ROTATE_TAG)
        val delete = bounds(com.example.scanpro.scanner.ui.REVIEW_ACTION_DELETE_TAG)
        val retake = bounds(com.example.scanpro.scanner.ui.REVIEW_ACTION_RETAKE_TAG)
        val next = bounds(com.example.scanpro.scanner.ui.REVIEW_NEXT_BUTTON_TAG)
        inLowerThird(retake.top, "Retake")
        inLowerThird(delete.top, "Delete")
        assertTrue("one row", listOf(crop, filters, rotate, delete, retake).all { it.top == crop.top })
        // 2026-12-19: Retake first, Delete last and a little apart (the destructive action at the edge).
        assertTrue("order Retake, Crop, Filters, Rotate, Delete", retake.right <= crop.left + 1.dp && crop.right <= filters.left + 1.dp && filters.right <= rotate.left + 1.dp && rotate.right + 10.dp <= delete.left + 1.dp)
        assertTrue("48 dp targets", listOf(crop, filters, rotate, delete, retake).all { (it.right - it.left) >= 47.5.dp && (it.bottom - it.top) >= 47.5.dp })
        assertTrue("Next has room at 2x text: ${next.right - next.left}", next.right - next.left >= 100.dp && next.right <= 360.dp && next.top >= retake.bottom)
        capture("u6_review_bottom_row_dark_2x")
    }

    private val document = ScanDocument(
        id = "d1", title = "Lease agreement", createdAt = 0L, updatedAt = 0L, pdfPath = "",
        pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "")), sizeBytes = 300_000L
    )

    @Test
    fun documentHasABottomBarInsteadOfATopBarShare() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.DARK) {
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
        rule.waitForIdle()
        rule.onNodeWithContentDescription(text(R.string.doc_export)).assertDoesNotExist()
        val bar = rule.onNodeWithTag(DOC_ACTION_BAR_TAG).getBoundsInRoot()
        inLowerThird(bar.top, "bottom bar")
        val share = rule.onNodeWithText(text(R.string.common_share)).getBoundsInRoot()
        val add = rule.onNodeWithText(text(R.string.doc_add_page)).getBoundsInRoot()
        val sign = rule.onNodeWithText(text(R.string.doc_sign)).getBoundsInRoot()
        val more = rule.onNodeWithText(text(R.string.common_more)).getBoundsInRoot()
        // Left to right, which is also the order TalkBack reads them in.
        assertTrue("Share, Add page, Sign, More: $share $add $sign $more", share.right <= add.left && add.right <= sign.left && sign.right <= more.left)
        assertTrue("inside 360 dp at 2× text", share.left >= 0.dp && more.right <= 360.dp)
        assertTrue("bar tall enough for a thumb: ${bar.bottom - bar.top}", bar.bottom - bar.top >= 56.dp)
        capture("u6_document_bottom_bar_dark_2x")
    }
}
