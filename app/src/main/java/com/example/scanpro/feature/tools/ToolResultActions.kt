package com.example.scanpro.feature.tools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.di.ApplicationScope
import com.example.scanpro.core.ui.copyFileToUri
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.ui.openFile
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.core.util.findActivity
import com.example.scanpro.data.PendingResultDelete
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.data.ToolResultsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What can be done with a file a tool made, wherever the list of them is shown (Files > Processed, Home's Results
 * chip): the same five things the Tools tab's "Made with tools" rows offered. Plain callbacks, so a test can supply its own.
 */
internal class ToolResultActions(
    val open: (ToolResultFile) -> Unit,
    val share: (ToolResultFile) -> Unit,
    val save: (ToolResultFile) -> Unit,
    val useWithTool: (ToolResultFile, PdfToolCard) -> Unit,
    val delete: (ToolResultFile) -> Unit
)

/** The data and actions of the full lists in Files > Processed (tool results and opened PDFs), which the Tools tab no longer lists. */
@HiltViewModel
class ProcessedFilesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val results: ToolResultsStore,
    private val recents: RecentPdfStore,
    @ApplicationScope appScope: CoroutineScope
) : ViewModel() {
    /** PDFs opened in ScanPro, newest first (at most 12), for the Opened list. */
    val recentPdfs: StateFlow<List<RecentPdf>> = recents.items

    fun forgetRecent(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) { recents.remove(uri) }
    }

    fun clearRecent() {
        viewModelScope.launch(Dispatchers.IO) { recents.clear() }
    }

    /** True if [uri] can still be read; if not, it is dropped from Opened (the file was moved or deleted, or access ended). */
    suspend fun checkRecent(uri: Uri): Boolean {
        val readable = withContext(Dispatchers.IO) { recents.canRead(uri) }
        if (!readable) forgetRecent(uri)
        return readable
    }

    /** Everything the tools have made, newest first, kept until the user deletes it. */
    val items: StateFlow<List<ToolResultFile>> = results.items

    /** Deleting a result with Undo (F433, R214); see [PendingResultDelete]. */
    private val resultDelete = PendingResultDelete(results, appScope, Dispatchers.IO.limitedParallelism(1))
    val pendingDelete: StateFlow<File?> = resultDelete.pending
    fun delete(file: File) = resultDelete.start(file)
    fun undoDelete(file: File) = resultDelete.undo(file)
    fun settleDelete(file: File? = null) = resultDelete.settle(file)

    /** Copies [file] to [destination], which the save dialog created; the message to show says what happened. */
    suspend fun saveTo(file: File, destination: Uri): String = withContext(Dispatchers.IO) {
        val ok = copyFileToUri(context, file.absolutePath, destination)
        // The picker already created the destination; don't leave an empty file behind.
        if (!ok) runCatching { DocumentsContract.deleteDocument(context.contentResolver, destination) }
        val name = if (!ok) null else runCatching {
            context.contentResolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        if (ok) savedCopyMessage(name, { context.getString(R.string.msg_copy_saved_as, it) }, context.getString(R.string.tools_saved_to_location))
        else context.getString(R.string.tools_could_not_save_file)
    }

    override fun onCleared() {
        settleDelete()
    }
}

/** The save dialog for any file type: (MIME type, suggested name) in, the chosen address out. */
private class CreateDocumentOfType : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.first).putExtra(Intent.EXTRA_TITLE, input.second)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.takeIf { resultCode == Activity.RESULT_OK }?.data
}

/**
 * The actions for a list of tool results: Open (PDFs in ScanPro's viewer, the rest in an app the user picks), Share, Save
 * to device, Use with a tool (the Tools tab opens that tool on the file) and Delete, which asks first and then shows Undo
 * in [snackbarHostState]. The Undo message comes back after the phone is turned; leaving the screen for good deletes.
 */
