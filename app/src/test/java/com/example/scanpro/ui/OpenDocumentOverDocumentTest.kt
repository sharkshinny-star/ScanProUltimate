package com.example.scanpro.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.navigation.openDocument
import com.example.scanpro.navigation.openSavedScan
import com.example.scanpro.navigation.showSavingScan
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A document opened while another one is on screen (Scan another, Duplicate > Open, a notification) must show. The stub
 * document screen reads its id once in a view model, as DocumentViewModel does, so the text is what the person would see.
 * The stub saving screen reads its scan the same way, as SavingScanViewModel does.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class OpenDocumentOverDocumentTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var nav: NavHostController

    private class DocumentStub(handle: SavedStateHandle) : ViewModel() {
        val id: String = checkNotNull(handle[ScanProDestinations.DOCUMENT_ID_ARG])
    }

    private class SavingStub(handle: SavedStateHandle) : ViewModel() {
        val session: String = checkNotNull(handle[ScanProDestinations.SAVING_SESSION_ARG])
        val pages: Int = checkNotNull(handle[ScanProDestinations.SAVING_PAGES_ARG])
    }

    private fun setUpGraph() {
        rule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = ScanProDestinations.HOME) {
                composable(ScanProDestinations.HOME) { Text("home screen") }
                composable(ScanProDestinations.CAMERA_ROUTE) { Text("camera screen") }
                composable(
                    ScanProDestinations.SAVING_SCAN_ROUTE,
                    arguments = listOf(
                        navArgument(ScanProDestinations.SAVING_PAGES_ARG) { type = NavType.IntType; defaultValue = 0 },
                        navArgument(ScanProDestinations.SAVING_SESSION_ARG) { type = NavType.StringType; defaultValue = "" }
                    )
                ) {
                    val saving = viewModel<SavingStub>(
                        factory = viewModelFactory { initializer { SavingStub(createSavedStateHandle()) } }
                    )
                    Column {
                        Text("saving screen")
                        Text("session ${saving.session}, ${saving.pages} pages")
                    }
                }
                composable(ScanProDestinations.DOCUMENT) {
                    val document = viewModel<DocumentStub>(
                        factory = viewModelFactory { initializer { DocumentStub(createSavedStateHandle()) } }
                    )
                    Text("document ${document.id}")
                }
            }
        }
        rule.waitForIdle()
    }

    private fun onUi(block: () -> Unit) { rule.runOnUiThread(block); rule.waitForIdle() }
    private fun shows(text: String) { rule.onNodeWithText(text).assertIsDisplayed() }
    private fun routes() = nav.currentBackStack.value.mapNotNull { it.destination.route }

    private fun scanAnotherAndSave() {
        onUi { nav.navigate(ScanProDestinations.CAMERA) }
        onUi { nav.showSavingScan(pages = 2, session = "s1", leaving = nav.currentBackStackEntry!!.destination.id) }
        shows("saving screen")
    }

    @Test fun aDocumentOpenedOverAnotherShowsAndBackReturnsToTheFirst() {
        setUpGraph()
        onUi { nav.openDocument("a") }
        onUi { nav.openDocument("b") }
        shows("document b")
        onUi { nav.popBackStack() }
        shows("document a")
    }

    @Test fun openingTheDocumentAlreadyOnScreenAddsNothing() {
        setUpGraph()
        onUi { nav.openDocument("b") }
        onUi { nav.openDocument("b") }
        shows("document b")
        assertEquals(1, routes().count { it == ScanProDestinations.DOCUMENT })
    }

    @Test fun scanAnotherFromASavedScanShowsTheNewScan() {
        setUpGraph()
        onUi { nav.openDocument("a") }
        scanAnotherAndSave()
        onUi { nav.openSavedScan("b") }
        shows("document b")
        assertEquals(0, routes().count { it == ScanProDestinations.SAVING_SCAN_ROUTE })
        onUi { nav.popBackStack() }
        shows("document a")
    }

    @Test fun aSavedScanAlreadyOpenUnderTheSavingScreenIsReturnedTo() {
        setUpGraph()
        onUi { nav.openDocument("a") }
        scanAnotherAndSave()
        onUi { nav.openSavedScan("a") }
        shows("document a")
        assertEquals(1, routes().count { it == ScanProDestinations.DOCUMENT })
        assertEquals(0, routes().count { it == ScanProDestinations.SAVING_SCAN_ROUTE })
    }

    @Test fun aScanSavedOverTheSavingScreenOfAnEarlierOneShowsItsOwnSave() {
        setUpGraph()
        onUi { nav.navigate(ScanProDestinations.CAMERA) }
        onUi { nav.showSavingScan(pages = 3, session = "s1", leaving = nav.currentBackStackEntry!!.destination.id) }
        shows("session s1, 3 pages")
        // A tile, widget or shortcut scan opens the camera over the saving screen.
        onUi { nav.navigate(ScanProDestinations.CAMERA) }
        onUi { nav.showSavingScan(pages = 5, session = "s2", leaving = nav.currentBackStackEntry!!.destination.id) }
        shows("session s2, 5 pages")
        assertEquals(1, routes().count { it == ScanProDestinations.SAVING_SCAN_ROUTE })
        assertEquals(0, routes().count { it == ScanProDestinations.CAMERA_ROUTE })
        onUi { nav.popBackStack() }
        shows("home screen")
    }
}
