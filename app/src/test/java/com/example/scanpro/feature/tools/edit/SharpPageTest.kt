package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.SignatureLibrary
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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

/** F923: Mark up and Sign draw the page again in more detail once it is zoomed in, and never more than about 24 MB of it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class SharpPageTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val widths = CopyOnWriteArrayList<Int>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)
    @After fun tearDown() = scope.cancel()

    private fun picture(width: Int): Bitmap {
        widths += width
        return Bitmap.createBitmap(width, width * 842 / 595, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    private fun SemanticsNodeInteraction.spread() = performTouchInput {
        down(0, center - Offset(100f, 0f)); down(1, center + Offset(100f, 0f))
        for (k in 1..10) { updatePointerTo(0, center - Offset(100f + 15f * k, 0f)); updatePointerTo(1, center + Offset(100f + 15f * k, 0f)); move() }
        up(0); up(1)
    }

    @Test fun aLongPageIsNeverDrawnLargerThanAnOrdinaryOne() {
        assertEquals(2048, sharpPageWidth(595f / 842f, 1100))
        assertEquals("a till receipt", 1100, sharpPageWidth(0.1f, 1100))
        val wide = sharpPageWidth(0.4f, 1100)
        assertTrue("$wide", wide in 1101..2047 && wide.toLong() * (wide / 0.4f).toLong() <= 6_000_000L)
    }

    @Test fun markUpDrawsAZoomedPageInMoreDetail() {
        val file = File(context.cacheDir, "sharp.pdf")
        PDDocument().use { it.addPage(PDPage(PDRectangle.A4)); it.save(file) }
        val vm = AnnotatePdfViewModel(context, SavedStateHandle())
        vm.open(Uri.fromFile(file))
        rule.setContent { MaterialTheme { AnnotatePdfEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = AnnotatePageImages { _, width -> picture(width) }) } }
        rule.waitUntil(60_000) { vm.state.value.pageSizes.isNotEmpty() && 1100 in widths }
        rule.waitForIdle()
        assertTrue(widths.none { it > 1100 })
        rule.onNodeWithTag("annotate_page").spread()
        rule.waitForIdle()
        rule.waitUntil(30_000) { 2048 in widths }
        vm.close()
    }

    @Test fun signDrawsAZoomedPageInMoreDetail() {
        val draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { context.cacheDir }
        val source = SignPageSource(1, render = { _, width -> picture(width) })
        rule.setContent {
            MaterialTheme { SignModePage(Uri.parse("file:///none.pdf"), draft, 0, onClose = {}, host = EditHost(bar = {}, onClose = {}), pages = source) }
        }
        rule.waitUntil(30_000) { 1100 in widths }
        rule.waitForIdle()
        assertTrue(widths.none { it > 1100 })
        rule.onNodeWithContentDescription(context.getString(R.string.r6_sign_page_zoom)).spread()
        rule.waitForIdle()
        rule.waitUntil(30_000) { 2048 in widths }
    }
}
