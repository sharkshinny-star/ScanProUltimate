package com.example.scanpro.feature.tools.edit

import com.example.scanpro.feature.tools.kept.formPayload
import com.example.scanpro.feature.tools.kept.WorkDraft
import com.example.scanpro.feature.tools.kept.KeepWork
import com.example.scanpro.core.ui.LocalUnsavedWork
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.feature.tools.FormSession
import com.example.scanpro.feature.tools.OcrScriptChoices
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.ToolDemoCard
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.convert.FactRow
import com.example.scanpro.feature.tools.convert.FactsCard
import com.example.scanpro.feature.tools.convert.Survey
import com.example.scanpro.feature.tools.convert.rememberPdfSurvey
import com.example.scanpro.feature.tools.initialOcrScript
import com.example.scanpro.feature.tools.rememberOcrScriptChoice
import com.example.scanpro.feature.tools.rememberPdfFacts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.OcrWord
import com.example.scanpro.feature.tools.toolActionLabel
import com.example.scanpro.feature.viewer.PdfPermissionDialog
import com.example.scanpro.feature.viewer.PdfPermissionGate
import com.example.scanpro.feature.viewer.rememberPdfPermissionGate
import com.example.scanpro.imaging.FormField
import com.example.scanpro.imaging.FormFieldKind
import com.example.scanpro.imaging.FormFieldRules
import com.example.scanpro.imaging.SignatureState
import android.net.Uri
import androidx.compose.runtime.produceState
import com.example.scanpro.feature.tools.FormSaveMode
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveSheet
import com.example.scanpro.feature.tools.SaveTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.example.scanpro.imaging.PdfTextSurvey
import com.example.scanpro.core.designsystem.MainButton

/**
 * Full-screen list of a PDF form's fields with an input suited to each. Values live in the view model, so
 * nothing typed is lost on rotation; Save writes only the fields that changed.
 */
@Composable
internal fun FormFillDialog(
    session: FormSession,
    onValueChange: (String, String) -> Unit,
    /** Save: [flatten] is "Lock the answers into the page"; the request's target says new file or replace, and [Uri] is the file to replace. */
    onSave: (flatten: Boolean, request: SaveRequest, original: Uri?) -> Unit,
    /** The PDF "Replace the original" may overwrite, or null. Looked up off the main thread. */
    canReplaceFor: (Uri) -> Uri? = { null },
    /** The name offered for a new file, without ".pdf". Looked up off the main thread. */
    suggestedName: (Uri) -> String = { "filled" },
    /** Whether the PDF is digitally signed: Save then says first that the signature stops being valid. Run off the main thread. */
    signatureCheck: (Uri) -> SignatureState = { SignatureState.NOT_SIGNED },
    onClose: () -> Unit,
) {
    var askSave by rememberSaveable { mutableStateOf(value = false) }
    val original by produceState<Uri?>(null, session.uri) { value = withContext(Dispatchers.IO) { runCatching { canReplaceFor(session.uri) }.getOrNull() } }
    val offeredName by produceState("filled", session.uri) { value = withContext(Dispatchers.IO) { runCatching { suggestedName(session.uri) }.getOrDefault("filled") } }
    val signed = rememberSignatureState(session.uri, signatureCheck)
    // Chosen in the Save sheet, not saved yet: waiting for the signature check, or for the answer to its warning.
    var saveRequest by remember(session.uri) { mutableStateOf<SaveRequest?>(null) }
    val changed = session.changes.size
    // Save was asked for with every answer as it was: said here, as this window covers the screen's snackbar.
    var nothingChanged by rememberSaveable(session.values) { mutableStateOf(false) }
    val missing = FormFieldRules.missingRequired(session.fields, session.values)
    val guard = rememberLeaveGuard({ changed > 0 }, onClose, onSave = { askSave = true }.takeIf { missing.isEmpty() })
    val close = guard::close
    val unsavedWork = LocalUnsavedWork.current
    KeepWork(session.values) { session.changes.takeIf { it.isNotEmpty() }?.let { answers -> WorkDraft({ 0 }) { formPayload(answers) } } }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        LeaveQuestion(guard)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(stringResource(R.string.tools_form_fill_form)) },
                    navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } }
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().bottomBarPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp).centredWidth()) {
                        if (missing.isNotEmpty()) {
                            Text(
                                pluralStringResource(
                                    R.plurals.tools_form_required_missing,
                                    missing.size,
                                    missing.size,
                                    missing.take(3).joinToString { it.label } + if (missing.size > 3) "…" else ""
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        } else if (nothingChanged) {
                            Text(
                                stringResource(R.string.msg_tools_form_nothing_changed),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }
                        MainButton(onClick = { askSave = true }, enabled = missing.isEmpty(), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(if (changed == 0) stringResource(R.string.common_save) else pluralStringResource(R.plurals.tools_form_save_changes, changed, changed))
                        }
                    }
                }
            }
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).centredWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // How the tool works, folded away with a tap (F211).
                item(key = "demo", contentType = "demo") { ToolDemoCard("fill") }
                item {
                    Text(
                        pluralStringResource(R.plurals.tools_form_field_count, session.fields.size, session.fields.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(session.fields, key = { it.name }, contentType = { "form_field_item" }) { field ->
                    FieldInput(field, session.values[field.name] ?: field.value) { onValueChange(field.name, it) }
                }
            }
        }
    }

    val chosen = saveRequest
    if (askSave && chosen != null) {
        SignedSaveQuestion(
            chosen, signed,
            onSave = {
                askSave = false
                saveRequest = null
                onSave(chosen.formMode == FormSaveMode.LOCK_ANSWERS, chosen, original.takeIf { chosen.target == SaveTarget.REPLACE_ORIGINAL })
            },
            onCancel = { askSave = false; saveRequest = null; unsavedWork?.saveCancelled() }
        )
    } else if (askSave) {
        SaveSheet(
            family = "form",
            suggestedName = offeredName,
            canReplace = original != null,
            formOptions = true,
            onSave = { request ->
                // Locking the answers changes the PDF even when no answer did; keeping it fillable would save nothing.
                if (changed == 0 && request.formMode != FormSaveMode.LOCK_ANSWERS) {
                    askSave = false
                    nothingChanged = true
                    unsavedWork?.saveCancelled()
                } else saveRequest = request
            },
            onDismiss = { askSave = false; unsavedWork?.saveCancelled() }
        )
    }
}

