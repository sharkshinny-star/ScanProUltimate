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
import com.example.scanpro.core.ui.PickedSave
import com.example.scanpro.core.ui.copyFileToPickedUri
import com.example.scanpro.core.ui.failureMessage
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.data.isOnlyInCache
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ViewerEntryPoint {
    fun toolResults(): ToolResultsStore
    fun fileRecycleBin(): FileRecycleBin
}

private fun toolResults(context: Context): ToolResultsStore =
    EntryPointAccessors.fromApplication(context.applicationContext, ViewerEntryPoint::class.java).toolResults()

/** The app's saver: results go to Made with tools, the version before a replace to the Recycle bin. */
internal fun appMarkupSaver(context: Context): ViewerMarkupSaver {
    val entry = EntryPointAccessors.fromApplication(context.applicationContext, ViewerEntryPoint::class.java)
    val results = entry.toolResults()
    return ViewerMarkupSaver(context, results::keep, entry.fileRecycleBin(), onMovedToBin = results::refresh)
}

/**
 * m4: what a failed markup save says. A save over the original whose restore failed too names the kept copy of the
 * version before ([damaged]), as Edit PDF does; any other failure left the PDF as it was ([generic]).
 */
internal fun markupFailureText(error: Throwable, generic: String, damaged: (keptName: String) -> String): String =
    if (error is MarkupOriginalDamaged) damaged(error.keptName) else generic

/**
 * A marked-up copy of a protected PDF keeps its protection, as Share (M6, F765) and Sign (F760) do: locked again with
 * [password] (the one the user typed to open [original]) and the limits [original] has when opened with it, or, for a
 * PDF that opens freely but has limits, given the same permission flags. Any failure, including limits that cannot be
 * read, deletes [file] and is thrown, so a copy with less protection than [original] is never kept. Not [protectedPdf]:
 * [file] as it is. [permissionsPassword] is the one typed to be allowed to mark up [original]: it lifts the copy's limits too.
 */
internal suspend fun lockMarkedUpCopy(
    context: Context, file: File, original: Uri, protectedPdf: Boolean, password: String?, permissionsPassword: String? = null
): File {
    if (!protectedPdf) return file
    try {
        return lockSharedCopy(file, password, sourceRestrictions(context, original, password), permissionsPassword)
    } catch (error: Throwable) {
        file.delete()
        throw error
    }
}

/** What decides which Save choices are offered for a PDF. */
internal data class SaveFacts(val writable: Boolean, val protectedPdf: Boolean, val signed: SignatureState, val baseName: String)

/** The name a marked-up copy of [baseName] is offered under, without ".pdf". */
private fun markedUpName(baseName: String): String = OutputName.of(baseName, "marked up").removeSuffix(".pdf")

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
 * reload for an update in place). A failure leaves the PDF as it was, except when restoring it failed too: then the
 * message names the copy of the version before, kept in Made with tools. [saverFor] is replaced only by tests.
 */
@Composable
internal fun MarkupSaveFlow(
    markup: ViewerMarkup,
    pdfUri: Uri,
    openedFile: File?,
    /** The password [openedFile] was unlocked with; a copy saved from it is locked with it again. */
    password: String?,
    title: String,
    pageSizePt: (Int) -> Pair<Float, Float>,
    sheetRequested: Boolean,
    onSheetDismiss: () -> Unit,
    snackbar: SnackbarHostState,
    onFinished: (reload: Boolean) -> Unit,
    /** The permissions password typed for [pdfUri], if one was asked for. */
    permissionsPassword: () -> String? = { null },
    saverFor: (Context) -> ViewerMarkupSaver = ::appMarkupSaver
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var facts by remember { mutableStateOf<SaveFacts?>(null) }
    var flatten by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var savedCopy by remember { mutableStateOf<File?>(null) }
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
            // Asks the file's provider, so here and not while the viewer is first drawn (this is composed for every PDF).
            val base = PdfToolsEngine.sourceBaseName(context, pdfUri, fallback = title.substringBeforeLast('.').ifBlank { "PDF" })
            SaveFacts(writable, protectedPdf, signed, base)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destination ->
        val file = savedCopy
        if (file != null && destination != null) scope.launch {
            // A failed copy deletes the file the picker created, so no empty PDF is left behind (m5), and puts a replaced one back.
            val saved = withContext(Dispatchers.IO) { copyFileToPickedUri(context, file.absolutePath, destination, { toolResults(context).keep(it) }) }
            snackbar.showSnackbar(
                if (saved == PickedSave.Saved) resources.getString(R.string.msg_copy_saved_as, file.name)
                else saved.failureMessage(context, R.string.tools_could_not_save_file)
            )
        }
    }

    fun run(request: SaveRequest) {
        val known = facts ?: return
        onSheetDismiss()
        saving = true
        val annotations = markup.toAnnotations(pageSizePt)
        val source = if (known.protectedPdf && openedFile != null) Uri.fromFile(openedFile) else pdfUri
        val saver = saverFor(context)
        val author = resources.getString(R.string.app_name)
        scope.launch {
            try {
                if (request.target == SaveTarget.REPLACE_ORIGINAL) {
                    // Written and forgotten as one step, also when the viewer leaves the screen or Android closes the app meanwhile:
                    // marks still there afterwards would be written a second time (F968).
                    withContext(NonCancellable) {
                        saver.saveOver(pdfUri, known.baseName, annotations, flatten, author)
                        withContext(Dispatchers.IO) { ViewerPrefs.setWrittenMarks(context, pdfUri, markup.id) }
                        markup.reset()
                    }
                    ensureActive() // Nobody is left to tell when the viewer has left the screen.
                    saving = false
                    // Marks and Save end at once (the snackbar waits until it is gone): a second Save cannot write them again (M1).
                    onFinished(true)
                    snackbar.showSnackbar(savedOver)
                } else {
                    val file = saver.saveAsCopy(source, request.fileName.ifBlank { markedUpName(known.baseName) }, annotations, flatten, author) { written ->
                        lockMarkedUpCopy(context, written, pdfUri, known.protectedPdf, password, permissionsPassword())
                    }
                    saving = false
                    savedCopy = file
                    onFinished(false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                saving = false
                snackbar.showSnackbar(markupFailureText(error, failed) { kept -> resources.getString(R.string.msg_edit_original_damaged, kept) })
            }
        }
    }

    val known = facts
    if (sheetRequested && markup.active && known != null) {
        val notes = buildList {
            if (known.protectedPdf) add(stringResource(R.string.viewer_mk_note_protected))
            if (known.signed != SignatureState.NOT_SIGNED && !known.protectedPdf) add(stringResource(R.string.viewer_mk_note_signed))
        }
        SaveSheet(
            family = SAVE_FAMILY_VIEWER_MARKUP,
            suggestedName = markedUpName(known.baseName),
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
            text = { Text(stringResource(if (file.isOnlyInCache(context)) R.string.keep14_result_not_kept else R.string.viewer_mk_saved_copy_body)) },
            confirmButton = {
                TextButton(onClick = { shareFile(context, file.absolutePath, "application/pdf", file.name) }) { Text(stringResource(R.string.viewer_mk_share)) }
            },
            dismissButton = {
                Row2(
                    { TextButton(onClick = { saveLauncher.launchOrExplain(context, file.name) }) { Text(stringResource(R.string.viewer_mk_save_device)) } },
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
