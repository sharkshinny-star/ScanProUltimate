package com.example.scanpro.feature.library

import androidx.annotation.StringRes
import com.example.scanpro.R
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.phonepdfs.PhoneFile
import com.example.scanpro.feature.phonepdfs.PhoneFileFilter
import com.example.scanpro.feature.phonepdfs.PhoneFileKind
import com.example.scanpro.feature.phonepdfs.PhoneFiles
import com.example.scanpro.feature.settings.settingMatchRank
import com.example.scanpro.feature.tools.ToolSearchText
import com.example.scanpro.feature.tools.rankToolSearch
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformLatest
import java.util.TimeZone

// One search (UX round 4, W5-A, U37): the Search screen looks through the scans (title, tags and every recognised word,
// as before), the files the tools made, and the files on the phone (by name), and shows the hits in sections. Since the
// one box (2026-12-22) the same words also find the PDF tools (by name and by plain words for the job) and the rows of
// Settings, each in a group of its own. Pure code, so the rules are unit-tested; the screen and the view model only
// feed it and show it.

/** The pause after the last letter typed before a search starts. */
internal const val SEARCH_PAUSE_MS = 180L

/** The Type filter: scans are ScanPro's own documents; the other kinds are files (the tools' and the phone's). */
enum class SearchType(@StringRes val label: Int) {
    ANY(R.string.r4s_type_any), SCANS(R.string.r4s_type_scans), PDF(R.string.r4s_type_pdf),
    IMAGES(R.string.r4s_type_images), OFFICE(R.string.r4s_type_office)
}

/** The Date filter: when the hit was last changed (a file's modified time, a scan's last edit). */
enum class SearchDate(@StringRes val label: Int) {
    ANY(R.string.r4s_date_any), TODAY(R.string.r4s_date_today), WEEK(R.string.r4s_date_week), MONTH(R.string.r4s_date_month)
}

/** A file found by name: one the tools made ([tool]) or one on the phone ([phone]). */
internal data class SearchFileHit(
    val name: String,
    val sizeBytes: Long,
    val modified: Long,
    val kind: PhoneFileKind,
    val tool: ToolResultFile? = null,
    val phone: PhoneFile? = null
) {
    val key: String get() = tool?.file?.path ?: phone?.uri?.toString() ?: name
}

/** Where the On this phone part of a search stands: not part of it (no access), still listing the files, or searched. */
internal enum class PhoneSearch { NOT_SEARCHED, LOOKING, DONE }

/**
 * A PDF tool as the one box searches it: its [title] as shown, the [section] of the Tools tab it lives in, and its
 * searchable text in lower case ([name]: title and short label; [rest]: section and the plain words people use for it,
 * so "join" finds Merge and "shrink" finds Compress).
 */
internal data class SearchToolEntry(val id: String, val title: String, val section: String, val name: String, val rest: String)

/** A row of Settings as the one box searches it: [title], the line under it, its [section] and the [page] that opens it. */
internal data class SearchSettingEntry(val title: String, val subtitle: String?, val section: String, val page: String)

/**
 * Everything of the app itself a search can find: the tools and the settings rows, in the language the screen shows.
 * Built from the catalogues the Tools tab and Settings already keep (no index of its own, nothing stored).
 */
internal data class SearchCatalogue(val tools: List<SearchToolEntry> = emptyList(), val settings: List<SearchSettingEntry> = emptyList())

