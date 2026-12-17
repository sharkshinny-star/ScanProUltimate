package com.example.scanpro.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.feature.tools.ALL_TOOLS
import com.example.scanpro.feature.tools.ToolIntroDialog
import com.example.scanpro.feature.tools.toolIntro
import com.example.scanpro.scanner.ui.ScanIntroDialog
import com.example.scanpro.scanner.ui.BookSplitGuide
import com.example.scanpro.core.designsystem.renderSampleScanBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onRoot
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F146: renders the first-time introductions with Robolectric's native graphics, in light and dark. Each test fails
 * if a dialog throws while composing, measuring or drawing, or if its buttons don't do what they say; the images land
 * in app/build/screenshots for a person to look at (no golden images, as in [ColourThemeScreenshotTest]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class IntroductionsScreenshotTest {
    @get:Rule
    val compose = createComposeRule()


    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun captureDialog(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun toolIntroduction(id: String, dark: Boolean): List<String> {
        val tool = ALL_TOOLS.first { it.id == id }
        val events = mutableListOf<String>()
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                ToolIntroDialog(tool, toolIntro(id)!!, onContinue = { events += "continue" }, onCancel = { events += "cancel" })
            }
        }
        // One short line under the picture: the step list was dropped (owner: shorter text).
        compose.onNodeWithText(text(tool.title)).assertExists()
        compose.onNodeWithText(text(R.string.hint_tool_step_pick_pdfs)).assertDoesNotExist()
        captureDialog("intro_tool_${id}_${if (dark) "dark" else "light"}")
        return events
    }

    @Test
    fun mergeIntroductionLightContinuesToThePicker() {
        val events = toolIntroduction("merge", dark = false)
        compose.onNodeWithText(text(R.string.common_continue)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("continue"), events)
    }

    @Test
    fun mergeIntroductionDarkCancels() {
        val events = toolIntroduction("merge", dark = true)
        compose.onNodeWithText(text(R.string.common_cancel)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("cancel"), events)
    }

    @Test
    fun cameraIdCardIntroductionStartsWithOneTapAndShowsOneSentence() {
        var started = false
        compose.setContent { ScanProTheme { ScanIntroDialog(ScanMode.ID_CARD) { started = true } } }
        compose.onNodeWithText(text(R.string.scan_idcard_intro_title)).assertExists()
        // The first sentence only, and no "Don't remind me again" box: the introduction shows once by itself.
        compose.onNodeWithText(com.example.scanpro.core.designsystem.firstSentence(text(R.string.intro_idcard_body))).assertExists()
        compose.onNodeWithText(text(R.string.intro_idcard_body)).assertDoesNotExist()
        captureDialog("intro_camera_idcard_light")
        compose.onNodeWithText(text(R.string.scan_book_intro_start)).performClick()
        compose.waitForIdle()
        assertEquals(true, started)
    }

    @Test
    fun firstSentenceEndsAtTheFirstFullStopInEveryScript() {
        val first = { text: String -> com.example.scanpro.core.designsystem.firstSentence(text) }
        assertEquals("Lay the page flat.", first("Lay the page flat. ScanAnyTime finds the edges."))
        assertEquals("पेज को समतल रखें।", first("पेज को समतल रखें। ScanAnyTime किनारे ढूँढता है।"))
        assertEquals("Version 4.2 is here.", first("Version 4.2 is here. More below."))
        assertEquals("No full stop", first("No full stop"))
        assertEquals("One sentence.", first("One sentence."))
    }

    @Test
    fun cameraBookIntroductionDark() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.DARK) { ScanIntroDialog(ScanMode.BOOK) { } } }
        compose.onNodeWithText(text(R.string.scan_book_intro_title)).assertExists()
        captureDialog("intro_camera_book_dark")
    }

    @Test
    fun cameraDocumentIntroductionTryNowRunsTheSample() {
        val events = mutableListOf<String>()
        compose.setContent {
            ScanProTheme { ScanIntroDialog(ScanMode.DOCUMENT, onTry = { events += "try" }) { events += "start" } }
        }
        compose.onNodeWithText(text(R.string.intro_doc_title)).assertExists()
        captureDialog("intro_camera_document_light")
        compose.onNodeWithText(text(R.string.intro_doc_try)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("try"), events)
    }

    @Test
    fun cameraDocumentIntroductionDarkSkips() {
        val events = mutableListOf<String>()
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.DARK) {
                ScanIntroDialog(ScanMode.DOCUMENT, onTry = { events += "try" }) { events += "start" }
            }
        }
        captureDialog("intro_camera_document_dark")
        compose.onNodeWithText(text(R.string.hint_skip)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("start"), events)
    }

    @Test
    fun cameraBookIntroductionLight() {
        compose.setContent { ScanProTheme { ScanIntroDialog(ScanMode.BOOK) { } } }
        compose.onNodeWithText(text(R.string.intro_book_body)).assertExists()
        captureDialog("intro_camera_book_light")
    }

    /** The viewfinder's book guide, over a dark stand-in for the camera preview (CameraX does not render here). */
    @Test
    fun bookSplitGuideSwapsTheLetters() {
        var leftFirst by mutableStateOf(true)
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(Color(0xFF3B3F45))) {
                    BookSplitGuide(detection = { null }, quad = { null }, accent = Color(0xFF3DDC97), leftFirst = leftFirst)
                }
            }
        }
        captureRoot("intro_viewfinder_book_ab")
        leftFirst = false
        compose.waitForIdle()
        captureRoot("intro_viewfinder_book_ba")
    }

    /** The sample page "Try now" scans, as the bitmap it writes for the review. */
    @Test
    fun sampleScanBitmapIsAFullSizePage() {
        val bitmap = renderSampleScanBitmap(750, 1000)
        assertEquals(750, bitmap.width)
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "intro_sample_scan.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun welcomeWalkthrough(dark: Boolean) {
        var started = 0
        var scanned = 0
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                WelcomeScreen(onGetStarted = { started++ }, onScanFirst = { scanned++ })
            }
        }
        val suffix = if (dark) "dark" else "light"
        // One page (U1, camera first): no pager, Next or Skip.
        compose.onNodeWithText(text(R.string.welcome_ready_title)).assertExists()
        compose.onNodeWithText(text(R.string.hint_next)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.hint_skip)).assertDoesNotExist()
        captureRoot("intro_welcome_$suffix")
        compose.onNodeWithText(text(R.string.welcome_scan_first)).performClick()
        assertEquals(1, scanned)
        assertEquals(0, started)
    }

    @Test
    fun welcomePagesLight() = welcomeWalkthrough(dark = false)

    @Test
    fun welcomePagesDark() = welcomeWalkthrough(dark = true)

    private fun captureRoot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun cameraIdCardIntroductionDark() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.DARK) { ScanIntroDialog(ScanMode.ID_CARD) { } } }
        captureDialog("intro_camera_idcard_dark")
    }

    // ---- ID card options: each option's introduction shows its own picture and its own text (owner, 2026-12-17) ----

    @Test
    fun idCardOneSideIntroductionTalksAboutOneSideAndNeverAboutTheBack() {
        compose.setContent { ScanProTheme { ScanIntroDialog(ScanMode.ID_CARD, oneSide = true) { } } }
        compose.onNodeWithText(text(R.string.scan_idcard_intro_title)).assertExists()
        compose.onNodeWithText(com.example.scanpro.core.designsystem.firstSentence(text(R.string.intro_idcard_one_side_body))).assertExists()
        compose.onNodeWithText(com.example.scanpro.core.designsystem.firstSentence(text(R.string.intro_idcard_body))).assertDoesNotExist()
        assertEquals(false, text(R.string.intro_idcard_one_side_body).contains("back", ignoreCase = true))
        assertEquals(true, text(R.string.intro_idcard_body).contains("back", ignoreCase = true))
        captureDialog("intro_camera_idcard_one_side_light")
    }

    @Test
    fun idCardOneSideIntroductionDark() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.DARK) { ScanIntroDialog(ScanMode.ID_CARD, oneSide = true) { } } }
        captureDialog("intro_camera_idcard_one_side_dark")
    }

    @Test
    fun passportIntroductionShowsTheStackedPagesAndItsOwnText() {
        compose.setContent { ScanProTheme { ScanIntroDialog(ScanMode.ID_CARD, passport = true) { } } }
        compose.onNodeWithText(text(R.string.scan_passport_intro_title)).assertExists()
        compose.onNodeWithText(com.example.scanpro.core.designsystem.firstSentence(text(R.string.intro_passport_body))).assertExists()
        captureDialog("intro_camera_passport_light")
    }

    @Test
    fun passportIntroductionDark() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.DARK) { ScanIntroDialog(ScanMode.ID_CARD, passport = true) { } } }
        captureDialog("intro_camera_passport_dark")
    }

    @Test
    fun idCardBothSidesIntroductionHoldsItsLastFrameWithAnimationsOff() {
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.example.scanpro.core.designsystem.LocalMotionEnabled provides false) {
                ScanProTheme { ScanIntroDialog(ScanMode.ID_CARD) { } }
            }
        }
        captureDialog("intro_camera_idcard_both_still")
    }

    @Test
    fun idCardOneSideAndPassportHoldAStillFrameWithAnimationsOff() {
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.example.scanpro.core.designsystem.LocalMotionEnabled provides false) {
                ScanProTheme { ScanIntroDialog(ScanMode.ID_CARD, oneSide = true) { } }
            }
        }
        captureDialog("intro_camera_idcard_one_side_still")
    }

    /** The Both sides story frame by frame: front scanned, turning over, back scanned, landing on the page, both on the page. */
    @Test
    fun idCardBothSidesStoryFrames() {
        compose.mainClock.autoAdvance = false
        compose.setContent { ScanProTheme { ScanIntroDialog(ScanMode.ID_CARD) { } } }
        var at = 0L
        listOf(1_000L to "1_front", 2_600L to "2_turning", 4_400L to "3_back", 5_800L to "4_landing", 6_900L to "5_page").forEach { (ms, name) ->
            compose.mainClock.advanceTimeBy(ms - at)
            at = ms
            captureDialog("intro_camera_idcard_story_$name")
        }
    }

    @Test
    fun theStoryTimelineMovesWithAnimationsOn() {
        var value: () -> Float = { -1f }
        compose.mainClock.autoAdvance = false
        compose.setContent { value = com.example.scanpro.core.designsystem.timeline("t", 1_000, stillAt = 0.9f) }
        compose.mainClock.advanceTimeBy(100)
        val early = value()
        compose.mainClock.advanceTimeBy(400)
        assertEquals(true, value() > early)
    }

    @Test
    fun theStoryTimelineHoldsItsEndFrameWithAnimationsOff() {
        var value: () -> Float = { -1f }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.example.scanpro.core.designsystem.LocalMotionEnabled provides false) {
                value = com.example.scanpro.core.designsystem.timeline("t", 1_000, stillAt = 0.9f)
            }
        }
        assertEquals(0.9f, value(), 0f)
        compose.mainClock.advanceTimeBy(700)
        assertEquals(0.9f, value(), 0f)
    }
}
