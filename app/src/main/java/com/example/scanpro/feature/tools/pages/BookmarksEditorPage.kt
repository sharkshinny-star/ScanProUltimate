package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.getValue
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
import com.example.scanpro.imaging.PdfBookmarkTools.Bookmark

/** What the Bookmarks editor page asks of its holder; [BookmarksEditorViewModel.actions] wires it to the view model. */
internal class BookmarksEditorActions(
    val select: (Int) -> Unit = {},
    val add: (title: String, page: Int) -> Unit = { _, _ -> },
    val update: (index: Int, title: String, page: Int) -> Unit = { _, _, _ -> },
    /** A new title for a bookmark that leads outside the file; where it leads is kept. */
    val rename: (index: Int, title: String) -> Unit = { _, _ -> },
    val moveUp: () -> Unit = {},
    val moveDown: () -> Unit = {},
    val indent: () -> Unit = {},
    val outdent: () -> Unit = {},
    val delete: () -> Unit = {},
    val suggest: () -> Unit = {},
    val dismissSuggestions: () -> Unit = {},
    val applySuggestions: (kept: List<Bookmark>, replace: Boolean) -> Unit = { _, _ -> }
)

internal fun BookmarksEditorViewModel.actions() = BookmarksEditorActions(
    select = ::select, add = ::add, update = ::update, rename = ::rename, moveUp = ::moveUp, moveDown = ::moveDown, indent = ::indent,
    outdent = ::outdent, delete = ::delete, suggest = ::suggestHeadings, dismissSuggestions = ::dismissSuggestions,
    applySuggestions = ::applySuggestions
)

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
    val ready = !state.loading && !state.failed
    // Close and Back ask first once something was changed, as Annotate and Fill scanned form do.
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val close: () -> Unit = { if (state.edited) askDiscard = true else onDismiss() }
    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text(stringResource(R.string.bookmarks_discard_title)) },
            text = { Text(stringResource(R.string.bookmarks_discard_body)) },
            confirmButton = { TextButton(onClick = { askDiscard = false; onDismiss() }) { Text(stringResource(R.string.annotate_discard)) } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text(stringResource(R.string.annotate_keep_editing)) } }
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
            state.loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.requiredSize(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.bookmarks_loading), style = MaterialTheme.typography.bodyMedium)
            }
            state.failed -> Text(stringResource(R.string.bookmarks_failed), color = MaterialTheme.colorScheme.error)
            else -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { editing = NEW_BOOKMARK }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.bookmarks_add), maxLines = 2)
                    }
                    OutlinedButton(onClick = actions.suggest, enabled = !state.suggesting, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        if (state.suggesting) CircularProgressIndicator(Modifier.requiredSize(16.dp), strokeWidth = 2.dp)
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
                                    BookmarkRow(b, selected = i == state.selected, onClick = { actions.select(i) })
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

@Composable
private fun BookmarkRow(bookmark: Bookmark, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp + 18.dp * bookmark.level.coerceAtMost(6), end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
    }
}

/** The selected bookmark's tools, in one row of fixed-size buttons under it. */
@Composable
private fun BookmarkTools(state: BookmarksUiState, index: Int, actions: BookmarksEditorActions, onEdit: () -> Unit) {
    val list = state.bookmarks
    val level = list[index].level
    val canUp = (index - 1 downTo 0).firstOrNull { list[it].level <= level }?.let { list[it].level == level } ?: false
    val end = com.example.scanpro.imaging.PdfBookmarkTools.subtreeEnd(list, index)
    val canDown = end < list.size && list[end].level == level
    Row(
        Modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolIcon(Icons.Default.Edit, stringResource(R.string.bookmarks_edit), true, onEdit)
        ToolIcon(Icons.Default.ArrowUpward, stringResource(R.string.bookmarks_move_up), canUp, actions.moveUp)
        ToolIcon(Icons.Default.ArrowDownward, stringResource(R.string.bookmarks_move_down), canDown, actions.moveDown)
        ToolIcon(Icons.AutoMirrored.Filled.FormatIndentDecrease, stringResource(R.string.bookmarks_outdent),
            com.example.scanpro.imaging.PdfBookmarkTools.canOutdent(list, index), actions.outdent)
        ToolIcon(Icons.AutoMirrored.Filled.FormatIndentIncrease, stringResource(R.string.bookmarks_indent),
            com.example.scanpro.imaging.PdfBookmarkTools.canIndent(list, index), actions.indent)
        ToolIcon(Icons.Default.Delete, stringResource(R.string.bookmarks_delete), true, actions.delete)
    }
}

@Composable
private fun ToolIcon(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.requiredSize(48.dp)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
    }
}

/** Title and page of a new or existing bookmark; the page must be one of the file's. */
@Composable
private fun BookmarkEditDialog(
    isNew: Boolean,
    initialTitle: String,
    /** Null for a bookmark that leads outside the file: an empty page then keeps where it leads. */
    initialPage: Int?,
    pageCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (title: String, page: Int?) -> Unit
) {
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var pageText by rememberSaveable { mutableStateOf(initialPage?.toString().orEmpty()) }
    val page = pageText.trim().toIntOrNull()
    val keepsLink = initialPage == null && !isNew && pageText.isBlank()
    val pageOk = keepsLink || (page != null && page in 1..maxOf(1, pageCount))
    val ok = title.isNotBlank() && pageOk
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.bookmarks_new_title else R.string.bookmarks_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BookmarkEditFields(title, { title = it.take(300) }, pageText, { pageText = it.filter(Char::isDigit).take(6) }, pageOk, pageCount)
                if (initialPage == null && !isNew) {
                    Text(stringResource(R.string.bookmarks_keeps_link), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (ok) onConfirm(title, if (keepsLink) null else page) }, enabled = ok) { Text(stringResource(R.string.common_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

private val KeptHeadingsSaver = androidx.compose.runtime.saveable.listSaver<Set<Int>, Int>(save = { it.toList() }, restore = { it.toSet() })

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
        },
        dismissButton = if (found.isEmpty()) null else ({ TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } })
    )
}

/** The edit dialog's two fields, each one line high; a page outside 1..[pageCount] shows why. */
@Composable
internal fun BookmarkEditFields(
    title: String,
    onTitle: (String) -> Unit,
    pageText: String,
    onPage: (String) -> Unit,
    pageOk: Boolean,
    pageCount: Int
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = onTitle,
            label = { Text(stringResource(R.string.bookmarks_title_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = pageText,
            onValueChange = onPage,
            label = { Text(stringResource(R.string.bookmarks_page_label, maxOf(1, pageCount))) },
            singleLine = true,
            isError = !pageOk,
            supportingText = if (pageOk) null else ({ Text(stringResource(R.string.bookmarks_page_invalid, maxOf(1, pageCount))) }),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
