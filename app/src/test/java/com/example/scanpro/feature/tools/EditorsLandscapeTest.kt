package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.image.StraightenPagesEditor
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI audit row 15 (P2-3): on a phone held sideways (740 x 360 dp) and on a tablet, the full-screen editors keep their
 * main button whole on screen, at least 48 dp tall, and leave room for their content. Phone portrait is covered by
 * each editor's own test.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w740dp-h360dp-land-xxhdpi")
class EditorsLandscapeTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(name: String, pages: Int): Uri {
        val file = File(context.cacheDir, name)
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun screenDp(): Pair<Float, Float> {
        val metrics = context.resources.displayMetrics
        return metrics.widthPixels / metrics.density to metrics.heightPixels / metrics.density
    }

    /** The button is whole on screen and a full touch target; the content above it keeps at least [room] dp. */
    private fun assertActionOnScreen(button: SemanticsNodeInteraction, room: Float = 120f) {
        val d = rule.density.density
        val (width, height) = screenDp()
        val b = button.fetchSemanticsNode().boundsInRoot
        assertTrue("button $b inside ${width}x$height dp", b.left >= 0f && b.top >= 0f && b.right / d <= width + 0.5f && b.bottom / d <= height + 0.5f)
        assertTrue("button ${b.height / d} dp tall", b.height / d >= 47.5f)
        assertTrue("content keeps ${b.top / d} dp above the button", b.top / d >= room)
    }

    @Test fun mergeKeepsItsButton() {
        val files = listOf(pdf("land_a.pdf", 2), pdf("land_b.pdf", 2), pdf("land_c.pdf", 2))
        rule.setContent { MaterialTheme { MergeEditor(initialUris = files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> }) } }
        rule.waitForIdle()
        assertActionOnScreen(rule.onNodeWithText("Merge 3 files", substring = true))
    }

    @Test fun imagesToPdfKeepsItsButton() {
        val uris = (1..4).map { i ->
            val file = File(context.cacheDir, "land_$i.jpg")
            file.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
            Uri.fromFile(file)
        }
        rule.setContent { MaterialTheme { ImagesToPdfEditor(initialUris = uris, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = {}) } }
        rule.waitForIdle()
        assertActionOnScreen(rule.onNodeWithText(context.getString(R.string.tools_img2pdf_next)))
    }

    @Test fun straightenKeepsItsButton() {
        val uri = pdf("land_straighten.pdf", 3)
        val pictures = AnnotatePageImages { _, _ -> Bitmap.createBitmap(100, 141, Bitmap.Config.ARGB_8888) }
        rule.setContent { MaterialTheme { StraightenPagesEditor(uri, onDismiss = {}, onConfirm = {}, images = pictures) } }
        rule.waitUntil(60_000) { runCatching { rule.onNodeWithTag("straighten_save").fetchSemanticsNode() }.isSuccess }
        rule.waitForIdle()
        assertActionOnScreen(rule.onNodeWithTag("straighten_save"))
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletKeepsTheButtonsToo() {
        val files = listOf(pdf("tab_a.pdf", 2), pdf("tab_b.pdf", 2))
        rule.setContent { MaterialTheme { MergeEditor(initialUris = files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> }) } }
        rule.waitForIdle()
        assertActionOnScreen(rule.onNodeWithText("Merge 2 files", substring = true), room = 300f)
    }
}
