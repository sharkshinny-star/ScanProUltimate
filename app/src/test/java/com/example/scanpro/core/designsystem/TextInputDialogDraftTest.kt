package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The draft of [TextInputDialog] outlives a change of the text it started from (a page read in the background). Tested
 * without the dialog window: one that holds a text field never goes idle in Robolectric (BUILD_AND_TEST.md).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TextInputDialogDraftTest {
    @get:Rule val rule = createComposeRule()
    private val restoration = StateRestorationTester(rule)

    private var pageText by mutableStateOf("")
    private var open by mutableStateOf(true)
    private lateinit var draft: TextDraft

    private fun show() {
        restoration.setContent {
            if (open) {
                draft = rememberTextDraft(pageText, selectAll = false)
                OutlinedTextField(draft.value, { draft.value = it })
            }
        }
    }

    private fun field() = rule.onNode(hasSetTextAction())
    private fun textIsRead() { rule.runOnIdle { pageText = "recognised text" }; rule.waitForIdle() }

    @Test fun typedWordsStayWhenThePageTextArrivesAndClosingStillAsks() {
        show()
        field().performTextInput("my words")
        textIsRead()
        field().assertTextContains("my words")
        // What Save returns, and what the "Save your changes?" question looks at.
        assertEquals("my words", draft.value.text)
        assertTrue(draft.changed)
        restoration.emulateSavedInstanceStateRestore()
        field().assertTextContains("my words")
        assertTrue(rule.runOnIdle { draft.changed })
    }

    @Test fun openingAgainStartsFromTheCurrentText() {
        show()
        field().performTextInput("my words")
        textIsRead()
        rule.runOnIdle { open = false }
        rule.runOnIdle { open = true }
        field().assertTextContains("recognised text")
        assertFalse(rule.runOnIdle { draft.changed })
    }

    @Test fun anUntouchedFieldShowsTheTextThatArrived() {
        show()
        textIsRead()
        field().assertTextContains("recognised text")
        assertFalse(rule.runOnIdle { draft.changed })
    }
}
