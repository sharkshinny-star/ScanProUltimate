package com.example.scanpro.feature.library

import androidx.compose.ui.layout.layout
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import com.example.scanpro.core.designsystem.rememberMotionEnabled

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.THUMBNAIL_MEDIUM
import com.example.scanpro.core.ui.FileItemModel
import com.example.scanpro.core.ui.FileItemRow
import com.example.scanpro.core.ui.InlineRenameField
import com.example.scanpro.core.ui.openFile
import com.example.scanpro.core.ui.pagesLabel
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.feature.tools.FileThumbnail
import com.example.scanpro.feature.tools.HomeFileActions
import com.example.scanpro.feature.tools.RecentPdfSheet
import com.example.scanpro.feature.tools.ToolResultSheet
import com.example.scanpro.feature.tools.kept.KeptContinueRequest
import com.example.scanpro.feature.tools.kept.KeptHomeRow
import com.example.scanpro.feature.tools.mimeFor
import java.io.File

/*
 * Home's Recent list (UX round 3, W3-B, U28): the newest items of any kind (scans, what the tools made, PDFs opened)
 * in time order as a short vertical list, one look for all of them, instead of a sideways row of cards behind
 * Scans / Opened / Results chips.
 */

/** How many items Home's Recent list shows. */
internal const val HOME_RECENT_LIMIT = 5

/** Test tag of each row of the list. */
internal const val HOME_RECENT_ROW_TAG = "home-recent-row"

/** One entry of the list: what it is and when it was last used. */
internal sealed interface HomeRecentEntry {
    val key: String
    val time: Long

    class Scan(val doc: DocumentSummary) : HomeRecentEntry {
        override val key get() = "s:" + doc.id
        override val time get() = doc.updatedAt
    }

    class Made(val result: ToolResultFile) : HomeRecentEntry {
        override val key get() = "r:" + result.file.path
        override val time get() = result.modifiedAt
    }

    class Opened(val pdf: RecentPdf) : HomeRecentEntry {
        override val key get() = "p:" + pdf.uri
        override val time get() = pdf.openedAt
    }
}

/**
 * The [limit] newest entries of the three kinds. A PDF a tool made and the viewer then opened is in both stores; it is
 * listed once, as what the tool made. A tie goes to a scan, then a result, then an opened PDF.
 */
internal fun homeRecentMix(
    scans: List<DocumentSummary>,
    results: List<ToolResultFile>,
    opened: List<RecentPdf>,
    limit: Int = HOME_RECENT_LIMIT,
    /** The file an opened PDF's address stands for, as a normalised path, or null when it is not one of ours ([fileKeyOf]). */
    fileKey: (Uri) -> String? = { fileKeyOf(it) }
): List<HomeRecentEntry> {
    // By resolved file identity, not by the exact address string: a file:// path with a "./" or an alias, or the app's own
    // content:// address of the same file, is the same result (R3-m10).
    val madePaths = results.mapTo(HashSet()) { File(it.file.absolutePath).normalize().path }
    val all = scans.map { HomeRecentEntry.Scan(it) } +
        results.map { HomeRecentEntry.Made(it) } +
        opened.filterNot { pdf -> fileKey(pdf.uri)?.let { it in madePaths } == true }.map { HomeRecentEntry.Opened(it) }
    // sortedByDescending is stable, so the order above decides a tie.
    return all.sortedByDescending { it.time }.take(limit)
}

/**
 * The file an address stands for as a normalised path (no disk access): a `file:` address's path, or the app's own FileProvider
 * address of a tool result (`content://<authority>/tool_results/...`) mapped back into [filesDir]. Null for anything else.
 */
internal fun fileKeyOf(uri: Uri, filesDir: File? = null, authority: String? = null): String? = when (uri.scheme) {
    "file" -> uri.path?.let { File(it).normalize().path }
    "content" -> {
        val segments = uri.pathSegments
        if (filesDir != null && authority != null && uri.authority == authority && segments.size >= 2 && segments[0] == "tool_results") {
            File(filesDir, "tool_results/" + segments.drop(1).joinToString("/")).normalize().path
        } else null
    }
    else -> null
}

private val ROW_SHADOW_ROOM = 12.dp

/** The rows of the list as items of Home's column; each is a [FileItemRow] with a thumbnail, a type badge and one meta line. */
internal fun LazyListScope.homeRecentItems(
    entries: List<HomeRecentEntry>,
    selected: Set<String>,
    selecting: Boolean,
    now: Long,
    onOpenDocument: (String) -> Unit,
    onToggleSelection: (String) -> Unit,
    onOpenPdf: (Uri, String) -> Unit,
    actions: HomeFileActions?,
    /** The ⋮ sheet of a scan, the same as on its card in Files; null hides the button. */
    scanMenu: ((DocumentSummary) -> DocumentCardMenu)? = null,
    /** The scan whose name is being edited on its row; [onRenameDone] gets the new name, or null when cancelled. */
    renamingId: String? = null,
    onRenameDone: (String?) -> Unit = {}
) {
    // Five rows at most, so one item holding a column (8 dp apart: tighter than the list's 12 dp) is simpler than five lazy items.
    item(key = "recent_rows", contentType = "home_recent_rows") {
        // The five rows share one lazy item, so a row that goes (deleted, moved, renamed down the list) cannot use
        // animateItem: the column closes the gap instead, unless the phone's animations are off.
        Column(
            // The size animation cuts off what is outside the column: it is given room for the last row's shadow, which
            // the list does not count.
            Modifier
                .layout { measurable, constraints ->
                    val column = measurable.measure(constraints)
                    layout(column.width, column.height - ROW_SHADOW_ROOM.roundToPx()) { column.place(0, 0) }
                }
                .then(if (rememberMotionEnabled()) Modifier.animateContentSize(spring(dampingRatio = 0.9f, stiffness = 500f)) else Modifier)
                .padding(bottom = ROW_SHADOW_ROOM),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            entries.forEach { entry ->
                key(entry.key) { HomeRecentRow(entry, selected, selecting, now, onOpenDocument, onToggleSelection, onOpenPdf, actions, scanMenu, renamingId, onRenameDone) }
            }
        }
    }
}

