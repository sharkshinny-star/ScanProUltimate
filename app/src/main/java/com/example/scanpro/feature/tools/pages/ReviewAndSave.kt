package com.example.scanpro.feature.tools.pages

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveSheet
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** The saved file as a temporary PDF in the cache, opened for page previews, and the pages that differ from the open file. */
internal class ReviewBuild(val file: File, val session: PdfPreviewSession, val changed: Set<Int>) {
    val pageCount: Int get() = session.pageCount

    /** Closes the previews and deletes the temporary file. Safe to call off the main thread. */
    fun discard() {
        runCatching { session.close() }
        file.delete()
    }
}

private const val FINGERPRINT_WIDTH = 96

/** A hash of a page's pixels at a small size, used to tell changed pages from untouched ones. */
internal fun pageFingerprint(bitmap: Bitmap): Int {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return pixels.contentHashCode()
}

/**
 * Writes the real output into a temporary file with [write] (the same code the save uses, so the pages shown are the pages
 * that will be saved), opens it, and finds which pages differ from [before]. When the page count differs every page counts
 * as changed. The file is deleted if anything fails.
 */
internal suspend fun buildReview(context: Context, before: Uri, write: suspend (File) -> Unit): ReviewBuild {
    val out = File(context.cacheDir, "review_${UUID.randomUUID()}.pdf")
    var session: PdfPreviewSession? = null
    try {
        write(out)
        val after = withContext(Dispatchers.IO) { PdfPreviewSession.open(context, Uri.fromFile(out)) }
        session = after
        val changed = withContext(Dispatchers.IO) {
            val old = runCatching { PdfPreviewSession.open(context, before) }.getOrNull()
            try {
                (0 until after.pageCount).filter { index ->
                    if (old == null || old.pageCount != after.pageCount) return@filter true
                    val a = old.render(index, FINGERPRINT_WIDTH)
                    val b = after.render(index, FINGERPRINT_WIDTH)
                    a == null || b == null || pageFingerprint(a) != pageFingerprint(b)
                }.toSet()
            } finally {
                old?.close()
            }
        }
        return ReviewBuild(out, after, changed)
    } catch (error: Throwable) {
        runCatching { session?.close() }
        out.delete()
        throw error
    }
}

/**
 * Review and save (plan A3, editor mode of [ResultPreviewScreen]): [write] makes the real output in a temporary file, its
 * pages are shown at screen size with a "Changed pages only" filter, a tap on a page calls [onOpenPage] (back to that page
 * in the editor), and "Save…" opens the shared [SaveSheet]. The temporary file is deleted when this leaves the screen,
 * whether by Back or after the save.
 */
@Composable
internal fun ReviewAndSave(
    before: Uri,
    write: suspend (File) -> Unit,
    family: String,
    suggestedName: String,
    canReplace: Boolean,
    onSave: (SaveRequest) -> Unit,
    onBack: () -> Unit,
    onOpenPage: (Int) -> Unit,
    notes: List<String> = emptyList(),
    /** Extra rows in the Save sheet (Edit PDF's privacy switch). */
    extraContent: (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit)? = null
) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    var built by remember { mutableStateOf<ReviewBuild?>(null) }
    var askSave by rememberSaveable { mutableStateOf(false) }
    val state by produceState<ReviewBuild?>(null, before) {
        value = try {
            buildReview(context, before, write).also { built = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            failed = true
            null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val done = built
            built = null
            if (done != null) Thread { done.discard() }.start()
        }
    }
    val ready = state
    when {
        failed -> AlertDialog(
            onDismissRequest = onBack,
            text = { Text(stringResource(R.string.review_failed), color = MaterialTheme.colorScheme.error) },
            confirmButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.orgp_back_to_edit)) } }
        )
        ready == null -> AlertDialog(
            onDismissRequest = onBack,
            text = { FileLoadingState(stringResource(R.string.edit_session_applying), Modifier.fillMaxWidth()) },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.common_cancel)) } }
        )
        else -> {
            val render: suspend (Int, Int) -> Bitmap? = { index, width -> withContext(Dispatchers.IO) { ready.session.render(index, width) } }
            ResultPreviewScreen(
                title = stringResource(R.string.review_title),
                pageCount = ready.pageCount,
                render = render,
                confirmLabel = stringResource(R.string.review_save_button),
                onConfirm = { askSave = true },
                onBack = onBack,
                hint = stringResource(R.string.review_hint),
                changedPages = ready.changed,
                onOpenPage = onOpenPage
            )
            if (askSave) {
                SaveSheet(
                    family = family,
                    suggestedName = suggestedName,
                    canReplace = canReplace,
                    onSave = { request -> askSave = false; onSave(request) },
                    onDismiss = { askSave = false },
                    notes = notes,
                    extraContent = extraContent
                )
            }
        }
    }
}
