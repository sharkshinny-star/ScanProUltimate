package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.scanpro.core.ui.PageThumbStrip
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.UnsavedChangesSheet
import com.example.scanpro.imaging.PdfBookmarkTools.Bookmark
import com.example.scanpro.core.designsystem.scenes.TaskRing
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import androidx.compose.runtime.saveable.listSaver
import com.example.scanpro.imaging.PdfBookmarkTools

/** What the Bookmarks editor page asks of its holder; [BookmarksEditorViewModel.actions] wires it to the view model. */
internal class BookmarksEditorActions(
    val select: (Int) -> Unit = {},
    val add: (title: String, page: Int) -> Unit = { _, _ -> },
    val update: (index: Int, title: String, page: Int) -> Unit = { _, _, _ -> },
    /** A new title for a bookmark that leads outside the file; where it leads is kept. */
    val rename: (index: Int, title: String) -> Unit = { _, _ -> },
    val moveUp: () -> Unit = {},
    val moveDown: () -> Unit = {},
    /** A dragged row: its index, rows moved (negative is up) and levels indented (negative is out). */
    val drag: (index: Int, rows: Int, indentSteps: Int) -> Unit = { _, _, _ -> },
    val indent: () -> Unit = {},
    val outdent: () -> Unit = {},
    val delete: () -> Unit = {},
    val suggest: () -> Unit = {},
    val dismissSuggestions: () -> Unit = {},
    val applySuggestions: (kept: List<Bookmark>, replace: Boolean) -> Unit = { _, _ -> }
)

internal fun BookmarksEditorViewModel.actions() = BookmarksEditorActions(
    select = ::select, add = ::add, update = ::update, rename = ::rename, moveUp = ::moveUp, moveDown = ::moveDown, drag = ::drag, indent = ::indent,
    outdent = ::outdent, delete = ::delete, suggest = ::suggestHeadings, dismissSuggestions = ::dismissSuggestions,
    applySuggestions = ::applySuggestions
)

/** What a drag on a bookmark's handle does: whole rows up or down among its siblings, then levels in or out. Pure, for tests. */
internal object BookmarkDrag {
    fun apply(list: List<Bookmark>, index: Int, rows: Int, indentSteps: Int): Pair<List<Bookmark>, Int> {
        var current = list
        var at = index
        repeat(kotlin.math.abs(rows)) {
            val (next, moved) = if (rows > 0) PdfBookmarkTools.moveDown(current, at) else PdfBookmarkTools.moveUp(current, at)
            current = next; at = moved
        }
        repeat(kotlin.math.abs(indentSteps)) {
            current = if (indentSteps > 0) PdfBookmarkTools.indent(current, at) else PdfBookmarkTools.outdent(current, at)
        }
        return current to at
    }

    /** Rows and levels a drag of ([dx], [dy]) pixels means, for rows [rowPx] high and levels [levelPx] wide. */
    fun steps(dx: Float, dy: Float, rowPx: Float, levelPx: Float): Pair<Int, Int> =
        if (rowPx <= 0f || levelPx <= 0f) 0 to 0 else Math.round(dy / rowPx) to Math.round(dx / levelPx)
}

/** Which bookmark the edit dialog is for: -1 adds a new one. */
private const val NEW_BOOKMARK = -1

/**
 * Bookmarks editor (N5): the PDF's bookmarks as an indented list. Tapping one selects it and shows its tools (edit,
 * move up or down, nest or un-nest, delete); "Build from headings" suggests a table of contents for review. Save
 * writes a copy with the new bookmarks; nothing else in the file changes.
 */
