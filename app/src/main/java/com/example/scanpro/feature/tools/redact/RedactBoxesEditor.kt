package com.example.scanpro.feature.tools.redact

import com.example.scanpro.core.ui.LocalUnsavedWork
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.ToolDemoHelpButton
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfRedactTools
import com.example.scanpro.imaging.PdfToolResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A finished drag as a drawn box on [page], normalised to the page shown at [size]; null for a slip of the finger
 * (shorter than [PdfRedactTools.MIN_BOX_SHARE] of the page either way). Edges are clamped and ordered, so a drag in
 * any direction works.
 */
internal fun dragToBox(page: Int, start: Offset, end: Offset, size: Size): PdfRedactTools.DrawnBox? {
    if (size.width <= 0f || size.height <= 0f) return null
    val left = (minOf(start.x, end.x) / size.width).coerceIn(0f, 1f)
    val right = (maxOf(start.x, end.x) / size.width).coerceIn(0f, 1f)
    val top = (minOf(start.y, end.y) / size.height).coerceIn(0f, 1f)
    val bottom = (maxOf(start.y, end.y) / size.height).coerceIn(0f, 1f)
    if (right - left < PdfRedactTools.MIN_BOX_SHARE || bottom - top < PdfRedactTools.MIN_BOX_SHARE) return null
    return PdfRedactTools.DrawnBox(page, left, top, right, bottom)
}

private val BoxSaver = listSaver<MutableList<PdfRedactTools.DrawnBox>, Float>(
    save = { boxes -> boxes.flatMap { listOf(it.page.toFloat(), it.left, it.top, it.right, it.bottom) } },
    restore = { flat ->
        flat.chunked(5).map { (p, l, t, r, b) -> PdfRedactTools.DrawnBox(p.toInt(), l, t, r, b) }.toMutableStateList()
    }
)


/** The cache folder for the check-before-saving copy; emptied when the editor opens and when the copy is not kept. */
internal const val REDACT_PREVIEW_DIR = "redact_preview"

/** The redacted copy made for the check before saving, and the renderer showing it. */
private class PreparedRedaction(val result: PdfToolResult, val session: PdfPreviewSession)

/** Fill of a box: opaque black, exactly as it is saved; with Peek on, see-through so the box can be lined up. */
internal fun redactBoxFill(peek: Boolean): Color = if (peek) Color.Black.copy(alpha = PEEK_ALPHA) else Color.Black

internal const val PEEK_ALPHA = 0.4f
private val PICKED = Color(0xFF1E88E5)

