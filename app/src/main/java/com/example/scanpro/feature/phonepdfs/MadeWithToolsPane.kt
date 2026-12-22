package com.example.scanpro.feature.phonepdfs

import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.FileItemCard
import com.example.scanpro.core.ui.FileItemModel
import com.example.scanpro.core.ui.FileItemRow
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.data.prefs.PhoneFilesPrefs
import com.example.scanpro.feature.library.FilesControlRow
import com.example.scanpro.core.ui.EmptyAction
import com.example.scanpro.core.ui.EmptyArt
import com.example.scanpro.core.ui.EmptyState
import com.example.scanpro.feature.library.SortButton
import com.example.scanpro.feature.tools.FileThumbnail
import com.example.scanpro.feature.tools.PDF_TOOLS
import com.example.scanpro.feature.tools.CONVERT_TO_PDF_ID
import com.example.scanpro.feature.tools.RecentPdfsHeader
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.feature.tools.DeleteResultDialog
import com.example.scanpro.feature.tools.nextToolsFor
import com.example.scanpro.navigation.TopOnTabTap

/** How Made with tools is ordered: newest first by default, like every other Files list. */
internal enum class MadeSort(val label: Int, val defaultAscending: Boolean) {
    DATE(R.string.phone_pdfs_sort_date, false), NAME(R.string.phone_pdfs_sort_name, true), SIZE(R.string.phone_pdfs_sort_size, false)
}

/** Test tag of the segment's content, and of each of its items. */
internal const val MADE_PANE_TAG = "made-with-tools-pane"
internal const val MADE_ITEM_TAG = "made-with-tools-item"

/** The files that match [query] by name, in [sort] order. Pure, so the order is unit-tested. */
internal fun <T> List<T>.matchingAndSorted(query: String, sort: MadeSort, ascending: Boolean, name: (T) -> String, size: (T) -> Long, time: (T) -> Long): List<T> {
    val needle = query.trim()
    val kept = if (needle.isEmpty()) this else filter { name(it).contains(needle, ignoreCase = true) }
    val ordered = when (sort) {
        MadeSort.DATE -> kept.sortedBy(time)
        MadeSort.NAME -> kept.sortedBy { name(it).lowercase() }
        MadeSort.SIZE -> kept.sortedBy(size)
    }
    return if (ascending) ordered else ordered.reversed()
}

/**
 * Files > Made with tools (UX round 3, U27): what Merge, Compress, Sign and the other tools made, with the PDFs opened in
 * ScanPro under a second chip while there are any. The same control row as the other segments (count, sort, list/grid), the same
 * item look ([FileItemRow] and [FileItemCard]) and every action the Tools tab's lists had: Open, Share, Save to device,
 * Use with a tool and Delete (with a confirm and, from the screen's snackbar, Undo) for results; Open, Use with a tool and
 * Remove from recent (and Clear) for opened PDFs. [query] is the top bar's search, which filters by name.
 */
