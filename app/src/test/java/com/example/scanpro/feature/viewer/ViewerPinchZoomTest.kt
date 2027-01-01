package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R61: two fingers one above the other zoom the pages of a long PDF. The list under them took the first finger's
 * movement as a scroll, and the pinch was then dropped. One finger still scrolls.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi",
    shadows = [FakePdfRenderer::class, FakePdfRendererPage::class]
)
class ViewerPinchZoomTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @get:Rule val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun openLongPdf() {
        PDFBoxResourceLoader.init(ctx)
        FakePdfRenderer.reset(PAGES)
        val file = folder.newFile("long.pdf")
        PDDocument().use { doc -> repeat(PAGES) { doc.addPage(PDPage()) }; doc.save(file) }
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfViewerScreen(title = "long.pdf", pdfUri = Uri.fromFile(file), onBack = {}, onShare = {}, onOpenTool = {})
            }
        }
        rule.waitUntil(10_000) {
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
    }

    private fun zoomedIn(): Boolean {
        val reset = ctx.getString(R.string.viewer_reset_zoom)
        return rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
            .any { node -> node.config[SemanticsActions.CustomActions].any { it.label == reset } }
    }

    private fun list(): SemanticsNode =
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNode()

    private fun scrolled() = list().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        rule.onNodeWithTag(VIEWER_PAGES_TAG).performTouchInput(block)
        rule.waitForIdle()
    }

    /** Moves the fingers that are down by [first] and [second] in small steps, as a phone reports them. */
    private fun TouchInjectionScope.drag(first: Offset, second: Offset? = null, steps: Int = 20) = repeat(steps) {
        updatePointerBy(0, first / steps.toFloat())
        second?.let { updatePointerBy(1, it / steps.toFloat()) }
        move()
    }

    private fun TouchInjectionScope.spreadUpAndDown() {
        down(0, center - Offset(0f, 100f))
        down(1, center + Offset(0f, 100f))
        drag(Offset(0f, -250f), Offset(0f, 250f))
        up(0)
        up(1)
    }

    @Test fun fingersMovingApartUpAndDownZoom() {
        touch { spreadUpAndDown() }
        assertTrue("zoomed in", zoomedIn())
    }

    @Test fun aSecondFingerAfterAScrollHasBegunZooms() {
        touch {
            down(0, center)
            drag(Offset(0f, -300f))
            down(1, center + Offset(0f, 100f))
            drag(Offset(0f, -200f), Offset(0f, 300f))
            up(0)
            up(1)
        }
        assertTrue("zoomed in", zoomedIn())
    }

    @Test fun oneFingerScrollsAndDoesNotZoom() {
        val before = scrolled()
        touch {
            down(center)
            drag(Offset(0f, -500f))
            up()
        }
        assertTrue("scrolled from $before to ${scrolled()}", scrolled() > before)
        assertFalse("not zoomed", zoomedIn())
    }

    /** The list cannot scroll past its first page: the zoomed view itself has to move to show the top edge. */
    @Test fun twoFingersReachTheTopOfTheFirstPageWhenZoomed() {
        val top = list().positionInRoot.y
        touch { spreadUpAndDown() }
        assertTrue("the top is off screen at ${list().positionInRoot.y}", list().positionInRoot.y < top - 100f)
        repeat(4) {
            touch {
                down(0, center - Offset(100f, 400f))
                down(1, center + Offset(100f, -400f))
                drag(Offset(0f, 900f), Offset(0f, 900f))
                up(0)
                up(1)
            }
        }
        assertEquals("top of the pages", top, list().positionInRoot.y, 1f)
    }

    private companion object {
        const val PAGES = 5
    }
}
