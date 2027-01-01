package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.ToolBarTitle
import androidx.compose.foundation.layout.consumeWindowInsets
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.collection.LruCache
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import com.example.scanpro.feature.tools.ToolScanPages
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.launch
import java.io.File

/**
 * The pages as arranged when the scanned pages are placed: the PDF's own pages (below [newFrom]) and the new ones
 * (from [newFrom] up) in their current order, with the new pages together after the [after]-th of the PDF's own
 * pages: 0 is the start, the PDF's page count the end. Removed pages stay where they are, still removed.
 */
internal fun placeNewPages(pages: List<ThumbnailPageModel>, newFrom: Int, after: Int): List<ThumbnailPageModel> {
    val own = pages.filter { it.index < newFrom }
    val added = pages.filter { it.index >= newFrom }
    val at = after.coerceIn(0, own.size)
    return own.take(at) + added + own.drop(at)
}

/** What a placement offers a page of the PDF: "after page n" counts only the PDF's own pages that are kept. */
internal fun keptOwnPages(pages: List<ThumbnailPageModel>, newFrom: Int): List<ThumbnailPageModel> = pages.filter { it.index < newFrom && it.selected }

/** The count for the Save button: pages in the file and how many of them are new. */
internal fun newPageCount(pages: List<ThumbnailPageModel>, newFrom: Int): Int = pages.count { it.index >= newFrom && it.selected }

/** The arrangement of [scan]'s pages in [baseUri]; it survives Android restarting the activity (closed in the background, display or font size changed). */
@Composable
internal fun rememberPlacementPages(baseUri: Uri, scan: ToolScanPages): SnapshotStateList<ThumbnailPageModel> =
    rememberSaveable(baseUri, scan, saver = thumbnailPagesSaver) { mutableStateListOf() }

/**
 * Once the files are open and [total] pages are known: the new pages go after the last page, already kept, and the user
 * moves them from here. An arrangement brought back stays as it is, unless it is not of exactly these pages.
 */
internal fun startPlacement(pages: MutableList<ThumbnailPageModel>, total: Int) {
    if (pages.isNotEmpty() && pages.map { it.index }.sorted() == (0 until total).toList()) return
    pages.clear()
    pages.addAll((0 until total).map { ThumbnailPageModel(it) })
}

