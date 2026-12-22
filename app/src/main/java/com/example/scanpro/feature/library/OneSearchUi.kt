package com.example.scanpro.feature.library

import com.example.scanpro.core.ui.rowMotion

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.ui.ListOutline
import com.example.scanpro.core.ui.LoadingOutline
import com.example.scanpro.feature.settings.SettingsDeepLink
import com.example.scanpro.feature.settings.SettingsPage
import com.example.scanpro.feature.tools.ALL_TOOLS
import com.example.scanpro.feature.tools.ToolLaunchRequest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.ui.FileItemModel
import com.example.scanpro.core.ui.FileItemRow
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.phonepdfs.PhoneFile
import com.example.scanpro.feature.phonepdfs.PhoneFileActions
import com.example.scanpro.feature.phonepdfs.PhoneFileKind
import com.example.scanpro.feature.phonepdfs.PhonePdfSource
import com.example.scanpro.feature.phonepdfs.PhonePdfsViewModel
import com.example.scanpro.feature.phonepdfs.openWith
import com.example.scanpro.feature.tools.FileThumbnail
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.navigation.ScanProDestinations
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Test tags: the filter row, its chips, a section header and its Show all button, and the result rows. */
internal const val SEARCH_FILTERS_TAG = "search_filters"
internal const val SEARCH_TYPE_CHIP_TAG = "search_chip_type"
internal const val SEARCH_FOLDER_CHIP_TAG = "search_chip_folder"
internal const val SEARCH_DATE_CHIP_TAG = "search_chip_date"
internal const val SEARCH_RESULTS_TAG = "search_results"
internal const val SEARCH_PHONE_LOOKING_TAG = "search_phone_looking"
internal const val SEARCH_ON_PHONE_TAG = "search_on_phone"
internal const val SEARCH_STILL_READING_TAG = "search_still_reading"
internal const val SEARCH_FILE_ROW_TAG = "search_file_row"
internal fun searchSectionTag(section: SearchSection) = "search_section_${section.name.lowercase()}"
internal fun searchShowAllTag(section: SearchSection) = "search_show_all_${section.name.lowercase()}"

/**
 * The groups of a search, in the order they are shown: files by name (scans, then what the tools made and what is on the
 * phone, at the end because they can be many), scans found by the words inside them, the PDF tools and the settings.
 */
internal enum class SearchSection { SCANS, INSIDE, APP_TOOLS, SETTINGS, TOOLS, PHONE }

internal const val SEARCH_TOOL_ROW_TAG = "search_tool_row"
internal const val SEARCH_SETTING_ROW_TAG = "search_setting_row"
internal const val SEARCH_PAGE_TAG = "search_found_on_page"
internal const val SEARCH_SUGGESTED_TAG = "search_suggested_tools"
internal const val SEARCH_LOADING_TAG = "search_loading"

/** What the Search screen needs besides the library's own state: the results and what happens on a tap. */
internal class OneSearchUi(
    val state: OneSearchState,
    val type: SearchType = SearchType.ANY,
    val date: SearchDate = SearchDate.ANY,
    val onTypeChange: (SearchType) -> Unit = {},
    val onDateChange: (SearchDate) -> Unit = {},
    /** Whether "Search On this phone" can be offered when nothing was found (a build and phone that can list files). */
    val phoneOffered: Boolean = false,
    val onSearchOnPhone: () -> Unit = {},
    val onOpenTool: (ToolResultFile) -> Unit = {},
    val onOpenPhone: (PhoneFile) -> Unit = {},
    /** Opens a PDF tool found by the search (or one of the [suggested] ones). */
    val onOpenAppTool: (SearchToolEntry) -> Unit = {},
    /** Opens the page of Settings a found row is on. */
    val onOpenSetting: (SearchSettingEntry) -> Unit = {},
    /** The four tools offered before anything is typed. */
    val suggested: List<SearchToolEntry> = emptyList()
)

