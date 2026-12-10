package com.example.scanpro.feature.tools.edit

import com.example.scanpro.feature.tools.pages.actions
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfFillScanTools.FieldKind
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.designsystem.scenes.LoadingKind

/** The colour typed text and ticks are shown in: black, as the saved PDF draws them (many forms ask for black ink). */
private val FILL_INK = Color.Black

/** How far in a page can be zoomed. */
private const val FILL_MAX_ZOOM = 4f

/**
 * The area of a tick placed by hand at ([x], [y]) (normalised to the page): a square of 1.2 times the free-text size in
 * points on a page of [pageWidthPt] by [pageHeightPt], centred on the tap and kept on the page, as left, top, right, bottom.
 */
internal fun tickAt(x: Float, y: Float, pageWidthPt: Float, pageHeightPt: Float): List<Float> {
    val side = PdfFillScanTools.FREE_TEXT_PT * 1.2f
    val hw = (side / 2f / pageWidthPt).coerceAtMost(0.5f)
    val hh = (side / 2f / pageHeightPt).coerceAtMost(0.5f)
    // Moved, not cut, at an edge, so the tick keeps its square shape.
    val cx = x.coerceIn(hw, 1f - hw)
    val cy = y.coerceIn(hh, 1f - hh)
    return listOf(cx - hw, cy - hh, cx + hw, cy + hh)
}

