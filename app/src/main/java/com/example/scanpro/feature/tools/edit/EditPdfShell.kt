package com.example.scanpro.feature.tools.edit

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.TaskRing
import com.example.scanpro.feature.tools.image.AddImagePage

/** The open editor's own Undo and Redo, handed to the mode bar, which also steps back into earlier modes. */
internal class EditorUndo(
    val canUndo: Boolean, val canRedo: Boolean, val undo: () -> Unit, val redo: () -> Unit,
    /** Drawn at the start of the bar (Back and the page counter of the text editor), so the editor needs no header row of its own. */
    val leading: (@Composable () -> Unit)? = null
) {
    companion object {
        val None = EditorUndo(false, false, {}, {})
    }
}

/** What an editor shown inside the Edit PDF screen gets from it (P2-1). Null when the editor is opened on its own. */
internal class EditHost(
    /** The mode bar, drawn under the editor's own header. */
    val bar: @Composable (EditorUndo) -> Unit,
    /** Back or close: the screen asks Save, Discard or Keep editing. */
    val onClose: () -> Unit,
    /** The text editor started or stopped waiting for the tap that places new text (Add text mode). */
    val onAdding: (Boolean) -> Unit = {},
    /** The editor is busy on its own (Replace all is searching): the mode bar waits, so nothing is switched away mid-change. */
    val onBusy: (Boolean) -> Unit = {},
    /** The page the editor now shows (0-based), so Image or stamp opens on that page and not on the first (W1-D). */
    val onPage: (Int) -> Unit = {}
)

internal const val EDIT_MODE_BAR_TAG = "edit_mode_bar"
internal const val EDIT_SAVE_TAG = "edit_mode_save"
internal const val EDIT_SAVE_ORIGINAL_TAG = "edit_save_original"
internal const val EDIT_SAVE_COPY_TAG = "edit_save_copy"
internal const val EDIT_SAVE_CHECKING_TAG = "edit_save_checking"

/**
 * The one Edit PDF screen (P2-1 steps 1 and 3): the existing editors, each with the same mode bar (Edit text, Add text,
 * Mark up, Image or stamp, Undo, Redo, Save). Leaving a mode writes its changes into a working copy; Undo with nothing
 * left in the open mode steps back into the one before, one change at a time. Save hands everything to [onSave].
 */
