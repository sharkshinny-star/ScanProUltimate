package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.example.scanpro.core.operations.SavedScanAnnouncement
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.navigation.navigateToTopLevel
import com.example.scanpro.navigation.openSavedScan
import com.example.scanpro.navigation.showSavingScan
import com.example.scanpro.ui.followSavedScan
import com.example.scanpro.ui.opensSavedScanFrom
import com.example.scanpro.ui.savingScreenFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U29 flow (W3-C): Save in the review -> "Saving your scan" -> the new document (whose screen shows the Scan saved sheet),
 * never through Home; a failed save stays on the saving screen with Unsaved scans; Back leaves it without cancelling.
 * The real navigation helpers and decision functions run on a NavHost of the real routes with stub screens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SavingScanFlowTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var nav: NavHostController
    private val visited = mutableListOf<String?>()

    private fun setUpGraph(start: String = ScanProDestinations.TOOLS) {
        rule.setContent {
            nav = rememberNavController()
            LaunchedEffect(nav) { nav.currentBackStackEntryFlow.collect { visited += it.destination.route } }
            NavHost(nav, startDestination = ScanProDestinations.HOME) {
                composable(ScanProDestinations.HOME) { Text("home screen") }
                composable(ScanProDestinations.FILES) { Text("files screen") }
                composable(ScanProDestinations.TOOLS) { Text("tools screen") }
                composable(ScanProDestinations.CAMERA_ROUTE) { Text("camera screen") }
                composable(
                    ScanProDestinations.SAVING_SCAN_ROUTE,
                    arguments = listOf(
                        navArgument(ScanProDestinations.SAVING_PAGES_ARG) { type = NavType.IntType; defaultValue = 0 },
                        navArgument(ScanProDestinations.SAVING_SESSION_ARG) { type = NavType.StringType; defaultValue = "" }
                    )
                ) { Text("saving screen") }
                composable(ScanProDestinations.DOCUMENT) { Text("document screen") }
                composable(ScanProDestinations.KEPT_SCANS) { Text("unsaved scans screen") }
            }
        }
        rule.runOnUiThread { if (start != ScanProDestinations.HOME) nav.navigateToTopLevel(start) }
        rule.waitForIdle()
    }

    private fun route() = nav.currentBackStackEntry?.destination?.route
    private fun onUi(block: () -> Unit) { rule.runOnUiThread(block); rule.waitForIdle() }

    private fun openCameraAndSave() {
        onUi { nav.navigate(ScanProDestinations.CAMERA) }
        assertEquals(ScanProDestinations.CAMERA_ROUTE, route())
        // The camera's onComplete, as ScanProNavHost does it.
        onUi { nav.showSavingScan(pages = 4, session = "s1", leaving = nav.currentBackStackEntry!!.destination.id) }
    }

    @Test fun saveGoesToSavingThenStraightToTheDocument_neverHome() {
        setUpGraph(start = ScanProDestinations.TOOLS)
        openCameraAndSave()
        assertEquals(ScanProDestinations.SAVING_SCAN_ROUTE, route())
        rule.onNodeWithTextExists("saving screen")
        // The camera is gone from the stack: Back from the saving screen never returns to it.
        assertFalse(nav.currentBackStack.value.any { it.destination.route == ScanProDestinations.CAMERA_ROUTE })

        // The worker announced the document: the shell opens it from the saving screen.
        assertTrue(opensSavedScanFrom(route()))
        onUi { nav.openSavedScan("doc1") }
        assertEquals(ScanProDestinations.DOCUMENT, route())
        rule.onNodeWithTextExists("document screen")
        assertEquals("doc1", nav.currentBackStackEntry!!.arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG))
        // The saving screen is replaced, so Back from the document returns to where the scan was started.
        assertFalse(nav.currentBackStack.value.any { it.destination.route == ScanProDestinations.SAVING_SCAN_ROUTE })
        assertFalse("Home was never shown on the way", visited.drop(visited.indexOf(ScanProDestinations.CAMERA_ROUTE)).contains(ScanProDestinations.HOME))
        onUi { nav.popBackStack() }
        assertEquals(ScanProDestinations.TOOLS, route())
    }

    @Test fun backOnTheSavingScreenLeavesToWhereTheScanStartedAndTheDocumentStillOpensFromThere() {
        setUpGraph(start = ScanProDestinations.FILES)
        openCameraAndSave()
        onUi { nav.popBackStack() } // the Back arrow: nothing is cancelled, the work belongs to the worker
        assertEquals(ScanProDestinations.FILES, route())
        // Later the scan finishes: from a tab it opens by itself (existing behaviour), over Files, not Home.
        assertTrue(opensSavedScanFrom(route()))
        onUi { nav.openSavedScan("doc1") }
        assertEquals(ScanProDestinations.DOCUMENT, route())
        onUi { nav.popBackStack() }
        assertEquals(ScanProDestinations.FILES, route())
    }

    @Test fun aGoogleScanStartedFromATabOpensTheSavingScreenOverThatTab() {
        setUpGraph(start = ScanProDestinations.TOOLS)
        assertTrue(savingScreenFor(route()))
        onUi { nav.showSavingScan(pages = 3, session = "google_1") }
        assertEquals(ScanProDestinations.SAVING_SCAN_ROUTE, route())
        assertEquals(3, nav.currentBackStackEntry!!.arguments?.getInt(ScanProDestinations.SAVING_PAGES_ARG))
        // A second start while it is open does not stack another one (the camera already opened it).
        assertFalse(savingScreenFor(route()))
        onUi { nav.popBackStack() }
        assertEquals(ScanProDestinations.TOOLS, route())
    }

    /** Each announcement the shell made, with whether it was for an earlier scan. */
    private val announced = mutableListOf<Pair<String, Boolean>>()

    private fun finish(saved: SavedScanAnnouncement) = onUi { nav.followSavedScan(saved) { earlier -> announced += saved.id to earlier } }

    @Test fun anEarlierScanThatFinishesDoesNotReplaceTheSavingScreenOfTheNextOne() {
        setUpGraph(start = ScanProDestinations.TOOLS)
        openCameraAndSave() // scan s1
        onUi { nav.popBackStack() }
        onUi { nav.navigate(ScanProDestinations.CAMERA) }
        onUi { nav.showSavingScan(pages = 1, session = "s2", leaving = nav.currentBackStackEntry!!.destination.id) }

        finish(SavedScanAnnouncement("doc1", "s1"))
        assertEquals(ScanProDestinations.SAVING_SCAN_ROUTE, route())
        assertEquals(listOf("doc1" to true), announced)
        finish(SavedScanAnnouncement("doc2", "s2"))
        assertEquals(ScanProDestinations.DOCUMENT, route())
        assertEquals("doc2", nav.currentBackStackEntry!!.arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG))
    }

    @Test fun aFailedSaveGoesToUnsavedScansAndBackLeavesTheStackClean() {
        setUpGraph(start = ScanProDestinations.TOOLS)
        openCameraAndSave()
        // "Unsaved scans" on the failed screen replaces the saving screen (as ScanProNavHost does).
        onUi {
            nav.navigate(ScanProDestinations.KEPT_SCANS) {
                popUpTo(ScanProDestinations.SAVING_SCAN_ROUTE) { inclusive = true }
                launchSingleTop = true
            }
        }
        assertEquals(ScanProDestinations.KEPT_SCANS, route())
        onUi { nav.popBackStack() }
        assertEquals(ScanProDestinations.TOOLS, route())
    }

    @Test fun aScanFinishingWhileADocumentIsOpenIsAnnouncedNotOpened() {
        setUpGraph(start = ScanProDestinations.TOOLS)
        onUi { nav.navigate(ScanProDestinations.document("other")) }
        assertFalse(opensSavedScanFrom(route()))
        finish(SavedScanAnnouncement("doc1", "s1"))
        assertEquals("other", nav.currentBackStackEntry!!.arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG))
        assertEquals(listOf("doc1" to false), announced)
    }

    @Test fun aScanTheSavingScreenHasAlreadyOpenedIsNotAnnouncedOverItsOwnDocument() {
        setUpGraph(start = ScanProDestinations.TOOLS)
        openCameraAndSave()
        onUi { nav.openSavedScan("doc1") } // the saving screen's own timer was first
        finish(SavedScanAnnouncement("doc1", "s1"))
        assertEquals("doc1", nav.currentBackStackEntry!!.arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG))
        assertEquals(1, nav.currentBackStack.value.count { it.destination.route == ScanProDestinations.DOCUMENT })
        assertTrue("no Scan saved message over the open document: $announced", announced.isEmpty())
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onNodeWithTextExists(text: String) {
        onNode(androidx.compose.ui.test.hasText(text)).assertExists()
    }
}
