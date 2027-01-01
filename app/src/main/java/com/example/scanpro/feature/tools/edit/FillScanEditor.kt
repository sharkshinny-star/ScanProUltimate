package com.example.scanpro.feature.tools.edit

import com.example.scanpro.core.designsystem.barTonalElevation
import com.example.scanpro.feature.tools.kept.fillPayload
import com.example.scanpro.feature.tools.kept.WorkDraft
import com.example.scanpro.feature.tools.kept.KeepWork
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.designsystem.centredWidth
import com.example.scanpro.core.designsystem.bottomBarPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.collectAsState
import com.example.scanpro.imaging.PdfFillScanTools.Mark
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.ui.PageThumbStrip
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfFillScanTools.FieldKind
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.core.designsystem.MainButton
import com.example.scanpro.core.text.takeWhole

/** The colour typed text and ticks are shown in: black, as the saved PDF draws them (many forms ask for black ink). */
private val FILL_INK = Color.Black

/** How far in a page can be zoomed. */
private const val FILL_MAX_ZOOM = 4f

/** W8-E: what a tap on an empty spot of the page adds. [TEXT] and [TICK] are the original Text | Tick choice. */
internal enum class Placing { TEXT, TICK, CROSS, DOT, DATE, INITIALS }

/** How much one tap of Bigger or Smaller scales a stamp. */
private const val STAMP_STEP = 1.25f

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
        val session by rememberPdfPreviewSession(uri)
        session?.let { open -> remember(open) { AnnotatePageImages { page, width -> withContext(Dispatchers.IO) { open.render(page, width) } } } }
    }
    val page = state.page
    val rendered by produceState<Pair<Int, Bitmap?>?>(null, pageImages, page) {
        value = pageImages?.let { page to runCatching { it.render(page, PdfFillScanTools.DETECT_WIDTH) }.getOrNull() }
    }
    val bitmap = rendered?.takeIf { it.first == page }?.second
    LaunchedEffect(bitmap, page) { bitmap?.let { viewModel.detect(page, it) } }

    // The area of a new entry while its text is typed, or the index of the entry being changed.
    var draftArea by rememberSaveable { mutableStateOf<List<Float>?>(null) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var text by rememberSaveable { mutableStateOf("") }
    // What a tap where no place was found puts there: text, a tick (a faint or hand-drawn box the detector missed), or
    // one of the stamps (W8-E: cross, dot, today's date, initials).
    var placing by rememberSaveable { mutableStateOf(Placing.TEXT) }
    // The stamp that can be dragged, made bigger or smaller, or deleted: kept by the view model, which keeps it pointing
    // at the same stamp when an entry before it is removed (round 5, m5).
    val selected = state.selected
    var askInitials by rememberSaveable { mutableStateOf(false) }
    val initials by viewModel.initials.collectAsState()
    // Puts what is being typed on the page: Done under the page, a tap elsewhere on the page, and Save (which never leaves
    // half-typed words behind). Words left as they were add no Undo step.
    val finish: () -> Unit = {
        val area = draftArea
        if (editing >= 0) {
            if (viewModel.state.value.entries.getOrNull(editing)?.text != text.trim()) viewModel.setText(editing, text.trim())
        } else if (area != null && text.isNotBlank()) viewModel.add(FillEntry(page, area[0], area[1], area[2], area[3], text.trim()))
        draftArea = null; editing = -1
    }
    val save = { finish(); onConfirm(uri, viewModel.state.value.entries) }
    val typing = (draftArea != null && text.isNotBlank()) || (editing >= 0 && text.trim() != state.entries.getOrNull(editing)?.text)
    val guard = rememberLeaveGuard(
        { state.entries.isNotEmpty() || typing }, onDismiss, onSave = save,
        changedPages = { (state.entries.map { it.page } + listOfNotNull(page.takeIf { typing })).toSet().size }
    )
    // Back and Close leave the entry being typed first (its words stay on the page, as with Done), then let go of a
    // selected stamp, then leave the editor.
    val close: () -> Unit = {
        when {
            typing -> finish()
            draftArea != null || editing >= 0 -> { draftArea = null; editing = -1 }
            state.entries.getOrNull(selected)?.isStamp == true -> viewModel.select(-1)
            else -> guard.close()
        }
    }
    // What is being typed is kept too, as Save would put it on the page.
    KeepWork(state.entries, text, draftArea, editing) {
        val area = draftArea
        val words = text.trim()
        val written = when {
            !typing -> state.entries
            editing >= 0 -> state.entries.mapIndexed { i, e -> if (i == editing) e.copy(text = words) else e }
            area != null -> state.entries + FillEntry(page, area[0], area[1], area[2], area[3], words)
            else -> state.entries
        }
        if (written.isEmpty()) null else WorkDraft({ written.map { it.page }.toSet().size }) { fillPayload(written) }
    }
    val fields = state.fields[page]
    val pageSize = state.pageSizes.getOrNull(page)

    // Reads the view model's current state, not this composition's: the page's gesture handler outlives it.
    fun tap(x: Float, y: Float) {
        // Words still being typed stay on the page, as with Done and Back; first, as this can change the entries' indices.
        if (draftArea != null || editing >= 0) finish()
        val current = viewModel.state.value
        val shown = current.page
        val size = current.pageSizes.getOrNull(shown) ?: return
        val hit = viewModel.entryAt(x, y)
        if (hit >= 0) {
            val entry = current.entries[hit]
            when {
                entry.isStamp -> { draftArea = null; editing = -1; viewModel.select(hit) }
                entry.tick -> viewModel.remove(hit)
                else -> { draftArea = null; editing = hit; text = entry.text }
            }
            return
        }
        editing = -1
        val list = current.fields[shown].orEmpty()
        val f = list.getOrNull(PdfFillScanTools.fieldAt(list, x, y))
        // A stamp is placed at the tap, then picked so it can be nudged; a cross or dot on a tick box found on the form
        // fills that box.
        fun place(mark: Mark, area: List<Float>, text: String = "") {
            draftArea = null
            viewModel.addAndSelect(FillEntry(shown, area[0], area[1], area[2], area[3], text, tick = mark == Mark.TICK, mark = mark))
        }
        when {
            placing == Placing.CROSS || placing == Placing.DOT -> {
                val mark = if (placing == Placing.CROSS) Mark.CROSS else Mark.DOT
                val base = PdfFillScanTools.shapeStampArea(x, y, size.first, size.second)
                val box = f?.takeIf { it.kind == FieldKind.CHECKBOX }?.let { listOf(it.left, it.top, it.right, it.bottom) }
                place(mark, box ?: f?.let { PdfFillScanTools.fitToField(base, it, size.first, size.second) } ?: base)
            }
            placing == Placing.DATE -> {
                val date = PdfFillScanTools.dateText(System.currentTimeMillis(), android.text.format.DateFormat.getDateFormat(context))
                val area = PdfFillScanTools.textStampArea(x, y, date, size.first, size.second)
                place(Mark.DATE, f?.let { PdfFillScanTools.fitToField(area, it, size.first, size.second) } ?: area, date)
            }
            placing == Placing.INITIALS -> {
                val letters = viewModel.initials.value
                if (letters.isBlank()) askInitials = true
                else {
                    val area = PdfFillScanTools.textStampArea(x, y, letters, size.first, size.second)
                    place(Mark.INITIALS, f?.let { PdfFillScanTools.fitToField(area, it, size.first, size.second) } ?: area, letters)
                }
            }
            f?.kind == FieldKind.CHECKBOX -> viewModel.add(FillEntry(shown, f.left, f.top, f.right, f.bottom, tick = true))
            f != null -> { draftArea = listOf(f.left, f.top, f.right, f.bottom); text = "" }
            placing == Placing.TICK -> {
                val a = tickAt(x, y, size.first, size.second)
                place(Mark.TICK, f?.let { PdfFillScanTools.fitToField(a, it, size.first, size.second) } ?: a)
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
                    // The same top bar as Edit PDF's modes, with the page shown at its end. No page turning while text is
                    // being typed, as for the strip below.
                    EditToolBar(
                        stringResource(R.string.tools_card_fill_scan),
                        EditLead(
                            onBack = close, page = page, pageCount = state.pageCount, closes = true,
                            onPage = if (draftArea == null && editing < 0) ({ viewModel.select(-1); viewModel.setPage(it) }) else null,
                            beside = { ToolDemoHelpButton("fill_scan") }
                        ),
                        canUndo = state.undo.isNotEmpty(), canRedo = state.redo.isNotEmpty(),
                        // Undo changes the list, so the number of the entry being edited no longer names it.
                        onUndo = { editing = -1; viewModel.undo() }, onRedo = { editing = -1; viewModel.redo() }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                        Column(Modifier.bottomBarPadding()) {
                            if (state.pageCount > 1) {
                                // No page turning while text is being typed: it would be written on the page
                                // turned to, not the one it was started on.
                                val idle = draftArea == null && editing < 0
                                PageThumbStrip(
                                    pageCount = state.pageCount,
                                    currentPage = page,
                                    onJump = { viewModel.select(-1); viewModel.setPage(it) },
                                    cacheKey = pageImages,
                                    thumbnail = { pageImages?.render(it, 96) },
                                    marked = state.entries.mapTo(HashSet()) { it.page },
                                    enabled = idle,
                                    floating = false,
                                    modifier = Modifier.fillMaxWidth().testTag("fill_strip")
                                )
                            }
                            if (draftArea != null || editing >= 0) {
                                // Typing happens here, under the page, so the place being filled stays in view.
                                // The row grows with a large text size, up to a bound, so the typed line is not cut off.
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 132.dp).padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = text,
                                        onValueChange = { text = it.replace('\n', ' ').takeWhole(500) },
                                        placeholder = { Text(stringResource(R.string.fill_scan_text_placeholder), maxLines = 1) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { finish() }),
                                        modifier = Modifier.weight(1f).heightIn(min = 60.dp, max = 120.dp).testTag("fill_scan_field")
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
                                // What a tap on an empty spot adds: text, a tick for a box that was not found, or a stamp.
                                // One row that scrolls sideways, so it stays one bounded line at a large font.
                                Row(
                                    Modifier.fillMaxWidth().requiredHeight(80.dp).coachTarget("fill-kinds").horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp).testTag("fill_scan_mode"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val modes = listOf(
                                        Triple(Placing.TEXT, R.string.fill_scan_mode_text, Icons.Default.TextFields),
                                        Triple(Placing.TICK, R.string.fill_scan_mode_tick, Icons.Default.Check),
                                        Triple(Placing.CROSS, R.string.r5_stamp_cross, Icons.Default.Close),
                                        Triple(Placing.DOT, R.string.r5_stamp_dot, Icons.Default.FiberManualRecord),
                                        Triple(Placing.DATE, R.string.r5_stamp_date, Icons.Default.CalendarToday),
                                        Triple(Placing.INITIALS, R.string.r5_stamp_initials, Icons.Default.Badge)
                                    )
                                    for ((kind, label, icon) in modes) {
                                        FillModeCard(
                                            label = stringResource(label), icon = icon, active = placing == kind,
                                            tag = if (kind == Placing.TEXT || kind == Placing.TICK) "fill_scan_mode_${kind.name.lowercase()}" else "fill_scan_stamp_${kind.name.lowercase()}",
                                            onClick = {
                                                when {
                                                    // The initials are asked for once; a second tap on the card changes them.
                                                    kind == Placing.INITIALS && (initials.isBlank() || placing == kind) -> askInitials = true
                                                    else -> placing = kind
                                                }
                                            }
                                        )
                                    }
                                }
                                val stamp = state.entries.getOrNull(selected)?.takeIf { it.isStamp && it.page == page }
                                if (stamp == null) {
                                    Text(
                                        stringResource(R.string.fill_scan_sign_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                                    )
                                } else {
                                    // The picked stamp: drag it on the page to move it; these change its size or take it off.
                                    Row(
                                        Modifier.fillMaxWidth().requiredHeight(48.dp).padding(horizontal = 8.dp).testTag("fill_scan_stamp_controls"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            stringResource(R.string.r5_stamp_drag_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(start = 8.dp)
                                        )
                                        IconButton(onClick = { viewModel.resize(selected, 1f / STAMP_STEP) }, modifier = Modifier.requiredSize(48.dp).testTag("fill_scan_stamp_smaller")) {
                                            Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.r5_stamp_smaller))
                                        }
                                        IconButton(onClick = { viewModel.resize(selected, STAMP_STEP) }, modifier = Modifier.requiredSize(48.dp).testTag("fill_scan_stamp_bigger")) {
                                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.r5_stamp_bigger))
                                        }
                                        IconButton(onClick = { viewModel.remove(selected) }, modifier = Modifier.requiredSize(48.dp).testTag("fill_scan_stamp_delete")) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.fill_scan_delete))
                                        }
                                        IconButton(onClick = { viewModel.select(-1) }, modifier = Modifier.requiredSize(48.dp).testTag("fill_scan_stamp_done")) {
                                            Icon(Icons.Default.Check, contentDescription = stringResource(R.string.common_done))
                                        }
                                    }
                                }
                            }
                            MainButton(
                                onClick = save,
                                enabled = state.entries.isNotEmpty() && draftArea == null && editing < 0,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth().testTag("fill_scan_save")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.fill_scan_save, state.entries.size))
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    ToolTour("fill_scan", ready = bitmap != null && fields != null && state.entries.isEmpty() && draftArea == null)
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
                            pageSize == null -> PageOutlineArea()
                            else -> FillScanPage(
                                bitmap, pageSize, page, fields.orEmpty(), state.entries, onTap = ::tap,
                                selectedBox = state.entries.getOrNull(selected)?.takeIf { it.isStamp && it.page == page }?.let { listOf(it.left, it.top, it.right, it.bottom) },
                                onDragStart = { viewModel.beginMove() },
                                onDragBy = { dx, dy -> viewModel.moveBy(viewModel.state.value.selected, dx, dy) },
                                onPinchBy = { factor -> viewModel.resizeLive(viewModel.state.value.selected, factor) }
                            )
                        }
                    }
                }
            }
        }
        if (askInitials) {
            var letters by rememberSaveable { mutableStateOf(initials) }
            AlertDialog(
                onDismissRequest = { askInitials = false },
                title = { Text(stringResource(R.string.r5_stamp_initials_title)) },
                text = { StampInitialsFields(letters) { letters = it } },
                confirmButton = {
                    TextButton(
                        onClick = { viewModel.setInitials(letters); askInitials = false; if (letters.isNotBlank()) placing = Placing.INITIALS },
                        enabled = letters.isNotBlank(),
                        modifier = Modifier.testTag("fill_scan_initials_ok")
                    ) { Text(stringResource(R.string.common_done)) }
                },
                dismissButton = { TextButton(onClick = { askInitials = false }) { Text(stringResource(R.string.common_cancel)) } }
            )
        }
        LeaveQuestion(guard)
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
    onTap: (Float, Float) -> Unit,
    /** The picked stamp's area (left, top, right, bottom, normalised); a drag that starts on it moves it. */
    selectedBox: List<Float>? = null,
    onDragStart: () -> Unit = {},
    onDragBy: (Float, Float) -> Unit = { _, _ -> },
    /** Two fingers on the picked stamp: this step's zoom factor (E15); [onDragStart] is called once first, for one undo step. */
    onPinchBy: (Float) -> Unit = {}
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
        val currentBox by rememberUpdatedState(selectedBox)
        val currentDragStart by rememberUpdatedState(onDragStart)
        val currentDragBy by rememberUpdatedState(onDragBy)
        val currentPinchBy by rememberUpdatedState(onPinchBy)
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
                // Last, so it sees touches first: a drag that starts on the picked stamp moves the stamp; any other
                // touch is left alone for the page (tap, pinch, pan).
                .pointerInput(page, fitW, fitH) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val box = currentBox ?: return@awaitEachGesture
                        val reach = 0.012f
                        fun onBox(p: Offset): Boolean {
                            val o = origin()
                            val x = (p.x - o.x) / (fitW * zoom)
                            val y = (p.y - o.y) / (fitH * zoom)
                            return x in (box[0] - reach)..(box[2] + reach) && y in (box[1] - reach)..(box[3] + reach)
                        }
                        val dragOk = onBox(down.position)
                        var travelled = Offset.Zero
                        var dragging = false
                        var pinching = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                // A pinch that starts on the picked stamp resizes it; any other pinch is the page's.
                                if (!pinching) {
                                    if (!onBox(event.calculateCentroid(useCurrent = false))) return@awaitEachGesture
                                    pinching = true
                                    if (!dragging) currentDragStart()
                                }
                                val z = event.calculateZoom()
                                if (z.isFinite() && z > 0f && z != 1f) currentPinchBy(z)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (!pinching && dragOk) {
                                val change = pressed.first()
                                travelled += change.positionChange()
                                if (!dragging && travelled.getDistance() > viewConfiguration.touchSlop) { dragging = true; currentDragStart() }
                                if (dragging) {
                                    val d = change.positionChange()
                                    change.consume()
                                    currentDragBy(d.x / (fitW * zoom), d.y / (fitH * zoom))
                                }
                            }
                        }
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
                if (e.mark == Mark.CROSS) {
                    val stroke = Stroke(((r - l) * 0.12f).coerceAtLeast(2f), cap = StrokeCap.Round)
                    drawLine(FILL_INK, Offset(l + (r - l) * 0.24f, t + (b - t) * 0.24f), Offset(l + (r - l) * 0.76f, t + (b - t) * 0.76f), stroke.width, StrokeCap.Round)
                    drawLine(FILL_INK, Offset(l + (r - l) * 0.76f, t + (b - t) * 0.24f), Offset(l + (r - l) * 0.24f, t + (b - t) * 0.76f), stroke.width, StrokeCap.Round)
                } else if (e.mark == Mark.DOT) {
                    drawCircle(FILL_INK, radius = minOf(r - l, b - t) * 0.3f, center = Offset((l + r) / 2f, (t + b) / 2f))
                } else if (e.tick) {
                    val tick = Path().apply {
                        moveTo(l + (r - l) * 0.2f, t + (b - t) * 0.55f)
                        lineTo(l + (r - l) * 0.42f, t + (b - t) * 0.78f)
                        lineTo(l + (r - l) * 0.82f, t + (b - t) * 0.22f)
                    }
                    drawPath(tick, FILL_INK, style = Stroke(((r - l) * 0.12f).coerceAtLeast(2f), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                if (e.isShape) {
                    if (selectedBox != null && selectedBox[0] == e.left && selectedBox[1] == e.top) drawSelection(l, t, r, b)
                    continue
                }
                val at = PdfFillScanTools.placement(e, pageSize.first, pageSize.second) { s -> paint.textSize = 100f; paint.measureText(s) / 100f }
                paint.textSize = at.size * ptToPx
                drawContext.canvas.nativeCanvas.drawText(e.text, o.x + at.x * w, o.y + at.baseline * h, paint)
                if (selectedBox != null && selectedBox[0] == e.left && selectedBox[1] == e.top) drawSelection(l, t, r, b)
            }
        }
    }
}

/** The outline round the picked stamp: a dashed box a little outside it. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSelection(l: Float, t: Float, r: Float, b: Float) {
    val pad = 3.dp.toPx()
    drawRect(
        Color(0xFF1E88E5), Offset(l - pad, t - pad), Size(r - l + 2 * pad, b - t + 2 * pad),
        style = Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
    )
}

/** W8-E: the question under the initials stamp: what to write (up to six letters) and where it is kept. */
@Composable
internal fun StampInitialsFields(value: String, modifier: Modifier = Modifier, onValueChange: (String) -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.r5_stamp_initials_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(it.replace('\n', ' ').takeWhole(6)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("fill_scan_initials_field")
        )
    }
}

/** One way a tap places something (E15): a big icon-and-label card, filled in the primary colour when it is the active one. */
@Composable
private fun FillModeCard(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean, tag: String, onClick: () -> Unit) {
    val container = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val content = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = container,
        contentColor = content,
        modifier = Modifier.requiredSize(width = 92.dp, height = 72.dp).testTag(tag).semantics { selected = active }
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
