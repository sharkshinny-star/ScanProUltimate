package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.AddScanEngine
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Add scan to PDF: where the new pages go (placement, and the saved PDF), and the "New" marker in the shared preview at 360 dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class AddScanPlacementTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun list(vararg ids: Int) = ids.map { ThumbnailPageModel(it) }
    private fun ids(l: List<ThumbnailPageModel>) = l.map { it.index }

    @Test
    fun placementPutsTheNewPagesAtTheStartTheEndOrAfterAPage() {
        val start = list(0, 1, 2, 3, 4) // the PDF has 3 pages (0..2), the scan 2 (3, 4)
        assertEquals(listOf(3, 4, 0, 1, 2), ids(placeNewPages(start, 3, 0)))
        assertEquals(listOf(0, 3, 4, 1, 2), ids(placeNewPages(start, 3, 1)))
        assertEquals(listOf(0, 1, 2, 3, 4), ids(placeNewPages(start, 3, Int.MAX_VALUE)))
        // Their own order is kept (page 4 moved before 3 stays so).
        assertEquals(listOf(0, 4, 3, 1, 2), ids(placeNewPages(list(0, 1, 2, 4, 3), 3, 1)))
    }

    @Test
    fun theSavePlacesTheScannedPagesWhereTheyWereChosen() {
        PDFBoxResourceLoader.init(context)
        val keepAvailability = com.example.scanpro.core.util.StorageSpace.availableBytes
        val keepWriter = com.example.scanpro.imaging.PdfExporter.writeStep
        com.example.scanpro.core.util.StorageSpace.availableBytes = { Long.MAX_VALUE / 2 }
        // Robolectric cannot run android.graphics.pdf: PDFBox stands in, one 777-wide page per picture.
        com.example.scanpro.imaging.PdfExporter.writeStep = { pages, destination, _, _, _, _, _, beforePage, _, _, _ ->
            PDDocument().use { doc ->
                pages.sortedBy { it.position }.forEachIndexed { index, _ -> beforePage(index + 1, pages.size); doc.addPage(PDPage(PDRectangle(777f, 500f))) }
                doc.save(destination)
            }
            emptyList()
        }
        val dir = File(context.cacheDir, "add-scan-test").apply { deleteRecursively(); mkdirs() }
        val base = File(dir, "base.pdf")
        PDDocument().use { d -> listOf(100f, 200f, 300f).forEach { d.addPage(PDPage(PDRectangle(it, 100f))) }; d.save(base) }
        val images = (0 until 2).map { i ->
            val file = File(dir, "scan$i.jpg")
            Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.GRAY) }.compress(Bitmap.CompressFormat.JPEG, 80, file.outputStream())
            Uri.fromFile(file)
        }
        // After the first page, with the second new page turned.
        val order = pageSpecsOf("organize", placeNewPages(list(0, 1, 2, 3, 4), 3, 1)).map { if (it.originalIndex == 4) PageSpec(4, 90) else it }
        val out = File(dir, "out.pdf")
        runBlocking { AddScanEngine.appendImages(context, Uri.fromFile(base), images, out, order = order) }
        PDDocument.load(out).use { doc ->
            assertEquals(5, doc.numberOfPages)
            val widths = (0 until 5).map { doc.getPage(it).mediaBox.width.toInt() }
            assertEquals(100, widths[0]); assertEquals(200, widths[3]); assertEquals(300, widths[4])
            assertTrue("new pages are at 2 and 3", widths[1] !in listOf(100, 200, 300) && widths[2] !in listOf(100, 200, 300))
            assertEquals(90, doc.getPage(2).rotation)
            assertEquals(777, widths[1]); assertEquals(777, widths[2])
        }
        com.example.scanpro.core.util.StorageSpace.availableBytes = keepAvailability
        com.example.scanpro.imaging.PdfExporter.writeStep = keepWriter
    }

    @Test
    fun theNewPagesAreMarkedAndSaveSaysHowManyAreNew() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                OrganizerPreviewPane(
                    mode = "organize", pages = list(0, 3, 1), render = { _, _ -> null },
                    edits = PageEdits(previewCapabilitiesFor("organize"), { _, _ -> }, { _, _ -> }, {}),
                    onRestore = {}, onOpen = {}, saveLabel = context.getString(R.string.orgp_save_with_new, 3, 1), saveEnabled = true,
                    saveReason = null, reasonIsError = false, onSave = {}, isNew = { it >= 3 }
                )
            }
        }
        assertEquals(1, rule.onAllNodesWithText(context.getString(R.string.orgp_new)).fetchSemanticsNodes().size)
        rule.onNodeWithTag(PREVIEW_SAVE_TAG).assertIsDisplayed()
    }
}