internal data class OneSearchResults(
    /** Every scan found, by name or by its text ([byName] and [inside] split them for the two groups). */
    val scans: List<DocumentSummary> = emptyList(),
    val tools: List<SearchFileHit> = emptyList(),
    val phone: List<SearchFileHit> = emptyList(),
    val phoneSearch: PhoneSearch = PhoneSearch.NOT_SEARCHED,
    /** True when more phone files matched than [OneSearch.PHONE_CAP]: the section says "300+", not an exact count. */
    val phoneCapped: Boolean = false,
    /** The PDF tools found by name or by a plain word for what they do. */
    val appTools: List<SearchToolEntry> = emptyList(),
    /** The rows of Settings found by their title or the line under it. */
    val settings: List<SearchSettingEntry> = emptyList()
) {
    /** Scans found by their name, folder or tags. */
    val byName: List<DocumentSummary> = scans.filter { it.matchSnippet == null }
    /** Scans found only by words recognised on their pages; each carries the words around the match and its page. */
    val inside: List<DocumentSummary> = scans.filter { it.matchSnippet != null }
    /** The scans of [section]; none for the groups that hold no scans. */
    fun scansOf(section: SearchSection): List<DocumentSummary> = when (section) {
        SearchSection.SCANS -> byName
        SearchSection.INSIDE -> inside
        else -> emptyList()
    }

    /** The scans on screen, given the names of the sections opened with Show all: what Select all picks. */
    fun listedScans(expanded: Collection<String>): List<DocumentSummary> = listOf(SearchSection.SCANS, SearchSection.INSIDE)
        .flatMap { section -> scansOf(section).let { if (section.name in expanded) it else it.take(OneSearch.SECTION_CAP) } }

    val isEmpty: Boolean get() = scans.isEmpty() && tools.isEmpty() && phone.isEmpty() && appTools.isEmpty() && settings.isEmpty()
    val total: Int get() = scans.size + tools.size + phone.size + appTools.size + settings.size
}

/**
 * What the screen shows: the results for [query] (blank: none, unless a filter asks for a browse), whether a search is
 * [active] at all, and how many scans are still being read (their text may match in a moment).
 */
internal data class OneSearchState(
    val query: String = "",
    val active: Boolean = false,
    val results: OneSearchResults = OneSearchResults(),
    val scansStillReading: Int = 0
)

/** The state without scans of closed locked folders (a cached result replayed after a folder locked again must not show them). */
internal fun OneSearchState.withoutHidden(hidden: Set<String>): OneSearchState {
    if (hidden.isEmpty() || results.scans.none { FolderLock.hides(hidden, it.folderName) }) return this
    return copy(results = results.copy(scans = results.scans.filterNot { FolderLock.hides(hidden, it.folderName) }))
}

internal object OneSearch {
    /** Hits shown in a section before "Show all". */
    const val SECTION_CAP = 3

    /** Most files of the phone one search lists: the phone can hold thousands, and a section is a short list. */
    const val PHONE_CAP = 300

    /** The most recent time (ms) a hit may have for [date] to keep it; 0 for any. Weeks start as the phone's locale says. */
    fun dateFloor(date: SearchDate, now: Long, zone: TimeZone = TimeZone.getDefault(), firstDayOfWeek: Int = Calendar.getInstance(zone).firstDayOfWeek): Long {
        if (date == SearchDate.ANY) return 0L
        val day = Calendar.getInstance(zone).also { it.timeInMillis = now; it.firstDayOfWeek = firstDayOfWeek }
        day.set(Calendar.HOUR_OF_DAY, 0); day.set(Calendar.MINUTE, 0); day.set(Calendar.SECOND, 0); day.set(Calendar.MILLISECOND, 0)
        when (date) {
            SearchDate.TODAY -> Unit
            SearchDate.WEEK -> while (day.get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) day.add(Calendar.DAY_OF_MONTH, -1)
            SearchDate.MONTH -> day.set(Calendar.DAY_OF_MONTH, 1)
            SearchDate.ANY -> Unit
        }
        return day.timeInMillis
    }

    /** Whether a file of [kind] belongs under [type]: PDF, Images and Office are file kinds; Scans holds no files. */
    fun fileMatchesType(type: SearchType, kind: PhoneFileKind): Boolean = when (type) {
        SearchType.ANY -> true
        SearchType.SCANS -> false
        SearchType.PDF -> kind == PhoneFileKind.PDF
        SearchType.IMAGES -> kind == PhoneFileKind.IMAGE
        SearchType.OFFICE -> kind == PhoneFileKind.WORD || kind == PhoneFileKind.EXCEL || kind == PhoneFileKind.POWERPOINT
    }

    fun scansMatchType(type: SearchType): Boolean = type == SearchType.ANY || type == SearchType.SCANS

    /** True when any filter other than the words typed narrows the search. */
    fun filtered(type: SearchType, date: SearchDate, folder: String, favoritesOnly: Boolean, tag: String) =
        type != SearchType.ANY || date != SearchDate.ANY || folder.isNotBlank() || favoritesOnly || tag.isNotBlank()

