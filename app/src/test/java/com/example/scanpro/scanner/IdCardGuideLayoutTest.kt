package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.scanner.ui.IdCardFrame
import com.example.scanpro.scanner.ui.IdCardKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What one render of the guide measured: the kept window, the passport's band label (null for a card) and the area. */
private data class GuideShot(val window: Rect, val band: Rect?, val area: Rect)

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.renderGuide(
    widthDp: Int, heightDp: Int, kind: IdCardKind, label: String = "Photo page", motion: Boolean = true, name: String? = null
): GuideShot {
    var areaBounds = Rect.Zero
    setContent {
        CompositionLocalProvider(LocalMotionEnabled provides motion) {
            MaterialTheme {
                Box(
                    Modifier.size(widthDp.dp, heightDp.dp)
                        .background(Brush.verticalGradient(listOf(Color(0xFF8A9BB0), Color(0xFFC9B79A))))
                        .testTag("idGuideArea")
                        .onGloballyPositioned { areaBounds = it.boundsInRoot() },
                    contentAlignment = Alignment.TopStart
                ) { IdCardFrame(label = label, kind = kind) }
            }
        }
    }
    waitForIdle()
    val window = onNodeWithTag("idGuideWindow").fetchSemanticsNode().boundsInRoot
    val band = onAllNodes(androidx.compose.ui.test.hasTestTag("idPassportBand")).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    if (name != null && System.getProperty("scanpro.screenshots") == "true") {
        val bitmap = onNodeWithTag("idGuideArea").captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    return GuideShot(window, band, areaBounds)
}

/** Every kind in a portrait phone, a landscape phone and a small window. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w900dp-h900dp-xxhdpi")
internal class IdCardGuideSizesTest(private val kind: IdCardKind, private val widthDp: Int, private val heightDp: Int) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}x{2}")
        fun params(): List<Array<Any>> = IdCardKind.entries.flatMap { kind ->
            listOf(360 to 640, 411 to 700, 640 to 360, 360 to 260).map { (w, h) -> arrayOf<Any>(kind, w, h) }
        }
    }

    @get:Rule val rule = createComposeRule()

    @Test fun theGuideFitsTheViewfinderAndKeepsItsShape() {
        val s = rule.renderGuide(widthDp, heightDp, kind)
        val facing = s.window.height * kind.aboveShare
        assertTrue("window ${s.window} inside area ${s.area}", s.window.left >= -1f && s.window.right <= s.area.right + 1f && s.window.bottom <= s.area.bottom + 1f)
        assertTrue("facing page starts inside the area (${s.window.top - facing})", s.window.top - facing >= -1f)
        assertEquals("the window keeps its shape", kind.heightRatio, s.window.height / s.window.width, 0.01f)
        val most = if (kind == IdCardKind.PASSPORT) 0.92f else 0.72f
        assertTrue("the guide is at most ${(most * 100).toInt()}% of the height", (s.window.height + facing) <= s.area.height * most + 2f)
    }

    /** F1009: the words stand beside the card, never on it. */
    @Test fun theLabelKeepsOffTheCard() {
        val s = rule.renderGuide(widthDp, heightDp, kind, label = "Front · 1 of 2")
        val label = rule.onNodeWithTag("idGuideLabel").fetchSemanticsNode().boundsInRoot
        assertTrue("label $label clear of window ${s.window}", label.bottom <= s.window.top + 1f || label.top >= s.window.bottom - 1f)
        assertTrue("label $label inside area ${s.area}", label.top >= s.area.top - 1f && label.bottom <= s.area.bottom + 1f && label.left >= s.area.left - 1f && label.right <= s.area.right + 1f)
    }

    @Test fun onlyThePassportHasTheBandAndItStaysInsideTheWindowsBottomQuarter() {
        val s = rule.renderGuide(widthDp, heightDp, kind)
        val band = s.band
        if (kind != IdCardKind.PASSPORT) {
            assertEquals("a card has no band", null, band)
            return
        }
        band!!
        assertTrue("band $band inside window ${s.window}", band.left >= s.window.left - 1f && band.right <= s.window.right + 1f && band.top >= s.window.top - 1f && band.bottom <= s.window.bottom + 1f)
        assertTrue("band $band is in the bottom quarter of ${s.window}", band.top >= s.window.top + s.window.height * 0.70f)
        assertTrue("band $band is a bounded size", band.height <= s.window.height * 0.25f && band.width <= s.window.width)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w900dp-h900dp-xxhdpi")
class IdCardGuideBehaviourTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theBandLabelIsTheTwoLinesOfLettersText() {
        rule.renderGuide(360, 640, IdCardKind.PASSPORT)
        rule.onNodeWithText("Two lines of letters here").assertExists()
    }

    @Test fun movingBetweenKindsMorphsAndSettlesOnTheNewShape() {
        var kind by mutableStateOf(IdCardKind.BOTH_SIDES)
        rule.setContent {
            MaterialTheme { Box(Modifier.size(360.dp, 640.dp)) { IdCardFrame("Front · 1 of 2", kind) } }
        }
        rule.waitForIdle()
        val card = rule.onNodeWithTag("idGuideWindow").fetchSemanticsNode().boundsInRoot
        kind = IdCardKind.PASSPORT
        rule.waitForIdle()
        val passport = rule.onNodeWithTag("idGuideWindow").fetchSemanticsNode().boundsInRoot
        assertEquals(IdCardKind.PASSPORT.heightRatio, passport.height / passport.width, 0.01f)
        assertTrue("the window moved down to make room for the facing page: $card to $passport", passport.top > card.top)
        kind = IdCardKind.ONE_SIDE
        rule.waitForIdle()
        val back = rule.onNodeWithTag("idGuideWindow").fetchSemanticsNode().boundsInRoot
        assertEquals(card.top, back.top, 1f)
        assertEquals(card.height, back.height, 1f)
    }

    /** The window's shape [frames] frames after the kind changes from Both sides to Passport. */
    private fun ratioAfterSwitch(motion: Boolean, frames: Int): Float {
        var kind by mutableStateOf(IdCardKind.BOTH_SIDES)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motion) {
                MaterialTheme { Box(Modifier.size(360.dp, 640.dp)) { IdCardFrame("Front", kind) } }
            }
        }
        repeat(30) { rule.mainClock.advanceTimeByFrame() }
        rule.runOnIdle { kind = IdCardKind.PASSPORT }
        repeat(frames) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
        val window = rule.onNodeWithTag("idGuideWindow").fetchSemanticsNode().boundsInRoot
        return window.height / window.width
    }

    @Test fun withAnimationsOffTheGuideSnapsAtOnce() {
        // A few frames, far fewer than a spring needs to settle: a snap is there already.
        assertEquals(IdCardKind.PASSPORT.heightRatio, ratioAfterSwitch(motion = false, frames = 6), 0.001f)
    }

    @Test fun withAnimationsOnTheGuideMorphsOverSeveralFrames() {
        val early = ratioAfterSwitch(motion = true, frames = 3)
        assertTrue("still on its way after 3 frames: $early", early < IdCardKind.PASSPORT.heightRatio - 0.003f)
    }

    // Pictures for a person to look at: written only with -Pscanpro.screenshots=true.
    @Test fun picturePassportPortrait() { rule.renderGuide(360, 640, IdCardKind.PASSPORT, name = "idguide_passport_portrait") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w900dp-h900dp-xxhdpi")
class IdCardGuideLandscapePictureTest {
    @get:Rule val rule = createComposeRule()
    @Test fun picturePassportLandscape() { rule.renderGuide(640, 360, IdCardKind.PASSPORT, name = "idguide_passport_landscape") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w900dp-h900dp-xxhdpi")
class IdCardGuideAddPagePictureTest {
    @get:Rule val rule = createComposeRule()
    @Test fun pictureAddPageLabel() { rule.renderGuide(360, 640, IdCardKind.PASSPORT, label = "Add page · 2 of 4", name = "idguide_passport_add_page") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w900dp-h900dp-xxhdpi")
class IdCardGuideCardPictureTest {
    @get:Rule val rule = createComposeRule()
    @Test fun pictureCardPortrait() { rule.renderGuide(360, 640, IdCardKind.BOTH_SIDES, label = "Front · 1 of 2", name = "idguide_card_portrait") }
}
