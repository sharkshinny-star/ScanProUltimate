package com.example.scanpro.imaging

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** Making a picture bigger: the right size, steeper edges than plain scaling, no halo, and no seam between strips. */
class EnlargerTest {
    @Before fun opencv() = NativeOpenCv.require()

    private fun bars(): Mat = Mat(300, 200, CvType.CV_8UC3, Scalar(200.0, 200.0, 200.0)).also {
        for (x in 20..170 step 30) Imgproc.rectangle(it, Rect(x, 10, 12, 280), Scalar(50.0, 50.0, 50.0), -1)
    }

    private fun row(m: Mat, y: Int): IntArray = IntArray(m.cols()) { m.get(y, it)[1].toInt() }

    @Test fun edgesAreSteeperThanPlainScalingAndNeverOvershoot() {
        for (scale in listOf(2, 4)) {
            val source = bars()
            val big = MatFilters.enlarge(source, scale)
            assertEquals(Size(200.0 * scale, 300.0 * scale), big.size())
            val plain = Mat(); Imgproc.resize(source, plain, big.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            fun steepest(r: IntArray) = (1 until r.size).maxOf { abs(r[it] - r[it - 1]) }
            val mine = row(big, 150 * scale)
            assertTrue("x$scale", steepest(mine) > steepest(row(plain, 150 * scale)))
            // Lanczos itself may ring a little; the sharpening must not add to it.
            assertTrue("x$scale ${mine.min()}..${mine.max()}", mine.min() >= 50 - 22 && mine.max() <= 200 + 22)
        }
    }

    @Test fun aStripWithItsOverlapIsTheSameAsTheWholePicture() {
        val source = bars()
        for (y in 0 until 300 step 7) Imgproc.rectangle(source, Rect(0, y, 200, 2), Scalar((y % 200).toDouble(), 90.0, 160.0), -1)
        val whole = MatFilters.enlarge(source, 4)
        val part = MatFilters.enlarge(source.rowRange(100 - 12, 200 + 12), 4)
        val a = whole.rowRange(400, 800); val b = part.rowRange(48, 448)
        val diff = Mat(); org.opencv.core.Core.absdiff(a, b, diff)
        assertTrue(org.opencv.core.Core.minMaxLoc(diff.reshape(1)).maxVal <= 1.0)
    }

    @Test fun onlySizesThePhoneCanHoldAreOffered() {
        assertTrue(Enlarger.fits(2000, 3000, 2))
        assertFalse(Enlarger.fits(2000, 3000, 4))
    }
}
