package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.DELETE_PAGES_ID
import com.example.scanpro.feature.tools.edit.ToolDemoDialog
import com.example.scanpro.feature.tools.edit.ToolDemoMenuItem
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.example.scanpro.feature.tools.kept.organisePayload
import com.example.scanpro.feature.tools.kept.WorkDraft
import com.example.scanpro.feature.tools.kept.KeepWork
import com.example.scanpro.core.ui.LocalUnsavedWork
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.ui.unsavedBody
import com.example.scanpro.core.ui.UnsavedChangesSheet
import androidx.compose.foundation.layout.BoxWithConstraints
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.feature.tools.PageAction
import com.example.scanpro.feature.tools.PageActionsSheet
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.edit.flat
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.sizeOf
import com.example.scanpro.core.concurrent.BackgroundWork
import android.graphics.Bitmap
import android.net.Uri
import com.example.scanpro.core.ui.PreviewedBackHandler
import com.example.scanpro.core.ui.rememberAppHaptics
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material3.FilterChip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import com.example.scanpro.core.designsystem.scenes.LoadingShimmer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.ui.AddMoreCell
import com.example.scanpro.core.designsystem.DarkChrome
import androidx.compose.runtime.produceState
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import com.example.scanpro.core.designsystem.DragHintLayout
import com.example.scanpro.core.util.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import com.example.scanpro.core.designsystem.MainButton

internal data class ThumbnailPageModel(
    val index: Int,
    val rotation: Int = 0,
    val selected: Boolean = true
)

/** Page order, turns and selections as flat numbers, for `rememberSaveable` (Organise, and where scanned pages are placed). */
internal val thumbnailPagesSaver = listSaver<SnapshotStateList<ThumbnailPageModel>, Int>(
    save = { list -> list.flatMap { listOf(it.index, it.rotation, if (it.selected) 1 else 0) } },
    restore = { flat -> mutableStateListOf<ThumbnailPageModel>().apply { flat.chunked(3).forEach { (i, r, sel) -> add(ThumbnailPageModel(i, r, sel == 1)) } } }
)

/**
 * Removes the newest Undo step when it equals [current]: the drag that recorded it ended with the pages where they were
 * (a long press with no move, or a page carried back). Returns whether a step was removed.
 */
