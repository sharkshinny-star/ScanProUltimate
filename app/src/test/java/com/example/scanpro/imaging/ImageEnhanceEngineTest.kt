package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Enhance photo (P3-1): looks go through the scanner's filter step, then Rotate and Mirror; nothing else changes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ImageEnhanceEngineTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    /** 40 x 20, left half red and right half blue. */
    private fun halves(alpha: Boolean = false): Bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply {
        setHasAlpha(alpha)
        for (y in 0 until 20) for (x in 0 until 40) setPixel(x, y, if (alpha && x < 20) Color.TRANSPARENT else if (x < 20) Color.RED else Color.BLUE)
    }

    private val noLook: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = { _, _, _, _ -> error("no filter expected") }

    @Test fun nothingChosenReturnsTheSourceItself() {
        val source = halves()
        val config = ImageEnhanceConfig(look = ImageLook.ORIGINAL)
        assertFalse(config.changesAnything)
        assertSame(source, ImageToolsEngine.applyEnhance(source, config, noLook))
    }

    @Test fun rotateSwapsTheSidesAndTurnsClockwise() {
        val out = ImageToolsEngine.applyEnhance(halves(), ImageEnhanceConfig(look = ImageLook.ORIGINAL, rotation = 90), noLook)
        assertEquals(20, out.width)
        assertEquals(40, out.height)
        // Turned clockwise, the red left half becomes the top.
        assertEquals(Color.RED, out.getPixel(10, 5))
        assertEquals(Color.BLUE, out.getPixel(10, 35))
    }

    @Test fun mirrorSwapsLeftAndRight() {
        val out = ImageToolsEngine.applyEnhance(halves(), ImageEnhanceConfig(look = ImageLook.ORIGINAL, flipHorizontal = true), noLook)
        assertEquals(40, out.width)
        assertEquals(Color.BLUE, out.getPixel(5, 10))
        assertEquals(Color.RED, out.getPixel(35, 10))
    }

    @Test fun aLookUsesTheScannerFilterOnWhiteAndKeepsTheSize() {
        var seen: Triple<PageFilter, PageAdjustments, Int>? = null
        var firstPixel = 0
        val look: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = { b, f, a, limit ->
            seen = Triple(f, a, limit); firstPixel = b.getPixel(0, 0); b.copy(Bitmap.Config.ARGB_8888, true)
        }
        val source = halves(alpha = true)
        val out = ImageToolsEngine.applyEnhance(source, ImageEnhanceConfig(look = ImageLook.BW, removeShadows = true), look)
        assertEquals(40 to 20, out.width to out.height)
        assertNotNull(seen)
        val (filter, adjustments, limit) = seen!!
        assertEquals(PageFilter.BW, filter)
        assertTrue(adjustments.removeShadows && adjustments.enhance)
        assertTrue(limit >= 2200)
        assertEquals("see-through pixels are laid on white", Color.WHITE, firstPixel)
        assertEquals("the source is left as it was", Color.TRANSPARENT, source.getPixel(0, 0))
    }

    @Test fun theToolWritesANewTurnedPictureInItsOwnFormat() = runBlocking {
        val dir = File(app.cacheDir, "enhance_${System.nanoTime()}").apply { mkdirs() }
        val input = File(dir, "photo.png").apply { outputStream().use { halves().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val outDir = File(dir, "out")
        val result = ImageToolsEngine.enhanceImage(app, Uri.fromFile(input), ImageEnhanceConfig(look = ImageLook.ORIGINAL, rotation = 270), outDir)
        val written = BitmapFactory.decodeFile(result.outputFile.absolutePath)
        assertEquals("png", result.outputFile.extension)
        assertEquals(20 to 40, written.width to written.height)
        assertEquals("anticlockwise, the red left half becomes the bottom", Color.RED, written.getPixel(10, 35))
        assertTrue("the original is kept", input.exists())
        dir.deleteRecursively()
        Unit
    }
}
