package com.example.scanpro.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M4: the viewer's tool menu hands a PDF to Tools. When the viewer was opened from Tools (Home > Tools > Viewer), the
 * switch must land on the Tools screen itself, not restore the same viewer with the request hidden underneath.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ToolHandOverNavTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController

    private fun setUp() {
        rule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = ScanProDestinations.HOME) {
                composable(ScanProDestinations.HOME) { Text("home") }
                composable(ScanProDestinations.FILES) { Text("files") }
                composable(ScanProDestinations.TOOLS) { Text("tools") }
                composable(VIEWER) { Text("viewer") }
            }
        }
        rule.waitForIdle()
    }

    private fun onUi(block: () -> Unit) { rule.runOnUiThread(block); rule.waitForIdle() }
    private fun route() = nav.currentBackStackEntry?.destination?.route

    @Test fun fromAViewerOpenedInToolsTheToolsScreenShows() {
        setUp()
        onUi { nav.navigateToTopLevel(ScanProDestinations.TOOLS) }
        onUi { nav.navigate(VIEWER) }
        onUi { nav.showToolsForHandOver() }
        assertEquals(ScanProDestinations.TOOLS, route())
        assertFalse(nav.currentBackStack.value.any { it.destination.route == VIEWER })
    }

    @Test fun fromFilesWithAViewerSavedInToolsTheToolsScreenShows() {
        setUp()
        onUi { nav.navigateToTopLevel(ScanProDestinations.TOOLS) }
        onUi { nav.navigate(VIEWER) }
        onUi { nav.navigateToTopLevel(ScanProDestinations.FILES) }
        onUi { nav.navigate(VIEWER) }
        onUi { nav.showToolsForHandOver() }
        assertEquals(ScanProDestinations.TOOLS, route())
    }

    @Test fun aPlainSwitchStillLandsOnTools() {
        setUp()
        onUi { nav.showToolsForHandOver() }
        assertEquals(ScanProDestinations.TOOLS, route())
    }

    private fun origin() = ToolsOrigin.fromBundle(nav.getBackStackEntry(ScanProDestinations.TOOLS).savedStateHandle[ScanProDestinations.TOOLS_ORIGIN_KEY])

    /** Closing a tool goes back to where its file was handed over: the tab... */
    @Test fun closingAToolReturnsToTheTabItsFileCameFrom() {
        setUp()
        onUi { nav.navigateToTopLevel(ScanProDestinations.FILES) }
        onUi { nav.showToolsKeepingOrigin() }
        assertEquals(ScanProDestinations.TOOLS, route())
        assertEquals(ToolsOrigin(ScanProDestinations.FILES), origin())
        onUi { nav.returnToOrigin(origin()!!) }
        assertEquals(ScanProDestinations.FILES, route())
    }

    /** ...or the viewer that stood on it, opened once, with the tab under it for the next Back. */
    @Test fun closingAToolReturnsToTheViewerItsFileCameFrom() {
        rule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = ScanProDestinations.HOME) {
                composable(ScanProDestinations.HOME) { Text("home") }
                composable(ScanProDestinations.FILES) { Text("files") }
                composable(ScanProDestinations.TOOLS) { Text("tools") }
                composable(ScanProDestinations.PDF_VIEWER) { Text("viewer") }
            }
        }
        rule.waitForIdle()
        val uri = android.net.Uri.parse("file:///data/Lease & terms.pdf")
        onUi { nav.navigateToTopLevel(ScanProDestinations.FILES) }
        onUi { nav.navigate(ScanProDestinations.pdfViewer(uri, "Lease & terms")) }
        onUi { nav.showToolsKeepingOrigin() }
        assertEquals(ScanProDestinations.TOOLS, route())
        onUi { nav.returnToOrigin(origin()!!) }
        assertEquals(ScanProDestinations.PDF_VIEWER, route())
        assertEquals(uri.toString(), nav.currentBackStackEntry?.arguments?.getString(ScanProDestinations.PDF_URI_ARG))
        assertEquals(1, nav.currentBackStack.value.count { it.destination.route == ScanProDestinations.PDF_VIEWER })
        onUi { nav.popBackStack() }
        assertEquals(ScanProDestinations.FILES, route())
    }

    private companion object { const val VIEWER = "test_viewer" }
}
