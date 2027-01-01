package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F885: the marks made in the viewer outlive the screen (app lock, new text size), and land under the finger. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi",
    shadows = [FakePdfRenderer::class, FakePdfRendererPage::class]
)
class ViewerMarksKeptTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private var onScreen by mutableStateOf(true)
    private lateinit var pdf: Uri

    /** The viewer of a five-page PDF, with the pen out; the marks it makes. */
    private fun markUp(): ViewerMarkup {
        PDFBoxResourceLoader.init(ctx)
        FakePdfRenderer.reset(5)
        val file = folder.newFile("contract.pdf")
        PDDocument().use { doc -> repeat(5) { doc.addPage(PDPage()) }; doc.save(file) }
        pdf = Uri.fromFile(file)
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                if (onScreen) PdfViewerScreen(title = "contract.pdf", pdfUri = pdf, onBack = {}, onShare = {}, onOpenTool = {})
            }
        }
        waitForThePages()
        return marks().also { it.active = true; rule.waitForIdle() }
    }

    private fun waitForThePages() {
        rule.waitUntil(20_000) { rule.onAllNodes(page()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    /** What the viewer itself uses: made here only if the viewer did not make it, and then empty. */
    private fun marks() = ViewModelProvider(rule.activity, viewModelFactory { initializer { ViewerMarkupHolder(createSavedStateHandle()) } })
        .get("viewer-marks:$pdf", ViewerMarkupHolder::class.java).markup

    private fun page(number: Int = 1) = hasContentDescription(ctx.getString(R.string.viewer_page_of, number, 5)) and hasAnyAncestor(hasTestTag(VIEWER_PAGES_TAG))

    /** Draws with one finger from [from] to [to] (screen pixels) and checks that the line on the page runs just there. */
    private fun drawAndCheck(markup: ViewerMarkup, from: Offset, to: Offset) {
        val before = markup.strokes.size
        rule.onNodeWithTag(VIEWER_PAGES_TAG).performTouchInput {
            down(from)
            repeat(20) { moveBy((to - from) / 20f) }
            up()
        }
        rule.waitForIdle()
        assertEquals(before + 1, markup.strokes.size)
        val stroke = markup.strokes.last()
        // Where the page is on the screen, zoom included, from the picture itself.
        val box = rule.onNode(page(stroke.page + 1)).fetchSemanticsNode().layoutInfo.coordinates
        val root = rule.onNodeWithTag(VIEWER_PAGES_TAG).fetchSemanticsNode().positionInRoot
        fun seen(x: Float, y: Float) = box.localToRoot(Offset(x * box.size.width, y * box.size.height)) - root
        val start = seen(stroke.points[0], stroke.points[1])
        val end = seen(stroke.points[stroke.points.size - 2], stroke.points.last())
        assertEquals("starts under the finger: $start, $from", 0f, (start - from).getDistance(), 3f)
        assertEquals("ends under the finger: $end, $to", 0f, (end - to).getDistance(), 3f)
    }

    @Test fun aLineRunsUnderTheFingerFromEdgeToEdge() {
        val markup = markUp()
        val width = rule.onNodeWithTag(VIEWER_PAGES_TAG).fetchSemanticsNode().size.width.toFloat()
        drawAndCheck(markup, Offset(6f, 700f), Offset(width - 6f, 760f))
    }

    @Test fun aLineRunsUnderTheFingerOnAZoomedPage() {
        val markup = markUp()
        rule.onNodeWithTag(VIEWER_PAGES_TAG).performTouchInput {
            down(0, center - Offset(100f, 0f)); down(1, center + Offset(100f, 0f))
            repeat(20) { updatePointerBy(0, Offset(-10f, 0f)); updatePointerBy(1, Offset(10f, 0f)); move() }
            up(0); up(1)
        }
        rule.waitForIdle()
        assertTrue("a pinch makes no mark", markup.strokes.isEmpty())
        val shown = rule.onNode(page()).fetchSemanticsNode().layoutInfo.coordinates
        assertTrue("zoomed in", (shown.localToRoot(Offset(shown.size.width.toFloat(), 0f)) - shown.localToRoot(Offset.Zero)).x > shown.size.width * 1.5f)
        drawAndCheck(markup, Offset(300f, 700f), Offset(800f, 900f))
    }

    /** What the lock screen does: the whole viewer leaves the screen, and comes back after the unlock. */
    @Test fun theMarksComeBackWithTheViewer() {
        val markup = markUp()
        drawAndCheck(markup, Offset(300f, 700f), Offset(800f, 900f))
        drawAndCheck(markup, Offset(300f, 800f), Offset(800f, 1000f))
        rule.runOnUiThread { onScreen = false }
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(page()).fetchSemanticsNodes().isEmpty())
        rule.runOnUiThread { onScreen = true }
        rule.waitForIdle()
        waitForThePages()
        assertEquals(2, marks().strokes.size)
        assertTrue("still drawing", marks().active)
        marks().undo()
        assertEquals("with the Undo steps", 1, marks().strokes.size)
    }

    /** Android closes the app in the background, and the person comes back to it. */
    @Test fun theMarksComeBackAfterAndroidClosedTheApp() {
        val saved = SavedStateHandle()
        val before = ViewerMarkupHolder(saved).markup
        before.active = true
        before.tool = MarkupTool.HIGHLIGHTER
        before.penSize = 2
        val points = listOf(0f, 1f, 0.123456f, 0.654321f, 0.5f, 0.5f)
        before.add(before.newStroke(3, points))
        before.tool = MarkupTool.PEN
        before.add(before.newStroke(0, points))
        @Suppress("RestrictedApi") val state: Bundle = saved.savedStateProvider().saveState()
        @Suppress("RestrictedApi") val after = ViewerMarkupHolder(SavedStateHandle.createHandle(state, null)).markup
        assertTrue(after.active)
        assertEquals(2, after.penSize)
        assertEquals(before.strokes.map { it.copy(points = emptyList()) }, after.strokes.map { it.copy(points = emptyList()) })
        after.strokes.forEach { stroke -> stroke.points.zip(points).forEach { (now, then) -> assertEquals(then, now, 0.00001f) } }
        assertFalse(after.canUndo)
    }

    /** Android closes an app whose saved state is too large: heavy marks are kept with fewer points, but all of them. */
    @Test fun manyMarksStayWithinTheLimit() {
        val heavy = ViewerMarkup()
        val points = List(2_000) { (it % 500) / 500f }
        repeat(300) { heavy.add(heavy.newStroke(it % 7, points)) }
        val bytes = heavy.toBytes(max = 100_000)
        assertTrue("${bytes.size}", bytes.size in 20_000..100_000)
        val back = ViewerMarkup().apply { restore(bytes) }
        assertEquals(heavy.strokes.map { it.page }, back.strokes.map { it.page })
        back.strokes.forEach {
            assertEquals("first point", 0f, it.points.first(), 0.001f)
            assertEquals("last point", points.last(), it.points.last(), 0.001f)
            assertEquals("whole points", 0, it.points.size % 2)
        }
    }

    @Test fun bytesThatCannotBeReadLeaveNoMarks() {
        val markup = ViewerMarkup().apply { restore(byteArrayOf(1, 1, 9)) }
        assertTrue(markup.strokes.isEmpty())
        assertFalse(markup.active)
    }
}
