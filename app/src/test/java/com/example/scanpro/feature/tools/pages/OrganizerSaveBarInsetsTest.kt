package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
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
 * The organiser is drawn inside the Tools tab, which already keeps clear of the navigation bar, so its Save bar must not
 * grow by the bar's height a second time. A plain box with the padding shows that the inset reaches the window.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class OrganizerSaveBarInsetsTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun height(tag: String): Dp = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.bottom - it.top }

    @Test fun theSaveBarDoesNotPadForTheNavigationBarAgain() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Column {
                    OrganizerSaveBar(label = "Save 6 pages", enabled = true, onSave = {})
                    Box(Modifier.testTag("control").navigationBarsPadding())
                }
            }
        }
        rule.waitForIdle()
        val before = height(ORGANIZER_SAVE_BAR_TAG)
        rule.runOnUiThread {
            rule.activity.window.decorView.dispatchApplyWindowInsets(
                WindowInsets.Builder().setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 144)).build()
            )
        }
        rule.waitForIdle()
        assertTrue("the inset reached the window: ${height("control")}", height("control").value > 40f)
        assertEquals(before.value, height(ORGANIZER_SAVE_BAR_TAG).value, 0.5f)
    }
}
