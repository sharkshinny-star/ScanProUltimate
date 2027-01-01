package com.example.scanpro.feature.tools.edit

import com.example.scanpro.feature.tools.ChoiceCard
import com.example.scanpro.feature.tools.ChoiceGroup
import com.example.scanpro.feature.tools.OcrScriptChoices
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.convert.FactRow
import com.example.scanpro.feature.tools.convert.FactsCard
import com.example.scanpro.feature.tools.convert.Survey
import com.example.scanpro.feature.tools.convert.rememberPdfSurvey
import com.example.scanpro.feature.tools.initialExcelOneSheet
import com.example.scanpro.feature.tools.initialOcrScript
import com.example.scanpro.feature.tools.rememberExcelOneSheet
import com.example.scanpro.feature.tools.rememberOcrScriptChoice
import com.example.scanpro.feature.tools.rememberPdfFacts
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.model.OcrScript
import com.example.scanpro.imaging.TextExportFormat
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.imaging.PdfTextSurvey

/**
 * A protected PDF that a tool or Insert pages reached: it is shown as [fileName], and [wrongPassword] is true when
 * the last password typed for it did not work. [attempt] numbers the questions, so each one opens a fresh dialog.
 */
data class SourcePasswordRequest(
    val fileName: String,
    val wrongPassword: Boolean,
    val attempt: Int,
    val purpose: PasswordPurpose
)

/** Why a protected PDF's password is asked for; picks the title, the question, the field's label and the "no password afterwards" note. */
enum class PasswordPurpose(
    @StringRes val prompt: Int, @StringRes val note: Int,
    @StringRes val title: Int = R.string.ui_pdf_password_title, @StringRes val label: Int = R.string.tools_password_label
) {
    /** PDF to Word, Excel or text reads the file's text. */
    TEXT(R.string.tools_source_password_prompt_text, R.string.tools_source_password_note_text),
    /** Insert pages takes pages from it. */
    INSERT(R.string.tools_source_password_prompt_insert, R.string.tools_source_password_note_insert),
    /** Any other tool opens it: an unlocked working copy is made for that tool. */
    OPEN(R.string.tools_source_password_prompt_open, R.string.tools_source_password_note_open),
    /** It opens, but forbids what the tool does: its permissions password is asked for. */
    PERMISSIONS(
        R.string.tools_source_password_prompt_permissions, R.string.tools_source_password_note_permissions,
        R.string.viewer_limit_change_title, R.string.r7_protect_permissions_label
    ),
    /** The same for a PDF that forbids copying, and a tool that takes its text or pictures out. */
    COPY(
        R.string.tools_source_password_prompt_copy, R.string.tools_source_password_note_permissions,
        R.string.viewer_limit_copy_title, R.string.r7_protect_permissions_label
    )
}

/**
 * Asks for the output (Word, Excel or plain text) and the writing system, which pages without text are read in.
 * [initialFormat] is the one chosen when the dialog opens: the PDF to Excel tile opens it on Excel.
 */
