package com.example.scanpro.feature.trash

import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.core.ui.rowMotion

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import com.example.scanpro.core.designsystem.FileNameText
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.ui.EmptyAction
import com.example.scanpro.core.ui.EmptyArt
import com.example.scanpro.core.ui.EmptyState
import com.example.scanpro.core.designsystem.ConfirmDialog
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.THUMBNAIL_SMALL
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.core.ui.formatTrashCountdown
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.DEFAULT_TRASH_RETENTION_DAYS
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.core.designsystem.cappedFontScale
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.TopAppBarDefaults

private enum class TrashSortOption(@StringRes val label: Int) {
    EXPIRY(R.string.trash_sort_expiry),
    DATE(R.string.trash_sort_date),
    NAME(R.string.trash_sort_name),
    SIZE(R.string.trash_sort_size)
}

@Composable
fun TrashRoute(
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    viewModel: TrashViewModel = hiltViewModel()
) {
    val listing by viewModel.listing.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val retentionDays by viewModel.retentionDays.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    TrashScreen(
        documents = listing.documents,
        documentsLoaded = listing.loaded,
        busy = busy,
        retentionDays = retentionDays,
        onRestoreAll = viewModel::restoreAll,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onRestore = viewModel::restore,
        onDeleteForever = viewModel::deleteForever,
        onEmptyTrash = viewModel::emptyTrash,
        files = files.entries,
        filesLoaded = files.loaded,
        onRestoreFile = viewModel::restoreFile,
        onDeleteFile = viewModel::deleteFileForever
    )
}

