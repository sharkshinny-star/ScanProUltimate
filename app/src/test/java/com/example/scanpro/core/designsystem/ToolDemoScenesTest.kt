package com.example.scanpro.core.designsystem

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.scenes.DemoScene
import com.example.scanpro.core.designsystem.scenes.ToolDemo
import com.example.scanpro.core.designsystem.scenes.toolDemoScene
import com.example.scanpro.feature.tools.ALL_TOOLS
import com.example.scanpro.feature.tools.QR_GENERATOR_ID
import com.example.scanpro.feature.tools.VIEWER_TOOL
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every tool's animation, drawn at the size of the "How it works" card on a 360 dp phone: never blank, and it moves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class ToolDemoScenesTest {
    @get:Rule val rule = createComposeRule()

    private var tool by mutableStateOf("merge")
    private var at by mutableFloatStateOf(0f)
    private var dark by mutableStateOf(false)

    private fun frame(id: String, t: Float): IntArray {
        tool = id
        at = t
        rule.waitForIdle()
        val b = rule.onNodeWithTag("scene").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    }

    /** How much of the picture differs, 0 to 1, by more than a shade of shadow. */
    private fun changed(a: IntArray, b: IntArray, shade: Int = 24): Float = a.indices.count { i ->
        maxOf(
            kotlin.math.abs((a[i] shr 16 and 255) - (b[i] shr 16 and 255)),
            kotlin.math.abs((a[i] shr 8 and 255) - (b[i] shr 8 and 255)),
            kotlin.math.abs((a[i] and 255) - (b[i] and 255))
        ) > shade
    }.toFloat() / a.size

    @Test fun everySceneIsDrawnAndMovesInLightAndDark() {
        rule.setContent {
            // Inspection mode holds the clock, so the scene is drawn at the time asked for.
            CompositionLocalProvider(LocalInspectionMode provides true) {
                ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                    Box(Modifier.requiredSize(296.dp, 160.dp).testTag("scene").background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                        key(tool) { (toolDemoScene(tool) ?: DemoScene(1_000) {}).let { ToolDemo(it, Modifier.requiredSize(296.dp, 160.dp), stillAt = at) } }
                    }
                }
            }
        }
        val ids = ALL_TOOLS.map { it.id } - setOf(QR_GENERATOR_ID, VIEWER_TOOL.id) + listOf("watermark", "add_image", "insert_pages")
        val bad = mutableListOf<String>()
        for (inDark in listOf(false, true)) {
            dark = inDark
            // The bare desk with nothing on it.
            val empty = frame("no such tool", 0f)
            for (id in ids) {
                val frames = TIMES.map { frame(id, it) }
                frames.forEachIndexed { i, f -> if (changed(empty, f, shade = 6) < 0.03f) bad += "$id dark=$inDark is blank at ${TIMES[i]}" }
                val moved = frames.indices.maxOf { i -> frames.maxOf { changed(frames[i], it) } }
                if (moved < 0.005f) bad += "$id dark=$inDark does not move ($moved)"
            }
        }
        assertEquals("scenes that are blank or stand still", emptyList<String>(), bad)
    }

    private companion object {
        val TIMES = listOf(0.16f, 0.38f, 0.62f, 0.86f)
    }
}