@Composable
internal fun BookmarksEditorPage(
    state: BookmarksUiState,
    actions: BookmarksEditorActions,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    // The bookmark being edited (or NEW_BOOKMARK), null while the dialog is closed.
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    // One reader for the row thumbnails and the page chooser (null while it opens, or if the file cannot be drawn).
    val session by rememberPdfPreviewSession(state.uri)
    val ready = !state.loading && !state.failed
    // Close and Back ask first once something was changed, as Annotate and Fill scanned form do.
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val close: () -> Unit = { if (state.edited) askDiscard = true else onDismiss() }
    if (askDiscard) {
        UnsavedChangesSheet(
            title = stringResource(R.string.bookmarks_discard_title),
            body = stringResource(R.string.bookmarks_discard_body),
            onDiscard = { askDiscard = false; onDismiss() },
            onKeepEditing = { askDiscard = false }
        )
    }
    ToolPage(
        title = stringResource(R.string.tools_card_bookmarks),
        onClose = close,
        actionLabel = stringResource(R.string.bookmarks_save),
        actionIcon = Icons.Default.Bookmarks,
        onAction = onSave,
        actionEnabled = ready && state.edited,
        actionSupport = if (ready && !state.edited) stringResource(R.string.bookmarks_no_changes) else null,
        demoToolId = "bookmarks",
        about = stringResource(R.string.hint_tool_bookmarks)
    ) {
        when {
            state.loading -> ScanProLoading(loading = true, kind = LoadingKind.Inline, modifier = Modifier.align(Alignment.CenterHorizontally), label = stringResource(R.string.bookmarks_loading), size = 20.dp)
            state.failed -> Text(stringResource(R.string.bookmarks_failed), color = MaterialTheme.colorScheme.error)
            else -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { editing = NEW_BOOKMARK }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.bookmarks_add), maxLines = 2)
                    }
                    OutlinedButton(onClick = actions.suggest, enabled = !state.suggesting, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        if (state.suggesting) TaskRing(Modifier.requiredSize(16.dp), size = 16.dp)
                        else Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (state.suggesting) R.string.bookmarks_finding else R.string.bookmarks_from_headings), maxLines = 2)
                    }
                }
                if (state.bookmarks.isEmpty()) {
                    ToolHint(stringResource(R.string.bookmarks_empty))
                } else {
                    ToolSection(stringResource(R.string.bookmarks_list_title)) {
                        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column {
                                state.bookmarks.forEachIndexed { i, b ->
                                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    BookmarkRow(b, session, selected = i == state.selected, onClick = { actions.select(i) }, onDrag = { rows, levels -> actions.drag(i, rows, levels) })
                                    if (i == state.selected) BookmarkTools(state, i, actions, onEdit = { editing = i })
                                }
                            }
                        }
                    }
                }
                ToolHint(stringResource(R.string.bookmarks_body))
            }
        }
    }

    editing?.let { index ->
        val existing = state.bookmarks.getOrNull(index)
        // A new bookmark opens the selected one's page, so "add" lands next to where the reader is working.
        val startPage = existing?.page ?: state.bookmarks.getOrNull(state.selected)?.page ?: 0
        // A bookmark that opens a web page or another file has no page here: its page stays empty, and saving without
        // one keeps that link (review of F303: it used to become "go to page 1").
        val leadsOutside = existing != null && existing.page < 0
        BookmarkEditDialog(
            isNew = existing == null,
            initialTitle = existing?.title.orEmpty(),
            initialPage = if (leadsOutside) null else startPage.coerceAtLeast(0) + 1,
            pageCount = state.pageCount,
            session = session,
            onDismiss = { editing = null },
            onConfirm = { title, page ->
                editing = null
                when {
                    existing == null -> actions.add(title, (page ?: 1) - 1)
                    page == null -> actions.rename(index, title)
                    else -> actions.update(index, title, page - 1)
                }
            }
        )
    }

    state.suggestions?.let { found ->
        HeadingsReviewDialog(found, hasBookmarks = state.bookmarks.isNotEmpty(), onDismiss = actions.dismissSuggestions, onApply = actions.applySuggestions)
    }
}

