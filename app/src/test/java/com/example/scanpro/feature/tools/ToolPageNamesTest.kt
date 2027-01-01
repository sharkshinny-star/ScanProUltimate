package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.convert.CompressPdfDialog
import com.example.scanpro.feature.tools.pages.PageNumbersPdfDialog
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R205: one name per tool. A tool's page opens under the same name as its tile in the Tools list (the catalogue's
 * card title), not a second wording such as "Add page numbers" or "Compress PDF".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class ToolPageNamesTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() { PDFBoxResourceLoader.init(context) }

    private fun pdf(): Uri {
        val file = File(context.cacheDir, "names_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun catalogueName(id: String): String = context.getString(ALL_TOOLS.first { it.id == id }.title)

    private fun assertPageNamed(id: String, page: @Composable () -> Unit) {
        rule.setContent { MaterialTheme { page() } }
        val name = catalogueName(id)
        rule.waitUntil(15_000) { rule.onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun compressPageUsesTheTileName() {
        val uri = pdf()
        assertPageNamed("compress") { CompressPdfDialog(context, uri, onDismiss = {}, onConfirm = { _, _ -> }) }
    }

    @Test fun pageNumbersPageUsesTheTileName() {
        val uri = pdf()
        assertPageNamed("page_numbers") { PageNumbersPdfDialog(uri, onDismiss = {}, onConfirm = {}) }
    }

    @Test fun splitPageUsesTheTileName() {
        val uri = pdf()
        assertPageNamed("split") { SplitDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _, _ -> }) }
    }

    @Test fun organiseModeChipUsesTheToolsVerb() {
        // The Organise PDF page's first mode chip reads "Organise" (it used to read "Arrange").
        val organise = context.getString(R.string.tools_mode_arrange)
        org.junit.Assert.assertTrue(context.getString(R.string.tools_card_organize).contains(organise, ignoreCase = true))
    }
}
