package com.example.scanpro.feature.feedback

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F392, Google Play's policy on review gating: the rating sheet offers Google Play to every user whatever the stars.
 * A low rating may also report a problem, as an extra, never instead of Play.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class RatingNoGatingTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    @Test
    fun everyRatingOffersGooglePlay() {
        var rating by androidx.compose.runtime.mutableIntStateOf(1)
        var played = 0
        var reported = 0
        compose.setContent {
            ScanProTheme {
                RateThanksContent(rating = rating, confirmation = null, onRateOnPlay = { played++ }, onDone = {}, onReportProblem = { reported++ })
            }
        }
        for (stars in 1..5) {
            rating = stars
            compose.waitForIdle()
            compose.onNodeWithText(text(R.string.feedback_rate_on_play)).performClick()
            assertEquals("Play offered after $stars stars", stars, played)
            val report = compose.onAllNodesWithText(text(R.string.feedback_form_issue_heading)).fetchSemanticsNodes().size
            assertEquals("report a problem only after a low rating ($stars)", if (stars <= 3) 1 else 0, report)
        }
        compose.onNodeWithText(text(R.string.feedback_rate_on_play)).assertExists()
        rating = 2
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.feedback_form_issue_heading)).performClick()
        assertEquals(1, reported)
    }

    @Test
    fun afterAReportPlayIsStillOffered() {
        compose.setContent {
            ScanProTheme {
                RateThanksContent(rating = 1, confirmation = "Opened in your email app", onRateOnPlay = {}, onDone = {}, onReportProblem = {})
            }
        }
        compose.onNodeWithText(text(R.string.feedback_rate_on_play)).assertExists()
        compose.onAllNodesWithText(text(R.string.feedback_form_issue_heading)).fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }

    /** The sheet's step after any rating is the thanks (with Play), never the issue form straight away. */
    @Test
    fun everyRatingLeadsToTheThanksFirst() {
        for (stars in 1..5) assertEquals("after $stars stars", STAGE_THANKS, stageAfterRating(stars))
        assertEquals(null, stageAfterRating(0))
    }
}
