package com.example.scanpro.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R

/** Asked before a full-screen editor closes with edits that have not been applied. */
@Composable
fun DiscardEditsDialog(onKeepEditing: () -> Unit, onDiscard: () -> Unit) {
    UnsavedChangesSheet(
        title = stringResource(R.string.doc_discard_edits_title),
        body = stringResource(R.string.doc_discard_edits_body),
        onDiscard = onDiscard,
        onKeepEditing = onKeepEditing
    )
}
