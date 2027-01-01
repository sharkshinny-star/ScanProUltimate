package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.center
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.dragTarget
import com.example.scanpro.model.ScanPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4-b: the page strip in the full-screen page preview (S5) and the document's page strip (S6) on a 360 x 640 dp phone
 * at 100 % and 200 % text in English and Tamil; a tap jumps to the page; a long press and drag reorders; the pan is
 * clamped. (The move itself, its single undo step and its redo are covered in `DocumentRepositoryTest`.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PageStripsTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun pages(n: Int): List<ScanPage> {
        val image = folder.newFile("p.jpg").also { f ->
            val b = Bitmap.createBitmap(100, 140, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(Color.WHITE) }
            f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
        return (0 until n).map { ScanPage("p$it", "d1", it, image.path, image.path, ocrText = "") }
    }

    private fun label(n: Int, of: Int) = app.getString(com.example.scanpro.R.string.viewer_page_of, n, of)

    private fun dp(px: Float) = px / rule.density.density

    private fun checkPreview(fontScale: Float) {
        val list = pages(4)
        var index by mutableIntStateOf(0)
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme {
                    PagePreviewDialog(pages = list, index = index, onDismiss = {}, onCrop = {}, onPage = { index = it })
                }
            }
        }
        rule.waitForIdle()
        val strip = rule.onNodeWithTag(PAGE_PREVIEW_STRIP_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("strip inside the width: $strip", strip.left >= -0.5f && dp(strip.right) <= 360.5f)
        assertEquals("strip is one fixed 48 dp row plus its padding", 60f, dp(strip.height), 0.6f)
        assertTrue("strip on the screen", dp(strip.bottom) <= 640.5f)
        rule.onNodeWithContentDescription(label(1, 4)).assertIsSelected()
        // A tap on the strip jumps there, and the pager follows.
        rule.onNodeWithContentDescription(label(3, 4)).performTouchInput { down(center); up() }
        rule.waitForIdle()
        assertEquals(2, index)
        rule.onNodeWithContentDescription(label(3, 4)).assertIsSelected()
    }

    @Test fun previewStripAtNormalText() = checkPreview(1f)
    @Test fun previewStripAtDoubleText() = checkPreview(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun previewStripInTamil() = checkPreview(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun previewStripInTamilAtDoubleText() = checkPreview(2f)

    @Test fun draggingAThumbnailTwoPlacesAsksForAMoveOfTwo() {
        val list = pages(4)
        val moves = mutableListOf<Pair<String, Int>>()
        rule.setContent {
            ScanProTheme { PageStrip(list, 0, true, onSelect = {}, onOptions = {}, onMove = { p, d -> moves += p.id to d }) }
        }
        rule.onAllNodesWithTag(DOC_PAGE_CELL_TAG)[0].performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(Offset(100f, 0f))
            moveBy(Offset(300f, 0f))
            up()
        }
        rule.waitForIdle()
        assertEquals(listOf("p0" to 2), moves)
    }

    @Test fun aLongPressWithoutMovingStillOpensThePageOptions() {
        val list = pages(3)
        val opened = mutableListOf<String>()
        rule.setContent {
            ScanProTheme { PageStrip(list, 0, true, onSelect = {}, onOptions = { opened += it.id }, onMove = { _, _ -> }) }
        }
        rule.onAllNodesWithTag(DOC_PAGE_CELL_TAG)[1].performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(800)
        rule.onAllNodesWithTag(DOC_PAGE_CELL_TAG)[1].performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf("p1"), opened)
    }

    @Test fun dragTargetIsRoundedAndKeptInsideTheStrip() {
        assertEquals(3, dragTarget(1, 2.4f * 48f, 48f, 6))
        assertEquals(0, dragTarget(1, -500f, 48f, 6))
        assertEquals(5, dragTarget(4, 500f, 48f, 6))
        assertEquals(2, dragTarget(2, 10f, 48f, 6))
    }

    @Test fun thePanKeepsThePageOverlappingTheViewport() {
        val viewport = Size(328f, 500f)
        val scale = 2.5f
        for (pan in listOf(Offset(9999f, 9999f), Offset(-9999f, -9999f), Offset(40f, -30f))) {
            val c = clampPan(pan, scale, viewport)
            // The zoomed page, centred in the viewport and shifted by the pan, must still intersect it.
            val left = viewport.width / 2f - viewport.width * scale / 2f + c.x
            val right = left + viewport.width * scale
            val top = viewport.height / 2f - viewport.height * scale / 2f + c.y
            val bottom = top + viewport.height * scale
            assertTrue(left <= viewport.width && right >= 0f && top <= viewport.height && bottom >= 0f)
            assertTrue(left <= 0f && right >= viewport.width && top <= 0f && bottom >= viewport.height)
        }
        assertEquals(Offset.Zero, clampPan(Offset(50f, 50f), 1f, viewport))
    }
}
