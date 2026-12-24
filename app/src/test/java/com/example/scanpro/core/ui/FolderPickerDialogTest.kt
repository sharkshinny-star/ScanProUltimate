package com.example.scanpro.core.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.scanpro.core.designsystem.ScanProTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U4: one tap on an existing folder is a pick (the dialog confirms it at once); typing a new name only fills the field.
 * The dialog's own window never goes idle with a text field in Robolectric (BUILD_AND_TEST.md), so the real body is
 * rendered; the dialog wires [FolderPickerFields]'s pick straight to its confirm.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class FolderPickerDialogTest {
    @get:Rule val rule = createComposeRule()

    private val picked = mutableListOf<String>()
    private val done = mutableListOf<String>()

    private fun show(withPick: Boolean) {
        rule.setContent {
            ScanProTheme {
                var typed by remember { mutableStateOf("") }
                if (withPick) {
                    FolderPickerFields(typed, { typed = it }, folders = listOf("Bills", "Work"), onDone = { done += typed }, onPick = { picked += it })
                } else {
                    FolderPickerFields(typed, { typed = it }, folders = listOf("Bills", "Work"), onDone = { done += typed })
                }
            }
        }
        rule.waitForIdle()
    }

    private fun fieldText() = rule.onNodeWithTag(FOLDER_NAME_FIELD_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    @Test fun tappingAnExistingFolderIsAPickNotJustTyping() {
        show(withPick = true)
        rule.onNodeWithText("Work").performClick()
        assertEquals(listOf("Work"), picked)
        assertEquals("a pick does not fill the field", "", fieldText())
    }

    @Test fun aNewNameIsTypedAndNeverPicked() {
        show(withPick = true)
        rule.onNodeWithTag(FOLDER_NAME_FIELD_TAG).performTextInput("Tax 2026")
        assertTrue("typing alone picks nothing", picked.isEmpty())
    }

    @Test fun withoutAPickHandlerATapStillFillsTheField() {
        show(withPick = false)
        rule.onNodeWithText("Work").performClick()
        assertEquals("Work", fieldText())
    }

    @Test fun aLongNewNameIsNeverCutInTheMiddleOfAnEmoji() {
        show(withPick = true)
        rule.onNodeWithTag(FOLDER_NAME_FIELD_TAG).performTextInput("a".repeat(79) + "\uD83D\uDE00tail")
        assertEquals("a".repeat(79), fieldText())
    }
}