/** The answer rows touch each other, so each is a full touch target itself: a tap goes to the row it lands on (firstuse-2). */
private val ANSWER_ROW_MIN_HEIGHT = 48.dp

@Composable
private fun FieldInput(field: FormField, value: String, onChange: (String) -> Unit) {
    val enabled = !field.readOnly
    val label = when {
        field.readOnly -> stringResource(R.string.tools_form_read_only_label, field.label)
        field.required -> "${field.label} *"
        else -> field.label
    }
    when (field.kind) {
        FormFieldKind.TEXT -> OutlinedTextField(
            value = value,
            onValueChange = { onChange(if (field.maxLength > 0) it.take(field.maxLength) else it) },
            label = { Text(label) },
            enabled = enabled,
            singleLine = !field.multiline,
            minLines = if (field.multiline) 3 else 1,
            supportingText = if (field.maxLength > 0) {
                { Text(stringResource(R.string.tools_form_char_count, value.length, field.maxLength)) }
            } else null,
            modifier = Modifier.fillMaxWidth()
        )

        FormFieldKind.CHECKBOX -> Row(
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.5f)
                .heightIn(min = ANSWER_ROW_MIN_HEIGHT)
                .toggleable(
                    value = FormFieldRules.isChecked(value),
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { onChange(if (it) FormFieldRules.CHECKED else "") }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = FormFieldRules.isChecked(value), onCheckedChange = null, enabled = enabled)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }

        FormFieldKind.RADIO -> Column(Modifier.alpha(if (enabled) 1f else 0.5f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            field.options.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = ANSWER_ROW_MIN_HEIGHT)
                        .selectable(selected = value == option.value, enabled = enabled, role = Role.RadioButton) { onChange(option.value) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = value == option.value, onClick = null, enabled = enabled)
                    Spacer(Modifier.width(8.dp))
                    Text(option.label)
                }
            }
            if (value.isNotEmpty() && enabled) {
                TextButton(onClick = { onChange("") }) { Text(stringResource(R.string.tools_form_clear_choice)) }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp))
        }

        FormFieldKind.CHOICE -> {
            var expanded by rememberSaveable(field.name) { mutableStateOf(false) }
            val shown = field.options.firstOrNull { it.value == value }?.label ?: value
            ExposedDropdownMenuBox(expanded = expanded && enabled, onExpandedChange = { if (enabled) expanded = it }) {
                OutlinedTextField(
                    value = shown,
                    onValueChange = { if (field.editable) onChange(it) },
                    readOnly = !field.editable,
                    enabled = enabled,
                    label = { Text(label) },
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(if (field.editable) ExposedDropdownMenuAnchorType.PrimaryEditable else ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
                )
                ExposedDropdownMenu(
                    expanded = expanded && enabled,
                    onDismissRequest = { expanded = false },
                ) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.tools_form_none)) }, onClick = { onChange(""); expanded = false })
                    field.options.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) }, onClick = { onChange(option.value); expanded = false })
                    }
                }
            }
        }

        FormFieldKind.MULTI_CHOICE -> Column(Modifier.alpha(if (enabled) 1f else 0.5f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            val chosen = FormFieldRules.multiValues(value).toSet()
            field.options.forEach { option ->
                val on = option.value in chosen
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = ANSWER_ROW_MIN_HEIGHT)
                        .toggleable(value = on, enabled = enabled, role = Role.Checkbox) { checked ->
                            // Kept in the form's own option order.
                            val next = field.options.map { it.value }.filter { if (it == option.value) checked else it in chosen }
                            onChange(FormFieldRules.joinMulti(next))
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = on, onCheckedChange = null, enabled = enabled)
                    Spacer(Modifier.width(8.dp))
                    Text(option.label)
                }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp))
        }
    }
}

