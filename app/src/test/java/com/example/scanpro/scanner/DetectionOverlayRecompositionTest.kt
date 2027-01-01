package com.example.scanpro.scanner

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
}
