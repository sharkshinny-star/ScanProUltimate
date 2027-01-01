package com.example.scanpro.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tour card on a phone: Skip and Next are on screen on the first step, and Skip ends the tour once. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class HomeTourLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun firstStepShowsSkipAndNextAndSkipEndsTheTour() {
        var done = 0
        rule.setContent { MaterialTheme { HomeTourDialog(onDone = { done++ }) } }
        rule.onNodeWithText("Skip").assertIsDisplayed()
        rule.onNodeWithText("Next").assertIsDisplayed()
        rule.onNodeWithText("Skip").performClick()
        assertEquals(1, done)
    }

    /** F1011: someone who has scanned already is not shown how to scan. */
    @Test fun afterAScanTheTourLeavesOutTheScanStep() {
        rule.setContent { MaterialTheme { HomeTourDialog(onDone = {}, hasScanned = true) } }
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        rule.onNodeWithText(app.getString(com.example.scanpro.R.string.hint_tour_scan_title)).assertDoesNotExist()
    }
}
