package com.example.scanpro.core.designsystem

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.scenes.DemoScene
import com.example.scanpro.core.designsystem.scenes.ToolDemo
import com.example.scanpro.core.designsystem.scenes.toolDemoScene
import com.example.scanpro.core.designsystem.scenes.translateDemoWords
import com.example.scanpro.feature.tools.ALL_TOOLS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How a tool's demonstration ends its loop (F935), whose words it translates into (F939), and when it plays (F940). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class ToolDemoPlayTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun pixels(): IntArray {
        val b = rule.onNodeWithTag("card").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    }

    /** The end of the loop on a card of a strong colour: a rectangle painted over the scene would cover the card. */
    @Test fun noSceneIsPaintedOverAtTheEndOfItsLoop() {
        var id by mutableStateOf("none")
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                ScanProTheme {
                    Box(Modifier.requiredSize(296.dp, 160.dp).testTag("card").background(Color.Magenta)) {
                        key(id) { ToolDemo(toolDemoScene(id) ?: DemoScene(1_000) {}, Modifier.requiredSize(296.dp, 160.dp), stillAt = 0.988f) }
                    }
                }
            }
        }
        val desk = pixels()
        val covered = ALL_TOOLS.map { it.id }.filter { toolDemoScene(it) != null }.mapNotNull { tool ->
            id = tool
            rule.waitForIdle()
            val now = pixels()
            val same = now.indices.count { now[it] == desk[it] }.toFloat() / now.size
            "$tool $same".takeIf { same < 0.3f }
        }
        assertEquals("scenes painted over", emptyList<String>(), covered)
    }

    @Test fun aSceneThatDoesNotEndAsItBeganFadesOutAndIn() {
        val merge = toolDemoScene("merge")!!
        assertEquals(listOf(0f, 1f, 1f, 0f), listOf(0f, 0.04f, 0.9f, 0.99f).map { merge.alphaAt(it) })
        val crop = toolDemoScene("crop_img")!!
        assertEquals("its own end is its beginning", 1f, crop.alphaAt(0.99f), 0f)
    }

    @Test fun theWordsAreInTheAppsLanguage() {
        assertEquals("नमस्ते", translateDemoWords("en").first())
        assertEquals(translateDemoWords("en"), translateDemoWords("hi"))
        val scripts = mapOf("te" to 0x0C00..0x0C7F, "ta" to 0x0B80..0x0BFF, "kn" to 0x0C80..0x0CFF, "ml" to 0x0D00..0x0D7F, "hi" to 0x0900..0x097F)
        for ((language, block) in scripts) {
            val words = translateDemoWords(language)
            assertEquals(4, words.size)
            assertTrue("$language: $words", words.all { word -> word.all { it.code in block || it == ' ' } })
        }
    }

    private lateinit var scroll: ScrollState

    /** Merge's demonstration on a page, [above] high of other things before it. */
    private fun play(above: Int = 0) {
        rule.mainClock.autoAdvance = false
        scroll = ScrollState(0)
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides true) {
                ScanProTheme {
                    Column(Modifier.requiredSize(360.dp, 600.dp).verticalScroll(scroll)) {
                        Spacer(Modifier.height(above.dp))
                        Box(Modifier.requiredSize(296.dp, 160.dp).testTag("card").background(Color.White)) {
                            ToolDemo(toolDemoScene("merge")!!, Modifier.requiredSize(296.dp, 160.dp).testTag("demo"))
                        }
                    }
                }
            }
        }
    }

    private fun after(millis: Long): Int { rule.mainClock.advanceTimeBy(millis); return pixels().contentHashCode() }

    @Test fun itPlaysThreeTimesThenRestsUntilItIsTapped() {
        play()
        assertNotEquals("it moves", after(1_500), after(500))
        assertNotEquals("still playing in the third loop", after(9_500), after(500))
        val rest = after(6_000)
        assertEquals("at rest", rest, after(700))
        assertEquals("at rest", rest, after(3_300))
        rule.onNodeWithTag("demo").performClick()
        rule.waitForIdle()
        assertNotEquals("a tap plays it again", rest, after(1_500))
    }

    @Test fun itWaitsUntilItIsSeen() {
        play(above = 700)
        rule.mainClock.advanceTimeBy(30_000)
        rule.runOnIdle { scroll.dispatchRawDelta(10_000f) }
        assertNotEquals("it plays from the start once scrolled to", after(1_500), after(500))
    }

    @Test fun inBatterySaverItStandsStill() {
        shadowOf(context.getSystemService(Context.POWER_SERVICE) as PowerManager).setIsPowerSaveMode(true)
        play()
        assertEquals(after(1_000), after(700))
    }
}
