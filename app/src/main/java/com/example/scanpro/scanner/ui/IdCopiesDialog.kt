package com.example.scanpro.scanner.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/**
 * Asked when both sides of an ID card are captured, before the page is made: the pair on the page once (No) or twice
 * (Yes). The same Material dialog as [com.example.scanpro.core.designsystem.ConfirmDialog], but No is an answer here and
 * not a cancel, so Back and a tap outside have their own way out: [onDismiss] makes nothing and keeps both sides.
 */
@Composable
internal fun IdCopiesDialog(onChoose: (copies: Int) -> Unit, onDismiss: () -> Unit) {
    val target = Modifier.widthIn(min = 64.dp).heightIn(min = 48.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.id_copies_message), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag(ID_COPIES_MESSAGE_TAG)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onChoose(2) }, modifier = target.testTag(ID_COPIES_YES_TAG)) { Text(stringResource(R.string.id_copies_yes)) }
        },
        dismissButton = {
            TextButton(onClick = { onChoose(1) }, modifier = target.testTag(ID_COPIES_NO_TAG)) { Text(stringResource(R.string.id_copies_no)) }
        }
    )
}

internal const val ID_COPIES_MESSAGE_TAG = "id_copies_message"
internal const val ID_COPIES_YES_TAG = "id_copies_yes"
internal const val ID_COPIES_NO_TAG = "id_copies_no"
