package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertEquals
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
 * R61: in the real viewer the strip of pages fades away when the zoom starts (it used to go in one frame) and fades back
 * at fit; it keeps its size and place meanwhile, and the bar with Mark up under it never moves.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi",
    shadows = [RecordingPdfRenderer::class, RecordingPdfPage::class]
)
class ViewerStripFadeLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @get:Rule val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun reset() = RecordingPdfRenderer.reset()

    private fun show(motion: Boolean) {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("report.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motion) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    PdfViewerScreen(title = "report.pdf", pdfUri = Uri.fromFile(file), onBack = {}, onShare = {}, onOpenTool = {})
                }
            }
        }
        rule.waitUntil(10_000) { stripShown() && zoomActions().isNotEmpty() }
        rule.waitForIdle()
    }

    /** The strip's cell for the second page: the only thing with that name that can be tapped. */
    private fun cell() = hasContentDescription(ctx.getString(R.string.viewer_page_of, 2, RecordingPdfRenderer.PAGES)) and hasClickAction()

    private fun stripShown() = rule.onAllNodes(cell()).fetchSemanticsNodes().isNotEmpty()

    private fun zoomActions() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
        .flatMap { it.config[SemanticsActions.CustomActions] }
        .filter { it.label == ctx.getString(R.string.viewer_zoom_in) || it.label == ctx.getString(R.string.viewer_reset_zoom) }

    /** Zooms in, or back to fit, with TalkBack's action on the pages; no frame is drawn yet. */
    private fun toggleZoom() {
        val action = zoomActions().single()
        rule.runOnIdle { action.action() }
        // Without this the new zoom only reaches the screen at the next look at it, some frames later.
        rule.runOnIdle { Snapshot.sendApplyNotifications() }
    }

    /** Draws frames until the strip is gone and says how many it took. */
    private fun framesUntilGone(): Int {
        var frames = 0
        while (stripShown() && frames < 60) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            frames++
        }
        return frames
    }

    private fun bar() = rule.onNodeWithTag(MARKUP_FAB_TAG).getUnclippedBoundsInRoot()

    @Test fun theStripFadesWithTheZoomAndTheBarStaysWhereItIs() {
        show(motion = true)
        val barAtFit = bar()
        val cellAtFit = rule.onNode(cell()).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(48f, (cellAtFit.bottom - cellAtFit.top).value, 0.5f)
        assertTrue("strip $cellAtFit over the bar $barAtFit", cellAtFit.bottom + 8.dp <= barAtFit.top + 0.5.dp)

        rule.mainClock.autoAdvance = false
        toggleZoom()
        repeat(4) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
        assertTrue("still there four frames into the zoom", stripShown())
        assertEquals("in its place while it fades", cellAtFit, rule.onNode(cell()).getUnclippedBoundsInRoot())
        assertEquals(barAtFit, bar())
        val rest = framesUntilGone()
        assertTrue("gone once it has faded, was $rest more frames", rest in 1..MotionTokens.SMALL_MS / 16 + 4)
        assertEquals(barAtFit, bar())

        toggleZoom()
        rule.mainClock.advanceTimeBy(MotionTokens.SMALL_MS + 100L)
        assertEquals("back in the same place", cellAtFit, rule.onNode(cell()).assertIsDisplayed().getUnclippedBoundsInRoot())
        assertEquals(barAtFit, bar())
    }

    @Test fun withAnimationsOffTheStripGoesWithoutAFade() {
        show(motion = false)
        rule.mainClock.autoAdvance = false
        toggleZoom()
        val frames = framesUntilGone()
        assertTrue("no fade with animations off, was $frames frames", frames <= 3)
    }
}
