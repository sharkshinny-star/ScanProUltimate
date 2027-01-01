package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.ui.LocalUnsavedWork
import com.example.scanpro.core.ui.UnsavedWorkRegistry
import com.example.scanpro.feature.tools.FormSession
import com.example.scanpro.feature.tools.SAVE_SHEET_SAVE_TAG
import com.example.scanpro.imaging.FormField
import com.example.scanpro.imaging.FormFieldKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** edit-pdf-6: saving a form with nothing changed closed the Save sheet and said nothing the user could see. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FormFillNothingChangedTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val field = FormField("name", "Name", FormFieldKind.TEXT, "Ravi")
    private var session by mutableStateOf(FormSession(Uri.parse("file:///form.pdf"), listOf(field), mapOf("name" to "Ravi")))
    private val saved = mutableListOf<Boolean>()
    private var cancelled = 0

    private fun text(id: Int) = context.getString(id)

    private fun openFormAndSaveSheet() {
        val unsaved = UnsavedWorkRegistry().apply { onSaveCancelled = { cancelled++ } }
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalUnsavedWork provides unsaved) {
                    FormFillDialog(
                        session, onValueChange = { name, value -> session = session.copy(values = session.values + (name to value)) },
                        onSave = { flatten, _, _ -> saved += flatten }, onClose = {}
                    )
                }
            }
        }
        rule.onNodeWithText(text(R.string.common_save)).performClick()
        rule.waitUntil(10_000) { sheetShown() }
    }

    private fun sheetShown() = rule.onAllNodesWithTag(SAVE_SHEET_SAVE_TAG).fetchSemanticsNodes().isNotEmpty()

    @Test fun savingWithNothingChangedSaysSoAboveSaveUntilAnAnswerChanges() {
        openFormAndSaveSheet()
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.waitUntil(10_000) { !sheetShown() }

        val line = rule.onNodeWithText(text(R.string.msg_tools_form_nothing_changed)).assertIsDisplayed()
        assertEquals("nothing is saved", emptyList<Boolean>(), saved)
        assertEquals("a way out waiting for the save is off", 1, cancelled)

        // One small line over a Save button of its usual size, all on screen.
        val lineBounds = line.getUnclippedBoundsInRoot()
        val saveBounds = rule.onNodeWithText(text(R.string.common_save)).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("line is ${lineBounds.height} high", lineBounds.height in 12.dp..32.dp)
        assertTrue("Save is ${saveBounds.height} high", saveBounds.height in 40.dp..72.dp)
        assertTrue("the line is above Save", lineBounds.bottom <= saveBounds.top)

        rule.onNodeWithText("Ravi").performScrollTo().performTextReplacement("Asha")
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.msg_tools_form_nothing_changed)).assertDoesNotExist()
    }

    @Test fun lockingTheAnswersWithNothingChangedStillSaves() {
        openFormAndSaveSheet()
        rule.onNodeWithText(text(R.string.save_sheet_lock_answers)).performScrollTo().performClick()
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.waitUntil(10_000) { saved.isNotEmpty() }
        rule.waitForIdle()

        assertEquals(listOf(true), saved)
        rule.onNodeWithText(text(R.string.msg_tools_form_nothing_changed)).assertDoesNotExist()
    }
}
