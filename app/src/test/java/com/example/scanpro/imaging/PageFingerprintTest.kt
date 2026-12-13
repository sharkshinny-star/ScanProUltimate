package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R153: the review screen's "this page looks like page N" check. The threshold is justified by the cases below. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PageFingerprintTest {
    /** Little dark "words" laid out in lines of a text page; [seed] changes the words, so it is another page of text. */
    private fun textPage(seed: Int, shiftX: Float = 0f, shiftY: Float = 0f, zoom: Float = 1f, paper: Int = 250, ink: Int = 40): Bitmap {
        val bmp = Bitmap.createBitmap(420, 560, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(paper, paper, paper))
        c.translate(shiftX, shiftY); c.scale(zoom, zoom, 210f, 280f)
        val p = Paint().apply { color = Color.rgb(ink, ink, ink) }
        val rnd = java.util.Random(seed.toLong())
        var y = 40f
        while (y < 520f) {
            var x = 36f
            val lineEnd = 384f - rnd.nextInt(90)
            while (x < lineEnd) {
                val w = 14f + rnd.nextInt(40)
                c.drawRect(x, y, minOf(x + w, lineEnd), y + 9f, p)
                x += w + 8f
            }
            y += 22f + if (rnd.nextInt(7) == 0) 22f else 0f
        }
        return bmp
    }

    /** One printed form: the same header, field boxes and labels on every copy; only the filled-in [seed] text differs. */
    private fun form(seed: Int, shiftX: Float = 0f): Bitmap {
        val bmp = Bitmap.createBitmap(420, 560, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(250, 250, 250))
        c.translate(shiftX, 0f)
        val dark = Paint().apply { color = Color.rgb(40, 40, 40) }
        val line = Paint().apply { color = Color.rgb(40, 40, 40); style = Paint.Style.STROKE; strokeWidth = 2f }
        c.drawRect(36f, 30f, 384f, 70f, dark) // header band
        val rnd = java.util.Random(seed.toLong())
        for (row in 0 until 9) {
            val top = 95f + row * 48f
            c.drawRect(36f, top, 384f, top + 34f, line) // field box
            c.drawRect(42f, top + 6f, 110f, top + 14f, dark) // printed label
            var x = 130f
            val end = 130f + 60f + rnd.nextInt(180) // handwritten or typed answer
            while (x < end) { val w = 10f + rnd.nextInt(26); c.drawRect(x, top + 12f, minOf(x + w, end), top + 24f, dark); x += w + 6f }
        }
        return bmp
    }

    private fun f(b: Bitmap) = PageFingerprint.of(b)
    private fun sim(a: Bitmap, b: Bitmap) = f(a).similarity(f(b))

    private fun worst(count: Int, make: (Int) -> Bitmap): Float {
        val prints = (1..count).map { f(make(it)) }
        return prints.indices.flatMap { i -> (0 until i).map { j -> prints[i].similarity(prints[j]) } }.max()
    }

    @Test fun aSlightlyReframedAndDimmerCopyIsFlagged() {
        val o = textPage(1)
        listOf(
            textPage(1),
            textPage(1, 2f, 1f, 1f, 232, 60),
            textPage(1, 1f, 2f, 1f, 240, 30),
            textPage(1, -2f, -1f, 1.005f),
            textPage(1, 0f, 0f, 0.99f, 235, 50)
        ).forEach { assertTrue("similarity ${sim(o, it)}", sim(o, it) >= PageFingerprint.SAME_PAGE) }
    }

    @Test fun differentPagesOfTextAreNotFlagged() {
        val w = worst(12) { textPage(it) }
        assertTrue("closest pair of text pages scores $w", w < PageFingerprint.SAME_PAGE - 0.1f)
    }

    @Test fun oneFormFilledInDifferentlyIsNotFlaggedButItsCopyIs() {
        val w = worst(8) { form(it) }
        assertTrue("closest pair of filled forms scores $w", w < PageFingerprint.SAME_PAGE - 0.01f)
        val o = form(2)
        listOf(form(2, 2f), form(2, 3f), form(2, 5f)).forEach { assertTrue("form copy ${sim(o, it)}", sim(o, it) >= PageFingerprint.SAME_PAGE) }
    }

    @Test fun earlierMatchPicksTheMostSimilarEarlierPageAndSkipsUnreadableOnes() {
        val prints = listOf(f(textPage(1)), f(textPage(2)), null, f(textPage(2, 1f, 1f, 1f, 235, 50)), f(textPage(3)))
        assertEquals(1, PageFingerprint.earlierMatch(prints, 3))
        assertNull(PageFingerprint.earlierMatch(prints, 4))
        assertNull(PageFingerprint.earlierMatch(prints, 2))
        assertNull(PageFingerprint.earlierMatch(prints, 0))
    }

    @Test fun twoPlainPagesAreNotComparedAndAnUnreadableFileHasNoFingerprint() {
        val blank = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertEquals(0f, sim(blank, blank), 0f)
        assertNull(PageFingerprint.ofFile("/no/such/file.jpg"))
    }
}
