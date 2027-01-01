package com.example.scanpro.feature.tools.pages

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfToolsEngine
import java.io.File
import java.util.UUID

/** The numbered PDF as it would be saved, written to the app cache for the preview; returns the file and its page count. */
internal suspend fun buildNumberedPreview(context: Context, uri: Uri, config: PageNumbersConfig): Pair<File, Int> {
    val out = File(context.cacheDir, "pn_preview_${UUID.randomUUID()}.pdf")
    try {
        val result = FileLimits.stoppable { PdfToolsEngine.addPageNumbers(context, uri, config, out) }
        return result.outputFile to result.pageCount
    } catch (error: Throwable) {
        out.delete()
        throw error
    }
}

private class NumberedPreview(val file: File, val session: PdfPreviewSession, val pageCount: Int)

/**
 * Page numbers, before saving: the PDF is numbered into a temporary file in the app cache (the same engine and settings
 * as the saved one) and its pages are shown large in the shared result preview. The temporary file is deleted when the
 * user confirms or goes back.
 */
@Composable
internal fun PageNumbersResultPreview(
    uri: Uri,
    config: PageNumbersConfig,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    var built by remember { mutableStateOf<NumberedPreview?>(null) }
    val state by produceState<NumberedPreview?>(null, uri, config) {
        value = try {
            val (file, count) = buildNumberedPreview(context, uri, config)
            val session = try { PdfPreviewSession.open(context, Uri.fromFile(file)) } catch (error: Throwable) { file.delete(); throw error }
            NumberedPreview(file, session, count).also { built = it }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
            null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val done = built
            built = null
            Thread { done?.session?.close(); done?.file?.delete() }.start()
        }
    }
    val ready = state
    when {
        failed -> AlertDialog(
            onDismissRequest = onBack,
            text = { Text(stringResource(R.string.tools_err_page_numbers), color = MaterialTheme.colorScheme.error) },
            confirmButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.orgp_back_to_edit)) } }
        )
        ready == null -> AlertDialog(
            onDismissRequest = onBack,
            text = { FileLoadingState(stringResource(R.string.tools_progress_page_numbers), Modifier.fillMaxWidth()) },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.common_cancel)) } }
        )
        else -> {
            // The preview asks on its own low-priority threads; sent on to Dispatchers.IO, every page of a fling queued there.
            val render: suspend (Int, Int) -> Bitmap? = { index, width -> ready.session.render(index, width) }
            ResultPreviewScreen(
                title = stringResource(R.string.tools_card_page_numbers),
                pageCount = ready.pageCount,
                render = render,
                confirmLabel = confirmLabel,
                onConfirm = onConfirm,
                onBack = onBack
            )
        }
    }
}