@Composable
internal fun MadeWithToolsPane(
    results: List<ToolResultFile>,
    opened: List<RecentPdf>,
    actions: ToolResultActions,
    onOpenRecent: (RecentPdf) -> Unit,
    onUseRecentWithTool: (RecentPdf, String) -> Unit,
    onForgetRecent: (RecentPdf) -> Unit,
    onClearRecent: () -> Unit,
    query: String,
    onOpenTools: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * How many times something has asked for the Opened list (Home's See all on an opened PDF): each new request, also one
     * that arrives while this pane is already showing, switches to Opened once (R3-m8).
     */
    openedRequest: Int = 0
) {
    var showOpened by rememberSaveable { mutableStateOf(false) }
    // The requests already acted on, saved with the pane: a turn of the screen does not switch back to Opened by itself.
    var handledRequest by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(openedRequest) {
        if (openedRequest > handledRequest) { showOpened = true; handledRequest = openedRequest }
    }
    // The sort and the layout are the user's own: kept for the next visit, when the rest of Files starts afresh.
    val context = LocalContext.current
    val prefs = remember(context) { PhoneFilesPrefs(context) }
    var chosenSort by remember(prefs) { mutableStateOf(prefs.madeSort) }
    var grid by remember(prefs) { mutableStateOf(prefs.madeGrid) }
    val sort = MadeSort.entries.firstOrNull { it.name == chosenSort?.first } ?: MadeSort.DATE
    val ascending = chosenSort?.second ?: sort.defaultAscending
    // The chips only matter while there is something opened to switch to.
    val kindOpened = showOpened && opened.isNotEmpty()
    val shownResults = remember(results, query, sort, ascending) { results.matchingAndSorted(query, sort, ascending, { it.name }, { it.sizeBytes }, { it.modifiedAt }) }
    val shownOpened = remember(opened, query, sort, ascending) { opened.matchingAndSorted(query, sort, ascending, { it.name }, { 0L }, { it.openedAt }) }
    val count = if (kindOpened) shownOpened.size else shownResults.size
    Column(modifier.fillMaxSize().centredWidth(900.dp).testTag(MADE_PANE_TAG)) {
        if (opened.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !kindOpened, onClick = { showOpened = false }, label = { Text(stringResource(R.string.tools_results_title)) }, modifier = Modifier.testTag("processed-chip-results"))
                FilterChip(selected = kindOpened, onClick = { showOpened = true }, label = { Text(stringResource(R.string.home_recent_opened)) }, modifier = Modifier.testTag("processed-chip-opened"))
            }
        }
        val total = if (kindOpened) opened.size else results.size
        if (total > 0) {
            FilesControlRow(
                count = pluralStringResource(R.plurals.files_item_count, count, count),
                sortButton = {
                    SortButton(stringResource(sort.label), ascending) { close ->
                        MadeSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(stringResource(option.label), fontWeight = if (option == sort) androidx.compose.ui.text.font.FontWeight.SemiBold else null) },
                                onClick = {
                                    chosenSort = option.name to if (option == sort) !ascending else option.defaultAscending
                                    prefs.madeSort = chosenSort
                                    close()
                                }
                            )
                        }
                    }
                },
                grid = grid,
                onGridChange = { grid = it; prefs.madeGrid = it },
                modifier = Modifier.padding(start = 20.dp, end = 8.dp)
            )
        }
        if (kindOpened) RecentPdfsHeader(onClear = onClearRecent)
        when {
            total == 0 -> EmptyState(
                art = EmptyArt.TOOLS,
                title = stringResource(R.string.files_empty_tools_title),
                hint = stringResource(R.string.files_empty_tools_hint),
                primary = EmptyAction(stringResource(R.string.files_empty_open_tools), onOpenTools),
                modifier = Modifier.weight(1f).testTag("processed-empty")
            )
            count == 0 -> EmptyState(
                art = EmptyArt.SEARCH,
                title = stringResource(R.string.files_empty_no_match_title),
                hint = stringResource(R.string.phone_pdfs_no_match, query.trim()),
                modifier = Modifier.weight(1f)
            )
            grid -> LazyVerticalGrid(
                state = rememberLazyGridState().also { TopOnTabTap(it) },
                columns = GridCells.Adaptive(140.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (kindOpened) items(shownOpened, key = { "opened:" + it.uri }, contentType = { "opened_card" }) { pdf ->
                    OpenedItem(pdf, true, onOpenRecent, onUseRecentWithTool, onForgetRecent)
                } else items(shownResults, key = { "result:" + it.file.path }, contentType = { "result_card" }) { item ->
                    ResultItem(item, true, actions)
                }
            }
            else -> LazyColumn(
                state = rememberLazyListState().also { TopOnTabTap(it) },
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (kindOpened) items(shownOpened, key = { "opened:" + it.uri }, contentType = { "opened_row" }) { pdf ->
                    OpenedItem(pdf, false, onOpenRecent, onUseRecentWithTool, onForgetRecent, Modifier.animateItem())
                } else items(shownResults, key = { "result:" + it.file.path }, contentType = { "result_row" }) { item ->
                    // A deleted result fades out while the rest glide up (F146).
                    ResultItem(item, false, actions, Modifier.animateItem())
                }
            }
        }
    }
}

