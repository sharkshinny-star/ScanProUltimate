package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import org.junit.Assume.assumeTrue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.convert.PdfAExportPage
import com.example.scanpro.feature.tools.edit.HeaderFooterDialog
import com.example.scanpro.feature.tools.edit.RecolourPdfPage
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.feature.tools.redact.RedactDialog
import com.example.scanpro.model.ThemeMode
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W4-B (U34): the first page of every tool that has one (Compress, Merge, Split, Protect, Page numbers, Watermark), and
 * the options pages that carry the same header, rendered for real on a 360 x 640 dp phone at 100 % and 200 % text, in
 * English and in Tamil (the longest words). Each page must show the tool's name, its one-line description (bounded to
 * three lines), the file step with Browse files on screen without scrolling, and one sticky button that stays inside
 * the window, is at least 48 dp tall, and names the job. Nothing leaves the 360 dp width.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class ToolPageLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun dp(px: Float) = px / rule.density.density

    private fun file(name: String, time: Long) = PickFile(Uri.fromFile(File(context.cacheDir, name)), name, time, 4096L, null)

    private val current = mutableStateOf("compress")

    /** Sets the content once; [current] switches the tool, as a test cannot call setContent twice. */
    private fun showStart(fontScale: Float, files: List<PickFile>, windowed: Boolean = true, notice: String? = null) {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    MaterialTheme {
                        key(current.value) {
                            ToolStartPage(
                                tool = ALL_TOOLS.first { it.id == current.value },
                                kind = pickKindFor(current.value)!!,
                                files = files,
                                onBrowse = {},
                                onUse = {},
                                onRemoveRecent = {},
                                onClearRecent = {},
                                onClose = {},
                                notice = notice,
                                windowed = windowed
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot

    /** The checks every tool page shares: description, sticky button and width. */
    private fun assertPageShape(label: String) {
        val description = bounds(rule.onNodeWithTag("tool-page-description", useUnmergedTree = true))
        assertTrue("$label: description is ${dp(description.height)} dp tall", dp(description.height) in 16f..140f)
        assertTrue("$label: description leaves the width", dp(description.left) >= 0f && dp(description.right) <= 360.5f)
        val action = bounds(rule.onNodeWithTag("tool-page-action"))
        assertTrue("$label: button is ${dp(action.height)} dp tall", dp(action.height) in 48f..140f)
        assertTrue("$label: button bottom ${dp(action.bottom)} dp is outside the window", dp(action.bottom) <= 640.5f)
        assertTrue("$label: button leaves the width", dp(action.left) >= 0f && dp(action.right) <= 360.5f)
        assertTrue("$label: description sits above the button", description.bottom <= action.top)
    }

    private fun checkStart(fontScale: Float, groups: List<Collection<String>> = listOf(PAGE_TOOL_IDS)) {
        showStart(fontScale, listOf(file("First file with a rather long name.pdf", 2_000), file("Second file.pdf", 1_000)))
        groups.flatten().forEach { id ->
            rule.runOnUiThread { current.value = id }
            rule.waitForIdle()
            assertPageShape("$id at x$fontScale")
            val action = rule.onNodeWithTag("tool-page-action")
            if (pickKindFor(id) == PickKind.SEVERAL) {
                // The file step leads: Browse files is on screen without scrolling and inside the width.
                val b = bounds(rule.onNodeWithTag("tool-pick-browse").assertIsDisplayed())
                assertTrue("$id: Browse files left/right ${dp(b.left)}/${dp(b.right)}", dp(b.left) >= 0f && dp(b.right) <= 360.5f)
                // Nothing is ticked yet, so the button that names the job waits.
                action.assertIsNotEnabled()
            } else {
                // F789: one file. The page's own button is Browse files, ready at once, and it is there only once.
                action.assertIsEnabled().assert(hasText(context.getString(R.string.tools_pick_browse)))
                assertEquals(0, rule.onAllNodes(hasTestTag("tool-pick-browse")).fetchSemanticsNodes().size)
            }
            // Recent rows are bounded and inside the width.
            val rows = rule.onAllNodes(hasTestTag("tool-pick-row"))
            assertEquals(2, rows.fetchSemanticsNodes().size)
            rows.fetchSemanticsNodes().forEach { node ->
                assertTrue("$id: row ${dp(node.boundsInRoot.height)} dp tall", dp(node.boundsInRoot.height) in 48f..130f)
                assertTrue("$id: row leaves the width", dp(node.boundsInRoot.left) >= 0f && dp(node.boundsInRoot.right) <= 360.5f)
            }
        }
    }

    /** The tools by group, so a failure names the group; together they are every tool with a first page. */
    private val first = listOf("compress", "merge", "split", "protect", "page_numbers", STAMP_WATERMARK_ID)
    private val pages = listOf("organize", "delete_pages", "rotate", "extract", "blank_pages", "nup", "crop_pdf", "add_scan", "bookmarks")
    private val edit = listOf("edit_pdf", "sign", "annotate", "fill", "fill_scan", "header_footer", "redact", "redact_box")
    private val improve = listOf("ocr", "straighten", "greyscale", "invert_pdf", "flatten", "repair")
    private val convert = listOf("pdf2img", "pdf2text", "pdf2excel", "extract_images", "pdfa", TRANSLATE_ID)
    private val others = listOf("compare", "batch", "unlock", "pdf_info", "sanitise")

    @Test fun theGroupsAreEveryToolWithAFirstPage() {
        assertEquals(PAGE_TOOL_IDS.toSet(), (first + pages + edit + improve + convert + others).toSet())
        assertEquals(PAGE_TOOL_IDS.size, (first + pages + edit + improve + convert + others).size)
    }

    private fun everyGroup(fontScale: Float) {
        checkStart(fontScale, listOf(first, pages, edit, improve, convert, others))
    }

    @Test fun startPagesAtNormalText() = everyGroup(1f)
    @Test fun startPagesAtDoubleText() = everyGroup(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun startPagesInTamil() = everyGroup(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun startPagesInTamilAtDoubleText() = everyGroup(2f)

    /** Every tool that starts from a PDF has a page; the ones that start from pictures, Office files or a QR code keep their own first step. */
    @Test fun onlyToolsThatDoNotStartFromAPdfKeepTheirOwnFirstStep() {
        val own = ALL_TOOLS.filter { it.id !in PAGE_TOOL_IDS }.map { it.id }.toSet()
        assertEquals(
            setOf("viewer", "img2pdf", "office", CONVERT_TO_PDF_ID, QR_GENERATOR_ID, "crop_img", "compress_img", "resize_img", "enhance_img", "passport_photo", "img2text", "convert_img"),
            own
        )
        own.filter { it != "viewer" }.forEach { assertEquals("$it has no PDF pick kind", null, pickKindFor(it)) }
    }

    @Test fun everyFirstPageButtonNamesItsJob() {
        PAGE_TOOL_IDS.forEach { id ->
            val label = context.getString(startActionLabelRes(id))
            assertTrue("$id has a button label", label.isNotBlank())
            assertTrue("$id: '$label' fits a button", label.length <= 30)
        }
    }

    /** M4 (round 5): the first page is a window over the screen's snackbar, so a message for it is said inside it. */
    @Test fun aMessageForTheFirstPageIsShownInsideIt() {
        val gone = context.getString(R.string.tools_recent_unavailable)
        showStart(1f, listOf(file("a.pdf", 1_000)), notice = gone)
        rule.onNodeWithTag("tool-page-notice").assertIsDisplayed()
        assertEquals(1, rule.onAllNodesWithText(gone).fetchSemanticsNodes().size)
        assertPageShape("compress with a notice")
    }

    @Test fun startPageWithoutRecentFilesStillShowsBrowseAndAHint() {
        showStart(2f, emptyList())
        assertPageShape("compress, no recent files")
        rule.onNodeWithTag("tool-page-action").assertIsDisplayed().assertIsEnabled()
        val hint = context.getString(R.string.r5_tool_page_no_recent)
        assertEquals(1, rule.onAllNodesWithText(hint).fetchSemanticsNodes().size)
    }

    @Test fun descriptionIsTheToolsOwnLineAndIsNeverMissing() {
        PAGE_TOOL_IDS.forEach { id ->
            assertTrue("$id has a description", TOOL_DESCRIPTIONS[id] != null)
            assertTrue("$id is a tile with a pick kind", pickKindFor(id) != null && ALL_TOOLS.any { it.id == id })
        }
    }

    private fun pdf(): Uri {
        val f = File(context.cacheDir, "page_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(f) }
        return Uri.fromFile(f)
    }

    private fun checkOptionsPages(fontScale: Float) {
        val uri = pdf()
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme { ProvideToolPageHeader("split") { SplitDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _, _ -> }) } }
            }
        }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("By file size", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertPageShape("split options at x$fontScale")
    }

    @Test fun splitOptionsPageWearsTheSameHeader() = checkOptionsPages(1f)
    @Test fun splitOptionsPageWearsTheSameHeaderAtDoubleText() = checkOptionsPages(2f)

    @Test fun protectOptionsPageWearsTheSameHeaderAtDoubleText() {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                MaterialTheme { ProvideToolPageHeader("protect") { PasswordDialog(isProtect = true, onDismiss = {}, onConfirm = {}) } }
            }
        }
        rule.waitForIdle()
        assertPageShape("protect options at x2")
    }

    /** Options pages of the tools moved later: each wears its tool's name, description and one sticky button inside the window. */
    private fun checkMoreOptionsPages(fontScale: Float) {
        val uri = pdf()
        val pages: List<Pair<String, @Composable () -> Unit>> = listOf(
            "pdfa" to { PdfAExportPage(fileName = "Lease agreement.pdf", onDismiss = {}, onConfirm = {}) },
            "redact" to { RedactDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _ -> }) },
            "header_footer" to { HeaderFooterDialog(uri, onDismiss = {}, onConfirm = {}) },
            "greyscale" to { RecolourPdfPage(uri = uri, invert = false, onDismiss = {}, onConfirm = {}) },
            "invert_pdf" to { RecolourPdfPage(uri = uri, invert = true, onDismiss = {}, onConfirm = {}) }
        )
        val showing = mutableStateOf(0)
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme {
                    key(showing.value) { ProvideToolPageHeader(pages[showing.value].first) { pages[showing.value].second() } }
                }
            }
        }
        pages.forEachIndexed { index, (id, _) ->
            rule.runOnUiThread { showing.value = index }
            rule.waitForIdle()
            rule.waitUntil(15_000) { rule.onAllNodes(hasTestTag("tool-page-action")).fetchSemanticsNodes().isNotEmpty() }
            assertPageShape("$id options at x$fontScale")
        }
    }

    @Test fun laterToolsOptionsPagesWearTheHeader() = checkMoreOptionsPages(1f)
    @Test fun laterToolsOptionsPagesWearTheHeaderAtDoubleText() = checkMoreOptionsPages(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun laterToolsOptionsPagesWearTheHeaderInTamil() = checkMoreOptionsPages(1f)

    /** Pictures for review (run with -Pscanpro.screenshots=true); not asserted on. */
    private fun render(name: String) {
        val dir = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun rendersForReview() {
        assumeTrue(System.getProperty("scanpro.screenshots") == "true")
        showStart(1f, listOf(file("Lease agreement.pdf", 2_000), file("Bank statement.pdf", 1_000)), windowed = false)
        listOf("compress", "merge").forEach { id ->
            rule.runOnUiThread { current.value = id }
            rule.waitForIdle()
            render("tool-page-$id")
        }
    }
}