    /** The four tools offered before anything is typed: what people most often come for. */
    val SUGGESTED_TOOLS = listOf("merge", "compress", "sign", "protect")

    /** The tools of [catalogue] that [query] finds, best first: by name, or by a plain word for the job ("join": Merge). Only tools that hold every word typed. */
    fun toolHits(query: String, catalogue: List<SearchToolEntry>): List<SearchToolEntry> {
        val typed = words(query)
        if (typed.isEmpty()) return emptyList()
        return rankToolSearch(typed, catalogue.map { ToolSearchText(it.name, it.rest) }, strict = true).map { catalogue[it] }
    }

    /** The settings rows of [catalogue] that [query] finds: every word in the title, the line under it or the section; title matches first. */
    fun settingHits(query: String, catalogue: List<SearchSettingEntry>): List<SearchSettingEntry> {
        val typed = words(query)
        if (typed.isEmpty()) return emptyList()
        return catalogue.mapNotNull { entry -> settingMatchRank(typed, entry.title, entry.subtitle, entry.section)?.let { it to entry } }
            .sortedBy { it.first }.map { it.second }
    }

    private fun words(query: String) = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /**
     * The hits. [scans] are the documents the library found for the query (already limited by folder, favourites and tag
     * and sorted); here they are cut by [type] and [date]. Files have no folder, favourites or tags, so any of those
     * leaves the files out. [phoneFiles] null with [phoneAccess] true means the phone's files are still being listed.
     */
    fun build(
        query: String,
        scans: List<DocumentSummary>,
        tools: List<ToolResultFile>,
        phoneFiles: List<PhoneFile>?,
        phoneAccess: Boolean,
        type: SearchType,
        date: SearchDate,
        scansOnly: Boolean,
        now: Long,
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance(zone).firstDayOfWeek,
        /** The app's own tools and settings; found only by words typed, and only while no filter narrows the search to files. */
        catalogue: SearchCatalogue = SearchCatalogue()
    ): OneSearchResults {
        val floor = dateFloor(date, now, zone, firstDayOfWeek)
        val keptScans = if (scansMatchType(type)) scans.filter { it.updatedAt >= floor } else emptyList()
        if (scansOnly) return OneSearchResults(scans = keptScans, phoneSearch = PhoneSearch.NOT_SEARCHED)
        val wanted = words(query)
        val toolHits = tools.asSequence()
            .map { file -> SearchFileHit(file.name, file.sizeBytes, file.modifiedAt, PhoneFiles.kindOf(null, file.name) ?: PhoneFileKind.TEXT, tool = file) }
            .filter { hit -> fileMatchesType(type, hit.kind) && hit.modified >= floor && wanted.all { it in hit.name.lowercase() } }
            .sortedByDescending { it.modified }
            .toList()
        val phoneState = when {
            !phoneAccess -> PhoneSearch.NOT_SEARCHED
            phoneFiles == null -> PhoneSearch.LOOKING
            else -> PhoneSearch.DONE
        }
        val phoneMatches = if (phoneFiles == null || !phoneAccess) emptyList() else {
            PhoneFiles.filter(phoneFiles, PhoneFileFilter.ALL, query).asSequence()
                .filter { fileMatchesType(type, it.kind) && it.modified >= floor }
                .sortedByDescending { it.modified }
                .toList()
        }
        val phoneHits = phoneMatches.take(PHONE_CAP).map { SearchFileHit(it.name, it.size, it.modified, it.kind, phone = it) }
        val appWide = type == SearchType.ANY && date == SearchDate.ANY
        return OneSearchResults(
            keptScans, toolHits, phoneHits, phoneState, phoneCapped = phoneMatches.size > PHONE_CAP,
            appTools = if (appWide) toolHits(query, catalogue.tools) else emptyList(),
            settings = if (appWide) settingHits(query, catalogue.settings) else emptyList()
        )
    }
}

/**
 * The first value at once, later changes after [quietMs] of quiet (the latest one wins). One search keys on how many scans are
 * still being read: during an import that count changes document after document, and each change must not run the search again.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun Flow<Int>.settledAfter(quietMs: Long): Flow<Int> = flow {
    var initial = true
    emitAll(transformLatest { count ->
        if (initial) initial = false else delay(quietMs)
        emit(count)
    })
}
