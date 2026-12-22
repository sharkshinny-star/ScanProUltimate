package com.example.scanpro.feature.tools.pages

import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.designsystem.isLargeText
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.imaging.PdfPageFit
import com.example.scanpro.feature.tools.saveToolChoice
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.paperSizeOptions
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.PageSizeOption
import com.example.scanpro.feature.tools.PageSizeCards
import com.example.scanpro.feature.tools.PREF_MERGE_PAGE_SIZE
import com.example.scanpro.feature.tools.MoreOptions
import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.feature.tools.LocalToolPageHeader
import com.example.scanpro.feature.tools.ToolPageDescription
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.feature.tools.ToolDemoCard
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.sizeOf
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.concurrent.BackgroundWork
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import com.example.scanpro.core.designsystem.scenes.LoadingShimmer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.liveRegion
import com.example.scanpro.core.util.formatBytes
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.heading
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import com.example.scanpro.R
import kotlinx.coroutines.withContext
import android.content.Context
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableStateOf
import com.example.scanpro.feature.tools.PREF_MERGE_INTERLEAVE
import com.example.scanpro.feature.tools.PREF_MERGE_REVERSE
import com.example.scanpro.feature.tools.readToolBool
import com.example.scanpro.feature.tools.saveToolBool
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.example.scanpro.core.designsystem.DragHintLayout
import com.example.scanpro.feature.tools.firstPageThumbWidth
import com.example.scanpro.imaging.MergeOptions
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.OutlinedButton as MergeOutlinedButton
import androidx.compose.runtime.mutableStateMapOf as mergeStateMapOf
import androidx.compose.foundation.layout.fillMaxHeight
import android.graphics.Matrix
import com.example.scanpro.core.ui.AddMoreRow
import com.example.scanpro.core.ui.PageThumbStrip

/**
 * What the Merge editor shows about one picked PDF. [pages] is null when it could not be counted: [locked] when the
 * file needs a password (the merge asks for it), otherwise the system renderer could not read it.
 */
private class MergeFileInfo(val name: String, val sizeBytes: Long, val pages: Int?, val thumbnail: Bitmap?, val locked: Boolean = false)

private fun loadMergeInfo(context: Context, uri: Uri, name: String, thumbHeightPx: Int): MergeFileInfo {
    var pages: Int? = null
    var thumb: Bitmap? = null
    var size = 0L
    var locked = false
    runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            size = pfd.statSize.coerceAtLeast(0L)
            // A password-protected PDF makes PdfRenderer throw SecurityException: shown as locked, still mergeable.
            try {
                PdfRenderer(pfd).use { renderer ->
                    pages = renderer.pageCount
                    if (renderer.pageCount > 0) renderer.openPage(0).use { page ->
                        val bitmap = Bitmap.createBitmap(firstPageThumbWidth(page.width, page.height, thumbHeightPx), thumbHeightPx, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(AndroidColor.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        thumb = bitmap
                    }
                }
            } catch (_: SecurityException) {
                locked = true
            } catch (_: Exception) {
                // Damaged for the system renderer; PDFBox may still read it when merging.
            }
        }
    }
    // Some providers report no size through the descriptor (-1): ask them directly (F210).
    if (size <= 0L) size = sizeOf(context, uri)
    return MergeFileInfo(name, size, pages, thumb, locked)
}

/** Pages left out per file, as "uri", a newline, then the page numbers joined by commas, so a screen turn keeps them. */
internal fun encodeMergeExcluded(map: Map<Uri, Set<Int>>): ArrayList<String> =
    ArrayList(map.filterValues { it.isNotEmpty() }.map { (uri, pages) -> uri.toString() + "\n" + pages.sorted().joinToString(",") })