@Composable
private fun HomeRecentRow(
    entry: HomeRecentEntry,
    selected: Set<String>,
    selecting: Boolean,
    now: Long,
    onOpenDocument: (String) -> Unit,
    onToggleSelection: (String) -> Unit,
    onOpenPdf: (Uri, String) -> Unit,
    actions: HomeFileActions?,
    scanMenu: ((DocumentSummary) -> DocumentCardMenu)?,
    renamingId: String?,
    onRenameDone: (String?) -> Unit
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    // While selecting, and while a name is edited on a row, no row opens its sheet; the button's place stays free, so the
    // names do not move under the finger that just held a row.
    val hasSheet = if (entry is HomeRecentEntry.Scan) scanMenu != null else actions != null
    val openSheet: (() -> Unit)? = if (hasSheet && !selecting && renamingId == null) ({ menuOpen = true }) else null
    val moreActions = stringResource(R.string.home_recent_more_actions)
    Box(Modifier.padding(horizontal = 16.dp).testTag(HOME_RECENT_ROW_TAG)) {
        when (entry) {
            is HomeRecentEntry.Scan -> {
                val doc = entry.doc
                FileItemRow(
                    model = FileItemModel(
                        key = entry.key, name = doc.title, where = pagesLabel(context, doc.pageCount), sizeBytes = doc.sizeBytes,
                        modifiedAt = doc.updatedAt, badge = stringResource(R.string.ux3_home_badge_scan)
                    ),
                    thumbnail = { px -> PaperThumbnail(doc, Modifier.fillMaxSize(), px.coerceAtMost(THUMBNAIL_MEDIUM), corner = 6.dp) },
                    onClick = { if (selecting) onToggleSelection(doc.id) else onOpenDocument(doc.id) },
                    onLongClick = { onToggleSelection(doc.id) },
                    selected = doc.id in selected,
                    selectionOrder = selected.indexOf(doc.id) + 1,
                    onLongClickLabel = stringResource(if (doc.id in selected) R.string.lib_card_deselect else R.string.lib_card_select),
                    onMore = openSheet,
                    reserveMore = hasSheet && renamingId != doc.id,
                    titleEditor = if (renamingId == doc.id) ({ InlineRenameField(doc.title, onRenameDone) }) else null
                )
                if (menuOpen && scanMenu != null) DocumentActionsSheet(doc, scanMenu(doc), onDismiss = { menuOpen = false })
            }
            is HomeRecentEntry.Made -> {
                val result = entry.result
                val file = result.file
                FileItemRow(
                    model = FileItemModel(entry.key, file.name, stringResource(R.string.phone_files_processed), result.sizeBytes, result.modifiedAt),
                    thumbnail = { px ->
                        FileThumbnail(file, file.extension, "${file.path}|${result.modifiedAt}", Modifier.fillMaxSize(), with(density) { px.toDp() })
                    },
                    onClick = {
                        if (file.extension.equals("pdf", ignoreCase = true)) onOpenPdf(Uri.fromFile(file), file.name)
                        else openFile(context, file.absolutePath, mimeFor(file), file.name)
                    },
                    onLongClick = openSheet,
                    onLongClickLabel = moreActions,
                    onMore = openSheet,
                    reserveMore = hasSheet
                )
                if (actions != null) ToolResultSheet(result, actions.results, open = menuOpen, onDismiss = { menuOpen = false })
            }
            is HomeRecentEntry.Opened -> {
                val pdf = entry.pdf
                FileItemRow(
                    model = FileItemModel(entry.key, pdf.name, stringResource(R.string.home_recent_opened), 0L, pdf.openedAt),
                    thumbnail = { px -> FileThumbnail(pdf.uri, "pdf", "${pdf.uri}|${pdf.openedAt}", Modifier.fillMaxSize(), with(density) { px.toDp() }, keepOnDisk = true) },
                    onClick = { onOpenPdf(pdf.uri, pdf.name) },
                    onLongClick = openSheet,
                    onLongClickLabel = moreActions,
                    onMore = openSheet,
                    reserveMore = hasSheet
                )
                if (actions != null) RecentPdfSheet(
                    pdf, open = menuOpen, onDismiss = { menuOpen = false },
                    onOpen = { onOpenPdf(pdf.uri, pdf.name) },
                    onUseWithTool = { tool -> actions.onUseRecentWithTool(pdf, tool) },
                    onRemove = { actions.onForgetRecent(pdf) },
                    onClear = actions.onClearRecent
                )
            }
        }
    }
}

/** Home's line for the newest work left unfinished in a tool, or null; a tap goes on with it on the Tools tab. */
@Composable
internal fun rememberHomeUnfinished(
    onOpenTools: () -> Unit, viewModel: com.example.scanpro.feature.tools.kept.KeptWorkViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
): (@Composable () -> Unit)? {
    val work = viewModel.shown.collectAsStateWithLifecycle().value.firstOrNull() ?: return null
    return {
        KeptHomeRow(work, onClick = { KeptContinueRequest.pending.value = work.id; onOpenTools() }, modifier = Modifier.padding(horizontal = 16.dp))
    }
}
