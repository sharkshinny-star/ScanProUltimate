package com.example.scanpro.feature.tools.convert

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.data.prefs.TranslationDownloadPrefs
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.toolFailureText
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.intelligence.TranslationEngine
import com.example.scanpro.intelligence.TranslationFeature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** How a PDF's text is read for translation: its selectable text, or null when the file has none. */
internal suspend fun readPdfTextForTranslation(context: Context, uri: Uri): String? {
    val scratch = File(context.cacheDir, "translate_${System.nanoTime()}.txt")
    return try {
        PdfToolsEngine.extractText(context, uri, scratch)
        withContext(Dispatchers.IO) { scratch.readText(Charsets.UTF_8) }.trim().takeIf { it.isNotEmpty() }
    } finally {
        scratch.delete()
    }
}

/**
 * Translate PDF: the picked PDF's text is translated on the device into the chosen language and shown on the page,
 * with Copy and Share. The first translation into a language asks before it downloads the language pack, as the
 * document screen's Translate does. A PDF with no selectable text says so and points to Make searchable.
 */
@Composable
internal fun TranslatePdfPage(uri: Uri, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableStateOf("en") }
    // Plain remember: a whole translated document in saved state can exceed the Binder limit and crash.
    var result by remember(uri) { mutableStateOf("") }
    var translating by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<TranslationFeature.Progress?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var askDownloadFor by remember { mutableStateOf<String?>(null) }
    val downloadPrefs = remember { TranslationDownloadPrefs(context) }
    val noText = stringResource(R.string.tools_translate_no_text)
    val failed = stringResource(R.string.doc_translation_failed)
    val targetLabel = TranslationEngine.commonTargets.firstOrNull { it.languageTag == target }?.label ?: target

    fun start() {
        scope.launch {
            translating = true
            message = null
            try {
                val text = readPdfTextForTranslation(context, uri)
                if (text == null) {
                    result = ""
                    message = noText
                } else {
                    val translator = TranslationFeature.translator(context) { progress = it }
                    progress = null
                    result = translator.translate(text, target)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                result = ""
                message = toolFailureText(error, failed)
            } finally {
                translating = false
                progress = null
            }
        }
    }

    askDownloadFor?.let { tag ->
        AlertDialog(
            onDismissRequest = { askDownloadFor = null },
            title = { Text(stringResource(R.string.doc_translate_download_title)) },
            text = { Text(stringResource(R.string.doc_translate_download_body, targetLabel)) },
            confirmButton = {
                TextButton(onClick = { downloadPrefs.approve(tag); askDownloadFor = null; start() }) {
                    Text(stringResource(R.string.doc_translate_download_confirm))
                }
            },
            dismissButton = { TextButton(onClick = { askDownloadFor = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    ToolPage(
        title = stringResource(R.string.tools_card_translate),
        onClose = onDismiss,
        actionLabel = when (val p = progress) {
            is TranslationFeature.Progress.Preparing -> stringResource(R.string.doc_preparing_translation)
            is TranslationFeature.Progress.Downloading -> stringResource(R.string.doc_downloading_translation, p.percent)
            is TranslationFeature.Progress.Installing -> stringResource(R.string.doc_installing_translation)
            null -> if (translating) stringResource(R.string.doc_translating) else stringResource(R.string.doc_translate)
        },
        onAction = { if (downloadPrefs.isApproved(target)) start() else askDownloadFor = target },
        actionEnabled = !translating,
        actionSupport = message
    ) {
        PickedFileRow(uri)
        ToolHint(stringResource(R.string.tools_translate_body))
        ToolSection(stringResource(R.string.doc_translate_to)) {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TranslationEngine.commonTargets.forEach { option ->
                    FilterChip(
                        selected = target == option.languageTag,
                        onClick = { target = option.languageTag },
                        label = { Text(option.label) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }
        if (result.isNotEmpty()) {
            ToolSection(stringResource(R.string.doc_translate)) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    SelectionContainer {
                        Text(
                            result,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.requiredHeightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(12.dp)
                        )
                    }
                }
                val copied = stringResource(R.string.scan_code_copied)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("", result))
                        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.doc_copy)) }
                    val shareTitle = stringResource(R.string.common_share)
                    OutlinedButton(onClick = {
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                File(context.cacheDir, "exports").apply { mkdirs() }.let { dir ->
                                    PdfToolsEngine.uniqueFile(dir, "translated.txt").also { it.writeText(result, Charsets.UTF_8) }
                                }
                            }
                            shareFile(context, file.absolutePath, "text/plain", shareTitle)
                        }
                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text(shareTitle) }
                }
            }
        }
    }
}
