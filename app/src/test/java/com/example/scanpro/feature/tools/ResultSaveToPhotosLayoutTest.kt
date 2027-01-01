package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfToolResult
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PDF to images and Extract images offer "Save to Photos" on the result card (Android 10 and later), as a full tap
 * target that fits a 360 dp phone at twice the font size; a PDF result and older Android do not show it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ResultSaveToPhotosLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun zipResult(): PdfToolResult {
        val zip = File(context.cacheDir, "pages_images.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            listOf("page_1.jpg", "page_2.jpg").forEach { out.putNextEntry(ZipEntry(it)); out.write(byteArrayOf(1)); out.closeEntry() }
        }
        return PdfToolResult(outputFile = zip, pageCount = 2, originalSizeBytes = 0, outputSizeBytes = zip.length(), message = "")
    }

    private fun pdfResult(): PdfToolResult {
        val file = File(context.cacheDir, "out.pdf").apply { writeText("%PDF-1.4") }
        return PdfToolResult(outputFile = file, pageCount = 1, originalSizeBytes = 0, outputSizeBytes = file.length(), message = "")
    }

    private fun render(result: PdfToolResult, offer: Boolean = true, supported: Boolean = true) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                MaterialTheme {
                    ResultDialog(result, onDismiss = {}, onView = {}, onSaveAs = {}, offerSaveToPhotos = offer, gallerySupported = supported)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun photosButtons() = rule.onAllNodes(hasTestTag("result-save-to-photos")).fetchSemanticsNodes()

    @Test fun picturesResultOffersSaveToPhotosAsAFullTapTargetThatFits() {
        render(zipResult())
        rule.onNodeWithTag("result-more").performScrollTo().performClick()
        val button = rule.onNode(hasTestTag("result-save-to-photos"))
        button.performScrollTo()
        val bounds = button.fetchSemanticsNode().boundsInRoot
        val density = rule.density.density
        val height = bounds.height / density
        assertTrue("Save to Photos is $height dp tall", height >= 47.5f && height <= 64.5f)
        assertTrue("Save to Photos ends at ${bounds.right / density} dp", bounds.right / density <= 360.5f && bounds.left >= 0f)
        listOf("Share", "Save to device").forEach { label ->
            val node = rule.onNode(hasText(label) and hasClickAction(), useUnmergedTree = false).fetchSemanticsNode().boundsInRoot
            assertTrue("$label ends at ${node.right / density} dp", node.right / density <= 360.5f && node.height / density >= 47.5f)
        }
    }

    @Test fun pdfResultHasNoSaveToPhotos() {
        render(pdfResult())
        assertEquals(0, photosButtons().size)
    }

    @Test fun otherToolsHaveNoSaveToPhotos() {
        render(zipResult(), offer = false)
        assertEquals(0, photosButtons().size)
    }

    @Test fun olderAndroidHasNoSaveToPhotos() {
        render(zipResult(), supported = false)
        assertEquals(0, photosButtons().size)
    }
}