/**
 * Fill scanned forms (N8): the page with the places to write found on it outlined. Tap a line or a box to type there
 * (the text is sized to fit it), tap a tick box to tick or untick it, or tap anywhere else to add text there (or, in Tick mode, a tick). Pinch to
 * zoom in on small boxes. Text is typed in a bar under the page. Everything lives in [viewModel]; Save hands the entries back. Signing is left to Sign PDF,
 * which the result offers next. Page pictures come from [images] (tests) or the PDF renderer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FillScanEditor(
    viewModel: FillScanViewModel,
    onDismiss: () -> Unit,
    onConfirm: (Uri, List<FillEntry>) -> Unit,
    images: AnnotatePageImages? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uri = state.uri ?: return
    val context = LocalContext.current
    val pageImages: AnnotatePageImages? = images ?: run {
        val session by produceState<PdfPreviewSession?>(null, uri) {
            val ready = withContext(Dispatchers.IO) { runCatching { PdfPreviewSession.open(context, uri) }.getOrNull() }
            value = ready
            awaitDispose { ready?.close() }
        }
        session?.let { open -> remember(open) { AnnotatePageImages { page, width -> withContext(Dispatchers.IO) { open.render(page, width) } } } }
    }
    val page = state.page
    val rendered by produceState<Pair<Int, Bitmap?>?>(null, pageImages, page) {
        value = pageImages?.let { page to runCatching { it.render(page, PdfFillScanTools.DETECT_WIDTH) }.getOrNull() }
    }
    val bitmap = rendered?.takeIf { it.first == page }?.second
    LaunchedEffect(bitmap, page) { bitmap?.let { viewModel.detect(page, it) } }

    var askDiscard by rememberSaveable { mutableStateOf(false) }
    // The area of a new entry while its text is typed, or the index of the entry being changed.
    var draftArea by rememberSaveable { mutableStateOf<List<Float>?>(null) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var text by rememberSaveable { mutableStateOf("") }
    // Tick mode: a tap where no place was found puts a tick there (a faint or hand-drawn box the detector missed).
    var tickMode by rememberSaveable { mutableStateOf(false) }
    val close: () -> Unit = { if (state.entries.isNotEmpty()) askDiscard = true else onDismiss() }
    val fields = state.fields[page]
    val pageSize = state.pageSizes.getOrNull(page)

    // Reads the view model's current state, not this composition's: the page's gesture handler outlives it.
    fun tap(x: Float, y: Float) {
        val current = viewModel.state.value
        val shown = current.page
        val size = current.pageSizes.getOrNull(shown) ?: return
        val hit = viewModel.entryAt(x, y)
        if (hit >= 0) {
            val entry = current.entries[hit]
            if (entry.tick) viewModel.remove(hit) else { draftArea = null; editing = hit; text = entry.text }
            return
        }
        editing = -1
        val list = current.fields[shown].orEmpty()
        val f = list.getOrNull(PdfFillScanTools.fieldAt(list, x, y))
        when {
            f?.kind == FieldKind.CHECKBOX -> viewModel.add(FillEntry(shown, f.left, f.top, f.right, f.bottom, tick = true))
            f != null -> { draftArea = listOf(f.left, f.top, f.right, f.bottom); text = "" }
            tickMode -> {
                val a = tickAt(x, y, size.first, size.second)
                draftArea = null
                viewModel.add(FillEntry(shown, a[0], a[1], a[2], a[3], tick = true))
            }
            else -> {
                val h = PdfFillScanTools.FREE_TEXT_PT * 1.5f / size.second
                draftArea = listOf(x, (y - h * 0.7f).coerceAtLeast(0f), (x + 0.5f).coerceAtMost(0.98f).coerceAtLeast(x + 0.05f), (y + h * 0.3f).coerceAtMost(1f))
                text = ""
            }
        }
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.tools_card_fill_scan), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } },
                        actions = {
                            ToolDemoHelpButton("fill_scan")
                            // Undo changes the list, so the number of the entry being edited no longer names it.
                            IconButton(onClick = { editing = -1; viewModel.undo() }, enabled = state.undo.isNotEmpty()) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
                            }
                        }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                        Column(Modifier.navigationBarsPadding()) {
                            if (state.pageCount > 1) {
                                Row(
                                    Modifier.fillMaxWidth().requiredHeight(48.dp).padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    // No page turning while text is being typed: it would be written on the page
                                    // turned to, not the one it was started on.
                                    val idle = draftArea == null && editing < 0
                                    IconButton(onClick = { viewModel.setPage(page - 1) }, enabled = idle && page > 0) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.tools_redact_box_previous))
                                    }
                                    Text(stringResource(R.string.viewer_page_of, page + 1, state.pageCount), style = MaterialTheme.typography.labelLarge)
                                    IconButton(onClick = { viewModel.setPage(page + 1) }, enabled = idle && page < state.pageCount - 1) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.tools_redact_box_next))
                                    }
                                }
                            }
                            if (draftArea != null || editing >= 0) {
                                // Typing happens here, under the page, so the place being filled stays in view.
                                val finish = {
                                    val area = draftArea
                                    if (editing >= 0) viewModel.setText(editing, text.trim())
                                    else if (area != null && text.isNotBlank()) viewModel.add(FillEntry(page, area[0], area[1], area[2], area[3], text.trim()))
                                    draftArea = null; editing = -1
                                }
                                Row(
                                    Modifier.fillMaxWidth().requiredHeight(72.dp).padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = text,
                                        onValueChange = { text = it.replace('\n', ' ').take(500) },
                                        placeholder = { Text(stringResource(R.string.fill_scan_text_placeholder), maxLines = 1) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { finish() }),
                                        modifier = Modifier.weight(1f).requiredHeight(60.dp).testTag("fill_scan_field")
                                    )
                                    if (editing >= 0) {
                                        IconButton(onClick = { viewModel.remove(editing); editing = -1 }, modifier = Modifier.requiredSize(48.dp)) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.fill_scan_delete))
                                        }
                                    }
                                    IconButton(onClick = { draftArea = null; editing = -1 }, modifier = Modifier.requiredSize(48.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_cancel))
                                    }
                                    IconButton(onClick = finish, modifier = Modifier.requiredSize(48.dp).testTag("fill_scan_done")) {
                                        Icon(Icons.Default.Check, contentDescription = stringResource(R.string.common_done))
                                    }
                                }
                            } else {
                                // What a tap on an empty spot adds: text, or a tick for a box that was not found.
                                Box(Modifier.fillMaxWidth().requiredHeight(48.dp), contentAlignment = Alignment.Center) {
                                    SingleChoiceSegmentedButtonRow(Modifier.wrapContentWidth().requiredHeight(48.dp).testTag("fill_scan_mode")) {
                                        listOf(R.string.fill_scan_mode_text, R.string.fill_scan_mode_tick).forEachIndexed { index, label ->
                                            SegmentedButton(
                                                selected = tickMode == (index == 1),
                                                onClick = { tickMode = index == 1 },
                                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                                modifier = Modifier.requiredHeight(48.dp).testTag(if (index == 1) "fill_scan_mode_tick" else "fill_scan_mode_text"),
                                                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                            )
                                        }
                                    }
                                }
                                Text(
                                    stringResource(R.string.fill_scan_sign_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                                )
                            }
                            Button(
                                onClick = { onConfirm(uri, state.entries) },
                                enabled = state.entries.isNotEmpty() && draftArea == null && editing < 0,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 52.dp).testTag("fill_scan_save")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.fill_scan_save, state.entries.size), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    Text(
                        when {
                            fields == null -> stringResource(R.string.fill_scan_finding)
                            fields.isEmpty() -> stringResource(R.string.fill_scan_none_found)
                            else -> pluralStringResource(R.plurals.fill_scan_found, fields.size, fields.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("fill_scan_status")
                    )
                    Box(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            state.failed -> Text(stringResource(R.string.fill_scan_err_preview), style = MaterialTheme.typography.bodyMedium)
                            pageSize == null -> ScanProLoading(loading = true, kind = LoadingKind.Page)
                            else -> FillScanPage(bitmap, pageSize, page, fields.orEmpty(), state.entries, onTap = ::tap)
                        }
                    }
                }
            }
        }
        if (askDiscard) {
            AlertDialog(
                onDismissRequest = { askDiscard = false },
                title = { Text(stringResource(R.string.fill_scan_discard_title)) },
                text = { Text(stringResource(R.string.fill_scan_discard_body)) },
                confirmButton = { TextButton(onClick = { askDiscard = false; onDismiss() }) { Text(stringResource(R.string.annotate_discard)) } },
                dismissButton = { TextButton(onClick = { askDiscard = false }) { Text(stringResource(R.string.annotate_keep_editing)) } }
            )
        }
    }
}

/** The page with its places to write and what has been written, taking taps, pinches and (when zoomed) drags. */
@Composable
private fun FillScanPage(
    bitmap: Bitmap?,
    pageSize: Pair<Float, Float>,
    page: Int,
    fields: List<PdfFillScanTools.FormField>,
    entries: List<FillEntry>,
    onTap: (Float, Float) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val areaW = with(density) { maxWidth.toPx() }
        val areaH = with(density) { maxHeight.toPx() }
        val aspect = (pageSize.first / pageSize.second).takeIf { it.isFinite() && it > 0f } ?: 0.707f
        val fitW = minOf(areaW, areaH * aspect)
        val fitH = fitW / aspect
        var zoom by remember(page) { mutableFloatStateOf(1f) }
        var pan by remember(page) { mutableStateOf(Offset.Zero) }
        // The tap handler sees the latest state, though the gesture detector is not restarted for it.
        val currentTap by rememberUpdatedState(onTap)
        val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF; color = android.graphics.Color.BLACK } }

        fun origin() = Offset((areaW - fitW * zoom) / 2f + pan.x, (areaH - fitH * zoom) / 2f + pan.y)

        Canvas(
            Modifier
                .fillMaxSize()
                .testTag("fill_scan_page")
                .pointerInput(page, fitW, fitH) {
                    detectTapGestures { p ->
                        val o = origin()
                        val x = (p.x - o.x) / (fitW * zoom)
                        val y = (p.y - o.y) / (fitH * zoom)
                        if (x in 0f..1f && y in 0f..1f) currentTap(x, y)
                    }
                }
                .pointerInput(page, fitW, fitH) {
                    detectTransformGestures { _, panBy, zoomBy, _ ->
                        zoom = (zoom * zoomBy).coerceIn(1f, FILL_MAX_ZOOM)
                        val maxX = (fitW * zoom - fitW).coerceAtLeast(0f) / 2f
                        val maxY = (fitH * zoom - fitH).coerceAtLeast(0f) / 2f
                        pan = Offset((pan.x + panBy.x).coerceIn(-maxX, maxX), (pan.y + panBy.y).coerceIn(-maxY, maxY))
                    }
                }
        ) {
            val o = origin()
            val w = fitW * zoom
            val h = fitH * zoom
            drawRect(Color.White, o, Size(w, h))
            if (bitmap != null) drawImage(bitmap.asImageBitmap(), dstOffset = IntOffset(o.x.toInt(), o.y.toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
            drawRect(Color(0x33000000), o, Size(w, h), style = Stroke(1f))
            val highlight = Color(0xFF1E88E5)
            for (f in fields) {
                val tl = Offset(o.x + f.left * w, o.y + f.top * h)
                val sz = Size((f.right - f.left) * w, (f.bottom - f.top) * h)
                drawRect(highlight.copy(alpha = 0.12f), tl, sz)
                if (f.kind == FieldKind.LINE) drawLine(highlight.copy(alpha = 0.8f), Offset(tl.x, tl.y + sz.height), Offset(tl.x + sz.width, tl.y + sz.height), 2.dp.toPx())
                else drawRect(highlight.copy(alpha = 0.7f), tl, sz, style = Stroke(1.5.dp.toPx()))
            }
            val ptToPx = w / pageSize.first
            for (e in entries) {
                if (e.page != page) continue
                val l = o.x + e.left * w
                val t = o.y + e.top * h
                val r = o.x + e.right * w
                val b = o.y + e.bottom * h
                if (e.tick) {
                    val tick = Path().apply {
                        moveTo(l + (r - l) * 0.2f, t + (b - t) * 0.55f)
                        lineTo(l + (r - l) * 0.42f, t + (b - t) * 0.78f)
                        lineTo(l + (r - l) * 0.82f, t + (b - t) * 0.22f)
                    }
                    drawPath(tick, FILL_INK, style = Stroke(((r - l) * 0.12f).coerceAtLeast(2f), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    continue
                }
                val at = PdfFillScanTools.placement(e, pageSize.first, pageSize.second) { s -> paint.textSize = 100f; paint.measureText(s) / 100f }
                paint.textSize = at.size * ptToPx
                drawContext.canvas.nativeCanvas.drawText(e.text, o.x + at.x * w, o.y + at.baseline * h, paint)
            }
        }
    }
}