/** A small picture of the page a bookmark leads to; empty while it is drawn or when it leads outside the file. */
@Composable
private fun BookmarkThumb(session: PdfPreviewSession?, page: Int) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, session, page) {
        value = if (session == null || page < 0) null else withContext(Dispatchers.IO) { runCatching { session.render(page, 96) }.getOrNull() }
    }
    Box(Modifier.requiredSize(width = 30.dp, height = 40.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun BookmarkRow(bookmark: Bookmark, session: PdfPreviewSession?, selected: Boolean, onClick: () -> Unit, onDrag: (rows: Int, indentSteps: Int) -> Unit) {
    val density = LocalDensity.current
    val rowPx = with(density) { 56.dp.toPx() }
    val levelPx = with(density) { 24.dp.toPx() }
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .graphicsLayer { translationX = dx; translationY = dy }
            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp + 18.dp * bookmark.level.coerceAtMost(6), end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookmarkThumb(session, bookmark.page)
        Spacer(Modifier.width(10.dp))
        Text(
            bookmark.title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bookmark.level == 0 || bookmark.bold) FontWeight.Medium else FontWeight.Normal,
            fontStyle = if (bookmark.italic) FontStyle.Italic else FontStyle.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (bookmark.page >= 0) stringResource(R.string.bookmarks_page, bookmark.page + 1) else stringResource(R.string.bookmarks_no_page),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        // Drag up or down to reorder among its siblings, right or left to nest or un-nest; the labelled buttons below do the same.
        val dragLabel = stringResource(R.string.r7_bm_drag)
        Box(
            Modifier
                .requiredSize(48.dp)
                .semantics { contentDescription = dragLabel }
                .pointerInput(bookmark) {
                    detectDragGestures(
                        onDragStart = { dx = 0f; dy = 0f },
                        onDrag = { change, amount -> change.consume(); dx += amount.x; dy += amount.y },
                        onDragEnd = {
                            val (rows, levels) = BookmarkDrag.steps(dx, dy, rowPx, levelPx)
                            dx = 0f; dy = 0f
                            if (rows != 0 || levels != 0) onDrag(rows, levels)
                        },
                        onDragCancel = { dx = 0f; dy = 0f }
                    )
                },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Default.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp)) }
    }
}

/** The selected bookmark's tools: labelled buttons that wrap onto as many lines as the width needs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookmarkTools(state: BookmarksUiState, index: Int, actions: BookmarksEditorActions, onEdit: () -> Unit) {
    val list = state.bookmarks
    val level = list[index].level
    val canUp = (index - 1 downTo 0).firstOrNull { list[it].level <= level }?.let { list[it].level == level } ?: false
    val end = PdfBookmarkTools.subtreeEnd(list, index)
    val canDown = end < list.size && list[end].level == level
    FlowRow(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        ToolAction(Icons.Default.Edit, R.string.r7_bm_act_edit, R.string.bookmarks_edit, true, onEdit)
        ToolAction(Icons.Default.ArrowUpward, R.string.r7_bm_act_up, R.string.bookmarks_move_up, canUp, actions.moveUp)
        ToolAction(Icons.Default.ArrowDownward, R.string.r7_bm_act_down, R.string.bookmarks_move_down, canDown, actions.moveDown)
        ToolAction(Icons.AutoMirrored.Filled.FormatIndentDecrease, R.string.r7_bm_act_out, R.string.bookmarks_outdent,
            PdfBookmarkTools.canOutdent(list, index), actions.outdent)
        ToolAction(Icons.AutoMirrored.Filled.FormatIndentIncrease, R.string.r7_bm_act_nest, R.string.bookmarks_indent,
            PdfBookmarkTools.canIndent(list, index), actions.indent)
        ToolAction(Icons.Default.Delete, R.string.r7_bm_act_delete, R.string.bookmarks_delete, true, actions.delete)
    }
}

/** An icon with a visible word (the full sentence stays as the spoken label), at least 48 dp high. */
@Composable
private fun ToolAction(icon: ImageVector, @androidx.annotation.StringRes label: Int, @androidx.annotation.StringRes spoken: Int, enabled: Boolean, onClick: () -> Unit) {
    val description = stringResource(spoken)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description }
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(stringResource(label), maxLines = 1)
    }
}