@Composable
internal fun rememberToolResultActions(
    snackbarHostState: SnackbarHostState,
    onOpenPdf: (Uri, String) -> Unit,
    onOpenTools: () -> Unit,
    viewModel: ProcessedFilesViewModel = hiltViewModel()
): ToolResultActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var savingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(CreateDocumentOfType()) { destination ->
        val file = savingPath?.let { File(it) }
        savingPath = null
        if (file != null && destination != null) scope.launch { snackbarHostState.showSnackbar(viewModel.saveTo(file, destination)) }
    }
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()
    val deletedLabel = stringResource(R.string.tools_results_deleted)
    val undoLabel = stringResource(R.string.common_undo)
    val hostActivity = context.findActivity()
    LaunchedEffect(pendingDelete) {
        val file = pendingDelete ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val answer = snackbarHostState.showSnackbar(deletedLabel, actionLabel = undoLabel, duration = SnackbarDuration.Long)
        if (answer == SnackbarResult.ActionPerformed) viewModel.undoDelete(file) else viewModel.settleDelete(file)
    }
    DisposableEffect(viewModel) {
        onDispose { if (hostActivity?.isChangingConfigurations != true) viewModel.settleDelete() }
    }
    return remember(viewModel, onOpenPdf, onOpenTools, saveLauncher) {
        ToolResultActions(
            open = { item ->
                if (item.file.extension.equals("pdf", ignoreCase = true)) onOpenPdf(Uri.fromFile(item.file), item.name)
                else openFile(context, item.file.absolutePath, mimeFor(item.file), item.name)
            },
            share = { item ->
                val mime = mimeFor(item.file)
                if (mime != MimeTypes.ZIP) {
                    shareFile(context, item.file.absolutePath, mime, item.name)
                } else {
                    scope.launch {
                        val parts = withContext(Dispatchers.IO) { unpackForSharing(context.cacheDir, item.file) }
                        if (parts == null) shareFile(context, item.file.absolutePath, mime, item.name)
                        else shareFile(context, parts.first().absolutePath, sharedMimeFor(parts), item.name, parts.drop(1).map { it.absolutePath })
                    }
                }
            },
            save = { item ->
                savingPath = item.file.absolutePath
                saveLauncher.launchOrExplain(context, mimeFor(item.file) to item.name)
            },
            useWithTool = { item, tool ->
                ToolUseRequest.pending.value = ToolOpenRequest(tool.id, Uri.fromFile(item.file))
                onOpenTools()
            },
            delete = { item -> viewModel.delete(item.file) }
        )
    }
}

/** "Delete this file?": the only copy goes unless it was saved or shared, so it asks first. */
@Composable
internal fun DeleteResultDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tools_results_delete_title)) },
        text = { Text(stringResource(R.string.tools_results_delete_body, name)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.tools_results_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/**
 * The menu of a tool result on Home's card (long-press): Open, Share, Save to device, Use with a tool and Delete, the same
 * as the rows in Files > Processed. Anchored where it is called, so call it inside the card's own Box.
 */
@Composable
internal fun ToolResultMenu(item: ToolResultFile, actions: ToolResultActions, expanded: Boolean, onDismiss: () -> Unit) {
    var toolsOpen by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val nextTools = remember(item.file.extension) { nextToolsFor(item.file.extension, justUsed = null) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_open)) }, onClick = { onDismiss(); actions.open(item) })
        DropdownMenuItem(text = { Text(stringResource(R.string.common_share)) }, onClick = { onDismiss(); actions.share(item) })
        DropdownMenuItem(text = { Text(stringResource(R.string.tools_results_save)) }, onClick = { onDismiss(); actions.save(item) })
        if (nextTools.isNotEmpty()) {
            DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_use_with_tool)) }, onClick = { onDismiss(); toolsOpen = true })
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.tools_results_delete), color = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); deleting = true }
        )
    }
    DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
        nextTools.forEach { tool ->
            DropdownMenuItem(
                text = { Text(stringResource(tool.title)) },
                leadingIcon = { Icon(tool.icon, contentDescription = null) },
                onClick = { toolsOpen = false; actions.useWithTool(item, tool) }
            )
        }
    }
    if (deleting) DeleteResultDialog(item.name, onConfirm = { deleting = false; actions.delete(item) }, onDismiss = { deleting = false })
}

/** The tools that take a PDF picked from Recent: every PDF tool except those whose input is several files or not a PDF. */
internal fun pdfToolsForRecent(): List<PdfToolCard> = PDF_TOOLS.filter { it.id !in setOf("merge", "img2pdf", "office", CONVERT_TO_PDF_ID) }

/**
 * The menu of an opened PDF on Home's card (long-press): Open, Use with a tool, Remove from recent and Clear recent PDFs,
 * the last two asking first. The file itself is never touched. Anchored where it is called.
 */
@Composable
internal fun RecentPdfMenu(
    name: String,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onUseWithTool: (String) -> Unit,
    onRemove: () -> Unit,
    onClear: () -> Unit
) {
    var toolsOpen by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_open)) }, onClick = { onDismiss(); onOpen() })
        DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_use_with_tool)) }, onClick = { onDismiss(); toolsOpen = true })
        HorizontalDivider()
        DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_remove_from_recent)) }, onClick = { onDismiss(); removing = true })
        DropdownMenuItem(text = { Text(stringResource(R.string.tools_pick_clear_recent)) }, onClick = { onDismiss(); clearing = true })
    }
    DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
        pdfToolsForRecent().forEach { tool ->
            DropdownMenuItem(
                text = { Text(stringResource(tool.title)) },
                leadingIcon = { Icon(tool.icon, contentDescription = null) },
                onClick = { toolsOpen = false; onUseWithTool(tool.id) }
            )
        }
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(R.string.tools_recent_remove_title)) },
            text = { Text(stringResource(R.string.tools_recent_remove_body, name)) },
            confirmButton = { TextButton(onClick = { removing = false; onRemove() }) { Text(stringResource(R.string.tools_recent_remove)) } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text(stringResource(R.string.tools_recent_clear_title)) },
            text = { Text(stringResource(R.string.tools_recent_clear_body)) },
            confirmButton = { TextButton(onClick = { clearing = false; onClear() }) { Text(stringResource(R.string.tools_recent_clear)) } },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
