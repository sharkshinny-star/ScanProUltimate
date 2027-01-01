package com.example.scanpro.feature.tools

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.navigation.navigateToTopLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R3-M1: Back on Tools while a job runs in the background must not pop the Tools entry (its view model owns the job):
 * the shell goes to Home and saves Tools. Without a minimised job Back behaves as it always did.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class KeepUsingBackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController
    private var minimised by mutableStateOf(false)
    private var running by mutableStateOf(false)

    private fun setUp() {
        rule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = ScanProDestinations.HOME) {
                composable(ScanProDestinations.HOME) { Text("home screen") }
                composable(ScanProDestinations.TOOLS) {
                    KeepBackgroundJobOnBack(
                        minimised = minimised, running = running,
                        onBack = { nav.navigateToTopLevel(ScanProDestinations.HOME) }
                    )
                    Text("tools screen")
                }
            }
        }
        rule.runOnUiThread { nav.navigateToTopLevel(ScanProDestinations.TOOLS) }
        rule.waitForIdle()
        assertEquals(ScanProDestinations.TOOLS, nav.currentBackStackEntry?.destination?.route)
    }

    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    @Test fun backWithAMinimisedRunningJobGoesToHomeAndKeepsTheToolsEntryForReturning() {
        setUp()
        val toolsEntry = nav.currentBackStackEntry!!
        minimised = true; running = true
        rule.waitForIdle()
        back()
        assertEquals(ScanProDestinations.HOME, nav.currentBackStackEntry?.destination?.route)
        // Tools was saved, not popped: coming back restores the same entry (so the same view model and its job).
        rule.runOnUiThread { nav.navigateToTopLevel(ScanProDestinations.TOOLS) }
        rule.waitForIdle()
        assertEquals(toolsEntry.id, nav.currentBackStackEntry!!.id)
    }

    @Test fun backWithoutAMinimisedJobStillPopsTools() {
        setUp()
        running = true // running but not minimised: the progress card's own Back handles it
        rule.waitForIdle()
        back()
        // Nothing here handles Back, so the NavHost pops Tools as before.
        assertFalse(nav.currentBackStack.value.any { it.destination.route == ScanProDestinations.TOOLS })
    }
}
