package com.example.scanpro.core.ui

import com.example.scanpro.core.text.takeWhole
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction

internal const val FOLDER_NAME_FIELD_TAG = "folder-name-field"
internal const val SUGGESTED_FOLDER_ROW_TAG = "folder-suggested-row"
internal const val SUGGESTED_FOLDER_CHIP_TAG = "folder-suggested-chip"

/**
 * W5-B: "Save to [folder]?" under the review's Name and Folder cells. One tap applies it; nothing is created (the folder
 * already exists). One line, ellipsised, at most 64 dp high, so it stays a chip however long the folder's name is.
 */
@Composable
internal fun SuggestedFolderChip(folder: String, onApply: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val label = stringResource(R.string.r5_folder_suggest, folder)
    AssistChip(
        onClick = onApply,
        enabled = enabled,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = modifier.heightIn(max = 64.dp).testTag(SUGGESTED_FOLDER_CHIP_TAG).semantics { contentDescription = label }
    )
}

/**
 * Picks an existing folder, types a new one, or chooses no folder (confirmed as ""). Used to move documents in Files
 * and to choose where a new scan is saved. Tapping a folder in the list confirms it at once (U4); the field and the
 * button are for a new name.
 */
@Composable
internal fun FolderPickerDialog(
    title: String,
    confirmLabel: String,
    folders: List<String>,
    initial: String = "",
    /** W5-B: an existing folder the scan probably belongs in; listed first and marked, tapped like any other. */
    suggested: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    // Saveable, so a half-typed name survives turning the phone.
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            // H19: a close X beside the title in place of a lonely Cancel button.
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f))
                androidx.compose.material3.IconButton(onClick = onDismiss, modifier = Modifier.testTag("folder-picker-close")) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.phone_files_close))
                }
            }
        },
        text = {
            FolderPickerFields(name, { name = it }, folders, onDone = { if (name.isNotBlank()) onConfirm(name.trim()) }, onPick = { onConfirm(it) }, suggested = suggested)
        },
        confirmButton = {
            Button(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = { onConfirm("") }) { Text(stringResource(R.string.lib_no_folder)) }
        }
    )
}

/** The dialog's body, apart from its window, so a layout test can render the real field and folder list. */
@Composable
internal fun FolderPickerFields(
    name: String,
    onNameChange: (String) -> Unit,
    folders: List<String>,
    onDone: () -> Unit,
    /** A tap on an existing folder. The dialog confirms it; by default it only fills the field. */
    onPick: (String) -> Unit = onNameChange,
    suggested: String? = null
) {
    Column {
        OutlinedTextField(
            value = name,
            onValueChange = { onNameChange(it.takeWhole(80)) },
            label = { Text(stringResource(R.string.lib_rename_folder_label)) },
            placeholder = { Text(stringResource(R.string.lib_folder_name_placeholder)) },
            singleLine = true,
            // Done on the keyboard confirms, as the button does (F427).
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().testTag(FOLDER_NAME_FIELD_TAG)
        )
        if (folders.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 240.dp)) {
                // The suggested folder (only ever one that exists) comes first, marked "Suggested".
                val shown = if (suggested != null && suggested in folders) listOf(suggested) + (folders - suggested) else folders
                items(shown, key = { it }, contentType = { "folder_item" }) { existing ->
                    TextButton(onClick = { onPick(existing) }, modifier = Modifier.fillMaxWidth().then(if (existing == suggested) Modifier.testTag(SUGGESTED_FOLDER_ROW_TAG) else Modifier)) {
                        Icon(Icons.Rounded.Folder, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(existing, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (existing == suggested) {
                                Text(
                                    stringResource(R.string.r5_folder_suggested),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