/**
 * Add scan to PDF, after scanning: the PDF's pages and the new ones (marked "New") in the shared preview, with quick
 * placement (start, end, after a page), Move up and down, turn and remove per page, Undo, and the final Save, which
 * writes the pages in this order. The photos are kept as an unsaved scan until then, and when the user leaves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddScanPlacementScreen(
    baseUri: Uri,
    scan: ToolScanPages,
    prepare: suspend (ToolScanPages) -> Pair<File, List<Uri>>,
    onSave: (order: List<PageSpec>) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<PdfPreviewSession?>(null) }
    var drawn by remember { mutableStateOf<List<Uri>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val pages = rememberPlacementPages(baseUri, scan)
    val undoStack = remember { mutableStateListOf<List<ThumbnailPageModel>>() }
    // What Undo took back, newest last; any new change empties it.
    val redoStack = remember { mutableStateListOf<List<ThumbnailPageModel>>() }
    val snackbar = remember { SnackbarHostState() }
    var newFrom by remember { mutableIntStateOf(0) }
    var pickAfter by remember { mutableStateOf(false) }
    var viewerId by remember { mutableStateOf<Int?>(null) }
    val cache = remember { object : LruCache<Int, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(key: Int, value: Bitmap) = value.byteCount } }

    DisposableEffect(baseUri) {
        var folder: File? = null
        var opened: PdfPreviewSession? = null
        val job = scope.launch {
            try {
                // Closes what it opened itself when the page is left meanwhile (F962).
                val preview = PdfPreviewSession.open(context, baseUri)
                opened = preview
                val (dir, files) = prepare(scan)
                folder = dir
                session = preview
                drawn = files
                newFrom = preview.pageCount
                startPlacement(pages, preview.pageCount + files.size)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Out of memory too: a picture there is no room for ended the app (F963).
                failed = true
            }
        }
        onDispose {
            job.cancel()
            val toClose = opened
            val toDelete = folder
            session = null
            Thread { toClose?.close(); toDelete?.deleteRecursively() }.start()
        }
    }

    fun change(next: List<ThumbnailPageModel>) {
        undoStack.add(pages.toList())
        if (undoStack.size > 50) undoStack.removeAt(0)
        redoStack.clear()
        snackbar.currentSnackbarData?.dismiss()
        pages.clear(); pages.addAll(next)
    }
    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.add(pages.toList())
        pages.clear(); pages.addAll(previous)
    }
    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.add(pages.toList())
        pages.clear(); pages.addAll(next)
    }
    fun say(message: String, action: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(message, actionLabel = action, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onAction()
        }
    }
    val undoLabel = stringResource(R.string.common_undo)
    val redoLabel = stringResource(R.string.common_redo)
    var saveHeight by remember { mutableIntStateOf(0) }
    // The arrows at the top: each says what it did and offers the opposite, as removing a page does.
    fun undoAndSay() {
        val before = pages.toList()
        undo()
        val done = pageChange("organize", before, pages.toList()) ?: return
        val left = undoStack.size to redoStack.size
        say(resources.getString(R.string.orgp_undo_says, done.text(resources)), redoLabel) { if (undoStack.size to redoStack.size == left) redo() }
    }
    fun redoAndSay() {
        val before = pages.toList()
        redo()
        val done = pageChange("organize", before, pages.toList()) ?: return
        val left = undoStack.size to redoStack.size
        say(resources.getString(R.string.orgp_redo_says, done.text(resources)), undoLabel) { if (undoStack.size to redoStack.size == left) undo() }
    }
    val render: suspend (Int, Int) -> Bitmap? = { index, width ->
        if (index < newFrom) session?.render(index, width)
        else drawn?.getOrNull(index - newFrom)?.path?.let { path ->
            cache.get(index)?.takeIf { it.width >= width * 0.9f } ?: decodeScaled(path, width)?.also { cache.put(index, it) }
        }
    }
    // The undo step the last removal made, for the full-screen viewer's own Undo.
    var removeStep by remember { mutableIntStateOf(-1) }
    val edits = PageEdits(
        capabilities = previewCapabilitiesFor("organize"),
        onMove = { index, delta -> change(movePageBy("organize", pages.toList(), index, delta)) },
        onTurn = { index, quarters -> change(turnPageBy(pages.toList(), index, quarters)) },
        onRemove = { index ->
            val number = resultOf("organize", pages).indexOfFirst { it.index == index } + 1
            change(keepPage(pages.toList(), index, false))
            val steps = undoStack.size
            removeStep = steps
            say(resources.getString(R.string.orgp_removed_snackbar, number), undoLabel) { if (undoStack.size == steps) undo() }
        },
        onUndoRemove = { if (undoStack.size == removeStep) undo() }
    )
    val total = resultOf("organize", pages).size
    val added = newPageCount(pages, newFrom)

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
                snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = with(LocalDensity.current) { saveHeight.toDp() })) },
                topBar = {
                    TopAppBar(
                        title = { ToolBarTitle(stringResource(R.string.orgp_place_title)) },
                        navigationIcon = {
                            IconButton(onClick = onCancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_close)) }
                        },
                        actions = {
                            IconButton(onClick = ::undoAndSay, enabled = undoStack.isNotEmpty()) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
                            }
                            IconButton(onClick = ::redoAndSay, enabled = redoStack.isNotEmpty()) {
                                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo))
                            }
                        }
                    )
                }
            ) { inner ->
                Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
                    when {
                        failed -> Text(stringResource(R.string.tools_organizer_open_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
                        // An arrangement brought back is there before its files are open again.
                        pages.isEmpty() || drawn == null -> FileLoadingState(stringResource(R.string.tools_organizer_opening), Modifier.fillMaxSize())
                        else -> {
                            Text(
                                stringResource(R.string.orgp_place_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                            // Quick placement of the new pages as a group; each page can still be moved by itself below.
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PlacementChip(Icons.Default.VerticalAlignTop, stringResource(R.string.orgp_place_start)) { change(placeNewPages(pages.toList(), newFrom, 0)) }
                                PlacementChip(Icons.Default.MoreHoriz, stringResource(R.string.orgp_place_after)) { pickAfter = true }
                                PlacementChip(Icons.Default.VerticalAlignBottom, stringResource(R.string.orgp_place_end)) { change(placeNewPages(pages.toList(), newFrom, Int.MAX_VALUE)) }
                            }
                            OrganizerPreviewPane(
                                mode = "organize",
                                pages = pages,
                                render = render,
                                edits = edits,
                                onRestore = { index -> change(keepPage(pages.toList(), index, true)) },
                                onOpen = { viewerId = it },
                                saveLabel = stringResource(R.string.orgp_save_with_new, total, added),
                                saveEnabled = total > 0,
                                saveReason = if (total == 0) stringResource(R.string.orgp_empty) else null,
                                reasonIsError = true,
                                onSave = { onSave(pageSpecsOf("organize", pages)) },
                                modifier = Modifier.weight(1f),
                                isNew = { it >= newFrom },
                                onSaveHeight = { saveHeight = it }
                            )
                        }
                    }
                }
            }
        }
    }
    if (pickAfter) {
        val own = keptOwnPages(pages, newFrom)
        AlertDialog(
            onDismissRequest = { pickAfter = false },
            title = { Text(stringResource(R.string.orgp_place_after)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(own, key = { it.index }) { page ->
                        val position = own.indexOfFirst { it.index == page.index } + 1
                        Text(
                            stringResource(R.string.tools_page_number, position),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { pickAfter = false; change(placeNewPages(pages.toList(), newFrom, position)) }.padding(horizontal = 8.dp, vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickAfter = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    viewerId?.let { id -> OrganizerPageViewer(resultOf("organize", pages), id, render, edits) { viewerId = null } }
}

@Composable
private fun PlacementChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.padding(0.dp).heightIn(max = 18.dp)) }
    )
}

/** A picture file decoded no wider than needed for [width] pixels. */
private fun decodeScaled(path: String, width: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= width) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}
