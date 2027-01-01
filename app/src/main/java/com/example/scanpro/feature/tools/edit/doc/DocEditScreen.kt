package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.runtime.mutableStateMapOf
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import kotlinx.coroutines.launch
import com.example.scanpro.core.ui.PreviewedBackHandler
import androidx.compose.runtime.rememberCoroutineScope
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.feature.tools.rememberTourDue
import com.example.scanpro.R
import com.example.scanpro.core.ui.UndoStack
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.edit.EditHostBar
import com.example.scanpro.feature.tools.edit.EditLead
import com.example.scanpro.feature.tools.edit.EditorUndo
import com.example.scanpro.feature.tools.edit.rememberKeyboardOpen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.ui.copyText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TableOp
import com.example.scanpro.imaging.doc.allows
import com.example.scanpro.imaging.doc.textBlock
import com.example.scanpro.core.ui.SignaturePadDialog
import com.example.scanpro.feature.tools.edit.SignDateFormat
import com.example.scanpro.feature.tools.sign.SignStamps
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.runtime.collectAsState
import java.io.File
import kotlin.math.roundToInt

internal const val DOC_SCREEN_TAG = "doc_edit_screen"
internal const val DOC_LIST_TAG = "doc_edit_pages"
internal const val DOC_OPEN_FIND_TAG = "doc_open_find"
internal const val DOC_OPEN_INSERT_TAG = "doc_open_insert"
internal const val DOC_SELECT_ALL_TAG = "doc_select_all"
internal const val DOC_LARGER_TAG = "doc_type_larger"

/** What was found, and in which text for which words: never used for any other. */
private class Found(val model: DocModel, val query: String, val matchCase: Boolean, val matches: List<DocMatch>)

/** How long the page takes to grow when typing starts in small print, and back. */
private const val TYPE_ZOOM_MILLIS = 180

/** How high letters are shown at least while they are typed in, where the column then still fits the screen. */
private val READABLE = 16.dp

/** The room kept beside a column that fills the screen, in points. */
private const val COLUMN_GAP = 8f

/** The left and right edge of what has to fit the screen while [block] is typed in: its column, or its own cell. */
internal fun typingColumn(block: com.example.scanpro.imaging.doc.TextBlock): Pair<Float, Float> {
    val r = if (block.kind == BlockKind.CELL) block.region else block.band ?: block.region
    return minOf(r.left, block.region.left) to maxOf(r.right, block.region.right)
}

/**
 * How much the page is zoomed while [block] is typed in (F1034): until its letters are [readable] pixels high, but never so far that
 * its lines run off the screen, so the page does not jump sideways at each line's end. 1 for print that is large enough.
 */
internal fun typingZoom(block: com.example.scanpro.imaging.doc.TextBlock, pageWidth: Float, width: Float, readable: Float): Float {
    val style = block.paragraphs.flatMap { it.runs }.let { runs -> (runs.firstOrNull { it.text.isNotBlank() } ?: runs.firstOrNull())?.style } ?: return 1f
    val scale = width / pageWidth
    val (left, right) = typingColumn(block)
    return minOf(readable / (style.size * scale), width / ((right - left + 2 * COLUMN_GAP) * scale)).coerceIn(1f, DOC_MAX_ZOOM)
}

/** Where replacement pictures go when the editor has no session folder, under the cache folder. */
internal const val DOC_PICTURES_PATH = "pdfedit_doc/pictures"

/** The pinch range: fit width (1x) to three times that. */
internal const val DOC_MAX_ZOOM = 3f

/**
 * The Word-like Edit text screen (R3, plan §3): the Edit PDF bars (Back, the title, Undo, Redo, the page and Save, then the modes,
 * which slide away while typing), under them the pages one after another at full width on a grey desk, pinch zoom 1x to 3x, no
 * pills over the page. A tap puts the cursor in the block it touched, a long press selects a word (and offers
 * "Move or resize line…" and Delete), a tap on blank space in a column starts a new block, a tap elsewhere or Back lets
 * go. What is typed is in the model at once; Undo and Redo step through model snapshots. The screen takes the whole
 * window and keeps clear of the status bar, the navigation bar and the keyboard itself, each once: the top bar for the
 * first, the column's bottom padding for the other two, so the format bar sits right on the keyboard.
 */
