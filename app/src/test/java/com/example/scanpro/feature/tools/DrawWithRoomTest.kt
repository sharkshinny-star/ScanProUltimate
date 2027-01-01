package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.scanpro.feature.tools.edit.drawWithRoom
import com.example.scanpro.imaging.RoomPlan
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F891: the pictures on the Page numbers and Header and footer pages show the page as it will be once room was made. Page
 * numbers drew the number over the page as it was, so the text it was said to clear still looked printed over.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class DrawWithRoomTest {
    private val page = Rect(10f, 20f, 110f, 220f)

    /** A blue page of 100 × 200 points drawn at 10,20 on red, one pixel to the point. */
    private fun drawn(plan: RoomPlan): Pair<Bitmap, Rect> {
        val out = Bitmap.createBitmap(120, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val picture = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        var paper = Rect.Zero
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(android.graphics.Canvas(out)), Size(120f, 240f)) {
            paper = drawWithRoom(page, picture, 100f, 200f, plan)
        }
        return out to paper
    }

    @Test fun nothingIsDrawnWhenNoRoomIsNeeded() {
        val (out, paper) = drawn(RoomPlan())
        assertEquals(page, paper)
        assertEquals(Color.RED, out.getPixel(60, 120))
    }

    @Test fun aSmallerPageLeavesWhitePaperAroundIt() {
        val (out, paper) = drawn(RoomPlan(scale = 0.9f))
        assertEquals("the paper keeps its size", page, paper)
        assertEquals(Color.WHITE, out.getPixel(60, 25))
        assertEquals(Color.WHITE, out.getPixel(60, 215))
        assertEquals(Color.WHITE, out.getPixel(12, 120))
        assertEquals(Color.BLUE, out.getPixel(60, 35))
        assertEquals(Color.BLUE, out.getPixel(60, 205))
        assertEquals(Color.RED, out.getPixel(60, 10))
    }

    @Test fun aStripAtTheFootMakesTheWholePageSmallerInItsFrame() {
        val (out, paper) = drawn(RoomPlan(extendBottomPt = 50f))
        // 250 points in 200 pixels: 0.8 pixels to the point, so 80 wide in the middle, and a strip of 40 at the foot.
        assertEquals(Rect(20f, 20f, 100f, 220f), paper)
        assertEquals(Color.BLUE, out.getPixel(60, 22))
        assertEquals(Color.BLUE, out.getPixel(60, 176))
        assertEquals(Color.WHITE, out.getPixel(60, 185))
        assertEquals(Color.WHITE, out.getPixel(60, 215))
    }

    @Test fun aStripAtTheTopPushesThePageDown() {
        val (out, _) = drawn(RoomPlan(extendTopPt = 50f))
        assertEquals(Color.WHITE, out.getPixel(60, 25))
        assertEquals(Color.WHITE, out.getPixel(60, 55))
        assertEquals(Color.BLUE, out.getPixel(60, 65))
        assertEquals(Color.BLUE, out.getPixel(60, 215))
    }
}
