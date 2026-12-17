package com.example.scanpro.feature.phonepdfs

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Files > Processed: the full lists that left the Tools tab. Results list with the five actions the Tools rows had; the
 * Opened list with Open, Use with a tool, Remove from recent and Clear; and the route Home's See all and the "Made in
 * ScanAnyTime" tile use lands on the list it names.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ProcessedFilesScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private val made = listOf(
        ToolResultFile(File(context.cacheDir, "Merged one.pdf"), 2048, 2_000),
        ToolResultFile(File(context.cacheDir, "Compressed two.pdf"), 1024, 1_000)
    )
    private val opened = listOf(
        RecentPdf(Uri.parse("content://docs/1"), "Invoice.pdf", 5_000),
        RecentPdf(Uri.parse("content://docs/2"), "Report.pdf", 4_000)
    )

    private val log = mutableListOf<String>()
    private val actions = ToolResultActions(
        open = { log += "open:${it.name}" },
        share = { log += "share:${it.name}" },
        save = { log += "save:${it.name}" },
        useWithTool = { item, tool -> log += "use:${item.name}:${tool.id}" },
        delete = { log += "delete:${it.name}" }
    )

    private fun show(kind: ProcessedKind, results: List<ToolResultFile> = made, recents: List<RecentPdf> = opened) {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ProcessedFilesScreen(
                    initialKind = kind,
                    results = results,
                    opened = recents,
                    actions = actions,
                    onOpenRecent = { log += "openRecent:${it.name}" },
                    onUseRecentWithTool = { pdf, tool -> log += "useRecent:${pdf.name}:$tool" },
                    onForgetRecent = { log += "forget:${it.name}" },
                    onClearRecent = { log += "clear" },
                    onBack = {},
                    snackbarHostState = remember { SnackbarHostState() }
                )
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)

    private fun openMenuOf(name: String) {
        compose.onAllNodesWithContentDescription("${text(R.string.common_more)}: $name")[0].performClick()
    }

    @Test
    fun resultsListHasOpenShareSaveUseWithToolAndDelete() {
        show(ProcessedKind.RESULTS)
        assertEquals(2, compose.onAllNodesWithTag("processed-row").fetchSemanticsNodes().size)
        openMenuOf("Merged one.pdf")
        compose.onNodeWithText(text(R.string.tools_recent_open)).performClick()
        openMenuOf("Merged one.pdf")
        compose.onNodeWithText(text(R.string.common_share)).performClick()
        openMenuOf("Merged one.pdf")
        compose.onNodeWithText(text(R.string.tools_results_save)).performClick()
        openMenuOf("Merged one.pdf")
        compose.onNodeWithText(text(R.string.tools_recent_use_with_tool)).performClick()
        compose.onNodeWithText(text(R.string.tools_card_compress)).performClick()
        // Delete asks first.
        openMenuOf("Merged one.pdf")
        compose.onNodeWithText(text(R.string.tools_results_delete)).performClick()
        assertTrue("delete must wait for the confirmation", log.none { it.startsWith("delete") })
        compose.onNodeWithText(text(R.string.tools_results_delete_title)).assertIsDisplayed()
        compose.onAllNodes(androidx.compose.ui.test.hasText(text(R.string.tools_results_delete)) and androidx.compose.ui.test.hasClickAction())[0].performClick()
        assertEquals(
            listOf("open:Merged one.pdf", "share:Merged one.pdf", "save:Merged one.pdf", "use:Merged one.pdf:compress", "delete:Merged one.pdf"),
            log
        )
    }

    @Test
    fun openedListHasOpenUseWithToolRemoveAndClear() {
        show(ProcessedKind.OPENED)
        assertEquals(2, compose.onAllNodesWithTag("processed-row").fetchSemanticsNodes().size)
        openMenuOf("Invoice.pdf")
        compose.onNodeWithText(text(R.string.tools_recent_open)).performClick()
        openMenuOf("Invoice.pdf")
        compose.onNodeWithText(text(R.string.tools_recent_remove_from_recent)).performClick()
        compose.onNodeWithText(text(R.string.tools_recent_remove_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_recent_remove)).performClick()
        compose.onNodeWithText(text(R.string.tools_recent_clear)).performClick()
        compose.onNodeWithText(text(R.string.tools_recent_clear_title)).assertIsDisplayed()
        compose.onAllNodes(androidx.compose.ui.test.hasText(text(R.string.tools_recent_clear)) and androidx.compose.ui.test.hasClickAction())[1].performClick()
        assertEquals(listOf("openRecent:Invoice.pdf", "forget:Invoice.pdf", "clear"), log)
    }

    @Test
    fun theChipsSwitchBetweenTheTwoLists() {
        show(ProcessedKind.RESULTS)
        compose.onNodeWithText("Merged one.pdf").assertIsDisplayed()
        compose.onNodeWithTag("processed-chip-opened").performClick()
        compose.onNodeWithText("Invoice.pdf").assertIsDisplayed()
        compose.onNodeWithTag("processed-chip-results").performClick()
        compose.onNodeWithText("Merged one.pdf").assertIsDisplayed()
    }

    @Test
    fun anEmptyListSaysWhatWillAppearThere() {
        show(ProcessedKind.RESULTS, results = emptyList())
        compose.onNodeWithText(text(R.string.processed_empty_results)).assertIsDisplayed()
        compose.onNodeWithTag("processed-chip-opened").performClick()
        compose.onNodeWithText("Invoice.pdf").assertIsDisplayed()
    }

    /** The route Home's See all and Files' tile navigate to opens the list it names (what NavHost does with the argument). */
    @Test
    fun theProcessedRouteLandsOnTheListItNames() {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val nav = rememberNavController()
                var started by remember { mutableStateOf(false) }
                NavHost(nav, startDestination = "start") {
                    composable("start") {
                        androidx.compose.material3.Text("start")
                        if (!started) { started = true; nav.navigate(ScanProDestinations.processed(ProcessedKind.OPENED.name)) }
                    }
                    composable(
                        ScanProDestinations.PROCESSED,
                        arguments = listOf(navArgument(ScanProDestinations.PROCESSED_KIND_ARG) { type = NavType.StringType; defaultValue = ProcessedKind.RESULTS.name })
                    ) { entry ->
                        ProcessedFilesScreen(
                            initialKind = ProcessedKind.fromArg(entry.arguments?.getString(ScanProDestinations.PROCESSED_KIND_ARG)),
                            results = made, opened = opened, actions = actions,
                            onOpenRecent = {}, onUseRecentWithTool = { _, _ -> }, onForgetRecent = {}, onClearRecent = {}, onBack = {},
                            snackbarHostState = remember { SnackbarHostState() }
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Invoice.pdf").assertIsDisplayed()
        assertEquals(ProcessedKind.RESULTS, ProcessedKind.fromArg(null))
        assertEquals(ProcessedKind.OPENED, ProcessedKind.fromArg("OPENED"))
        assertEquals(ProcessedKind.RESULTS, ProcessedKind.fromArg("nonsense"))
    }
}