@Composable
internal fun DocEditScreen(
    uri: Uri,
    vm: DocEditViewModel,
    host: EditHost,
    /** "Move or resize line…" in a block's long-press menu: the old line editor. Retire after device check R355–R358. */
    onMoveLine: () -> Unit,
    /** A tap on a page in Review and save goes back to it: the page and a counter, so the same page works twice. */
    pageJump: Pair<Int, Int>? = null,
    /** The page shown first, from 0: the one the mode before showed. */
    startPage: Int = 0,
    source: DocPageSource? = null,
    /** Where the Undo steps are kept for a restart (null: not kept). */
    stateFile: File? = null,
    /** Where a picture chosen to replace one in the PDF is copied to: the session's own folder (null: under the cache). */
    pictureDir: File? = null,
    /** Small print is shown larger while it is typed in (F1034), and the switch for it; off where the screen is not told. */
    larger: Boolean = false,
    onLarger: ((Boolean) -> Unit)? = null,
    /** True while the changes so far are written into a working copy, which then takes their place. */
    writing: Boolean = false,
    /** Reads the document's model; replaceable in tests. */
    extract: suspend () -> DocModel = { throw IllegalStateException() }
) {
    val context = LocalContext.current
    remember(uri) { vm.begin(uri.toString(), stateFile); true }
    val pages = remember(uri, source) { source ?: PdfDocPageSource(context, uri) }
    DisposableEffect(pages) { onDispose { pages.close() } }
    LaunchedEffect(uri) {
        if (vm.model == null && !vm.failed) {
            runCatching { vm.known(uri.toString()) ?: if (source != null) extract() else PdfDocPageSource.extract(context, uri, vm.reading()) }
                .onSuccess { vm.load(it) }.onFailure { vm.loadFailed() }
        }
    }
    val model = vm.model
    val original = vm.original
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
    // Until the words are read the pages show as they are (F825), and a tap on one waits for them.
    val pagesComing by produceState(0, pages) { value = pages.pageCount() }
    var early by remember(uri) { mutableStateOf<EarlyTap?>(null) }
    val shown by remember { derivedStateOf { listState.pageShown() } }
    // The pages the save will insert after each page for text that no longer fits, by page (F1002): shown below it and counted.
    val inserted = remember(uri) { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(shown) { host.onPage(shown) }
    LaunchedEffect(pageJump) { pageJump?.let { listState.scrollToItem(it.first.coerceAtLeast(0)) } }
    // One step back, for the system Back and the bar's arrow: out of the text being typed, then out of the editor (asking
    // about changes). Always taken here: this is drawn in the Tools tab, whose own Back would leave Tools for Home.
    var finding by rememberSaveable { mutableStateOf(false) }
    val stepBack = { if (vm.focus != null) vm.blur() else if (vm.range != null) vm.select(null) else if (finding) finding = false else if (vm.picture != null) vm.dropImage() else host.onClose() }
    PreviewedBackHandler { stepBack() }
    val snackbar = remember { SnackbarHostState() }
    val keyboard = LocalSoftwareKeyboardController.current
    var hintShown by rememberSaveable { mutableStateOf(false) }
    val hint = stringResource(R.string.doc_edit_hint)
    // On a first visit the tour says it instead.
    val tour = rememberTourDue("edit_pdf")
    LaunchedEffect(model != null) {
        if (model != null && !hintShown && !tour) { hintShown = true; snackbar.showSnackbar(hint) }
    }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    // How far a zoomed page is moved to the left, in pixels.
    var panX by rememberSaveable { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val ranger = remember(vm, listState) { DocRanger(vm, listState) { panX } }

    // ---- small print larger while it is typed in (F1034)
    // The zoom there was before, to go back to; 0 when the page is not zoomed for typing.
    var zoomBefore by rememberSaveable { mutableFloatStateOf(0f) }
    suspend fun zoomTo(target: Float, pan: Float, y: Float) {
        val from = zoom; val panFrom = panX
        if (from == target) return
        androidx.compose.animation.core.animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(TYPE_ZOOM_MILLIS)) { k, _ ->
            val next = from + (target - from) * k
            listState.zoomAbout(y, y, next / zoom)
            zoom = next
            panX = panFrom + (pan - panFrom) * k
        }
    }
    val inHand = vm.focus?.let { it.page to it.blockId }
    val density = LocalDensity.current
    LaunchedEffect(inHand, larger) {
        val high = listState.layoutInfo.viewportSize.height
        if (inHand == null || !larger) {
            val back = zoomBefore
            if (back > 0f) zoomTo(back, if (back <= 1f) 0f else panX * (back - 1f) / (zoom - 1f).coerceAtLeast(0.01f), high / 2f)
            zoomBefore = 0f
            return@LaunchedEffect
        }
        val (at, id) = inHand
        val block = vm.model?.textBlock(at, id) ?: return@LaunchedEffect
        val page = vm.model?.pages?.firstOrNull { it.index == at } ?: return@LaunchedEffect
        val width = listState.layoutInfo.viewportSize.width / zoom
        if (width <= 0f) return@LaunchedEffect
        val base = if (zoomBefore > 0f) zoomBefore else zoom
        val target = typingZoom(block, page.width, width, with(density) { READABLE.toPx() }).coerceAtLeast(base)
        if (target == zoom || target < base * 1.05f && zoomBefore == 0f) return@LaunchedEffect
        zoomBefore = base
        val scale = width / page.width
        val region = ranger.layouts[at]?.region(block) ?: block.region
        val top = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == model?.pages?.indexOf(page) }?.let { (it.offset - listState.layoutInfo.viewportStartOffset) + region.top * scale * zoom }
        zoomTo(target, ((typingColumn(block).first - COLUMN_GAP) * scale * target).coerceIn(0f, width * (target - 1f)), (top ?: 0f).coerceIn(0f, high.toFloat()))
    }

    // ---- find and replace (F1032)
    var findQuery by rememberSaveable { mutableStateOf("") }
    var findWith by rememberSaveable { mutableStateOf("") }
    var findCase by rememberSaveable { mutableStateOf(false) }
    // Where the search goes on from: the current match is the first one from here.
    var findFrom by remember { mutableStateOf<DocPos?>(null) }
    val found by produceState<Found?>(null, if (finding) model else null, findQuery, findCase) {
        val m = model.takeIf { finding } ?: run { value = null; return@produceState }
        value = Found(m, findQuery, findCase, kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { DocRange.find(m, findQuery, findCase) })
    }
    // Only those of the text as it is now: a letter typed or an Undo moves the places.
    val matches = found?.takeIf { it.model === model && it.query == findQuery && it.matchCase == findCase }?.matches
    val matchAt = remember(matches, findFrom) { if (matches == null || model == null) -1 else DocRange.nextFrom(model, matches, findFrom) }
    val match = matches?.getOrNull(matchAt)
    LaunchedEffect(match) {
        if (match == null) return@LaunchedEffect
        val item = model?.pages?.indexOfFirst { it.index == match.page }?.takeIf { it >= 0 } ?: return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == item }) listState.scrollToItem(item)
        val live = androidx.compose.runtime.snapshotFlow { ranger.layouts[match.page] }.filterNotNull().first()
        val line = live.laid(match.block)?.let { docMarkBoxes(docFieldLines(it, live.sheetStep), match.from, match.to, live.screen.measure) }?.firstOrNull() ?: return@LaunchedEffect
        val info = listState.layoutInfo
        val scale = info.viewportSize.width / live.page.width
        val top = (info.visibleItemsInfo.firstOrNull { it.index == item } ?: return@LaunchedEffect).offset - info.viewportStartOffset + line.top * scale
        val high = info.viewportSize.height
        if (top < high * 0.1f || top + line.height * scale > high * 0.9f) listState.scroll { scrollBy(top - high * 0.35f) }
        if (zoom > 1f) {
            val seen = info.viewportSize.width / zoom
            if (line.left * scale - panX < 0f || line.right * scale - panX > seen) panX = (line.center.x * scale - seen / 2f).coerceIn(0f, seen * (zoom - 1f))
        }
    }
    val context0 = LocalContext.current
    val say: (String) -> Unit = { words -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(words) } }
    fun replaced(count: Int) = context0.resources.getQuantityString(R.plurals.doc_find_replaced, count, count)
    val openFind = { vm.select(null); findFrom = null; finding = true }
    val parts = remember(model, vm.range) { vm.parts() }
    // The hint how to edit would lie over what is selected or found.
    val picking = vm.range != null || finding
    LaunchedEffect(picking) { if (picking) snackbar.currentSnackbarData?.dismiss() }
    val scanNote = stringResource(R.string.doc_scan_note)
    val scanNoText = stringResource(R.string.doc_scan_no_text)
    val imageLocked = stringResource(R.string.doc_image_locked)
    val pickFailed = stringResource(R.string.doc_image_pick_failed)
    // The picture being replaced ("page:id") while the phone's picture chooser is open.
    var replacing by rememberSaveable { mutableStateOf<String?>(null) }
    // ---- Insert (F1036) and rows and columns (F1037)
    // Where the cursor was when the sheet was opened: kept while it, the phone's pictures or the signature pad are open.
    var insertAt by rememberSaveable { mutableStateOf<String?>(null) }
    var inserting by rememberSaveable { mutableStateOf(false) }
    var signing by rememberSaveable { mutableStateOf(false) }
    val noTable = stringResource(R.string.doc_insert_no_table)
    val openInsert: () -> Unit = {
        val info = listState.layoutInfo
        val at = model?.pages?.getOrNull(shown)
        val item = info.visibleItemsInfo.firstOrNull { it.index == shown }
        val y = if (at == null || item == null) 0f else ((info.viewportStartOffset + info.viewportEndOffset) / 2f - item.offset) * at.width / info.viewportSize.width.coerceAtLeast(1)
        vm.select(null, letGo = false)
        insertAt = at?.let { vm.place(it.index, y) }?.encode()
        finding = false
        keyboard?.hide()
        inserting = insertAt != null
    }
    fun lookAt(at: InsertPlace): RunStyle = vm.model?.pages?.firstOrNull { it.index == at.page }?.let { styleNear(it, at.left, at.y) } ?: RunStyle.PLAIN
    val isWriting by rememberUpdatedState(writing)
    val putPicture: suspend (InsertPlace, Pair<File, Float>?, Float) -> Unit = { at, made, part ->
        // The app may have been ended while the phone's pictures were open: the document is then still being read.
        DocImagePick.ready(vm) { isWriting }
        val wide = (vm.model?.pages?.firstOrNull { it.index == at.page }?.width ?: 0f) * part
        if (made == null || !vm.insertPicture(at, made.first.path, made.second, wide)) { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(pickFailed) }
    }
    val newPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        val at = InsertPlace.decode(insertAt)
        if (picked != null && at != null) scope.launch { putPicture(at, DocImagePick.copyIn(context, picked, pictureDir ?: File(context.cacheDir, DOC_PICTURES_PATH)), 0.5f) }
    }
    LaunchedEffect(vm.showPage) {
        val (to, _) = vm.showPage ?: return@LaunchedEffect
        val item = vm.model?.pages?.indexOfFirst { it.index == to }?.takeIf { it >= 0 } ?: return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == item } || vm.focus == null && item != shown) listState.scrollToItem(item)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        val target = replacing?.split(':')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 2 }
        replacing = null
        if (picked != null && target != null) scope.launch {
            val made = DocImagePick.copyIn(context, picked, pictureDir ?: File(context.cacheDir, DOC_PICTURES_PATH))
            // The app may have been ended while the chooser was open: the document is then still being read again.
            if (!DocImagePick.put(vm, target[0], target[1], made) { isWriting }) { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(pickFailed) }
        }
    }

    val tapBlock: (Int, Int, Int?) -> Unit = { page, id, offset ->
        finding = false
        if (vm.scanNoteDue(page, id, context)) scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(scanNote) }
        vm.focusBlock(page, id, offset)
    }
    LaunchedEffect(model != null) {
        val tap = early ?: return@LaunchedEffect
        val page = model?.pages?.firstOrNull { it.index == tap.page } ?: return@LaunchedEffect
        early = null
        if (vm.focus == null) blockUnder(page, tap)?.let { tapBlock(page.index, it, null) }
    }

    val typing = isTyping(vm.focus != null) || finding
    // The tip has been followed once a block is in hand: it gives its room back to the page.
    LaunchedEffect(vm.focus != null) {
        if (vm.focus != null) snackbar.currentSnackbarData?.let { if (it.visuals.message == hint) it.dismiss() }
    }
    // While the bars slide the pages stay where they are on the screen: scrolled back by what the bar gives up, and
    // forward again by as much when it returns (nothing at the top of the first page, which then moves up with the bar).
    val heldBack = remember { floatArrayOf(0f) }
    val onSlide: (Int) -> Unit = remember(listState) {
        { change ->
            val step = if (change < 0) change.toFloat() else minOf(change.toFloat(), heldBack[0])
            heldBack[0] -= listState.dispatchRawDelta(step)
        }
    }
    ToolTour("edit_pdf", ready = model != null && vm.focus == null && !vm.failed)
    // How far the block being typed in reaches below its page's foot, in pixels: the list can scroll that much further.
    var overhang by remember { mutableIntStateOf(0) }
    LaunchedEffect(vm.focus) { if (vm.focus == null) overhang = 0 }
    val haptic = LocalHapticFeedback.current

    val counted = model?.pages.orEmpty().map { p -> 1 + if (p.editBlocks.any { it.dirty }) inserted[p.index] ?: 0 else 0 }
    val pageCount = counted.sum()
    // Which of its sheets the page in view is on.
    val sheetShown by remember { derivedStateOf { listState.sheetShown(shown, 1 + (inserted[shown] ?: 0)) } }
    val lead = EditLead(
        onBack = { stepBack() },
        page = (counted.take(shown).sum() + sheetShown.coerceAtMost((counted.getOrElse(shown) { 1 }) - 1)).coerceIn(0, (pageCount - 1).coerceAtLeast(0)), pageCount = pageCount,
        beside = {
            com.example.scanpro.feature.tools.edit.EditMoreButton { close ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.doc_insert)) }, enabled = model != null,
                    leadingIcon = { Icon(Icons.Default.AddCircleOutline, contentDescription = null) },
                    onClick = { close(); openInsert() }, modifier = Modifier.testTag(DOC_OPEN_INSERT_TAG)
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tools_edit_find_replace)) }, enabled = model != null,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    onClick = { close(); openFind() }, modifier = Modifier.testTag(DOC_OPEN_FIND_TAG)
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ux3_org_select_all)) }, enabled = model != null,
                    leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) },
                    onClick = { close(); finding = false; vm.selectAll() }, modifier = Modifier.testTag(DOC_SELECT_ALL_TAG)
                )
                if (onLarger != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.doc_type_larger)) },
                    leadingIcon = { if (larger) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = { close(); onLarger(!larger) },
                    modifier = Modifier.semantics { role = androidx.compose.ui.semantics.Role.Checkbox; toggleableState = androidx.compose.ui.state.ToggleableState(larger) }.testTag(DOC_LARGER_TAG)
                )
            }
        },
        onPage = { next ->
            vm.blur()
            var left = next
            val item = counted.indexOfFirst { n -> (left < n).also { if (!it) left -= n } }.coerceAtLeast(0)
            val page = model?.pages?.getOrNull(item)
            val down = if (left <= 0 || page == null || item >= counted.size) 0 else (left * (page.height + SHEET_GAP) / page.width * listState.layoutInfo.viewportSize.width).roundToInt()
            scope.launch { listState.scrollToItem(item, down) }
        }
    )
    Surface(Modifier.fillMaxSize().testTag(DOC_SCREEN_TAG), color = MaterialTheme.colorScheme.surface) {
        // The keyboard or the navigation bar, whichever is higher, once for everything above it.
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            val stack = vm.stack
            EditHostBar(
                host,
                if (stack != null) EditorUndo.of(stack, onChange = vm::replaceStack, lead = lead, typing = typing, onSlide = onSlide)
                else EditorUndo(false, false, {}, {}, lead, typing, onSlide)
            )
            Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                when {
                    vm.failed -> Text(stringResource(R.string.doc_edit_failed), Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium)
                    (model == null || original == null) && pagesComing > 0 -> DocPagesComing(pagesComing, pages, listState) { early = it }
                    model == null || original == null -> PageOutlineArea(Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                    else -> BoxWithConstraints(
                        Modifier.fillMaxSize().selecting(ranger).pointerInput(Unit) {
                            // Two fingers zoom; one finger is left to scrolling and taps.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.size >= 2 && event.changes.none { it.isConsumed }) {
                                        val change = event.calculateZoom()
                                        if (change != 1f) {
                                            // What was between the fingers stays between them (F923).
                                            val was = event.calculateCentroid(useCurrent = false)
                                            val now = event.calculateCentroid()
                                            val next = (zoom * change).coerceIn(1f, DOC_MAX_ZOOM)
                                            val by = next / zoom
                                            if (was != Offset.Unspecified && now != Offset.Unspecified) {
                                                panX = ((panX + was.x) * by - now.x).coerceIn(0f, size.width * (next - 1f))
                                                listState.zoomAbout(was.y, now.y, by)
                                            }
                                            zoom = next
                                            zoomBefore = 0f
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                    ) {
                        // The width beyond the screen is known here, not only after the next layout as a ScrollState's is, so a
                        // pinch can set both in one step.
                        val beyond by rememberUpdatedState(constraints.maxWidth * (zoom - 1f))
                        val sideways = rememberScrollableState { by ->
                            val next = (panX + by).coerceIn(0f, beyond.coerceAtLeast(0f))
                            (next - panX).also { panX = next }
                        }
                        Box(Modifier.fillMaxSize().clipToBounds().scrollable(sideways, Orientation.Horizontal, enabled = zoom > 1f, reverseDirection = true)) {
                            LazyColumn(
                                Modifier.layout { list, room ->
                                    val wide = (room.maxWidth * zoom).roundToInt()
                                    val placed = list.measure(room.copy(minWidth = wide, maxWidth = wide))
                                    layout(room.maxWidth, placed.height) { placed.place(-panX.coerceIn(0f, (wide - room.maxWidth).toFloat()).roundToInt(), 0) }
                                }.fillMaxHeight().testTag(DOC_LIST_TAG),
                                state = listState,
                                contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp + with(LocalDensity.current) { overhang.toDp() }),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(model.pages, key = { it.index }) { page ->
                                    DocPageView(
                                        page = page, model = model, original = original, source = pages, focus = vm.focus,
                                        // Zoomed for typing only: a tap is not held up by waiting for a second one.
                                        zoom = if (zoomBefore > 0f) 1f else zoom,
                                        onTapBlock = { id, offset -> tapBlock(page.index, id, offset) },
                                        onLongPressBlock = { id, selection -> finding = false; vm.focusBlock(page.index, id, selection = selection) },
                                        onTapBlank = { x, y, left, right ->
                                            // With text selected, or while looking for words, a tap beside the text only ends that.
                                            if (vm.range != null) vm.select(null)
                                            else if (finding) finding = false
                                            else vm.newBlock(page.index, left, y - 6f, right - left, styleNear(page, x, y))
                                        },
                                        onBlur = { vm.blur(); vm.dropImage(); if (vm.range != null) vm.select(null) },
                                        marks = remember(parts, matches, match, page.index) {
                                            parts.filter { it.page == page.index }.map { DocMark(it.block.id, it.from, it.to, DocMark.Kind.SELECTED) } +
                                                matches.orEmpty().filter { it.page == page.index }.map { DocMark(it.block, it.from, it.to, if (it == match) DocMark.Kind.CURRENT else DocMark.Kind.FOUND) }
                                        },
                                        onLive = { ranger.layouts[page.index] = it },
                                        onHold = { id, word, then -> haptic.performHapticFeedback(HapticFeedbackType.LongPress); ranger.hold(page.index, id, word, then) },
                                        onSelectMore = { id, word -> vm.select(DocSelection(DocPos(page.index, id, word.min), DocPos(page.index, id, word.max))) },
                                        onSelectAll = vm::selectAll,
                                        onStep = { id, by -> vm.step(page.index, id, by) },
                                        onDeleteAtEnd = { id -> vm.deleteAtEnd(page.index, id) },
                                        onType = { id, text -> vm.typed(page.index, id, text) },
                                        imageInHand = vm.picture?.takeIf { it.first == page.index }?.second,
                                        onTapImage = { id -> finding = false; vm.selectImage(page.index, id) },
                                        onImageLocked = { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(imageLocked) } },
                                        onPlaceImage = { id, rect -> vm.placeImage(page.index, id, rect) },
                                        onDeleteImage = { id -> vm.deleteImage(page.index, id) },
                                        onDelete = { id -> vm.delete(page.index, id) },
                                        onSplit = { id, offset -> vm.split(page.index, id, offset) },
                                        onJoinNext = { id -> vm.joinWithNext(page.index, id) },
                                        hasNext = { id -> vm.hasNext(page.index, id) },
                                        onBackspaceAtStart = { id -> vm.backspaceAtStart(page.index, id) },
                                        onMoveLine = onMoveLine,
                                        onResetZoom = { zoom = 1f; panX = 0f },
                                        onScanWithoutText = { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(scanNoText) } },
                                        viewportHeight = { listState.layoutInfo.viewportSize.height * 1000 + (zoom * 100).roundToInt() },
                                        onOverhang = { overhang = it },
                                        onSheets = { inserted[page.index] = it - 1; vm.overflows(page.index, it > 1) },
                                        // The page in hand is on top: text typed past its foot shows over the next page's edge.
                                        modifier = Modifier.fillMaxWidth().zIndex(if (vm.focus?.page == page.index) 1f else 0f)
                                    )
                                }
                            }
                        }
                        if (vm.range != null) DocRangeHandles(ranger, listState)
                    }
                }
                // With no block in hand a message lies over the page's foot, so the page does not jump when it comes and goes.
                if (vm.focus == null) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            }
            // While typing it has its own room above the format bar: it must not cover the line being typed.
            if (vm.focus != null) SnackbarHost(snackbar, Modifier.fillMaxWidth())
            val focused = vm.focus
            val focusedBlock = if (focused != null) model?.textBlock(focused.page, focused.blockId) else null
            if (focused != null && focusedBlock != null) {
                val own = original?.textBlock(focused.page, focused.blockId)?.paragraphs?.firstOrNull()?.runs?.firstOrNull { it.text.isNotEmpty() }?.style?.colour
                val ownStyles = remember(original, focused.page, focused.blockId) { vm.ownStyles(focused.page, focused.blockId) }
                DocFormatBar(
                    state = vm.formatState(focused, focusedBlock, ownStyles),
                    ownColour = own, ownStyles = ownStyles, onOp = vm::format, onDone = { keyboard?.hide(); vm.blur() },
                    blockKey = focused.page to focused.blockId, onInsert = openInsert,
                    onBorrowFocus = { focused.borrowSelection() },
                    onReleaseFocus = { restore ->
                        if (restore) { focused.restoreSelection(); focused.requestFocus() }
                        else focused.clearBorrowedSelection()
                    }
                )
            }
            if (focused == null && vm.range != null) {
                val state = remember(parts) { vm.rangeState(parts) }
                DocRangeBar(
                    onAll = vm::selectAll,
                    onCopy = { copyText(context, DocRange.text(parts)) },
                    onCut = { if (copyText(context, DocRange.text(parts))) vm.deleteRange() },
                    onDelete = vm::deleteRange
                ) { modifier ->
                    if (state != null) DocFormatBar(
                        state = state, ownColour = null, onOp = vm::formatRange, onDone = { keyboard?.hide(); vm.select(null) },
                        ownStyles = parts.firstOrNull()?.let { vm.ownStyles(it.page, it.block.id) }.orEmpty(), modifier = modifier
                    )
                }
            }
            if (finding && focused == null && vm.range == null && vm.picture == null) DocFindBar(
                DocFind(findQuery, findWith, findCase),
                onFind = { if (it.query != findQuery || it.matchCase != findCase) findFrom = match?.let { m -> DocPos(m.page, m.block, m.from) }; findQuery = it.query; findWith = it.with; findCase = it.matchCase },
                at = matchAt, count = matches?.size,
                onStep = { by ->
                    if (!matches.isNullOrEmpty()) matches[(matchAt + by).mod(matches.size)].let { m -> findFrom = DocPos(m.page, m.block, m.from) }
                },
                onReplace = {
                    if (match != null && vm.replace(listOf(match), findWith) > 0) findFrom = DocPos(match.page, match.block, match.from + findWith.length)
                },
                onReplaceAll = { if (!matches.isNullOrEmpty()) { val n = vm.replace(matches, findWith); if (n > 0) say(replaced(n)) } },
                onClose = { keyboard?.hide(); finding = false }
            )
            // A picture in hand has its own bar, in the same place.
            val inHand = vm.picture
            if (focused == null && inHand != null) DocImageBar(
                onReplace = {
                    replacing = "${inHand.first}:${inHand.second}"
                    picker.launchOrExplain(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onDelete = { vm.deleteImage(inHand.first, inHand.second) },
                onDone = vm::dropImage
            )
        }
    }
    val at = InsertPlace.decode(insertAt)
    if (inserting && at != null && model != null) {
        val table = at.block?.let { vm.cellOf(at.page, it) }?.first
        DocInsertSheet(
            tableOps = if (table == null || !table.ruled) emptyList() else TableOp.entries.filter { table.allows(it) },
            onTableOp = { op -> inserting = false; at.block?.let { vm.changeTable(at.page, it, op) } },
            onPick = { kind ->
                inserting = false
                when (kind) {
                    InsertKind.PICTURE -> { vm.blur(); newPicture.launchOrExplain(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    InsertKind.DATE -> vm.insertText(at, SignDateFormat.DAY_SHORT_MONTH.format(System.currentTimeMillis()), lookAt(at))
                    InsertKind.SIGNATURE -> { vm.blur(); signing = true }
                    InsertKind.PAGE -> vm.insertPage(at.page)
                    InsertKind.TABLE -> Unit
                }
            },
            onTable = { grid -> inserting = false; if (!vm.insertTable(at, grid, lookAt(at))) say(noTable) },
            onDismiss = { inserting = false }
        )
    }
    if (signing && at != null) {
        val library = remember { com.example.scanpro.data.signatureLibraryFor(context) }
        val saved by library.items.collectAsState()
        fun sign(write: (File) -> Unit) {
            signing = false
            scope.launch {
                val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DocImagePick.made(pictureDir ?: File(context.cacheDir, DOC_PICTURES_PATH), write) }
                putPicture(at, made, SignStamps.SIGNATURE_WIDTH)
            }
        }
        SignaturePadDialog(
            saved = saved, onUseSaved = { file -> sign { file.copyTo(it, overwrite = true) } },
            onDeleteSaved = { file -> scope.launch(kotlinx.coroutines.Dispatchers.IO) { library.delete(file) } },
            onDismiss = { signing = false }
        ) { signature, keep ->
            sign { file ->
                com.example.scanpro.imaging.ImageProcessor.saveSignature(signature, file)
                // Keeping it for next time is an extra: should that fail, this one is still put in.
                if (keep) runCatching { library.save(signature) }
            }
        }
    }
}