/** Asks which language the PDF is in before "Make searchable" reads it, with a quick read of page 1 shown boxed (T10). */
@Composable
internal fun OcrScriptDialog(uri: Uri, permissions: PdfPermissionGate, onDismiss: () -> Unit, onConfirm: (OcrScript, pages: Set<Int>?) -> Unit) {
    val reader = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel<OcrPreviewViewModel>()
    OcrScriptDialogContent(uri, onDismiss, onConfirm, reader = reader::read, permissions = permissions)
}

/**
 * The page itself. [reader] reads page 1 for the boxed preview (ML Kit in the app, a fixture in tests); [pageBitmap]
 * stands in for the rendered first page where the PDF renderer is not available. The language starts on what the first
 * read detects, unless the person has chosen one; choosing one reads the page again in it.
 */
@Composable
internal fun OcrScriptDialogContent(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (OcrScript, pages: Set<Int>?) -> Unit,
    reader: OcrPageReader,
    pageBitmap: android.graphics.Bitmap? = null,
    // A PDF that forbids copying does not give its words away here either, unless its permissions password is typed.
    permissions: PdfPermissionGate = rememberPdfPermissionGate(uri)
) {
    val context = LocalContext.current
    // The last script used, or the app language's (Hindi starts on Devanagari) rather than always Latin.
    var script by rememberSaveable { mutableStateOf(initialOcrScript(context)) }
    var chosenByHand by rememberSaveable { mutableStateOf(false) }
    // Before running (F211): how many pages will be read and how many already have text, by the engine's own rule.
    val facts by rememberPdfFacts(uri)
    var chosen by rememberSaveable(stateSaver = PageSetSaver) { mutableStateOf<Set<Int>>(emptySet()) }
    var allPages by rememberSaveable { mutableStateOf(true) }
    val surveyed by rememberPdfSurvey(uri) { PdfTextSurvey.of(it) }
    val result = surveyed
    val survey = (result as? Survey.Ready<PdfTextSurvey>)?.value
    val nothingToRead = (survey != null) && (survey.ocrPages == 0)
    val noPagesChosen = !allPages && chosen.isEmpty()
    val unreadable = result == Survey.Locked || result == Survey.Failed

    // T10: a quick read of page 1. Detects the language until one is chosen by hand, then reads again in that one.
    val page = pageBitmap ?: facts?.firstPage
    var words by remember { mutableStateOf<List<OcrWord>?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(permissions) { permissions.read() }
    PdfPermissionDialog(permissions)
    LaunchedEffect(page, if (chosenByHand) script else null) {
        val bitmap = page ?: return@LaunchedEffect
        words = null
        copied = null
        if (chosenByHand) {
            words = try { reader(bitmap, script) } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (_: Throwable) { emptyList() }
        } else {
            val found = OcrScriptGuess.detect(script) { reader(bitmap, it) }
            script = found.script
            words = found.words
        }
    }
    ToolPage(
        title = stringResource(R.string.tools_ocr_title),
        onClose = onDismiss,
        actionLabel = toolActionLabel("ocr", (if (allPages) survey?.ocrPages else chosen.size.takeIf { survey != null })),
        onAction = {
            rememberOcrScriptChoice(context, script)
            onConfirm(script, if (allPages) null else chosen)
        },
        actionEnabled = !nothingToRead && !unreadable && !noPagesChosen,
        actionSupportIsHint = !unreadable && !nothingToRead,
        actionSupport = when {
            result == null -> stringResource(R.string.cvt_checking_pages)
            result == Survey.Locked -> stringResource(R.string.cvt_pdf_locked)
            result == Survey.Failed -> stringResource(R.string.cvt_pdf_unreadable)
            nothingToRead -> stringResource(R.string.cvt_ocr_nothing)
            noPagesChosen -> stringResource(R.string.prr_choose_some)
            else -> stringResource(R.string.cvt_ocr_support)
        },
        demoToolId = "ocr"
    ) {
        PickedFileRow(uri)
        facts?.let { before -> PdfOutcomeRow(before, if (result == null) null else PdfOutcome(pages = before.pageCount, bytes = null), sized = false) }
        if (survey != null) {
            FactsCard {
                FactRow(stringResource(R.string.cvt_text_fact_ocr), survey.ocrPages.toString())
                FactRow(stringResource(R.string.cvt_text_fact_layer), survey.textPages.toString())
            }
        }
        if (page != null) {
            ToolSection(stringResource(R.string.r7_ocr_preview_title)) {
                OcrWordsPreview(page, words.orEmpty(), onCopied = { copied = it }, permissions = permissions)
                OcrPreviewCaption(copied, words?.size, reading = words == null)
            }
        }
        ToolHint(stringResource(R.string.tools_ocr_body))
        ToolSection(stringResource(R.string.edit_section_pages)) {
            PageRangeRow(uri, facts?.pageCount, if (allPages) null else chosen, { picked -> allPages = picked == null; chosen = picked ?: emptySet() })
        }
        ToolSection(stringResource(R.string.tools_ocr_language)) {
            OcrScriptChoices(selected = script, onSelect = { script = it; chosenByHand = true })
        }
    }
}
