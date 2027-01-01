package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.CropCanvas
import com.example.scanpro.scanner.ui.shiftEdge
import com.example.scanpro.scanner.ui.sideHandleShown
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.ui.geometry.Size
import com.example.scanpro.core.ui.CropView
import com.example.scanpro.core.ui.at
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** S5: in straight crop mode the handle in the middle of an edge moves that whole edge; curve mode still bends it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class CropSideHandleTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val square = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.9f, 0.9f), NormalizedPoint(0.1f, 0.9f))

    /** Shows [CropCanvas] in a 300 dp box and drags from the middle of the top edge down to 30 % of the page. */
    private fun dragTopEdgeDown(curveMode: Boolean): CropQuad {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        var crop = square
        val description = ApplicationProvider.getApplicationContext<Application>().getString(R.string.a11y_page_preview)
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val state = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(crop) }
                Box(Modifier.size(300.dp)) {
                    CropCanvas(image = image, crop = state.value, curveMode = curveMode, enabled = true, accent = Color.Blue) {
                        state.value = it; crop = it
                    }
                }
            }
        }
        compose.onNodeWithContentDescription(description).performTouchInput {
            // Where the page stands on the canvas (F1014). One move, so the whole drag is one step.
            val place = CropView.place(square, Size(100f, 100f), Size(width.toFloat(), height.toFloat()), 18.dp.toPx(), 30.dp.toPx())
            down(place.at(NormalizedPoint(0.5f, 0.1f)))
            moveTo(place.at(NormalizedPoint(0.5f, 0.3f)))
            up()
        }
        compose.waitForIdle()
        return crop
    }

    @Test
    fun draggingTheTopSideHandleMovesBothTopCornersAndNotTheBottomEdge() {
        val after = dragTopEdgeDown(curveMode = false)
        assertEquals(0.3f, after.topLeft.y, 0.02f)
        assertEquals(0.3f, after.topRight.y, 0.02f)
        // Straight down, square to the edge: the corners keep their x.
        assertEquals(0.1f, after.topLeft.x, 0.002f)
        assertEquals(0.9f, after.topRight.x, 0.002f)
        assertEquals(square.bottomLeft, after.bottomLeft)
        assertEquals(square.bottomRight, after.bottomRight)
        assertNull("a straight-mode edge move does not bend the edge", after.topBow)
    }

    @Test
    fun inCurveModeTheSameHandleStillBendsTheEdge() {
        val after = dragTopEdgeDown(curveMode = true)
        assertEquals(square.topLeft, after.topLeft)
        assertEquals(square.topRight, after.topRight)
        assertEquals(square.bottomLeft, after.bottomLeft)
        assertEquals(square.bottomRight, after.bottomRight)
        assertTrue("the top edge is bent downwards", (after.topBow?.y ?: 0f) > 0.1f)
    }

    @Test
    fun aSlantedEdgeMovesSquareToItselfAndKeepsItsSlant() {
        val slanted = CropQuad(NormalizedPoint(0.2f, 0.1f), NormalizedPoint(0.8f, 0.3f), NormalizedPoint(0.8f, 0.9f), NormalizedPoint(0.2f, 0.9f))
        val moved = shiftEdge(slanted, 0, 0f, 50f, 1000f, 1000f).crop
        val before = slanted.topRight.y - slanted.topLeft.y
        assertEquals(before, moved.topRight.y - moved.topLeft.y, 1e-4f)
        // Moved along the normal (-0.2, 0.6) direction, so x shrinks a little as y grows.
        assertTrue(moved.topLeft.y > slanted.topLeft.y)
        assertTrue(moved.topLeft.x < slanted.topLeft.x)
        assertEquals(slanted.bottomLeft, moved.bottomLeft)
        assertEquals(slanted.bottomRight, moved.bottomRight)
    }

    @Test
    fun anEdgeStopsAtTheFrameWithoutBending() {
        val shift = shiftEdge(square, 0, 0f, -500f, 1000f, 1000f)
        assertTrue(shift.stopped)
        assertEquals(0f, shift.crop.topLeft.y, 1e-5f)
        assertEquals(0f, shift.crop.topRight.y, 1e-5f)
        assertEquals(0.1f, shift.crop.topLeft.x, 1e-5f)
        assertEquals(0.9f, shift.crop.topRight.x, 1e-5f)
    }

    @Test
    fun anEdgeDraggedThroughTheOppositeOneStopsBeforeTheOutlineFolds() {
        val shift = shiftEdge(square, 0, 0f, 2000f, 1000f, 1000f)
        assertTrue(shift.stopped)
        assertTrue(shift.crop.topLeft.y < square.bottomLeft.y)
    }

    @Test
    fun aShortEdgeHasNoSideHandle() {
        val small = CropQuad(NormalizedPoint(0.45f, 0.45f), NormalizedPoint(0.55f, 0.45f), NormalizedPoint(0.55f, 0.55f), NormalizedPoint(0.45f, 0.55f))
        // A 100 px edge against a 288 px minimum (96 dp at 3x).
        assertFalse(sideHandleShown(small, 0, 1000f, 1000f, 288f))
        assertTrue(sideHandleShown(square, 0, 1000f, 1000f, 288f))
    }
}