/**
 * The page being read: the one with the most of itself on the screen, the higher of two alike, and the last one once the
 * end is reached (the last page is often too short to get to the top).
 */
private fun LazyListState.pageShown(): Int {
    val info = layoutInfo
    val pages = info.visibleItemsInfo
    if (pages.isEmpty()) return firstVisibleItemIndex
    if (!canScrollForward && canScrollBackward) return pages.last().index
    return pages.maxBy { minOf(it.offset + it.size, info.viewportEndOffset) - maxOf(it.offset, info.viewportStartOffset) }.index
}

/** Which of its [sheets] page [item] is on: the one in the middle of the screen, or the last once the end is reached. */
private fun LazyListState.sheetShown(item: Int, sheets: Int): Int {
    if (sheets < 2 || !canScrollForward && !canScrollBackward) return 0
    val at = layoutInfo.visibleItemsInfo.firstOrNull { it.index == item } ?: return 0
    if (!canScrollForward && canScrollBackward && item == layoutInfo.totalItemsCount - 1) return sheets - 1
    val middle = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    return ((middle - at.offset).toFloat() / (at.size.toFloat() / sheets)).toInt().coerceIn(0, sheets - 1)
}

/**
 * The pages are about to be drawn [by] times as large: scrolls so that what was at [was] (from the top of the list) is at
 * [now]. Asked for the next layout, which has the new sizes: scrolled now, it would stop at the end of the old ones.
 */
