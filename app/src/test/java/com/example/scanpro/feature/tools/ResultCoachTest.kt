package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.CoachChecks
import com.example.scanpro.core.ui.CoachHost
import com.example.scanpro.core.ui.ScreenSetup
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
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The first-time tour of the real result card, with More folded as it opens: Share, then Save to device. The owner's
 * picture showed a card at the top of the screen that pointed at nothing; here each card must sit against its button on a
 * small and a common phone, at normal and double text size, in English and Tamil.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ResultCoachTest(private val size: String, private val fontScale: Float, private val language: String) {
    @get:Rule(order = 0) val screen = ScreenSetup("$language-$size-xhdpi", fontScale)
    @get:Rule(order = 1) val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val coach = CoachChecks(rule)
    private var generation by mutableIntStateOf(0)
    private var saved = 0

    @Before fun fresh() = FirstRunHints.reset(context)

    private fun result(files: Int): PdfToolResult {
        val pdfs = (1..files).map { n -> File(context.cacheDir, "coach_result_$n.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) } }
        return PdfToolResult(
            outputFile = pdfs.first(), parts = if (files > 1) pdfs else emptyList(), pageCount = 2, originalSizeBytes = 0,
            outputSizeBytes = pdfs.sumOf { it.length() }, message = ""
        )
    }

    private fun render(files: Int = 1) {
        rule.setContent {
            CoachHost {
                ScanProTheme { key(generation) { ResultDialog(result(files), onDismiss = {}, onView = {}, onSaveAs = { saved++ }) } }
            }
        }
        rule.waitUntil(5_000) { coach.cardShown }
        rule.waitForIdle()
    }

    private fun name(step: String) = "result_${step}_${size}_${fontScale}_$language"
    private fun unseen() = FirstRunHints.isUnseen(context, FirstRunHints.tourKey(RESULT_TOUR_KEY))

    @Test fun shareThenSaveToDeviceEachPointAtTheirButton() {
        render()
        coach.assertPointsAt("result-share")
        assertEquals(listOf(context.getString(R.string.guide_share_title), context.getString(R.string.guide_share_body)), coach.words())
        assertTrue(context.getString(R.string.common_share) in coach.wordsOf("result-share"))
        coach.picture(name("share"))
        coach.next()
        rule.waitUntil(5_000) { coach.words().first() == context.getString(R.string.guide_save_title) }
        rule.waitForIdle()
        coach.assertPointsAt("result-save")
        assertTrue(context.getString(R.string.tools_results_save) in coach.wordsOf("result-save"))
        coach.picture(name("save"))
        assertTrue(unseen())
        coach.next()
        assertFalse(coach.overlayShown)
        assertFalse(unseen())
        generation++
        rule.waitForIdle()
        assertFalse("a second result shows no tour", coach.overlayShown)
    }

    @Test fun severalFilesAreSaveAllThenShare() {
        render(files = 3)
        coach.assertPointsAt("result-save-all")
        coach.picture(name("saveall"))
        coach.next()
        coach.assertPointsAt("result-share")
        coach.next()
        assertFalse(coach.overlayShown)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun tappingTheLitSaveButtonSavesOnceAndEndsTheTour() {
        render()
        coach.next()
        rule.onNodeWithTag("coach-hole").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(1, saved)
        assertFalse(coach.overlayShown)
        assertFalse(unseen())
        assertTrue(ResultSaveHint.used(context))
        assertEquals(0, rule.onAllNodesWithTag("result-save-hint").fetchSemanticsNodes().size)
    }

    @Test fun skipEndsIt() {
        render()
        rule.onNodeWithTag("coach-skip").performClick()
        rule.waitForIdle()
        assertFalse(coach.overlayShown)
        assertFalse(unseen())
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} text {1} {2}")
        fun screens(): List<Array<Any>> = listOf("w360dp-h640dp", "w412dp-h915dp").flatMap { size ->
            listOf(1f, 2f).flatMap { scale -> listOf("en", "ta").map { arrayOf<Any>(size, scale, it) } }
        }
    }
}
