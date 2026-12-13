package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
 * Sign, Fill form, Edit PDF text, Compress or Protect from the More menu, at phone width, with 48 dp rows.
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
        rule.waitForIdle()
        rule.onNodeWithContentDescription(ctx.getString(R.string.common_more)).performClick()
        rule.waitForIdle()
    }

    @Test
    fun toolItemsShowAndSignOpensSign() {
        val opened = mutableListOf<String>()
        show { opened += it }
        toolLabels.forEach { label ->
            val node = rule.onNodeWithText(ctx.getString(label))
            node.assertIsDisplayed()
            val b = node.getUnclippedBoundsInRoot()
            assertTrue("menu item $b outside 360 dp", b.left >= 0.dp && b.right <= 360.dp)
            assertTrue("menu item height ${b.bottom - b.top}", b.bottom - b.top >= 48.dp - 0.5.dp)
        }
        rule.onNodeWithText(ctx.getString(R.string.tools_card_sign)).performClick()
        rule.waitForIdle()
        assertEquals(listOf("sign"), opened)
        // The menu closed with the tap.
        rule.onNodeWithText(ctx.getString(R.string.tools_card_fill)).assertDoesNotExist()
    }

    @Test
    fun noToolItemsWithoutOnOpenTool() {
        show(null)
        rule.onNodeWithText(ctx.getString(R.string.viewer_print_save_as_pdf)).assertIsDisplayed()
        toolLabels.forEach { rule.onNodeWithText(ctx.getString(it)).assertDoesNotExist() }
    }
}
