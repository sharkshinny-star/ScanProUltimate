package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.BackgroundToolBanner
import com.example.scanpro.core.designsystem.LocalBackgroundToolBanner
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.TopBarWithProgress
import com.example.scanpro.model.ThemeMode
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U30 layout (F294 rule), on a 360 x 640 dp phone at normal and 200 % text: the progress card's new "Keep using the app"
 * button, the banner it shrinks to in the Tools tab's slot (above the list, never over it), and the same banner under
 * another tab's top bar. Everything stays inside the window and Stop / Cancel stay reachable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class KeepUsingLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun withScale(fontScale: Float, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) { content() }
            }
        }
        rule.mainClock.advanceTimeBy(1_500)
    }

    private fun card(onKeepUsing: (() -> Unit)?, onCancel: () -> Unit = {}, finishMillis: Int = 0) = @androidx.compose.runtime.Composable {
        ProcessingOverlay(
            current = 2, total = 11, title = "Merging 11 PDFs…", subtitle = "Merging file 2 of 11…",
            onCancel = onCancel, finishMillis = finishMillis, onKeepUsing = onKeepUsing
        )
    }

    private fun insideWindow(text: String) {
        val root = rule.onRoot().getBoundsInRoot()
        val b = rule.onNodeWithText(text).getBoundsInRoot()
        assertTrue("$text inside the 360 dp width: $b", b.left >= 0.dp && b.right <= root.right + 0.5.dp)
    }

    @Test fun theCardOffersKeepUsingTheAppAndCancelAtNormalText() {
        var kept = 0
        withScale(1f, card(onKeepUsing = { kept++ }))
        rule.onNodeWithText("Keep using the app").assertExists()
        insideWindow("Keep using the app")
        insideWindow("Cancel")
        val keep = rule.onNodeWithText("Keep using the app").getBoundsInRoot()
        assertTrue("the button is no wider than its 280 dp bound: $keep", keep.right - keep.left <= 280.dp)
        val root = rule.onRoot().getBoundsInRoot()
        assertTrue("both buttons are above the bottom edge", rule.onNodeWithText("Cancel").getBoundsInRoot().bottom <= root.bottom)
        rule.onNodeWithText("Keep using the app").performClick()
        assertEquals(1, kept)
    }

    @Test fun theCardAt200PercentTextKeepsBothButtonsReachable() {
        var kept = 0
        var cancelled = 0
        // Cancel asks first (its own dialog), so only the button's presence and place are checked for it.
        withScale(2f, card(onKeepUsing = { kept++ }, onCancel = { cancelled++ }))
        insideWindow("Keep using the app")
        // The card scrolls at large text, so a click brings a button into view: both must be reachable.
        rule.onNodeWithText("Keep using the app").performClick()
        assertEquals(1, kept)
        rule.onNodeWithText("Cancel").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Keep going").assertExists()
    }

    @Test fun withoutAHostCallbackThereIsNoKeepButton() {
        withScale(1f, card(onKeepUsing = null))
        rule.onNodeWithText("Keep using the app").assertDoesNotExist()
        rule.onNodeWithText("Cancel").assertExists()
    }

    @Test fun duringTheFinishTheKeepButtonCannotBePressed() {
        withScale(1f, card(onKeepUsing = {}, finishMillis = 700))
        rule.onNodeWithText("Done").assertExists()
        // Kept in place but unseen and out of the accessibility tree, as Cancel is.
        rule.onNodeWithText("Keep using the app").assertDoesNotExist()
    }

    private fun toolsWithBanner(fontScale: Float, status: String = "Merging file 2 of 11…", onStop: () -> Unit = {}) {
        val progress = MutableStateFlow<ToolProgress?>(ToolProgress(title = "Merging 11 PDFs…", subtitle = status, current = 2, total = 11))
        withScale(fontScale) {
            com.example.scanpro.feature.tools.PdfToolsScreen(
                statusBanner = { ToolTaskBanner(progress, MutableStateFlow(true), MutableStateFlow(null), onStop = onStop) }
            )
        }
    }

    @Test fun theBannerSitsAboveTheToolsListNotOverIt() {
        var stopped = 0
        toolsWithBanner(1f, onStop = { stopped++ })
        rule.onNodeWithText("Merging file 2 of 11…").assertExists()
        val banner = rule.onNodeWithText("Merging file 2 of 11…").getBoundsInRoot()
        val list = rule.onNodeWithTag("tools-list").getBoundsInRoot()
        assertTrue("the banner ends before the list starts: banner=$banner list=$list", banner.bottom <= list.top + 0.5.dp)
        insideWindow("Stop")
        rule.onNodeWithText("Stop").performClick()
        assertEquals(1, stopped)
    }

    @Test fun theBannerAt200PercentStaysBoundedAndStopIsReachable() {
        toolsWithBanner(2f, status = "Merging file 2 of 11 and reading the text on every page of each one…")
        val root = rule.onRoot().getBoundsInRoot()
        val list = rule.onNodeWithTag("tools-list").getBoundsInRoot()
        val stop = rule.onNodeWithText("Stop").getBoundsInRoot()
        assertTrue("Stop inside the window: $stop", stop.right <= root.right + 0.5.dp && stop.bottom <= root.bottom)
        assertTrue("the list keeps at least a quarter of the window: $list", list.bottom - list.top >= root.bottom / 4)
        rule.onNodeWithText("Stop").performClick()
    }

    @Test fun aWaitingTranslationHasItsOwnBannerUnderTheRunningTools() {
        val progress = MutableStateFlow<ToolProgress?>(ToolProgress(title = "Merging", subtitle = "Merging file 2 of 11", current = 2, total = 11))
        val job = kotlinx.coroutines.Job()
        val waiting = MutableStateFlow<WaitingTool?>(WaitingTool("Translating PDF", "The language pack is ready. Translating starts when the other tool is closed.", job))
        withScale(2f) {
            com.example.scanpro.feature.tools.PdfToolsScreen(statusBanner = { ToolTaskBanner(progress, MutableStateFlow(true), waiting, onStop = {}) })
        }
        val first = rule.onNodeWithText("Merging file 2 of 11").getBoundsInRoot()
        val second = rule.onNodeWithTag("waiting_tool_banner").getBoundsInRoot()
        val list = rule.onNodeWithTag("tools-list").getBoundsInRoot()
        assertTrue("first=$first second=$second list=$list", first.bottom <= second.top && second.bottom <= list.top + 0.5.dp)
        assertTrue("the list keeps a fifth of the window: $list", list.bottom - list.top >= rule.onRoot().getBoundsInRoot().bottom / 5)
        rule.onAllNodesWithText("Stop")[1].performClick()
        assertTrue(job.isCancelled)
    }

    @Test fun theStillWorkingWindowNamesTheToolAndBothButtonsFitAt200Percent() {
        var stopped = 0
        var closed = 0
        withScale(2f) { StillWorkingSheet(StillWorking("Compressing PDF…", kotlinx.coroutines.Job()) { stopped++ }, onDismiss = { closed++ }) }
        rule.onNodeWithText("“Compressing PDF” is still running", substring = true).assertExists()
        for (tag in listOf("still_working_wait", "still_working_stop")) rule.onNodeWithTag(tag).performScrollTo().assertHeightIsAtLeast(48.dp).assertIsDisplayed()
        rule.onNodeWithTag("still_working_stop").performClick()
        rule.waitForIdle()
        assertEquals(1, stopped)
        assertEquals(1, closed)
    }

    @Test fun anotherTabShowsTheSameBannerUnderItsTopBar() {
        var stopped = 0
        withScale(2f) {
            CompositionLocalProvider(LocalBackgroundToolBanner provides BackgroundToolBanner("Merging file 2 of 11…", { stopped++ })) {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        TopBarWithProgress(busy = false) { Text("Home") }
                        Text("The rest of the screen")
                    }
                }
            }
        }
        rule.onNodeWithText("Merging file 2 of 11…").assertExists()
        insideWindow("Stop")
        val banner = rule.onNodeWithText("Merging file 2 of 11…").getBoundsInRoot()
        val rest = rule.onNodeWithText("The rest of the screen").getBoundsInRoot()
        assertTrue("the rest of the screen starts below the banner: $banner $rest", rest.top >= banner.bottom)
        rule.onNodeWithText("Stop").performClick()
        assertEquals(1, stopped)
    }

    @Test fun aTabWithNoBackgroundToolShowsNoBanner() {
        withScale(1f) { TopBarWithProgress(busy = false) { Text("Home") } }
        rule.onNodeWithText("Stop").assertDoesNotExist()
    }

    @Test fun renders() {
        assumeTrue("Pass -Pscanpro.screenshots=true to render screenshots", System.getProperty("scanpro.screenshots") == "true")
        val outDir = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        toolsWithBanner(1f)
        File(outDir, "keep_using_tools_banner.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun rendersCardWithKeepButton() {
        assumeTrue("Pass -Pscanpro.screenshots=true to render screenshots", System.getProperty("scanpro.screenshots") == "true")
        val outDir = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        withScale(1f, card(onKeepUsing = {}))
        File(outDir, "keep_using_card.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
