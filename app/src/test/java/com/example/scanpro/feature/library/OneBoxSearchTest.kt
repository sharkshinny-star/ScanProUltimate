package com.example.scanpro.feature.library

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.SNIPPET_MATCH_END
import com.example.scanpro.data.SNIPPET_MATCH_START
import com.example.scanpro.data.ToolResultFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The one box: one query finds files by name, scans by the words inside them, the PDF tools (by name and by plain words
 * for the job) and the rows of Settings. The catalogue is the app's real one, read from its resources.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OneBoxSearchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val catalogue = buildSearchCatalogue(app, app.resources)

    private fun scan(id: String, title: String, folder: String = "", snippet: String? = null, page: Int? = null) = DocumentSummary(
        id = id, title = title, createdAt = 1_000L, updatedAt = 1_000L, pdfPath = "", pageCount = 4, coverPath = null, sizeBytes = 10L,
        folderName = folder, matchSnippet = snippet, matchPage = page
    )

    private fun build(query: String, scans: List<DocumentSummary> = emptyList(), tools: List<ToolResultFile> = emptyList(),
                      type: SearchType = SearchType.ANY, date: SearchDate = SearchDate.ANY, scansOnly: Boolean = false) =
        OneSearch.build(query, scans, tools, phoneFiles = null, phoneAccess = false, type = type, date = date, scansOnly = scansOnly, now = 2_000L, catalogue = catalogue)

    private fun toolIds(query: String) = OneSearch.toolHits(query, catalogue.tools).map { it.id }

    @Test fun theCatalogueHoldsEveryToolOnceAndTheSettingsRowsWithTheirPage() {
        assertTrue("tools: ${catalogue.tools.size}", catalogue.tools.size > 20)
        assertEquals(catalogue.tools.size, catalogue.tools.map { it.id }.toSet().size)
        // Each is a tool the Tools tab can open (it is handed over by its id).
        assertTrue(catalogue.tools.all { entry -> com.example.scanpro.feature.tools.ALL_TOOLS.any { it.id == entry.id } })
        assertTrue(catalogue.settings.size > 20)
        assertTrue("every settings row opens a page", catalogue.settings.all { it.page.isNotBlank() })
    }

    @Test fun plainWordsFindTheRightTool() {
        assertEquals("merge", toolIds("join").first())
        assertEquals("compress", toolIds("shrink").first())
        assertEquals("protect", toolIds("password").first())
        assertTrue("combine", "merge" in toolIds("combine"))
        assertTrue("smaller", "compress" in toolIds("smaller"))
        assertTrue("signature", "sign" in toolIds("signature"))
    }

    @Test fun aToolIsFoundByItsNameWhateverTheCapitalsAndByThePhrasePeopleType() {
        assertEquals("merge", toolIds("Merge").first())
        assertEquals("merge", toolIds("MERGE pdf").first())
        assertEquals("compress", toolIds("how to shrink a pdf").first())
    }

    @Test fun wordsThatNameNoToolFindNone() {
        // The Tools tab offers the closest tools; the one box does not, because the words are probably a file's name.
        assertTrue(toolIds("invoice march").isEmpty())
        assertTrue(toolIds("zzzz").isEmpty())
        assertTrue(toolIds("   ").isEmpty())
    }

    @Test fun aSettingsRowIsFoundByItsTitleOrTheLineUnderItAndKnowsItsPage() {
        val theme = OneSearch.settingHits("theme", catalogue.settings)
        assertTrue(theme.isNotEmpty())
        assertEquals("APPEARANCE", theme.first().page)
        val backup = OneSearch.settingHits("backup", catalogue.settings)
        assertTrue(backup.any { it.page == "BACKUP" })
        assertTrue(OneSearch.settingHits("zzzz", catalogue.settings).isEmpty())
    }

    @Test fun oneQueryReturnsEveryGroup() {
        val byName = scan("n", "Backup letter")
        val inside = scan("i", "Bank letter", snippet = "weekly ${SNIPPET_MATCH_START}backup$SNIPPET_MATCH_END of the ledger", page = 3)
        val made = ToolResultFile(File("/data/results/Backup merged.pdf"), 10L, 1_500L)
        val found = build("backup", scans = listOf(byName, inside), tools = listOf(made))
        assertEquals("files by name", listOf("n"), found.byName.map { it.id })
        assertEquals("inside your scans", listOf("i"), found.inside.map { it.id })
        assertEquals(3, found.inside.single().matchPage)
        assertEquals("made with tools", listOf("Backup merged.pdf"), found.tools.map { it.name })
        assertTrue("settings", found.settings.any { it.page == "BACKUP" })
        // And a word for a job finds the tool, next to a file of that name.
        val join = build("join", scans = listOf(scan("j", "Join form")))
        assertEquals(listOf("j"), join.byName.map { it.id })
        assertEquals("merge", join.appTools.first().id)
        assertEquals(false, join.isEmpty)
    }

    @Test fun aToolAloneIsAResult() {
        val found = build("shrink")
        assertTrue(found.scans.isEmpty())
        assertEquals(false, found.isEmpty)
        assertEquals(found.appTools.size + found.settings.size, found.total)
    }

    @Test fun aFilterThatNarrowsTheSearchToFilesLeavesToolsAndSettingsOut() {
        assertTrue(build("merge", type = SearchType.PDF).appTools.isEmpty())
        assertTrue(build("backup", date = SearchDate.TODAY).settings.isEmpty())
        val inFolder = build("merge", scansOnly = true)
        assertTrue(inFolder.appTools.isEmpty() && inFolder.settings.isEmpty())
    }

    @Test fun withoutWordsNothingOfTheAppIsListed() {
        val browse = build("", type = SearchType.ANY)
        assertTrue(browse.appTools.isEmpty() && browse.settings.isEmpty())
    }

    @Test fun aClosedLockedFoldersScansAreInNoGroup() {
        val open = scan("o", "Rent letter")
        val lockedByName = scan("l1", "Rent agreement", folder = "Private")
        val lockedInside = scan("l2", "Bank", folder = "Private", snippet = "${SNIPPET_MATCH_START}rent$SNIPPET_MATCH_END due", page = 2)
        val state = OneSearchState("rent", active = true, results = build("rent", scans = listOf(open, lockedByName, lockedInside)))
        val shown = state.withoutHidden(setOf("private")).results
        assertEquals(listOf("o"), shown.scans.map { it.id })
        assertEquals(listOf("o"), shown.byName.map { it.id })
        assertTrue("no snippet of a locked scan", shown.inside.isEmpty())
        // Unlocked (nothing hidden), they are found again.
        assertEquals(listOf("l2"), state.withoutHidden(emptySet()).results.inside.map { it.id })
    }

    @Test fun theFourSuggestedToolsExist() {
        val ids = catalogue.tools.map { it.id }
        assertEquals(4, OneSearch.SUGGESTED_TOOLS.size)
        assertTrue(OneSearch.SUGGESTED_TOOLS.all { it in ids })
    }

    @Test fun theListedScansAreTheFirstThreeOfEachGroupUntilItIsOpened() {
        val named = (1..5).map { scan("n$it", "Rent $it") }
        val within = (1..4).map { scan("i$it", "Letter $it", snippet = "${SNIPPET_MATCH_START}rent$SNIPPET_MATCH_END", page = 1) }
        // Mixed, as the library returns them (newest first), not already in groups.
        val results = build("rent", scans = within.take(2) + named + within.drop(2))
        assertEquals(listOf("n1", "n2", "n3", "i1", "i2", "i3"), results.listedScans(emptyList()).map { it.id })
        assertEquals(listOf("n1", "n2", "n3", "i1", "i2", "i3", "i4"), results.listedScans(listOf(SearchSection.INSIDE.name)).map { it.id })
        assertEquals(9, results.listedScans(SearchSection.entries.map { it.name }).size)
    }
}
