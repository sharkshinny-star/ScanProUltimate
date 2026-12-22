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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/**
 * How one [DecisionAction] looks: one filled primary, plain tonal or outlined choices, red-outline (or red-filled)
 * destructive ones, and [DESTRUCTIVE_TEXT]: red words only, a little apart from the choices above it.
 */
enum class DecisionStyle { PRIMARY, SECONDARY, OUTLINED, DESTRUCTIVE, DESTRUCTIVE_FILLED, DESTRUCTIVE_TEXT }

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
        DecisionStyle.OUTLINED -> OutlinedButton(action.onClick, mod, contentPadding = pad) { text() }
        DecisionStyle.DESTRUCTIVE_TEXT -> TextButton(
            action.onClick, Modifier.padding(top = 8.dp).then(mod), contentPadding = pad, colors = ButtonDefaults.textButtonColors(contentColor = error)
        ) { text() }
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
 * The one "you have unsaved changes" question (E24), the same in every editor: Save (filled), Keep editing (outlined) and,
 * a little apart, Leave without saving (red words). Back, a tap outside and a swipe down all keep editing. Without
 * [onSave] (an editor that cannot save as things stand) only the last two are offered. See [LeaveQuestion].
 */
@Composable
fun UnsavedChangesSheet(
    body: String?,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    onSave: (() -> Unit)? = null
) {
    val actions = listOfNotNull(
        onSave?.let { DecisionAction(stringResource(R.string.common_save), DecisionStyle.PRIMARY, "decision_save", it) },
        DecisionAction(stringResource(R.string.annotate_keep_editing), DecisionStyle.OUTLINED, "decision_keep", onKeepEditing),
        DecisionAction(stringResource(R.string.decision_discard_changes), DecisionStyle.DESTRUCTIVE_TEXT, "decision_discard", onDiscard)
    )
    DecisionSheet(title = stringResource(R.string.doc_discard_edits_title), body = body, actions = actions, onDismiss = onKeepEditing)
}
