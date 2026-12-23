package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.rotatedClockwise
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A page photographed at an angle keeps its real proportions, in the saved page and in its previews alike. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PageShapeTest {
    @get:Rule val folder = TemporaryFolder()

    private val a4 = 297.0 / 210

    /** The outline of a page [ratio] times as high as wide, tilted by [tilt] and turned by [turn] degrees, in a [w] x [h] photo. */
    private fun outline(w: Int, h: Int, tilt: Double, turn: Double, ratio: Double = a4, lens: Double = 0.64, distance: Double = 2.4): CropQuad {
        val f = lens * hypot(w.toDouble(), h.toDouble()); val t = Math.toRadians(tilt); val r = Math.toRadians(turn)
        fun corner(px: Double, py: Double): NormalizedPoint {
            val x = px * cos(r) - py * sin(r); val y = px * sin(r) + py * cos(r)
            val z = distance - y * sin(t)
            return NormalizedPoint((0.5 + f * x / z / w).toFloat(), (0.5 + f * y * cos(t) / z / h).toFloat())
        }
        return CropQuad(corner(-0.5, -ratio / 2), corner(0.5, -ratio / 2), corner(0.5, ratio / 2), corner(-0.5, ratio / 2))
    }

    private fun ratioOf(crop: CropQuad, w: Int, h: Int): Double {
        fun d(a: NormalizedPoint, b: NormalizedPoint) = hypot((a.x - b.x) * w.toDouble(), (a.y - b.y) * h.toDouble())
        val seen = (d(crop.topLeft, crop.bottomLeft) + d(crop.topRight, crop.bottomRight)) / (d(crop.topLeft, crop.topRight) + d(crop.bottomLeft, crop.bottomRight))
        return seen * PageShape.stretch(crop, w, h)
    }

    @Test
    fun `a tilted page gets its shape back`() {
        for (tilt in listOf(15.0, 30.0, 45.0)) for (turn in listOf(0.0, 12.0, 90.0)) for (ratio in listOf(a4, 1.0, 2.5)) {
            val crop = outline(3000, 4000, tilt, turn, ratio, distance = if (ratio > 2) 4.0 else 2.8)
            val got = ratioOf(crop, 3000, 4000)
            // At the steepest a little of the correction is held back, for the corners may be off (F794).
            assertEquals("tilt $tilt turn $turn ratio $ratio", 1.0, got / ratio, if (tilt > 40) 0.06 else 0.04)
        }
        // A lens a little longer or shorter than usual still comes far nearer than the mean of the sides (0.82 at 35 degrees).
        for (lens in listOf(0.55, 0.75)) assertEquals("lens $lens", 1.0, ratioOf(outline(3000, 4000, 35.0, 10.0, lens = lens), 3000, 4000) / a4, 0.05)
    }

    @Test
    fun `a page seen straight on is left alone, and nonsense is not stretched`() {
        assertEquals(1f, PageShape.stretch(outline(3000, 4000, 0.0, 0.0), 3000, 4000), 0.002f)
        assertEquals(1f, PageShape.stretch(outline(3000, 4000, 0.0, 17.0), 3000, 4000), 0.002f)
        assertEquals(1f, PageShape.stretch(CropQuad.DEFAULT, 3000, 4000), 0.002f)
        val p = NormalizedPoint(0.4f, 0.4f)
        assertEquals(1f, PageShape.stretch(CropQuad(p, p, p, p), 3000, 4000), 0f)
        assertEquals(1f, PageShape.stretch(CropQuad.DEFAULT, 0, 0), 0f)
        // A page that runs off the right of the photo: its right side is the photo's, not its own.
        val cut = CropQuad(NormalizedPoint(0.3f, 0.1f), NormalizedPoint(1f, 0.2f), NormalizedPoint(1f, 0.95f), NormalizedPoint(0.2f, 0.8f))
        assertEquals(1f, PageShape.stretch(cut, 3000, 4000), 0f)
        val folded = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.5f, 0.12f), NormalizedPoint(0.1f, 0.9f))
        assertTrue(PageShape.stretch(folded, 3000, 4000) in 0.5f..2f)
    }

    @Test
    fun `corners a little off do not spoil a narrow receipt`() {
        // The corners as found, up to 0.7 % of the photo beside the true ones, on receipts seen from many angles.
        val ratio = 4.0; val off = java.util.Random(7); var before = 0.0; var after = 0.0; var worst = 0.0; var n = 0
        for (tilt in -40..40 step 8) for (turn in -20..20 step 8) repeat(4) {
            val c = outline(3000, 4000, tilt.toDouble(), turn.toDouble(), ratio, distance = 6.0)
            fun moved(p: NormalizedPoint) = NormalizedPoint(p.x + (off.nextFloat() - 0.5f) * 0.014f, p.y + (off.nextFloat() - 0.5f) * 0.014f)
            val crop = CropQuad(moved(c.topLeft), moved(c.topRight), moved(c.bottomRight), moved(c.bottomLeft))
            val now = kotlin.math.abs(kotlin.math.ln(ratioOf(crop, 3000, 4000) / ratio))
            before += kotlin.math.abs(kotlin.math.ln(ratioOf(crop, 3000, 4000) / PageShape.stretch(crop, 3000, 4000) / ratio)); after += now
            worst = maxOf(worst, now); n++
        }
        println("receipts: mean error ${before / n} as seen, ${after / n} now, worst $worst")
        assertTrue("$after against $before", after < before * 0.8)
        assertTrue("worst $worst", worst < 0.3)
    }

    @Test
    fun `no detail is lost on the way`() {
        assertEquals(1000f to 1500f, PageShape.stretched(1000f, 1200f, 1.25f))
        assertEquals(1250f to 1200f, PageShape.stretched(1000f, 1200f, 0.8f))
    }

    /** A white A4 page with black lines [pitch] px apart, seen as [crop] on a dark desk. */
    private fun photo(w: Int, h: Int, crop: CropQuad, pitch: Int): File {
        val page = Bitmap.createBitmap(1400, 1980, Bitmap.Config.ARGB_8888); val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        val ink = Paint().apply { color = Color.BLACK }
        for (y in 200 until 1780 step pitch) canvas.drawRect(200f, y.toFloat(), 1200f, y + pitch / 2f, ink)
        val photo = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val out = Canvas(photo)
        out.drawColor(Color.rgb(60, 50, 45))
        val to = listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft).flatMap { listOf(it.x * w, it.y * h) }.toFloatArray()
        val map = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, 1400f, 0f, 1400f, 1980f, 0f, 1980f), 0, to, 0, 4) }
        out.drawBitmap(page, map, Paint(Paint.FILTER_BITMAP_FLAG))
        page.recycle()
        return File(folder.root, "photo_${w}_$pitch.jpg").also { f -> f.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 97, it) }; photo.recycle() }
    }

    private fun ratioOf(b: Bitmap) = b.height.toDouble() / b.width

    @Test
    fun `the saved page and its previews have the same true shape`() {
        val crop = outline(1500, 2000, 38.0, 6.0, distance = 3.0)
        val source = photo(1500, 2000, crop, 40)
        val saved = File(folder.root, "saved.jpg")
        ImageProcessor.renderPage(source, saved, PageFilter.ORIGINAL, 0, crop)
        val page = BitmapFactory.decodeFile(saved.absolutePath)
        assertEquals(a4, ratioOf(page), a4 * 0.03)

        val upright = BitmapFactory.decodeFile(source.absolutePath)
        val base = ImageProcessor.prepareWarpedPreviewBase(upright, crop)
        assertEquals(ratioOf(page), ratioOf(base), 0.01)
        val preview = ImageProcessor.renderPreview(source, PageFilter.ORIGINAL, 0, crop, maxDimension = 900)
        assertEquals(ratioOf(page), ratioOf(preview), 0.01)

        // An ID card side is cut as it always was, unless the real shape is asked for.
        val side = ImageProcessor.cropSourceToBitmap(source, crop, 2000)
        val seen = ratioOf(crop, 1500, 2000) / PageShape.stretch(crop, 1500, 2000)
        assertEquals(seen, ratioOf(side), 0.01)
        assertEquals(ratioOf(page), ratioOf(ImageProcessor.cropSourceToBitmap(source, crop, 2000, trueShape = true)), 0.01)
    }

    @Test
    fun `a large photo is cut to the page's size once, not shrunk first`() {
        // The page's box is 3870 px long: shrunk to 3400 first, the page in it came out 3180 px long.
        val crop = outline(3000, 4000, 0.0, 6.0, distance = 1.25)
        val source = photo(3000, 4000, crop, 40)
        val saved = File(folder.root, "large.jpg")
        ImageProcessor.renderPage(source, saved, PageFilter.ORIGINAL, 0, crop)
        val page = BitmapFactory.decodeFile(saved.absolutePath)
        assertTrue("${page.width} x ${page.height}", page.height in 3390..3400)
        assertEquals(a4, ratioOf(page), a4 * 0.02)
    }

    /** The box round every red pixel of [page], as fractions of it (left, top, right, bottom), or null when there is none. */
    private fun red(page: Bitmap): FloatArray? {
        var l = page.width; var t = page.height; var r = -1; var b = -1
        val row = IntArray(page.width)
        for (y in 0 until page.height) {
            page.getPixels(row, 0, page.width, 0, y, page.width, 1)
            for (x in row.indices) if (Color.red(row[x]) > 150 && Color.green(row[x]) < 110) { l = minOf(l, x); r = maxOf(r, x + 1); t = minOf(t, y); b = maxOf(b, y + 1) }
        }
        return if (r < 0) null else floatArrayOf(l.toFloat() / page.width, t.toFloat() / page.height, r.toFloat() / page.width, b.toFloat() / page.height)
    }

    @Test
    fun `a redaction and a word box cover the same print in the old shape and the new one`() {
        val crop = outline(1500, 2000, 38.0, 6.0, distance = 3.0)
        val old = crop.copy(asSeen = true)
        val file = photo(1500, 2000, crop, 40)
        // A red word on the photo, under the middle of the page.
        val photo = BitmapFactory.decodeFile(file.absolutePath).copy(Bitmap.Config.ARGB_8888, true)
        Canvas(photo).drawRect(640f, 1050f, 860f, 1085f, Paint().apply { color = Color.RED })
        file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 97, it) }
        val out = File(folder.root, "page.jpg")
        fun render(outline: CropQuad, marks: List<PageAnnotation> = emptyList(), turn: Int = 0): Bitmap {
            ImageProcessor.renderPage(file, out, PageFilter.ORIGINAL, turn, outline, annotations = marks)
            return BitmapFactory.decodeFile(out.absolutePath)
        }
        val before = render(old); val after = render(crop)
        assertEquals("the old page keeps its old shape", ratioOf(crop, 1500, 2000) / PageShape.stretch(crop, 1500, 2000), ratioOf(before), 0.01)
        assertTrue("the shapes differ", ratioOf(after) / ratioOf(before) > 1.1)
        // The place a word was read at (OcrWord: shares of the page) is the word's place in either shape.
        val word = red(before)!!; val now = red(after)!!
        for (i in 0 until 4) assertEquals("side $i", word[i], now[i], 0.004f)
        // A redaction drawn round it on the old page hides all of it on both, and turned as well.
        val box = PageAnnotation(
            type = AnnotationType.REDACT, x = word[0] - 0.004f, y = word[1] - 0.004f, width = word[2] - word[0] + 0.008f, height = word[3] - word[1] + 0.008f
        )
        assertNull(red(render(old, listOf(box))))
        assertNull(red(render(crop, listOf(box))))
        val turned = box.rotatedClockwise((1 / ratioOf(before)).toFloat())
        assertNull(red(render(old, listOf(turned), 90)))
        assertNull(red(render(crop, listOf(turned), 90)))
    }

    @Test
    fun `a curved page's points keep their shares whatever its size`() {
        val a = CurvedPage.Pt(10f, 20f); val b = CurvedPage.Pt(900f, 60f); val bend = CurvedPage.control(a, CurvedPage.Pt(450f, 160f), b)
        val few = CurvedPage.evenlySpaced(a, bend, b, 501); val many = CurvedPage.evenlySpaced(a, bend, b, 801)
        for (i in 0..10) { assertEquals(few[i * 50].x, many[i * 80].x, 0.5f); assertEquals(few[i * 50].y, many[i * 80].y, 0.5f) }
    }
}
