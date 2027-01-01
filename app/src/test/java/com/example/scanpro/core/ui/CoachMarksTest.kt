package com.example.scanpro.core.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.GuideDark
import com.example.scanpro.core.designsystem.GuideLight
import com.example.scanpro.core.designsystem.GuideNewDark
import com.example.scanpro.core.designsystem.GuideNewLight
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.FirstRunHints
import kotlinx.coroutines.delay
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

/** The tour engine itself: a card is only ever drawn for a button that is really there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class CoachMarksTest {
    @get:Rule(order = 0) val screen = ScreenSetup("w360dp-h640dp-xhdpi", 1f)
    @get:Rule(order = 1) val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val coach = CoachChecks(rule)

    @Before fun fresh() = FirstRunHints.reset(context)

    private fun step(key: String, title: String = key) = CoachStep(key, title, "One short sentence.", Icons.Default.Add)
    private fun unseen(id: String) = FirstRunHints.isUnseen(context, FirstRunHints.tourKey(id))
    private fun show(content: @Composable () -> Unit) = rule.setContent { CoachHost { ScanProTheme { content() } } }
    private fun settle() { rule.mainClock.advanceTimeBy(4_000); rule.waitForIdle() }

    @Test fun aTargetThatNeverAppearsShowsNothingAndIsNotSeen() {
        show { Box(Modifier.fillMaxSize()) { CoachTour("none", listOf(step("missing"))) } }
        settle()
        assertFalse(coach.overlayShown)
        assertFalse(coach.cardShown)
        assertTrue(unseen("none"))
        assertTrue("the session is not used up", FirstRunHints.mayStartTour(context, "other"))
    }

    @Test fun aMissingStepIsLeftOutAndTheNextOneShows() {
        show {
            Box(Modifier.fillMaxSize()) {
                CoachTour("skip", listOf(step("missing"), step("there")))
                Button({}, Modifier.align(Alignment.BottomCenter).padding(16.dp).coachTarget("there")) { Text("There") }
            }
        }
        rule.waitUntil(5_000) { coach.cardShown }
        rule.waitForIdle()
        assertEquals("there", coach.words().first())
        coach.assertPointsAt("there")
    }

    @Test fun aButtonBelowTheFoldThatComesLateIsScrolledTo() {
        var late by mutableStateOf(false)
        show {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                CoachTour("late", listOf(step("low")))
                LaunchedEffect(Unit) { delay(300); late = true }
                Spacer(Modifier.height(1500.dp))
                if (late) Button({}, Modifier.fillMaxWidth().coachTarget("low")) { Text("Low") }
                Spacer(Modifier.height(400.dp))
            }
        }
        rule.waitUntil(8_000) { coach.cardShown }
        rule.waitForIdle()
        coach.assertPointsAt("low")
    }

    @Test fun aButtonThatGoesAwayTakesItsCardAway() {
        var there by mutableStateOf(true)
        show {
            Box(Modifier.fillMaxSize()) {
                CoachTour("gone", listOf(step("button")))
                if (there) Button({}, Modifier.align(Alignment.Center).coachTarget("button")) { Text("Button") }
            }
        }
        rule.waitUntil(5_000) { coach.cardShown }
        there = false
        settle()
        assertFalse(coach.cardShown)
        assertFalse(coach.overlayShown)
    }

    @Test fun theDimCoversTheWholeScreenFromInsideADialogToo() {
        show {
            Dialog({}) {
                Box(Modifier.fillMaxWidth().height(300.dp).padding(24.dp)) {
                    CoachTour("dialog", listOf(step("inner")))
                    Button({}, Modifier.align(Alignment.Center).coachTarget("inner")) { Text("Inner") }
                }
            }
        }
        rule.waitUntil(5_000) { coach.cardShown }
        rule.waitForIdle()
        coach.assertPointsAt("inner")
    }

    @Test fun twoToursNeverShowTogetherAndTheSecondWaitsForAnotherSession() {
        FirstRunHints.tourStarted(context, "old") // the very first tour ever, which does not count
        show {
            Box(Modifier.fillMaxSize()) {
                CoachTour("a", listOf(step("one", "A")))
                CoachTour("b", listOf(step("one", "B")))
                Button({}, Modifier.align(Alignment.Center).coachTarget("one")) { Text("One") }
            }
        }
        rule.waitUntil(5_000) { coach.cardShown }
        rule.waitForIdle()
        coach.words() // fails when there are two cards
    }

    @Test fun cardTextIsReadableInBothThemes() {
        for (c in listOf(GuideLight, GuideDark, GuideNewLight, GuideNewDark)) for (behind in listOf(c.top, c.bottom)) {
            assertTrue("title on $behind", contrast(c.title, behind) >= 4.5f)
            assertTrue("body on $behind", contrast(c.body, behind) >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
