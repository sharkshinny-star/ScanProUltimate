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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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

/** "How did your scan turn out?" in the "Scan saved" sheet: three faces, what is wrong, and the button that mends it. */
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

    private fun there(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }

    private fun capture(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun check(fontScale: Float) {
        show(fontScale)
        for (face in ScanFace.entries) rule.onNodeWithTag("scan_face_${face.name}").getUnclippedBoundsInRoot().let {
            assertTrue("$face: $it", it.left >= 0.dp && it.right <= 360.dp && it.right - it.left >= 48.dp && it.bottom - it.top >= 48.dp)
        }
        tap("scan_face_SAD")
        assertFalse("nothing to mend before an issue is chosen", there("scan_question_send"))
        ScanIssue.entries.forEach { issue ->
            val b = rule.onNodeWithTag("scan_issue_${issue.name}").performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$issue leaves the card: $b", b.left >= 0.dp && b.right <= 360.dp)
        }
        tap("scan_issue_EDGES")
        rule.onNodeWithTag("scan_question_send").performScrollTo().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("scan_fix_CROP").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(ScanFix.CROP), fixes)
    }

    @Test fun normalText() = check(1f)
    @Test fun largeText() = check(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamil() = check(1f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamilLargeText() = check(2f)

    @Test fun aHappyFaceSaysThanksAndFoldsAway() {
        show(1f)
        tap("scan_face_HAPPY")
        rule.onNodeWithText("Glad it came out well").assertExists()
        assertFalse(there(SCAN_FACES_TAG))
        assertFalse(there("scan_question_send"))
        rule.mainClock.advanceTimeBy(4_000)
        rule.waitForIdle()
        assertFalse("the card folds away by itself", there(SCAN_QUESTION_TAG))
    }

    /** The faces stay after a sad one, so a slip can be put right; one issue is open at a time, each with its own fix. */
    @Test fun anAnswerCanBeChanged() {
        show(1f)
        capture("scan_question_first")
        tap("scan_face_SAD"); tap("scan_issue_BLURRY")
        capture("scan_question_sad")
        assertTrue(there("scan_fix_RETAKE"))
        tap("scan_issue_DARK")
        assertTrue(there("scan_fix_CLEAN_UP")); assertFalse(there("scan_fix_RETAKE"))
        tap("scan_issue_OTHER")
        assertTrue("something else can still be told by email", there("scan_question_send")); assertFalse(there("scan_fix_CLEAN_UP"))
        tap("scan_face_HAPPY")
        assertFalse(there("scan_issue_OTHER"))
    }

    @Test fun askedOnceAndNeverInTheVisitOfThePlayCard() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(FeedbackPrompts.scanQuestionDue(context))
        FeedbackPrompts.markScanQuestionShown(context)
        assertFalse(FeedbackPrompts.scanQuestionDue(context))
        assertTrue(FeedbackPrompts.askedAboutScanThisVisit)
    }
}