/** The Type, Folder and Date chips, then Tags and Favourites: Drive-like, one row, each chip a fixed-height pill. */
@Composable
internal fun SearchFilterRow(
    ui: OneSearchUi,
    folder: String,
    folders: List<String>,
    lockedFolders: Set<String>,
    hiddenFolders: Set<String>,
    onFolderChange: (String) -> Unit,
    onUnlockFolder: (String) -> Unit,
    deviceUnlock: (onSuccess: () -> Unit) -> Unit,
    tag: String,
    hasTags: Boolean,
    onOpenTags: () -> Unit,
    favoritesOnly: Boolean,
    onFavoritesOnlyChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier.testTag(SEARCH_FILTERS_TAG),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            val name = stringResource(R.string.r4s_filter_type)
            val value = stringResource(ui.type.label)
            MenuChip(
                label = if (ui.type == SearchType.ANY) name else value, selected = ui.type != SearchType.ANY,
                description = stringResource(R.string.r4s_filter_cd, name, value), tag = SEARCH_TYPE_CHIP_TAG
            ) { close ->
                SearchType.entries.forEach { option ->
                    MenuOption(stringResource(option.label), option == ui.type) { ui.onTypeChange(option); close() }
                }
            }
        }
        item {
            val name = stringResource(R.string.r4s_filter_folder)
            val value = folder.ifBlank { stringResource(R.string.r4s_folder_any) }
            MenuChip(
                label = folder.ifBlank { name }, selected = folder.isNotBlank(),
                description = stringResource(R.string.r4s_filter_cd, name, value), tag = SEARCH_FOLDER_CHIP_TAG,
                icon = if (FolderLock.key(folder) in lockedFolders && folder.isNotBlank()) Icons.Rounded.Lock else Icons.Rounded.Folder
            ) { close ->
                MenuOption(stringResource(R.string.r4s_folder_any), folder.isBlank()) { onFolderChange(""); close() }
                folders.forEach { name2 ->
                    MenuOption(name2, folder.equals(name2, ignoreCase = true)) {
                        close()
                        // A closed locked folder is searched only after the phone's own unlock.
                        if (FolderLock.hides(hiddenFolders, name2)) deviceUnlock { onUnlockFolder(name2); onFolderChange(name2) } else onFolderChange(name2)
                    }
                }
            }
        }
        item {
            val name = stringResource(R.string.r4s_filter_date)
            val value = stringResource(ui.date.label)
            MenuChip(
                label = if (ui.date == SearchDate.ANY) name else value, selected = ui.date != SearchDate.ANY,
                description = stringResource(R.string.r4s_filter_cd, name, value), tag = SEARCH_DATE_CHIP_TAG
            ) { close ->
                SearchDate.entries.forEach { option ->
                    MenuOption(stringResource(option.label), option == ui.date) { ui.onDateChange(option); close() }
                }
            }
        }
        if (hasTags || tag.isNotBlank()) item {
            LibraryChip(selected = tag.isNotBlank(), label = tag.ifBlank { stringResource(R.string.lib_filter_tags) }, icon = Icons.Rounded.Tag) { onOpenTags() }
        }
        item {
            LibraryChip(
                selected = favoritesOnly,
                label = stringResource(R.string.lib_filter_favorites),
                icon = if (favoritesOnly) Icons.Rounded.Star else Icons.Outlined.StarOutline
            ) { onFavoritesOnlyChange(!favoritesOnly) }
        }
    }
}

@Composable
private fun MenuChip(
    label: String,
    selected: Boolean,
    description: String,
    tag: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    options: @Composable androidx.compose.foundation.layout.ColumnScope.(close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        LibraryChip(
            selected = selected, label = label, icon = icon,
            modifier = Modifier.testTag(tag).semantics { contentDescription = description }
        ) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { options { open = false } }
    }
}

@Composable
private fun MenuOption(text: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { if (selected) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.lib_cd_selected)) },
        onClick = onClick
    )
}

/** The sections opened with Show all (their names), kept across a rotation; held by the screen so Select all knows them. */
@Composable
internal fun rememberExpandedSections(): SnapshotStateList<String> =
    rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { mutableStateListOf(*it.toTypedArray()) })) { mutableStateListOf() }

/**
 * The results as sections: Scans, Made with tools, On this phone. Each shows its first [OneSearch.SECTION_CAP] hits and a
 * Show all button when there are more. Scans keep their card (thumbnail, snippet of the matched text, ⋮ menu); files
 * are rows with their type, size and date.
 */
