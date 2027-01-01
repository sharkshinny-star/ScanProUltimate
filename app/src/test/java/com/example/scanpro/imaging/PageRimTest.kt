package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1018: no strip of the table along a cropped page, and nothing of the page itself lost. Every page here is drawn. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PageRimTest {
    private val w = 1200
    private val h = 1680
    private val red = Color.rgb(150, 25, 20)
    private val paper = Color.rgb(222, 218, 210)

    private fun page(ground: Int, draw: Canvas.(Paint) -> Unit): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply { drawColor(ground); draw(Paint(Paint.ANTI_ALIAS_FLAG)) }
    }

    private fun Canvas.words(paint: Paint) {
        paint.color = Color.rgb(40, 40, 45); paint.textSize = 30f; paint.shader = null
        for (line in 0 until 30) drawText("Made-up words on line $line, and a few more of them", 90f, 160f + line * 46f, paint)
    }

    /** A sheet whose sides bow in, with a worn corner at the top right, on red cloth. */
    private fun curvedSheet(ground: Int = red) = page(ground) { paint ->
        paint.color = paper
        drawPath(Path().apply {
            moveTo(4f, 10f); quadTo(w / 2f, 2f, w - 60f, 0f); quadTo(w - 20f, 4f, w - 16f, 70f); quadTo(w - 30f, h / 2f, w.toFloat(), h.toFloat())
            quadTo(w / 2f, h - 14f, 22f, h.toFloat()); quadTo(26f, h / 2f, 4f, 10f); close()
        }, paint)
        words(paint)
    }

    private fun Bitmap.dots() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    private fun Bitmap.count(near: (Int) -> Boolean) = dots().count(near)
    private fun isRed(c: Int) = Color.red(c) - Color.green(c) > 60
    private fun isInk(c: Int) = Color.red(c) < 90 && abs(Color.red(c) - Color.green(c)) < 15

    private fun assertUntouched(page: Bitmap) {
        val before = page.dots()
        assertTrue("nothing may change", before.contentEquals(PageRim.clean(page).dots()))
    }

    @Test fun theClothRoundACurvedSheetIsGoneAndTheWordsStay() {
        val before = curvedSheet()
        val ink = before.count(::isInk)
        assertTrue("the scene has cloth in it", before.count(::isRed) > 20_000)
        val after = PageRim.clean(before)
        File("build/screenshots").apply { mkdirs() }.resolve("page-rim.png").outputStream().use { after.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals("cloth left", 0, after.count(::isRed))
        assertEquals("every word is as it was", ink, after.count(::isInk))
        for ((x, y) in listOf(2 to h / 2, w - 3 to h / 2, w - 4 to 4, w / 2 to h - 3)) {
            val c = after.getPixel(x, y)
            assertTrue("paper at $x,$y: ${Integer.toHexString(c)}", abs(Color.red(c) - 222) < 8 && abs(Color.blue(c) - 210) < 8)
        }
    }

    @Test fun aDarkTableGoesToo() {
        val after = PageRim.clean(curvedSheet(Color.rgb(45, 40, 38)))
        for ((x, y) in listOf(2 to h / 2, w - 3 to h / 2, w - 4 to 4)) assertTrue("at $x,$y", Color.red(after.getPixel(x, y)) > 200)
    }

    @Test fun aPageThatFillsThePictureStays() = assertUntouched(page(paper) { words(it) })

    @Test fun aPictureThatRunsToTheEdgeStays() = assertUntouched(page(paper) { paint ->
        words(paint); paint.color = red; drawRect(700f, 0f, w.toFloat(), 500f, paint)
    })

    @Test fun aPrintedBarAlongASideStays() = assertUntouched(page(paper) { paint ->
        words(paint); paint.color = red; drawRect(0f, 0f, w.toFloat(), 30f, paint)
    })

    @Test fun writingThatRunsToTheEdgeStays() = assertUntouched(page(paper) { paint ->
        words(paint)
        paint.strokeWidth = 7f
        for (i in 0..8) drawLine(w - 200f, 300f + i * 90f, w.toFloat(), 280f + i * 90f, paint)
        paint.textSize = 60f
        for (i in 0..8) drawText("Long line", w - 180f, 340f + i * 90f, paint)
    })

    @Test fun theSoftShadowInABooksFoldStays() = assertUntouched(page(paper) { paint ->
        paint.shader = LinearGradient(0f, 0f, 130f, 0f, Color.rgb(60, 58, 55), paper, Shader.TileMode.CLAMP)
        drawRect(0f, 0f, 130f, h.toFloat(), paint)
        words(paint)
    })

    @Test fun aDarkPageStays() = assertUntouched(page(Color.rgb(30, 30, 40)) { paint ->
        paint.color = Color.WHITE; paint.textSize = 40f
        for (i in 0..20) drawText("White words on a dark page", 100f, 200f + i * 60f, paint)
    })
}
