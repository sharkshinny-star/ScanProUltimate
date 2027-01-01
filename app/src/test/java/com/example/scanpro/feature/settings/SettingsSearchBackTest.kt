package com.example.scanpro.feature.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** e2e-ux-5: system Back with a search typed on the Settings main page clears the search instead of leaving Settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h2000dp-xhdpi")
class SettingsSearchBackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun fieldText() =
        rule.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun backClearsTheTypedSearchFirst() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        var tabbed: String? = null
        var fellThrough = false
        // A callback below the screen's own handlers, added before the screen composes so the screen's BackHandlers sit
        // above it: it runs only if Settings lets Back through.
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { fellThrough = true }
            })
        }
        rule.setContent {
            ScanProTheme {
                SettingsScreen(
                    pdfQuality = PdfQuality.BALANCED, autoTitle = true, appLock = false, themeMode = ThemeMode.LIGHT,
                    dynamicColor = false, documentCount = 2, trashCount = 0, storageBytes = 1_000L,
                    snackbarHostState = SnackbarHostState(), onPdfQualityChange = {}, onAutoTitleChange = {},
                    onAppLockChange = {}, onThemeModeChange = {}, onTab = { tabbed = it }
                )
            }
        }
        val firstPage = context.getString(SettingsPage.entries.first().title)
        rule.onNodeWithText(firstPage).assertExists()
        rule.onNode(hasSetTextAction()).performTextInput("theme")
        rule.waitForIdle()
        assertEquals("theme", fieldText())

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        assertEquals("", fieldText())
        rule.onNodeWithText(firstPage).assertExists()
        assertFalse("Back left Settings instead of clearing the search", fellThrough)
        assertFalse(rule.activity.isFinishing)
        assertNull(tabbed)
    }
}
