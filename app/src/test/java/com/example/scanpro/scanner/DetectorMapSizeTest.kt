package com.example.scanpro.scanner

import com.example.scanpro.imaging.NativeOpenCv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar

/** R102: a captured photo's colour maps are made from a copy at the detector's analysis size, not the full photo. */
class DetectorMapSizeTest {
    @Before fun opencv() = NativeOpenCv.require()

    @Test
    fun aLargePhotoIsShrunkToTheAnalysisSizeKeepingItsShape() {
        val photo = Mat(3000, 4000, CvType.CV_8UC4, Scalar(120.0, 100.0, 80.0, 255.0))
        val small = DocumentEdgeDetector.downscaledForMaps(photo)!!
        assertEquals(900, small.cols())
        assertEquals(675, small.rows())
        // The maps made from the copy are that size too, so a 12 MP capture no longer builds 12 MP float planes.
        val chroma = DocumentEdgeDetector.chromaMap(small)
        assertEquals(900, chroma.cols())
        assertEquals(675, chroma.rows())
        photo.release(); small.release(); chroma.release()
    }

    @Test
    fun aPhotoAtOrBelowTheAnalysisSizeIsLeftAlone() {
        val photo = Mat(900, 600, CvType.CV_8UC4, Scalar(0.0))
        assertNull(DocumentEdgeDetector.downscaledForMaps(photo))
        photo.release()
    }
}
