package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home, before the library's first read: the outline of three Recent rows (72 dp each, as the rows are), only once the
 * read has taken 150 ms, and never once the library has been read (an empty library gets its own words instead).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class HomeRecentOutlineTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(minOf(50L, left))
            left -= 50L
        }
    }

    @Test fun theOutlineOfTheRecentRowsShowsWhileTheLibraryIsBeingRead() {
        rule.mainClock.autoAdvance = false
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { LibraryScreenForTest(LibraryOverview()) } }
        advance(100)
        rule.onNodeWithTag(HOME_RECENT_LOADING_TAG).assertDoesNotExist()
        advance(250)
        val dp = rule.density.density
        val b = rule.onNodeWithTag(HOME_RECENT_LOADING_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals("three 72 dp rows, 8 dp apart", 3 * 72f + 2 * 8f, b.height / dp, 1f)
        assertTrue("inside the screen: ${b.left / dp}..${b.right / dp}", b.left / dp >= 15f && b.right / dp <= 345.01f)
    }

    @Test fun aLibraryThatHasBeenReadShowsNoOutline() {
        rule.mainClock.autoAdvance = false
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { LibraryScreenForTest(LibraryOverview(revision = 1L)) } }
        advance(400)
        rule.onNodeWithTag(HOME_RECENT_LOADING_TAG).assertDoesNotExist()
        rule.onNodeWithTag("home_empty").assertExists()
    }
}
