package com.example.scanpro.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** How one [DecisionAction] looks: one filled primary, plain tonal choices, and red-outline (or red-filled) destructive ones. */
enum class DecisionStyle { PRIMARY, SECONDARY, DESTRUCTIVE, DESTRUCTIVE_FILLED }

/** One big action card of a [DecisionSheet]. [label] wraps to as many lines as it needs. */
data class DecisionAction(
    val label: String,
    val style: DecisionStyle = DecisionStyle.SECONDARY,
    val tag: String? = null,
    val onClick: () -> Unit
)

/**
 * A decision as a bottom sheet (plan A4): [title], an optional [body] and [header] (a thumbnail and a count, say), then 2 to
 * 4 big action cards. There is no Cancel button: swiping the sheet down, tapping outside or pressing Back calls
 * [onDismiss], which always means "keep things as they are / not now".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecisionSheet(
    title: String,
    actions: List<DecisionAction>,
    onDismiss: () -> Unit,
    body: String? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        DecisionSheetContent(title, actions, body, header)
    }
}

/** The sheet's contents without the window, so layouts can be tested and reused. Scrolls when the screen is short. */
@Composable
fun DecisionSheetContent(
    title: String,
    actions: List<DecisionAction>,
    body: String? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("decision_title"))
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (header != null) header()
        Spacer(Modifier.height(2.dp))
        actions.forEach { DecisionCard(it) }
    }
}

@Composable
private fun DecisionCard(action: DecisionAction) {
    val mod = Modifier.fillMaxWidth().heightIn(min = 56.dp).let { if (action.tag != null) it.testTag(action.tag) else it }
    val pad = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    val text: @Composable () -> Unit = { Text(action.label, textAlign = TextAlign.Center) }
    val error = MaterialTheme.colorScheme.error
    when (action.style) {
        DecisionStyle.PRIMARY -> Button(action.onClick, mod, contentPadding = pad) { text() }
        DecisionStyle.SECONDARY -> FilledTonalButton(action.onClick, mod, contentPadding = pad) { text() }
        DecisionStyle.DESTRUCTIVE -> OutlinedButton(
            action.onClick, mod, contentPadding = pad, border = BorderStroke(1.5.dp, error),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = error)
        ) { text() }
        DecisionStyle.DESTRUCTIVE_FILLED -> Button(
            action.onClick, mod, contentPadding = pad,
            colors = ButtonDefaults.buttonColors(containerColor = error, contentColor = MaterialTheme.colorScheme.onError)
        ) { text() }
    }
}

/**
 * E24: the one "you have unsaved changes" sheet. With [onSave] it offers Save (filled) and Discard (red outline); without
 * it (editors that save from their top bar) Keep editing is the filled choice. Swiping down always keeps editing.
 */
@Composable
fun UnsavedChangesSheet(
    title: String,
    body: String?,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    onSave: (() -> Unit)? = null
) {
    val discard = DecisionAction(androidx.compose.ui.res.stringResource(com.example.scanpro.R.string.decision_discard_changes), DecisionStyle.DESTRUCTIVE, "decision_discard", onDiscard)
    val actions = if (onSave != null) {
        listOf(DecisionAction(androidx.compose.ui.res.stringResource(com.example.scanpro.R.string.common_save), DecisionStyle.PRIMARY, "decision_save", onSave), discard)
    } else {
        listOf(
            DecisionAction(androidx.compose.ui.res.stringResource(com.example.scanpro.R.string.annotate_keep_editing), DecisionStyle.PRIMARY, "decision_keep", onKeepEditing),
            discard
        )
    }
    DecisionSheet(title = title, body = body, actions = actions, onDismiss = onKeepEditing)
}
