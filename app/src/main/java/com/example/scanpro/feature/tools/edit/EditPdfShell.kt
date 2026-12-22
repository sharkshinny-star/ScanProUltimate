package com.example.scanpro.feature.tools.edit

import com.example.scanpro.core.ui.rememberLeaveGuard
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.example.scanpro.core.ui.UndoRedoActions
import com.example.scanpro.core.ui.UndoStack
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
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.ui.LocalUnsavedWork
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.designsystem.scenes.TaskRing
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveTarget
import com.example.scanpro.feature.tools.image.AddImagePage
import com.example.scanpro.feature.tools.StampMode
import com.example.scanpro.feature.tools.pages.ReviewAndSave
import com.example.scanpro.feature.tools.edit.doc.DocEditScreen
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel

/** The open editor's own Undo and Redo, handed to the mode bar, which also steps back into earlier modes. */
internal class EditorUndo(
    val canUndo: Boolean, val canRedo: Boolean, val undo: () -> Unit, val redo: () -> Unit,
    /** Drawn at the start of the bar (Back and the page counter of the text editor), so the editor needs no header row of its own. */
    val leading: (@Composable () -> Unit)? = null
) {
    companion object {
        val None = EditorUndo(false, false, {}, {})

        /** The bar's Undo and Redo for an editor that keeps its state in an [UndoStack] (A7), so other editors can adopt it. */
        fun <T> of(stack: UndoStack<T>, onChange: (UndoStack<T>) -> Unit, leading: (@Composable () -> Unit)? = null) =
            EditorUndo(stack.canUndo, stack.canRedo, { onChange(stack.undo()) }, { onChange(stack.redo()) }, leading)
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
    val onPage: (Int) -> Unit = {},
    /** Image or stamp: a mark that is set up but not on the page yet, or null; Save and a change of mode put it there first. */
    val onUnapplied: ((() -> Unit)?) -> Unit = {}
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
    /** The merged Stamp & watermark tool's switch: leave this screen for the "Every page" half. Null: no switch (Edit PDF's other modes). */
    onSwitchToEveryPage: (() -> Unit)? = null,
    /** Save to the original (PLAN-edit-3): null when the opened PDF cannot be written, so only Save a copy is offered. */
    onSaveToOriginal: ((EditSessionState, PendingEdits?) -> Unit)? = null,
    /** The opened PDF is digitally signed: Save to the original warns first that the signature stops being valid, and Save a copy that the copy's signature is not valid. */
    originalSigned: Boolean = false,
    /** The signed-PDF check is still running (m10): Save waits for it, so a fast tap cannot skip the warning. */
    signedChecking: Boolean = false,
    /** The check could not tell (too slow, or a password): [originalSigned] is set and the warnings say "might be signed" (m-c). */
    signedUnsure: Boolean = false,
    /** The document editor's text and Undo steps (R3). */
    doc: DocEditViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val current by session.state.collectAsStateWithLifecycle()
    val state = current ?: return
    val busy by session.busy.collectAsStateWithLifecycle()
    val failure by session.failure.collectAsStateWithLifecycle()
    val annotateState by annotate.state.collectAsStateWithLifecycle()
    val signState by session.sign.state.collectAsStateWithLifecycle()
    var addTextRequest by rememberSaveable { mutableIntStateOf(0) }
    var askSave by rememberSaveable { mutableStateOf(false) }
    // The name typed in the editor's own Save panel, kept for the Save dialog (blank: the suggested name).
    var typedName by rememberSaveable { mutableStateOf("") }
    var editorBusy by remember { mutableStateOf(false) }
    // A tap on a page in Review and save goes back to it: (page, counter) so the same page can be asked twice.
    var pageJump by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // The choice made in the Save sheet while a signed-PDF warning is asked.
    var signedRequest by remember { mutableStateOf<SaveRequest?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // The page the open editor last showed: Image or stamp previews and places on it.
    var shownPage by rememberSaveable { mutableIntStateOf(0) }
    val base = Uri.parse(state.base)

    // Read here (not only inside the handlers) so the bar's Save follows each change.
    val textEdits = text.edits
    val pending: PendingEdits? = when (state.editor) {
        EditorKind.TEXT -> PendingEdits.Text(TextSnapshot(textEdits, text.history.toList())).takeUnless { it.isEmpty }
        EditorKind.MARK_UP -> PendingEdits.MarkUp(MarkUpSnapshot(annotateState.annotations, annotateState.undo)).takeUnless { it.isEmpty }
        EditorKind.IMAGE -> null
        EditorKind.SIGN -> PendingEdits.Sign(SignSnapshot(signState.placements, signState.undo)).takeUnless { it.isEmpty }
        EditorKind.DOC -> doc.snapshot()?.let { PendingEdits.Doc(it, doc.scrubMentions, doc::reported) }?.takeUnless { it.isEmpty }
    }
    // Image or stamp: a mark set up on the page but not added yet. It counts as a change, and is added first by Save and
    // by leaving for another mode.
    var unapplied by remember { mutableStateOf<(() -> Unit)?>(null) }
    var afterApply by remember { mutableStateOf<(() -> Unit)?>(null) }
    var stepsBefore by remember { mutableIntStateOf(0) }
    val applyFirst: (() -> Unit) -> Unit = { next ->
        val mark = unapplied?.takeIf { state.editor == EditorKind.IMAGE }
        if (mark == null) next() else { stepsBefore = state.segments.size; afterApply = next; mark() }
    }
    LaunchedEffect(state.segments.size, failure) {
        val next = afterApply ?: return@LaunchedEffect
        if (state.segments.size > stepsBefore) { afterApply = null; next() } else if (failure != 0) afterApply = null
    }
    val hasChanges = state.applied || pending != null || (unapplied != null && state.editor == EditorKind.IMAGE)

    // Mark up works in its view model: open it on this mode's PDF; leaving with nothing drawn just closes it.
    LaunchedEffect(state.mode, state.base) {
        val open = annotate.state.value
        if (state.mode == EditMode.MARK_UP) {
            if (open.uri?.toString() != state.base) annotate.open(base)
        } else if (open.uri != null && open.annotations.isEmpty()) {
            annotate.close()
        }
        if (state.editor != EditorKind.TEXT && text.edits.isEmpty()) text.clear()
    }

    val clearEditor: (EditorKind) -> Unit = { kind ->
        when (kind) {
            EditorKind.TEXT -> text.clear()
            EditorKind.MARK_UP -> annotate.close()
            EditorKind.IMAGE -> Unit
            EditorKind.SIGN -> session.sign.clear()
            EditorKind.DOC -> doc.clear()
        }
    }
    val onMode: (EditMode) -> Unit = { next ->
        val leaving = state.editor
        if (next == EditMode.ADD_TEXT) addTextRequest++
        if (next == state.mode) session.switchMode(next, pending) { clearEditor(leaving) }
        else applyFirst { session.switchMode(next, pending) { clearEditor(leaving) } }
    }
    val stepBack: () -> Unit = { stepBackIntoEditor(session, text, annotate, doc) }
    // The switch to "Every page" closes this screen first: unsaved changes are asked about, as for Close.
    var switchAfterClose by rememberSaveable { mutableStateOf(false) }
    val unsavedWork = LocalUnsavedWork.current
    val startSave = { applyFirst { askSave = true } }
    val guard = rememberLeaveGuard(
        { hasChanges },
        onLeave = {
            clearEditor(state.editor); session.close()
            // Leaving for "Every page" is not leaving the tool: the picked file (and its unlocked copy) stay.
            if (switchAfterClose) { switchAfterClose = false; onSwitchToEveryPage?.invoke() } else onClosed()
        },
        onSave = startSave,
        changedPages = { changedPagesOf(state, pending) }
    )
    val close: () -> Unit = { switchAfterClose = false; guard.close() }
    val switchMode: ((StampMode) -> Unit)? = onSwitchToEveryPage?.let {
        { next ->
            if (next == StampMode.EVERY_PAGE) { switchAfterClose = true; guard.close() }
        }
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
            canSave = hasChanges && !signedChecking,
            onSave = startSave,
            enabled = !busy && !editorBusy
        )
    }
    val host = EditHost(
        bar = bar,
        onClose = close,
        onBusy = { editorBusy = it },
        onPage = { shownPage = it },
        onUnapplied = { unapplied = it },
        onAdding = { adding ->
            if (!adding && state.mode == EditMode.ADD_TEXT) session.switchMode(EditMode.EDIT_TEXT, null, lines = true)
            if (adding && state.mode == EditMode.EDIT_TEXT) session.switchMode(EditMode.ADD_TEXT, null)
        }
    )

    when (state.editor) {
        EditorKind.DOC -> DocEditScreen(
            uri = base,
            vm = doc,
            host = host,
            // The old line editor, kept one release: the document's changes go into a working copy first (R7 retires it).
            // Retire after device check R355–R358 (the old line editor stays reachable until then).
            onMoveLine = { session.switchMode(EditMode.EDIT_TEXT, pending, lines = true) { clearEditor(EditorKind.DOC) } },
            pageJump = pageJump,
            stateFile = java.io.File(context.cacheDir, "pdfedit_doc/state.json")
        )
        EditorKind.TEXT -> EditPdfTextEditor(
            uri = base,
            suggestedName = "$fileName edited",
            onDismiss = close,
            onSave = { _, name -> typedName = name; askSave = true },
            changes = text,
            host = host,
            addTextRequest = addTextRequest,
            startAdding = state.mode == EditMode.ADD_TEXT,
            pageJump = pageJump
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
            pageIndex = shownPage,
            onSwitchMode = switchMode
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
    LeaveQuestion(guard)
    if (askSave) {
        val runSave: (SaveRequest) -> Unit = { request ->
            askSave = false
            val name = request.fileName
            typedName = ""
            val replace = onSaveToOriginal
            if (request.target == SaveTarget.REPLACE_ORIGINAL && replace != null) replace(state, pending) else onSave(state, pending, name)
        }
        ReviewAndSave(
            before = Uri.parse(state.source),
            write = { out -> writeEditedPdf(context, session, state, pending, out) },
            family = EDIT_SAVE_FAMILY,
            suggestedName = saveNameOffered(typedName, "$fileName edited"),
            canReplace = onSaveToOriginal != null,
            onSave = { request ->
                // The signature stops being valid whichever way it is saved: said before anything is written.
                if (saveStepFor(signedChecking, originalSigned) == SaveStep.WARN) signedRequest = request else runSave(request)
            },
            notes = if (state.editor == EditorKind.DOC) doc.stops.distinctBy { it.page to it.reason }.map { stop ->
                stringResource(com.example.scanpro.imaging.doc.DocEditTool.stopRes(stop.reason), stop.page + 1)
            } else emptyList(),
            extraContent = if (state.editor == EditorKind.DOC && doc.mentions > 0) {
                { ScrubMentionsSwitch(doc.scrubMentions) { doc.scrubMentions = it } }
            } else null,
            onBack = { askSave = false; typedName = ""; unsavedWork?.saveCancelled() },
            onOpenPage = { page ->
                askSave = false
                unsavedWork?.saveCancelled()
                shownPage = page
                pageJump = page to ((pageJump?.second ?: 0) + 1)
                if (state.editor == EditorKind.MARK_UP) annotate.setPage(page)
            }
        )
        signedRequest?.let { request ->
            if (request.target == SaveTarget.REPLACE_ORIGINAL && onSaveToOriginal != null) {
                SignedOriginalWarning(onConfirm = { signedRequest = null; runSave(request) }, onDismiss = { signedRequest = null }, unsure = signedUnsure)
            } else {
                SignedCopyWarning(onConfirm = { signedRequest = null; runSave(request) }, onDismiss = { signedRequest = null }, unsure = signedUnsure)
            }
        }
    }
}

internal const val EDIT_SAVE_FAMILY = "edit_pdf"
internal const val SCRUB_SWITCH_TAG = "doc_scrub_switch"

/** The save step's privacy line (R3): bookmarks, details or notes still quote removed words; the switch, on by default, removes them too. */
@Composable
internal fun ColumnScope.ScrubMentionsSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Text(stringResource(R.string.doc_save_scrub_line), style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.doc_save_scrub_switch), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(SCRUB_SWITCH_TAG))
    }
}

