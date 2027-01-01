package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.imaging.PdfToolResult
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.imaging.SplitOutput
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Split PDF's "Save as" choice (one ZIP or separate PDFs), the tap-to-preview file card, and the result card for several
 * separate files: laid out at 360 dp and twice the text size, then followed through to the files the engine makes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class SplitSaveAsTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
    }

    private fun pdf(pages: Int): File {
        val file = File(context.cacheDir, "save_as_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(file) }
        return file
    }

    private fun pageCount(file: File): Int = PDDocument.load(file).use { it.numberOfPages }

    private fun bounds(label: String): Rect = rule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
    private fun button(label: String) = rule.onNode(hasText(label) and hasClickAction())

    private fun render(fontScale: Float, onPreview: (() -> Unit)?, onConfirm: (SplitMode, SplitOutput) -> Unit) {
        val uri = Uri.fromFile(pdf(3))
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme { SplitDialog(uri, onDismiss = {}, onPreview = onPreview, onConfirm = { mode, _, _, _, out -> onConfirm(mode, out) }) }
            }
        }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Save as", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Config(shadows = [ThreePagePdfRenderer::class])
    @Test fun choiceAndButtonDoNotOverlapOrClipAtDoubleText() {
        var asked: SplitOutput? = null
        render(2f, onPreview = null) { _, out -> asked = out }
        val d = rule.density.density
        val zip = context.getString(R.string.pages_split_save_zip)
        val separate = context.getString(R.string.pages_split_save_separate)
        rule.onNodeWithText(separate).performScrollTo()
        val z = bounds(zip); val s = bounds(separate)
        val go = button(context.getString(R.string.tools_split_pdf)).fetchSemanticsNode().boundsInRoot
        listOf(z, s).forEach { assertTrue("card inside 360 dp: ${it.left / d}..${it.right / d}", it.left >= 0f && it.right / d <= 360.5f) }
        assertTrue("the two choices stack without overlapping", z.bottom <= s.top + 1f || s.bottom <= z.top + 1f)
        assertTrue("the chosen card ends above the button", s.bottom <= go.top + 1f)
        assertTrue("button inside the window", go.bottom / d <= 640.5f && go.height / d >= 47.5f)
        rule.onNodeWithText(separate).performClick()
        button(context.getString(R.string.tools_split_pdf)).performClick()
        assertEquals(SplitOutput.SEPARATE, asked)
        // Remembered for the next time.
        assertEquals(SplitOutput.SEPARATE, readToolChoice(context, PREF_SPLIT_OUTPUT, SplitOutput.ZIP))
    }

    @Config(shadows = [ThreePagePdfRenderer::class])
    @Test fun zipIsTheDefaultAndTheHintFollowsTheChoice() {
        var asked: SplitOutput? = null
        render(1f, onPreview = null) { _, out -> asked = out }
        rule.onNodeWithText("saved together in one ZIP", substring = true).assertExists()
        rule.onNodeWithText(context.getString(R.string.pages_split_save_separate)).performScrollTo().performClick()
        rule.onNodeWithText("saved as separate PDF", substring = true).assertExists()
        button(context.getString(R.string.tools_split_pdf)).performClick()
        assertEquals(SplitOutput.SEPARATE, asked)
    }

    @Config(shadows = [ThreePagePdfRenderer::class])
    @Test fun theFileCardOpensThePreviewAndSaysSo() {
        var previews = 0
        render(2f, onPreview = { previews++ }) { _, _ -> }
        rule.onNodeWithTag("picked-file-preview").performClick()
        assertEquals(1, previews)
        assertNotNull(rule.onAllNodesWithText(context.getString(R.string.tools_picked_file_preview)).fetchSemanticsNodes().firstOrNull())
    }

    @Test fun zipChoiceGivesOneZipWithEveryPartAndSeparateGivesEachPdfWithItsPages() = runBlocking {
        com.example.scanpro.core.text.AppStrings.init(context)
        val source = pdf(5)
        val work = File(context.cacheDir, "split_work_${System.nanoTime()}").apply { mkdirs() }
        // Zip path (today's behaviour): bundleOutputs.
        val forZip = PdfToolsEngine.splitPdf(context, Uri.fromFile(source), SplitMode.EVERY_N_PAGES, "", 2, File(work, "z").apply { mkdirs() })
        assertEquals(3, forZip.size)
        val zip = PdfToolsEngine.bundleOutputs(context, forZip, "Split test ${System.nanoTime()}")
        assertEquals("zip", zip.extension)
        ZipFile(zip).use { z -> assertEquals(3, z.size()) }
        // Separate path: moveOutputs keeps each PDF, out of the folder that is removed afterwards.
        val scratch = File(work, "s").apply { mkdirs() }
        val loose = PdfToolsEngine.splitPdf(context, Uri.fromFile(source), SplitMode.EVERY_N_PAGES, "", 2, scratch)
        val moved = PdfToolsEngine.moveOutputs(context, loose) { dir, name -> com.example.scanpro.data.ToolResultsStore.freeName(dir, name) }
        scratch.deleteRecursively()
        assertEquals(3, moved.size)
        assertTrue(moved.all { it.isFile && it.extension == "pdf" })
        assertEquals(listOf(2, 2, 1), moved.map(::pageCount))
        assertEquals("names stay distinct", 3, moved.map { it.name }.distinct().size)
    }

    private fun separateResult(): PdfToolResult {
        val parts = listOf("Report part 1.pdf", "Report part 2.pdf", "Report part 3.pdf").map { name ->
            // Where kept results are; a file still in the cache is one that could not be kept, which the dialog says.
            File(context.filesDir, name).also { f -> PDDocument().use { d -> d.addPage(PDPage()); d.save(f) } }
        }
        return PdfToolResult(parts.first(), parts.size, 0, parts.sumOf { it.length() }, "Split", parts = parts)
    }

    @Test fun separateResultListsEachFileAndOffersSaveAllShareAllAndOpen() {
        var saved = 0
        var opened: String? = null
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                MaterialTheme { ResultDialog(separateResult(), onDismiss = {}, onView = {}, onSaveAs = {}, onSaveAll = { saved++ }, onOpenPart = { opened = it.name }) }
            }
        }
        rule.waitForIdle()
        val d = rule.density.density
        for (tag in listOf("result-save-all", "result-share")) {
            val b = rule.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode().boundsInRoot
            assertTrue("$tag inside 360 dp", b.left >= 0f && b.right / d <= 360.5f && b.height / d >= 47.5f)
        }
        assertEquals(0, rule.onAllNodesWithTag("result-open").fetchSemanticsNodes().size)
        rule.onNodeWithText("Report part 2.pdf").performScrollTo().performClick()
        assertEquals("Report part 2.pdf", opened)
        rule.onNodeWithTag("result-save-all").performScrollTo().performClick()
        assertEquals(1, saved)
    }
}
