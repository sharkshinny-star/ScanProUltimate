package com.example.scanpro.feature.viewer

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.ui.copyFileToUri
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.tools.OutputName
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveSheet
import com.example.scanpro.feature.tools.SaveTarget
import com.example.scanpro.imaging.SIGNATURE_CHECK_TIMEOUT_MS
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SignatureState
import com.example.scanpro.imaging.answerWithin
import com.example.scanpro.imaging.canWriteOriginal
import com.example.scanpro.imaging.isEncryptedOrUnreadable
import com.example.scanpro.imaging.signatureState
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ViewerEntryPoint {
    fun toolResults(): ToolResultsStore
    fun fileRecycleBin(): FileRecycleBin
}

/** What decides which Save choices are offered for a PDF. */
internal data class SaveFacts(val writable: Boolean, val protectedPdf: Boolean, val signed: SignatureState)

/**
 * True when ScanPro may update the PDF at [uri] in place: a document another app granted write access to, or a file in
 * the app's own storage (not the cache, where files are temporary). A read-only source is offered "Save as copy" only.
 * Queries the provider: call it off the main thread.
 */
internal fun viewerCanWrite(context: Context, uri: Uri, ownDirs: List<File> = listOf(context.filesDir)): Boolean {
    if (uri.scheme == "file") {
        val file = uri.path?.let(::File) ?: return false
        if (!file.isFile || !file.canWrite()) return false
        val path = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return ownDirs.any { dir -> runCatching { path.startsWith(dir.canonicalPath + File.separator) }.getOrDefault(false) }
    }
    return canWriteOriginal(context, uri)
}

/** The SaveSheet family of the viewer's markup: its last choice is remembered apart from the editors'. */
internal const val SAVE_FAMILY_VIEWER_MARKUP = "viewer_markup"

/**
 * Everything after Save in markup mode: the shared SaveSheet (a new file, or replace this PDF with the old version kept
 * in the Recycle bin), the work itself, and what follows (a result with Share and Save to device for a new file; a
 * reload for an update in place). A failure leaves the PDF as it was.
 */
@Composable
internal fun MarkupSaveFlow(
    markup: ViewerMarkup,
    pdfUri: Uri,
    openedFile: File?,
    title: String,
    pageSizePt: (Int) -> Pair<Float, Float>,
    sheetRequested: Boolean,
    onSheetDismiss: () -> Unit,
    snackbar: SnackbarHostState,
    onFinished: (reload: Boolean) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var facts by remember { mutableStateOf<SaveFacts?>(null) }
    var flatten by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var savedCopy by remember { mutableStateOf<File?>(null) }
    val copyBase = remember(pdfUri, title) { PdfToolsEngine.sourceBaseName(context, pdfUri, fallback = title.substringBeforeLast('.').ifBlank { "PDF" }) }
    val copyName = remember(copyBase) { OutputName.of(copyBase, "marked up").removeSuffix(".pdf") }
    val savedOver = stringResource(R.string.save_replaced_with_backup)
    val failed = stringResource(R.string.viewer_mk_failed)
    val savedAs = { name: String -> resources.getString(R.string.viewer_mk_saved_copy, name) }

    LaunchedEffect(sheetRequested) {
        if (!sheetRequested) return@LaunchedEffect
        facts = withContext(Dispatchers.IO) {
            val protectedPdf = runCatching { isEncryptedOrUnreadable(context, pdfUri) }.getOrDefault(true)
            val writable = viewerCanWrite(context, pdfUri)
            val signed = if (protectedPdf) SignatureState.UNKNOWN
            else answerWithin(SIGNATURE_CHECK_TIMEOUT_MS, SignatureState.UNKNOWN) { signatureState(context, pdfUri) }
            SaveFacts(writable, protectedPdf, signed)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destination ->
        val file = savedCopy
        if (file != null && destination != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { copyFileToUri(context, file.absolutePath, destination) }
            snackbar.showSnackbar(if (ok) resources.getString(R.string.msg_copy_saved_as, file.name) else resources.getString(R.string.tools_could_not_save_file))
        }
    }

    fun run(request: SaveRequest) {
        val known = facts ?: return
        onSheetDismiss()
        saving = true
        val annotations = markup.toAnnotations(pageSizePt)
        val source = if (known.protectedPdf && openedFile != null) Uri.fromFile(openedFile) else pdfUri
        val entry = EntryPointAccessors.fromApplication(context.applicationContext, ViewerEntryPoint::class.java)
        val keep: (File) -> File = { file -> entry.toolResults().keep(file) }
        val saver = ViewerMarkupSaver(context, keep, entry.fileRecycleBin())
        val author = resources.getString(R.string.app_name)
        scope.launch {
            try {
                if (request.target == SaveTarget.REPLACE_ORIGINAL) {
                    saver.saveOver(pdfUri, copyBase, annotations, flatten, author)
                    saving = false
                    snackbar.showSnackbar(savedOver)
                    onFinished(true)
                } else {
                    val file = saver.saveAsCopy(source, request.fileName.ifBlank { copyName }, annotations, flatten, author)
                    saving = false
                    savedCopy = file
                    onFinished(false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                saving = false
                snackbar.showSnackbar(failed)
            }
        }
    }

    val known = facts
    if (sheetRequested && known != null) {
        val notes = buildList {
            if (known.protectedPdf) add(stringResource(R.string.viewer_mk_note_protected))
            if (known.signed != SignatureState.NOT_SIGNED && !known.protectedPdf) add(stringResource(R.string.viewer_mk_note_signed))
        }
        SaveSheet(
            family = SAVE_FAMILY_VIEWER_MARKUP,
            suggestedName = copyName,
            // Never in place over a protected or signed PDF: a new file keeps the original as it is.
            canReplace = known.writable && !known.protectedPdf && known.signed == SignatureState.NOT_SIGNED,
            onSave = ::run,
            onDismiss = onSheetDismiss,
            notes = notes,
            extraContent = { MarkupFlattenRow(flatten) { flatten = it } }
        )
    }
    if (saving) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(stringResource(R.string.viewer_mk_saving)) },
            text = { CircularProgressIndicator() }
        )
    }
    savedCopy?.let { file ->
        AlertDialog(
            onDismissRequest = { savedCopy = null },
            title = { Text(savedAs(file.nameWithoutExtension)) },
            text = { Text(stringResource(R.string.viewer_mk_saved_copy_body)) },
            confirmButton = {
                TextButton(onClick = { shareFile(context, file.absolutePath, "application/pdf", file.name) }) { Text(stringResource(R.string.viewer_mk_share)) }
            },
            dismissButton = {
                Row2(
                    { TextButton(onClick = { saveLauncher.launch(file.name) }) { Text(stringResource(R.string.viewer_mk_save_device)) } },
                    { TextButton(onClick = { savedCopy = null }) { Text(stringResource(R.string.common_done)) } }
                )
            }
        )
    }
}

@Composable
private fun Row2(a: @Composable () -> Unit, b: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Row { a(); b() }
}
