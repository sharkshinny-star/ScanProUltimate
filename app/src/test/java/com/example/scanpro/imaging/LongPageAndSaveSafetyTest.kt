package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

/** Review findings of 2026-12-22: long pages keep their shape and width, and a failed save or step leaves nothing broken. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class LongPageAndSaveSafetyTest {
    @get:Rule val folder = TemporaryFolder()

    private fun aspect(size: Pair<Int, Int>) = size.first.toDouble() / size.second

    @Test
    fun `a long or wide page keeps its shape`() {
        for ((w, h) in listOf(1080 to 8000, 1080 to 12000, 1440 to 8160, 7126 to 2227, 6900 to 2300, 900 to 20000)) {
            val size = ImageProcessor.warpedSize(w.toFloat(), h.toFloat(), w.toLong() * h)
            assertEquals("$w x $h became $size", w.toDouble() / h, aspect(size), w.toDouble() / h * 0.01)
            assertTrue("$size", maxOf(size.first, size.second) <= 16_000)
        }
        assertEquals("nothing is lost under the limit", 1080 to 12000, ImageProcessor.warpedSize(1080f, 12000f, 1080L * 12000))
    }

    @Test
    fun `a straightened page never holds more pixels than the picture it is cut from`() {
        val (w, h) = ImageProcessor.warpedSize(4000f, 4000f, 8_000_000L)
        assertTrue("$w x $h", w.toLong() * h <= 8_000_000L)
        assertEquals(1.0, aspect(w to h), 0.01)
    }

    private fun longPicture(): File {
        val picture = Bitmap.createBitmap(1080, 8000, Bitmap.Config.ARGB_8888)
        Canvas(picture).drawColor(Color.WHITE)
        val file = folder.newFile("long.jpg")
        file.outputStream().use { assertTrue(picture.compress(Bitmap.CompressFormat.JPEG, 60, it)) }
        picture.recycle()
        return file
    }

    private fun sizeOf(file: File): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        return bounds.outWidth to bounds.outHeight
    }

    @Test
    fun `the Images to PDF steps keep a long picture's width`() {
        val source = longPicture()
        val out = File(folder.root, "out.jpg")

        ImageProcessor.applyFilterToFile(source, out, PageFilter.ORIGINAL)
        assertEquals(1080 to 8000, sizeOf(out))

        ImageProcessor.rotateImageFile(source, out, 90)
        assertEquals(8000 to 1080, sizeOf(out))

        val inset = CropQuad(NormalizedPoint(0.05f, 0.01f), NormalizedPoint(0.95f, 0.01f), NormalizedPoint(0.95f, 0.99f), NormalizedPoint(0.05f, 0.99f))
        ImageProcessor.cropSourceToNewFile(source, out, inset)
        val (w, h) = sizeOf(out)
        assertEquals(972.0, w.toDouble(), 2.0)
        assertEquals(7840.0, h.toDouble(), 2.0)
    }

    @Test
    fun `a failed rename never writes into the file that is there`() {
        val temp = folder.newFile("new.tmp").apply { writeText("new") }
        val target = folder.newFile("page.jpg").apply { writeText("old") }
        assertThrows(IOException::class.java) { FileReplace.replace(temp, target, { _, _ -> false }, { _, _ -> false }) }
        assertEquals("old", target.readText())

        // The second, atomic move still replaces it.
        FileReplace.replace(temp, target, rename = { _, _ -> false })
        assertEquals("new", target.readText())
    }

    @Test
    fun `a failed rename still saves a file that is not there yet`() {
        val temp = folder.newFile("new.tmp").apply { writeText("new") }
        val target = File(folder.root, "first.jpg")
        FileReplace.replace(temp, target, { _, _ -> false }, { _, _ -> false })
        assertEquals("new", target.readText())
    }

    @Test
    fun `a step that fails frees its picture before the error goes on`() {
        val freed = mutableListOf<String>()
        val thrown = assertThrows(IllegalStateException::class.java) { "page".freedOnFailure({ freed += it }) { error("no memory") } }
        assertEquals("no memory", thrown.message)
        assertEquals(listOf("page"), freed)

        assertEquals(4, "page".freedOnFailure({ freed += it }) { it.length })
        assertEquals("nothing is freed when the step works", 1, freed.size)
    }

    /** A curved 1000 x 4000 receipt lying at 45 degrees: its box is 3535 px square, and its 4000 rows were cut to that. */
    @Test
    fun `a curved page at an angle keeps its shape`() {
        val side = 3535
        val across = 1000 / Math.sqrt(2.0) / side
        fun point(x: Double, y: Double) = NormalizedPoint(x.toFloat(), y.toFloat())
        val crop = CropQuad(
            topLeft = point(1 - across, 0.0), topRight = point(1.0, across), bottomRight = point(across, 1.0), bottomLeft = point(0.0, 1 - across),
            topBow = NormalizedPoint(0.002f, 0.002f)
        )
        val size = ImageProcessor.curvedSize(crop, side, side)
        assertEquals("$size", 0.25, aspect(size), 0.005)
        assertEquals("no row is lost: the photo has the pixels", 4000.0, size.second.toDouble(), 40.0)
        // A page as large as its photo still never holds more pixels than it.
        val (w, h) = ImageProcessor.curvedSize(CropQuad(topBow = NormalizedPoint(0f, 0.2f), bottomBow = NormalizedPoint(0f, 0.3f)), 1000, 1000)
        assertTrue("$w x $h", w.toLong() * h <= 1_000_000L)
    }
}
