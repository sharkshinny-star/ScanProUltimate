package com.example.scanpro.feature.feedback

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.util.TooBigFile
import com.example.scanpro.core.util.formatBytes

/** The app's one pop-up for a file over a size limit, wherever it was picked, shared or opened ([FileLimits]). */
@Composable
internal fun TooBigFileHost(toolLimit: Long, onCompress: (Uri) -> Unit) {
    val file by FileLimits.tooBig.collectAsStateWithLifecycle()
    file?.let { big ->
        // Over the library's limit but not over the tools' own: Compress PDF can still make it fit.
        val canCompress = big.bytes != null && big.limit < toolLimit && big.bytes <= toolLimit && big.name.orEmpty().endsWith(".pdf", ignoreCase = true)
        TooBigFileDialog(big, onCompress = if (canCompress) { { FileLimits.clear(); onCompress(big.uri) } } else null, onDismiss = FileLimits::clear)
    }
}

@Composable
internal fun TooBigFileDialog(file: TooBigFile, onCompress: (() -> Unit)?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val name = file.name?.let(::shortened) ?: stringResource(R.string.big_file_this)
    val limit = formatBytes(context, file.limit)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("too-big-dialog"),
        icon = { Icon(Icons.Outlined.FolderZip, contentDescription = null) },
        title = { Text(stringResource(R.string.big_file_title)) },
        text = {
            Text(
                (if (file.bytes != null) stringResource(R.string.big_file_body, name, formatBytes(context, file.bytes), limit)
                else stringResource(R.string.big_file_body_unknown, name, limit)) + "\n\n" +
                    stringResource(if (onCompress != null) R.string.big_file_tip_compress else R.string.big_file_tip)
            )
        },
        confirmButton = {
            if (onCompress != null) TextButton(onClick = onCompress) { Text(stringResource(R.string.big_file_compress)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        },
        dismissButton = if (onCompress != null) { { TextButton(onClick = onDismiss) { Text(stringResource(R.string.big_file_not_now)) } } } else null,
    )
}

/** A long name keeps its start and its ending, so the file can still be recognised and the sentence stays short. */
private fun shortened(name: String): String = if (name.length <= 40) name else name.take(24) + "…" + name.takeLast(12)
