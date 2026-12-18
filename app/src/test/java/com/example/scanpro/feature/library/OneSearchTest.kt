package com.example.scanpro.feature.library

import android.app.Application
import android.net.Uri
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.phonepdfs.PhoneFile
import com.example.scanpro.feature.phonepdfs.PhoneFileKind
import com.example.scanpro.feature.phonepdfs.PhoneFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/** The rules of the one search (W5-A): sections, the Type and Date filters, files and folders, the phone's states, the empty case. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OneSearchTest {
    private val zone = TimeZone.getTimeZone("UTC")
    // Wednesday 16 December 2026, 15:30 UTC.
    private val now = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, 16, 15, 30) }.timeInMillis
    private val day = 86_400_000L
    private val monday = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, 14, 0, 0) }.timeInMillis
    private val startOfMonth = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, 1, 0, 0) }.timeInMillis
    private val startOfToday = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, 16, 0, 0) }.timeInMillis

    private fun scan(id: String, title: String, updated: Long) = DocumentSummary(
        id = id, title = title, createdAt = updated, updatedAt = updated, pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 1000
    )

    private fun tool(name: String, modified: Long) = ToolResultFile(File("/data/results/$name"), 2_000, modified)

    private fun phone(name: String, modified: Long, folder: String = "Download") = PhoneFile(
        Uri.parse("content://media/external/file/${name.hashCode()}"), name, PhoneFiles.kindOf(null, name)!!, PhoneFiles.mimeForName(name), 5_000, modified, folder
    )

    private fun build(
        query: String = "invoice",
        scans: List<DocumentSummary> = emptyList(),
        tools: List<ToolResultFile> = emptyList(),
        phoneFiles: List<PhoneFile>? = null,
        access: Boolean = true,
        type: SearchType = SearchType.ANY,
        date: SearchDate = SearchDate.ANY,
        scansOnly: Boolean = false
    ) = OneSearch.build(query, scans, tools, phoneFiles, access, type, date, scansOnly, now, zone, firstDayOfWeek = Calendar.MONDAY)

    @Test fun hitsGroupIntoScansToolFilesAndPhoneFilesByTheWordsTyped() {
        val r = build(
            scans = listOf(scan("s1", "Invoice 4471", now)),
            tools = listOf(tool("Invoice signed.pdf", now - day), tool("Lease merged.pdf", now)),
            phoneFiles = listOf(phone("Invoice March.docx", now), phone("Photo.jpg", now), phone("lease.pdf", now, folder = "Invoices"))
        )
        assertEquals(listOf("s1"), r.scans.map { it.id })
        assertEquals(listOf("Invoice signed.pdf"), r.tools.map { it.name })
        // The phone's search looks at the folder as well as the name, as On this phone always did.
        assertEquals(setOf("Invoice March.docx", "lease.pdf"), r.phone.map { it.name }.toSet())
        assertEquals(PhoneSearch.DONE, r.phoneSearch)
        assertEquals(4, r.total)
        assertFalse(r.isEmpty)
    }

    @Test fun everyWordMustMatchAFileName() {
        val r = build(query = "invoice march", tools = listOf(tool("Invoice March.pdf", now), tool("Invoice April.pdf", now)))
        assertEquals(listOf("Invoice March.pdf"), r.tools.map { it.name })
    }

    @Test fun typePdfKeepsOnlyPdfFilesAndNoScans() {
        val r = build(
            query = "", type = SearchType.PDF,
            scans = listOf(scan("s", "Scan", now)),
            tools = listOf(tool("a.pdf", now), tool("b.jpg", now)),
            phoneFiles = listOf(phone("c.pdf", now), phone("d.docx", now))
        )
        assertTrue(r.scans.isEmpty())
        assertEquals(listOf("a.pdf"), r.tools.map { it.name })
        assertEquals(listOf("c.pdf"), r.phone.map { it.name })
    }

    @Test fun typeImagesAndOfficeAndScans() {
        val files = listOf(phone("a.jpg", now), phone("b.png", now), phone("c.docx", now), phone("d.xlsx", now), phone("e.pptx", now), phone("f.txt", now), phone("g.pdf", now))
        assertEquals(setOf("a.jpg", "b.png"), build(query = "", type = SearchType.IMAGES, phoneFiles = files).phone.map { it.name }.toSet())
        // Office is Word, Excel and PowerPoint; a plain text file is only under Any type.
        assertEquals(setOf("c.docx", "d.xlsx", "e.pptx"), build(query = "", type = SearchType.OFFICE, phoneFiles = files).phone.map { it.name }.toSet())
        assertEquals(7, build(query = "", type = SearchType.ANY, phoneFiles = files).phone.size)
        val scansOnly = build(query = "", type = SearchType.SCANS, scans = listOf(scan("s", "Scan", now)), tools = listOf(tool("a.pdf", now)), phoneFiles = files)
        assertEquals(listOf("s"), scansOnly.scans.map { it.id })
        assertTrue(scansOnly.tools.isEmpty() && scansOnly.phone.isEmpty())
    }

    @Test fun dateFloorsAreTodayTheWeekAndTheMonth() {
        assertEquals(0L, OneSearch.dateFloor(SearchDate.ANY, now, zone, Calendar.MONDAY))
        assertEquals(startOfToday, OneSearch.dateFloor(SearchDate.TODAY, now, zone, Calendar.MONDAY))
        assertEquals(monday, OneSearch.dateFloor(SearchDate.WEEK, now, zone, Calendar.MONDAY))
        assertEquals(startOfMonth, OneSearch.dateFloor(SearchDate.MONTH, now, zone, Calendar.MONDAY))
        // A week that starts on Sunday starts a day earlier.
        assertEquals(monday - day, OneSearch.dateFloor(SearchDate.WEEK, now, zone, Calendar.SUNDAY))
    }

    @Test fun theDateFilterCutsScansAndFilesAlike() {
        val scans = listOf(scan("today", "Invoice a", now - 1_000), scan("week", "Invoice b", monday + 1_000), scan("old", "Invoice c", startOfMonth - day))
        val files = listOf(phone("Invoice 1.pdf", now), phone("Invoice 2.pdf", startOfMonth + day), phone("Invoice 3.pdf", startOfMonth - day))
        assertEquals(listOf("today"), build(scans = scans, phoneFiles = files, date = SearchDate.TODAY).scans.map { it.id })
        assertEquals(listOf("today", "week"), build(scans = scans, date = SearchDate.WEEK).scans.map { it.id })
        assertEquals(listOf("today", "week"), build(scans = scans, date = SearchDate.MONTH).scans.map { it.id })
        assertEquals(listOf("Invoice 1.pdf", "Invoice 2.pdf"), build(phoneFiles = files, date = SearchDate.MONTH).phone.map { it.name })
        assertEquals(3, build(phoneFiles = files, date = SearchDate.ANY).phone.size)
    }

    @Test fun aFolderTagOrFavouritesFilterLeavesFilesOutBecauseFilesHaveNone() {
        val r = build(scans = listOf(scan("s", "Invoice", now)), tools = listOf(tool("Invoice.pdf", now)), phoneFiles = listOf(phone("Invoice.pdf", now)), scansOnly = true)
        assertEquals(listOf("s"), r.scans.map { it.id })
        assertTrue(r.tools.isEmpty() && r.phone.isEmpty())
        assertEquals(PhoneSearch.NOT_SEARCHED, r.phoneSearch)
    }

    @Test fun thePhoneSectionKnowsNoAccessLookingAndDone() {
        assertEquals(PhoneSearch.NOT_SEARCHED, build(phoneFiles = null, access = false).phoneSearch)
        assertEquals(PhoneSearch.NOT_SEARCHED, build(phoneFiles = listOf(phone("Invoice.pdf", now)), access = false).phoneSearch)
        assertTrue(build(phoneFiles = listOf(phone("Invoice.pdf", now)), access = false).phone.isEmpty())
        assertEquals(PhoneSearch.LOOKING, build(phoneFiles = null, access = true).phoneSearch)
        assertEquals(PhoneSearch.DONE, build(phoneFiles = emptyList(), access = true).phoneSearch)
    }

    @Test fun phoneHitsAreNewestFirstAndCapped() {
        val files = (1..OneSearch.PHONE_CAP + 50).map { phone("Invoice $it.pdf", now - it * 1_000L) }
        val r = build(phoneFiles = files)
        assertEquals(OneSearch.PHONE_CAP, r.phone.size)
        assertEquals("Invoice 1.pdf", r.phone.first().name)
    }

    @Test fun aBlankQueryWithAFilterBrowsesEverythingOfThatKind() {
        val r = build(query = "  ", type = SearchType.PDF, tools = listOf(tool("any name.pdf", now)), phoneFiles = listOf(phone("other.pdf", now)))
        assertEquals(1, r.tools.size)
        assertEquals(1, r.phone.size)
    }

    @Test fun nothingFoundIsEmpty() {
        val r = build(query = "zebra", scans = emptyList(), tools = listOf(tool("Invoice.pdf", now)), phoneFiles = listOf(phone("Invoice.pdf", now)))
        assertTrue(r.isEmpty)
        assertEquals(0, r.total)
    }

    @Test fun filteredIsTrueForAnyFilterButTheWordsTyped() {
        assertFalse(OneSearch.filtered(SearchType.ANY, SearchDate.ANY, "", false, ""))
        assertTrue(OneSearch.filtered(SearchType.PDF, SearchDate.ANY, "", false, ""))
        assertTrue(OneSearch.filtered(SearchType.ANY, SearchDate.TODAY, "", false, ""))
        assertTrue(OneSearch.filtered(SearchType.ANY, SearchDate.ANY, "Work", false, ""))
        assertTrue(OneSearch.filtered(SearchType.ANY, SearchDate.ANY, "", true, ""))
        assertTrue(OneSearch.filtered(SearchType.ANY, SearchDate.ANY, "", false, "tax"))
    }
}

/** Review round 4: m1 (a re-locked folder's hits are never shown), m13 (the reading count settles) and m17 (the phone cap is said). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OneSearchReviewFixesTest {
    private fun scan(id: String, folder: String) = DocumentSummary(
        id = id, title = "Doc $id", createdAt = 1L, updatedAt = 1L, pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 1000, folderName = folder
    )

    @Test fun cachedHitsOfAFolderThatLockedAgainAreFilteredOut() {
        val state = OneSearchState("bank", active = true, results = OneSearchResults(scans = listOf(scan("a", "Open"), scan("b", "Secret"), scan("c", ""))))
        val shown = state.withoutHidden(setOf("secret"))
        assertEquals(listOf("a", "c"), shown.results.scans.map { it.id })
        // Nothing hidden: the very same state comes back.
        assertTrue(state.withoutHidden(emptySet()) === state)
    }

    @Test fun thePhoneSectionSaysWhenItIsCapped() {
        fun phoneFiles(n: Int) = (1..n).map { i ->
            PhoneFile(Uri.parse("content://media/external/file/$i"), "invoice $i.pdf", PhoneFileKind.PDF, "application/pdf", 10, i.toLong(), "Download")
        }
        fun run(n: Int) = OneSearch.build("invoice", emptyList(), emptyList(), phoneFiles(n), true, SearchType.ANY, SearchDate.ANY, false, 1_000L)
        val capped = run(OneSearch.PHONE_CAP + 5)
        assertEquals(OneSearch.PHONE_CAP, capped.phone.size)
        assertTrue(capped.phoneCapped)
        val exact = run(OneSearch.PHONE_CAP)
        assertEquals(OneSearch.PHONE_CAP, exact.phone.size)
        assertFalse(exact.phoneCapped)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun theReadingCountSettlesInsteadOfFollowingEveryStep() = kotlinx.coroutines.test.runTest {
        val source = kotlinx.coroutines.flow.MutableStateFlow(5)
        val seen = mutableListOf<Int>()
        val job = launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { source.settledAfter(500).collect { seen += it } }
        // The first value at once.
        assertEquals(listOf(5), seen)
        // An import finishing documents one after another: only the last count is let through, after 500 ms of quiet.
        for (n in 4 downTo 0) { source.value = n; advanceTimeBy(100) }
        assertEquals(listOf(5), seen)
        advanceTimeBy(500)
        assertEquals(listOf(5, 0), seen)
        job.cancel()
    }
}