private fun LazyListState.zoomAbout(was: Float, now: Float, by: Float) {
    val y = was + layoutInfo.viewportStartOffset
    // The gaps between the pages do not grow.
    val above = layoutInfo.visibleItemsInfo.count { it.offset <= y } - 1
    val fixed = (above * layoutInfo.mainAxisItemSpacing).coerceAtLeast(0)
    val scrolled = (firstVisibleItemScrollOffset + y - fixed) * by + fixed - (now + layoutInfo.viewportStartOffset)
    requestScrollToItem(firstVisibleItemIndex, scrolled.roundToInt())
}

/**
 * Whether something is being typed: a block is in hand ([focused]) and the keyboard has not been put away since. With a
 * hardware or floating keyboard, which takes no room, a block in hand is enough.
 */
@Composable
private fun isTyping(focused: Boolean): Boolean {
    val keyboardOpen by rememberKeyboardOpen()
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(focused, keyboardOpen) { seen = focused && (seen || keyboardOpen) }
    return focused && (keyboardOpen || !seen)
}

/** The block of [page] under a tap made before it was known: the smallest of those the tap is in or right beside. */
internal fun blockUnder(page: com.example.scanpro.imaging.doc.DocPage, tap: EarlyTap): Int? {
    val x = tap.x * page.width; val y = tap.y * page.height
    return page.editBlocks.filter { it.kind != BlockKind.TURNED && it.region.contains(x, y, slack = 6f) }.minByOrNull { it.region.width * it.region.height }?.id
}

