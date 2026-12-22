package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R4-b (E14): the page strip replaces the arrows in Annotate: bounded at 360 x 640 dp, a tap jumps, marked pages carry a dot. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PageStripNavigationTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val made = mutableListOf<AnnotatePdfViewModel>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)
    @After fun tearDown() = made.forEach { it.close() }

    private fun pdf(): File = File(context.cacheDir, "strip_nav_${System.nanoTime()}.pdf").also { file ->
        PDDocument().use { doc -> repeat(4) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
    }

    private val whitePages = AnnotatePageImages { _, width ->
        Bitmap.createBitmap(width, (width * 842f / 595f).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    private fun label(id: Int, n: Int) = context.getString(id, n, 4)

    private fun dp(px: Float) = px / rule.density.density

    private fun check(fontScale: Float) {
        val vm = AnnotatePdfViewModel(context, androidx.lifecycle.SavedStateHandle()).also { made += it }
        vm.open(Uri.fromFile(pdf()))
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme { AnnotatePdfEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = whitePages) }
            }
        }
        rule.waitUntil(60_000) { vm.state.value.pageSizes.size == 4 }
        vm.add(PageAnnotation(1, Kind.RECTANGLE, ANNOTATE_COLOURS[4], 2.5f, listOf(0.15f, 0.35f, 0.6f, 0.5f)))
        rule.waitForIdle()
        val strip = rule.onNodeWithTag("annotate_strip").fetchSemanticsNode().boundsInRoot
        val page = rule.onNodeWithTag("annotate_page").fetchSemanticsNode().boundsInRoot
        assertTrue("strip inside the width: $strip", strip.left >= -0.5f && dp(strip.right) <= 360.5f)
        assertEquals("strip is one 48 dp row plus its padding", 60f, dp(strip.height), 0.6f)
        assertTrue("page keeps room above the strip", dp(page.height) >= 250f && page.bottom <= strip.top + 0.5f)
        inStrip(label(R.string.viewer_page_of, 1)).assertIsSelected()
        // The page with the annotation says so; the others do not.
        inStrip(label(R.string.strip_page_marked, 2)).performClick()
        rule.waitForIdle()
        assertEquals(1, vm.state.value.page)
        inStrip(label(R.string.strip_page_marked, 2)).assertIsSelected()
        inStrip(label(R.string.viewer_page_of, 4)).performClick()
        rule.waitForIdle()
        assertEquals(3, vm.state.value.page)
    }

    /** The page counter in the bar above has the same words: only the strip's own page is meant. */
    private fun inStrip(words: String) = rule.onNode(hasContentDescription(words) and hasAnyAncestor(hasTestTag("annotate_strip")))

    @Test fun annotateAtNormalText() = check(1f)
    @Test fun annotateAtDoubleText() = check(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun annotateInTamil() = check(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun annotateInTamilAtDoubleText() = check(2f)
}
