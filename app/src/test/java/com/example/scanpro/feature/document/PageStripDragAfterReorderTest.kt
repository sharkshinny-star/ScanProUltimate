package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.center
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanPage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A page moved once by dragging can be dragged again from its new place: the drag reads the order after the move, not
 * the order from when its gesture started (a move keeps the same ids and the same number of pages).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PageStripDragAfterReorderTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private fun pages(n: Int): List<ScanPage> {
        val image = folder.newFile("p.jpg").also { f ->
            val b = Bitmap.createBitmap(100, 140, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(Color.WHITE) }
            f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
        return (0 until n).map { ScanPage("p$it", "d1", it, image.path, image.path, ocrText = "") }
    }

    /** Long-presses cell [cell] and drags it [steps] cells (64 dp each) along the strip. */
    private fun drag(cell: Int, steps: Int) {
        val px = steps * 64f * rule.density.density
        rule.onAllNodesWithTag(DOC_PAGE_CELL_TAG)[cell].performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(Offset(px / 2f, 0f))
            moveBy(Offset(px / 2f, 0f))
            up()
        }
        rule.waitForIdle()
    }

    @Test fun aPageMovedOnceCanBeDraggedBack() {
        val (a, b, c, d, e) = pages(5)
        var list by mutableStateOf(listOf(a, b, c, d, e))
        val moves = mutableListOf<Pair<String, Int>>()
        rule.setContent {
            ScanProTheme { PageStrip(list, 0, true, onSelect = {}, onOptions = {}, onMove = { p, delta -> moves += p.id to delta }) }
        }
        drag(cell = 0, steps = 3)
        assertEquals(listOf("p0" to 3), moves)

        list = listOf(b, c, d, a, e)
        rule.waitForIdle()
        drag(cell = 3, steps = -3)
        assertEquals(listOf("p0" to 3, "p0" to -3), moves)
    }
}
