package com.example.scanpro.feature.document

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.rememberTextDraft
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.ui.rememberLeaveGuard

internal const val PAGE_TEXT_FIELD_TAG = "page_text_field"

/**
 * Corrects the words read from a page (F1020): the whole screen, from the first line. It was a small box that opened at the end of
 * a long text. The keyboard comes with a tap on the words, so the text can be read first.
 */
@Composable
internal fun PageTextEditor(pageNumber: Int, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val draft = rememberTextDraft(initial, selectAll = false, atStart = true)
    val canSave = draft.changed && draft.value.text.isNotBlank()
    val guard = rememberLeaveGuard({ draft.changed }, onDismiss, onSave = { onSave(draft.value.text) }.takeIf { canSave })
    val label = stringResource(R.string.doc_ocr_text)
    Dialog(onDismissRequest = guard::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().imePadding().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = guard::close, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_close))
                    }
                    Text(
                        stringResource(R.string.doc_page_n, pageNumber),
                        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    )
                    Button(enabled = canSave, onClick = { onSave(draft.value.text) }) { Text(stringResource(R.string.common_save), maxLines = 1) }
                }
                OutlinedTextField(
                    value = draft.value,
                    onValueChange = { draft.value = it },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag(PAGE_TEXT_FIELD_TAG).semantics { contentDescription = label }
                )
            }
        }
    }
}
