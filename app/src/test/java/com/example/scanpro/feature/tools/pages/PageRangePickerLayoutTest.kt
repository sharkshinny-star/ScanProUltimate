package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.BlankPagesFound
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI-3 for R4-a: a 360 x 640 dp phone, text at 100 % and 200 %, English and Tamil. The page-range picker (chips, summary,
 * thumbnail grid, "to here"), Rotate's selector chips and bar, and Remove blank pages with its "How strict?" slider and
 * 140 dp tiles stay inside the screen's width, with every touch target at least 48 dp tall.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class PageRangePickerLayoutTest(private val fontScale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "font={0} lang={1}")
        fun params() = listOf(1f, 2f).flatMap { scale -> listOf("en", "ta").map { arrayOf<Any>(scale, it) } }
    }

    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        RuntimeEnvironment.setQualifiers("$language-w360dp-h640dp-xxhdpi")
        PDFBoxResourceLoader.init(app)
    }

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { MaterialTheme { content() } }
    }

    private fun str(id: Int, vararg args: Any) = app.getString(id, *args)

    /** [scrolls]: a chip in the sideways-scrolling row may lie beyond the screen's edge; only its height is checked. */
    private fun assertInside(tag: String, minHeight: Int = 0, scrolls: Boolean = false) {
        val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        if (!scrolls) assertTrue("$tag inside width: ${b.left}..${b.right}", b.left >= (-0.5).dp && b.right <= 360.5.dp)
        assertTrue("$tag height ${b.bottom - b.top}", b.bottom - b.top >= minHeight.dp - 0.5.dp)
    }

    @Test fun pickerChipsSummaryGridAndToHere() {
        var selected by mutableStateOf(setOf(0, 1, 2, 6))
        show {
            Column(Modifier.fillMaxSize()) {
                PageRangePicker(
                    pageCount = 12, selected = selected, onSelectedChange = { selected = it }, currentPage = 4,
                    modifier = Modifier.height(560.dp)
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(PAGE_PICKER_SUMMARY_TAG).assertIsDisplayed()
        assertInside(PAGE_PICKER_SUMMARY_TAG)
        assertInside(PAGE_PICKER_GRID_TAG)
        assertInside("page_tile_1", 48)
        assertInside("page_chip_all", 32, scrolls = true)
        // The summary names the count and the runs.
        rule.onNodeWithText(app.resources.getQuantityString(R.plurals.prp_summary, 12, 4, 12, "1-3, 7")).assertExists()
        // Odd pages, then Invert.
        rule.onNodeWithTag("page_chip_odd").performScrollTo().performClick()
        assertEquals(PageSelection.odd(12), selected)
        rule.onNodeWithTag("page_chip_invert").performScrollTo().performClick()
        assertEquals(PageSelection.even(12), selected)
        // Hold page 2, tap page 4: 2, 3, 4 are added to the choice.
        rule.onNodeWithTag("page_chip_all").performScrollTo().performClick()
        selected = emptySet(); rule.waitForIdle()
        rule.onNodeWithTag("page_tile_2").performTouchInput { longClick() }
        rule.onNodeWithText(str(R.string.prp_anchor_hint, 2)).assertExists()
        rule.onNodeWithTag("page_tile_4").performClick()
        assertEquals(setOf(1, 2, 3), selected)
        // Custom range, typed.
        rule.onNodeWithTag("page_chip_custom").performScrollTo().performClick()
        rule.waitForIdle()
        assertInside(PAGE_PICKER_CUSTOM_FIELD_TAG, 48)
    }

    @Test fun fiveHundredPagesStayLazy() {
        var selected by mutableStateOf(emptySet<Int>())
        show { PageRangePicker(pageCount = 500, selected = selected, onSelectedChange = { selected = it }, modifier = Modifier.height(560.dp)) }
        rule.waitForIdle()
        rule.onNodeWithTag("page_chip_even").performScrollTo().performClick()
        assertEquals(250, selected.size)
        rule.onNodeWithText(app.resources.getQuantityString(R.plurals.prp_summary, 500, 250, 500, PageSelection.label(selected))).assertExists()
        // Only the tiles on screen exist.
        val tiles = (1..500).count { rule.onAllNodesWithTagCount("page_tile_$it") > 0 }
        assertTrue("composed tiles: $tiles", tiles in 1..60)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun rotateSelectorsAndBar() {
        val pages = (0 until 8).map { ThumbnailPageModel(it) }
        var picked by mutableStateOf(setOf(1, 3))
        show {
            Column(Modifier.fillMaxSize()) {
                PageSelectorChips(
                    pageCount = pages.size, selected = picked, onSelectedChange = { picked = it },
                    extraChips = { FilterChip(selected = false, onClick = {}, label = { Text(str(R.string.prp_landscape)) }, modifier = Modifier.testTag("page_chip_landscape")) }
                )
                ReorderablePageGrid(
                    items = pages, key = { it.index }, columns = GridCells.Adaptive(minSize = 100.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(), onMove = { _, _ -> }
                ) { item, index, dragging ->
                    OrganizerPageCard(
                        item = item, position = index + 1, thumbnail = null, mode = "rotate", isDragging = dragging,
                        picked = item.index in picked, onClick = {}, onPreview = {}, onMore = {}, onTogglePick = {}, onRotateLeft = {}
                    )
                }
                OrganizerRotateBar(pickedCount = picked.size, onLeft = {}, onRight = {}, onClear = {})
            }
        }
        rule.waitForIdle()
        assertInside("page_chip_landscape", 32, scrolls = true)
        assertInside(ORGANIZER_ROTATE_LEFT_TAG, 56)
        assertInside(ORGANIZER_ROTATE_RIGHT_TAG, 56)
        assertInside(ORGANIZER_SELECTION_BAR_TAG)
        rule.onNodeWithTag(ORGANIZER_ROTATE_LEFT_TAG).assertIsDisplayed()
        rule.onNodeWithTag(ORGANIZER_ROTATE_RIGHT_TAG).assertIsDisplayed()
    }

    @Test fun blankPagesStrictnessSliderAndWideTiles() {
        val file = File(app.cacheDir, "blank_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        show { com.example.scanpro.feature.tools.pages.BlankPagesDialog(BlankPagesFound(Uri.fromFile(file), 3, listOf(0, 2)), onDismiss = {}, onRemove = {}) }
        rule.waitForIdle()
        rule.onNodeWithText(str(R.string.prp_blank_how_strict)).assertExists()
        assertInside("blank_strictness_slider", 48)
        val tile = rule.onNodeWithTag("blank_tile_1").getUnclippedBoundsInRoot()
        assertEquals(140f, (tile.right - tile.left).value, 0.5f)
        assertInside("blank_tile_1")
        // Each tile says which page it is in words ("Page 3"), and the button that removes them is a full-size main button.
        listOf(1, 3).forEach { page -> rule.onNodeWithText(app.getString(R.string.tools_page_number, page), useUnmergedTree = true).assertExists() }
        assertInside("tool-page-action", 52)
    }
}
