package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The Scan saved sheet on a 360x640 dp phone, in English and Tamil, at the normal and twice the text size, with a long
 * document name (U3, U11, U12): the name is shown on two lines and not cut at the field's edge, the sheet says where the
 * scan went (format and folder) and that line opens the folder picker, the preview has its fixed size, and Share as PDF,
 * Scan another, Done and More options are inside the screen and at least 48 dp tall, with Scan another and Done pinned.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class ScanSavedSheetLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val longName = "Receipt Blue Bottle Coffee 2026-12-19"
    private var folderAsked = 0
    private var scannedAnother = 0
    private var dismissed = 0

    private fun show(pages: Int = 3) {
        val doc = ScanDocument(
            id = "d1", title = longName, createdAt = 0L, updatedAt = 0L, pdfPath = "",
            pages = (0 until pages).map { ScanPage("p$it", "d1", it, "", "", ocrText = "Some letter text") }, sizeBytes = 182_000L,
            folderName = "Work"
        )
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanSavedSheet(
                    document = doc, busy = false, onRename = {}, onSharePdf = {}, onShareJpg = {}, onSaveToDevice = {},
                    onSaveToDrive = {}, onPrint = {}, onDismiss = { dismissed++ }, onCopy = {},
                    onScanAnother = { scannedAnother++ }, onChooseFolder = { folderAsked++ }, onAddPages = {}, onSign = {}
                )
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        val bitmap = compose.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun nameLines(): Int {
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(SCAN_SAVED_RENAME_TAG).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.first().lineCount
    }

    private fun check(shot: String, largeText: Boolean) {
        show()
        val density = app.resources.displayMetrics.density
        val width = 360f * density
        val height = 640f * density
        val min = 48f * density - 1f

        // U3: the long name is not cut to one line. At the normal text size the two lines hold all of it.
        val lines = nameLines()
        assertTrue("the name wraps instead of being cut to one line: $lines", lines in 2..3)
        val name = bounds(SCAN_SAVED_RENAME_TAG)
        assertTrue("name inside the screen, 48 dp tall: $name", name.left >= 0f && name.right <= width && name.height >= min)

        // U11: where it went, and a bigger preview with a fixed size.
        val format = app.getString(R.string.scan_save_format_pdf)
        compose.onNodeWithText(app.getString(R.string.ux4_saved_where, format, "Work")).assertExists()
        val where = bounds(SCAN_SAVED_WHERE_TAG)
        assertTrue("where line inside the screen and 48 dp tall: $where", where.left >= 0f && where.right <= width && where.height >= min)
        assertTrue("where line height is bounded: $where", where.height <= 120f * density)
        compose.onNodeWithTag(SCAN_SAVED_WHERE_TAG).assertHasClickAction()
        val preview = bounds(SCAN_SAVED_PREVIEW_TAG)
        assertEquals("preview width", if (largeText) 60f else 96f, preview.width / density, 0.6f)
        assertEquals("preview height", if (largeText) 78f else 128f, preview.height / density, 0.6f)

        // U12 and U11: Scan another and Done are pinned on screen, each at least 48 dp tall; Scan another is not under More options.
        val done = bounds(SCAN_SAVED_DONE_TAG)
        val another = bounds(SCAN_SAVED_ANOTHER_TAG)
        for ((label, b) in listOf("Done" to done, "Scan another" to another)) {
            assertTrue("$label on screen: $b", b.left >= 0f && b.right <= width && b.top >= 0f && b.bottom <= height)
            assertTrue("$label at least 48 dp tall: $b", b.height >= min)
        }
        if (largeText) assertTrue("stacked at a large text size, Done lowest: $another $done", another.bottom <= done.top + 1f)
        else assertTrue("side by side, Scan another first: $another $done", another.right <= done.left + 1f)
        compose.onAllNodesWithText(app.getString(R.string.scan_code_scan_another)).assertCountEquals(1)
        capture(shot)

        // The scrolling part: Share as PDF and More options reach the screen above the pinned buttons.
        val pinnedTop = minOf(done.top, another.top)
        for (tag in listOf(SCAN_SAVED_SHARE_TAG, SCAN_SAVED_COPY_TAG, SCAN_SAVED_DEVICE_TAG, SCAN_SAVED_SIGN_TAG, SCAN_SAVED_MORE_TAG)) {
            compose.onNodeWithTag(tag).performScrollTo()
            compose.waitForIdle()
            val b = bounds(tag)
            assertTrue("$tag on screen above the pinned buttons: $b", b.left >= 0f && b.right <= width && b.top >= 0f && b.bottom <= pinnedTop + 1f)
            assertTrue("$tag at least 48 dp tall: $b", b.height >= min)
        }
        assertEquals("Done does not move when the options scroll", done.top, bounds(SCAN_SAVED_DONE_TAG).top, 1f)

        // The where line opens the folder picker and keeps the sheet open; Scan another leaves it.
        compose.onNodeWithTag(SCAN_SAVED_WHERE_TAG).performScrollTo().performClick()
        assertEquals(1, folderAsked)
        assertEquals(0, dismissed)
        compose.onNodeWithTag(SCAN_SAVED_ANOTHER_TAG).performClick()
        assertEquals(1, scannedAnother)
        assertEquals(1, dismissed)
    }

    @Test fun englishAtTheNormalTextSize() = check("scan_saved_ux4_en_1x", largeText = false)

    @Test @Config(fontScale = 2.0f) fun englishAtTwiceTheTextSize() = check("scan_saved_ux4_en_2x", largeText = true)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun tamilAtTheNormalTextSize() = check("scan_saved_ux4_ta_1x", largeText = false)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2.0f) fun tamilAtTwiceTheTextSize() = check("scan_saved_ux4_ta_2x", largeText = true)

    /**
     * A scan saved as "Images (JPG)": the where line says Images and names the device folder the pictures went to. It is
     * not a button there (that folder cannot be changed here), stays inside the sheet, and the library folder line of a
     * PDF-only scan is unchanged.
     */
    @Test fun aScanSavedAsImagesNamesTheFolderThePicturesWentTo() {
        val doc = ScanDocument(
            id = "d1", title = "Scan 1", createdAt = 0L, updatedAt = 0L, pdfPath = "", folderName = "Work",
            pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "")), sizeBytes = 182_000L
        )
        var folderAsked = 0
        val images = androidx.compose.runtime.mutableStateOf<String?>("Holiday scans")
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanSavedSheet(
                    document = doc, busy = false, onRename = {}, onSharePdf = {}, onShareJpg = {}, onSaveToDevice = {},
                    onSaveToDrive = {}, onPrint = {}, onDismiss = {}, onChooseFolder = { folderAsked++ },
                    savedAsImages = images.value != null, imagesFolder = images.value.orEmpty()
                )
            }
        }
        compose.waitForIdle()
        val format = app.getString(R.string.ux4_saved_format_images)
        compose.onNodeWithText(app.getString(R.string.ux4_saved_where, format, "Holiday scans")).assertExists()
        compose.onAllNodesWithText(app.getString(R.string.ux4_saved_where, app.getString(R.string.scan_save_format_pdf), "Work")).assertCountEquals(0)
        val where = compose.onNodeWithTag(SCAN_SAVED_WHERE_TAG).fetchSemanticsNode()
        assertTrue("not a button for the pictures' folder", where.config.getOrNull(SemanticsActions.OnClick) == null)
        val sheet = bounds(SCAN_SAVED_DONE_TAG)
        assertTrue("the line stays inside the sheet: ${where.boundsInRoot}", where.boundsInRoot.right <= sheet.right + 1f && where.boundsInRoot.height > 0f)
        // Saved as a PDF only: "PDF · in Work", and a tap opens the folder picker.
        images.value = null
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.ux4_saved_where, app.getString(R.string.scan_save_format_pdf), "Work")).assertExists()
        compose.onNodeWithTag(SCAN_SAVED_WHERE_TAG).performClick()
        assertEquals(1, folderAsked)
    }

    /** One page: no page-count badge is needed, and the where line of a scan in no folder says so. */
    @Test fun aScanInNoFolderSaysSo() {
        val doc = ScanDocument(
            id = "d1", title = "Scan 1", createdAt = 0L, updatedAt = 0L, pdfPath = "",
            pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "")), sizeBytes = 182_000L
        )
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanSavedSheet(
                    document = doc, busy = false, onRename = {}, onSharePdf = {}, onShareJpg = {}, onSaveToDevice = {},
                    onSaveToDrive = {}, onPrint = {}, onDismiss = {}, savedAsImages = true
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.ux4_saved_where_none, app.getString(R.string.ux4_saved_format_images))).assertExists()
        // No Scan another callback: Done has the row to itself.
        compose.onAllNodesWithTag(SCAN_SAVED_ANOTHER_TAG).assertCountEquals(0)
        val done = bounds(SCAN_SAVED_DONE_TAG)
        assertTrue("Done is full width: $done", done.width >= 300f * app.resources.displayMetrics.density)
    }
}
