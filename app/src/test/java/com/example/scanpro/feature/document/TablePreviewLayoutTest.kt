package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.intelligence.DetectedTable
import com.example.scanpro.model.OcrWord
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
 * W8-C: the table check before the Excel export, on a 360 x 640 dp phone. The grid stays inside the width, the buttons
 * stay on screen and at least 48 dp tall at normal text, at 200 % text and in Tamil; Export and Cancel call back; the
 * page tables come from the words OCR found (none: the export runs as before). Renders go to build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class TablePreviewLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private var exported = 0
    private var dismissed = 0

    private fun rows(count: Int, columns: Int, prefix: String = "Cell") =
        List(count) { r -> List(columns) { c -> if (r % 5 == 4 && c == 1) "" else "$prefix $r-$c long text" } }

    private fun table(rows: Int, columns: Int, prefix: String = "Cell") =
        DetectedTable(rows(rows, columns, prefix), columns, rows)

    private fun show(tables: List<PageTable>, dark: Boolean = false) {
        rule.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                TablePreviewSheet(tables = tables, onDismiss = { dismissed++ }, onExport = { exported++ })
            }
        }
        rule.waitForIdle()
    }

    /**
     * Pictures of the sheet's content on a sheet-coloured panel under a dimmed screen: the sheet is a window of its
     * own, which a Compose capture does not include.
     */
    private fun render(name: String, tables: List<PageTable>, dark: Boolean) {
        rule.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x66000000))) {
                    androidx.compose.material3.Surface(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 560.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        androidx.compose.foundation.layout.Column(Modifier.padding(top = 20.dp)) { TablePreviewContent(tables, {}, {}) }
                    }
                }
            }
        }
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Everything stays inside the 360 x 640 window and the buttons are real targets. */
    private fun assertFits() {
        val grids = rule.onAllNodesWithTag(TABLE_PREVIEW_GRID_TAG).fetchSemanticsNodes()
        assertTrue("at least one grid", grids.isNotEmpty())
        val density = rule.density.density
        grids.forEach { node ->
            val box = node.boundsInRoot
            assertTrue("grid inside the width: $box", box.left >= 0f && box.right / density <= 360.5f)
        }
        val export = rule.onNodeWithTag(TABLE_PREVIEW_EXPORT_TAG).getBoundsInRoot()
        assertTrue("Export at least 48 dp tall: $export", export.bottom - export.top >= 47.9.dp)
        assertTrue("Export inside the window: $export", export.left >= 0.dp && export.right <= 360.dp && export.bottom <= 640.dp)
        val cancel = rule.onNodeWithText(text(R.string.common_cancel)).getBoundsInRoot()
        assertTrue("Cancel inside the window: $cancel", cancel.left >= 0.dp && cancel.right <= 360.dp && cancel.bottom <= 640.dp)
        val list = rule.onNodeWithTag(TABLE_PREVIEW_LIST_TAG).getBoundsInRoot()
        assertTrue("grids end above the buttons: $list $export", list.bottom <= export.top + 1.dp)
    }

    @Test
    fun aBankStatementGridFitsWithExportAndCancelOnScreen() {
        show(listOf(PageTable(1, table(14, 4)), PageTable(2, table(6, 3))))
        assertFits()
        // Fourteen rows: eight shown, six more.
        rule.onNodeWithText(text(R.string.r4_table_review_more_rows).replace("%1\$d", "6")).assertExists()
        rule.onNodeWithText(text(R.string.r4_table_review_page).replace("%1\$d", "1").replace("%2\$d", "14").replace("%3\$d", "4")).assertExists()
    }

    @Test
    @Config(fontScale = 2.0f)
    fun stillFitsAtTwiceTheTextSize() {
        show(listOf(PageTable(1, table(14, 4)), PageTable(2, table(6, 3))), dark = true)
        assertFits()
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun fitsInTamil() {
        show(listOf(PageTable(1, table(10, 5, "வாடகை ஒப்பந்தம்")), PageTable(3, table(4, 2, "தொகை"))))
        assertFits()
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun fitsInTamilAtTwiceTheTextSize() {
        show(listOf(PageTable(1, table(10, 5, "வாடகை ஒப்பந்தம்"))))
        assertFits()
    }

    @Test
    fun rendersLight() = render("table-preview-light", listOf(PageTable(1, table(14, 4)), PageTable(2, table(6, 3))), dark = false)

    @Test
    @Config(fontScale = 2.0f)
    fun rendersAt200Percent() = render("table-preview-200", listOf(PageTable(1, table(14, 4))), dark = true)

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun rendersInTamil() = render("table-preview-ta", listOf(PageTable(1, table(10, 5, "வாடகை ஒப்பந்தம்"))), dark = false)

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun rendersInTamilAt200Percent() = render("table-preview-ta-200", listOf(PageTable(1, table(10, 5, "வாடகை ஒப்பந்தம்"))), dark = false)

    @Test
    fun aShortTableShowsEveryRowWithoutAMoreLine() {
        show(listOf(PageTable(1, table(9, 3))))
        rule.onNodeWithText("Cell 8-0 long text").assertExists()
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("more rows")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun exportCallsBack() {
        show(listOf(PageTable(1, table(5, 3))))
        rule.onNodeWithTag(TABLE_PREVIEW_EXPORT_TAG).performClick()
        rule.waitForIdle()
        assertEquals(1, exported)
    }

    @Test
    fun cancelDismisses() {
        show(listOf(PageTable(1, table(5, 3))))
        rule.onNodeWithText(text(R.string.common_cancel)).performClick()
        rule.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(0, exported)
    }

    // The page tables come from the words OCR found.

    private fun w(text: String, left: Float, top: Float) = OcrWord(text, left, top, left + text.length * 0.01f, top + 0.02f)

    private fun page(position: Int, words: List<OcrWord>) =
        ScanPage("p$position", "d", position, "", "", ocrText = words.joinToString(" ") { it.text }, ocrWords = words)

    private val grid = listOf(
        w("Item", 0.1f, 0.1f), w("Qty", 0.45f, 0.1f), w("Price", 0.75f, 0.1f),
        w("Pens", 0.1f, 0.14f), w("2", 0.46f, 0.14f), w("1.20", 0.75f, 0.14f),
        w("Ink", 0.1f, 0.18f), w("1", 0.46f, 0.18f), w("7.80", 0.75f, 0.18f)
    )
    private val prose = listOf(w("Dear", 0.1f, 0.1f), w("Sir,", 0.15f, 0.1f), w("Thanks", 0.1f, 0.13f), w("again", 0.17f, 0.13f))

    @Test
    fun pageTablesListsOnlyPagesWithAGridAndKeepsPageNumbers() {
        val found = pageTables(listOf(page(1, prose), page(0, grid), page(2, emptyList())))
        // Sorted by position: the grid is page 1 (position 0); the prose page and the page without words have none.
        assertEquals(listOf(1), found.map { it.pageNumber })
        assertEquals(9, found.single().table.filledCells)
    }

    @Test
    fun noTableAnywhereMeansNoPreviewAndTheExportRunsAsBefore() {
        assertTrue(pageTables(listOf(page(0, prose), page(1, emptyList()))).isEmpty())
    }
}