/** A thumbnail slot's content: the file's first page or picture, or its type icon, decoded at the slot's own size. */
@Composable
private fun ItemThumbnail(source: Any, extension: String, cacheKey: String, maxDimensionPx: Int) {
    val renderHeight = with(LocalDensity.current) { maxDimensionPx.toDp() }
    FileThumbnail(source, extension, cacheKey, Modifier.fillMaxSize(), renderHeight)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResultItem(item: ToolResultFile, grid: Boolean, actions: ToolResultActions, modifier: Modifier = Modifier) {
    var menuOpen by remember { mutableStateOf(false) }
    var toolsOpen by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val extension = item.file.extension
    val nextTools = remember(extension) { nextToolsFor(extension, justUsed = null) }
    val model = FileItemModel(item.file.path, item.name, stringResource(R.string.phone_files_processed), item.sizeBytes, item.modifiedAt)
    val thumbnail: @Composable (Int) -> Unit = { px -> ItemThumbnail(item.file, extension, "${item.file.path}|${item.modifiedAt}", px) }
    Box(modifier.testTag(MADE_ITEM_TAG)) {
        if (grid) FileItemCard(model, thumbnail, onClick = { actions.open(item) }, onMore = { menuOpen = true })
        else FileItemRow(model, thumbnail, onClick = { actions.open(item) }, onMore = { menuOpen = true })
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_open)) }, onClick = { menuOpen = false; actions.open(item) })
                DropdownMenuItem(text = { Text(stringResource(R.string.common_share)) }, onClick = { menuOpen = false; actions.share(item) })
                DropdownMenuItem(text = { Text(stringResource(R.string.tools_results_save)) }, onClick = { menuOpen = false; actions.save(item) })
                if (nextTools.isNotEmpty()) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_use_with_tool)) }, onClick = { menuOpen = false; toolsOpen = true })
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tools_results_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = { menuOpen = false; deleting = true }
                )
            }
            DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                nextTools.forEach { tool ->
                    DropdownMenuItem(
                        text = { Text(stringResource(tool.title)) },
                        leadingIcon = { Icon(tool.icon, contentDescription = null) },
                        onClick = { toolsOpen = false; actions.useWithTool(item, tool) }
                    )
                }
            }
        }
    }
    if (deleting) DeleteResultDialog(item.name, onConfirm = { deleting = false; actions.delete(item) }, onDismiss = { deleting = false })
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OpenedItem(
    pdf: RecentPdf,
    grid: Boolean,
    onOpen: (RecentPdf) -> Unit,
    onUseWith: (RecentPdf, String) -> Unit,
    onRemove: (RecentPdf) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    var toolsOpen by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val model = FileItemModel(pdf.uri.toString(), pdf.name, stringResource(R.string.home_recent_opened), 0L, pdf.openedAt)
    val thumbnail: @Composable (Int) -> Unit = { px -> ItemThumbnail(pdf.uri, "pdf", "${pdf.uri}|${pdf.openedAt}", px) }
    Box(modifier.testTag(MADE_ITEM_TAG)) {
        if (grid) FileItemCard(model, thumbnail, onClick = { onOpen(pdf) }, onMore = { menuOpen = true })
        else FileItemRow(model, thumbnail, onClick = { onOpen(pdf) }, onMore = { menuOpen = true })
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_open)) }, onClick = { menuOpen = false; onOpen(pdf) })
                DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_use_with_tool)) }, onClick = { menuOpen = false; toolsOpen = true })
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_remove_from_recent)) }, onClick = { menuOpen = false; removing = true })
            }
            DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                // Office to PDF takes a Word, Excel or text file, never a PDF.
                PDF_TOOLS.filter { it.id !in setOf("merge", "img2pdf", "office", CONVERT_TO_PDF_ID) }.forEach { tool ->
                    DropdownMenuItem(
                        text = { Text(stringResource(tool.title)) },
                        leadingIcon = { Icon(tool.icon, contentDescription = null) },
                        onClick = { toolsOpen = false; onUseWith(pdf, tool.id) }
                    )
                }
            }
        }
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(R.string.tools_recent_remove_title)) },
            text = { Text(stringResource(R.string.tools_recent_remove_body, pdf.name)) },
            confirmButton = { TextButton(onClick = { removing = false; onRemove(pdf) }) { Text(stringResource(R.string.tools_recent_remove)) } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

