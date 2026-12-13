package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F604: a black-and-white page goes into the PDF as a 1-bit lossless picture. The bench numbers (sizes of a text page
 * as JPEG and as 1-bit Flate) are printed; the tests check that the picture in a finished PDF has exactly the page's
 * pixels, that it is far smaller than the JPEG, and that pages with colour or grey tones are left to the JPEG path.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class BilevelPdfImageTest {
    private fun textPage(w: Int, h: Int, seed: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.WHITE)
        val p = Paint().apply { color = Color.BLACK; isAntiAlias = false; textSize = 30f; typeface = Typeface.SERIF }
        val rnd = java.util.Random(seed.toLong())
        val words = listOf("invoice", "total", "amount", "customer", "address", "the", "of", "and", "payment", "due", "2026", "No.", "quantity", "price", "tax")
        var y = 120f
        while (y < h - 100) {
            var x = 110f
            while (x < w - 260) { val word = words[rnd.nextInt(words.size)]; c.drawText(word, x, y, p); x += p.measureText(word) + 14f }
            y += if (rnd.nextInt(9) == 0) 80f else 44f
        }
        // A hard threshold, as the B&W filter gives: only pure black and pure white.
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) px[i] = if (Color.red(px[i]) < 128) Color.BLACK else Color.WHITE
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return bmp
    }

    private fun jpeg(b: Bitmap, q: Int) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()

    private fun oneBitFlate(b: Bitmap, level: Int): Int {
        val w = b.width; val h = b.height; val row = (w + 7) / 8
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val bits = ByteArray(row * h)
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] shr 8 and 0xFF) >= 128) bits[y * row + (x shr 3)] = (bits[y * row + (x shr 3)].toInt() or (0x80 shr (x and 7))).toByte()
        val d = Deflater(level); d.setInput(bits); d.finish()
        val out = ByteArray(bits.size + 1024); var n = 0
        while (!d.finished()) n += d.deflate(out, n, out.size - n)
        return n
    }

    @Test fun sizes() {
        for (seed in 1..3) {
            val page = textPage(1556, 2200, seed)
            val stored = jpeg(page, 96)                      // what the app keeps for the page
            val back = BitmapFactory.decodeByteArray(stored, 0, stored.size)
            val px = IntArray(back.width * back.height); back.getPixels(px, 0, back.width, 0, 0, back.width, back.height)
            var mid = 0; var wrong = 0
            val orig = IntArray(px.size); page.getPixels(orig, 0, page.width, 0, 0, page.width, page.height)
            for (i in px.indices) {
                val g = px[i] shr 8 and 0xFF
                if (g in 48..207) mid++
                if ((g >= 128) != ((orig[i] shr 8 and 0xFF) >= 128)) wrong++
            }
            val small = Bitmap.createScaledBitmap(back, 990, 1400, true)
            println("seed $seed stored96=${stored.size / 1024}K  pdfHigh92=${jpeg(back, 92).size / 1024}K  balanced85=${jpeg(back, 85).size / 1024}K  small65@1400=${jpeg(small, 65).size / 1024}K  " +
                "oneBit(level6)=${oneBitFlate(back, 6) / 1024}K  oneBit(level9)=${oneBitFlate(back, 9) / 1024}K  midtone=${"%.2f".format(100.0 * mid / px.size)}%  thresholdMismatch=$wrong px")
        }
    }

    @Test fun aTwoTonePageComesBackExactlyFromThePdfAndIsFarSmallerThanItsJpeg() {
        val page = textPage(1556, 2200, 7)
        val stored = jpeg(page, 96)
        val back = BitmapFactory.decodeByteArray(stored, 0, stored.size)   // as the exporter reads the saved page
        val packed = BilevelPdfImage.pack(back)
        org.junit.Assert.assertNotNull("a two-tone page must pack", packed)
        org.junit.Assert.assertTrue("1-bit ${packed!!.size} must be under a fifth of the High JPEG ${jpeg(back, 92).size}", packed.size * 5 < jpeg(back, 92).size)

        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "bilevel_${System.nanoTime()}").apply { mkdirs() }
        val g1 = java.io.File(dir, "page_0.${BilevelPdfImage.EXTENSION}")
        BilevelPdfImage.save(g1, back.width, back.height, packed)
        val pdf = java.io.File(dir, "out.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
            doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(595f, 842f)))
            doc.save(pdf)
        }
        // The exporter's own embedding step, with the packed page in place of a JPEG.
        PdfExporter.embedJpegs(pdf, listOf(PdfExporter.PageImage(0, g1, 0f, 0f, 595f, 842f, 842)))
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(pdf).use { doc ->
            val resources = doc.getPage(0).resources
            val name = resources.xObjectNames.single()
            val image = resources.getXObject(name) as com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
            org.junit.Assert.assertEquals(1, image.bitsPerComponent)
            org.junit.Assert.assertEquals(back.width, image.width)
            org.junit.Assert.assertEquals(back.height, image.height)
            val shown = image.image
            val want = IntArray(page.width * page.height); page.getPixels(want, 0, page.width, 0, 0, page.width, page.height)
            val got = IntArray(shown.width * shown.height); shown.getPixels(got, 0, shown.width, 0, 0, shown.width, shown.height)
            var wrong = 0
            for (i in want.indices) if (((want[i] shr 8 and 0xFF) >= 128) != ((got[i] shr 8 and 0xFF) >= 128)) wrong++
            org.junit.Assert.assertEquals("every pixel of the page must come back", 0, wrong)
        }
        dir.deleteRecursively()
    }

    @Test fun pagesWithColourOrGreyTonesAreNotPacked() {
        val page = textPage(600, 800, 3)
        // A blue signature stroke on a black-and-white page.
        Canvas(page).drawLine(100f, 700f, 500f, 740f, Paint().apply { color = Color.rgb(20, 60, 200); strokeWidth = 6f })
        org.junit.Assert.assertNull("colour must keep the JPEG path", BilevelPdfImage.pack(page))
        // A grey photograph-like page: a smooth gradient.
        val grey = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val px = IntArray(600 * 800) { i -> val g = (i % 600) * 255 / 599; Color.rgb(g, g, g) }
        grey.setPixels(px, 0, 600, 0, 0, 600, 800)
        org.junit.Assert.assertNull("grey tones must keep the JPEG path", BilevelPdfImage.pack(grey))
    }
}
