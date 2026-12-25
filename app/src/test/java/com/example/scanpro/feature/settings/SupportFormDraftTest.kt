package com.example.scanpro.feature.settings

import android.app.Application
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.feedback.FeedbackDraft
import com.example.scanpro.feature.feedback.IssueCategory
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** A report closed by accident is still there when its form is opened again, and gone once it has been sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class SupportFormDraftTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val typed = "The scanner closes when I turn the phone"

    private fun show() {
        compose.setContent {
            ScanProTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { SupportPage(remember { SnackbarHostState() }) }
            }
        }
        compose.waitForIdle()
    }

    private fun open(row: Int) {
        compose.onNodeWithText(context.getString(row)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertExists()
    }

    private fun back() {
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun aReportClosedWithBackIsStillThereWhenOpenedAgain() {
        show()
        open(R.string.settings_report_issue_title)
        compose.onNodeWithText(context.getString(R.string.feedback_cat_crash)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput(typed)
        back()

        open(R.string.settings_request_features)
        compose.onNodeWithText(typed).assertDoesNotExist()
        back()

        open(R.string.settings_report_issue_title)
        compose.onNodeWithText(typed).assertExists()
        compose.onNodeWithText(context.getString(R.string.feedback_cat_crash)).assertIsSelected()
    }

    @Test
    fun aSentFormOpensEmpty() {
        show()
        open(R.string.settings_request_features)
        compose.onNode(hasSetTextAction()).performTextInput(typed)
        compose.onNodeWithText(context.getString(R.string.feedback_form_submit)).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }

        open(R.string.settings_request_features)
        compose.onNodeWithText(typed).assertDoesNotExist()
    }

    @Test
    fun theTextAndCategoriesSurviveSavingTheScreen() {
        val draft = FeedbackDraft(listOf(IssueCategory.QUALITY, IssueCategory.CRASH), typed)
        val saved = with(FeedbackDraft.Saver) { SaverScope { true }.save(draft) }
        val restored = FeedbackDraft.Saver.restore(saved!!)!!
        assertEquals(typed, restored.text)
        assertEquals(draft.categories, restored.categories)
    }
}
