package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.annotatePanAfterZoom
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import androidx.compose.ui.geometry.Offset
import com.example.scanpro.imaging.SignPlacement
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** B09 (Sign keeps a stamp whole on its page) and B10 (Annotate zooms about the fingers): pure maths. */
class EditorFitAndZoomTest {
    private fun stamp(x: Float, y: Float, width: Float) = SignPlacement(0, File("s.png"), x, y, width)

    @Test fun aStampDraggedToTheEdgeStaysWholeOnThePage() {
        // A signature twice as wide as tall, 40% of an A4 page wide, dragged right off the corner.
        val fitted = SignPdfViewModel.fitStamp(stamp(1f, 1f, 0.4f), stampAspect = 0.5f, pageAspect = 842f / 595f)
        val halfH = 0.4f * 0.5f / (842f / 595f) / 2f
        assertEquals(0.8f, fitted.centerX, 1e-4f)
        assertEquals(1f - halfH, fitted.centerY, 1e-4f)
    }

    @Test fun aTallStampIsNeverTallerThanALandscapePage() {
        val fitted = SignPdfViewModel.fitStamp(stamp(0.5f, 0.5f, 0.9f), stampAspect = 1f, pageAspect = 595f / 842f)
        val heightShare = fitted.widthFraction * 1f / (595f / 842f)
        assertTrue("height share $heightShare", heightShare <= 1.0001f)
        assertEquals(0.5f, fitted.centerY, 1e-4f)
    }

    @Test fun annotateZoomKeepsThePageUnderTheFingers() {
        val areaW = 1080f; val areaH = 1800f; val fitW = 1080f; val fitH = 1527f
        val centroid = Offset(900f, 1500f)
        // At zoom 1 with no pan the page sits centred; the point under the fingers, normalised:
        val origin = Offset((areaW - fitW) / 2f, (areaH - fitH) / 2f)
        val under = Offset((centroid.x - origin.x) / fitW, (centroid.y - origin.y) / fitH)
        val zoom = 2.5f
        val pan = annotatePanAfterZoom(centroid, under, zoom, areaW, areaH, fitW, fitH)
        val newOrigin = Offset((areaW - fitW * zoom) / 2f + pan.x, (areaH - fitH * zoom) / 2f + pan.y)
        assertEquals(under.x, (centroid.x - newOrigin.x) / (fitW * zoom), 1e-4f)
        assertEquals(under.y, (centroid.y - newOrigin.y) / (fitH * zoom), 1e-4f)
    }
}
