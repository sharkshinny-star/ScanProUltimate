package com.example.scanpro.feature.tools.convert

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Compress PDF: choosing a level or a target size changes the choices in place. The page must not open again or jump to its top. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class CompressStaysInPlaceTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun choosingATargetSizeAndBackKeepsThePageWhereItIs() {
        PDFBoxResourceLoader.init(app)
        val file = File(app.cacheDir, "stay.pdf")
        PDDocument().use { it.addPage(PDPage()); it.save(file) }
        rule.setContent { MaterialTheme { CompressPdfDialog(app, Uri.fromFile(file), onDismiss = {}, onConfirm = { _, _ -> }) } }
        val target = app.getString(R.string.tools_compress_preset_custom)
        val strong = app.getString(R.string.tools_compress_preset_maximum)
        rule.waitUntil(20_000) { rule.onAllNodes(hasText(app.getString(R.string.pages_compress_no_change))).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(target).performScrollTo()
        rule.waitForIdle()
        fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
        val windows = ShadowDialog.getShownDialogs().size
        for (choice in listOf(target, strong, target, strong)) {
            val before = top(choice)
            rule.onNodeWithText(choice).performClick()
            rule.waitForIdle()
            assertEquals("the page opened again after \"$choice\"", windows, ShadowDialog.getShownDialogs().size)
            assertEquals("\"$choice\" moved under the finger", before, top(choice), 2f)
        }
        rule.onNodeWithText(target).performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
    }
}
