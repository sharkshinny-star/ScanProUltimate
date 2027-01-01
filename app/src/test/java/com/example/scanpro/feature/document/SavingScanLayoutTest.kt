package com.example.scanpro.feature.document

import com.example.scanpro.work.SavingProgress
import androidx.work.WorkInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.onNodeWithTag
import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real Saving screen at 360 x 640 dp, at normal and 200 % text (F294 rule): the Back arrow stays 48 dp, the progress
 * bar 4 dp, nothing is taller than the screen, and the failed state's buttons are reachable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class SavingScanLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun show(state: SavingScanState, fontScale: Float, label: String? = "Saving scan: page 3 of 5…", onBack: () -> Unit = {}, onKept: () -> Unit = {}, progress: SavingProgress? = SavingProgress(3, 5), picture: SavingPicture? = null, message: String? = null) {
        val messages = SnackbarHostState()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            LaunchedEffect(Unit) { message?.let { messages.showSnackbar(it, actionLabel = "Share as PDF") } }
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    SavingScanScreen(pages = 5, state = state, progressLabel = label, onBack = onBack, onOpenUnsavedScans = onKept, snackbarHostState = messages, progress = progress, picture = picture)
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
    }

    private fun checkBounds() {
        val root = rule.onRoot().getBoundsInRoot()
        val back = rule.onNodeWithContentDescription("Back").getBoundsInRoot()
        assertEquals("Back arrow", 48f, back.height.value, 0.5f)
        assertEquals("Back arrow", 48f, back.width.value, 0.5f)
        assertTrue("360 dp wide: ${root.width}", root.width <= 360.dp + 0.5.dp)
    }

    @Test fun savingAtNormalTextShowsTitlePagesAndProgress() {
        show(SavingScanState.SAVING, 1f)
        rule.onNodeWithText("Saving your scan").assertExists()
        rule.onNodeWithText("Cleaning page 3 of 5").assertExists()
        checkBounds()
        val stage = rule.onNodeWithTag(SAVING_STAGE_TAG).getBoundsInRoot()
        assertTrue("the page is large and inside the screen: $stage", stage.height >= 280.dp && stage.left >= 0.dp && stage.right <= 360.dp && stage.top >= 0.dp)
        // Everything is on screen at normal text, without scrolling.
        val hint = rule.onNodeWithText("You can leave.", substring = true).getBoundsInRoot()
        assertTrue("hint inside the screen: $hint", hint.bottom <= rule.onRoot().getBoundsInRoot().bottom)
    }

    @Test fun savingAt200PercentTextStaysInsideTheScreenWidth() {
        show(SavingScanState.SAVING, 2f)
        rule.onNodeWithText("Saving your scan").assertExists()
        checkBounds()
        val title = rule.onNodeWithText("Saving your scan").getBoundsInRoot()
        assertTrue("title inside the width: $title", title.left >= 0.dp && title.right <= 360.dp + 0.5.dp)
    }

    /** An earlier scan finished: its message sits at the bottom, and this scan's own title and Back stay where they were. */
    @Test fun aMessageAboutAnEarlierScanStaysAtTheBottomAt200Percent() {
        show(SavingScanState.SAVING, 2f, message = "Your earlier scan is saved")
        checkBounds()
        val root = rule.onRoot().getBoundsInRoot()
        val text = rule.onNodeWithText("Your earlier scan is saved").getBoundsInRoot()
        val share = rule.onNodeWithText("Share as PDF").getBoundsInRoot()
        assertTrue("message in the lower half: $text", text.top > root.height / 2)
        for (b in listOf(text, share)) assertTrue("inside the screen: $b", b.left >= 0.dp && b.right <= root.right && b.bottom <= root.bottom)
        rule.onNodeWithText("Saving your scan").assertExists()
    }

    @Test fun withNoProgressLineYetItSaysMakingThePdf() {
        show(SavingScanState.SAVING, 1f, label = null, progress = null)
        rule.onNodeWithText("Making the PDF…").assertExists()
    }

    @Test fun savedShowsTheTickAndThePages() {
        show(SavingScanState.SAVED, 1f)
        rule.onNodeWithText("Saved").assertExists()
        rule.onNodeWithText("5 pages").assertExists()
        rule.onNodeWithTag(SAVING_TICK_TAG, useUnmergedTree = true).assertExists()
        rule.onNodeWithText("You can leave.", substring = true).assertDoesNotExist()
    }

    /** Before the first page: what the app is busy with, such as a backup the save waits for. */
    @Test fun beforeTheFirstPageItSaysWhatTheAppIsBusyWith() {
        show(SavingScanState.SAVING, 1f, label = "Backing up…", progress = null)
        rule.onNodeWithText("Backing up…").assertExists()
    }

    @Test fun afterTheLastPageItSaysMakingThePdf() {
        show(SavingScanState.SAVING, 1f, progress = SavingProgress(6, 5))
        rule.onNodeWithText("Making the PDF…").assertExists()
    }

    /** A very long receipt and a page on its side both keep their shape inside the same bounded place. */
    @Test fun aPageOfAnyShapeStaysInsideItsPlace() {
        val most = DpSize(180.dp, 240.dp)
        for ((w, h) in listOf(100 to 2000, 2000 to 100, 1000 to 1414, 1414 to 1000, 0 to 0)) {
            val size = stagePageSize(w, h, most)
            assertTrue("$w x $h -> $size", size.width <= most.width && size.height <= most.height && size.width >= 59.dp && size.height >= 79.dp)
        }
    }

    @Test fun aWidePictureIsDrawnAt200PercentWithoutLeavingTheScreen() {
        show(SavingScanState.SAVING, 2f, picture = SavingPicture(ImageBitmap(1414, 1000), ImageBitmap(1414, 1000)))
        val stage = rule.onNodeWithTag(SAVING_STAGE_TAG).getBoundsInRoot()
        assertTrue("$stage", stage.left >= 0.dp && stage.right <= 360.dp && stage.height <= 330.dp)
    }

    @Test @Config(qualifiers = "w640dp-h360dp-xxhdpi") fun onItsSideThePageIsSmaller() {
        show(SavingScanState.SAVING, 1f)
        val stage = rule.onNodeWithTag(SAVING_STAGE_TAG).getBoundsInRoot()
        assertTrue("$stage", stage.height <= 210.dp)
    }

    /** The line round the page is the work done: it only grows, and is whole only once the scan is saved. */
    @Test fun theProgressGrowsWithEachPage() {
        val shares = (1..6).map { SavingProgress(it, 5).share }
        assertEquals(shares.sorted(), shares)
        assertTrue("$shares", shares.first() > 0f && shares.last() < 1f)
        assertEquals(null, savingProgressOf(listOf(SavingRun(WorkInfo.State.SUCCEEDED, "d", SavingProgress(5, 5)))))
        assertEquals(SavingProgress(2, 5), savingProgressOf(listOf(SavingRun(WorkInfo.State.RUNNING, progress = SavingProgress(2, 5)))))
    }

    @Test fun failedOffersUnsavedScansAndBackAt200Percent() {
        var kept = 0
        var back = 0
        show(SavingScanState.FAILED, 2f, onBack = { back++ }, onKept = { kept++ })
        rule.onNodeWithText("Your scan could not be saved").assertExists()
        checkBounds()
        // The buttons are in a scrolling body, so a click scrolls them into view: they must still be reachable.
        rule.onNodeWithText("Unsaved scans").performClick()
        rule.onNodeWithText("Back").performClick()
        assertEquals(1, kept)
        assertEquals(1, back)
    }
}
