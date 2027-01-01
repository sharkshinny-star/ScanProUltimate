package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * a11y-adaptive-3: the intro dialog's Skip / Try now pair. At twice the text size on a 360 dp phone a long Skip label
 * wraps; its button must grow to hold the text (not clip inside a fixed 52 dp) and the main button must match it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi", fontScale = 2.0f)
class IllustratedDialogButtonsLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test
    fun aWrappedSkipLabelGrowsBothButtonsEqually() {
        val skip = "Not now, maybe later on"
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                IllustratedDialog(
                    title = "Scan your first page",
                    body = "Point the camera at a page.",
                    confirmText = "Try now",
                    onConfirm = {},
                    onDismiss = {},
                    illustration = { Box {} },
                    dismissText = skip,
                    buttonsInRow = true
                )
            }
        }
        rule.waitForIdle()
        val dismiss = rule.onNodeWithTag("illustratedDialogDismiss", useUnmergedTree = true).getBoundsInRoot()
        val confirm = rule.onNodeWithTag("illustratedDialogConfirm", useUnmergedTree = true).getBoundsInRoot()
        val text = rule.onNodeWithText(skip, useUnmergedTree = true).getBoundsInRoot()
        val dh = dismiss.bottom - dismiss.top
        val ch = confirm.bottom - confirm.top
        val th = text.bottom - text.top
        assertTrue("Skip is at least 52 dp: $dismiss", dh >= 51.5.dp)
        assertTrue("the wrapped label fits inside Skip: $text / $dismiss", text.top >= dismiss.top - 0.5.dp && text.bottom <= dismiss.bottom + 0.5.dp)
        assertTrue("Skip is taller than its label: $th / $dh", dh >= th)
        assertTrue("the label wrapped (the case under test): $th", th > 52.dp)
        assertTrue("both buttons are the same height: $dh / $ch", kotlin.math.abs((dh - ch).value) <= 0.5f)
        assertTrue("Try now still takes its half: $confirm", (confirm.right - confirm.left) >= 100.dp)
    }

    /** R230: the single main button kept a fixed 56 dp, so a label that wrapped at large text was clipped. */
    @Test
    fun aWrappedMainLabelGrowsTheButtonButStaysBounded() {
        val label = "Scan the first page of your document now"
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                IllustratedDialog(
                    title = "Scan your first page",
                    body = "Point the camera at a page.",
                    confirmText = label,
                    onConfirm = {},
                    onDismiss = {},
                    illustration = { Box {} },
                    dismissText = "Skip"
                )
            }
        }
        rule.waitForIdle()
        val confirm = rule.onNodeWithTag("illustratedDialogConfirm", useUnmergedTree = true).getBoundsInRoot()
        val text = rule.onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()
        val ch = confirm.bottom - confirm.top
        // Two lines at twice the text size need about 80 dp; a fixed 56 dp button cut the label to fit.
        assertTrue("the wrapped label keeps both lines (not cut to 56 dp): $text", text.bottom - text.top > 70.dp)
        assertTrue("the label fits inside the button: $text / $confirm", text.top >= confirm.top - 0.5.dp && text.bottom <= confirm.bottom + 0.5.dp)
        assertTrue("the button is at least 56 dp: $ch", ch >= 55.5.dp)
        assertTrue("the button does not stretch down the dialog: $ch", ch < 200.dp)
    }

    @Test
    fun aShortMainLabelKeepsTheUsualHeight() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                IllustratedDialog(title = "Done", body = "Saved.", confirmText = "OK", onConfirm = {}, onDismiss = {}, illustration = { Box {} })
            }
        }
        rule.waitForIdle()
        val confirm = rule.onNodeWithTag("illustratedDialogConfirm", useUnmergedTree = true).getBoundsInRoot()
        val ch = confirm.bottom - confirm.top
        assertTrue("one line at twice the text size stays near 52 dp: $ch", ch >= 51.5.dp && ch < 80.dp)
    }
}
