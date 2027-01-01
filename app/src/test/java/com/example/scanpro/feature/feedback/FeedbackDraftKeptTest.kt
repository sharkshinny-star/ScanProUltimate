package com.example.scanpro.feature.feedback

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F912: an unsent report was lost when the Support page was left. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FeedbackDraftKeptTest {
    @get:Rule val rule = createComposeRule()

    @After fun empty() = FeedbackFormKind.entries.forEach { FeedbackDraft.of(it).clear() }

    @Test fun anUnsentReportIsStillThereAfterLeavingThePage() {
        var page by mutableStateOf(true)
        lateinit var issue: FeedbackDraft
        lateinit var feature: FeedbackDraft
        rule.setContent {
            if (page) {
                issue = rememberFeedbackDraft(FeedbackFormKind.ISSUE)
                feature = rememberFeedbackDraft(FeedbackFormKind.FEATURE)
            }
        }
        rule.runOnIdle { issue.text = "The crop is off"; issue.categories = listOf(IssueCategory.entries.first()); page = false }
        rule.runOnIdle { page = true }
        rule.runOnIdle {
            assertEquals("The crop is off", issue.text)
            assertEquals(1, issue.categories.size)
            assertEquals("each form keeps its own", "", feature.text)
            assertNotSame(issue, feature)
        }
    }

    @Test fun theReportComesBackWhenAndroidClosedTheAppMeanwhile() {
        val restoration = StateRestorationTester(rule)
        lateinit var issue: FeedbackDraft
        restoration.setContent { issue = rememberFeedbackDraft(FeedbackFormKind.ISSUE) }
        rule.runOnIdle { issue.text = "It closed" }
        rule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle { assertEquals("It closed", issue.text) }
    }
}
