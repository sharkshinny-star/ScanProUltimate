package com.example.scanpro.feature.tools.convert

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.scanpro.imaging.PdfTranslateTool
import com.example.scanpro.imaging.TranslationOutput
import com.example.scanpro.intelligence.TranslationEngine
import com.example.scanpro.model.OcrScript
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** What the look at the file found; [language] is null when its language is not plain. */
private class Look(val language: String?)

/** A file that takes longer to look at is left to the translator's own check. */
private const val LOOK_MS = 4_000L

/**
 * Translate PDF: the language and what to make (a PDF that keeps its pages, Word or plain text); the work itself runs on
 * the shared progress card and ends on the shared result page. The first translation into a language asks before it
 * downloads the language pack, as the document screen's Translate does. Scanned pages are read first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TranslatePdfPage(
    uri: Uri,
    onDismiss: () -> Unit,
    languageOf: suspend (Context, Uri) -> String? = PdfTranslateTool::languageOf,
    onTranslate: (target: String, output: TranslationOutput, script: OcrScript) -> Unit
) {
    val context = LocalContext.current
    var target by rememberSaveable { mutableStateOf("en") }
    // F1024: a PDF already in the chosen language is said here, not after all its pages were read. Looked at once, as the page opens.
    val look by produceState<Look?>(null, uri) { value = Look(withTimeoutOrNull(LOOK_MS) { languageOf(context, uri) }) }
    var tapped by remember { mutableStateOf(false) }
    val same = look?.language == target
    var output by rememberSaveable { mutableStateOf(TranslationOutput.PDF) }
    var askDownloadFor by remember { mutableStateOf<String?>(null) }
    val downloadPrefs = remember { TranslationDownloadPrefs(context) }
    // Used only for scanned pages: the script chosen in Settings for reading scans.
    val script by produceState(OcrScript.LATIN) { value = SettingsStore(context).defaultOcrScript.first() }
    val targetLabel = TranslationEngine.labelFor(target, LocalConfiguration.current.locales[0])

    // A tap that came before the answer waits for it.
    LaunchedEffect(tapped, look) {
        if (!tapped || look == null) return@LaunchedEffect
        tapped = false
        if (!same) { if (downloadPrefs.isApproved(target)) onTranslate(target, output, script) else askDownloadFor = target }
    }

    askDownloadFor?.let { tag ->
        AlertDialog(
            onDismissRequest = { askDownloadFor = null },
            title = { Text(stringResource(R.string.doc_translate_download_title, targetLabel)) },
            text = { Text(stringResource(R.string.doc_translate_download_body)) },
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
        onAction = { tapped = true },
        actionEnabled = !same,
        actionSupport = if (same) stringResource(R.string.tools_translate_same_language, targetLabel) else null,
        demoToolId = "translate"
    ) {
        PickedFileRow(uri)
        ToolSection(stringResource(R.string.doc_translate_to)) {
            TranslateTargetMenu(selectedTag = target, onSelect = { target = it })
        }
        ToolSection(stringResource(R.string.tools_translate_make)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
