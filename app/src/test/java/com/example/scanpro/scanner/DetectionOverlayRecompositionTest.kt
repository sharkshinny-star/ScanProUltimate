package com.example.scanpro.scanner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.example.scanpro.model.NormalizedPoint
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.foundation.background
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.example.scanpro.model.CropQuad
import com.example.scanpro.scanner.ui.BookSplitGuide
import com.example.scanpro.scanner.ui.DocumentBoundaryOverlay
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PLAN-perf-2: the camera screen held the live detection result and passed it by value to the page outline and the
 * book guide, so every new result recomposed the whole screen. Both now take a lambda read while drawing; a host that
 * passes it that way must not recompose when the detection changes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class DetectionOverlayRecompositionTest {
    @get:Rule
    val compose = createComposeRule()

    private fun result(width: Int, dark: Boolean) = DocumentDetection(
        quad = CropQuad(),
        confidence = 0.9f,
        blurScore = 200.0,
        brightness = if (dark) 20.0 else 140.0,
        frameWidth = width,
        frameHeight = 960,
        guidance = if (dark) Guidance.MORE_LIGHT else Guidance.HOLD_STEADY
    )

    @Test
    fun newDetectionDoesNotRecomposeTheHost() {
        var detection by mutableStateOf<DocumentDetection?>(null)
        var hostCompositions = 0
        compose.setContent {
            SideEffect { hostCompositions++ }
            Box(Modifier.fillMaxSize()) {
                DocumentBoundaryOverlay(detection = { detection }, quad = { CropQuad() }, stable = false)
                BookSplitGuide(detection = { detection }, quad = { CropQuad() }, accent = Color.Green, leftFirst = true)
            }
        }
        compose.waitForIdle()
        val before = hostCompositions
        listOf(result(1280, false), result(1280, true), result(960, false), null).forEach {
            detection = it
            compose.waitForIdle()
        }
        assertEquals(before, hostCompositions)
    }

    /** F1043: the outline glides to a new place and fades away when the page is gone, and the screen comes to rest after both. */
    @Test
    fun theOutlineFollowsThePageAndGoesWithIt() {
        fun page(left: Float) = CropQuad(NormalizedPoint(left, 0.3f), NormalizedPoint(left + 0.4f, 0.3f), NormalizedPoint(left + 0.4f, 0.7f), NormalizedPoint(left, 0.7f))
        var shown by mutableStateOf<CropQuad?>(page(0.1f))
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color.Black).testTag("camera")) {
                DocumentBoundaryOverlay(detection = { result(720, false) }, quad = { shown }, stable = false)
            }
        }
        /** Whether the middle line is tinted this share of the way across (the frame is as wide as the screen). */
        fun tinted(x: Float): Boolean {
            compose.waitForIdle()
            val picture = compose.onNodeWithTag("camera").captureToImage()
            return picture.toPixelMap()[(picture.width * x).toInt(), picture.height / 2].blue > 0.1f
        }
        assertTrue(tinted(0.2f) && !tinted(0.52f))
        shown = page(0.15f)
        assertTrue(tinted(0.52f) && !tinted(0.12f))
        shown = null
        assertFalse(tinted(0.3f))
    }
}
