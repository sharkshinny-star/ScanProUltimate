package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import kotlin.random.Random

/**
 * F514: Enhance on a dark photo that is not a page (owner's photo of a red, yellow and black checked bedsheet in a dim
 * room). Auto Clean judged the photo after Enhance had brightened it, took its light squares for paper and gave it the
 * page treatment, so it came out harsh, grainy and over-coloured. It now keeps the verdict made on the photo as taken.
 */
class EnhancePictureTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 480
    private val h = 640

    /** A dim checked cloth: dark red, dull yellow and near-black squares, with sensor grain of σ about 6 levels. */
    private fun dimCheckedCloth(): Mat {
        val random = Random(7)
        val colours = arrayOf(intArrayOf(70, 18, 14), intArrayOf(96, 80, 30), intArrayOf(16, 12, 12))
        val bytes = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) {
            val c = colours[((x / 40) + (y / 40) * 2) % 3]
            for (k in 0 until 3) {
                val v = c[k] + random.nextGaussian() * 6.0
                bytes[(y * w + x) * 3 + k] = v.toInt().coerceIn(0, 255).toByte()
            }
        }
        return Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private fun Random.nextGaussian(): Double {
        val u = nextDouble().coerceAtLeast(1e-9)
        val v = nextDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u)) * kotlin.math.cos(2.0 * Math.PI * v)
    }

    private fun bytes(m: Mat): ByteArray = ByteArray((m.total() * m.channels()).toInt()).also { m.get(0, 0, it) }

    /** Mean absolute difference between neighbours inside the squares: the grain the output shows. */
    private fun grain(m: Mat): Double {
        val b = bytes(m)
        var sum = 0.0
        var n = 0
        for (y in 0 until h) for (x in 0 until w - 1) {
            if (x % 40 in 4..34 && y % 40 in 4..35) {
                for (k in 0 until 3) sum += kotlin.math.abs((b[(y * w + x) * 3 + k].toInt() and 0xFF) - (b[(y * w + x + 1) * 3 + k].toInt() and 0xFF))
                n += 3
            }
        }
        return sum / n
    }

    @Test
    fun theClothIsAPictureNotAPage() {
        val photo = dimCheckedCloth()
        assertTrue(AutoEnhance.looksLikePicture(photo))
        photo.release()
    }

    @Test
    fun autoCleanAfterEnhanceTreatsAPhotoAsAPhoto() {
        val photo = dimCheckedCloth()
        val on = MatFilters.style(photo.clone(), PageFilter.AUTO, PageAdjustments(enhance = true))
        // The photo look on the photo as taken: no page treatment, and no second lift on top of Enhance's.
        val expected = MatFilters.applyNamedFilter(photo.clone(), PageFilter.AUTO, picture = true)
        assertArrayEquals(bytes(expected), bytes(on))
        // And the shared per-filter path (the review's filter strip) agrees.
        val strip = ImageProcessor.eachLook(photo, PageAdjustments(enhance = true)) { it.clone() }
        assertArrayEquals(bytes(on), bytes(strip.getValue(PageFilter.AUTO)))
        strip.values.forEach(Mat::release)
        listOf(photo, on, expected).forEach(Mat::release)
    }

    @Test
    fun enhanceDoesNotTurnTheGrainUp() {
        val photo = dimCheckedCloth()
        val off = MatFilters.style(photo.clone(), PageFilter.AUTO, PageAdjustments(enhance = false))
        val on = MatFilters.style(photo.clone(), PageFilter.AUTO, PageAdjustments(enhance = true))
        val input = grain(photo)
        val grainOff = grain(off)
        val grainOn = grain(on)
        // A lift for a dim photo raises the grain with the levels; it must stay near what Auto Clean alone gives.
        assertTrue("grain in $input, off $grainOff, on $grainOn", grainOn <= grainOff * 1.6 + 0.5)
        listOf(photo, off, on).forEach(Mat::release)
    }

    /** A made-up room: a nearly grey wall, a big brown floor, a black bag and a lit patch. */
    private fun room(): Mat {
        val m = Mat(600, 400, org.opencv.core.CvType.CV_8UC3, org.opencv.core.Scalar(150.0, 142.0, 136.0))
        fun block(x: Int, y: Int, w: Int, h: Int, r: Double, g: Double, b: Double) =
            org.opencv.imgproc.Imgproc.rectangle(m, org.opencv.core.Rect(x, y, w, h), org.opencv.core.Scalar(r, g, b), -1)
        block(0, 330, 400, 270, 120.0, 40.0, 38.0)
        block(250, 20, 90, 120, 14.0, 14.0, 15.0)
        block(40, 40, 80, 120, 236.0, 234.0, 230.0)
        return m
    }

    /** 2026-12-22, the owner's photo: Magic Colour turned the wall green and the blacks blue-grey. */
    @Test
    fun magicColourKeepsAPhotosBlackAndItsWall() {
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) {
            val out = MatFilters.style(room(), filter, PageAdjustments(enhance = true), picture = true)
            val black = out.get(80, 290); val wall = out.get(250, 200)
            assertTrue("$filter black ${black.toList()}", black.max() <= 24 && black.max() - black.min() <= 6)
            assertTrue("$filter wall ${wall.toList()} stays warm", wall[0] >= wall[2] && wall.max() - wall.min() <= 40)
            out.release()
        }
    }

    /** Enhance photo is given whole pictures: only a sheet that fills the frame is paper. */
    @Test
    fun onlyASheetThatFillsThePictureIsPaper() {
        val sheet = Mat(600, 400, org.opencv.core.CvType.CV_8UC3, org.opencv.core.Scalar(226.0, 224.0, 218.0))
        for (y in 60..540 step 24) org.opencv.imgproc.Imgproc.rectangle(sheet, org.opencv.core.Rect(50, y, 300, 5), org.opencv.core.Scalar(40.0, 40.0, 44.0), -1)
        assertTrue(AutoEnhance.sheetFillsFrame(sheet))
        val desk = Mat(1000, 800, org.opencv.core.CvType.CV_8UC3, org.opencv.core.Scalar(120.0, 80.0, 50.0))
        sheet.copyTo(desk.submat(org.opencv.core.Rect(200, 200, 400, 600)))
        assertTrue(!AutoEnhance.sheetFillsFrame(desk))
        assertTrue(!AutoEnhance.sheetFillsFrame(room()))
    }
}
