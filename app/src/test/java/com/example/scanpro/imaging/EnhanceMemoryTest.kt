package com.example.scanpro.imaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * T55-01: the low-light smoothing used to keep a blurred copy and three 16-bit copies of the whole page alive together,
 * about 400 MB above a 4600 × 3450 page. It now works in strips; these check that the result did not change and that
 * the native memory peak stays small.
 */
class EnhanceMemoryTest {
    @Before fun opencv() = NativeOpenCv.require()

    /** A dim, noisy page: paper at [paper], lines of dark text, Gaussian noise of [sigma]. */
    private fun noisyPage(width: Int, height: Int, paper: Double = 110.0, sigma: Double = 9.0): Mat {
        val page = Mat(height, width, CvType.CV_8UC3, Scalar(paper, paper, paper))
        var y = height / 12
        while (y < height * 11 / 12) {
            var x = width / 12
            while (x < width * 11 / 12) {
                Imgproc.rectangle(page, Point(x.toDouble(), y.toDouble()), Point(x + width / 60.0, y + height / 120.0), Scalar(30.0, 30.0, 30.0), -1)
                x += width / 40
            }
            y += height / 30
        }
        val wide = Mat(); page.convertTo(wide, CvType.CV_16SC3)
        val noise = Mat(page.size(), CvType.CV_16SC3)
        Core.randn(noise, 0.0, sigma)
        Core.add(wide, noise, wide)
        wide.convertTo(page, CvType.CV_8UC3)
        wide.release(); noise.release()
        return page
    }

    private fun smallGray(page: Mat): Mat {
        val gray = Mat(); Imgproc.cvtColor(page, gray, Imgproc.COLOR_RGB2GRAY)
        val scale = AutoEnhance.ESTIMATE_SIDE / maxOf(page.cols(), page.rows())
        val small = Mat(); Imgproc.resize(gray, small, Size(page.cols() * scale, page.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
        gray.release()
        return small
    }

    private fun bytesOf(m: Mat): ByteArray = ByteArray((m.total() * m.channels()).toInt()).also { m.get(0, 0, it) }

    @Test
    fun stripsGiveTheSamePixelsAsTheWholePage() {
        // Odd sizes, so the last strip is short; strips of 2 rows are the smallest the blur allows.
        val page = noisyPage(997, 1301)
        val gray = smallGray(page)
        val whole = page.clone().also { AutoEnhance.smoothFlatAreas(it, gray, stripRows = Int.MAX_VALUE) }
        val expected = bytesOf(whole)
        for (rows in listOf(AutoEnhance.STRIP_ROWS, 97, 5, 2)) {
            val strips = page.clone().also { AutoEnhance.smoothFlatAreas(it, gray, stripRows = rows) }
            assertArrayEquals("strips of $rows rows", expected, bytesOf(strips))
            strips.release()
        }
        listOf(page, gray, whole).forEach { it.release() }
    }

    /** This process's resident memory now and its peak since the last reset, in bytes (Linux only). */
    private fun memory(key: String): Long =
        File("/proc/self/status").readLines().first { it.startsWith("$key:") }.split(Regex("\\s+"))[1].toLong() * 1024

    private fun resetPeak(): Boolean = runCatching { File("/proc/self/clear_refs").writeText("5"); true }.getOrDefault(false)

    /** Native memory above [before] at the peak of [block], after the peak was reset; null where Linux /proc is missing. */
    private fun extraPeak(block: () -> Unit): Long? {
        if (!File("/proc/self/status").exists() || !resetPeak()) return null
        val before = memory("VmRSS")
        block()
        return memory("VmHWM") - before
    }

    @Test
    fun smoothingAnHdPageStaysUnder64Mb() {
        val page = noisyPage(4600, 3450)
        val gray = smallGray(page)
        System.gc()
        val extra = extraPeak { AutoEnhance.smoothFlatAreas(page, gray) }
        page.release(); gray.release()
        assumeTrue("needs Linux /proc to read the memory peak", extra != null)
        println("smoothFlatAreas 4600 × 3450: extra peak ${extra!! / 1_000_000} MB")
        // Before the strips: about 330 MB for this step alone (T55-01 measured 400 MB for the whole enhance).
        assertTrue("extra peak ${extra / 1_000_000} MB", extra < 64L * 1024 * 1024)
    }

    @Test
    fun enhancingADimNoisyHdPageCostsNoMoreThanACleanOne() {
        val page = noisyPage(4600, 3450)
        assertTrue("the page is noisy enough to be smoothed", AutoEnhance.fullSizeNoise(page) > AutoEnhance.NOISE_LIMIT)
        System.gc()
        val extra = extraPeak { AutoEnhance.apply(page).release() }
        assumeTrue("needs Linux /proc to read the memory peak", extra != null)
        println("AutoEnhance.apply 4600 × 3450, dim and noisy: extra peak ${extra!! / 1_000_000} MB")
        // T55-01: 401 MB before, 64 MB for a clean page (the enlarged light map, 48 MB, is the largest copy).
        assertTrue("extra peak ${extra / 1_000_000} MB", extra < 96L * 1024 * 1024)
    }
}
