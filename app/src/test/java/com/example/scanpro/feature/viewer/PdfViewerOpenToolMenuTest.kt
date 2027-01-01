package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * tools-edit-image-3: a PDF opened in the viewer (often a form or contract from another app) can be sent straight to
 * Sign or Edit from the bottom bar and to Fill form, Compress or Protect from its Tools sheet (F795), at phone width, with
 * rows of 48 dp at least.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi", shadows = [OnePagePdfRenderer::class])
class PdfViewerOpenToolMenuTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val toolLabels = listOf(
        R.string.tools_card_sign, R.string.tools_card_fill, R.string.tools_card_edit_pdf,
        R.string.viewer_compress_pdf, R.string.viewer_protect_with_password
    )

    private fun show(onOpenTool: ((String) -> Unit)?) {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("contract.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfViewerScreen(title = "contract.pdf", pdfUri = Uri.fromFile(file), onBack = {}, onShare = {}, onOpenTool = onOpenTool)
            }
        }
        rule.awaitViewerBar()
    }

    private fun row(key: String) = rule.onNodeWithTag(viewerBarTag(key))

    @Test
    fun signAndEditAreOnTheBarAndTheOthersUnderTools() {
        val opened = mutableListOf<String>()
        show { opened += it }
        row("sign").assertIsDisplayed().performClick()
        row("edit_pdf").assertIsDisplayed().performClick()
        assertEquals(listOf("sign", "edit_pdf"), opened)
        row("fill").assertDoesNotExist()
        row("tools").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(VIEWER_TOOLS_SHEET_TAG).assertIsDisplayed()
        for (key in listOf("fill", "compress", "protect", "print")) {
            val b = row(key).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("row $key $b outside 360 dp", b.left >= 0.dp && b.right <= 360.5.dp)
            assertTrue("row $key height ${b.bottom - b.top}", b.bottom - b.top >= 48.dp - 0.5.dp)
        }
        row("compress").performClick()
        rule.waitForIdle()
        assertEquals(listOf("sign", "edit_pdf", "compress"), opened)
        // The sheet closes when a tool is chosen.
        rule.onAllNodes(hasTestTag(VIEWER_TOOLS_SHEET_TAG)).assertCountEquals(0)
    }

    @Test
    fun withoutToolsTheBarHasShareMarkUpAndPrint() {
        show(null)
        for (key in listOf("share", "markup", "print")) row(key).assertIsDisplayed()
        for (key in listOf("sign", "edit_pdf", "tools")) row(key).assertDoesNotExist()
        toolLabels.forEach { rule.onNodeWithText(ctx.getString(it)).assertDoesNotExist() }
    }
}
