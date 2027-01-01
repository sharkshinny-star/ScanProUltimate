package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfToolResult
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
 * R2-c: the result card's larger thumbnail (H13) and the inline preview that opens the shared large preview (T2), with
 * each page showing its own result rather than the original (T3).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ResultPreviewR2Test {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun pdfResult(): PdfToolResult {
        val f = File(context.cacheDir, "r2_result.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        return PdfToolResult(outputFile = f, pageCount = 3, originalSizeBytes = 0, outputSizeBytes = f.length(), message = "")
    }

    private fun checkCard(fontScale: Float) {
        var opened = 0
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                MaterialTheme { ResultDialog(pdfResult(), onDismiss = {}, onView = { opened++ }, onSaveAs = {}) }
            }
        }
        rule.waitForIdle()
        val thumb = rule.onNodeWithContentDescription("r2_result.pdf")
        val b = thumb.fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("thumbnail ${b.height / d} dp tall, wanted about 2x the old 156 dp", b.height / d >= 250f)
        assertTrue("thumbnail runs outside 360 dp: ${b.left / d}..${b.right / d}", b.left >= 0f && b.right / d <= 360.5f)
        thumb.performClick()
        assertEquals("a tap on the thumbnail opens the file", 1, opened)
        rule.onNodeWithText("r2_result", substring = true).assertExists()
    }

    @Test fun resultCardThumbnailIsLargeAndOpensTheFile() = checkCard(1f)

    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun resultCardThumbnailFitsAtTwoTimesText() = checkCard(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun resultCardThumbnailFitsInTamil() = checkCard(1f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun resultCardThumbnailFitsInTamilAtTwoTimesText() = checkCard(2f)

    @Test fun tappingTheInlinePreviewOpensTheSharedPreviewScreen() {
        val page = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
        val facts = PdfFacts(pageCount = 1, sizeBytes = 10, firstPage = page, pageWidthPt = 595, pageHeightPt = 842)
        rule.setContent { MaterialTheme { PdfResultPreview(facts, resultFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })) } }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.img_tool_result)).performClick()
        rule.waitForIdle()
        // The large preview's own header, and its Result / Original switch for a tool that has both.
        rule.onNodeWithText(context.getString(R.string.orgp_view_preview), substring = true).assertExists()
        assertEquals("inline switch plus the large one", 2, rule.onAllNodesWithText(context.getString(R.string.img_tool_original)).fetchSemanticsNodes().size)
    }

    @Test fun theInlinePreviewIsAboutFortyFivePercentOfTheScreenHeight() {
        val page = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        val facts = PdfFacts(1, 10, page, 595, 842)
        rule.setContent { MaterialTheme { PdfResultPreview(facts) } }
        rule.waitForIdle()
        val h = rule.onNodeWithContentDescription(context.getString(R.string.img_tool_original)).fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("preview is $h dp tall on a 640 dp screen", h in 250f..300f)
    }

    @Test fun aLaterPageGetsItsOwnResultNotTheOriginal() {
        val source = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(255, 0, 0)) }
        val grey = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        val density = Density(1f)
        val greyPage = composeResultBitmap(source, grey, null, density)
        val px = greyPage.getPixel(5, 5)
        assertTrue("greyscale page 2 stays red: $px", AndroidColor.red(px) == AndroidColor.green(px) && AndroidColor.green(px) == AndroidColor.blue(px))
        // An overlay that knows the page: the header goes on page index 1 as it does on page 0.
        val overlay: DrawScope.(Rect, Int) -> Unit = { page, index -> if (index == 1) drawRect(Color.Blue, page.topLeft, page.size) }
        val marked = composeResultBitmap(source, null, { page -> overlay(page, 1) }, density)
        assertEquals(AndroidColor.BLUE, marked.getPixel(5, 5))
        assertEquals("the original is returned untouched when nothing is applied", source, composeResultBitmap(source, null, null, density))
    }

    /** Make room: a later page is redrawn from its own bitmap (smaller, on white), not only page 1. */
    @Test fun aLaterPageIsRedrawnFromItsOwnBitmapByAMakeRoomOverlay() {
        val source = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.RED) }
        val room: DrawScope.(Rect, Int, Bitmap) -> Unit = { page, _, bitmap ->
            drawRect(Color.White, page.topLeft, page.size)
            drawIntoCanvas { it.nativeCanvas.drawBitmap(bitmap, null, android.graphics.RectF(25f, 25f, 75f, 75f), null) }
        }
        val shown = composeResultBitmap(source, null, { page -> room(page, 2, source) }, Density(1f))
        assertEquals("margin is white", AndroidColor.WHITE, shown.getPixel(5, 5))
        assertEquals("content shrunk into the middle", AndroidColor.RED, shown.getPixel(50, 50))
    }

    private fun checkMakeRoomPreview(fontScale: Float) {
        val page = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
        val facts = PdfFacts(pageCount = 1, sizeBytes = 10, firstPage = page, pageWidthPt = 595, pageHeightPt = 842)
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                MaterialTheme { PdfResultPreview(facts, resultOnPage = { p, _, _ -> drawRect(Color.Blue, p.topLeft, p.size) }) }
            }
        }
        rule.waitForIdle()
        val b = rule.onNodeWithContentDescription(context.getString(R.string.img_tool_result)).fetchSemanticsNode().boundsInRoot
        assertTrue("preview inside 360 dp: ${b.left}..${b.right}", b.left >= 0f && b.right / rule.density.density <= 360.5f)
        rule.onNodeWithText(context.getString(R.string.img_tool_original)).assertExists()
    }

    @Test fun makeRoomPreviewFitsAtNormalText() = checkMakeRoomPreview(1f)

    @Test fun makeRoomPreviewFitsAtTwoTimesText() = checkMakeRoomPreview(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun makeRoomPreviewFitsInTamilAtTwoTimesText() = checkMakeRoomPreview(2f)
}
