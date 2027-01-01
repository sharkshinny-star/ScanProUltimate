package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T12 (UI-3): at 360 x 640 dp, text 1x and 2x, English and Tamil, the Merge editor's bottom bar (summary and button
 * only) takes at most a quarter of the height, and the order options are in the scrolling content, above the bar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class MergeEditorBottomBarTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun pdf(name: String, pages: Int): Uri {
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, name)
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun check(fontScale: Float, tamil: Boolean) {
        val files = listOf(pdf("m1.pdf", 3), pdf("m2.pdf", 3))
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(rule.density.density, fontScale)
            ) {
                MaterialTheme { MergeEditor(initialUris = files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> }) }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("merge_interleave").performClick()
        rule.waitForIdle()
        val px = rule.density.density
        val interleave = rule.onNodeWithTag("merge_interleave").fetchSemanticsNode().boundsInRoot
        val bar = rule.onNodeWithTag("merge_bottom_bar").fetchSemanticsNode().boundsInRoot
        val barTop = bar.top
        val barHeight = bar.height / px
        assertTrue("bottom bar $barHeight dp at $fontScale x, tamil=$tamil", barHeight <= 640f * 0.25f + 0.5f)
        assertTrue("options sit above the bar (bottom ${interleave.bottom / px} dp, bar top ${barTop / px} dp)", interleave.bottom <= barTop + 0.5f)
        assertTrue(rule.onAllNodes(hasTestTag("merge_preview")).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun englishNormalText() = check(1f, false)
    @Test fun englishDoubleText() = check(2f, false)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamilNormalText() = check(1f, true)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamilDoubleText() = check(2f, true)
}
