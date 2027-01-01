package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.example.scanpro.R
import com.example.scanpro.feature.tools.convert.ImagesToPdfDialog
import com.example.scanpro.feature.tools.convert.OfficeToPdfPage
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.pages.onPaper
import com.example.scanpro.imaging.MergeOptions
import com.example.scanpro.model.PdfPageSize
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page-size choices of Images to PDF, Office to PDF and Merge: their cards in line, their defaults, what they remember. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi", shadows = [ThreePagePdfRenderer::class])
class PageSizeChoicesTest {
    @get:Rule val rule = createComposeRule()
    private val fixture by lazy { ToolScreenFixture(rule) }

    @Before fun setUp() = PDFBoxResourceLoader.init(fixture.app)

    private fun str(id: Int) = fixture.app.getString(id)

    private fun cards(vararg labels: Int): List<SemanticsNode> {
        val nodes = rule.onAllNodes(SemanticsMatcher("choice") { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }).fetchSemanticsNodes()
        return labels.map { id -> nodes.first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == str(id) } == true } }
    }

    /** The four cards the owner saw uneven: same height in a row, every one with a second line, no size broken before its unit. */
    @Test fun imagesToPdfCardsAreEven() {
        var scale by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                MaterialTheme { ImagesToPdfDialog(listOf(fixture.picture), onDismiss = {}, onConfirm = { _, _, _ -> }) }
            }
        }
        listOf(1f, 1.3f, 2f).forEach { size ->
            scale = size
            rule.waitForIdle()
            val cards = cards(R.string.data_page_size_auto, R.string.data_page_size_a4, R.string.data_page_size_letter, R.string.data_page_size_legal)
            cards.groupBy { it.positionInRoot.y }.values.forEach { row -> assertEquals("row at text $size", 1, row.map { it.size.height }.distinct().size) }
            assertTrue("every card has two lines", cards.all { it.config[SemanticsProperties.Text].size == 2 })
            assertEquals(str(R.string.choice_page_fits_image), cards[0].config[SemanticsProperties.Text][1].text)
        }
    }

    @Test fun officeStartsOnA4AndRemembersTheChoice() {
        var got: Pair<PdfPageSize, Boolean>? = null
        var shown by mutableStateOf(true)
        rule.setContent { MaterialTheme { if (shown) OfficeToPdfPage(fixture.office, onDismiss = {}, onConfirm = { size, landscape -> got = size to landscape }) } }
        fun create() {
            rule.waitUntil(10_000) { fixture.has(R.string.data_page_size_legal) }
            rule.onNodeWithTag("tool-page-action").performClick()
        }
        create()
        assertEquals(PdfPageSize.A4 to false, got)
        fixture.tap(R.string.data_page_size_letter)
        fixture.tap(R.string.cvt_landscape)
        // The page says what will come out.
        rule.onNodeWithText("Letter · Landscape", substring = true).performScrollTo().assertExists()
        create()
        assertEquals(PdfPageSize.LETTER to true, got)
        shown = false
        rule.waitForIdle()
        shown = true
        got = null
        create()
        assertEquals(PdfPageSize.LETTER to true, got)
    }

    @Test fun mergeKeepsSizesUntilAskedAndRemembersTheChoice() {
        var got: MergeOptions? = null
        rule.setContent { MaterialTheme { MergeEditor(listOf(fixture.pdf, fixture.pdf2), { "Lease" }, onDismiss = {}, onConfirm = { _, options -> got = options }) } }
        val merge = hasText(fixture.app.getString(R.string.tools_merge_action, 2))
        rule.waitForIdle()
        rule.onNode(merge).performClick()
        assertEquals(PdfPageSize.AUTO, got?.pageSize)
        fixture.tap(R.string.tools_more_options)
        fixture.tap(R.string.data_page_size_legal)
        rule.onNode(merge).performClick()
        assertEquals(PdfPageSize.LEGAL, got?.pageSize)
        assertEquals(PdfPageSize.LEGAL, readToolChoice(fixture.app, PREF_MERGE_PAGE_SIZE, PdfPageSize.AUTO))
    }

    /** The preview's picture is the merged page: the paper's shape, the page whole and in the middle. */
    @Test fun mergePreviewShowsTheChosenPaper() {
        val page = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        assertSame(page, onPaper(page, PdfPageSize.AUTO))
        val sheet = onPaper(page, PdfPageSize.A4)
        assertEquals(842f / 595f, sheet.height / sheet.width.toFloat(), 0.01f)
        assertEquals(Color.WHITE, sheet.getPixel(200, 20))
        assertEquals(Color.RED, sheet.getPixel(200, sheet.height / 2))
        assertEquals(Color.RED, sheet.getPixel(3, sheet.height / 2))
        assertEquals(Color.WHITE, sheet.getPixel(200, sheet.height - 20))
    }
}
