package com.example.scanpro.feature.document

import android.app.Application
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.SheetGestures
import com.example.scanpro.core.designsystem.ScanProTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Leaving the Tags sheet with tags added or removed asks first; with nothing changed it closes at once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class TagsSheetLeaveTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var dismissed = 0
    private var saved: List<String>? = null
    private var open by mutableStateOf(true)

    private fun show(current: List<String> = emptyList()) {
        compose.setContent {
            ScanProTheme {
                if (open) TagsSheet(current, listOf("Bills"), onDismiss = { dismissed++; open = false }) { saved = it; open = false }
            }
        }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread {
            (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
    }

    private fun removeButton(tag: String) = compose.onNodeWithContentDescription(context.getString(R.string.doc_remove_tag, tag), useUnmergedTree = true)

    @Test
    fun backWithAnAddedTagAsksAndCanSaveIt() {
        show()
        compose.onNodeWithText("Bills").performClick()
        back()
        assertEquals(0, dismissed)
        compose.onNodeWithTag("decision_save").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Bills"), saved)
        assertEquals(0, dismissed)
    }

    @Test
    fun keepEditingShowsTheTagsAndTheTypedTextAgain() {
        show(listOf("rent"))
        compose.onNodeWithText("Bills").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("2026")
        back()
        compose.onNodeWithTag("decision_keep").performClick()
        compose.waitForIdle()
        removeButton("rent").assertIsDisplayed()
        removeButton("Bills").assertIsDisplayed()

        // The tag still in the text field is saved from the question too, as it is with the sheet's own Save.
        back()
        compose.onNodeWithTag("decision_save").performClick()
        compose.waitForIdle()
        assertEquals(listOf("rent", "Bills", "2026"), saved)
    }

    @Test
    fun leavingWithoutSavingDropsTheChange() {
        show(listOf("rent"))
        removeButton("rent").performClick()
        back()
        assertEquals(0, dismissed)
        compose.onNodeWithTag("decision_discard").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(null, saved)
    }

    @Test
    fun backWithNothingChangedClosesAtOnce() {
        show(listOf(" rent ", ""))
        back()
        assertEquals(1, dismissed)
        compose.onNodeWithTag("decision_title").assertDoesNotExist()
    }

    private val gestures = SheetGestures(compose)
    private fun title() = context.getString(R.string.doc_document_tags)

    /** Swiping the sheet away or tapping beside it lost the changes without a word before the question was added. */
    @Test
    fun aSwipeDownOrATapOutsideAsksWhenTheTagsChanged() {
        show(listOf("rent"))
        compose.onNodeWithText("Bills").performClick()
        for (leave in listOf({ gestures.swipeDown(title()) }, { gestures.tapOutside(title()) })) {
            leave()
            compose.onNodeWithText(title()).assertDoesNotExist() // the question takes the sheet's place
            compose.onNodeWithTag("decision_title").assertExists()
            assertEquals(0, dismissed)
            compose.onNodeWithTag("decision_keep").performClick()
            compose.waitForIdle()
            removeButton("rent").assertIsDisplayed()
            removeButton("Bills").assertIsDisplayed()
        }
        gestures.swipeDown(title())
        compose.onNodeWithTag("decision_save").performClick()
        compose.waitForIdle()
        assertEquals(listOf("rent", "Bills"), saved)
        assertEquals(0, dismissed)
    }

    @Test
    fun aSwipeDownWithNothingChangedClosesAtOnce() {
        show(listOf("rent"))
        gestures.swipeDown(title())
        assertEquals(1, dismissed)
        compose.onNodeWithTag("decision_title").assertDoesNotExist()
    }

    @Test
    fun aTapOutsideWithNothingChangedClosesAtOnce() {
        show(listOf("rent"))
        gestures.tapOutside(title())
        assertEquals(1, dismissed)
        compose.onNodeWithTag("decision_title").assertDoesNotExist()
    }
}
