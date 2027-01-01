package com.example.scanpro.core.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.delay

/** The owner's report on Adjust page, 2026-12-27: the page changes while the slider moves, not once it rests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LivePictureTest {
    @get:Rule val rule = createComposeRule()

    @Test fun picturesKeepComingWhileTheSliderMovesAndTheLastOneIsRight() {
        var slider by mutableIntStateOf(0)
        val drawn = mutableListOf<Int>()
        var shown: Int? = null
        rule.mainClock.autoAdvance = false
        rule.setContent {
            // A picture takes 50 ms: three slider steps.
            val picture by rememberLivePicture("page", slider) { delay(50); drawn += it; it }
            shown = picture
        }
        // One second of dragging, a step every frame.
        repeat(60) { rule.runOnUiThread { slider = it + 1 }; rule.mainClock.advanceTimeByFrame() }
        val during = drawn.toList()
        assertTrue("pictures while the finger moves: $during", during.size >= 8)
        assertTrue("the picture on screen is a recent one: $shown", (shown ?: 0) >= 48)
        assertTrue("steps in between are skipped, not queued", during.size < 30)
        rule.mainClock.advanceTimeBy(300)
        assertEquals("and it ends on where the slider rests", 60, shown)
        val rested = drawn.size
        rule.mainClock.advanceTimeBy(2_000)
        assertEquals("nothing is drawn while it rests", rested, drawn.size)
    }
}