internal fun decodeMergeExcluded(saved: List<String>): Map<Uri, Set<Int>> = saved.mapNotNull { line ->
    val (uri, pages) = line.split("\n", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
    Uri.parse(uri) to pages.split(",").mapNotNull { it.toIntOrNull() }.toSet()
}.toMap()

/** Turns per file ("uri", a newline, then "page:degrees" pairs joined by commas). */
internal fun encodeMergeTurns(map: Map<Uri, Map<Int, Int>>): ArrayList<String> =
    ArrayList(map.filterValues { it.isNotEmpty() }.map { (uri, turns) -> uri.toString() + "\n" + turns.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" } })

internal fun decodeMergeTurns(saved: List<String>): Map<Uri, Map<Int, Int>> = saved.mapNotNull { line ->
    val (uri, turns) = line.split("\n", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
    Uri.parse(uri) to turns.split(",").mapNotNull { pair ->
        val (page, degrees) = pair.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
        (page.toIntOrNull() ?: return@mapNotNull null) to (degrees.toIntOrNull() ?: return@mapNotNull null)
    }.toMap()
}.toMap()

internal val mergeExcludedSaver = listSaver<SnapshotStateMap<Uri, Set<Int>>, String>(
    save = { encodeMergeExcluded(it) },
    restore = { saved -> mergeStateMapOf<Uri, Set<Int>>().apply { putAll(decodeMergeExcluded(saved)) } }
)

internal val mergeTurnsSaver = listSaver<SnapshotStateMap<Uri, Map<Int, Int>>, String>(
    save = { encodeMergeTurns(it) },
    restore = { saved -> mergeStateMapOf<Uri, Map<Int, Int>>().apply { putAll(decodeMergeTurns(saved)) } }
)

/**
 * Page [page] (0-based) of [uri] as a bitmap [width] px wide, turned clockwise by [turn] degrees (the rotation chosen in
 * the editor). Null when the file cannot be rendered (locked or damaged). Called off the main thread.
 */
internal fun renderMergePage(context: Context, uri: Uri, page: Int, width: Int, turn: Int, pageSize: PdfPageSize = PdfPageSize.AUTO): Bitmap? {
    return runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (page !in 0 until renderer.pageCount) return@runCatching null
                renderer.openPage(page).use { p ->
                    val w = width.coerceAtLeast(16)
                    val h = (w.toFloat() * p.height / p.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val seen = if (turn % 360 == 0) bitmap
                    else Bitmap.createBitmap(bitmap, 0, 0, w, h, Matrix().apply { postRotate(((turn % 360) + 360) % 360f) }, true)
                    onPaper(seen, pageSize)
                }
            }
        }
    }.getOrNull()
}

/** [page] placed on [pageSize]'s paper exactly as the merge places it ([PdfPageFit]); the picture itself when sizes are kept. */
internal fun onPaper(page: Bitmap, pageSize: PdfPageSize): Bitmap {
    val place = PdfPageFit.placement(pageSize, page.width.toFloat(), page.height.toFloat()) ?: return page
    val k = page.width / place.paperWidth
    val sheet = Bitmap.createBitmap(page.width, (place.paperHeight * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    sheet.eraseColor(AndroidColor.WHITE)
    val w = page.width * place.scale * k
    val h = page.height * place.scale * k
    val left = (sheet.width - w) / 2f
    val top = (sheet.height - h) / 2f
    android.graphics.Canvas(sheet).drawBitmap(page, null, android.graphics.RectF(left, top, left + w, top + h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    return sheet
}

/**
 * Arranges the PDFs before they are merged: each file is a card with its first page, page count and size (tap it for a strip of its pages to leave out or turn); press and
 * hold a card to drag it up or down, remove it with the cross, or add more files. The first card comes first in the
 * merged PDF. [onConfirm] gets the files in the order shown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MergeEditor(
    initialUris: List<Uri>,
    displayName: (Uri) -> String,
    onDismiss: () -> Unit,
    onConfirm: (List<Uri>, MergeOptions) -> Unit,
    onPicked: (List<Uri>) -> Unit = {},
    /** The page order chosen last time, when the editor comes back after a failure or a cancelled password. */
    initialOptions: MergeOptions = MergeOptions(reverseSecond = true)
) {
    val context = LocalContext.current
    // Front and back scans (N10): offered for two files, kept through a screen turn.
    // The choice of the last merge comes back (Merge remembers it between runs, not only while the app is open).
    var interleave by rememberSaveable { mutableStateOf(readToolBool(context, PREF_MERGE_INTERLEAVE, initialOptions.interleave)) }
    var reverseSecond by rememberSaveable { mutableStateOf(readToolBool(context, PREF_MERGE_REVERSE, initialOptions.reverseSecond)) }
    var pageSize by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_MERGE_PAGE_SIZE, initialOptions.pageSize)) }
    val order = rememberSaveable(
        saver = listSaver<SnapshotStateList<Uri>, String>(
            save = { list -> list.map(Uri::toString) },
            restore = { saved -> mutableStateListOf(*saved.map(Uri::parse).toTypedArray()) }
        )
    ) { mutableStateListOf<Uri>().apply { addAll(initialUris.distinct()) } }
    // T12: pages left out and turned per file, the file open in the page strip, and the merged-result preview.
    // Kept through a screen turn: leaving pages out and turning them is work the user would not want to redo.
    val excluded = rememberSaveable(saver = mergeExcludedSaver) { mergeStateMapOf<Uri, Set<Int>>() }
    val turns = rememberSaveable(saver = mergeTurnsSaver) { mergeStateMapOf<Uri, Map<Int, Int>>() }
    val currentPage = remember { mergeStateMapOf<Uri, Int>() }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var previewing by rememberSaveable { mutableStateOf(false) }
    // Read once per file, off the main thread, and kept while the editor is open: the cards and the totals both use it
    // (F210; each card used to read its file again whenever it scrolled back into view).
    val infos = remember { mutableStateMapOf<Uri, MergeFileInfo>() }
    val thumbPx = with(LocalDensity.current) { 88.dp.roundToPx() }
    val orderNow = order.toList()
    LaunchedEffect(orderNow) {
        val active = orderNow.toSet()
        infos.keys.filter { it !in active }.forEach { infos.remove(it) }
        for (uri in orderNow) {
            if (uri !in infos) infos[uri] = withContext(BackgroundWork.thumbnails) { loadMergeInfo(context, uri, displayName(uri), thumbPx) }
        }
    }
    val buildOptions = {
        val alternate = interleave && order.size == 2
        val files = order.toList()
        MergeOptions(
            interleave = alternate,
            reverseSecond = alternate && reverseSecond,
            excluded = files.mapIndexedNotNull { i, u -> excluded[u]?.takeIf { it.isNotEmpty() }?.let { i to it } }.toMap(),
            rotations = files.mapIndexedNotNull { i, u -> turns[u]?.filterValues { it % 360 != 0 }?.takeIf { it.isNotEmpty() }?.let { i to it } }.toMap(),
            pageSize = pageSize
        )
    }
    val counts = orderNow.map { infos[it]?.pages }
    // What the merge will contain, in order: the same list the engine uses, so the preview and the saved file agree.
    val mergedOrder = if (order.size >= 2 && counts.all { it != null }) MergeOptions.pageOrder(counts.map { it ?: 0 }, buildOptions()) else null
    val confirm = {
        val options = buildOptions()
        saveToolBool(context, PREF_MERGE_INTERLEAVE, interleave)
        saveToolBool(context, PREF_MERGE_REVERSE, reverseSecond)
        saveToolChoice(context, PREF_MERGE_PAGE_SIZE, pageSize)
        onConfirm(order.toList(), options)
    }
    // Closing after the list was rearranged, added to or trimmed asks first, as Organise and Sign do.
    val guard = rememberLeaveGuard(
        { order.toList() != initialUris.distinct() || excluded.values.any { it.isNotEmpty() } || turns.values.any { t -> t.values.any { it % 360 != 0 } } },
        onDismiss, onSave = confirm.takeIf { order.size >= 2 && mergedOrder?.isEmpty() != true }
    )
    // Back and Close fold a file's open pages first.
    val close: () -> Unit = { if (order.any { it.toString() == expanded }) expanded = null else guard.close() }
    val addFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val fresh = uris.filter { it !in order }
        if (fresh.isNotEmpty()) { order.addAll(fresh); onPicked(fresh) }
    }
    if (previewing) {
        val sequence = mergedOrder.orEmpty()
        val files = order.toList()
        val seen = HashSet<Int>()
        // The note goes under the first page of each file: "From Invoice.pdf".
        val firstOfFile = sequence.mapIndexedNotNull { i, (file, _) -> if (seen.add(file)) i to file else null }.toMap()
        val fromFile = stringResource(R.string.tools_merge_from_file, "%s")
        val options = buildOptions()
        ResultPreviewScreen(
            title = stringResource(R.string.tools_merge_preview_title),
            pageCount = sequence.size,
            render = { index, width ->
                val (file, page) = sequence[index]
                val uri = files[file]
                withContext(BackgroundWork.thumbnails) { renderMergePage(context, uri, page, width, options.rotations[file]?.get(page) ?: 0, options.pageSize) }
            },
            confirmLabel = stringResource(R.string.tools_merge_action, files.size),
            onConfirm = { previewing = false; confirm() },
            onBack = { previewing = false },
            noteFor = { index -> firstOfFile[index]?.let { file -> fromFile.replace("%s", infos[files[file]]?.name ?: displayName(files[file])) } }
        )
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)
    ) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                  Column {
                    TopAppBar(
                        title = {
                            Column {
                                Text(stringResource(R.string.tools_order_merge_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                                Text(pluralStringResource(R.plurals.tools_merge_files_count, order.size, order.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } },
                        actions = {
                            IconButton(onClick = { addFiles.launchOrExplain(context, arrayOf("application/pdf")) }, modifier = Modifier.coachTarget("merge-plus")) {
                                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.tools_merge_add_files))
                            }
                        }
                    )
                    // W4-B: what the tool does, under its name (replaces the first-use introduction).
                    LocalToolPageHeader.current?.let { ToolPageDescription(it.description) }
                  }
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, modifier = Modifier.testTag("merge_bottom_bar")) {
                        Column(Modifier.fillMaxWidth().bottomBarPadding().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth()) {
                            MergeSummary(orderNow, infos, mergedOrder?.size)
                            Button(
                                onClick = confirm,
                                enabled = order.size >= 2 && mergedOrder?.isEmpty() != true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            ) {
                                Text(
                                    if (order.size >= 2) stringResource(R.string.tools_merge_action, order.size) else stringResource(R.string.tools_merge_need_two),
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    if (order.isEmpty()) {
                        Column(
                            Modifier.fillMaxSize().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.tools_merge_need_two),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(onClick = { addFiles.launchOrExplain(context, arrayOf("application/pdf")) }) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.tools_merge_add_files))
                            }
                        }
                    } else {
                        val grid = rememberLazyGridState()
                        ToolTour(
                            "merge", ready = order.toList() == initialUris.distinct() && orderNow.all { it in infos },
                            // The first card comes after the options at the top of the list, the empty one after the last file.
                            reveal = mapOf("merge-add" to { grid.scrollToItem(order.size + 1) }, "merge-file" to { grid.scrollToItem(1) }, "merge-preview" to { grid.scrollToItem(0) })
                        )
                        ReorderablePageGrid(
                            items = order.toList(),
                            key = { it.toString() },
                            onMove = { from, to -> if (from in order.indices) order.add(to.coerceIn(0, order.lastIndex), order.removeAt(from)) },
                            columns = GridCells.Fixed(1),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            header = {
                                Column(Modifier.fillMaxWidth()) {
                                    ToolDemoCard("merge")
                                    if (orderNow.size == 2) {
                                        MergeOrderOptions(
                                            interleave = interleave,
                                            reverseSecond = reverseSecond,
                                            pageCounts = counts,
                                            onInterleave = { interleave = it },
                                            onReverseSecond = { reverseSecond = it }
                                        )
                                    }
                                    MergePageSize(pageSize) { pageSize = it }
                                    if (mergedOrder?.isEmpty() == true) {
                                        Text(stringResource(R.string.tools_merge_all_left_out), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp))
                                    }
                                    MergeOutlinedButton(
                                        onClick = { previewing = true },
                                        enabled = !mergedOrder.isNullOrEmpty(),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.coachTarget("merge-preview").testTag("merge_preview").fillMaxWidth().heightIn(min = 48.dp)
                                    ) { Text(stringResource(R.string.tools_merge_preview), maxLines = 2, textAlign = TextAlign.Center) }
                                    if (order.size > 1) ReorderHintBanner(stringResource(R.string.tools_merge_hint), DragHintLayout.List, modifier = Modifier.padding(vertical = 4.dp))
                                }
                            },
                            gridState = grid,
                            footer = { AddMoreRow(stringResource(R.string.tools_add_more), stringResource(R.string.tools_add_more_pdfs), { addFiles.launchOrExplain(context, arrayOf("application/pdf")) }, Modifier.coachTarget("merge-add")) }
                        ) { uri, index, dragging ->
                            MergeFileCard(
                                modifier = if (index == 0) Modifier.coachTarget("merge-file") else Modifier,
                                info = infos[uri],
                                position = index + 1,
                                lifted = dragging,
                                onRemove = { order.remove(uri) },
                                expanded = expanded == uri.toString(),
                                onToggle = { expanded = if (expanded == uri.toString()) null else uri.toString() },
                                pagePanel = {
                                    val count = infos[uri]?.pages
                                    if (count != null && count > 0) MergePagePanel(
                                        context = context,
                                        uri = uri,
                                        pageCount = count,
                                        excluded = excluded[uri].orEmpty(),
                                        turns = turns[uri].orEmpty(),
                                        current = (currentPage[uri] ?: 0).coerceIn(0, count - 1),
                                        onCurrent = { currentPage[uri] = it },
                                        onToggleInclude = { page ->
                                            val now = excluded[uri].orEmpty()
                                            excluded[uri] = if (page in now) now - page else now + page
                                        },
                                        onTurn = { page, by ->
                                            val now = turns[uri].orEmpty()
                                            turns[uri] = now + (page to (((now[page] ?: 0) + by) % 360 + 360) % 360)
                                        }
                                    )
                                },
                                onMoveUp = if (index > 0) ({ order.add(index - 1, order.removeAt(index)) }) else null,
                                onMoveDown = if (index < order.lastIndex) ({ order.add(index + 1, order.removeAt(index)) }) else null,
                                context = context
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MergeFileCard(
    info: MergeFileInfo?,
    position: Int,
    lifted: Boolean,
    onRemove: () -> Unit,
    expanded: Boolean,
    onToggle: () -> Unit,
    pagePanel: @Composable () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    context: Context,
    modifier: Modifier = Modifier
) {
    // Dragging is the only visible way to reorder; TalkBack and switch users get Move up / Move down actions.
    val moveUpLabel = stringResource(R.string.tools_order_move_up)
    val moveDownLabel = stringResource(R.string.tools_order_move_down)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = if (lifted) 6.dp else 0.dp,
        shadowElevation = if (lifted) 8.dp else 0.dp,
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp).semantics {
            customActions = buildList {
                onMoveUp?.let { add(CustomAccessibilityAction(moveUpLabel) { it(); true }) }
                onMoveDown?.let { add(CustomAccessibilityAction(moveDownLabel) { it(); true }) }
            }
        }
    ) {
        Column {
        val chooseLabel = stringResource(R.string.tools_merge_choose_pages)
        // Large text: the name needs the width the three controls take, so they stand under it.
        val under = isLargeText()
        val controls = @Composable {
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Default.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.tools_merge_remove, info?.name ?: ""))
            }
        }
        Row(
            Modifier.clickable(role = Role.Button, onClickLabel = chooseLabel, onClick = onToggle).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$position", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
            Box(
                Modifier.size(width = 64.dp, height = 88.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val loaded = info
                when {
                    loaded == null -> LoadingShimmer(Modifier.matchParentSize())
                    loaded.thumbnail != null -> Image(loaded.thumbnail.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    loaded.pages == null -> Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                FileNameText(info?.name ?: stringResource(R.string.tools_file_fallback_name), style = MaterialTheme.typography.bodyLarge)
                val loaded = info
                if (loaded != null) {
                    val size = Formatter.formatShortFileSize(context, loaded.sizeBytes)
                    Text(
                        when {
                            loaded.pages != null -> pluralStringResource(R.plurals.tools_merge_meta, loaded.pages, loaded.pages, size)
                            loaded.locked -> stringResource(R.string.tools_merge_meta_locked, size)
                            else -> stringResource(R.string.pages_merge_unreadable, size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (loaded.pages == null && !loaded.locked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!under) controls()
        }
        if (under) Row(Modifier.fillMaxWidth().padding(end = 10.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { controls() }
        if (expanded) Box(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) { pagePanel() }
        }
    }
}

/**
 * Page order for a merge of two files (N10): file after file, or alternating pages for front and back scans from a
 * one-sided feeder, with the backs optionally last page first. Each row is one tap target of at least 48 dp and wraps
 * its text, so the bottom bar grows only by the rows' own height.
 */
@Composable
private fun MergeOrderOptions(
    interleave: Boolean,
    reverseSecond: Boolean,
    pageCounts: List<Int?>,
    onInterleave: (Boolean) -> Unit,
    onReverseSecond: (Boolean) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        MergeSwitchRow(
            title = stringResource(R.string.tools_merge_interleave_title),
            subtitle = stringResource(R.string.tools_merge_interleave_sub),
            checked = interleave,
            onChange = onInterleave,
            tag = "merge_interleave"
        )
        if (interleave) {
            MergeSwitchRow(
                title = stringResource(R.string.tools_merge_reverse_title),
                subtitle = stringResource(R.string.tools_merge_reverse_sub),
                checked = reverseSecond,
                onChange = onReverseSecond,
                tag = "merge_reverse_second"
            )
            val first = pageCounts.getOrNull(0)
            val second = pageCounts.getOrNull(1)
            if (first != null && second != null && first != second) {
                Text(
                    stringResource(R.string.tools_merge_interleave_uneven, first, second),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

/** The size of the merged pages, folded: most merges keep the sizes the files have. The row says what is chosen. */
@Composable
private fun MergePageSize(selected: PdfPageSize, onSelect: (PdfPageSize) -> Unit) {
    val name = stringResource(if (selected == PdfPageSize.AUTO) R.string.merge_size_keep else selected.labelRes)
    MoreOptions(Modifier.padding(bottom = 6.dp).testTag("merge_page_size"), summary = stringResource(R.string.tools_img2pdf_page_size) + ": " + name) {
        ToolSection(stringResource(R.string.tools_img2pdf_page_size)) {
            PageSizeCards(
                listOf(PageSizeOption(PdfPageSize.AUTO, stringResource(R.string.merge_size_keep), note = stringResource(R.string.merge_size_keep_note))) + paperSizeOptions(),
                selected, onSelect
            )
            ToolHint(if (selected == PdfPageSize.AUTO) stringResource(R.string.merge_size_keep_hint) else stringResource(R.string.merge_size_fit_hint, name))
        }
    }
}

@Composable
private fun MergeSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .testTag(tag)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * What the merge will make, above its button: one PDF of so many pages and about so big (the sizes added up), or
 * "Counting pages" while files are still being read. Files that need a password are counted when the merge asks for it.
 */
@Composable
private fun MergePagePanel(
    context: Context,
    uri: Uri,
    pageCount: Int,
    excluded: Set<Int>,
    turns: Map<Int, Int>,
    current: Int,
    onCurrent: (Int) -> Unit,
    onToggleInclude: (Int) -> Unit,
    onTurn: (page: Int, by: Int) -> Unit
) {
    val included = (0 until pageCount).filter { it !in excluded }.toSet()
    Column(Modifier.fillMaxWidth().testTag("merge_page_panel")) {
        Text(
            stringResource(R.string.tools_merge_pages_included, included.size, pageCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        PageThumbStrip(
            pageCount = pageCount,
            currentPage = current,
            onJump = onCurrent,
            cacheKey = uri to turns,
            thumbnail = { page -> renderMergePage(context, uri, page, 96, turns[page] ?: 0) },
            selected = included,
            floating = false,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            MergeOutlinedButton(
                onClick = { onToggleInclude(current) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("merge_toggle_page")
            ) {
                Text(
                    stringResource(if (current in excluded) R.string.tools_merge_page_include else R.string.tools_merge_page_leave_out, current + 1),
                    maxLines = 2, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge
                )
            }
            IconButton(onClick = { onTurn(current, 270) }, modifier = Modifier.size(48.dp).testTag("merge_turn_left")) {
                Icon(Icons.Default.RotateLeft, contentDescription = stringResource(R.string.tools_merge_turn_left))
            }
            IconButton(onClick = { onTurn(current, 90) }, modifier = Modifier.size(48.dp).testTag("merge_turn_right")) {
                Icon(Icons.Default.RotateRight, contentDescription = stringResource(R.string.tools_merge_turn_right))
            }
        }
    }
}

/**
 * What the merge will make, above its button: one PDF of so many pages and about so big (the sizes added up), or
 * "Counting pages" while files are still being read. [includedPages], when known, is the count after pages were left out.
 */
@Composable
private fun MergeSummary(order: List<Uri>, infos: Map<Uri, MergeFileInfo>, includedPages: Int? = null) {
    if (order.size < 2) return
    val context = LocalContext.current
    val known = order.mapNotNull { infos[it] }
    val text = if (known.size < order.size) {
        stringResource(R.string.pages_merge_counting)
    } else {
        val pages = includedPages ?: known.sumOf { it.pages ?: 0 }
        val bytes = known.sumOf { it.sizeBytes }
        val pagesText = pluralStringResource(R.plurals.pdf_outcome_pages, pages, pages)
        val unknown = known.count { it.pages == null }
        stringResource(R.string.pages_merge_summary, pagesText, formatBytes(context, bytes)) +
            if (unknown > 0) " " + pluralStringResource(R.plurals.pages_merge_not_counted, unknown, unknown) else ""
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}
