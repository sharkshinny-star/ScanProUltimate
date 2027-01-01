package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.pages.MergeEditor
import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.MergeOptions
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

/**
 * N10: the Merge editor's bottom bar gains "Alternate pages" (and, when on, "Backs in reverse order") for two files.
 * The real editor is rendered on a phone-sized screen; the rows must stay one tap target each (48 to 120 dp, also at
 * 1.5x text), the Merge button must stay on screen, and the choice must reach [MergeOptions].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class MergeEditorLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun pdf(name: String, pages: Int): Uri {
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, name)
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    @Test fun twoFilesOfferAlternatePagesWithoutPushingTheButtonOffScreen() {
        val files = listOf(pdf("fronts.pdf", 3), pdf("backs.pdf", 3))
        var confirmed: MergeOptions? = null
        rule.setContent {
            MaterialTheme {
                MergeEditor(initialUris = files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, options -> confirmed = options })
            }
        }
        rule.onNodeWithTag("merge_interleave").assertIsOff()
        rule.onNodeWithTag("merge_interleave").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("merge_interleave").assertIsOn()
        rule.onNodeWithTag("merge_reverse_second").assertIsOn()

        val px = rule.density.density
        val screenHeightDp = 640f
        for (tag in listOf("merge_interleave", "merge_reverse_second")) {
            val height = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.height / px
            assertTrue("$tag row height $height dp", height in 47.5f..120f)
        }
        val button = rule.onNodeWithText("Merge 2 files", substring = true)
        button.assertIsDisplayed()
        val bottom = button.fetchSemanticsNode().boundsInRoot.bottom / px
        assertTrue("button bottom $bottom dp within the screen", bottom <= screenHeightDp + 0.5f)

        button.performClick()
        rule.waitForIdle()
        assertEquals(MergeOptions(interleave = true, reverseSecond = true), confirmed)
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun largeTextKeepsTheRowsBounded() {
        val files = listOf(pdf("a.pdf", 2), pdf("b.pdf", 1))
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(rule.density.density, fontScale = 1.5f)
            ) {
                MaterialTheme {
                    MergeEditor(initialUris = files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> })
                }
            }
        }
        rule.onNodeWithTag("merge_interleave").performClick()
        rule.waitForIdle()
        val px = rule.density.density
        val height = rule.onNodeWithTag("merge_interleave").fetchSemanticsNode().boundsInRoot.height / px
        assertTrue("row height at 1.5x text $height dp", height in 47.5f..160f)
        rule.onNodeWithText("Merge 2 files", substring = true).assertIsDisplayed()
    }

    @Test fun threeFilesDoNotOfferAlternatePages() {
        val files = listOf(pdf("x.pdf", 1), pdf("y.pdf", 1), pdf("z.pdf", 1))
        rule.setContent {
            MaterialTheme {
                MergeEditor(initialUris = files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> })
            }
        }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("merge_interleave")).fetchSemanticsNodes().size)
    }
}
