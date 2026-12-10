package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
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
}
