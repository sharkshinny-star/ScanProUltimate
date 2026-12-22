package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min

/**
 * Auto Clean and Magic Colour were one look on the owner's phone (2026-12-18). Auto Clean is the document look (whitest
 * paper, muted colour, crisp text); Magic Colour keeps and boosts colour on a lifted background. Measured on the bench
 * photos in `scripts/scan-bench/datasets` (owner, and docscanner / smartdoc2015 where they are fetched; skipped without
 * any) and on a made-up dark laptop-screen photo, which Auto Clean must not wash out (owner screenshots, same day).
 * Plain JVM with the desktop OpenCV (skipped where it is missing); no output images are written.
 */
class AutoCleanMagicColourTest {
    @Before fun opencv() = NativeOpenCv.require()

    private class Stats(val saturation: Double, val background: Double, val mean: Double, val whiteShare: Double)

    private fun toMat(w: Int, h: Int, rgb: ByteArray) = Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, rgb) }

    private fun load(file: File): Mat? {
        val src = ImageIO.read(file) ?: return null
        val scale = min(1.0, 640.0 / max(src.width, src.height))
        val w = (src.width * scale).toInt().coerceAtLeast(1); val h = (src.height * scale).toInt().coerceAtLeast(1)
        val bytes = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) {
            val p = src.getRGB((x / scale).toInt().coerceAtMost(src.width - 1), (y / scale).toInt().coerceAtMost(src.height - 1))
            bytes[(y * w + x) * 3] = (p shr 16).toByte(); bytes[(y * w + x) * 3 + 1] = (p shr 8).toByte(); bytes[(y * w + x) * 3 + 2] = p.toByte()
        }
        return toMat(w, h, bytes)
    }

    private fun stats(m: Mat): Stats {
        val b = ByteArray(m.rows() * m.cols() * 3).also { m.get(0, 0, it) }
        val n = b.size / 3
        var sat = 0.0; var sum = 0.0; var white = 0
        val luma = IntArray(n)
        for (i in 0 until n) {
            val r = b[i * 3].toInt() and 0xFF; val g = b[i * 3 + 1].toInt() and 0xFF; val bl = b[i * 3 + 2].toInt() and 0xFF
            val hi = max(r, max(g, bl)); val lo = min(r, min(g, bl))
            if (hi > 0) sat += (hi - lo).toDouble() / hi
            luma[i] = (0.299 * r + 0.587 * g + 0.114 * bl).toInt(); sum += luma[i]
            if (luma[i] >= 240) white++
        }
        luma.sort()
        // The background: the mean of the brightest 40 % of the picture.
        val top = luma.takeLast(n * 4 / 10).average()
        return Stats(sat / n, top, sum / n, white.toDouble() / n)
    }

    private fun look(m: Mat, filter: PageFilter): Mat = MatFilters.style(m.clone(), filter, PageAdjustments.DEFAULT)

    private fun benchPhotos(): List<File> {
        val root = File("../scripts/scan-bench/datasets")
        return listOf("owner", "docscanner", "smartdoc2015").flatMap { set ->
            File(root, set).walkTopDown().filter { it.isFile && it.extension.lowercase() == "jpg" }.sortedBy { it.path }.take(6).toList()
        }
    }

    @Test
    fun magicColourIsMoreColourfulAndAutoCleanHasTheWhiterBackground() {
        val files = benchPhotos()
        assumeTrue("no bench photos here", files.isNotEmpty())
        var autoSat = 0.0; var magicSat = 0.0; var autoBg = 0.0; var magicBg = 0.0; var counted = 0; var identical = 0
        for (file in files) {
            val src = load(file) ?: continue
            val auto = look(src, PageFilter.AUTO); val magic = look(src, PageFilter.COLOR)
            val a = stats(auto); val m = stats(magic)
            autoSat += a.saturation; magicSat += m.saturation; autoBg += a.background; magicBg += m.background; counted++
            val ab = ByteArray(auto.rows() * auto.cols() * 3).also { auto.get(0, 0, it) }
            val mb = ByteArray(ab.size).also { magic.get(0, 0, it) }
            if (ab.contentEquals(mb)) identical++
            src.release(); auto.release(); magic.release()
        }
        assumeTrue("no readable bench photos", counted > 0)
        assertTrue("no photo gives the same pixels under both filters ($identical of $counted do)", identical == 0)
        // It was 20 % until 2026-12-22, when Magic Colour stopped pushing photographs so hard (the owner's green walls):
        // most of these files are whole photographs, where it now adds about a tenth; cut-out pages still get a third more.
        assertTrue("Magic Colour is more colourful: ${magicSat / counted} vs ${autoSat / counted}", magicSat / counted > autoSat / counted * 1.1)
        assertTrue("Auto Clean's background is whiter: ${autoBg / counted} vs ${magicBg / counted}", autoBg / counted >= magicBg / counted)
    }

    /** A dim, low-contrast laptop screen: dark desk and bezel, a slightly lighter window with a few pale text lines. */
    private fun darkScreen(): Mat {
        val w = 400; val h = 300
        val b = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) {
            val inWindow = x in 60..340 && y in 50..250
            val line = inWindow && (y - 60) % 18 in 0..2 && x in 80..320
            val v = when {
                line -> intArrayOf(150, 160, 175)
                inWindow -> intArrayOf(52 + x / 40, 58 + x / 40, 70 + x / 40)
                else -> intArrayOf(22 + y / 30, 24 + y / 30, 28 + y / 30)
            }
            for (c in 0 until 3) b[(y * w + x) * 3 + c] = v[c].toByte()
        }
        return toMat(w, h, b)
    }

    @Test
    fun autoCleanOnADarkLowContrastPhotoIsNotWashedOut() {
        val src = darkScreen()
        val before = stats(src)
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.WHITEBOARD)) {
            val out = look(src, filter)
            val s = stats(out)
            assertTrue("$filter mean ${s.mean} (was ${before.mean}) is washed out", s.mean < 120)
            assertTrue("$filter: ${s.whiteShare} of the picture is white", s.whiteShare < 0.35)
            out.release()
        }
        src.release()
    }
}
