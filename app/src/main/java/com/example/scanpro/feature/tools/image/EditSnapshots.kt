package com.example.scanpro.feature.tools.image

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce

/**
 * H3: a stack of snapshots of an editor's state behind Undo and Redo. [committed] is the state last settled on; a new
 * state that differs from it puts [committed] on the undo stack and clears redo. Pure, so it is tested without a screen.
 */
internal class SnapshotHistory<T>(initial: T, private val limit: Int = 50) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()
    var committed: T = initial
        private set

    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    /** Records [current] as a step when it differs from the last settled state. */
    fun settle(current: T) {
        if (current == committed) return
        undoStack.addLast(committed)
        if (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        committed = current
    }

    /** The state to go back to, or null; a pending change in [current] becomes its own step first. */
    fun undo(current: T): T? {
        settle(current)
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(committed)
        committed = previous
        return previous
    }

    /** The state to go forward to, or null. */
    fun redo(current: T): T? {
        settle(current)
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(committed)
        committed = next
        return next
    }
}

/** What an editor header needs of a [SnapshotHistory]: whether each step can be taken, and the steps. */
@Stable
internal class HistoryControls(val canUndo: Boolean, val canRedo: Boolean, val undo: () -> Unit, val redo: () -> Unit)

/**
 * Settles [current] (read in a flow, not in composition, so a drag does not compose the editor) after it stops changing
 * for [settleMs], and restores a snapshot through [restore] on Undo or Redo.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun <T> rememberSnapshotHistory(current: () -> T, restore: (T) -> Unit, settleMs: Long = 300L): HistoryControls {
    val read by rememberUpdatedState(current)
    val apply by rememberUpdatedState(restore)
    val history = remember { SnapshotHistory(current()) }
    var flags by remember { mutableStateOf(false to false) }
    LaunchedEffect(history) {
        snapshotFlow { read() }.debounce(settleMs).collect { history.settle(it); flags = history.canUndo to history.canRedo }
    }
    return remember(flags) {
        HistoryControls(
            canUndo = flags.first, canRedo = flags.second,
            undo = { history.undo(read())?.let(apply); flags = history.canUndo to history.canRedo },
            redo = { history.redo(read())?.let(apply); flags = history.canUndo to history.canRedo }
        )
    }
}

/** Undo and Redo buttons (48 dp each) for an editor header. */
@Composable
internal fun HistoryButtons(controls: HistoryControls, tint: Color = Color.Unspecified, tagPrefix: String = "history") {
    Row {
        IconButton(onClick = controls.undo, enabled = controls.canUndo, modifier = Modifier.requiredSize(48.dp).testTag("${tagPrefix}_undo")) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo), tint = if (controls.canUndo) tint else tint.copy(alpha = 0.38f))
        }
        IconButton(onClick = controls.redo, enabled = controls.canRedo, modifier = Modifier.requiredSize(48.dp).testTag("${tagPrefix}_redo")) {
            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo), tint = if (controls.canRedo) tint else tint.copy(alpha = 0.38f))
        }
    }
}
