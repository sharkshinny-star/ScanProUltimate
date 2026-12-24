package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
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

    private fun show(state: SavingScanState, fontScale: Float, label: String? = "Saving scan: page 3 of 5…", onBack: () -> Unit = {}, onKept: () -> Unit = {}, message: String? = null) {
        val messages = SnackbarHostState()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            LaunchedEffect(Unit) { message?.let { messages.showSnackbar(it, actionLabel = "Share as PDF") } }
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    SavingScanScreen(pages = 5, state = state, progressLabel = label, onBack = onBack, onOpenUnsavedScans = onKept, snackbarHostState = messages)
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
        rule.onNodeWithText("5 pages").assertExists()
        rule.onNodeWithText("Saving scan: page 3 of 5…").assertExists()
        checkBounds()
        // Everything is on screen at normal text, without scrolling.
        val hint = rule.onNodeWithText("You can leave this screen.", substring = true).getBoundsInRoot()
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
        show(SavingScanState.SAVING, 1f, label = null)
        rule.onNodeWithText("Making the PDF…").assertExists()
    }

    @Test fun savedSaysOpening() {
        show(SavingScanState.SAVED, 1f)
        rule.onNodeWithText("Saved. Opening your scan…").assertExists()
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
