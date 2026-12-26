package com.example.scanpro.feature.tools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.di.ApplicationScope
import com.example.scanpro.core.ui.FILE_SHEET_PICTURE_HEIGHT
import com.example.scanpro.core.ui.FileActionsSheet
import com.example.scanpro.core.ui.FileSheetScope
import com.example.scanpro.core.ui.PickedSave
import com.example.scanpro.core.ui.copyFileToPickedUri
import com.example.scanpro.core.ui.failureMessage
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.ui.openFile
import com.example.scanpro.core.ui.rememberFileMeta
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

    /** Copies [file] to [destination], chosen in the save dialog; the message to show says what happened. */
    suspend fun saveTo(file: File, destination: Uri): String = withContext(Dispatchers.IO) {
        // A failed copy deletes a file the dialog created, but puts one the person chose to replace back as it was.
        val saved = copyFileToPickedUri(context, file.absolutePath, destination, results::keep)
        val ok = saved == PickedSave.Saved
        val name = if (!ok) null else runCatching {
            context.contentResolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        if (ok) savedCopyMessage(name, { context.getString(R.string.msg_copy_saved_as, it) }, context.getString(R.string.tools_saved_to_location))
        else saved.failureMessage(context, R.string.tools_could_not_save_file)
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
 * The ⋮ sheet of a file made with tools, in Files > Made with tools and on Home: Open, Share, Save to device, Use with a
 * tool (unfolds in the sheet) and Delete. Delete asks first and then shows Undo for a few seconds on the screen
 * underneath; it is no Recycle bin, so the row promises no days. There is no Rename, Move, Favourite or Duplicate: the
 * store cannot do them. The picture comes from the file itself, so a protected PDF shows its lock and never a page.
 */
@Composable
internal fun ToolResultSheet(item: ToolResultFile, actions: ToolResultActions, open: Boolean, onDismiss: () -> Unit) {
    var deleting by remember { mutableStateOf(false) }
    val extension = item.file.extension
    val nextTools = remember(extension) { nextToolsFor(extension, justUsed = null) }
    if (open) FileActionsSheet(
        name = item.name,
        facts = rememberFileMeta(stringResource(R.string.phone_files_processed), item.sizeBytes, item.modifiedAt),
        onDismiss = onDismiss,
        picture = { FileThumbnail(item.file, extension, "${item.file.path}|${item.modifiedAt}|sheet", it, FILE_SHEET_PICTURE_HEIGHT) }
    ) {
        Action("open", Icons.Default.Description, stringResource(R.string.tools_recent_open)) { actions.open(item) }
        Action("share", Icons.Default.Share, stringResource(R.string.common_share)) { actions.share(item) }
        Action("save", Icons.Default.Download, stringResource(R.string.tools_results_save)) { actions.save(item) }
        if (nextTools.isNotEmpty()) UseWithTool(nextTools) { actions.useWithTool(item, it) }
        Divider()
        Action("delete", Icons.Default.Delete, stringResource(R.string.tools_results_delete), destructive = true) { deleting = true }
    }
    if (deleting) DeleteResultDialog(item.name, onConfirm = { deleting = false; actions.delete(item) }, onDismiss = { deleting = false })
}

/** "Use with a tool": unfolds the [tools] that take this file, in the sheet itself. */
@Composable
private fun FileSheetScope.UseWithTool(tools: List<PdfToolCard>, onPick: (PdfToolCard) -> Unit) {
    Fold("tools", Icons.Default.Handyman, stringResource(R.string.tools_recent_use_with_tool)) {
        tools.forEach { tool -> Action("tool-${tool.id}", tool.icon, stringResource(tool.title), indent = 24.dp) { onPick(tool) } }
    }
}

/** The tools that take a PDF picked from Recent: every PDF tool except those whose input is several files or not a PDF. */
internal fun pdfToolsForRecent(): List<PdfToolCard> = PDF_TOOLS.filter { it.id !in setOf("merge", "img2pdf", "office", CONVERT_TO_PDF_ID) }

/**
 * The ⋮ sheet of a PDF opened from another app, in Files > Made with tools > Opened and on Home: Open, Use with a tool
 * (unfolds in the sheet) and Remove from recent, which asks first. The file itself is never touched, so there is no
 * Delete. [onClear] adds Clear recent PDFs (Home; the list in Files has that button above it).
 */
@Composable
internal fun RecentPdfSheet(
    pdf: RecentPdf,
    open: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onUseWithTool: (String) -> Unit,
    onRemove: () -> Unit,
    onClear: (() -> Unit)? = null
) {
    var removing by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    if (open) {
        val context = LocalContext.current
        val size by produceState(0L, pdf.uri) { value = withContext(Dispatchers.IO) { sizeOf(context, pdf.uri) } }
        FileActionsSheet(
            name = pdf.name,
            facts = rememberFileMeta(stringResource(R.string.home_recent_opened), size, pdf.openedAt),
            onDismiss = onDismiss,
            picture = { FileThumbnail(pdf.uri, "pdf", "${pdf.uri}|${pdf.openedAt}|sheet", it, FILE_SHEET_PICTURE_HEIGHT) }
        ) {
            Action("open", Icons.Default.Description, stringResource(R.string.tools_recent_open), onClick = onOpen)
            UseWithTool(remember { pdfToolsForRecent() }) { onUseWithTool(it.id) }
            Divider()
            Action("remove", Icons.Default.RemoveCircleOutline, stringResource(R.string.tools_recent_remove_from_recent)) { removing = true }
            if (onClear != null) Action("clear", Icons.Default.ClearAll, stringResource(R.string.tools_pick_clear_recent)) { clearing = true }
        }
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(R.string.tools_recent_remove_title)) },
            text = { Text(stringResource(R.string.tools_recent_remove_body, pdf.name)) },
            confirmButton = { TextButton(onClick = { removing = false; onRemove() }) { Text(stringResource(R.string.tools_recent_remove)) } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    if (clearing && onClear != null) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text(stringResource(R.string.tools_recent_clear_title)) },
            text = { Text(stringResource(R.string.tools_recent_clear_body)) },
            confirmButton = { TextButton(onClick = { clearing = false; onClear() }) { Text(stringResource(R.string.tools_recent_clear)) } },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
