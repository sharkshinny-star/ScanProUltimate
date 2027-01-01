package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.settings.ScanningPage
import com.example.scanpro.feature.tools.convert.CompressPdfDialog
import com.example.scanpro.feature.tools.pages.NupDialog
import com.example.scanpro.feature.tools.pages.PageNumbersPdfDialog
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ReviewMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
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
 * UI-3 for the choice components (A1): a 360 x 640 dp phone, text at 100 % and 200 %, English and Tamil. On Settings >
 * Scanning with a choice sheet open, Compress, Page numbers and N-up with Custom, every choice card is at least 48 dp
 * tall, inside the screen's width, and every option label takes at most two lines.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class ChoiceCardsLayoutTest(private val fontScale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "font={0} lang={1}")
        fun params() = listOf(1f, 2f).flatMap { scale -> listOf("en", "ta").map { arrayOf<Any>(scale, it) } }
    }

    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @Before fun setUp() {
        // The whole app (also what AppStrings and plain Context lookups read) in the language under test.
        RuntimeEnvironment.setQualifiers("$language-w360dp-h640dp-xxhdpi")
        PDFBoxResourceLoader.init(app)
    }

    private fun str(id: Int) = app.getString(id)

    private fun pdf(): Uri {
        val file = File(app.cacheDir, "choice_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { MaterialTheme { content() } }
    }

    private val isChoice = SemanticsMatcher("is a choice card") { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }

    /** Every choice card: tall enough, inside the width; at least [min] of them. */
    private fun assertCards(min: Int, describedOnly: Boolean = false) {
        val d = rule.density.density
        // Cards with a label; the 28 dp colour swatches on Page numbers have none and are not choice cards.
        val nodes = rule.onAllNodes(isChoice, useUnmergedTree = false).fetchSemanticsNodes().filter { it.config.getOrNull(SemanticsProperties.Text) != null || (describedOnly && it.config.getOrNull(SemanticsProperties.ContentDescription) != null) }
        assertTrue("choice cards: ${nodes.size}", nodes.size >= min)
        nodes.forEach {
            // size and position, not boundsInRoot: that is clipped to the scroll viewport (0 high when scrolled away).
            val left = it.positionInRoot.x / d
            assertTrue("height ${it.size.height / d} dp: ${it.config.getOrNull(SemanticsProperties.Text)}", it.size.height / d >= 47.5f)
            assertTrue("inside width: $left..${left + it.size.width / d} dp", left >= -0.5f && left + it.size.width / d <= 360.5f)
        }
    }

    private fun assertMaxTwoLines(labels: List<String>) = labels.forEach { label ->
        val node = rule.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().last()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        assertTrue("$label: ${results.firstOrNull()?.lineCount} lines", (results.firstOrNull()?.lineCount ?: 1) <= 2)
    }

    @Test fun settingsScanningChoiceSheet() {
        show {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ScanningPage(
                    defaultScanMode = "DOCUMENT", onDefaultScanModeChange = {},
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    reviewMode = ReviewMode.WHEN_NEEDED, onReviewModeChange = {},
                    pdfQuality = PdfQuality.BALANCED, onPdfQualityChange = {},
                    autoTitle = true, onAutoTitleChange = {},
                    namePattern = "", onNamePatternChange = {},
                    defaultOcrScript = OcrScript.LATIN, onDefaultOcrScriptChange = {}
                )
            }
        }
        rule.onNodeWithText(str(R.string.settings_pdf_quality_title)).performScrollTo().performClick()
        rule.waitForIdle()
        assertCards(3)
        assertMaxTwoLines(listOf(str(R.string.data_pdf_quality_high), str(R.string.data_pdf_quality_balanced), str(R.string.data_pdf_quality_small)))
        rule.onNodeWithText(str(R.string.settings_example_quality_balanced), useUnmergedTree = true).assertExists()
        // The X, not Cancel.
        rule.onNodeWithContentDescription(str(R.string.common_close)).assertExists()
        assertGroup()
    }

    /** F987: the options of a sheet stand under each other as one group, all of one width, the X before the title and the title in the middle. */
    private fun assertGroup() {
        val d = rule.density.density
        val rows = rule.onAllNodes(isChoice).fetchSemanticsNodes().filter { it.config.getOrNull(SemanticsProperties.Text) != null }.sortedBy { it.positionInRoot.y }
        rows.zipWithNext().forEach { (a, b) ->
            val gap = (b.positionInRoot.y - a.positionInRoot.y - a.size.height) / d
            assertTrue("gap $gap dp", gap in 1.5f..2.5f)
            assertTrue("one width", a.size.width == b.size.width && a.positionInRoot.x == b.positionInRoot.x)
        }
        rows.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }.forEach { assertTrue("the chosen one is in full view", it.boundsInRoot.height >= it.size.height - 1) }
        val x = rule.onNodeWithContentDescription(str(R.string.common_close)).fetchSemanticsNode()
        assertTrue("the X is 48 dp: ${x.size.width / d}", x.size.width / d >= 47.5f && x.positionInRoot.x / d <= 24f)
        val title = rule.onAllNodesWithText(str(R.string.settings_pdf_quality_title)).fetchSemanticsNodes().last()
        assertTrue("the title is in the middle", kotlin.math.abs((title.positionInRoot.x + title.size.width / 2f) / d - 180f) <= 1f)
        assertTrue("and clear of the X", title.positionInRoot.x >= x.positionInRoot.x + x.size.width - 1)
    }

    @Test fun compressWithTargetSizeChips() {
        show { CompressPdfDialog(app, pdf(), onDismiss = {}, onConfirm = { _, _ -> }) }
        rule.waitUntil(15_000) { rule.onAllNodes(isChoice).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(str(R.string.tools_compress_preset_custom)).performScrollTo().performClick()
        rule.waitForIdle()
        assertCards(3)
        val d = rule.density.density
        listOf(R.string.tools_compress_unit_kb, R.string.tools_compress_unit_mb).forEach {
            val n = rule.onNodeWithText(str(it)).performScrollTo().fetchSemanticsNode()
            assertTrue("chip ${n.size.height / d} dp", n.size.height / d >= 47.5f)
            assertTrue((n.positionInRoot.x + n.size.width) / d <= 360.5f)
        }
    }

    @Test fun pageNumbersChoices() {
        show { PageNumbersPdfDialog(pdf(), onDismiss = {}, onConfirm = {}) }
        rule.waitUntil(15_000) { rule.onAllNodes(isChoice).fetchSemanticsNodes().isNotEmpty() }
        assertCards(5)
        assertMaxTwoLines(listOf(
            str(R.string.pages_numbers_edge_top), str(R.string.pages_numbers_edge_bottom),
            str(R.string.pages_numbers_align_left), str(R.string.pages_numbers_align_centre), str(R.string.pages_numbers_align_right)
        ))
    }

    @Test fun nupWithCustom() {
        show { NupDialog(pdf(), onDismiss = {}, onConfirm = {}) }
        rule.waitUntil(15_000) { rule.onAllNodes(isChoice).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(str(R.string.pages_nup_custom)).performScrollTo().performClick()
        rule.onAllNodes(hasSetTextAction()).onFirst().performScrollTo().performTextInput("7")
        rule.waitForIdle()
        assertCards(5, describedOnly = true)
        assertMaxTwoLines(listOf(str(R.string.pages_nup_custom)))
    }
}
