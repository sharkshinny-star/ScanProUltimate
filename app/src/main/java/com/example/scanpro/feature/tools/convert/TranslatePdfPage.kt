package com.example.scanpro.feature.tools.convert

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.prefs.TranslationDownloadPrefs
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.imaging.TranslationOutput
import com.example.scanpro.intelligence.TranslationEngine
import com.example.scanpro.model.OcrScript
import kotlinx.coroutines.flow.first

/**
 * Translate PDF: the language and what to make (a PDF that keeps its pages, Word or plain text); the work itself runs on
 * the shared progress card and ends on the shared result page. The first translation into a language asks before it
 * downloads the language pack, as the document screen's Translate does. Scanned pages are read first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TranslatePdfPage(uri: Uri, onDismiss: () -> Unit, onTranslate: (target: String, output: TranslationOutput, script: OcrScript) -> Unit) {
    val context = LocalContext.current
    var target by rememberSaveable { mutableStateOf("en") }
    var output by rememberSaveable { mutableStateOf(TranslationOutput.PDF) }
    var askDownloadFor by remember { mutableStateOf<String?>(null) }
    val downloadPrefs = remember { TranslationDownloadPrefs(context) }
    // Used only for scanned pages: the script chosen in Settings for reading scans.
    val script by produceState(OcrScript.LATIN) { value = SettingsStore(context).defaultOcrScript.first() }
    val targetLabel = TranslationEngine.labelFor(target, LocalConfiguration.current.locales[0])

    askDownloadFor?.let { tag ->
        AlertDialog(
            onDismissRequest = { askDownloadFor = null },
            title = { Text(stringResource(R.string.doc_translate_download_title)) },
            text = { Text(stringResource(R.string.doc_translate_download_body, targetLabel)) },
            confirmButton = {
                TextButton(onClick = { downloadPrefs.approve(tag); askDownloadFor = null; onTranslate(tag, output, script) }) {
                    Text(stringResource(R.string.doc_translate_download_confirm))
                }
            },
            dismissButton = { TextButton(onClick = { askDownloadFor = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    ToolPage(
        title = stringResource(R.string.tools_card_translate),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.doc_translate),
        onAction = { if (downloadPrefs.isApproved(target)) onTranslate(target, output, script) else askDownloadFor = target },
        demoToolId = "translate"
    ) {
        PickedFileRow(uri)
        ToolHint(stringResource(R.string.tools_translate_body))
        ToolSection(stringResource(R.string.doc_translate_to)) {
            TranslateTargetMenu(selectedTag = target, onSelect = { target = it })
        }
        ToolSection(stringResource(R.string.tools_translate_make)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TranslationOutput.PDF to R.string.tools_translate_as_pdf,
                    TranslationOutput.WORD to R.string.tools_translate_as_word,
                    TranslationOutput.TEXT to R.string.tools_translate_as_text
                ).forEach { (option, label) ->
                    FilterChip(
                        selected = output == option,
                        onClick = { output = option },
                        label = { Text(stringResource(label)) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("translate_as_${option.name}")
                    )
                }
            }
        }
        ToolHint(stringResource(R.string.tools_translate_machine))
    }
}
