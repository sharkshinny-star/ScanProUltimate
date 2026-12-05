package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * T87: no full-size imaging step may need more than [STEP_CEILING] (the whole look [LOOK_CEILING]) of native memory
 * above the page it works on, at the HD
 * render limit (4600 × 3450). Measured as in [EnhanceMemoryTest]: the process's peak resident memory (VmHWM) after the
 * peak is reset; Linux only, skipped elsewhere. A step over the ceiling is fixed with strips, keeping its output identical.
 */
class ImagingMemoryCeilingTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 4600
    private val h = 3450

    /** A warm, dim, noisy page with text lines, a coloured block and a shadow: every filter has work to do. */
    private fun page(): Mat {
        val gray = Mat(h, w, CvType.CV_8UC1, Scalar(150.0))
        var y = 300
        while (y < h - 300) {
            var x = 300
            while (x < w - 300) { Imgproc.rectangle(gray, Point(x.toDouble(), y.toDouble()), Point(x + 160.0 + (x * 7 + y) % 120, y + 34.0), Scalar(35.0), -1); x += 330 }
            y += 90
        }
        Imgproc.rectangle(gray, Point(0.0, 0.0), Point(w * 0.35, h.toDouble()), Scalar(90.0), -1)
        val rgb = Mat(); Imgproc.cvtColor(gray, rgb, Imgproc.COLOR_GRAY2RGB); gray.release()
        Core.multiply(rgb, Scalar(1.1, 0.95, 0.75), rgb)
        Imgproc.rectangle(rgb, Point(w * 0.6, h * 0.7), Point(w * 0.8, h * 0.85), Scalar(200.0, 40.0, 40.0), -1)
        val wide = Mat(); rgb.convertTo(wide, CvType.CV_16SC3)
        val noise = Mat(rgb.size(), CvType.CV_16SC3); Core.randn(noise, 0.0, 7.0)
        Core.add(wide, noise, wide); wide.convertTo(rgb, CvType.CV_8UC3)
        wide.release(); noise.release()
        return rgb
    }

    private fun memory(key: String): Long =
        File("/proc/self/status").readLines().first { it.startsWith("$key:") }.split(Regex("\\s+"))[1].toLong() * 1024

    /** The native memory above the start at the peak of [block], or null without Linux /proc. */
    private fun extraPeak(block: () -> Unit): Long? {
        if (!File("/proc/self/status").exists()) return null
        if (runCatching { File("/proc/self/clear_refs").writeText("5") }.isFailure) return null
        val before = memory("VmRSS")
        block()
        return memory("VmHWM") - before
    }

    private fun measure(name: String, step: (Mat) -> Mat): Long? {
        val input = page()
        System.gc()
        val extra = extraPeak { val out = step(input); if (out !== input) out.release() }
        input.release()
        if (extra != null) println("T87 memory: $name: ${extra / 1_000_000} MB above the page")
        return extra
    }

    private fun check(name: String, ceiling: Long = STEP_CEILING, step: (Mat) -> Mat) {
        val extra = measure(name, step)
        assumeTrue("needs Linux /proc to read the memory peak", extra != null)
        assertTrue("$name: ${extra!! / 1_000_000} MB above the page", extra < ceiling)
    }

    private val off = PageAdjustments(enhance = false)

    @Test fun cleanUpShadowsAndFingers() = check("clean-up (shadows + fingers)") { MatFilters.cleanUp(it, off.copy(removeShadows = true, removeFingers = true)) }
    @Test fun filterAuto() = check("Auto") { MatFilters.style(it, PageFilter.AUTO, off) }
    @Test fun filterColour() = check("Colour") { MatFilters.style(it, PageFilter.COLOR, off) }
    @Test fun filterGrey() = check("Grey") { MatFilters.style(it, PageFilter.GRAY, off) }
    @Test fun filterBlackAndWhite() = check("B&W") { MatFilters.style(it, PageFilter.BW, off) }
    @Test fun filterWhiteboard() = check("Whiteboard") { MatFilters.style(it, PageFilter.WHITEBOARD, off) }
    @Test fun userAdjustments() = check("brightness, contrast, saturation") { MatFilters.style(it, PageFilter.ORIGINAL, off.copy(brightness = 0.2f, contrast = 1.3f, saturation = 0.7f)) }
    @Test fun wholeLookWithEnhance() = check("whole look, Auto with enhance and clean-up", LOOK_CEILING) { MatFilters.look(it, PageFilter.AUTO, PageAdjustments(enhance = true, removeShadows = true)) }

    companion object {
        /** One step (coordinator, T87): two full-size RGB copies of the page at most (48 MB each). */
        const val STEP_CEILING = 96L * 1024 * 1024
        /** Clean-up, enhance and a filter in a row. */
        const val LOOK_CEILING = 128L * 1024 * 1024
    }
}