internal fun <T> dropUnchangedUndoStep(stack: MutableList<List<T>>, current: List<T>): Boolean {
    if (stack.lastOrNull() != current) return false
    stack.removeAt(stack.lastIndex)
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PdfPageOrganizerSheet(
    uri: Uri,
    mode: String,
    /** Switches between Arrange, Rotate and Extract; null hides the switch. */
    onModeChange: ((String) -> Unit)? = null,
    onClose: () -> Unit,
    onApply: (pageSpecs: List<PageSpec>, extractedIndices: List<Int>, rotationsMap: Map<Int, Int>) -> Unit,
    /** Organise only: puts pages from another PDF into the pages as arranged now. */
    onInsertPages: ((kept: List<PageSpec>) -> Unit)? = null,
    /** Opens another page tool (Remove blank pages, Crop pages) on the same PDF; null hides those menu items. */
    onOpenTool: ((tool: String) -> Unit)? = null,
    /** Save was chosen before going to another mode or tool: that one is to open on the PDF the save makes. */
    onSaveThen: ((tool: String) -> Unit)? = null,
    /** Kept work gone on with: the pages as they were arranged; null starts from the PDF as it is. */
    startWith: List<ThumbnailPageModel>? = null
) {
    val context = LocalContext.current
    // Extract starts with nothing chosen; Organise and Delete pages start with every page kept (tap one to delete it).
    val defaultSelected = mode != "extract"
    // Page order, rotations and selections survive rotation and window changes; thumbnails are re-rendered on demand.
    val pages = rememberSaveable(uri, saver = thumbnailPagesSaver) { mutableStateListOf<ThumbnailPageModel>().apply { startWith?.let(::addAll) } }
    // W2-D: pages selected by tapping in Organise (by original index); the bar at the foot acts on them. Survives rotation.
    val picked = rememberSaveable(
        uri,
        saver = listSaver(save = { it.toList() }, restore = { saved -> mutableStateListOf<Int>().apply { addAll(saved) } })
    ) { mutableStateListOf<Int>() }
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<PdfPreviewSession?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // Read here: the loading coroutine below is not a composable scope.
    val protectedError = stringResource(R.string.tools_organizer_protected)
    val openFailedError = stringResource(R.string.tools_organizer_open_failed)
    val unchangedSnackbar = stringResource(R.string.orgp_unchanged_snackbar)
    val resources = LocalResources.current
    val removeUndoLabel = stringResource(R.string.common_undo)
    // Every change is recorded first, so Undo steps back through deletes, moves and rotations.
    val undoStack = remember { mutableStateListOf<List<ThumbnailPageModel>>() }
    // What Undo took back, newest last; any new change empties it.
    val redoStack = remember { mutableStateListOf<List<ThumbnailPageModel>>() }
    val redoLabel = stringResource(R.string.common_redo)
    val snackbar = remember { SnackbarHostState() }
    fun change(block: () -> Unit) {
        undoStack.add(pages.toList())
        if (undoStack.size > 50) undoStack.removeAt(0)
        redoStack.clear()
        // A message about an earlier step no longer fits what is on the screen.
        snackbar.currentSnackbarData?.dismiss()
        block()
    }
    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.add(pages.toList())
        pages.clear()
        pages.addAll(previous)
    }
    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.add(pages.toList())
        pages.clear()
        pages.addAll(next)
    }
    fun replacePages(next: List<ThumbnailPageModel>) { pages.clear(); pages.addAll(next) }

    DisposableEffect(uri) {
        var opened: PdfPreviewSession? = null
        val job = scope.launch {
            try {
                val preview = withContext(NonCancellable + Dispatchers.IO) {
                    PdfPreviewSession.open(context, uri)
                }
                if (!isActive) {
                    // The sheet closed while the file was opening; nothing will close this later.
                    Thread { preview.close() }.start()
                    return@launch
                }
                opened = preview
                session = preview
                // A kept arrangement on a PDF that changed since: pages it no longer has go, new ones come last.
                pages.removeAll { it.index >= preview.pageCount }
                val known = pages.mapTo(HashSet()) { it.index }
                pages.addAll((0 until preview.pageCount).filter { it !in known }.map { ThumbnailPageModel(it, selected = defaultSelected) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                loadError = protectedError
            } catch (_: Exception) {
                loadError = openFailedError // not the exception's text: it is English and can contain file paths
            }
        }
        onDispose {
            job.cancel()
            val toClose = opened
            opened = null
            session = null
            if (toClose != null) Thread { toClose.close() }.start()
        }
    }

    val isLoading = session == null && loadError == null
    val keptCount = pages.count { it.selected }
    // The picked file's size, for the estimate under the pages (read once, off the main thread).
    val fileSize by produceState(0L, uri) {
        value = withContext(Dispatchers.IO) { sizeOf(context, uri) }
    }
    val totalPages = session?.pageCount ?: pages.size
    val turnedCount = pages.count { (mode == "rotate" || it.selected) && it.rotation % 360 != 0 }
    // Saving a PDF exactly as it was only makes a copy: Organise needs a move, a turn or a removal, Rotate a turn (F210).
    val unchanged = when (mode) {
        "organize" -> pages.withIndex().all { (i, p) -> p.index == i && p.selected && p.rotation % 360 == 0 }
        "rotate" -> pages.none { it.rotation % 360 != 0 }
        "delete" -> pages.all { it.selected }
        else -> false
    }
    // The page opened full screen (by original index), and which view is showing: the grid to arrange, or the preview of the result.
    var viewerId by rememberSaveable { mutableStateOf<Int?>(null) }
    var view by rememberSaveable { mutableStateOf("grid") }
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var previewSaveHeight by remember { mutableIntStateOf(0) }
    val movedMap by remember(mode) { derivedStateOf { movedFrom(resultOf(mode, pages)) } }
    val render: suspend (Int, Int) -> Bitmap? = { page, width -> session?.render(page, width) }
    var actionPage by remember { mutableStateOf<ThumbnailPageModel?>(null) }
    // Extract and Delete: the page a long press marked as the start of a range (by original index).
    var rangeAnchor by rememberSaveable { mutableStateOf<Int?>(null) }
    // Extracting every page gives back the same document, so that is not offered: select fewer.
    val extractsEverything = mode == "extract" && pages.isNotEmpty() && keptCount == pages.size
    // Why saving is not offered yet. Having nothing left is an error; "nothing has changed" is only said calmly.
    val hardBlocked = pages.isNotEmpty() && ((mode != "rotate" && keptCount == 0) || extractsEverything)
    val blockedReason: String? = when {
        pages.isEmpty() -> null
        mode != "rotate" && keptCount == 0 -> stringResource(if (mode == "extract") R.string.pages_org_pick_pages else R.string.tools_err_keep_one_page)
        extractsEverything -> stringResource(R.string.tools_extract_all_selected)
        unchanged -> stringResource(when (mode) { "rotate" -> R.string.pages_org_turn_one; "delete" -> R.string.orgp_unchanged_delete; else -> R.string.orgp_unchanged_hint })
        else -> null
    }
    val canSave = !isLoading && pages.isNotEmpty() && blockedReason == null
    fun applyNow() {
        // Exactly the pages the preview shows, in its order and with its turns.
        val specs = pageSpecsOf(mode, pages)
        val extracted = pages.filter { it.selected }.map { it.index }
        val rotations = pages.associate { it.index to it.rotation }
        onApply(specs, extracted, rotations)
    }
    fun say(message: String, action: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(message, actionLabel = action, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onAction()
        }
    }
    // The arrows at the top: each says what it did and offers the opposite, as removing a page does.
    fun undoAndSay() {
        val before = pages.toList()
        undo()
        val done = pageChange(mode, before, pages.toList()) ?: return
        val left = undoStack.size to redoStack.size
        say(resources.getString(R.string.orgp_undo_says, done.text(resources)), redoLabel) { if (undoStack.size to redoStack.size == left) redo() }
    }
    fun redoAndSay() {
        val before = pages.toList()
        redo()
        val done = pageChange(mode, before, pages.toList()) ?: return
        val left = undoStack.size to redoStack.size
        say(resources.getString(R.string.orgp_redo_says, done.text(resources)), removeUndoLabel) { if (undoStack.size to redoStack.size == left) undo() }
    }
    // The preview's and the full-screen viewer's edits: the same list and undo stack as the grid.
    // The undo step the last removal made, for the full-screen viewer's own Undo.
    var removeStep by remember { mutableIntStateOf(-1) }
    val edits = PageEdits(
        capabilities = previewCapabilitiesFor(mode),
        onMove = { index, delta -> change { replacePages(movePageBy(mode, pages.toList(), index, delta)) } },
        onTurn = { index, quarters -> change { replacePages(turnPageBy(pages.toList(), index, quarters)) } },
        onRemove = { index ->
            val number = resultOf(mode, pages).indexOfFirst { it.index == index } + 1
            change { replacePages(keepPage(pages.toList(), index, false)) }
            val steps = undoStack.size
            removeStep = steps
            // Undo only while nothing else was done since, so it never takes back a later edit.
            say(resources.getString(R.string.orgp_removed_snackbar, number), removeUndoLabel) { if (undoStack.size == steps) undo() }
        },
        onUndoRemove = { if (undoStack.size == removeStep) undo() }
    )

    if (mode == "organize" || mode == "extract" || mode == "delete") {
        if (isLoading) {
            val titleRes = if (mode == "extract") R.string.tools_organizer_extract_title else organizerTitleRes(mode)
            AlertDialog(
                onDismissRequest = onClose,
                title = { Text(stringResource(titleRes)) },
                text = {
                    FileLoadingState(stringResource(R.string.tools_organizer_opening), Modifier.fillMaxWidth(), size = 72.dp)
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_cancel)) } }
            )
            return
        }

        if (session?.pageCount == 1) {
            AlertDialog(
                onDismissRequest = onClose,
                icon = {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (mode == "extract") Icons.AutoMirrored.Filled.DriveFileMove else Icons.Default.Description,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                },
                title = {
                    Text(
                        stringResource(if (mode == "extract") R.string.tools_extract_single_page_title else R.string.tools_organize_single_page_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                },
                text = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    stringResource(if (mode == "extract") R.string.tools_extract_single_page_hint else R.string.tools_organize_single_page_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            stringResource(if (mode == "extract") R.string.tools_extract_single_page_desc else R.string.tools_organize_single_page_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                },
                confirmButton = {
                    MainButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.common_done))
                    }
                }
            )
            return
        }
    }

    // Closing with deletes, moves or rotations that were not applied asks first.
    // Judged by the pages themselves, not the undo history: that is lost when the phone turns, and pages put back as they
    // were are no change.
    val changedPages = pages.withIndex().count { (i, p) -> p.index != i || p.rotation % 360 != 0 || p.selected != defaultSelected }
    val hasEdits = changedPages > 0
    val saveable: (() -> Unit)? = if (unchanged || !canSave) null else ({ view = "preview" })
    KeepWork(pages.toList(), mode, ready = pages.isNotEmpty()) {
        val now = pages.toList()
        if (hasEdits) WorkDraft({ changedPages }) { organisePayload(mode, now) } else null
    }
    val haptics = rememberAppHaptics()
    val togglePick = { i: Int -> val on = i !in picked; if (on) picked.add(i) else picked.remove(i); haptics.toggle(on) }
    val guard = rememberLeaveGuard({ hasEdits }, onClose, onSave = saveable, changedPages = { changedPages })
    val unsavedWork = LocalUnsavedWork.current
    // One step back, for the system Back and the bar's arrow alike: from the review to the pages, then out of the
    // selection or a range being marked, then out of the tool (asking about edits). Always taken here: this is drawn in
    // the Tools tab, whose own Back would leave Tools for Home.
    val requestClose: () -> Unit = {
        when {
            view == "preview" -> { view = "grid"; unsavedWork?.saveCancelled() }
            picked.isNotEmpty() -> picked.clear()
            rangeAnchor != null -> rangeAnchor = null
            else -> guard.close()
        }
    }
    PreviewedBackHandler { requestClose() }
    LeaveQuestion(guard)
    // Leaving for another page tool with unapplied edits asks first, as closing does.
    var pendingTool by rememberSaveable { mutableStateOf<String?>(null) }
    pendingTool?.let { tool ->
        UnsavedChangesSheet(
            body = unsavedBody(changedPages),
            onSave = saveable?.let { save -> { pendingTool = null; onSaveThen?.invoke(tool); save() } },
            onKeepEditing = { pendingTool = null },
            onDiscard = { pendingTool = null; onOpenTool?.invoke(tool) }
        )
    }
    // Each mode starts from the PDF as it is: page order, no turns, and Extract with nothing chosen yet.
    fun switchMode(target: String) {
        val reset = pages.sortedBy { it.index }.map { it.copy(rotation = 0, selected = target != "extract") }
        pages.clear()
        pages.addAll(reset)
        undoStack.clear()
        redoStack.clear()
        picked.clear()
        rangeAnchor = null
        view = "grid"
        onModeChange?.invoke(target)
    }
    var pendingMode by rememberSaveable { mutableStateOf<String?>(null) }
    pendingMode?.let { target ->
        UnsavedChangesSheet(
            body = unsavedBody(changedPages),
            onSave = saveable?.let { save -> { pendingMode = null; onSaveThen?.invoke(target); save() } },
            onKeepEditing = { pendingMode = null },
            onDiscard = { pendingMode = null; switchMode(target) }
        )
    }

    // Shown inside the Tools tab, which hides its own title and bottom bar while this is open but still keeps clear of
    // the status and navigation bars: taking those insets again here left a dark band under the pages and a gap above.
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        // The preview has its Save inside the content: messages go over it, never on top of it.
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = if (view == "preview") with(LocalDensity.current) { previewSaveHeight.toDp() } else 0.dp)) },
        topBar = {
            var organizerMenu by remember { mutableStateOf(false) }
            var demoOpen by rememberSaveable { mutableStateOf(false) }
            if (demoOpen) ToolDemoDialog(if (mode == "delete") DELETE_PAGES_ID else mode) { demoOpen = false }
            OrganizerTopBar(
                title = stringResource(organizerTitleRes(mode)),
                onClose = requestClose,
                canUndo = undoStack.isNotEmpty(),
                onUndo = ::undoAndSay,
                canRedo = redoStack.isNotEmpty(),
                onRedo = ::redoAndSay,
                menuEnabled = !isLoading,
                menuOpen = organizerMenu,
                onMenuOpenChange = { organizerMenu = it },
                menu = {
                    // Delete pages only removes pages: no turning, and no "untick all", which would delete every page.
                    if (mode != "delete") {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tools_organizer_rotate_all)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null) },
                            onClick = { organizerMenu = false; change { pages.indices.forEach { i -> pages[i] = pages[i].copy(rotation = turned(pages[i].rotation, 90)) } } }
                        )
                    }
                    if (mode != "rotate" && mode != "delete") {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (pages.all { it.selected }) R.string.tools_organizer_untick_all else R.string.tools_organizer_tick_all)) },
                            onClick = { organizerMenu = false; val all = pages.all { it.selected }; change { pages.indices.forEach { i -> pages[i] = pages[i].copy(selected = !all) } } }
                        )
                    }
                    if (mode == "organize" && onInsertPages != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tools_organizer_insert_pages)) },
                            enabled = keptCount > 0,
                            onClick = {
                                organizerMenu = false
                                onInsertPages(pages.filter { it.selected }.map { PageSpec(it.index, it.rotation) })
                            }
                        )
                    }
                    if (onOpenTool != null) {
                        OrganizerOtherToolItems { tool ->
                            organizerMenu = false
                            if (hasEdits) pendingTool = tool else onOpenTool(tool)
                        }
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.common_reset)) },
                        leadingIcon = { Icon(Icons.Default.RestartAlt, contentDescription = null) },
                        onClick = {
                            organizerMenu = false
                            val count = session?.pageCount ?: pages.size
                            picked.clear()
                            change { pages.clear(); pages.addAll((0 until count).map { ThumbnailPageModel(it, selected = defaultSelected) }) }
                        }
                    )
                    ToolDemoMenuItem { organizerMenu = false; demoOpen = true }
                },
                saveLabel = if (view == "grid") stringResource(R.string.orgp_review) else when (mode) {
                    "extract" -> stringResource(R.string.tools_organizer_extract_count, keptCount)
                    "organize" -> stringResource(R.string.tools_organizer_save_count, keptCount)
                    "delete" -> (pages.size - keptCount).let { pluralStringResource(R.plurals.tools_delete_pages_action, it, it) }
                    else -> stringResource(R.string.tools_organizer_save_pdf)
                },
                // Nothing to keep or extract would only end in an error; with nothing changed a tap explains politely.
                saveEnabled = !isLoading && pages.isNotEmpty() && !hardBlocked,
                onSave = {
                    when {
                        unchanged -> say(unchangedSnackbar)
                        view == "grid" -> view = "preview"
                        else -> applyNow()
                    }
                },
                // Save is the bottom button, as on every other tool page (the review step has its own there too).
                showSave = false
            )
        },
        bottomBar = {
            // The pages view only: the review step ends in its own Save button in the same place.
            if (view == "grid" && !isLoading && loadError == null) {
                OrganizerSaveBar(
                    label = organizerActionLabel(mode, keptCount, pages.size),
                    // As in the review: with nothing changed there is nothing to save, and the line above the pages says so.
                    enabled = canSave,
                    // P1: the button opens the review of the result, whose button in the same place saves it.
                    onSave = { view = "preview" },
                    removedCount = if (mode == "organize") pages.size - keptCount else 0,
                    onRestoreRemoved = { change { pages.indices.forEach { i -> if (!pages[i].selected) pages[i] = pages[i].copy(selected = true) } } }
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding).consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val low = maxHeight < 360.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            when {
                loadError != null -> Text(loadError!!, modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
                isLoading -> FileLoadingState(stringResource(R.string.tools_organizer_opening), Modifier.fillMaxSize())
                else -> Column(Modifier.fillMaxSize().centredWidth(1200.dp)) {
                    // Delete pages is a tool of its own: no switch to Arrange, Rotate or Extract. The preview has the room.
                    if (onModeChange != null && mode != "delete" && view == "grid") {
                        SegmentedChoice(
                            options = listOf(
                                "organize" to stringResource(R.string.tools_mode_arrange),
                                "rotate" to stringResource(R.string.doc_rotate),
                                "extract" to stringResource(R.string.doc_extract)
                            ),
                            selected = mode,
                            onSelect = { target ->
                                if (target != mode) {
                                    if (hasEdits) pendingMode = target else switchMode(target)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    OrganizerViewSwitch(view, { view = it }, Modifier.padding(horizontal = 16.dp).coachTarget("pages-view"))
                    ToolTour(if (mode == "delete") "delete_pages" else mode, ready = view == "grid" && !hasEdits, reveal = organizerReveal(grid, pages.size, low), items = pages.size)
                    if (view == "preview") {
                        OrganizerPreviewPane(
                            mode = mode,
                            pages = pages,
                            render = render,
                            edits = edits,
                            onRestore = { index -> change { replacePages(keepPage(pages.toList(), index, true)) } },
                            onOpen = { viewerId = it },
                            saveLabel = organizerActionLabel(mode, keptCount, pages.size),
                            saveEnabled = canSave,
                            saveReason = blockedReason,
                            reasonIsError = mode != "rotate" && keptCount == 0,
                            onSave = ::applyNow,
                            modifier = Modifier.weight(1f),
                            hint = stringResource(previewHintRes(mode)),
                            onSaveHeight = { previewSaveHeight = it }
                        )
                    } else {
                    val head = @Composable {
                    OrganizerHint(mode, extractsEverything, pages.size)
                    OrganizerOutcome(
                        mode = mode,
                        totalPages = totalPages,
                        keptCount = keptCount,
                        turnedCount = turnedCount,
                        fileSize = fileSize,
                        reason = when {
                            pages.isEmpty() -> null
                            mode != "rotate" && keptCount == 0 -> stringResource(if (mode == "extract") R.string.pages_org_pick_pages else R.string.tools_err_keep_one_page)
                            // Delete pages says how in the line above, so nothing marked yet is not shown as an error.
                            unchanged && mode != "delete" -> stringResource(if (mode == "rotate") R.string.pages_org_turn_one else R.string.orgp_unchanged_hint)
                            else -> null
                        },
                        reasonIsError = keptCount == 0
                    )
                    if (mode == "extract" || mode == "delete") {
                        // A5: quick selectors (All, Odd, Even, Custom range, Invert); "to here" is in each page's menu.
                        PageSelectorChips(
                            modifier = Modifier.coachTarget("pages-chips"),
                            pageCount = pages.size,
                            selected = chosenPages(pages, mode),
                            onSelectedChange = { chosen -> change { replacePages(withChosenPages(pages, mode, chosen)) } },
                            hint = rangeAnchor?.let { anchor -> pages.indexOfFirst { it.index == anchor } }?.takeIf { it >= 0 }
                                ?.let { stringResource(R.string.prp_anchor_hint, it + 1) }
                        )
                    } else if (mode == "rotate") {
                        // T14: Landscape pages and Odd pages (and the rest) pick the pages the bar then turns.
                        val landscape by produceState(emptySet<Int>(), session) {
                            val preview = session ?: return@produceState
                            value = withContext(Dispatchers.Default) {
                                (0 until preview.pageCount).filter { i -> preview.pageSizePoints(i)?.let { (w, h) -> w > h } == true }.toSet()
                            }
                        }
                        PageSelectorChips(
                            modifier = Modifier.coachTarget("pages-chips"),
                            pageCount = pages.size,
                            selected = picked.toSet(),
                            onSelectedChange = { chosen -> picked.clear(); picked.addAll(chosen.sorted()) },
                            extraChips = {
                                FilterChip(
                                    selected = landscape.isNotEmpty() && picked.toSet() == landscape,
                                    onClick = { picked.clear(); picked.addAll(landscape.sorted()) },
                                    enabled = landscape.isNotEmpty(),
                                    label = { Text(stringResource(R.string.prp_landscape), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("page_chip_landscape")
                                )
                            }
                        )
                    }
                    }
                    // Too low for the pages under all this (a phone on its side, half a split screen, large text): it scrolls with them.
                    if (!low) head()
                    ReorderablePageGrid(
                        items = pages,
                        key = { it.index },
                        dragEnabled = mode == "organize",
                        gridState = grid,
                        // Three pages across on a 360 dp phone (W2-D); more on wider screens.
                        columns = GridCells.Adaptive(minSize = 100.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onMove = { from, to -> pages.add(to, pages.removeAt(from)) },
                        header = if (low) ({ Column(Modifier.fillMaxWidth()) { head() } }) else null,
                        // One undo step for the whole drag, recorded when the page is picked up.
                        onDragStarted = { undoStack.add(pages.toList()); if (undoStack.size > 50) undoStack.removeAt(0) },
                        // A page picked up and put back where it was is no edit: no Undo step, no "discard changes?" on close.
                        onDragFinished = { if (!dropUnchangedUndoStep(undoStack, pages.toList())) redoStack.clear() },
                        // After the last page, an empty one that opens Insert pages (not while pages are being selected).
                        footer = if (mode != "organize" || onInsertPages == null || picked.isNotEmpty()) null else ({
                            AddMoreCell(stringResource(R.string.tools_add_pages), null, { onInsertPages(pages.filter { it.selected }.map { PageSpec(it.index, it.rotation) }) },
                                Modifier.padding(top = SELECTION_PILL_OVERHANG).coachTarget("pages-add"), enabled = keptCount > 0, aspect = 0.78f, extraHeight = 48.dp)
                        })
                    ) { item, index, dragging ->
                        // Rendered only while the card is on screen.
                        val thumbnail by produceState<Bitmap?>(initialValue = null, session, item.index) {
                            val preview = session ?: return@produceState
                            value = withContext(BackgroundWork.thumbnails) { preview.render(item.index, 360) }
                        }
                        OrganizerPageCard(
                            modifier = if (index == 0) Modifier.coachTarget("pages-first") else Modifier,
                            item = item,
                            position = index + 1,
                            thumbnail = thumbnail,
                            mode = mode,
                            isDragging = dragging,
                            picked = item.index in picked,
                            // Organise and Rotate: the order the pages were picked in. Extract: the page's place in the result.
                            pickOrder = when (mode) {
                                "extract" -> if (item.selected) pages.take(index + 1).count { it.selected } else null
                                else -> picked.indexOf(item.index).takeIf { it >= 0 }?.plus(1)
                            },
                            movedFrom = movedMap[item.index],
                            onTogglePick = if (mode == "organize" || mode == "rotate") ({ togglePick(item.index) }) else null,
                            onClick = {
                                when (mode) {
                                    // A tap opens the page large (with the controls); once pages are selected a tap selects more, and the
                                    // number under a page selects it at any time. A removed page opens its menu, which can keep it again.
                                    "organize" -> when {
                                        !item.selected -> actionPage = item
                                        picked.isNotEmpty() -> togglePick(item.index)
                                        else -> viewerId = item.index
                                    }
                                    "rotate" -> if (picked.isNotEmpty()) { togglePick(item.index) }
                                        else change { pages[index] = item.copy(rotation = turned(item.rotation, 90)) }
                                    else -> {
                                        // Positions, as numbered on the cards: Extract may start from an arranged order.
                                        val start = rangeAnchor?.let { anchor -> pages.indexOfFirst { it.index == anchor } }?.takeIf { it >= 0 }
                                        if (start == null) change { pages[index] = item.copy(selected = !item.selected) }
                                        else {
                                            if (start != index) change { replacePages(withChosenPages(pages, mode, PageSelection.toHere(chosenPages(pages, mode), start, index, pages.size))) }
                                            rangeAnchor = null
                                        }
                                    }
                                }
                            },
                            onLongClick = if (mode == "extract" || mode == "delete") ({
                                rangeAnchor = item.index
                                change { replacePages(withChosenPages(pages, mode, chosenPages(pages, mode) + index)) }
                            }) else null,
                            onPreview = { viewerId = item.index },
                            onMore = { actionPage = item },
                            onRotateLeft = { change { pages[index] = pages[index].let { it.copy(rotation = turned(it.rotation, -90)) } } }
                        )
                    }
                    if (mode == "rotate" && picked.isNotEmpty()) {
                        val pickedSet = picked.toSet()
                        OrganizerRotateBar(
                            pickedCount = pickedSet.size,
                            onLeft = { change { replacePages(turnPicked(pages, pickedSet, -90)) } },
                            onRight = { change { replacePages(turnPicked(pages, pickedSet, 90)) } },
                            onClear = { picked.clear() }
                        )
                    }
                    if (mode == "organize" && picked.isNotEmpty()) {
                        val pickedSet = picked.toSet()
                        OrganizerSelectionBar(
                            pickedCount = pickedSet.size,
                            allPicked = pickedSet.size == pages.size,
                            deleteMeansKeep = pickedAreAllRemoved(pages, pickedSet),
                            onRotate = { change { val next = rotatePicked(pages, pickedSet); pages.clear(); pages.addAll(next) } },
                            onDelete = {
                                val keep = pickedAreAllRemoved(pages, pickedSet)
                                if (!keep) haptics.delete() else haptics.select()
                                change { val next = keepPicked(pages, pickedSet, kept = keep); pages.clear(); pages.addAll(next) }
                                picked.clear()
                            },
                            // Extract's own screen, with these pages ticked, asks for the last confirmation.
                            onExtract = onModeChange?.let { switchTo ->
                                {
                                    val next = pickedForExtract(pages, pickedSet)
                                    pages.clear(); pages.addAll(next)
                                    undoStack.clear()
                                    redoStack.clear()
                                    picked.clear()
                                    switchTo("extract")
                                }
                            },
                            onMoveToStart = { change { val next = movePicked(pages, picked.toList(), toStart = true); pages.clear(); pages.addAll(next) } },
                            onMoveToEnd = { change { val next = movePicked(pages, picked.toList(), toStart = false); pages.clear(); pages.addAll(next) } },
                            onSelectAll = { picked.clear(); picked.addAll(pages.map { it.index }) },
                            onClear = { picked.clear() }
                        )
                    }
                    }
                }
            }
            actionPage?.let { target ->
                val index = pages.indexOfFirst { it.index == target.index }
                if (index >= 0) {
                    val current = pages[index]
                    PageActionsSheet(
                        title = stringResource(R.string.tools_page_number, index + 1),
                        subtitle = stringResource(R.string.tools_page_position, index + 1, pages.size),
                        onDismiss = { actionPage = null },
                        actions = listOf(
                            PageAction(Icons.Default.VerticalAlignTop, stringResource(R.string.tools_page_move_start), index > 0) { change { pages.add(0, pages.removeAt(index)) } },
                            PageAction(Icons.Default.KeyboardArrowUp, stringResource(R.string.tools_page_move_earlier), index > 0) { change { pages.add(index - 1, pages.removeAt(index)) } },
                            PageAction(Icons.Default.KeyboardArrowDown, stringResource(R.string.tools_page_move_later), index < pages.lastIndex) { change { pages.add(index + 1, pages.removeAt(index)) } },
                            PageAction(Icons.Default.VerticalAlignBottom, stringResource(R.string.tools_page_move_end), index < pages.lastIndex) { change { pages.add(pages.removeAt(index)) } },
                            PageAction(Icons.AutoMirrored.Filled.RotateLeft, stringResource(R.string.prp_rotate_left)) { change { pages[index] = current.copy(rotation = turned(current.rotation, -90)) } },
                            PageAction(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.prp_rotate_right)) { change { pages[index] = current.copy(rotation = turned(current.rotation, 90)) } },
                            PageAction(Icons.Default.Fullscreen, stringResource(R.string.tools_page_view)) { viewerId = current.index },
                            if (current.selected) PageAction(Icons.Default.Delete, stringResource(R.string.tools_page_remove), destructive = true) { change { pages[index] = current.copy(selected = false) } }
                            else PageAction(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.tools_page_keep)) { change { pages[index] = current.copy(selected = true) } }
                        )
                    )
                }
            }
            viewerId?.let { id ->
                OrganizerPageViewer(result = resultOf(mode, pages), startIndex = id, render = render, edits = edits, onDismiss = { viewerId = null })
            }
        }
    }
}

/**
 * The line under the mode switch: what saving will make (pages now → pages after, how many turned, about how big),
 * or, in the error colour, why saving is not offered yet.
 */
@Composable
internal fun OrganizerOutcome(mode: String, totalPages: Int, keptCount: Int, turnedCount: Int, fileSize: Long, reason: String?, reasonIsError: Boolean = true) {
    val context = LocalContext.current
    val after = if (mode == "rotate") totalPages else keptCount
    val text = reason ?: buildString {
        // W2-D: "7 of 8 pages kept" where pages are kept or removed; Rotate and Extract keep the "8 pages → 8 pages" form.
        if (mode == "organize" || mode == "delete") append(pluralStringResource(R.plurals.ux3_org_kept_summary, totalPages, after, totalPages))
        else append(
            stringResource(
                R.string.pages_org_outcome,
                pluralStringResource(R.plurals.pdf_outcome_pages, totalPages, totalPages),
                pluralStringResource(R.plurals.pdf_outcome_pages, after, after)
            )
        )
        if (turnedCount > 0) append(" · ").append(pluralStringResource(R.plurals.pages_org_turned, turnedCount, turnedCount))
        // Pages kept carry about their share of the file; turning a page changes nothing in its size.
        val bytes = shareOf(fileSize, after, totalPages)
        if (bytes != null) append(" · ").append(stringResource(R.string.img_tool_about, formatBytes(context, bytes)))
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (reason != null && reasonIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/** The line over the pages that says how this mode works, or that Extract has every page ticked. */
@Composable
internal fun OrganizerHint(mode: String, extractsEverything: Boolean, pageCount: Int = Int.MAX_VALUE) {
    when {
        extractsEverything -> OrganizerBanner(stringResource(R.string.tools_extract_all_selected), warning = true)
        mode == "organize" && pageCount == 1 -> OrganizerBanner(stringResource(R.string.tools_org_one_hint), warning = false)
        mode == "organize" -> ReorderHintBanner(stringResource(R.string.ux3_org_hint), DragHintLayout.Grid)
        mode == "extract" -> OrganizerBanner(stringResource(R.string.tools_organizer_extract_title), warning = false)
        mode == "delete" -> OrganizerBanner(stringResource(R.string.tools_delete_pages_hint), warning = false)
        // Rotate pages said nothing about how to use it (design review 2026-12-16).
        mode == "rotate" -> OrganizerBanner(stringResource(R.string.tools_organizer_rotate_hint), warning = false)
    }
}

/** Where the tour finds the first page, the empty one after the last and the page chips: on a [low] window the grid starts with the chips. */
private fun organizerReveal(grid: LazyGridState, pageCount: Int, low: Boolean): Map<String, suspend () -> Unit> {
    val before = if (low) 1 else 0
    return mapOf(
        "pages-add" to { grid.scrollToItem(pageCount + before) },
        "pages-first" to { grid.scrollToItem(before) },
        "pages-chips" to { if (low) grid.scrollToItem(0) }
    )
}