/**
 * Writes the edited PDF into [out] with the same code the save uses: the open mode's [pending] changes on the newest working
 * copy, or that copy as it is. Review and save shows this file's pages, so what is reviewed is what is saved.
 */
internal suspend fun writeEditedPdf(
    context: android.content.Context,
    session: EditPdfSessionViewModel,
    state: EditSessionState,
    pending: PendingEdits?,
    out: java.io.File
) {
    if (pending != null && !pending.isEmpty) {
        session.write(pending, Uri.parse(state.base), out)
    } else {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            context.contentResolver.openInputStream(Uri.parse(state.base))?.use { input -> out.outputStream().use { input.copyTo(it) } }
                ?: error("cannot read the working copy")
        }
    }
}

/** What a tap on a Save button does (m10): nothing until the signed-PDF check has finished, then ask first when it is signed. */
internal enum class SaveStep { WAIT, WARN, SAVE }

internal fun saveStepFor(signedChecking: Boolean, originalSigned: Boolean): SaveStep = when {
    signedChecking -> SaveStep.WAIT
    originalSigned -> SaveStep.WARN
    else -> SaveStep.SAVE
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
                            colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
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
                        // E13: the chosen mode is filled in the primary container colour with a bar under its label,
                        // so it reads as chosen at a glance (the tonal default was close to the bar's own colour).
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        border = if (m == mode) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else FilterChipDefaults.filterChipBorder(enabled = enabled, selected = false),
                        modifier = Modifier.heightIn(min = 40.dp).onGloballyPositioned { chipStart[m] = it.positionInParent().x.toInt() }
                            .then(if (m == mode) Modifier.selectedModeIndicator(MaterialTheme.colorScheme.primary) else Modifier)
                            .testTag("edit_mode_${m.name}")
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            // The shared pair (A7), always just before Save.
            UndoRedoActions(canUndo = canUndo, canRedo = canRedo, onUndo = onUndo, onRedo = onRedo, enabled = enabled)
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

/** A 3 dp bar under the chosen mode's chip (E13), drawn inside the chip's own bounds so the row's size does not change. */
private fun Modifier.selectedModeIndicator(colour: Color): Modifier = this
    .drawWithContent {
        drawContent()
        val bar = 3.dp.toPx()
        val inset = 12.dp.toPx()
        drawRoundRect(colour, topLeft = Offset(inset, size.height - bar), size = Size(size.width - 2 * inset, bar), cornerRadius = CornerRadius(bar / 2f))
    }

/**
 * Undo with nothing left in the open editor: the newest working copy is taken back and the editor it came from is
 * opened on it with its own Undo steps, then undoes one change. The screen and its tests both call this.
 */
internal fun stepBackIntoEditor(session: EditPdfSessionViewModel, text: EditPdfTextViewModel, annotate: AnnotatePdfViewModel, doc: DocEditViewModel? = null) {
    val open = session.state.value?.mode?.editor
    val segment = session.stepBack() ?: return
    // The open mode had nothing left to undo; its Redo steps go with it.
    when (open) {
        EditorKind.TEXT -> text.clear()
        EditorKind.MARK_UP -> annotate.close()
        EditorKind.SIGN -> session.sign.clear()
        EditorKind.DOC -> doc?.clear()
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
        EditorKind.DOC -> doc?.stepInto(segment.base, segment.snapshot)
        EditorKind.SIGN -> SignSnapshot.decode(segment.snapshot)?.let { snap ->
            session.sign.restore(snap)
            session.sign.undo()
        }
    }
}

/** The name the Save dialog starts with: the one typed in the editor's own Save panel, or [suggested] when none was. */
internal fun saveNameOffered(typed: String, suggested: String): String = typed.ifBlank { suggested }
