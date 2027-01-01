package com.example.scanpro.core.ui

import androidx.compose.ui.geometry.Size
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F1014: the crop screen shows the outlined page as large as fits, not the whole photo with empty space round it. */
class CropViewTest {
    private val photo = Size(3000f, 4000f)
    private val canvas = Size(1000f, 1500f)
    private fun quad(l: Float, t: Float, r: Float, b: Float) =
        CropQuad(NormalizedPoint(l, t), NormalizedPoint(r, t), NormalizedPoint(r, b), NormalizedPoint(l, b))

    @Test fun theOutlinedPageFillsTheView() {
        val crop = quad(0.25f, 0.3f, 0.75f, 0.8f)
        val place = CropView.place(crop, photo, canvas, 50f, 90f)
        assertEquals(1000f - 180f, place.at(crop.topRight).x - place.at(crop.topLeft).x, 1f)
        for (corner in listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft)) {
            val at = place.at(corner)
            assertTrue("$at is in view with room round it", at.x in 89f..911f && at.y in 89f..1411f)
        }
        assertEquals("not stretched", 3f / 4f, place.width / place.height, 0.001f)
    }

    @Test fun aWholePhotoStaysWhole() {
        val place = CropView.place(quad(0f, 0f, 1f, 1f), photo, canvas, 50f, 90f)
        assertEquals(50f, place.left, 0.5f)
        assertEquals(950f, place.right, 0.5f)
        assertTrue(place.top >= 50f && place.bottom <= 1450f)
    }

    @Test fun aTinyOutlineIsNotBlownUpWithoutEnd() {
        val place = CropView.place(quad(0.5f, 0.5f, 0.52f, 0.52f), photo, canvas, 50f, 90f)
        assertEquals(900f * CropView.MAX_ZOOM, place.width, 1f)
    }

    @Test fun aPageAtThePhotosEdgeLeavesNoGapThere() {
        val place = CropView.place(quad(0f, 0f, 0.5f, 0.5f), photo, canvas, 50f, 90f)
        assertTrue(place.left <= 50.5f && place.top <= 50.5f)
    }
}