/** Test tag prefix of a trashed document's row; the document id follows. */
internal const val TRASH_ROW_TAG_PREFIX = "trash_row_"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrashScreen(
    documents: List<DocumentSummary>,
    busy: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    retentionDays: Int = DEFAULT_TRASH_RETENTION_DAYS,
    onRestoreAll: () -> Unit = {},
    /** Earlier versions of files kept by "Replace the original" (plan A3). */
    files: List<FileRecycleBin.Entry> = emptyList(),
    onRestoreFile: (FileRecycleBin.Entry) -> Unit = {},
    onDeleteFile: (FileRecycleBin.Entry) -> Unit = {},
    /** False while [documents] is empty only because the bin has not been read yet: open dialogs then wait for it. */
    documentsLoaded: Boolean = true,
    /** The same for [files]. */
    filesLoaded: Boolean = true
) {
    var deleteFileId by rememberSaveable { mutableStateOf<String?>(null) }
    var sortOption by rememberSaveable { mutableStateOf(TrashSortOption.EXPIRY) }
    var showEmptyDialog by rememberSaveable { mutableStateOf(false) }
    var deleteSingleDocId by rememberSaveable { mutableStateOf<String?>(null) }
    // H8: tapping a row shows the document read-only (cover, name, details) with Restore and Delete forever.
    var viewingDocId by rememberSaveable { mutableStateOf<String?>(null) }
    var topMenuExpanded by rememberSaveable { mutableStateOf(false) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        // The countdown reads in days and hours; once a minute keeps it honest without redrawing every second.
        while (true) {
            delay(60.seconds)
            nowMs = System.currentTimeMillis()
        }
    }

    val sortedDocuments = remember(documents, sortOption) {
        when (sortOption) {
            // Soonest to expire first: the same order as oldest in the bin first.
            TrashSortOption.EXPIRY -> documents.sortedBy { it.trashedAt }
            TrashSortOption.DATE -> documents.sortedByDescending { it.trashedAt }
            TrashSortOption.NAME -> documents.sortedBy { it.title.lowercase() }
            TrashSortOption.SIZE -> documents.sortedByDescending { it.sizeBytes }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(stringResource(R.string.trash_title), style = MaterialTheme.typography.titleLarge.cappedFontScale(), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (documents.isNotEmpty() || files.isNotEmpty()) {
                        Box {
                            IconButton(onClick = { topMenuExpanded = true }, enabled = !busy) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.trash_cd_more_actions))
                            }
                            DropdownMenu(
                                expanded = topMenuExpanded,
                                onDismissRequest = { topMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.trash_empty_action), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        topMenuExpanded = false
                                        showEmptyDialog = true
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (documents.isEmpty() && files.isEmpty()) {
            // The shared empty screen: the bin, one sentence (how long deleted scans are kept) and the way back.
            EmptyState(
                art = EmptyArt.BIN,
                title = stringResource(R.string.trash_empty_state_title),
                hint = pluralStringResource(R.plurals.trash_empty_state_body, retentionDays, retentionDays),
                primary = EmptyAction(stringResource(R.string.r5e_bin_back), onBack, tag = TRASH_EMPTY_BACK_TAG),
                modifier = Modifier.padding(padding).consumeWindowInsets(padding)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding).consumeWindowInsets(padding)
                    .centredWidth()
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            pluralStringResource(R.plurals.trash_retention_notice, retentionDays, retentionDays),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                // "Restore all" sits under the notice with full width; "Empty" moved into the top bar's ⋮ menu (R18).
                if (documents.isNotEmpty()) OutlinedButton(
                    enabled = !busy,
                    onClick = onRestoreAll,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.trash_restore_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                // Sorting two or three documents is noise; the chips come once the list is longer than a screen shows.
                if (documents.size > TRASH_SORT_FROM) LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    items(TrashSortOption.entries, key = { it.name }, contentType = { "trash_sort_chip" }) { option ->
                        FilterChip(
                            selected = sortOption == option,
                            onClick = { sortOption = option },
                            label = { Text(stringResource(option.label)) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = sortOption == option,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                selectedBorderColor = androidx.compose.ui.graphics.Color.Transparent
                            )
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (files.isNotEmpty()) {
                        item(key = "files_title", contentType = "trash_files_title") {
                            Text(stringResource(R.string.trash_files_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                        }
                        items(files, key = { "file_" + it.id }, contentType = { "trash_file" }) { entry ->
                            TrashFileRow(entry, retentionDays, nowMs, busy, onRestore = { onRestoreFile(entry) }, onDelete = { deleteFileId = entry.id }, modifier = rowMotion())
                        }
                    }
                    items(sortedDocuments, key = { it.id }, contentType = { "trash_item" }) { doc ->
                        val restoreBelow = LocalDensity.current.fontScale > 1.3f
                        Surface(
                            // A restored or deleted document fades out while the others close the gap (F146).
                            // Tapping the row opens the same Restore / Delete permanently menu as the three-dot button.
                            modifier = rowMotion()
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(enabled = !busy, onClickLabel = stringResource(R.string.trash_view_label), role = Role.Button) {
                                    viewingDocId = doc.id
                                }
                                .testTag(TRASH_ROW_TAG_PREFIX + doc.id),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    shadowElevation = 3.dp
                                ) {
                                    PageThumbnail(
                                        doc.coverPath,
                                        Modifier.size(width = 50.dp, height = 66.dp),
                                        THUMBNAIL_SMALL,
                                        version = doc.updatedAt,
                                        shape = RoundedCornerShape(8.dp),
                                        background = androidx.compose.ui.graphics.Color.Transparent
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    FileNameText(doc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(3.dp))
                                    val pagesLabel = pluralStringResource(R.plurals.trash_pages, doc.pageCount, doc.pageCount)
                                    Text(stringResource(R.string.trash_doc_meta, pagesLabel, formatBytes(LocalContext.current, doc.sizeBytes)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(6.dp))
                                    val (countdownText, isUrgent) = formatTrashCountdown(LocalContext.current, doc.trashedAt, nowMs, retentionDays)
                                    // Time left as a small pill; it turns to the error colour in the last day.
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isUrgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        val countdownColor = if (isUrgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(12.dp), tint = countdownColor)
                                            Spacer(Modifier.width(4.dp))
                                            Text(countdownText, style = MaterialTheme.typography.labelSmall, color = countdownColor, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    // At a large text size the button goes under the details, so the name keeps the row's width.
                                    if (restoreBelow) RestoreButton(doc, busy, onRestore)
                                }
                                // Restore is one tap, on the row itself (UX audit 2026-12-19, item 14): it used to be two taps
                                // into a ⋮ menu. Delete forever stays behind a tap on the row, which asks again.
                                if (!restoreBelow) RestoreButton(doc, busy, onRestore)
                            }
                        }
                    }
                }
            }
        }
    }

    deleteFileId?.let { id ->
        val entry = files.firstOrNull { it.id == id }
        if (entry == null) { if (filesLoaded) deleteFileId = null } else AlertDialog(
            onDismissRequest = { deleteFileId = null },
            title = { Text(entry.name) },
            text = { Text(stringResource(R.string.trash_file_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = { deleteFileId = null; onDeleteFile(entry) }) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteFileId = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    viewingDocId?.let { id ->
        val doc = documents.firstOrNull { it.id == id }
        if (doc == null) { if (documentsLoaded) viewingDocId = null } else TrashDocDialog(
            doc = doc,
            retentionDays = retentionDays,
            nowMs = nowMs,
            onClose = { viewingDocId = null },
            onRestore = { viewingDocId = null; onRestore(doc.id) },
            onDelete = { viewingDocId = null; deleteSingleDocId = doc.id }
        )
    }

    deleteSingleDocId?.let { id ->
        // A document that left the list (its folder was re-locked while the dialog stayed open) closes the dialog, as
        // the viewing dialog above does: a nameless confirm must never delete a document the user can no longer see.
        // After a restart the list starts empty; the question is kept, not shown, until the list has loaded (R379).
        val doc = documents.firstOrNull { it.id == id }
        if (doc == null) { if (documentsLoaded) deleteSingleDocId = null } else androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteSingleDocId = null },
            title = { Text(stringResource(R.string.trash_delete_dialog_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TrashDocHeader(doc)
                    // The action cannot be undone and the list may hold several similar scans, so the name and cover show.
                    Text(stringResource(R.string.trash_delete_dialog_message), style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { deleteSingleDocId = null; onDeleteForever(id) }) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deleteSingleDocId = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    if (showEmptyDialog) {
        ConfirmDialog(
            title = stringResource(R.string.trash_empty_dialog_title),
            // How many documents go (R230): "Every document" alone did not say whether that was 2 or 200.
            // Emptying also deletes every earlier file version (FileRecycleBin, plan A3), so count those too:
            // with only versions in the bin the dialog used to say "0 documents" and then delete them all.
            message = listOfNotNull(
                if (documents.isNotEmpty()) pluralStringResource(R.plurals.trash_empty_dialog_message, documents.size, documents.size) else null,
                if (files.isNotEmpty()) pluralStringResource(R.plurals.trash_empty_dialog_files, files.size, files.size) else null,
                stringResource(R.string.trash_empty_dialog_undo)
            ).joinToString(" "),
            confirmLabel = stringResource(R.string.trash_empty_action),
            destructive = true,
            onDismiss = { showEmptyDialog = false },
            onConfirm = {
                showEmptyDialog = false
                onEmptyTrash()
            }
        )
    }
}

/** Cover thumbnail beside the (up to two line) name and details of a trashed document. */
@Composable
private fun TrashDocHeader(doc: DocumentSummary, large: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 3.dp) {
            PageThumbnail(
                doc.coverPath,
                Modifier.requiredSize(width = if (large) 96.dp else 50.dp, height = if (large) 128.dp else 66.dp),
                THUMBNAIL_SMALL,
                version = doc.updatedAt,
                shape = RoundedCornerShape(8.dp),
                background = androidx.compose.ui.graphics.Color.Transparent
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            FileNameText(doc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val pagesLabel = pluralStringResource(R.plurals.trash_pages, doc.pageCount, doc.pageCount)
            Text(stringResource(R.string.trash_doc_meta, pagesLabel, formatBytes(LocalContext.current, doc.sizeBytes)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Read-only look at a trashed document: Restore names the folder it returns to; Delete forever asks again. */
@Composable
private fun TrashDocDialog(doc: DocumentSummary, retentionDays: Int, nowMs: Long, onClose: () -> Unit, onRestore: () -> Unit, onDelete: () -> Unit) {
    val destination = doc.folderName.takeIf { it.isNotBlank() }
    val restoreLabel = if (destination != null) stringResource(R.string.trash_restore_to, destination) else stringResource(R.string.trash_restore_to_files)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.trash_view_title), Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.phone_files_close)) }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TrashDocHeader(doc, large = true)
                Text(formatTrashCountdown(LocalContext.current, doc.trashedAt, nowMs, retentionDays).first, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { androidx.compose.material3.Button(onClick = onRestore) { Text(restoreLabel) } },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDelete) { Text(stringResource(R.string.trash_delete_permanently), color = MaterialTheme.colorScheme.error) }
        }
    )
}

/** Test tag prefix of an earlier file version's row; the entry id follows. */
internal const val TRASH_FILE_ROW_TAG_PREFIX = "trash_file_row_"

/** From this many documents the bin shows its sort chips. */
internal const val TRASH_SORT_FROM = 5

internal const val TRASH_RESTORE_TAG_PREFIX = "trash_restore_"

/** Restore, on the row: one tap, at least 48 dp tall; TalkBack hears where the document goes back to. */
@Composable
private fun RestoreButton(doc: DocumentSummary, busy: Boolean, onRestore: (String) -> Unit) {
    val description = if (doc.folderName.isNotBlank()) stringResource(R.string.trash_restore_to, doc.folderName) else stringResource(R.string.trash_restore_to_files)
    TextButton(
        onClick = { onRestore(doc.id) },
        enabled = !busy,
        modifier = Modifier.heightIn(min = 48.dp).testTag(TRASH_RESTORE_TAG_PREFIX + doc.id).semantics { contentDescription = description }
    ) {
        Text(stringResource(R.string.trash_restore), maxLines = 1)
    }
}

/** One earlier version of a file: its name, the time left, and Restore / Delete forever as plain buttons. */
@Composable
private fun TrashFileRow(
    entry: FileRecycleBin.Entry,
    retentionDays: Int,
    nowMs: Long,
    busy: Boolean,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag(TRASH_FILE_ROW_TAG_PREFIX + entry.id),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(start = 12.dp, top = 12.dp, end = 4.dp, bottom = 4.dp)) {
            // The name is lost when only the bytes were found (FileRecycleBin).
            Text(entry.name.ifBlank { stringResource(R.string.trash_file_unnamed) }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val (countdown, urgent) = formatTrashCountdown(LocalContext.current, entry.trashedAt, nowMs, retentionDays)
            Text(
                stringResource(R.string.trash_file_line, countdown),
                style = MaterialTheme.typography.bodySmall,
                color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDelete, enabled = !busy) { Text(stringResource(R.string.common_delete)) }
                TextButton(onClick = onRestore, enabled = !busy) { Text(stringResource(R.string.trash_restore)) }
            }
        }
    }
}

/** Test tag of the empty bin's button back to Files. */
internal const val TRASH_EMPTY_BACK_TAG = "trash_empty_back"
