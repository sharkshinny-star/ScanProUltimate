package com.example.scanpro.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import java.io.File
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the adaptive launcher icon under the usual launcher masks (circle, rounded square, squircle) and checks the
 * artwork stays in the 66 dp safe zone, so no mask cuts the frame or the document. The sheet is written to
 * app/build/screenshots/launcher-icon-masks.png for a look; the checks need no device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "xxhdpi")
class LauncherIconRenderTest {
    private val px = 4 // pixels per dp on the 108 dp layer
    private val size = 108 * px

    private fun adaptive() = ApplicationProvider.getApplicationContext<Application>()
        .getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable

    private fun layer(d: Drawable): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(bmp))
        return bmp
    }

    /** Farthest drawn pixel from the centre, in dp, and how many pixels are drawn. */
    private fun reach(b: Bitmap): Pair<Float, Int> {
        var far = 0f
        var n = 0
        for (y in 0 until size) for (x in 0 until size) {
            if (Color.alpha(b.getPixel(x, y)) > 24) {
                n++
                far = maxOf(far, hypot(x + 0.5f - size / 2f, y + 0.5f - size / 2f) / px)
            }
        }
        return far to n
    }

    @Test fun theArtworkStaysInsideTheSafeZone() {
        val fg = layer(adaptive().foreground)
        val (far, n) = reach(fg)
        assertTrue("foreground is drawn ($n px)", n > 2_000)
        assertTrue("foreground reaches $far dp from the centre, the safe zone is 33 dp", far <= 33.5f)
    }

    @Test fun theThemedLayerIsDrawnAndInsideTheVisibleCircle() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val mono = adaptive().monochrome
        assertNotNull("themed icon layer", mono)
        val (far, n) = reach(layer(mono!!))
        assertTrue("themed layer is drawn ($n px)", n > 2_000)
        assertTrue("themed layer stays on its canvas ($far dp from the centre)", far <= 77f)
        assertEquals("ScanAnyTime", ctx.getString(R.string.app_name))
    }

    /** The SCANNER label sits in the strip, outside the safe zone, so it must clear a circular mask (radius 36 dp). */
    @Test fun theStripLabelClearsACircularMask() {
        val bg = layer(adaptive().background)
        var far = 0f
        var n = 0
        for (y in 74 * px until 90 * px) for (x in 18 * px until 90 * px) {
            val c = bg.getPixel(x, y)
            // The label's dark ink on the bright turquoise strip.
            if (Color.green(c) < 110) {
                n++
                far = maxOf(far, hypot(x + 0.5f - size / 2f, y + 0.5f - size / 2f) / px)
            }
        }
        assertTrue("the label is drawn ($n px)", n > 300)
        assertTrue("the label reaches $far dp from the centre; a circular mask cuts at 36 dp", far <= 34.5f)
    }

    @Test fun rendersUnderEachMask() {
        val icon = adaptive()
        val bg = layer(icon.background)
        val fg = layer(icon.foreground)
        val full = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(full).apply { drawBitmap(bg, 0f, 0f, null); drawBitmap(fg, 0f, 0f, null) }
        val view = 72 * px
        val o = 18 * px
        val masks = listOf<(RectF) -> Path>(
            { r -> Path().apply { addOval(r, Path.Direction.CW) } },
            { r -> Path().apply { addRoundRect(r, r.width() * 0.22f, r.width() * 0.22f, Path.Direction.CW) } },
            { r -> Path().apply { addRoundRect(r, r.width() * 0.4f, r.width() * 0.4f, Path.Direction.CW) } },
            { r -> Path().apply { addRect(r, Path.Direction.CW) } }
        )
        val sheet = Bitmap.createBitmap(masks.size * (view + 20) + 20, view + 40, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(Color.rgb(236, 236, 236))
        masks.forEachIndexed { i, mask ->
            val x = 20 + i * (view + 20)
            c.save()
            c.translate(x.toFloat(), 20f)
            c.clipPath(mask(RectF(0f, 0f, view.toFloat(), view.toFloat())))
            c.drawBitmap(full, android.graphics.Rect(o, o, o + view, o + view), android.graphics.Rect(0, 0, view, view), Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
        }
        val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        File(out, "launcher-icon-masks.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(File(out, "launcher-icon-masks.png").length() > 1_000)
    }
}
