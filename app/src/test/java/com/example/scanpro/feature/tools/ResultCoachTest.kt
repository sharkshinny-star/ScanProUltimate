package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.imaging.PdfToolResult
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The first-time tour on the result card: Save to device, Share (with a preview of real apps) and Preview PDF. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class ResultCoachTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var generation by mutableIntStateOf(0)
    private var saved = 0

    @Before fun arm() { FirstRunHints.arm(context) }

    private fun result(): PdfToolResult {
        val pdf = File(context.cacheDir, "coach_result.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        return PdfToolResult(outputFile = pdf, pageCount = 2, originalSizeBytes = 0, outputSizeBytes = pdf.length(), message = "")
    }

    private fun render(env: ResultCoachEnv = ResultCoachEnv(talkBack = false), fontScale: Float = 1f) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                MaterialTheme {
                    key(generation) { ResultDialog(result(), onDismiss = {}, onView = {}, onSaveAs = { saved++ }, coachEnv = env) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)
    private fun shown(id: Int) = rule.onAllNodesWithText(text(id)).fetchSemanticsNodes().isNotEmpty()
    private fun overlayShown() = rule.onAllNodesWithTag("coach-overlay").fetchSemanticsNodes().isNotEmpty()
    private fun next() { rule.onNodeWithTag("coach-next").performClick(); rule.waitForIdle() }

    @Test fun firstShowWalksThroughTheStepsAndGotItSavesSeen() {
        render()
        assertTrue(overlayShown())
        assertTrue(shown(R.string.coach_save_body))
        assertFalse(shown(R.string.coach_share_body))
        next()
        assertTrue(shown(R.string.coach_share_body))
        // No share targets resolve under Robolectric: generic stand-ins, not made-up brands.
        assertEquals(1, rule.onAllNodesWithTag("coach-share-generic").fetchSemanticsNodes().size)
        assertTrue(shown(R.string.coach_generic_chat) && shown(R.string.coach_generic_mail) && shown(R.string.coach_generic_cloud))
        next()
        assertTrue(shown(R.string.coach_preview_body))
        assertTrue(shown(R.string.coach_got_it))
        assertTrue(FirstRunHints.isDue(context, RESULT_TOUR_KEY))
        next()
        assertFalse(overlayShown())
        assertFalse(FirstRunHints.isDue(context, RESULT_TOUR_KEY))
        // A second show displays nothing.
        generation++
        rule.waitForIdle()
        assertFalse(overlayShown())
    }

    @Test fun skipSavesSeen() {
        render()
        rule.onNodeWithTag("coach-skip").performClick()
        rule.waitForIdle()
        assertFalse(overlayShown())
        assertFalse(FirstRunHints.isDue(context, RESULT_TOUR_KEY))
    }

    @Test fun realShareAppsAreShownWhenTheyResolve() {
        val app = ShareTarget("Some app", android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888))
        render(ResultCoachEnv(talkBack = false, shareTargets = { listOf(app) }))
        next()
        assertEquals(1, rule.onAllNodesWithTag("coach-share-apps").fetchSemanticsNodes().size)
        assertTrue(rule.onAllNodesWithText("Some app").fetchSemanticsNodes().isNotEmpty())
        assertEquals(0, rule.onAllNodesWithTag("coach-share-generic").fetchSemanticsNodes().size)
    }

    @Test fun tappingTheHighlightedButtonDoesItsActionAndEndsTheTour() {
        render()
        assertTrue(rule.onAllNodesWithTag("result-save-hint").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("result-save").performClick()
        rule.waitForIdle()
        assertEquals(1, saved)
        assertFalse(overlayShown())
        assertFalse(FirstRunHints.isDue(context, RESULT_TOUR_KEY))
        // The light hint goes once Save to device has been used.
        assertEquals(0, rule.onAllNodesWithTag("result-save-hint").fetchSemanticsNodes().size)
        assertTrue(ResultSaveHint.used(context))
    }

    @Test fun talkBackHearsTheTipInsteadOfAnOverlay() {
        val spoken = mutableListOf<String>()
        render(ResultCoachEnv(talkBack = true, announce = { spoken += it }))
        assertFalse(overlayShown())
        assertEquals(1, spoken.size)
        assertTrue(spoken.single().contains(text(R.string.coach_save_body)) && spoken.single().contains(text(R.string.coach_share_body)))
        assertFalse(FirstRunHints.isDue(context, RESULT_TOUR_KEY))
    }

    @Test fun neverShownBeforeTheWelcomeHasArmedTheTips() {
        context.getSharedPreferences("first_run_hints", 0).edit().clear().commit()
        render()
        assertFalse(overlayShown())
    }

    private fun assertBubbleClearOfTarget(targetTag: String) {
        val overlay = rule.onNodeWithTag("coach-overlay").fetchSemanticsNode().boundsInRoot
        val bubble = rule.onNodeWithTag("coach-bubble").fetchSemanticsNode().boundsInRoot
        val target = rule.onNodeWithTag(targetTag).fetchSemanticsNode().boundsInRoot
        assertTrue("bubble $bubble leaves overlay $overlay", bubble.left >= overlay.left - 1 && bubble.right <= overlay.right + 1 && bubble.top >= overlay.top - 1 && bubble.bottom <= overlay.bottom + 1)
        assertFalse("bubble $bubble covers $targetTag $target", bubble.overlaps(target))
    }

    private fun walk() {
        for (tag in listOf("result-save", "result-share", "result-open")) {
            rule.waitUntil(3_000) { rule.onAllNodesWithTag("coach-bubble").fetchSemanticsNodes().isNotEmpty() }
            assertBubbleClearOfTarget(tag)
            if (tag != "result-open") next()
        }
    }

    @Test fun bubbleStaysOnScreenAndClearOfTheButtonAt360dpAndDoubleText() {
        render(fontScale = 2f)
        walk()
    }

    @Test @Config(qualifiers = "ta-w360dp-h740dp-xxhdpi")
    fun bubbleStaysOnScreenAndClearOfTheButtonInTamil() {
        render(fontScale = 2f)
        walk()
    }
}

private fun Rect.overlaps(o: Rect) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
