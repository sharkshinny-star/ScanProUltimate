package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pick step before a tool's file picker: which files it offers (merged, newest first, once each, only those on disk),
 * which tools get it, and its layout on a 360 dp phone at 100 % and 200 % text (Browse files on screen without
 * scrolling, rows of a bounded height, the list scrolling inside the sheet rather than pushing Browse away).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class ToolPickSheetTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private fun pdf(name: String): File = tmp.newFile(name).apply { writeText("%PDF-1.4") }

    private fun file(name: String, time: Long) = PickFile(Uri.fromFile(File(tmp.root, name)), name, time, 2048L, null)

    private fun six() = (1..6).map { file("File number $it with a rather long name.pdf", 1_000L * it) }

    @Test
    fun mergesResultsAndOpenedNewestFirstOnceEachAndOnlyThoseOnDisk() {
        val made = pdf("made.pdf")
        val gone = File(tmp.root, "gone.pdf")
        val picture = tmp.newFile("photo.png")
        val results = listOf(
            ToolResultFile(made, 10, 5_000),
            ToolResultFile(gone, 10, 9_000),
            ToolResultFile(picture, 10, 8_000)
        )
        val recents = listOf(
            RecentPdf(Uri.parse("content://docs/1"), "Opened.pdf", 6_000),
            // The same file as a result: shown once.
            RecentPdf(Uri.fromFile(made), "made.pdf", 4_000),
            RecentPdf(Uri.fromFile(gone), "gone.pdf", 7_000)
        )
        val merged = mergePickFiles(recents, results)
        assertEquals(listOf("Opened.pdf", "made.pdf"), merged.map { it.name })
        assertNull(merged.first { it.name == "made.pdf" }.recent)
    }

    @Test
    fun offersAtMostSixFiles() {
        val results = (1..9).map { ToolResultFile(pdf("r$it.pdf"), 10, it * 1_000L) }
        val merged = mergePickFiles(emptyList(), results)
        assertEquals(PICK_RECENT_MAX, merged.size)
        assertEquals("r9.pdf", merged.first().name)
    }

    @Test
    fun onlyToolsThatTakeAPdfGetTheSheet() {
        assertEquals(PickKind.ONE, pickKindFor("compress"))
        assertEquals(PickKind.SEVERAL, pickKindFor("merge"))
        assertEquals(PickKind.SEVERAL, pickKindFor("compare"))
        assertEquals(PickKind.ONE_ANY_FILE, pickKindFor("pdf_info"))
        listOf("img2pdf", "office", CONVERT_TO_PDF_ID, "crop_img", "convert_img", QR_GENERATOR_ID).forEach {
            assertNull("$it takes no PDF", pickKindFor(it))
        }
        assertEquals(2, pickLimitFor("compare"))
    }

    /** UX audit 2026-12-19, item 10: the sheet says which tool the file is for, whole and on screen, at 200 % and in Tamil too. */
    private fun checkTitleNamesTheTool(fontScale: Float) {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val tool = app.getString(com.example.scanpro.R.string.tools_card_compress)
        show(fontScale, toolName = tool)
        val title = compose.onNodeWithText(app.getString(com.example.scanpro.R.string.tools_pick_title_for, tool))
        val b = title.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("title $b on a 360 dp screen", b.left >= 0.dp && b.right <= 360.5.dp && b.top >= 0.dp)
        // Never cut short: every line of it is laid out.
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        title.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        // (Height only: a one-line title narrower than the sheet reports a width "overflow" that is not one.)
        assertTrue("title not cut", layouts.isNotEmpty() && !layouts.first().didOverflowHeight)
    }

    @Test fun theTitleNamesTheTool() = checkTitleNamesTheTool(1f)

    @Test fun theTitleNamesTheToolAt200PercentText() = checkTitleNamesTheTool(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun theTitleNamesTheToolInTamil() = checkTitleNamesTheTool(1f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun theTitleNamesTheToolInTamilAt200PercentText() = checkTitleNamesTheTool(2f)

    private fun show(fontScale: Float, several: Boolean = false, files: List<PickFile> = six(), onUse: (List<PickFile>) -> Unit = {}, onBrowse: () -> Unit = {}, toolName: String? = null) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    // A sheet is never taller than the window: a box as high as this one stands in for it.
                    Box(Modifier.width(360.dp).height(560.dp)) {
                        ToolPickSheetContent(files, several, maxPick = if (several) 2 else 6, onBrowse = onBrowse, onUse = onUse, onRemoveRecent = {}, onClearRecent = {}, toolName = toolName)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun checkLayout() {
        val browse = compose.onNodeWithTag("tool-pick-browse").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Browse files must be on screen without scrolling", browse.top >= 0.dp && browse.bottom <= 560.dp)
        assertTrue("Browse files must fit the width", browse.left >= 0.dp && browse.right <= 360.dp)
        val rows = compose.onAllNodesWithTag("tool-pick-row")
        assertTrue(rows.fetchSemanticsNodes().isNotEmpty())
        rows.fetchSemanticsNodes().indices.forEach { i ->
            val b = rows[i].getUnclippedBoundsInRoot()
            val tall = b.bottom - b.top
            assertTrue("row $i is $tall tall", tall >= 48.dp && tall <= 130.dp)
            assertTrue("row $i leaves the width", b.left >= 0.dp && b.right <= 360.dp)
        }
        val list = compose.onNodeWithTag("tool-pick-list").getUnclippedBoundsInRoot()
        assertTrue("the list stays inside the sheet", list.bottom <= 560.dp)
        assertTrue("the list starts below Browse files", list.top >= browse.bottom)
    }

    @Test
    fun browseIsOnScreenAndRowsAreBoundedAtNormalText() {
        show(1f)
        checkLayout()
    }

    @Test
    fun browseIsOnScreenAndRowsAreBoundedAtTwiceTheText() {
        show(2f)
        checkLayout()
        // The sixth file is reached by scrolling the list, not by growing the sheet.
        val list = compose.onNodeWithTag("tool-pick-list").getUnclippedBoundsInRoot()
        assertTrue((list.bottom - list.top) < 560.dp)
    }

    @Test
    fun browseAndATappedRowReportTheirChoice() {
        var browsed = 0
        var used: List<PickFile>? = null
        val files = six()
        show(1f, files = files, onUse = { used = it }, onBrowse = { browsed++ })
        compose.onNodeWithTag("tool-pick-browse").performClick()
        assertEquals(1, browsed)
        compose.onAllNodesWithTag("tool-pick-row")[0].performClick()
        assertEquals(listOf(files[0]), used)
    }

    @Test
    fun severalToolsTickFilesAndUseThemTogetherUpToTheLimit() {
        var used: List<PickFile>? = null
        show(1f, several = true, onUse = { used = it })
        compose.onNodeWithTag("tool-pick-use").assertIsNotEnabled()
        val rows = compose.onAllNodesWithTag("tool-pick-row")
        rows[0].performClick()
        rows[1].performClick()
        // Two are ticked and two is the limit (Compare): the others cannot be ticked.
        rows[2].assertIsNotEnabled()
        compose.onNodeWithTag("tool-pick-use").performClick()
        assertEquals(2, used?.size)
        assertEquals(setOf("File number 1 with a rather long name.pdf", "File number 2 with a rather long name.pdf"), used?.map { it.name }?.toSet())
    }

    @Test
    fun noListIsShownWithoutFilesButBrowseStays() {
        show(1f, files = emptyList())
        compose.onNodeWithTag("tool-pick-browse").assertIsDisplayed()
        assertEquals(0, compose.onAllNodes(hasTestTag("tool-pick-list")).fetchSemanticsNodes().size)
    }
}