/**
 * Redact by drawing boxes (F174): the pages are shown one at a time and a drag on empty page draws a box. A tap picks
 * a box, which then moves with a drag and resizes by its eight grips; undo and redo cover every change. Boxes are drawn
 * solid black, as they are saved (Peek shows what is under them). "Redact n areas" first writes the redacted copy to
 * the cache and shows it page by page; Confirm hands that copy on, Back to edit throws it away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RedactBoxesEditor(
    uri: Uri,
    onDismiss: () -> Unit,
    /** The boxes, and the redacted copy the user checked (null if none was made; the caller then makes it). */
    onConfirm: (List<PdfRedactTools.DrawnBox>, PdfToolResult?) -> Unit,
    /** Tests: page pictures and the page count, instead of opening [uri] with PdfRenderer (which Robolectric lacks). */
    images: AnnotatePageImages? = null,
    imagePageCount: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<PdfPreviewSession?>(null) }
    var openFailed by remember { mutableStateOf(false) }
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val boxes = rememberSaveable(saver = BoxSaver) { mutableListOf<PdfRedactTools.DrawnBox>().toMutableStateList() }
    val history = remember { BoxHistory() }
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var peek by rememberSaveable { mutableStateOf(false) }
    // Back or Close with boxes drawn asks first (B03, E06): they were lost without a word.
    var prepared by remember { mutableStateOf<PreparedRedaction?>(null) }
    var preparing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var prepareError by remember { mutableStateOf<String?>(null) }
    var handedOver by remember { mutableStateOf(false) }

    fun dropPrepared() {
        val open = prepared ?: return
        prepared = null
        Thread { open.session.close(); open.result.outputFile.delete() }.start()
    }
    fun change(next: List<PdfRedactTools.DrawnBox>) {
        history.record(boxes.toList())
        boxes.clear(); boxes.addAll(next)
    }
    fun restore(next: List<PdfRedactTools.DrawnBox>?, pageCount: Int) {
        next ?: return
        val page = firstChangedPage(boxes.toList(), next)
        boxes.clear(); boxes.addAll(next)
        selectedIndex = null
        if (page != null && pageCount > 0) pageIndex = page.coerceIn(0, pageCount - 1)
    }

    // A copy left by a run that was killed: never kept, so it goes (older than ten minutes, so one being handed on stays).
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val stale = System.currentTimeMillis() - 10 * 60_000L
            File(context.cacheDir, REDACT_PREVIEW_DIR).listFiles()?.forEach { if (it.lastModified() < stale) it.delete() }
        }
    }
    DisposableEffect(uri) {
        onDispose {
            val open = session
            session = null
            if (open != null) Thread { open.close() }.start()
            val copy = prepared
            prepared = null
            if (copy != null) Thread { copy.session.close(); if (!handedOver) copy.result.outputFile.delete() }.start()
        }
    }
    val opened by produceState<PdfPreviewSession?>(null, uri) {
        if (images != null) return@produceState
        val ready = withContext(NonCancellable + Dispatchers.IO) {
            try {
                PdfPreviewSession.open(context, uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
        }
        if (!isActive) {
            if (ready != null) Thread { ready.close() }.start()
            return@produceState
        }
        value = ready
        session = ready
        openFailed = ready == null
        // Closed here too: a session that finished opening after the page was closed would otherwise keep its copy.
        awaitDispose { if (ready != null) Thread { ready.close() }.start() }
    }
    val preview = opened
    val pageCount = if (images != null) imagePageCount else preview?.pageCount ?: 0
    // Kept with its page and used only while that page is shown, so boxes are never drawn or dragged on another page's image.
    val rendered by produceState<Pair<Int, Bitmap?>?>(null, preview, pageIndex) {
        if (images != null) { value = pageIndex to images.render(pageIndex, 1100); return@produceState }
        value = preview?.let { pageIndex to withContext(Dispatchers.IO) { runCatching { it.render(pageIndex, 1100) }.getOrNull() } }
    }
    val bitmap = rendered?.takeIf { it.first == pageIndex }?.second
    val selected = selectedIndex?.takeIf { it in boxes.indices && boxes[it].page == pageIndex }

    // The check before saving: the real redacted file, written to the cache, then shown page by page.
    fun makePreview() {
        if (preparing != null) return
        selectedIndex = null
        prepareError = null
        preparing = 0 to pageCount
        val chosen = boxes.toList()
        scope.launch {
            val file = File(File(context.cacheDir, REDACT_PREVIEW_DIR).apply { mkdirs() }, "${UUID.randomUUID()}.pdf")
            try {
                val result = PdfRedactTools.redactBoxes(context, uri, chosen, file) { current, total, _ -> preparing = current to total }
                val shown = PdfPreviewSession.open(context, Uri.fromFile(file))
                prepared = PreparedRedaction(result, shown)
            } catch (cancelled: CancellationException) {
                file.delete()
                throw cancelled
            } catch (error: Throwable) {
                file.delete()
                // Empty for a failure with no message of its own: the general one is shown.
                prepareError = (error as? UserFacingException)?.message.orEmpty()
            } finally {
                preparing = null
            }
        }
    }

    // Save opens the check of the redacted copy, as the button does.
    fun save() = if (images != null) onConfirm(boxes.toList(), null) else makePreview()
    val guard = rememberLeaveGuard(
        { boxes.isNotEmpty() }, onDismiss, onSave = { save() }.takeIf { pageCount > 0 && !openFailed },
        changedPages = { boxes.mapTo(HashSet()) { it.page }.size }
    )
    val unsavedWork = LocalUnsavedWork.current
    val close: () -> Unit = {
        when {
            prepared != null -> { dropPrepared(); unsavedWork?.saveCancelled() }
            preparing != null -> Unit
            else -> guard.close()
        }
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val ready = prepared
            if (ready != null) {
                RedactPreviewStep(
                    pageCount = ready.session.pageCount,
                    images = { page, width -> withContext(Dispatchers.IO) { ready.session.render(page, width) } },
                    onBack = { dropPrepared(); unsavedWork?.saveCancelled() },
                    onConfirm = {
                        handedOver = true
                        prepared = null
                        Thread { ready.session.close() }.start()
                        onConfirm(boxes.toList(), ready.result)
                    }
                )
                return@Surface
            }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.tools_card_redact_box), style = MaterialTheme.typography.titleLarge, maxLines = 1) },
                        navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } },
                        actions = { ToolDemoHelpButton("redact_box") }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                        Column(Modifier.bottomBarPadding()) {
                            // Edit row: undo, redo, peek; with a box picked, copy it to every page and remove it.
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp).testTag("redact_box_actions"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                IconButton(onClick = { restore(history.undo(boxes.toList()), pageCount) }, enabled = history.canUndo) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
                                }
                                IconButton(onClick = { restore(history.redo(boxes.toList()), pageCount) }, enabled = history.canRedo) {
                                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo))
                                }
                                IconToggleButton(checked = peek, onCheckedChange = { peek = it }, modifier = Modifier.coachTarget("redact-peek")) {
                                    Icon(
                                        if (peek) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = stringResource(R.string.tools_redact_box_peek)
                                    )
                                }
                                val chosen = selected
                                if (chosen != null && pageCount > 1) {
                                    IconButton(onClick = { change(sameOnEveryPage(boxes.toList(), chosen, pageCount)) }) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.tools_redact_box_every_page))
                                    }
                                }
                                if (chosen != null) {
                                    IconButton(onClick = { change(boxes.toList().filterIndexed { i, _ -> i != chosen }); selectedIndex = null }) {
                                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.tools_redact_box_remove))
                                    }
                                }
                            }
                            if (pageCount > 1) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    IconButton(onClick = { selectedIndex = null; pageIndex = (pageIndex - 1).coerceAtLeast(0) }, enabled = pageIndex > 0) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.tools_redact_box_previous))
                                    }
                                    val onPage = boxes.count { it.page == pageIndex }
                                    val pageLabel = stringResource(R.string.viewer_page_of, pageIndex + 1, pageCount)
                                    Text(
                                        if (onPage == 0) pageLabel
                                        else stringResource(R.string.tools_redact_box_pager, pageLabel, pluralStringResource(R.plurals.edit_redact_box_areas, onPage, onPage)),
                                        style = MaterialTheme.typography.labelLarge,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    IconButton(onClick = { selectedIndex = null; pageIndex = (pageIndex + 1).coerceAtMost(pageCount - 1) }, enabled = pageIndex < pageCount - 1) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.tools_redact_box_next))
                                    }
                                }
                            }
                            // Always one line tall (empty before the first box), so the page does not jump when it appears.
                            run {
                                val pagesWithBoxes = boxes.map { it.page }.distinct().size
                                Text(
                                    prepareError?.ifEmpty { stringResource(R.string.tools_redact_err_failed) } ?: if (boxes.isEmpty()) "" else stringResource(
                                        R.string.edit_redact_box_summary,
                                        pluralStringResource(R.plurals.edit_redact_box_areas, boxes.size, boxes.size),
                                        pluralStringResource(R.plurals.pdf_outcome_pages, pagesWithBoxes, pagesWithBoxes)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (prepareError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)
                                )
                            }
                            Button(
                                onClick = ::save,
                                enabled = boxes.isNotEmpty() && preparing == null,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth().heightIn(min = 52.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.padding(horizontal = 4.dp))
                                Text(
                                    if (boxes.isEmpty()) stringResource(R.string.tools_redact_box_apply_empty)
                                    else pluralStringResource(R.plurals.tools_redact_box_apply, boxes.size, boxes.size),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    ToolTour("redact_box", ready = bitmap != null && boxes.isEmpty() && preparing == null)
                    Text(
                        stringResource(R.string.tools_redact_box_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    Box(Modifier.fillMaxSize().padding(horizontal = 12.dp).padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                        val shown = bitmap
                        val making = preparing
                        when {
                            making != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ScanProLoading(loading = true, kind = LoadingKind.Page)
                                Text(
                                    stringResource(R.string.tools_redact_preview_making, making.first.coerceAtLeast(1), making.second.coerceAtLeast(1)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                            openFailed -> Text(stringResource(R.string.tools_redact_box_err_preview), style = MaterialTheme.typography.bodyMedium)
                            shown == null -> ScanProLoading(loading = true, kind = LoadingKind.Page)
                            else -> PageWithBoxes(
                                bitmap = shown,
                                page = pageIndex,
                                boxes = boxes,
                                selected = selected,
                                peek = peek,
                                onSelect = { selectedIndex = it },
                                onDrawn = { box -> change(boxes.toList() + box); selectedIndex = boxes.size - 1 },
                                onEdited = { before -> history.record(before) }
                            )
                        }
                    }
                }
            }
            LeaveQuestion(guard)
        }
    }
}

/**
 * The check before saving: every page of the real redacted file (not the boxes over the original), large, one per
 * row with its number, under a note that what was under the boxes is gone. Back to edit or Confirm.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RedactPreviewStep(
    pageCount: Int,
    images: AnnotatePageImages,
    onBack: () -> Unit,
    onConfirm: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tools_redact_preview_title), style = MaterialTheme.typography.titleLarge, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.tools_redact_preview_back))
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                Row(
                    Modifier.bottomBarPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("redact_preview_back")) {
                        Text(stringResource(R.string.tools_redact_preview_back), textAlign = TextAlign.Center)
                    }
                    Button(onClick = onConfirm, modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("redact_preview_confirm")) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text(stringResource(R.string.tools_redact_preview_confirm), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).testTag("redact_preview_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(10.dp))
                        Text(
                            stringResource(R.string.tools_redact_preview_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            items(pageCount) { page -> PreviewPage(page, pageCount, images) }
        }
    }
}

@Composable
private fun PreviewPage(page: Int, pageCount: Int, images: AnnotatePageImages) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.toInt().coerceIn(200, 1400)
        val picture by produceState<Bitmap?>(null, page, widthPx) { value = runCatching { images.render(page, widthPx) }.getOrNull() }
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.viewer_page_of, page + 1, pageCount),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            val shown = picture
            val ratio = shown?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: (1f / 1.414f)
            Box(
                Modifier.fillMaxWidth().aspectRatio(ratio).border(1.dp, MaterialTheme.colorScheme.outlineVariant).testTag("redact_preview_page"),
                contentAlignment = Alignment.Center
            ) {
                if (shown == null) ScanProLoading(loading = true, kind = LoadingKind.Page)
                else Image(shown.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun PageWithBoxes(
    bitmap: Bitmap,
    page: Int,
    boxes: MutableList<PdfRedactTools.DrawnBox>,
    selected: Int?,
    peek: Boolean,
    onSelect: (Int?) -> Unit,
    onDrawn: (PdfRedactTools.DrawnBox) -> Unit,
    /** A move or resize finished: the list as it was before, for undo. */
    onEdited: (List<PdfRedactTools.DrawnBox>) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val scale = minOf(maxW / bitmap.width, maxH / bitmap.height)
        val shownW = bitmap.width * scale
        val shownH = bitmap.height * scale
        var dragStart by remember { mutableStateOf<Offset?>(null) }
        var dragNow by remember { mutableStateOf<Offset?>(null) }
        // Pinch to zoom and pan with two fingers (B04): boxes over small print could not be placed precisely on a
        // page fitted to a phone screen. One finger draws, picks, moves or resizes a box, at any zoom.
        var zoom by remember(page) { mutableFloatStateOf(1f) }
        var pan by remember(page) { mutableStateOf(Offset.Zero) }
        val centre = Offset(shownW / 2f, shownH / 2f)
        val latestSelected by rememberUpdatedState(selected)
        val reachPx = with(density) { 24.dp.toPx() }
        Box(
            Modifier
                .size(with(density) { shownW.toDp() }, with(density) { shownH.toDp() })
                .clipToBounds()
                .testTag("redact_box_page")
                // Keyed on the page: a drag that outlives a page turn must not land boxes on the wrong page.
                .pointerInput(page, shownW, shownH) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val first = toPageContent(down.position, centre, pan, zoom)
                        val nx = first.x / shownW
                        val ny = first.y / shownH
                        // 48 dp touch targets on screen, whatever the zoom.
                        val hit = hitBox(boxes, page, latestSelected, nx, ny, reachPx / zoom / shownW, reachPx / zoom / shownH)
                        val before = boxes.toList()
                        val startBox = hit?.let { boxes[it.first] }
                        var moved = false
                        var pinched = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                if (!pinched && hit != null && startBox != null) boxes[hit.first] = startBox
                                pinched = true
                                dragStart = null; dragNow = null
                                val (z, t) = zoomAbout(event.calculateCentroid(), event.calculateZoom(), event.calculatePan(), centre, pan, zoom, shownW, shownH)
                                zoom = z; pan = t
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (pinched) continue
                            val change = pressed.first()
                            if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                if (hit != null) onSelect(hit.first) else dragStart = first
                            }
                            if (moved) {
                                val now = toPageContent(change.position, centre, pan, zoom)
                                if (hit != null && startBox != null) {
                                    boxes[hit.first] = dragBox(startBox, hit.second, (now.x - first.x) / shownW, (now.y - first.y) / shownH)
                                } else {
                                    dragNow = now
                                }
                                change.consume()
                            }
                        }
                        val startAt = dragStart
                        val endAt = dragNow
                        dragStart = null; dragNow = null
                        if (pinched) return@awaitEachGesture
                        when {
                            moved && hit != null -> if (boxes[hit.first] !== startBox) onEdited(before)
                            moved && startAt != null && endAt != null -> dragToBox(page, startAt, endAt, Size(shownW, shownH))?.let(onDrawn)
                            !moved -> onSelect(hit?.first)
                        }
                    }
                }
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y
                }
            ) {
                Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize()) {
                    val fill = redactBoxFill(peek)
                    boxes.forEachIndexed { i, box ->
                        if (box.page != page) return@forEachIndexed
                        val rect = Rect(box.left * shownW, box.top * shownH, box.right * shownW, box.bottom * shownH)
                        // Solid, exactly as it is saved; Peek shows the page through it to line it up.
                        drawRect(fill, rect.topLeft, rect.size)
                        if (i == selected) {
                            val line = 2.dp.toPx() / zoom
                            drawRect(PICKED, rect.topLeft, rect.size, style = Stroke(width = line))
                            val radius = 7.dp.toPx() / zoom
                            BoxGrip.HANDLES.forEach { grip ->
                                val (gx, gy) = gripPoint(box, grip)
                                val at = Offset(gx * shownW, gy * shownH)
                                drawCircle(Color.White, radius, at)
                                drawCircle(PICKED, radius, at, style = Stroke(width = line))
                            }
                        }
                    }
                    val start = dragStart
                    val now = dragNow
                    if (start != null && now != null) {
                        val rect = Rect(
                            minOf(start.x, now.x), minOf(start.y, now.y),
                            maxOf(start.x, now.x), maxOf(start.y, now.y)
                        )
                        drawRect(fill, rect.topLeft, rect.size)
                        drawRect(PICKED, rect.topLeft, rect.size, style = Stroke(width = 2.dp.toPx() / zoom))
                    }
                }
            }
        }
    }
}

/** A touch on the zoomed page (layer scaled by [zoom] about [centre], then moved by [pan]) in unzoomed page pixels. */
internal fun toPageContent(touch: Offset, centre: Offset, pan: Offset, zoom: Float): Offset =
    centre + (touch - centre - pan) / zoom

/**
 * The zoom and pan after a pinch step: scaled by [factor] about the fingers' [centroid] (that point of the page stays
 * under the fingers), moved by [fingersPan], zoom kept within 1..[MAX_REDACT_ZOOM] and the page kept covering the view.
 */
internal fun zoomAbout(
    centroid: Offset, factor: Float, fingersPan: Offset, centre: Offset, pan: Offset, zoom: Float, width: Float, height: Float
): Pair<Float, Offset> {
    val newZoom = (zoom * factor).coerceIn(1f, MAX_REDACT_ZOOM)
    val under = toPageContent(centroid, centre, pan, zoom)
    val moved = centroid - centre - (under - centre) * newZoom + fingersPan
    val maxX = width * (newZoom - 1f) / 2f
    val maxY = height * (newZoom - 1f) / 2f
    return newZoom to Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
}

internal const val MAX_REDACT_ZOOM = 5f
