package com.example.scanpro.feature.tools.redact

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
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
 * F924 on a small phone, text scale 1 and 2: Redact text on a PDF with a typed and a scanned page names the scanned page
 * before anything runs and offers to read it first; the field stays a field's height and the notice stays on the screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class RedactUnreadPagesLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(scanned: Boolean): Uri {
        val file = File(context.cacheDir, "mixed_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val typed = PDPage(PDRectangle.A4).also { doc.addPage(it) }
            PDPageContentStream(doc, typed).use {
                it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(72f, 700f)
                it.showText("Alice paid Bob the full amount agreed last month."); it.endText()
            }
            if (scanned) {
                val scan = PDPage(PDRectangle.A4).also { doc.addPage(it) }
                val picture = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
                PDPageContentStream(doc, scan).use { it.drawImage(LosslessFactory.createFromImage(doc, picture), 0f, 0f, 595f, 842f) }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun showsTheNotice(fontScale: Float) {
        var ocr = 0
        val uri = pdf(scanned = true)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme { RedactDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _ -> }, onRunOcr = { ocr++ }) }
            }
        }
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("redact_unread_pages").fetchSemanticsNodes().isNotEmpty() }
        val field = rule.onNode(hasSetTextAction())
        field.performScrollTo().performClick()
        val fieldBox = field.getUnclippedBoundsInRoot()
        assertTrue("field $fieldBox", fieldBox.bottom - fieldBox.top in 56.dp..320.dp)
        val notice = rule.onNodeWithTag("redact_unread_pages")
        notice.performScrollTo().assertIsDisplayed()
        notice.assertTextContains(context.resources.getQuantityString(R.plurals.tools_redact_unread_pages, 1, "2"))
        val box = notice.getUnclippedBoundsInRoot()
        assertTrue("notice $box", box.left >= 0.dp && box.right <= 360.dp && box.bottom - box.top <= 420.dp)
        rule.onNodeWithTag("redact_run_ocr").performScrollTo().performClick()
        assertEquals(1, ocr)
    }

    @Test
    fun theScannedPageIsNamed() = showsTheNotice(1f)

    @Test
    fun theScannedPageIsNamedAtDoubleTextSize() = showsTheNotice(2f)

    @Test
    fun aTypedPdfHasNoNotice() {
        val uri = pdf(scanned = false)
        rule.setContent { MaterialTheme { RedactDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _ -> }, onRunOcr = {}) } }
        val find = context.getString(R.string.edit_redact_reading)
        rule.waitUntil(30_000) { rule.onAllNodes(androidx.compose.ui.test.hasText(find)).fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag("redact_unread_pages").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTag("redact_run_ocr").fetchSemanticsNodes().size)
    }
}
