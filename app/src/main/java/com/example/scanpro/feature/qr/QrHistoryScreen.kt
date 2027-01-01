package com.example.scanpro.feature.qr

import com.example.scanpro.core.ui.PreviewedBackHandler
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.FileDownload
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.data.ScanHistoryFilter
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ConfirmDialog
import com.example.scanpro.data.ScanHistory
import com.example.scanpro.data.ScanHistoryEntry
import com.example.scanpro.scanner.ui.BarcodeResultSheet
import com.example.scanpro.scanner.ScannedCode
import com.example.scanpro.scanner.codeSummary
import com.example.scanpro.scanner.parseScannedCode
import com.example.scanpro.scanner.ui.titleFor
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction

@Composable
fun QrHistoryRoute(onBack: () -> Unit, viewModel: QrHistoryViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val saveHistory by viewModel.saveHistory.collectAsStateWithLifecycle()
    val storageAvailable by viewModel.storageAvailable.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportTitle = stringResource(R.string.qrhist_export_title)
    val exportFailed = stringResource(R.string.qrhist_export_failed)
    QrHistoryScreen(
        entries = entries,
        saveHistory = saveHistory,
        onSaveHistoryChange = viewModel::setSaveHistory,
        onFavourite = viewModel::setFavourite,
        onRemove = viewModel::remove,
        onClear = viewModel::clear,
        onBack = onBack,
        storageAvailable = storageAvailable,
        onRestore = viewModel::restore,
        onExport = { shown ->
            scope.launch {
                val file = viewModel.writeCsv(context, shown)
                if (file != null) shareFile(context, file.path, "text/csv", exportTitle)
                else Toast.makeText(context, exportFailed, Toast.LENGTH_SHORT).show()
            }
        }
    )
}

