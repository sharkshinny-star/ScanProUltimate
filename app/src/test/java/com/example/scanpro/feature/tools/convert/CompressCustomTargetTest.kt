package com.example.scanpro.feature.tools.convert

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Compress PDF, custom size: a decimal comma counts as one instead of being dropped ("1,5" MB was read as 15 MB). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class CompressCustomTargetTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun commaIsADecimalOrThousandsSeparator() {
        assertEquals(1_500_000L, customTargetBytes("1,5", "MB", 1000.0))
        assertEquals(1_500_000L, customTargetBytes("1.5", "MB", 1000.0))
        assertEquals(500_000L, customTargetBytes("0,500", "MB", 1000.0))
        assertEquals(1_500_000L, customTargetBytes("1,500", "KB", 1000.0))
        assertEquals(500_000L, customTargetBytes("500", "KB", 1000.0))
        assertEquals(512_000L, customTargetBytes("500", "KB", 1024.0))
        listOf("", ",", ".", "0", "0,0").forEach { assertNull(it, customTargetBytes(it, "MB", 1000.0)) }
    }

    @Test fun theFieldKeepsATypedComma() {
        PDFBoxResourceLoader.init(app)
        val file = File(app.cacheDir, "comma.pdf")
        PDDocument().use { it.addPage(PDPage()); it.save(file) }
        rule.setContent { MaterialTheme { CompressPdfDialog(app, Uri.fromFile(file), onDismiss = {}, onConfirm = { _, _ -> }) } }
        // The PDF is read in the background, which moves the choices: on a busy machine the tap fell beside this one.
        val reading = app.getString(R.string.pages_compress_estimating)
        rule.waitUntil(30_000) { rule.onAllNodesWithText(reading).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText(app.getString(R.string.tools_compress_preset_custom)).performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        listOf("1", ",", "5").forEach { rule.onNode(hasSetTextAction()).performTextInput(it) }
        rule.onNode(hasSetTextAction()).assertTextContains("1,5")
    }
}
