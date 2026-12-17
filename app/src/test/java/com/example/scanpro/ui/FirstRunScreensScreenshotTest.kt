package com.example.scanpro.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the screens a new user meets, in order: the language picker, the welcome and the three Home tour cards.
 * The images land in app/build/screenshots (no golden images); the test fails if a screen throws or loses its buttons.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class FirstRunScreensScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun save(name: String, dialog: Boolean) {
        compose.waitForIdle()
        val node = if (dialog) compose.onNode(isDialog()) else compose.onRoot()
        val bitmap = node.captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots/first-run").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun picker(dark: Boolean) {
        var chosen: String? = null
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                LanguagePickerScreen(initial = "en", onChosen = { chosen = it })
            }
        }
        compose.onNodeWithText(text(R.string.language_picker_title)).assertExists()
        save("1-language-${if (dark) "dark" else "light"}", dialog = false)
        compose.onNodeWithText(text(R.string.common_continue)).performClick()
        assertEquals("en", chosen)
    }

    private fun tour(dark: Boolean) {
        var done = 0
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                HomeTourDialog(onDone = { done++ })
            }
        }
        val suffix = if (dark) "dark" else "light"
        compose.onNodeWithText(text(R.string.hint_tour_scan_title)).assertExists()
        save("3a-tour-scan-$suffix", dialog = true)
        compose.onNodeWithText(text(R.string.hint_next)).performClick()
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText(text(R.string.hint_tour_files_title)).assertExists()
        save("3b-tour-files-$suffix", dialog = true)
        compose.onNodeWithText(text(R.string.hint_next)).performClick()
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText(text(R.string.hint_tour_tools_title)).assertExists()
        save("3c-tour-tools-$suffix", dialog = true)
        compose.onNodeWithText(text(R.string.hint_got_it)).performClick()
        assertEquals(1, done)
    }

    private fun welcome(dark: Boolean) {
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                WelcomeScreen(onGetStarted = {}, onScanFirst = {})
            }
        }
        compose.onNodeWithText(text(R.string.welcome_scan_first)).assertExists()
        save("2-welcome-${if (dark) "dark" else "light"}", dialog = false)
    }

    private fun pager(dark: Boolean) {
        var done = 0
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) { IntroPagerScreen(onDone = { done++ }) }
        }
        val suffix = if (dark) "dark" else "light"
        compose.onNodeWithText(text(R.string.intro_welcome_scan_title)).assertExists()
        compose.onNodeWithText(text(R.string.hint_skip)).assertHeightIsAtLeast(48.dp)
        save("0a-intro-scan-$suffix", dialog = false)
        compose.onNodeWithText(text(R.string.hint_next)).assertHeightIsAtLeast(48.dp).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(text(R.string.intro_welcome_files_title)).assertExists()
        save("0b-intro-files-$suffix", dialog = false)
        compose.onNodeWithText(text(R.string.hint_next)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(text(R.string.intro_welcome_tools_title)).assertExists()
        compose.onNodeWithText(text(R.string.hint_skip)).assertDoesNotExist()
        save("0c-intro-tools-$suffix", dialog = false)
        compose.onNodeWithText(text(R.string.ui_welcome_get_started)).performClick()
        assertEquals(1, done)
    }

    private fun permissions(dark: Boolean) {
        var done = 0
        compose.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) { PermissionsIntroScreen(onDone = { done++ }) }
        }
        compose.onNodeWithText(text(R.string.ui_permission_camera_title)).assertExists()
        // U22: the camera is the only thing asked for at first run; notifications come after the first save.
        compose.onNodeWithText(text(R.string.ui_permission_notifications_title)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.ui_permissions_allow)).assertHeightIsAtLeast(48.dp)
        // The row glides in after a short delay, which waitForIdle does not wait for: without this the picture
        // showed the screen with no Camera row (design review 2026-12-16).
        compose.mainClock.advanceTimeBy(1_500)
        save("1b-permissions-${if (dark) "dark" else "light"}", dialog = false)
        compose.onNodeWithText(text(R.string.ui_permissions_not_now)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, done)
    }

    @Test fun introPagerLight() = pager(dark = false)
    @Test fun introPagerDark() = pager(dark = true)
    @Test fun permissionsLight() = permissions(dark = false)
    @Test fun permissionsDark() = permissions(dark = true)
    @Test fun languagePickerLight() = picker(dark = false)
    @Test fun languagePickerDark() = picker(dark = true)
    @Test fun welcomeLight() = welcome(dark = false)
    @Test fun welcomeDark() = welcome(dark = true)
    @Test fun tourLight() = tour(dark = false)
    @Test fun tourDark() = tour(dark = true)
}
