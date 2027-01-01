package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.CropCanvas
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D01: a crop corner is never dragged to where the outline crosses itself, folds inward or gets too small to cut out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class CropCornerGuardTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private fun p(x: Double, y: Double) = QuadGeometry.P(x, y)
    private val square = listOf(p(0.1, 0.1), p(0.9, 0.1), p(0.9, 0.9), p(0.1, 0.9))

    @Test
    fun aMoveThatKeepsTheQuadConvexIsAllowed() {
        assertEquals(p(0.2, 0.15), QuadGeometry.cornerKeepingConvex(square, 0, p(0.2, 0.15)))
    }

    @Test
    fun aCornerDraggedPastTheNeighbouringCornerStaysAtItsLastValidPlace() {
        // Top-left to the right of top-right: the top and bottom sides would cross.
        assertEquals(square[0], QuadGeometry.cornerKeepingConvex(square, 0, p(0.95, 0.1)))
    }

    @Test
    fun aCornerDraggedPastTheDiagonalDoesNotFoldTheOutlineInward() {
        // Bottom-right to the middle of the top-left half: a concave arrow.
        val moved = QuadGeometry.cornerKeepingConvex(square, 2, p(0.3, 0.3))
        assertTrue("the corner must not reach (0.3, 0.3)", moved != p(0.3, 0.3))
        val after = square.toMutableList().also { it[2] = moved }
        assertTrue(QuadGeometry.isConvex(after))
    }

    @Test
    fun aMoveBlockedOnOneAxisSlidesAlongTheOther() {
        // Past the left side's line on x, but free to go down on y.
        val moved = QuadGeometry.cornerKeepingConvex(square, 0, p(0.95, 0.3))
        assertEquals(0.1, moved.x, 1e-9)
        assertEquals(0.3, moved.y, 1e-9)
    }

    @Test
    fun anOutlineTooSmallToCutOutIsRefused() {
        val tiny = listOf(p(0.40, 0.40), p(0.60, 0.40), p(0.60, 0.60), p(0.40, 0.60))
        // Shrinking the top-left corner to leave 0.2 x 0.01 = 0.2 % of the picture.
        val moved = QuadGeometry.cornerKeepingConvex(tiny, 0, p(0.40, 0.595))
        assertTrue(QuadGeometry.normalisedArea(tiny.toMutableList().also { it[0] = moved }) >= QuadGeometry.MIN_OUTLINE_AREA)
    }

    @Test
    fun anEdgeDraggedPastTheOppositeEdgeStopsBeforeTheOutlineFolds() {
        val before = square
        // Top edge (corners 0 and 1) moved down to y = 0.95, below the bottom edge at 0.9.
        val after = listOf(p(0.1, 0.95), p(0.9, 0.95), square[2], square[3])
        val limited = QuadGeometry.limitMoveKeepingConvex(before, after)
        assertTrue(QuadGeometry.isConvex(limited))
        assertTrue("it moved as far as it could: ${limited[0]}", limited[0].y > 0.1 && limited[0].y < 0.9)
        assertEquals(after.size, limited.size)
    }

    @Test
    fun aMoveThatStaysValidIsLeftExactlyAsAsked() {
        val after = listOf(p(0.2, 0.2), p(0.8, 0.2), square[2], square[3])
        assertEquals(after, QuadGeometry.limitMoveKeepingConvex(square, after))
    }

    @Test
    fun anOutlineThatIsAlreadyBrokenCanBeRepaired() {
        val bowTie = listOf(p(0.9, 0.1), p(0.1, 0.1), p(0.9, 0.9), p(0.1, 0.9))
        assertEquals(p(0.5, 0.5), QuadGeometry.cornerKeepingConvex(bowTie, 0, p(0.5, 0.5)))
    }

    @Test
    fun dragOnTheRealCropCanvasNeverProducesACrossingOutline() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val quads = mutableListOf<CropQuad>()
        var crop = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.9f, 0.9f), NormalizedPoint(0.1f, 0.9f))
        val description = ApplicationProvider.getApplicationContext<Application>().getString(R.string.a11y_page_preview)
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val state = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(crop) }
                Box(Modifier.size(300.dp)) {
                    CropCanvas(image = image, crop = state.value, curveMode = false, enabled = true, accent = Color.Blue) {
                        state.value = it; quads += it; crop = it
                    }
                }
            }
        }
        compose.onNodeWithContentDescription(description).performTouchInput {
            // The canvas has an 18 dp gutter; the page area is square in this frame. Grab the top-left corner and drag it
            // right across the top-right corner, then down below the bottom edge.
            val inset = 18.dp.toPx()
            val side = width - 2 * inset
            val start = Offset(inset + 0.1f * side, inset + 0.1f * side)
            down(start)
            moveTo(Offset(inset + 0.5f * side, inset + 0.1f * side))
            moveTo(Offset(inset + 0.97f * side, inset + 0.1f * side))
            moveTo(Offset(inset + 0.97f * side, inset + 0.95f * side))
        }
        // The outline follows the finger on the canvas alone; the screen, and what it works out from the outline, hears once.
        assertEquals("nothing is told while the finger is down", 0, quads.size)
        compose.onNodeWithContentDescription(description).performTouchInput { up() }
        assertEquals("the drag is one change", 1, quads.size)
        quads.forEach { q ->
            val corners = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).map { QuadGeometry.P(it.x.toDouble(), it.y.toDouble()) }
            assertTrue("the outline is convex: $corners", QuadGeometry.isConvex(corners))
            assertFalse(QuadGeometry.normalisedArea(corners) < QuadGeometry.MIN_OUTLINE_AREA)
        }
    }
}
