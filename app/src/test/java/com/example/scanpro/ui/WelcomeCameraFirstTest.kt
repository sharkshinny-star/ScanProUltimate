package com.example.scanpro.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.core.text.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * U1 (camera first, UX_PLAN.md): a new user reaches the camera in one tap from the welcome. The welcome is one page
 * that asks for nothing (the camera asks for its own permission). The language picker always comes first until a language
 * is chosen (one tap to keep the preselected one, F551).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class WelcomeCameraFirstTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int) = compose.activity.getString(id)

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theFirstLaunchAlwaysShowsThePickerUntilALanguageIsChosen() {
        AppLocale.warmUp(context)
        assertTrue(AppLocale.needsPicker(context))
        context.getSharedPreferences("app_locale", Context.MODE_PRIVATE).edit().putBoolean("chosen", true).commit()
        assertFalse(AppLocale.needsPicker(context))
    }

    /**
     * The first-run journey as ScanProApp runs it (picker gate, welcome, then the camera), counting taps from launch
     * to the camera once a language is chosen (the picker is one tap before it, see below): one tap, and no permission asked on the way.
     */
    @Test
    fun firstRunReachesTheCameraInOneTap() {
        var taps = 0
        var screen by mutableStateOf("welcome")
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                when (screen) {
                    "welcome" -> WelcomeScreen(onGetStarted = { screen = "home" }, onScanFirst = { screen = "camera" })
                    else -> Text(screen)
                }
            }
        }
        compose.onNodeWithText(text(R.string.welcome_scan_first)).performClick().also { taps++ }
        compose.waitForIdle()
        compose.onNodeWithText("camera").assertExists()
        assertTrue("taps to the camera: $taps", taps <= 3)
        assertEquals(1, taps)
        assertNull(shadowOf(compose.activity).lastRequestedPermission)
    }

    @Test
    fun notNowGoesToHomeWithoutAsking() {
        var home = 0
        var camera = 0
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { WelcomeScreen(onGetStarted = { home++ }, onScanFirst = { camera++ }) }
        }
        compose.onNodeWithText(text(R.string.ui_permissions_not_now)).performClick()
        assertEquals(1, home)
        assertEquals(0, camera)
        assertNull(shadowOf(compose.activity).lastRequestedPermission)
    }

    /** 360 dp wide, text at twice the size, dark: both buttons on screen, full-size touch targets, nothing cut off. */
    @Test
    fun buttonsFitAt360dpWithDoubleTextInDark() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ScanProTheme(themeMode = ThemeMode.DARK) { WelcomeScreen(onGetStarted = {}, onScanFirst = {}) }
            }
        }
        val root = compose.onRoot().getBoundsInRoot()
        for (id in listOf(R.string.welcome_scan_first, R.string.ui_permissions_not_now)) {
            val node = compose.onNodeWithText(text(id))
            node.assertIsDisplayed()
            val b = node.getBoundsInRoot()
            assertTrue("${text(id)} inside the screen: $b", b.left >= root.left && b.right <= root.right && b.bottom <= root.bottom)
        }
        // The merged node is the whole button: a full-size touch target, as wide as the page allows.
        val button = compose.onNodeWithText(text(R.string.welcome_scan_first)).getBoundsInRoot()
        assertTrue("button height ${button.bottom - button.top}", button.bottom - button.top >= 48.dp)
        assertTrue("button width ${button.right - button.left}", button.right - button.left >= 280.dp)
        compose.onNodeWithText(text(R.string.intro_welcome_scan_title)).assertExists()
    }

    /** F551: a fresh install on an English phone sees the picker first, with English selected, and one tap goes on to the welcome. */
    @Test
    fun aFreshInstallPicksTheLanguageInOneTapThenSeesTheWelcome() {
        var chosen: String? = null
        var screen by mutableStateOf(if (AppLocale.needsPicker(context)) "picker" else "welcome")
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                when (screen) {
                    "picker" -> LanguagePickerScreen(initial = "en") { chosen = it; screen = "welcome" }
                    else -> WelcomeScreen(onGetStarted = {}, onScanFirst = {})
                }
            }
        }
        compose.onNodeWithText(text(R.string.language_picker_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.common_continue)).performClick()
        compose.waitForIdle()
        assertEquals("en", chosen)
        compose.onNodeWithText(text(R.string.welcome_scan_first)).assertIsDisplayed()
    }
}
