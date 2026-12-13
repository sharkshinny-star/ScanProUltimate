package com.example.scanpro.feature.settings

import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T54-02: Settings shows Google ML Kit AI Scanner greyed out, with the reason, when the phone has no Google Play services. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScannerEngineOptionsTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @Test fun anUnavailableOptionIsDisabledWithItsReasonAndCannotBePicked() {
        val picked = mutableListOf<String>()
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                SettingsChoiceDialogRow(
                    title = "Scanner engine", icon = null, options = listOf("Google ML Kit AI Scanner", "Document Scanner-PDF Converter Native Camera"),
                    selected = "Document Scanner-PDF Converter Native Camera", onSelect = { picked += it },
                    disabledOptions = setOf("Google ML Kit AI Scanner"), disabledReason = "Needs Google Play services, which this phone doesn't have."
                ) { it }
            }
        }
        compose.onNodeWithText("Document Scanner-PDF Converter Native Camera").performClick() // the row's summary opens the dialog
        compose.onNodeWithText("Needs Google Play services, which this phone doesn't have.").assertExists()
        compose.onNode(hasText("Google ML Kit AI Scanner")).assertIsNotEnabled()
        compose.onNode(hasText("Google ML Kit AI Scanner")).performClick()
        assertEquals("a disabled option cannot be chosen", emptyList<String>(), picked)
    }

    @Test fun withNothingDisabledEveryOptionIsAvailableAndNoReasonShows() {
        val picked = mutableListOf<String>()
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                SettingsChoiceDialogRow(
                    title = "Scanner engine", icon = null, options = listOf("A", "B"), selected = "B", onSelect = { picked += it },
                    disabledReason = "never shown"
                ) { it }
            }
        }
        compose.onNodeWithText("B").performClick()
        compose.onNode(hasText("never shown")).assertDoesNotExist()
        compose.onNode(hasText("A")).performClick()
        assertEquals(listOf("A"), picked)
    }
}