/**
 * The style a new block starts in: the one most letters of the block nearest the touch are in, or plain text. What marks
 * single words there (a line under them, a highlight, raised letters) is left out, and so is a colour too light to read
 * on paper (white words in a coloured box): those would be black (F922).
 */
internal fun styleNear(page: com.example.scanpro.imaging.doc.DocPage, x: Float, y: Float): RunStyle =
    page.editBlocks.minByOrNull { b -> val dx = x - b.region.centreX; val dy = y - b.region.centreY; dx * dx + dy * dy }
        ?.paragraphs?.flatMap { it.runs }?.filter { it.text.isNotBlank() }
        ?.groupBy({ it.style.copy(underline = false, strike = false, highlight = null, script = PdfTextEditor.Script.NONE, rise = 0f) }) { it.text.length }
        ?.maxByOrNull { (_, letters) -> letters.sum() }?.key?.let { if (tooLight(it.colour)) it.copy(colour = 0) else it } ?: RunStyle.PLAIN

/** Whether words in [colour] (0xRRGGBB) can hardly be seen on white. */
private fun tooLight(colour: Int): Boolean =
    0.299f * (colour shr 16 and 0xFF) + 0.587f * (colour shr 8 and 0xFF) + 0.114f * (colour and 0xFF) > 215f


