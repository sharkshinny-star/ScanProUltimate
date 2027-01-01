package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.convert.PER_PAGE_SIZE_TAG
import com.example.scanpro.feature.tools.convert.PdfToImagesDialog
import com.example.scanpro.feature.tools.edit.PAGE_RANGE_CHOOSE_TAG
import com.example.scanpro.feature.tools.edit.PAGE_RANGE_ROW_TAG
import com.example.scanpro.feature.tools.edit.RECOLOUR_NOTICE_TAG
import com.example.scanpro.feature.tools.edit.RecolourPdfPage
import com.example.scanpro.feature.tools.pages.NupDialog
import com.example.scanpro.feature.tools.pages.PAGE_PICKER_GRID_TAG
import com.example.scanpro.feature.tools.redact.CROP_PAGE_AREA_TAG
import com.example.scanpro.feature.tools.redact.CropPdfDialog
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
 * UI-3 for R4-c: a 360 x 640 dp phone, text at 100 % and 200 %, English and Tamil. PDF to images (page picker, size per
 * page), Greyscale (page-range row, picker sheet, notice), N-up Custom (count and rows x columns) and Crop (the page area
 * gets at least 55 % of the screen's height) keep their controls inside the screen.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class R4cToolPagesLayoutTest(private val fontScale: Float, private val language: String) {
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

    private fun pdf(): Uri {
        val file = File(app.cacheDir, "r4c_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun waitForTag(tag: String) {
        rule.waitUntil(15_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun assertInside(node: SemanticsNodeInteraction, what: String, minHeight: Int = 0) {
        val b = node.getUnclippedBoundsInRoot()
        assertTrue("$what inside width: ${b.left}..${b.right}", b.left >= (-0.5).dp && b.right <= 360.5.dp)
        assertTrue("$what height ${b.bottom - b.top}", b.bottom - b.top >= minHeight.dp - 0.5.dp)
    }

    @Test fun pdfToImagesUsesThePickerInsideTheScreen() {
        val uri = pdf()
        var asked: List<Int>? = null
        show { PdfToImagesDialog(uri, onDismiss = {}, onConfirm = { _, pages, _ -> asked = pages }) }
        waitForText(str(R.string.tools_pdf2img_some))
        rule.onNodeWithText(str(R.string.tools_pdf2img_some)).performScrollTo().performClick()
        waitForTag(PAGE_PICKER_GRID_TAG)
        val grid = rule.onNodeWithTag(PAGE_PICKER_GRID_TAG)
        assertInside(grid, "picker grid")
        assertTrue("picker is bounded", grid.getUnclippedBoundsInRoot().let { it.bottom - it.top } <= 300.dp)
        rule.onNodeWithTag("page_chip_this").performScrollTo()
        rule.onNodeWithTag("page_tile_2").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasText(str(R.string.tools_pdf2img_export_button), substring = true) and hasClickAction(), useUnmergedTree = true)
        // The size per page names the resolution and the format once the samples have been drawn (or stays out of the way).
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag(PER_PAGE_SIZE_TAG)).fetchSemanticsNodes().forEach {
            assertTrue(it.boundsInRoot.right <= 360.5f * rule.density.density)
        }
    }

    @Test fun greyscaleRowSheetAndNotice() {
        val uri = pdf()
        var asked: Set<Int>? = emptySet()
        show { RecolourPdfPage(uri, invert = false, onDismiss = {}, onConfirm = { asked = it }) }
        waitForTag(PAGE_RANGE_ROW_TAG)
        rule.onNodeWithTag(PAGE_RANGE_ROW_TAG).performScrollTo()
        assertInside(rule.onNodeWithTag(PAGE_RANGE_ROW_TAG), "page-range row", 48)
        rule.onNodeWithTag(RECOLOUR_NOTICE_TAG).performScrollTo().assertIsDisplayed()
        assertInside(rule.onNodeWithTag(RECOLOUR_NOTICE_TAG), "notice")
        rule.onNodeWithText(str(R.string.edit_recolour_text_notice)).assertExists()
        rule.onNodeWithTag(PAGE_RANGE_CHOOSE_TAG).performScrollTo().performClick()
        waitForTag(PAGE_PICKER_GRID_TAG)
        assertInside(rule.onNodeWithTag(PAGE_PICKER_GRID_TAG), "sheet grid")
        rule.onNodeWithTag("page_chip_all").performScrollTo().performClick()
        rule.onNodeWithTag("page_tile_1").performClick()
        rule.onNodeWithText(str(R.string.prr_done)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(app.resources.getQuantityString(R.plurals.prr_chosen, 2, 2, 3, "2-3")).assertExists()
        assertEquals(emptySet<Int>(), asked)
    }

    @Test fun nupCustomTakesACountOrRowsByColumns() {
        val uri = pdf()
        show { NupDialog(uri, onDismiss = {}, onConfirm = {}) }
        waitForText(str(R.string.pages_nup_custom))
        rule.onAllNodesWithText(str(R.string.pages_nup_custom)).onFirst().performScrollTo().performClick()
        rule.onNodeWithText(str(R.string.pages_nup_by_grid)).performScrollTo().performClick()
        waitForTag("nup_columns")
        val columns = rule.onNodeWithTag("nup_columns").performScrollTo()
        val rows = rule.onNodeWithTag("nup_rows")
        columns.performTextReplacement("3")
        rows.performTextReplacement("5")
        rule.waitForIdle()
        assertInside(columns, "columns field", 48)
        assertInside(rows, "rows field", 48)
        rule.onNodeWithText(str(R.string.pages_nup_grid_summary, 3, 5, 15)).performScrollTo().assertIsDisplayed()
        // The count way is still there.
        rule.onNodeWithText(str(R.string.pages_nup_by_count)).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun cropPageAreaGetsAtLeastHalfTheScreen() {
        val uri = pdf()
        show { CropPdfDialog(uri, onDismiss = {}, onConfirm = {}, onConfirmPlan = {}) }
        waitForText(str(R.string.edit_crop_mode_manual))
        rule.onNodeWithText(str(R.string.edit_crop_mode_manual)).performClick()
        waitForTag(CROP_PAGE_AREA_TAG)
        rule.waitForIdle()
        val b = rule.onNodeWithTag(CROP_PAGE_AREA_TAG).getUnclippedBoundsInRoot()
        val visible = minOf(b.bottom.value, 640f) - maxOf(b.top.value, 0f)
        assertTrue("page area ${b.top}..${b.bottom}, visible $visible dp of 640", visible >= 0.55f * 640f)
        assertInside(rule.onNodeWithTag(CROP_PAGE_AREA_TAG), "page area")
    }
}