@Composable
internal fun PdfToTextDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (TextExportFormat, OcrScript, oneSheet: Boolean, tablesOnly: Boolean) -> Unit,
    initialFormat: TextExportFormat = TextExportFormat.WORD
) {
    val context = LocalContext.current
    var format by rememberSaveable { mutableStateOf(initialFormat) }
    var script by rememberSaveable { mutableStateOf(initialOcrScript(context)) }
    var oneSheet by rememberSaveable { mutableStateOf(initialExcelOneSheet(context)) }
    var tablesOnly by rememberSaveable { mutableStateOf(false) }
    // Before running (F211): which pages are copied and which are read with OCR, by the engine's own rule.
    val facts by rememberPdfFacts(uri)
    val surveyed by rememberPdfSurvey(uri) { PdfTextSurvey.of(it) }
    val result = surveyed
    val survey = (result as? Survey.Ready<PdfTextSurvey>)?.value
    // Excel's choices: every table on its own sheet or all on one, and whether text outside tables comes too.
    val offerOneSheet = format == TextExportFormat.EXCEL
    ToolPage(
        // One tool for Word, Excel and plain text (the PDF to Excel tile was merged into it).
        title = stringResource(R.string.tools_card_pdf2text),
        demoToolId = if (format == TextExportFormat.EXCEL) "pdf2excel" else "pdf2text",
        onClose = onDismiss,
        actionLabel = stringResource(
            when (format) {
                TextExportFormat.WORD -> R.string.tools_pdf2text_action_word
                TextExportFormat.EXCEL -> R.string.tools_pdf2text_action_excel
                TextExportFormat.TEXT -> R.string.tools_pdf2text_action_text
                TextExportFormat.POWERPOINT -> R.string.tools_pdf2text_action_pptx
            }
        ),
        onAction = {
            rememberOcrScriptChoice(context, script)
            if (offerOneSheet) rememberExcelOneSheet(context, oneSheet)
            onConfirm(format, script, offerOneSheet && oneSheet, offerOneSheet && tablesOnly)
        },
        actionEnabled = result != Survey.Failed,
        actionSupport = when {
            result == Survey.Failed -> stringResource(R.string.cvt_pdf_unreadable)
            result == Survey.Locked -> stringResource(R.string.cvt_text_locked)
            survey != null && survey.ocrPages > 0 -> pluralStringResource(R.plurals.cvt_text_ocr_support, survey.ocrPages, survey.ocrPages)
            else -> stringResource(R.string.tools_pdf2text_unprotected_note)
        }
    ) {
        PickedFileRow(uri)
        facts?.let { before ->
            val pages = before.pageCount ?: survey?.pageCount
            val label = when (format) {
                TextExportFormat.WORD -> stringResource(R.string.cvt_text_after_word)
                TextExportFormat.EXCEL -> if (oneSheet) pluralStringResource(R.plurals.cvt_text_after_sheets, 1, 1)
                    else stringResource(R.string.cvt_text_after_excel)
                TextExportFormat.TEXT -> stringResource(R.string.cvt_text_after_text)
                TextExportFormat.POWERPOINT -> stringResource(R.string.cvt_text_after_pptx)
            }
            PdfOutcomeRow(before, if (result == null) null else PdfOutcome(pages = pages, bytes = null, pagesLabel = label), sized = false)
        }
        if (survey != null) {
            FactsCard {
                FactRow(stringResource(R.string.cvt_text_fact_layer), survey.textPages.toString())
                FactRow(stringResource(R.string.cvt_text_fact_ocr), survey.ocrPages.toString())
            }
        }
        ToolHint(stringResource(R.string.tools_pdf2text_body))
        ToolSection(stringResource(R.string.tools_pdf2text_format)) {
            ChoiceGroup {
                ChoiceCard(format == TextExportFormat.WORD, stringResource(R.string.tools_pdf2text_word), { format = TextExportFormat.WORD })
                ChoiceCard(
                    format == TextExportFormat.EXCEL,
                    stringResource(R.string.tools_pdf2text_excel),
                    { format = TextExportFormat.EXCEL },
                    subtitle = stringResource(R.string.tools_pdf2text_excel_note)
                )
                ChoiceCard(
                    format == TextExportFormat.POWERPOINT,
                    stringResource(R.string.tools_pdf2text_pptx),
                    { format = TextExportFormat.POWERPOINT },
                    subtitle = stringResource(R.string.tools_pdf2text_pptx_note)
                )
                ChoiceCard(format == TextExportFormat.TEXT, stringResource(R.string.tools_pdf2text_plain), { format = TextExportFormat.TEXT })
            }
            if (offerOneSheet) {
                Row(
                    Modifier.fillMaxWidth().wrapContentHeight().heightIn(min = 48.dp).testTag("pdf2excel_one_sheet")
                        .toggleable(value = oneSheet, role = Role.Switch, onValueChange = { oneSheet = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.tools_pdf2excel_one_sheet), Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = oneSheet, onCheckedChange = null)
                }
                Row(
                    Modifier.fillMaxWidth().wrapContentHeight().heightIn(min = 48.dp).testTag("pdf2excel_tables_only")
                        .toggleable(value = tablesOnly, role = Role.Switch, onValueChange = { tablesOnly = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.tools_pdf2excel_tables_only), Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = tablesOnly, onCheckedChange = null)
                }
            }
        }
        ToolSection(stringResource(R.string.tools_ocr_language)) {
            OcrScriptChoices(selected = script, onSelect = { script = it })
        }
    }
}

/**
 * The password of a protected PDF that a tool or Insert pages needs. It says that what comes out has no password,
 * so a protected file never quietly turns into an unprotected one.
 */
@Composable
internal fun SourcePasswordDialog(
    request: SourcePasswordRequest,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val enterPasswordError = stringResource(R.string.tools_password_enter)
    val wrongError = if (request.wrongPassword) stringResource(R.string.tools_wrong_password_try_again) else null
    val shownError = errorText ?: wrongError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(request.purpose.title))
        },
        text = {
            Column {
                Text(
                    stringResource(request.purpose.prompt, request.fileName),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(request.purpose.note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorText = null },
                    label = {
                        Text(stringResource(request.purpose.label))
                    },
                    singleLine = true,
                    isError = shownError != null,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    // Password type even while shown, so the keyboard never learns or suggests it.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = stringResource(R.string.tools_password_toggle_visibility)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (shownError != null) {
                    Text(
                        shownError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (password.isEmpty()) errorText = enterPasswordError else onConfirm(password) }) {
                Text(stringResource(R.string.lock_unlock))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}
