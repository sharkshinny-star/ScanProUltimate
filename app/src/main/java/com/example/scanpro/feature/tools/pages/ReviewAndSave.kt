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
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveSheet
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.util.UUID

/** The saved file as a temporary PDF in the cache, opened for page previews. */
internal class ReviewBuild(val file: File, val session: PdfPreviewSession) {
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
 * The pages (0-based) of [pageCount] that no longer look as they did, going by [fingerprint] of each page [before] and
 * [after]. A page that cannot be drawn counts as changed. One page at a time, making way after each one: the same threads
 * draw the pages on screen, which come first.
 */
internal suspend fun changedPages(pageCount: Int, before: (Int) -> Int?, after: (Int) -> Int?): Set<Int> {
    val changed = LinkedHashSet<Int>()
    for (index in 0 until pageCount) {
        yield()
        val was = before(index)
        if (was == null || was != after(index)) changed += index
    }
    return changed
}

/** The pages of [review] that differ from [before]; every page when the page count is another one or [before] cannot be opened. */
private suspend fun changedPagesOf(context: Context, before: Uri, review: PdfPreviewSession): Set<Int> = withContext(BackgroundWork.thumbnails) {
    val old = PdfPreviewSession.openOrNull(context, before)
    try {
        if (old == null || old.pageCount != review.pageCount) (0 until review.pageCount).toSet()
        else changedPages(
            review.pageCount,
            before = { old.render(it, FINGERPRINT_WIDTH)?.let(::pageFingerprint) },
            after = { review.render(it, FINGERPRINT_WIDTH)?.let(::pageFingerprint) }
        )
    } finally {
        old?.close()
    }
}

/**
 * Writes the real output into a temporary file with [write] (the same code the save uses, so the pages shown are the pages
 * that will be saved) and opens it. The file is deleted if anything fails.
 */
internal suspend fun buildReview(context: Context, write: suspend (File) -> Unit): ReviewBuild {
    val out = File(context.cacheDir, "review_${UUID.randomUUID()}.pdf")
    var session: PdfPreviewSession? = null
    try {
        FileLimits.stoppable { write(out) }
        val after = PdfPreviewSession.open(context, Uri.fromFile(out))
        session = after
        // Stopped as it opened: the file goes, as it does for any other failure.
        currentCoroutineContext().ensureActive()
        return ReviewBuild(out, after)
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
            buildReview(context, write).also { built = it }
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
    // Found while the pages are already on screen: before, the review of a long PDF opened only once every page had been
    // drawn twice. Null until then; leaving the review stops it.
    val changed by produceState<Set<Int>?>(null, ready) {
        value = null
        if (ready != null) value = changedPagesOf(context, before, ready.session)
    }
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
            // The preview asks on its own low-priority threads; sent on to Dispatchers.IO, every page of a fling queued there.
            val render: suspend (Int, Int) -> Bitmap? = { index, width -> ready.session.render(index, width) }
            ResultPreviewScreen(
                title = stringResource(R.string.review_title),
                pageCount = ready.pageCount,
                render = render,
                confirmLabel = stringResource(R.string.review_save_button),
                onConfirm = { askSave = true },
                onBack = onBack,
                hint = stringResource(R.string.review_hint),
                changedPages = changed,
                findingChanges = changed == null,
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
