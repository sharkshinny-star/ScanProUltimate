package com.example.scanpro.core.ui

import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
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
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    // Saveable, so a half-typed name survives turning the phone.
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FolderPickerFields(name, { name = it }, folders, onDone = { if (name.isNotBlank()) onConfirm(name.trim()) }, onPick = { onConfirm(it) })
        },
        confirmButton = {
            Button(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onConfirm("") }) { Text(stringResource(R.string.lib_no_folder)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
            }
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
    onPick: (String) -> Unit = onNameChange
) {
    Column {
        OutlinedTextField(
            value = name,
            onValueChange = { onNameChange(it.take(80)) },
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
                items(folders, key = { it }, contentType = { "folder_item" }) { existing ->
                    TextButton(onClick = { onPick(existing) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Folder, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(existing, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
