package com.example.scanpro.core.designsystem

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.scanpro.core.designsystem.scenes.HeaderScene
import com.example.scanpro.core.designsystem.scenes.STILL_FALLBACK
import com.example.scanpro.core.designsystem.scenes.ScenePalette
import com.example.scanpro.core.designsystem.scenes.art
import com.example.scanpro.core.designsystem.scenes.header.SceneScratch
import com.example.scanpro.core.designsystem.scenes.header.drawHeaderArt
import com.example.scanpro.core.designsystem.scenes.scene
import com.example.scanpro.core.designsystem.scenes.sceneAlpha
import com.example.scanpro.core.designsystem.scenes.stillPoint
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.example.scanpro.core.designsystem.scenes.header.ScenePalette as ArtPalette

/**
 * Battery Saver (or animations off): the scene in Home's header stands whole in the middle of its strip. It used to stand
 * half-way through its pass, which on a phone cut the auto off at the edge (the owner's report).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class HeaderSceneStillTest {
    @get:Rule val rule = createComposeRule()

    private val u = 128   // HOME_SCENE_STRIP_HEIGHT (64 dp) at density 2

    /** First and last column with something solid in it, as shares of the width; the faint road does not count. */
    private fun drawnAcross(scene: HeaderScene, p: Float, width: Int, mirrored: Boolean, banner: TextLayoutResult): Pair<Float, Float> {
        val image = ImageBitmap(width, u)
        val palette = ScenePalette(Color.Black, Color.DarkGray, Color(0xFF3355DD), Color.White, night = false)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), u.toFloat())) {
            val art = scene.art
            if (art == null) scene(scene, p, mirrored, 7, palette, banner)
            else scale(if (mirrored) -1f else 1f, 1f, Offset(size.width / 2f, 0f)) {
                drawHeaderArt(art, p, ArtPalette(palette.ink, palette.soft, palette.brand, palette.paper), SceneScratch())
            }
        }
        val pixels = image.toPixelMap()
        val used = (0 until width).filter { x -> (0 until u).count { y -> pixels[x, y].alpha > 0.5f } >= 2 }
        return used.first() / width.toFloat() to used.last() / width.toFloat()
    }

    @Test fun theStillSceneIsWholeAndInTheMiddle() {
        lateinit var banner: TextLayoutResult
        rule.setContent { banner = rememberTextMeasurer().measure("ScanAnyTime") }
        rule.waitForIdle()
        // The strip beside the name and buttons on phones of 320, 360 and 411 dp, and on a small tablet.
        for (dp in listOf(96, 130, 180, 370)) {
            val width = dp * 2
            assertNotNull("the fallback fits $dp dp", stillPoint(STILL_FALLBACK, width.toFloat(), u.toFloat()))
            for (scene in HeaderScene.entries) for (mirrored in listOf(false, true)) {
                val p = stillPoint(scene, width.toFloat(), u.toFloat()) ?: continue
                assertTrue("$scene is not fading at $p", sceneAlpha(p) == 1f)
                val (from, to) = drawnAcross(scene, p, width, mirrored, banner)
                assertTrue("$scene in $dp dp (mirrored $mirrored) is cut: $from to $to", from > 0.005f && to < 0.99f)
                assertTrue("$scene in $dp dp (mirrored $mirrored) is off to one side: $from to $to", (from + to) / 2f in 0.33f..0.67f)
            }
        }
    }
}
