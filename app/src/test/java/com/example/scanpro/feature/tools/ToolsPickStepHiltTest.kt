package com.example.scanpro.feature.tools

import android.content.ComponentName
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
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
 * The Tools tab with its real view model: it lists tools only (no "Your results" or "Recent PDFs", which moved to Home and
 * Files > Processed), a PDF tool offers recent files first, the system picker opens at once when there are none, and a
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
        compose.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("most-used-merge"))
        compose.onNodeWithTag("most-used-merge").performClick()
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

    @Test
    fun theSheetIsSkippedWhenThereAreNoRecentFiles() {
        show()
        tapMerge()
        assertEquals(0, compose.onAllNodes(hasTestTag("tool-pick-sheet")).fetchSemanticsNodes().size)
        // The system picker was opened straight away.
        val started = shadowOf(compose.activity).peekNextStartedActivityForResult()
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, started?.intent?.action)
    }

    @Test
    fun aToolThatTakesAPdfOffersRecentFilesFirstAndABrowseButton() {
        madeResult("Made earlier.pdf")
        show()
        tapMerge()
        compose.onNodeWithTag("tool-pick-sheet").assertIsDisplayed()
        compose.onNodeWithTag("tool-pick-browse").assertIsDisplayed()
        assertEquals(1, compose.onAllNodes(hasTestTag("tool-pick-row")).fetchSemanticsNodes().size)
        // The picker is not open yet: Browse files opens it.
        assertEquals(null, shadowOf(compose.activity).peekNextStartedActivityForResult())
        compose.onNodeWithTag("tool-pick-browse").performClick()
        compose.waitForIdle()
        val started = shadowOf(compose.activity).peekNextStartedActivityForResult()
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, started?.intent?.action)
    }

    @Test
    fun aRecentRowRunsTheToolOnThatFile() {
        madeResult("Made earlier.pdf")
        show()
        tapMerge()
        // Merge takes several files: tick the row, then "Use 1 file" opens the merge editor on it.
        compose.onNodeWithTag("tool-pick-row").performClick()
        compose.onNodeWithTag("tool-pick-use").performClick()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(hasTestTag("tool-pick-sheet")).fetchSemanticsNodes().size)
        val editorTitle = compose.activity.getString(R.string.tools_order_merge_title)
        assertEquals(true, compose.onAllNodesWithText(editorTitle, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun aRecentRowRunsASingleFileToolOnThatFile() {
        madeResult("Made earlier.pdf")
        show()
        compose.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("most-used-compress"))
        compose.onNodeWithTag("most-used-compress").performClick()
        compose.waitForIdle()
        // One file: tapping the row is the choice; no tick and no Use button.
        assertEquals(0, compose.onAllNodes(hasTestTag("tool-pick-use")).fetchSemanticsNodes().size)
        compose.onNodeWithTag("tool-pick-row").performClick()
        // The file is checked and the tool prepared off the main thread: give it time to open its options.
        val title = compose.activity.getString(R.string.tools_compress_pdf)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, compose.onAllNodes(hasTestTag("tool-pick-sheet")).fetchSemanticsNodes().size)
        assertEquals(null, shadowOf(compose.activity).peekNextStartedActivityForResult())
    }
}