/** The codes scanned before, newest first: search them, star the ones worth keeping, delete one or all. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QrHistoryScreen(
    entries: List<ScanHistoryEntry>,
    saveHistory: Boolean,
    onSaveHistoryChange: (Boolean) -> Unit,
    onFavourite: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    /** False while the saved history cannot be opened or saved securely: new codes are not recorded until it is cleared. */
    storageAvailable: Boolean = true,
    /** Puts a just-deleted entry back at its old place (the snackbar's Undo). */
    onRestore: (ScanHistoryEntry, Int) -> Unit = { _, _ -> },
    /** Exports the entries shown as CSV through the share sheet; null hides the button. */
    onExport: ((List<ScanHistoryEntry>) -> Unit)? = null,
    initialFilter: ScanHistoryFilter = ScanHistoryFilter.ALL
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    // Back and the arrow clear a search first.
    val stepBack = { if (query.isNotEmpty()) query = "" else onBack() }
    PreviewedBackHandler(enabled = query.isNotEmpty()) { stepBack() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deletedLabel = stringResource(R.string.qrhist_deleted)
    val undoLabel = stringResource(R.string.qrhist_undo)
    val clearedLabel = stringResource(R.string.qrhist_cleared)
    // Deleting is one tap, so it can always be undone for a few seconds.
    val removeWithUndo: (ScanHistoryEntry) -> Unit = { entry ->
        val index = entries.indexOfFirst { it.raw == entry.raw }
        onRemove(entry.raw)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(deletedLabel, actionLabel = undoLabel, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                onRestore(entry, index.coerceAtLeast(0))
            }
        }
    }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var opened by remember { mutableStateOf<ScannedCode?>(null) }
    val shown = remember(entries, query, filter) { ScanHistory.filter(ScanHistory.only(entries, filter), query) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(stringResource(R.string.qr_history_title)) },
                navigationIcon = {
                    IconButton(onClick = stepBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (onExport != null) {
                        // The note on what is exported is part of the button's description: as a line under the filter
                        // chips it sat far from the button it explains (design review 2026-12-16).
                        val exportLabel = stringResource(R.string.qrhist_export) + ". " + stringResource(R.string.qrhist_export_note)
                        IconButton(onClick = { onExport(shown) }, enabled = shown.isNotEmpty()) {
                            Icon(Icons.Default.FileDownload, contentDescription = exportLabel)
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().centredWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            item {
                if (!storageAvailable) {
                    androidx.compose.material3.Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                    ) {
                        Text(
                            stringResource(R.string.qr_history_storage_error),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = saveHistory, role = Role.Switch, onValueChange = onSaveHistoryChange)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.qr_history_save_switch),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = saveHistory, onCheckedChange = null)
                }
                Text(
                    stringResource(R.string.qr_history_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                // A text button in the error colour, not a full-width red slab (design review 2026-12-16): it is rarely
                // needed and still asks first.
                TextButton(
                    onClick = { confirmClear = true },
                    // Also when the history cannot be opened: clearing is the only way to start recording again.
                    enabled = entries.isNotEmpty() || !storageAvailable,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text(stringResource(R.string.qr_history_clear_all))
                }
                Spacer(Modifier.height(4.dp))
                val searchKeyboard = LocalSoftwareKeyboardController.current
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    // The key shows a magnifier and closes the keyboard: results update as you type (audit row 8).
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { searchKeyboard?.hide() }),
                    label = { Text(stringResource(R.string.qr_history_search)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ScanHistoryFilter.ALL to R.string.qrhist_filter_all,
                        ScanHistoryFilter.SCANNED to R.string.qrhist_filter_scanned,
                        ScanHistoryFilter.CREATED to R.string.qrhist_filter_created,
                        ScanHistoryFilter.FAVOURITES to R.string.qrhist_filter_favourites
                    ).forEach { (option, label) ->
                        FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(stringResource(label)) })
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        stringResource(
                            when {
                                entries.isEmpty() -> R.string.qr_history_empty
                                query.isBlank() -> R.string.qrhist_filter_empty
                                else -> R.string.qr_history_no_matches
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
            items(shown, key = { it.raw }, contentType = { "qr_history_entry" }) { entry ->
                // Removed, filtered and re-sorted codes fade and glide into place (F146).
                Column(Modifier.animateItem()) {
                    HistoryRow(
                        entry = entry,
                        onOpen = { opened = parseScannedCode(entry.raw, entry.format, entry.valueType) },
                        onFavourite = { onFavourite(entry.raw, !entry.favourite) },
                        onRemove = { removeWithUndo(entry) }
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.qr_history_clear_title),
            message = stringResource(if (storageAvailable) R.string.qr_history_clear_message else R.string.qr_history_clear_locked_warning),
            confirmLabel = stringResource(R.string.qr_history_clear_all),
            destructive = true,
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                // Undo (F433): what was listed is put back as it was. Not offered while the history is locked away:
                // then there is nothing on screen to put back.
                val snapshot = if (storageAvailable) entries.toList() else emptyList()
                onClear()
                if (snapshot.isNotEmpty()) scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    if (snackbar.showSnackbar(clearedLabel, actionLabel = undoLabel, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                        snapshot.forEachIndexed { index, entry -> onRestore(entry, index) }
                    }
                }
            }
        )
    }
    opened?.let { code ->
        // "Scan another" from here goes back to the camera.
        BarcodeResultSheet(code, onScanAgain = { opened = null; onBack() }, onDismiss = { opened = null })
    }
}

@Composable
private fun HistoryRow(entry: ScanHistoryEntry, onOpen: () -> Unit, onFavourite: () -> Unit, onRemove: () -> Unit) {
    val code = remember(entry.raw, entry.format, entry.valueType) { parseScannedCode(entry.raw, entry.format, entry.valueType) }
    val whenScanned = remember(entry.savedAt) {
        DateUtils.getRelativeTimeSpanString(entry.savedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    }
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen).minimumInteractiveComponentSize(),
        overlineContent = {
            val source = if (entry.created) stringResource(R.string.qrhist_filter_created) + " · " else ""
            Text("$source${titleFor(code)} · $whenScanned")
        },
        headlineContent = { Text(codeSummary(code, 120), maxLines = 2) },
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onFavourite) {
                    Icon(
                        if (entry.favourite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = stringResource(if (entry.favourite) R.string.qr_history_favourite_remove else R.string.qr_history_favourite_add)
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.qr_history_delete))
                }
            }
        }
    )
}
