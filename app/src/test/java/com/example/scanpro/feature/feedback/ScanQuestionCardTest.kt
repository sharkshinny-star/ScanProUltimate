package com.example.scanpro.feature.feedback

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.FeedbackPrompts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "How did your scan turn out?" in the "Scan saved" sheet: stars, what is wrong, and the button that mends it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ScanQuestionCardTest {
    @get:Rule val rule = createComposeRule()
    private val fixes = mutableListOf<ScanFix>()

    private fun show(fontScale: Float) = rule.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { ScanQuestionCard(onFix = { fixes += it }) } }
        }
    }

    private fun star(n: Int) = rule.onAllNodes(isSelectable())[n - 1]
    private fun there(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun check(fontScale: Float) {
        show(fontScale)
        for (n in 1..5) star(n).getUnclippedBoundsInRoot().let { assertTrue("star $n: $it", it.left >= 0.dp && it.right <= 360.dp && it.right - it.left >= 48.dp) }
        star(2).performClick()
        rule.waitForIdle()
        assertFalse("nothing to mend before an issue is chosen", there("scan_question_send"))
        ScanIssue.entries.forEach { issue ->
            val b = rule.onNodeWithTag("scan_issue_${issue.name}").performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$issue leaves the card: $b", b.left >= 0.dp && b.right <= 360.dp)
        }
        rule.onNodeWithTag("scan_issue_EDGES").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("scan_question_send").performScrollTo().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("scan_fix_CROP").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(ScanFix.CROP), fixes)
    }

    @Test fun normalText() = check(1f)
    @Test fun largeText() = check(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamil() = check(1f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamilLargeText() = check(2f)

    @Test fun aGoodRatingOnlySaysThanks() {
        show(1f)
        star(5).performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(isSelectable()).fetchSemanticsNodes().size)
        assertFalse(there("scan_question_send"))
    }

    @Test fun itCanBeSkipped() {
        show(1f)
        rule.onNodeWithTag("scan_question_skip").performClick()
        rule.waitForIdle()
        assertFalse(there(SCAN_QUESTION_TAG))
    }

    @Test fun eachFixIsOfferedOnce() {
        assertEquals(listOf(ScanFix.CLEAN_UP, ScanFix.FILTER), fixesFor(listOf(ScanIssue.HARD_TO_READ, ScanIssue.DARK, ScanIssue.FINGER, ScanIssue.COLOURS, ScanIssue.SLOW)))
        assertEquals(emptyList<ScanFix>(), fixesFor(listOf(ScanIssue.SLOW, ScanIssue.OTHER)))
    }

    @Test fun askedOnceAndNeverInTheVisitOfThePlayCard() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(FeedbackPrompts.scanQuestionDue(context))
        FeedbackPrompts.markScanQuestionShown(context)
        assertFalse(FeedbackPrompts.scanQuestionDue(context))
        assertTrue(FeedbackPrompts.askedAboutScanThisVisit)
    }
}