/** Title and target page of a new or existing bookmark; the page is chosen from the file's own pages, not typed. */
@Composable
private fun BookmarkEditDialog(
    isNew: Boolean,
    initialTitle: String,
    /** Null for a bookmark that leads outside the file: leaving the page alone then keeps where it leads. */
    initialPage: Int?,
    pageCount: Int,
    session: PdfPreviewSession?,
    onDismiss: () -> Unit,
    onConfirm: (title: String, page: Int?) -> Unit
) {
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    // 1-based as shown; 0 means "not chosen" (a link that leaves the file).
    var page by rememberSaveable { mutableStateOf(initialPage ?: 0) }
    val keepsLink = initialPage == null && !isNew && page == 0
    val pageOk = keepsLink || page in 1..maxOf(1, pageCount)
    val ok = title.isNotBlank() && pageOk
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.bookmarks_new_title else R.string.bookmarks_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BookmarkEditFields(title, { title = it.take(300) }, page, pageCount, session, { page = it }, thisPage = initialPage)
                if (initialPage == null && !isNew) {
                    Text(stringResource(R.string.bookmarks_keeps_link), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (ok) onConfirm(title, if (keepsLink) null else page) }, enabled = ok) { Text(stringResource(R.string.common_save)) } }
    )
}

private val KeptHeadingsSaver = listSaver<Set<Int>, Int>(save = { it.toList() }, restore = { it.toSet() })

/** The headings found, each with a tick box; the kept ones replace the list or go after it. */
@Composable
private fun HeadingsReviewDialog(
    found: List<Bookmark>,
    hasBookmarks: Boolean,
    onDismiss: () -> Unit,
    onApply: (List<Bookmark>, Boolean) -> Unit
) {
    // Kept through a screen turn (review of F303: turning the phone ticked every heading again).
    var kept by rememberSaveable(found, stateSaver = KeptHeadingsSaver) { mutableStateOf(found.indices.toSet()) }
    var replace by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookmarks_headings_title)) },
        text = {
            if (found.isEmpty()) {
                Text(stringResource(R.string.bookmarks_headings_none))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.bookmarks_headings_body), style = MaterialTheme.typography.bodyMedium)
                    Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                        found.forEachIndexed { i, b ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .toggleable(value = i in kept, role = Role.Checkbox, onValueChange = { on -> kept = if (on) kept + i else kept - i })
                                    .padding(start = 14.dp * b.level),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = i in kept, onCheckedChange = null, modifier = Modifier.requiredSize(40.dp))
                                Text(b.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                    fontWeight = if (b.level == 0) FontWeight.Medium else FontWeight.Normal)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.bookmarks_page, b.page + 1), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                    if (hasBookmarks) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).toggleable(value = replace, role = Role.Checkbox, onValueChange = { replace = it }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = replace, onCheckedChange = null, modifier = Modifier.requiredSize(40.dp))
                            Text(stringResource(R.string.bookmarks_headings_replace), modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (found.isEmpty()) TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
            else TextButton(onClick = { onApply(found.filterIndexed { i, _ -> i in kept }, replace || !hasBookmarks) }, enabled = kept.isNotEmpty()) {
                Text(pluralStringResource(R.plurals.bookmarks_headings_use, kept.size, kept.size))
            }
        }
    )
}

/**
 * The edit dialog's fields: the title (one line) and the target page chosen on a strip of page pictures, with a
 * "This page" button that goes back to the page the bookmark already leads to. [page] is 1-based; 0 means none yet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookmarkEditFields(
    title: String,
    onTitle: (String) -> Unit,
    page: Int,
    pageCount: Int,
    session: PdfPreviewSession?,
    onPage: (Int) -> Unit,
    thisPage: Int? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = onTitle,
            label = { Text(stringResource(R.string.bookmarks_title_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            if (page in 1..maxOf(1, pageCount)) stringResource(R.string.r7_bm_goes_to, page, maxOf(1, pageCount)) else stringResource(R.string.r7_bm_choose_page),
            style = MaterialTheme.typography.titleSmall
        )
        if (thisPage != null && thisPage != page) {
            AssistChip(onClick = { onPage(thisPage) }, label = { Text(stringResource(R.string.r7_bm_this_page, thisPage)) })
        }
        PageThumbStrip(
            pageCount = maxOf(1, pageCount),
            currentPage = (page - 1).coerceAtLeast(0),
            onJump = { onPage(it + 1) },
            cacheKey = session,
            thumbnail = { i -> session?.render(i, 96) },
            floating = false,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
