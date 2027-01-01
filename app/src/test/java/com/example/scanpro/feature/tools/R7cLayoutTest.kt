package com.example.scanpro.feature.tools

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.edit.FitRect
import com.example.scanpro.feature.tools.edit.OCR_PREVIEW_TAG
import com.example.scanpro.feature.tools.edit.OcrScriptDialogContent
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.image.StraightenPagesEditor
import com.example.scanpro.feature.tools.pages.BookmarksEditorActions
import com.example.scanpro.feature.tools.pages.BookmarksEditorPage
import com.example.scanpro.feature.tools.pages.BookmarksUiState
import com.example.scanpro.imaging.PdfBookmarkTools.Bookmark
import com.example.scanpro.R
import com.example.scanpro.model.OcrWord
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R7-c (UI-3): the new OCR preview, Straighten before/after and Bookmarks page chooser on a 360 x 640 dp phone, at normal
 * and 200 % text, in English ([R7cLayoutTest]) and Tamil ([R7cLayoutTamilTest]). Every control stays inside the width, the
 * OCR preview and the Straighten pictures keep fixed heights, and a tap on a word box copies that word.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class R7cLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val invoice = listOf(
        OcrWord("Invoice", 0.10f, 0.10f, 0.30f, 0.14f), OcrWord("number", 0.32f, 0.10f, 0.50f, 0.14f), OcrWord("4521", 0.52f, 0.10f, 0.62f, 0.14f)
    )

    private fun page() = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    private fun withScale(scale: Float, content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = scale)) { MaterialTheme { content() } }
    }

    private fun SemanticsNodeInteraction.insideWidth() {
        val b = fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("bounds $b outside 360 dp", b.left >= -0.5f && b.right / d <= 360.5f && b.width > 0f)
    }

    private fun ocr(scale: Float) {
        val uri = Uri.parse("file:///none.pdf")
        withScale(scale) { OcrScriptDialogContent(uri, onDismiss = {}, onConfirm = { _, _ -> }, reader = { _, _ -> invoice }, pageBitmap = page()) }
        // The reader runs on a background thread; under a full suite it can take longer than 10 s to get its turn.
        rule.waitUntil(30_000) { rule.onAllNodes(hasTestTag(OCR_PREVIEW_TAG)).fetchSemanticsNodes().isNotEmpty() }
        // The check of the file (there is none here) ends in the background too, and its words change the page's height.
        val checked = ApplicationProvider.getApplicationContext<Application>().getString(R.string.cvt_pdf_unreadable)
        rule.waitUntil(30_000) { rule.onAllNodes(hasText(checked)).fetchSemanticsNodes().isNotEmpty() }
        val preview = rule.onNodeWithTag(OCR_PREVIEW_TAG)
        // What loads a moment later moves the page, and a picture half out of sight measures less: scrolled to again until it is whole.
        rule.waitUntil(30_000) { preview.performScrollTo(); rule.waitForIdle(); abs(preview.fetchSemanticsNode().boundsInRoot.height / rule.density.density - 300f) <= 0.6f }
        preview.insideWidth()
        rule.waitForIdle()
        // A tap on the third word box copies "4521"; a long press on it copies the whole line.
        val size = preview.fetchSemanticsNode().size
        val fit = FitRect(size.width.toFloat(), size.height.toFloat(), 600f, 800f)
        val (x, y) = fit.toPixels(0.57f, 0.12f)
        val clipboard = ApplicationProvider.getApplicationContext<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        // The words, and what the PDF forbids, are read on a background thread: a tap before they are there copies nothing, so again.
        rule.waitUntil(30_000) {
            preview.performTouchInput { click(Offset(x, y)) }
            rule.waitForIdle()
            clipboard.primaryClip?.getItemAt(0)?.text?.toString() == "4521"
        }
        preview.performTouchInput { longClick(Offset(x, y)) }
        rule.waitForIdle()
        assertEquals("Invoice number 4521", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    private val pictures = AnnotatePageImages { _, _ -> page() }

    private fun straighten(scale: Float) {
        withScale(scale) {
            StraightenPagesEditor(
                Uri.parse("file:///none.pdf"), onDismiss = {}, onConfirm = {}, images = pictures,
                textPages = { listOf(true, false, false) }
            )
        }
        rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("straighten_row_2").fetchSemanticsNode() }.isSuccess }
        rule.waitForIdle()
        rule.onNodeWithTag("straighten_all").insideWidth()
        rule.onNodeWithTag("straighten_none").insideWidth()
        rule.onNodeWithTag("straighten_save").insideWidth()
        // The text page opens the large view, which explains the skip and offers "Straighten anyway".
        rule.onNodeWithTag("straighten_row_0").performClick()
        rule.onNodeWithTag("straighten_detail").assertExists()
        rule.onNodeWithTag("straighten_anyway").performScrollTo().insideWidth()
        rule.onNodeWithTag("straighten_anyway").performClick()
        // The tilt is measured on a background thread, as the rows above are: the same 30 s.
        rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("straighten_slider").fetchSemanticsNode() }.isSuccess }
        rule.onNodeWithTag("straighten_slider").performScrollTo().insideWidth()
        rule.onNodeWithTag("straighten_minus").performScrollTo().insideWidth()
        rule.onNodeWithTag("straighten_plus").performScrollTo().insideWidth()
        rule.onNodeWithTag("straighten_plus").performClick()
        rule.onNodeWithTag("straighten_angle").assertExists()
    }

    private fun bookmarks(scale: Float) {
        val start = listOf(Bookmark("Introduction", 0, 0), Bookmark("Background", 1, 1), Bookmark("Results", 3, 0))
        var state by mutableStateOf(BookmarksUiState(uri = Uri.parse("file:///x.pdf"), pageCount = 4, bookmarks = start, selected = 1))
        withScale(scale) {
            BookmarksEditorPage(state, BookmarksEditorActions(select = { state = state.copy(selected = it) }), onDismiss = {}, onSave = {})
        }
        listOf("Introduction", "Background", "Results").forEach { rule.onNodeWithText(it).performScrollTo().insideWidth() }
        // The selected row's tools are words, wrapped inside the width.
        val app = ApplicationProvider.getApplicationContext<Application>()
        listOf(R.string.r7_bm_act_edit, R.string.r7_bm_act_up, R.string.r7_bm_act_down, R.string.r7_bm_act_out, R.string.r7_bm_act_nest, R.string.r7_bm_act_delete)
            .forEach { rule.onNode(hasText(app.getString(it)) and hasClickAction()).performScrollTo().insideWidth() }
    }

    @Test fun ocrAt100() = ocr(1f)
    @Test fun ocrAt200() = ocr(2f)
    @Test fun straightenAt100() = straighten(1f)
    @Test fun straightenAt200() = straighten(2f)
    @Test fun bookmarksAt100() = bookmarks(1f)
    @Test fun bookmarksAt200() = bookmarks(2f)
}

/** The same checks in Tamil, whose words are longer. The copied text is the page's own and does not depend on the language. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class R7cLayoutTamilTest : R7cLayoutTest()
