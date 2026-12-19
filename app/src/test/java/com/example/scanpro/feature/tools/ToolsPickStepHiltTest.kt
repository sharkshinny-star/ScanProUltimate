package com.example.scanpro.feature.tools

import android.content.ComponentName
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.model.ThemeMode
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The Tools tab with its real view model: it lists tools only (no "Made with tools" or "Recent PDFs", which moved to Home and
 * Files > Processed), a tool with a page (W4-B) opens it at once with its recent files and Browse files in the page, and a
 * recent row runs the tool on that file.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = HiltTestApplication::class)
class ToolsPickStepHiltTest {
    private val hilt = HiltAndroidRule(this)
    private val registerHost = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<HiltTestApplication>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, HiltHostActivity::class.java))
        }
    }
    private val compose = createAndroidComposeRule<HiltHostActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(hilt).around(registerHost).around(compose)

    @Inject lateinit var results: ToolResultsStore

    @Before fun inject() {
        hilt.inject()
        ToolsMemory.forgetForTests()
    }

    private fun madeResult(name: String): File {
        val file = File(results.dir(), name).apply { writeText("%PDF-1.4") }
        results.refresh()
        return file
    }

    private fun show() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { PdfToolsScreen(onOpenPdfViewer = { _, _ -> }) } }
        compose.waitForIdle()
    }

    private fun tapMerge() {
        compose.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("tile-merge"))
        compose.onNodeWithTag("tile-merge").performClick()
        compose.waitForIdle()
    }

    @Test
    fun toolsListHasNoResultsOrRecentPdfsSections() {
        madeResult("Made earlier.pdf")
        show()
        val s = compose.activity
        compose.onNodeWithTag("tools-list").assertIsDisplayed()
        listOf(R.string.tools_results_title, R.string.tools_recent_pdfs).forEach { id ->
            assertEquals(s.getString(id), 0, compose.onAllNodesWithText(s.getString(id), useUnmergedTree = true).fetchSemanticsNodes().size)
        }
        // Not even as a row: the finished file is not listed on this tab.
        assertEquals(0, compose.onAllNodesWithText("Made earlier.pdf", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    private fun filesOnPage() = compose.onAllNodes(hasTestTag("tool-page-file-step"), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun aToolWithAPageOpensItAtOnceWithTheSystemPickerBehindBrowseFiles() {
        show()
        tapMerge()
        // W4-B: no introduction, no sheet and no picker in front of the page: it shows its description and the file step.
        assertEquals(0, compose.onAllNodes(hasTestTag("tool-pick-sheet")).fetchSemanticsNodes().size)
        assertEquals(1, filesOnPage())
        assertEquals(1, compose.onAllNodes(hasTestTag("tool-page-description"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(null, shadowOf(compose.activity).peekNextStartedActivityForResult())
        compose.onNodeWithTag("tool-pick-browse").performClick()
        compose.waitForIdle()
        val started = shadowOf(compose.activity).peekNextStartedActivityForResult()
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, started?.intent?.action)
    }

    @Test
    fun theFileStepListsRecentFilesAndABrowseButton() {
        madeResult("Made earlier.pdf")
        show()
        tapMerge()
        compose.onNodeWithTag("tool-pick-browse").assertIsDisplayed()
        assertEquals(1, compose.onAllNodes(hasTestTag("tool-pick-row")).fetchSemanticsNodes().size)
    }

    @Test
    fun mergeNeedsTwoTickedFilesThenArrangesThem() {
        madeResult("Made earlier.pdf")
        madeResult("Made later.pdf")
        show()
        tapMerge()
        // Merge takes several files: tick two rows, then the page's button, "Merge 2 PDFs", opens the merge editor on them.
        // The recent files are listed off the main thread: wait for both rows rather than tap one that is not there yet.
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("tool-pick-row")).fetchSemanticsNodes().size == 2 }
        val rows = compose.onAllNodes(hasTestTag("tool-pick-row"))
        rows[0].performClick()
        rows[1].performClick()
        val mergeTwo = compose.activity.resources.getQuantityString(R.plurals.tools_pick_merge_count, 2, 2)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(mergeTwo).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(mergeTwo).performClick()
        // The files are checked and the editor prepared off the main thread, as for a single-file tool below.
        compose.waitUntil(10_000) { filesOnPage() == 0 }
        compose.waitForIdle()
        assertEquals(0, filesOnPage())
        val editorTitle = compose.activity.getString(R.string.tools_order_merge_title)
        assertEquals(true, compose.onAllNodesWithText(editorTitle, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun aRecentRowRunsASingleFileToolOnThatFile() {
        madeResult("Made earlier.pdf")
        show()
        compose.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("tile-compress"))
        compose.onNodeWithTag("tile-compress").performClick()
        compose.waitForIdle()
        // One file: tapping the row is the choice; no tick and no Use button.
        assertEquals(1, filesOnPage())
        compose.onNodeWithTag("tool-pick-row").performClick()
        // The file is checked and the tool prepared off the main thread: give it time to open its options.
        compose.waitUntil(10_000) { filesOnPage() == 0 }
        assertEquals(0, compose.onAllNodes(hasTestTag("tool-pick-sheet")).fetchSemanticsNodes().size)
        assertEquals(null, shadowOf(compose.activity).peekNextStartedActivityForResult())
    }
}
