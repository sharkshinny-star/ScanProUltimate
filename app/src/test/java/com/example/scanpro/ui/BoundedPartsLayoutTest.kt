package com.example.scanpro.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.HintSteps
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.PageThumbStrip
import com.example.scanpro.feature.document.SIGNATURE_HANDLE_TAG
import com.example.scanpro.feature.document.SignaturePlacementDialog
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.PickFile
import com.example.scanpro.feature.tools.ProcessingOverlay
import com.example.scanpro.feature.tools.ToolPickSheetContent
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.image.StraightenPagesEditor
import com.example.scanpro.feature.tools.pages.INSERT_RIBBON_TAG
import com.example.scanpro.feature.tools.pages.InsertRibbon
import com.example.scanpro.feature.tools.pages.joinLabelLeft
import com.example.scanpro.feature.viewer.ViewerShareSheet
import com.example.scanpro.imaging.SyntheticPages
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F938 and F943 to F947: small parts of fixed size, on the screens that hold them, at 360 x 640 dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class BoundedPartsLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { ScanProTheme { content() } }
        rule.waitForIdle()
    }

    private fun assertWhole(node: SemanticsNodeInteraction, what: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val text = layouts.single()
        val last = text.lineCount - 1
        val line = text.getLineBottom(last) - text.getLineTop(0)
        val wide = (0..last).maxOf { text.getLineRight(it) - text.getLineLeft(it) }
        assertTrue("$what is cut: a line of $wide by $line in ${text.size}", line <= text.size.height + 1f && wide <= text.size.width + 1f)
    }

    private fun assertInWidth(node: SemanticsNodeInteraction, what: String) {
        val b = node.getUnclippedBoundsInRoot()
        assertTrue("$what $b inside the width", b.left >= (-0.5).dp && b.right <= 360.5.dp)
    }

    @Test fun theProgressFigureIsWholeAndTheScrimIsLaidOnce() {
        show {
            Box(Modifier.fillMaxSize().testTag("behind").background(Color.White)) {
                ProcessingOverlay(current = 2, total = 11, title = "Merging", subtitle = null, onCancel = {})
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val figure = rule.onNodeWithText(context.getString(R.string.tools_progress_percent, 18))
        assertWhole(figure, "18%")
        assertInWidth(figure, "18%")
        val corner = rule.onNodeWithTag("behind").captureToImage().asAndroidBitmap().getPixel(6, 6)
        // White behind 60 % black.
        assertEquals("the scrim's grey", 102f, android.graphics.Color.red(corner).toFloat(), 4f)
    }

    @Test fun theOrderNumberOfAPickedFileIsWhole() {
        val files = List(12) { i -> PickFile(Uri.fromFile(File("/nonexistent/$i.pdf")), "$i.pdf", 1_000L * i, 2048L, null) }
        show { ToolPickSheetContent(files, true, 12, {}, {}, {}, {}, orderMatters = true) }
        rule.onAllNodesWithTag("tool-pick-row").onFirst().performClick()
        assertWhole(rule.onNodeWithTag("tool-pick-order", useUnmergedTree = true), "the order number")
    }

    @Test fun theStepNumbersAreWhole() {
        show { HintSteps(listOf("One", "Two"), entered = true) }
        for (number in listOf("1", "2")) assertWhole(rule.onNodeWithText(number, useUnmergedTree = true), "step $number")
    }

    @Test fun thePageNumbersOfTheShareSheetAreWhole() {
        show { ViewerShareSheet(fileName = "a.pdf", sizeBytes = 1_000_000L, pageCount = 12, smallerBytes = null, busy = false, thumbnail = { null }, onShare = {}, onDismiss = {}) }
        rule.onNodeWithText(context.getString(R.string.share_mode_pages)).performScrollTo().performClick()
        rule.waitForIdle()
        assertWhole(rule.onNodeWithText("2", useUnmergedTree = true), "page 2")
    }

    @Test fun theTickOfAChosenThumbnailIsWhole() {
        show { PageThumbStrip(pageCount = 4, currentPage = 0, onJump = {}, cacheKey = 1, thumbnail = { null }, selected = setOf(1)) }
        assertWhole(rule.onNodeWithText("\u2713", useUnmergedTree = true), "the tick")
    }

    @Test fun theSignaturesHandleIsAFullTouchTarget() {
        val file = File(context.cacheDir, "handle_page.jpg")
        file.outputStream().use { Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        show { SignaturePlacementDialog({ file }, { Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888) }, {}, {}) }
        rule.waitUntil(20_000) { rule.onAllNodesWithTag(SIGNATURE_HANDLE_TAG).fetchSemanticsNodes().isNotEmpty() }
        val b = rule.onNodeWithTag(SIGNATURE_HANDLE_TAG).getUnclippedBoundsInRoot()
        assertTrue("$b is 48 dp each way", b.width >= 47.6.dp && b.height >= 47.6.dp && b.width <= 48.5.dp)
        assertInWidth(rule.onNodeWithTag(SIGNATURE_HANDLE_TAG), "the handle")
    }

    @Test fun aPdfWhoseFirstPageCannotBeDrawnSaysSoInALineNotAnEmptyPanel() {
        show { Box(Modifier.fillMaxWidth().testTag("panel")) { PdfResultPreview(PdfFacts(3, 1_000L, null, 595, 842)) } }
        val words = rule.onNodeWithText(context.getString(R.string.orgp_page_not_shown))
        assertWhole(words, "the message")
        assertInWidth(words, "the message")
        val panel = rule.onNodeWithTag("panel").getUnclippedBoundsInRoot()
        assertTrue("the panel is ${panel.height}", panel.height in 48.dp..140.dp)
    }

    @Test fun straightensLargeViewSaysWhenThePageCannotBeDrawn() {
        val straight = SyntheticPages.textPage()
        // The rows measure and draw at other sizes; only the large view asks for 600.
        val images = AnnotatePageImages { _, width -> if (width == 600) null else straight.rotated(3.0).bitmap() }
        show { StraightenPagesEditor(Uri.parse("file:///x.pdf"), {}, {}, images = images, textPages = { listOf(false, false) }) }
        rule.waitUntil(60_000) { rule.onAllNodesWithTag("straighten_row_1").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("straighten_row_1").performClick()
        val text = context.getString(R.string.orgp_page_not_shown)
        rule.waitUntil(20_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().size == 2 }
        for (i in 0..1) {
            assertWhole(rule.onAllNodesWithText(text)[i], "message $i")
            assertInWidth(rule.onAllNodesWithText(text)[i], "message $i")
        }
    }

    @Test fun theInsertStripHasRoomForItsNumbers() {
        show { InsertRibbon(kept = 40, inserted = 3, after = 20) }
        val strip = rule.onNodeWithTag(INSERT_RIBBON_TAG)
        assertInWidth(strip, "the strip")
        // The bar, a gap, and a line of 11 sp text that grows with the font size.
        val line = 11 * context.resources.configuration.fontScale
        val height = strip.getUnclippedBoundsInRoot().height
        assertTrue("$height holds the bar and a line", height >= (27 + 2 + line * 1.15f).dp && height <= (27 + 2 + line * 1.8f).dp)
    }

    @Test fun theJoinsNumberIsLeftOutWhenItWouldTouchAnother() {
        assertEquals(140f, joinLabelLeft(150f, own = 20, first = 8, last = 20, width = 300f, gap = 4f)!!, 0f)
        assertNull("over the first", joinLabelLeft(15f, own = 20, first = 8, last = 20, width = 300f, gap = 4f))
        assertNull("over the last", joinLabelLeft(275f, own = 20, first = 8, last = 20, width = 300f, gap = 4f))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2f)
class BoundedPartsLargeTextTest : BoundedPartsLayoutTest()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class BoundedPartsTamilTest : BoundedPartsLayoutTest()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f)
class BoundedPartsTamilLargeTextTest : BoundedPartsLayoutTest()