@Composable
internal fun EditPdfShell(
    session: EditPdfSessionViewModel,
    text: EditPdfTextViewModel,
    annotate: AnnotatePdfViewModel,
    /** The PDF's own name without ".pdf", for the saved file's name. */
    fileName: String,
    onSave: (EditSessionState, PendingEdits?, String) -> Unit,
    onClosed: () -> Unit,
    /** Save to the original (PLAN-edit-3): null when the opened PDF cannot be written, so only Save a copy is offered. */
    onSaveToOriginal: ((EditSessionState, PendingEdits?) -> Unit)? = null,
    /** The opened PDF is digitally signed: Save to the original warns first that the signature stops being valid, and Save a copy that the copy's signature is not valid. */
    originalSigned: Boolean = false,
    /** The signed-PDF check is still running (m10): Save waits for it, so a fast tap cannot skip the warning. */
    signedChecking: Boolean = false,
    /** The check could not tell (too slow, or a password): [originalSigned] is set and the warnings say "might be signed" (m-c). */
    signedUnsure: Boolean = false
) {
    val current by session.state.collectAsStateWithLifecycle()
    val state = current ?: return
    val busy by session.busy.collectAsStateWithLifecycle()
    val failure by session.failure.collectAsStateWithLifecycle()
    val annotateState by annotate.state.collectAsStateWithLifecycle()
    val signState by session.sign.state.collectAsStateWithLifecycle()
    var addTextRequest by rememberSaveable { mutableIntStateOf(0) }
    var askClose by rememberSaveable { mutableStateOf(false) }
    var askSave by rememberSaveable { mutableStateOf(false) }
    // The name typed in the editor's own Save panel, kept for the Save dialog (blank: the suggested name).
    var typedName by rememberSaveable { mutableStateOf("") }
    var editorBusy by remember { mutableStateOf(false) }
    // The page the open editor last showed: Image or stamp previews and places on it.
    var shownPage by rememberSaveable { mutableIntStateOf(0) }
    val base = Uri.parse(state.base)

    // Read here (not only inside the handlers) so the bar's Save follows each change.
    val textEdits = text.edits
    val pending: PendingEdits? = when (state.mode.editor) {
        EditorKind.TEXT -> PendingEdits.Text(TextSnapshot(textEdits, text.history.toList())).takeUnless { it.isEmpty }
        EditorKind.MARK_UP -> PendingEdits.MarkUp(MarkUpSnapshot(annotateState.annotations, annotateState.undo)).takeUnless { it.isEmpty }
        EditorKind.IMAGE -> null
        EditorKind.SIGN -> PendingEdits.Sign(SignSnapshot(signState.placements, signState.undo)).takeUnless { it.isEmpty }
    }
    val hasChanges = state.applied || pending != null

    // Mark up works in its view model: open it on this mode's PDF; leaving with nothing drawn just closes it.
    LaunchedEffect(state.mode, state.base) {
        val open = annotate.state.value
        if (state.mode == EditMode.MARK_UP) {
            if (open.uri?.toString() != state.base) annotate.open(base)
        } else if (open.uri != null && open.annotations.isEmpty()) {
            annotate.close()
        }
        if (state.mode.editor != EditorKind.TEXT && text.edits.isEmpty()) text.clear()
    }

    val clearEditor: (EditorKind) -> Unit = { kind ->
        when (kind) {
            EditorKind.TEXT -> text.clear()
            EditorKind.MARK_UP -> annotate.close()
            EditorKind.IMAGE -> Unit
            EditorKind.SIGN -> session.sign.clear()
        }
    }
    val onMode: (EditMode) -> Unit = { next ->
        val leaving = state.mode.editor
        if (next == EditMode.ADD_TEXT) addTextRequest++
        session.switchMode(next, pending) { clearEditor(leaving) }
    }
    val stepBack: () -> Unit = { stepBackIntoEditor(session, text, annotate) }
    val close: () -> Unit = {
        if (hasChanges) askClose = true else { clearEditor(state.mode.editor); session.close(); onClosed() }
    }
    val bar: @Composable (EditorUndo) -> Unit = { undo ->
        EditModeBar(
            mode = state.mode,
            onMode = onMode,
            // With changes still in the open editor but no Undo step for them (its history did not survive the app being
            // ended, or is longer than what is kept), going back a mode would throw those changes away: not offered.
            canUndo = undo.canUndo || (state.applied && pending == null),
            canRedo = undo.canRedo,
            leading = undo.leading,
            onUndo = { if (undo.canUndo) undo.undo() else if (pending == null) stepBack() },
            onRedo = undo.redo,
            canSave = hasChanges,
            onSave = { askSave = true },
            enabled = !busy && !editorBusy
        )
    }
    val host = EditHost(
        bar = bar,
        onClose = close,
        onBusy = { editorBusy = it },
        onPage = { shownPage = it },
        onAdding = { adding ->
            if (!adding && state.mode == EditMode.ADD_TEXT) session.switchMode(EditMode.EDIT_TEXT, null)
            if (adding && state.mode == EditMode.EDIT_TEXT) session.switchMode(EditMode.ADD_TEXT, null)
        }
    )

    when (state.mode.editor) {
        EditorKind.TEXT -> EditPdfTextEditor(
            uri = base,
            suggestedName = "$fileName edited",
            onDismiss = close,
            onSave = { _, name -> typedName = name; askSave = true },
            changes = text,
            host = host,
            addTextRequest = addTextRequest,
            startAdding = state.mode == EditMode.ADD_TEXT
        )
        EditorKind.MARK_UP -> if (annotateState.uri?.toString() == state.base) AnnotatePdfEditor(
            viewModel = annotate,
            onDismiss = close,
            onConfirm = { _, _ -> askSave = true },
            host = host
        )
        EditorKind.IMAGE -> AddImagePage(
            uri = base,
            onDismiss = close,
            onConfirm = session::applyImage,
            host = host,
            pageIndex = shownPage
        )
        EditorKind.SIGN -> SignModePage(
            uri = base,
            draft = session.sign,
            pageIndex = shownPage,
            onClose = close,
            host = host
        )
    }

    if (busy) {
        Dialog(onDismissRequest = {}) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    TaskRing(size = 28.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.edit_session_applying), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    if (failure != 0) {
        AlertDialog(
            onDismissRequest = session::clearFailure,
            text = { Text(stringResource(failure)) },
            confirmButton = { TextButton(onClick = session::clearFailure) { Text(stringResource(R.string.common_close)) } }
        )
    }
    if (askClose) {
        AlertDialog(
            onDismissRequest = { askClose = false },
            title = { Text(stringResource(R.string.edit_session_close_title)) },
            text = { Text(stringResource(R.string.tools_edit_discard_body)) },
            confirmButton = { TextButton(onClick = { askClose = false; askSave = true }) { Text(stringResource(R.string.common_save)) } },
            dismissButton = {
                Row {
                    TextButton(onClick = { askClose = false; clearEditor(state.mode.editor); session.close(); onClosed() }) {
                        Text(stringResource(R.string.tools_edit_discard), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { askClose = false }) { Text(stringResource(R.string.annotate_keep_editing)) }
                }
            }
        )
    }
    if (askSave) {
        EditSaveDialog(
            suggested = saveNameOffered(typedName, "$fileName edited"),
            onDismiss = { askSave = false; typedName = "" },
            onSaveCopy = { name -> askSave = false; typedName = ""; onSave(state, pending, name) },
            onSaveToOriginal = onSaveToOriginal?.let { save -> { askSave = false; typedName = ""; save(state, pending) } },
            originalSigned = originalSigned,
            signedChecking = signedChecking,
            signedUnsure = signedUnsure
        )
    }
}

/**
 * Asks for the saved file's name. Save a copy writes a new PDF to Made with tools; the original is not changed. When
 * [onSaveToOriginal] is given (the opened PDF can be written), Save to the original replaces it, keeping the version
 * before the edits in Made with tools; a signed PDF ([originalSigned]) asks first, as the signature stops being valid,
 * and so does Save a copy of it, as the copy's signature is not valid either.
 */
@Composable
internal fun EditSaveDialog(
    suggested: String,
    onDismiss: () -> Unit,
    onSaveCopy: (String) -> Unit,
    onSaveToOriginal: (() -> Unit)? = null,
    originalSigned: Boolean = false,
    /** The signed-PDF check has not finished: both Save buttons wait for it (m10), so no warning is skipped by a fast tap. */
    signedChecking: Boolean = false,
    /** The check could not tell whether the PDF is signed: the warnings say it might be (m-c). */
    signedUnsure: Boolean = false
) {
    var name by rememberSaveable { mutableStateOf(suggested) }
    var askSigned by rememberSaveable { mutableStateOf(false) }
    var askSignedCopy by rememberSaveable { mutableStateOf(false) }
    if (askSigned && onSaveToOriginal != null) {
        SignedOriginalWarning(onConfirm = { askSigned = false; onSaveToOriginal() }, onDismiss = { askSigned = false }, unsure = signedUnsure)
        return
    }
    // A copy of a signed PDF carries no valid signature either (W1-D): said before it is made, as for the original.
    if (askSignedCopy) {
        SignedCopyWarning(onConfirm = { askSignedCopy = false; onSaveCopy(name.trim()) }, onDismiss = { askSignedCopy = false }, unsure = signedUnsure)
        return
    }
    val saveCopy = {
        when (saveStepFor(signedChecking, originalSigned)) {
            SaveStep.WAIT -> Unit
            SaveStep.WARN -> askSignedCopy = true
            SaveStep.SAVE -> onSaveCopy(name.trim())
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_session_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(120) },
                    label = { Text(stringResource(R.string.edit_session_save_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) saveCopy() }),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.edit_session_save_copy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (signedChecking) {
                    Text(
                        stringResource(R.string.ep2_sign_checking),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(EDIT_SAVE_CHECKING_TAG)
                    )
                }
                if (onSaveToOriginal != null) {
                    SaveToOriginalChoice(
                        enabled = !signedChecking,
                        onClick = {
                            when (saveStepFor(signedChecking, originalSigned)) {
                                SaveStep.WAIT -> Unit
                                SaveStep.WARN -> askSigned = true
                                SaveStep.SAVE -> onSaveToOriginal()
                            }
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = saveCopy, enabled = name.isNotBlank() && !signedChecking, modifier = Modifier.testTag(EDIT_SAVE_COPY_TAG)) { Text(stringResource(R.string.edit_session_save_copy)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** What a tap on a Save button does (m10): nothing until the signed-PDF check has finished, then ask first when it is signed. */
internal enum class SaveStep { WAIT, WARN, SAVE }

internal fun saveStepFor(signedChecking: Boolean, originalSigned: Boolean): SaveStep = when {
    signedChecking -> SaveStep.WAIT
    originalSigned -> SaveStep.WARN
    else -> SaveStep.SAVE
}

/** Save to the original's note and button, inside the Save dialog's column; the button is a 48 dp target. */
@Composable
internal fun SaveToOriginalChoice(enabled: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.edit_session_save_original_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp).testTag(EDIT_SAVE_ORIGINAL_TAG)
        ) { Text(stringResource(R.string.edit_session_save_original)) }
    }
}

/** Asked before saving over a digitally signed PDF: the saved file's signature stops being valid. */
@Composable
internal fun SignedOriginalWarning(onConfirm: () -> Unit, onDismiss: () -> Unit, unsure: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (unsure) R.string.ep2_fix_signed_unsure_title else R.string.edit_session_signed_title)) },
        text = { Text(stringResource(if (unsure) R.string.ep2_fix_signed_unsure_body else R.string.edit_session_signed_body)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.edit_session_signed_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** Asked before saving a copy of a digitally signed PDF: the copy's signature is not valid, the original is untouched. */
@Composable
internal fun SignedCopyWarning(onConfirm: () -> Unit, onDismiss: () -> Unit, unsure: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (unsure) R.string.ep2_fix_signed_unsure_title else R.string.edit_session_signed_title)) },
        text = { Text(stringResource(if (unsure) R.string.ep2_fix_signed_unsure_copy_body else R.string.ep1_signed_copy_body)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.ep1_signed_copy_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

private fun EditMode.label(): Int = when (this) {
    EditMode.EDIT_TEXT -> R.string.edit_session_mode_edit_text
    EditMode.ADD_TEXT -> R.string.edit_session_mode_add_text
    EditMode.MARK_UP -> R.string.edit_session_mode_mark_up
    EditMode.IMAGE -> R.string.edit_session_mode_image
    EditMode.SIGN -> R.string.edit_session_mode_sign
}

private fun EditMode.icon(): ImageVector = when (this) {
    EditMode.EDIT_TEXT -> Icons.Default.EditNote
    EditMode.ADD_TEXT -> Icons.Default.TextFields
    EditMode.MARK_UP -> Icons.Default.BorderColor
    EditMode.IMAGE -> Icons.Default.AddPhotoAlternate
    EditMode.SIGN -> Icons.Default.Draw
}

/**
 * The mode bar: the modes (scrolling sideways when they do not fit), then Undo, Redo and Save, which stay in
 * place. A fixed 56 dp tall row: it sits inside each editor's column (project rule after F294: bounded sizes in a bar).
 */
@Composable
internal fun EditModeBar(
    mode: EditMode,
    onMode: (EditMode) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    canSave: Boolean,
    onSave: () -> Unit,
    enabled: Boolean = true,
    /** Back and the like, before the modes. */
    leading: (@Composable () -> Unit)? = null
) {
    // The chosen mode is scrolled into view: with Sign last, it is off the end of a narrow phone's bar.
    val chipScroll = rememberScrollState()
    val chipStart = remember { mutableStateMapOf<EditMode, Int>() }
    val chosenStart = chipStart[mode]
    LaunchedEffect(mode, chosenStart) { chosenStart?.let { chipScroll.animateScrollTo((it - 24).coerceAtLeast(0)) } }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().requiredHeight(56.dp).testTag(EDIT_MODE_BAR_TAG),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leading?.invoke()
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(chipScroll)
                    .padding(start = 8.dp)
                    .selectableGroup()
                    .semantics { heading() },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditMode.entries.forEach { m ->
                    if (m == EditMode.ADD_TEXT) {
                        // An icon, not a chip: its word was cut off on a 360 dp phone. TalkBack still says "Add text".
                        val addLabel = stringResource(m.label())
                        FilledTonalIconToggleButton(
                            checked = m == mode,
                            onCheckedChange = { onMode(m) },
                            enabled = enabled,
                            modifier = Modifier.size(48.dp).onGloballyPositioned { chipStart[m] = it.positionInParent().x.toInt() }
                                .semantics { contentDescription = addLabel }.testTag("edit_mode_${m.name}")
                        ) { Icon(m.icon(), contentDescription = null, modifier = Modifier.size(20.dp)) }
                        return@forEach
                    }
                    FilterChip(
                        selected = m == mode,
                        onClick = { onMode(m) },
                        enabled = enabled,
                        label = { Text(stringResource(m.label()), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (m == mode) FontWeight.SemiBold else null) },
                        leadingIcon = { Icon(m.icon(), contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.heightIn(min = 40.dp).onGloballyPositioned { chipStart[m] = it.positionInParent().x.toInt() }.testTag("edit_mode_${m.name}")
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            IconButton(onClick = onUndo, enabled = enabled && canUndo, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
            }
            IconButton(onClick = onRedo, enabled = enabled && canRedo, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo))
            }
            FilledTonalButton(
                onClick = onSave,
                enabled = enabled && canSave,
                // At least 40 dp, taller for large text or Tamil (the row is 56 dp): a fixed height cut the word's lower half off.
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                modifier = Modifier.padding(end = 8.dp).heightIn(min = 40.dp).testTag(EDIT_SAVE_TAG)
            ) { Text(stringResource(R.string.common_save), maxLines = 1, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/**
 * Undo with nothing left in the open editor: the newest working copy is taken back and the editor it came from is
 * opened on it with its own Undo steps, then undoes one change. The screen and its tests both call this.
 */
internal fun stepBackIntoEditor(session: EditPdfSessionViewModel, text: EditPdfTextViewModel, annotate: AnnotatePdfViewModel) {
    val open = session.state.value?.mode?.editor
    val segment = session.stepBack() ?: return
    // The open mode had nothing left to undo; its Redo steps go with it.
    when (open) {
        EditorKind.TEXT -> text.clear()
        EditorKind.MARK_UP -> annotate.close()
        EditorKind.SIGN -> session.sign.clear()
        else -> Unit
    }
    when (segment.kind) {
        EditorKind.TEXT -> TextSnapshot.decode(segment.snapshot)?.let { snap ->
            text.restore(segment.base, snap)
            text.undo()
        }
        EditorKind.MARK_UP -> MarkUpSnapshot.decode(segment.snapshot)?.let { snap ->
            annotate.openWith(Uri.parse(segment.base), snap)
            annotate.undo()
        }
        EditorKind.IMAGE -> Unit
        EditorKind.SIGN -> SignSnapshot.decode(segment.snapshot)?.let { snap ->
            session.sign.restore(snap)
            session.sign.undo()
        }
    }
}

/** The name the Save dialog starts with: the one typed in the editor's own Save panel, or [suggested] when none was. */
internal fun saveNameOffered(typed: String, suggested: String): String = typed.ifBlank { suggested }