@Composable
internal fun OneSearchResultsList(
    ui: OneSearchUi,
    folder: String,
    cardMenu: (DocumentSummary) -> DocumentCardMenu,
    onOpenDocument: (String) -> Unit,
    /** The scans selected (a long press selects, as in Files), so Share, Move and Delete work on search hits too. */
    selected: List<String> = emptyList(),
    onToggleSelection: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    /** The scan whose name is being edited in place, and where the new name (null: cancelled) goes. A tap on another row cancels it. */
    renamingId: String? = null,
    onRenameDone: (String?) -> Unit = {},
    expanded: SnapshotStateList<String> = rememberExpandedSections()
) {
    val selecting = selected.isNotEmpty()
    val results = ui.state.results
    LazyColumn(
        modifier.fillMaxSize().testTag(SEARCH_RESULTS_TAG),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Files have no folder: say why they are not here, once.
        if (folder.isNotBlank()) item(key = "folder_note") {
            Text(stringResource(R.string.r4s_folder_scans_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        fun <T> section(section: SearchSection, hits: List<T>, title: Int, key: (T) -> String, row: @Composable (T) -> Unit) {
            if (hits.isEmpty()) return
            val all = section.name in expanded
            item(key = "h_${section.name}", contentType = "search_header") {
                SectionHeader(section, stringResource(title, hits.size), canToggle = hits.size > OneSearch.SECTION_CAP, expanded = all) {
                    if (all) expanded.remove(section.name) else expanded.add(section.name)
                    // Show fewer lets go of the selected scans it hides, so Share, Move and Delete never act on them unseen.
                    if (all) results.scansOf(section).drop(OneSearch.SECTION_CAP).filter { it.id in selected }.forEach { onToggleSelection(it.id) }
                }
            }
            items(if (all) hits else hits.take(OneSearch.SECTION_CAP), key = { "${section.name}_${key(it)}" }, contentType = { section.name }) { hit ->
                // A hit that goes (deleted, moved, renamed out of the search) fades, and the rest slide closed.
                Box(rowMotion()) { row(hit) }
            }
        }
        val renamingOther: (DocumentSummary) -> Boolean = { !selecting && renamingId != null && renamingId != it.id }
        val scanCard: @Composable (DocumentSummary) -> Unit = { doc ->
            SwipeableDocumentListCard(
                document = doc, selected = doc.id in selected, selectionOrder = selected.indexOf(doc.id) + 1,
                onClick = {
                    if (renamingOther(doc)) onRenameDone(null)
                    else if (selecting) onToggleSelection(doc.id)
                    else if (renamingId == null) onOpenDocument(doc.id)
                },
                onLongClick = { if (renamingOther(doc)) onRenameDone(null) else onToggleSelection(doc.id) },
                menu = if (selecting || renamingOther(doc)) null else cardMenu(doc),
                reserveMenuSpace = selecting || renamingOther(doc),
                renaming = !selecting && renamingId == doc.id,
                onRenameDone = onRenameDone
            )
        }
        // Files by name first: the scans whose name, folder or tags hold the words.
        section(SearchSection.SCANS, results.byName, R.string.r4s_section_scans, { it.id }) { doc -> scanCard(doc) }
        // Inside your scans: found by the words recognised on a page; the card quotes them and the line under it names the page.
        section(SearchSection.INSIDE, results.inside, R.string.r5s_section_inside, { it.id }) { doc ->
            Column {
                scanCard(doc)
                doc.matchPage?.let { page ->
                    Text(
                        stringResource(R.string.r5s_found_on_page, page),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp, top = 4.dp).testTag(SEARCH_PAGE_TAG)
                    )
                }
            }
        }
        section(SearchSection.APP_TOOLS, results.appTools, R.string.r5s_section_app_tools, { it.id }) { tool -> SearchToolRow(tool) { if (renamingId != null) onRenameDone(null) else ui.onOpenAppTool(it) } }
        section(SearchSection.SETTINGS, results.settings, R.string.r5s_section_settings, { it.page + "|" + it.title }) { row -> SearchSettingRow(row) { if (renamingId != null) onRenameDone(null) else ui.onOpenSetting(it) } }
        section(SearchSection.TOOLS, results.tools, R.string.r4s_section_tools, { it.key }) { hit ->
            SearchFileRow(hit, where = stringResource(R.string.phone_files_processed), onClick = { if (renamingId != null) onRenameDone(null) else hit.tool?.let(ui.onOpenTool) })
        }
        section(SearchSection.PHONE, results.phone, if (results.phoneCapped) R.string.r4x_section_phone_capped else R.string.r4s_section_phone, { it.key }) { hit ->
            SearchFileRow(hit, where = hit.phone?.folder?.takeIf { it.isNotBlank() } ?: stringResource(R.string.phone_files_tab_phone), onClick = { if (renamingId != null) onRenameDone(null) else hit.phone?.let(ui.onOpenPhone) })
        }
        if (results.phoneSearch == PhoneSearch.LOOKING) item(key = "phone_looking") {
            // One line saying what is still being looked through, and the outline of the two rows about to come
            // (no spinner; the outline only shows once the listing has taken 150 ms).
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(SEARCH_PHONE_LOOKING_TAG), verticalArrangement = Arrangement.Center) {
                Text(
                    stringResource(R.string.r4s_phone_looking),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                )
                LoadingOutline(loading = true) { ListOutline(rows = 2) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionHeader(section: SearchSection, title: String, canToggle: Boolean, expanded: Boolean, onToggle: () -> Unit) {
    // Title left, Show all right; in a long script or at a large text size the button wraps under the title instead of
    // squeezing it ("ஸ்கேன்கள்" broke inside its word beside it).
    FlowRow(
        Modifier.fillMaxWidth().testTag(searchSectionTag(section)),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp).semantics { heading() }
        )
        if (canToggle) TextButton(onClick = onToggle, modifier = Modifier.testTag(searchShowAllTag(section))) {
            Text(stringResource(if (expanded) R.string.r4s_show_fewer else R.string.r4s_show_all), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A tool or a settings row found by the search: a picture, the whole name (it wraps, never cut) and where it
 * lives. One button for TalkBack and the keyboard, at least 56 dp tall and as wide as the list.
 */
@Composable
private fun SearchAppRow(title: String, where: String, tag: String, onClick: () -> Unit, picture: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.requiredSize(40.dp), contentAlignment = Alignment.Center) { picture() }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(where, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SearchToolRow(tool: SearchToolEntry, onOpen: (SearchToolEntry) -> Unit) {
    val card = remember(tool.id) { ALL_TOOLS.firstOrNull { it.id == tool.id } }
    SearchAppRow(tool.title, tool.section, SEARCH_TOOL_ROW_TAG, onClick = { onOpen(tool) }) {
        if (card != null) IconTile(card.icon, card.tone, size = 40.dp, corner = 12.dp, iconSize = 20.dp)
    }
}

@Composable
private fun SearchSettingRow(row: SearchSettingEntry, onOpen: (SearchSettingEntry) -> Unit) {
    val page = remember(row.page) { SettingsPage.entries.firstOrNull { it.name == row.page } }
    SearchAppRow(row.title, stringResource(R.string.r5s_setting_where, row.section), SEARCH_SETTING_ROW_TAG, onClick = { onOpen(row) }) {
        if (page != null) IconTile(page.icon, page.tone, size = 40.dp, corner = 12.dp, iconSize = 20.dp)
        else Icon(Icons.Rounded.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The Search screen before anything is typed: one line on what is searched (when there are no recent searches above to
 * say it) and four suggested tools. It scrolls in the bounded slot the caller gives it.
 */
@Composable
internal fun SearchStartPane(ui: OneSearchUi, showHint: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showHint) Text(
            stringResource(R.string.r5s_start_hint), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        )
        if (ui.suggested.isNotEmpty()) {
            Text(
                stringResource(R.string.r5s_suggested_tools),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() }.testTag(SEARCH_SUGGESTED_TAG)
            )
            ui.suggested.forEach { tool -> SearchToolRow(tool, ui.onOpenAppTool) }
        }
    }
}

/** A file hit: the shared file row (thumbnail, name, type badge, size and date). */
@Composable
private fun SearchFileRow(hit: SearchFileHit, where: String, onClick: () -> Unit) {
    val extension = hit.name.substringAfterLast('.', "").lowercase()
    val model = FileItemModel(hit.key, hit.name, where, hit.sizeBytes, hit.modified)
    val source: Any = hit.tool?.file ?: hit.phone?.uri ?: Uri.EMPTY
    FileItemRow(
        model = model,
        thumbnail = { px ->
            // Decoded at the slot's own size, as the Made with tools list does.
            FileThumbnail(source, extension, "${hit.key}|${hit.modified}", Modifier.fillMaxSize(), with(androidx.compose.ui.platform.LocalDensity.current) { px.toDp() })
        },
        onClick = onClick,
        modifier = Modifier.testTag(SEARCH_FILE_ROW_TAG)
    )
}

/**
 * The Search route's wiring: the view model's results and filters, the phone's files (listed once a search is on, by the
 * same view model the Files tab uses, off the main thread), and what a tap on a file does: a tool's file opens as in Made
 * with tools, a PDF from the phone in the viewer, any other phone file in an app the user chooses.
 */
@Composable
internal fun rememberOneSearch(
    viewModel: LibraryViewModel,
    phoneActions: PhoneFileActions,
    toolActions: ToolResultActions,
    onTab: (String) -> Unit
): OneSearchUi {
    val context = LocalContext.current
    val rawState by viewModel.oneSearch.collectAsStateWithLifecycle()
    // One search never shows a closed locked folder's hits, even for the moment a cached result is replayed after the folder
    // locked again: filtered here with the current closed folders as well as in the view model.
    val hidden by viewModel.hiddenFolders.collectAsStateWithLifecycle()
    val state = remember(rawState, hidden) { rawState.withoutHidden(hidden) }
    val type by viewModel.searchType.collectAsStateWithLifecycle()
    val date by viewModel.searchDate.collectAsStateWithLifecycle()
    val phoneModel: PhonePdfsViewModel = hiltViewModel()
    val phone by phoneModel.state.collectAsStateWithLifecycle()
    // The phone's files are listed once a search is on (not at the first look at the screen).
    LaunchedEffect(state.active) { if (state.active) phoneModel.checkAccess() }
    LaunchedEffect(phone.hasAccess, phone.all) { viewModel.offerPhoneFiles(phone.hasAccess == true, phone.all) }
    val openWithTitle = stringResource(R.string.phone_files_open_with)
    // The tools and settings rows in the language on screen, handed to the view model, which searches them off the
    // main thread with the rest. Read from the two catalogues; nothing is stored.
    val resources = LocalResources.current
    val catalogue = remember(resources, context) { buildSearchCatalogue(context, resources) }
    LaunchedEffect(catalogue) { viewModel.offerSearchCatalogue(catalogue) }
    val suggested = remember(catalogue) { OneSearch.SUGGESTED_TOOLS.mapNotNull { id -> catalogue.tools.firstOrNull { it.id == id } } }
    return remember(state, type, date, phoneActions, toolActions, suggested) {
        OneSearchUi(
            state = state, type = type, date = date,
            onTypeChange = viewModel::setSearchType, onDateChange = viewModel::setSearchDate,
            phoneOffered = PhonePdfSource.available,
            onSearchOnPhone = { FilesSegmentRequest.onThisPhone(); onTab(ScanProDestinations.FILES) },
            onOpenTool = { file ->
                if (state.query.isNotBlank()) viewModel.recordSearch(state.query)
                toolActions.open(file)
            },
            onOpenPhone = { file ->
                if (state.query.isNotBlank()) viewModel.recordSearch(state.query)
                if (file.kind == PhoneFileKind.PDF) phoneActions.onOpenPdf(file.uri, file.name)
                else PhonePdfSource.shareableUri(context, file) { uri -> if (uri != null) openWith(context, uri, file.mimeType, openWithTitle) }
            },
            onOpenAppTool = { tool ->
                // "Remember searches" off stores nothing: recordSearch asks the setting.
                if (state.query.isNotBlank()) viewModel.recordSearch(state.query)
                ToolLaunchRequest.pending.value = tool.id
                onTab(ScanProDestinations.TOOLS)
            },
            onOpenSetting = { row ->
                if (state.query.isNotBlank()) viewModel.recordSearch(state.query)
                SettingsPage.entries.firstOrNull { it.name == row.page }?.let(SettingsDeepLink::open)
                onTab(ScanProDestinations.SETTINGS)
            },
            suggested = suggested
        )
    }
}
