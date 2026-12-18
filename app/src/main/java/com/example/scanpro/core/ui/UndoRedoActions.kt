package com.example.scanpro.core.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

const val UNDO_ACTION_TAG = "undo_action"
const val REDO_ACTION_TAG = "redo_action"

/**
 * The Undo and Redo pair for a top bar or an editor's bar (A7). Always placed just before Save, so every editor has
 * them in the same place. Each is a fixed 48 dp button (project rule after F294: bounded sizes inside a bar).
 *
 * [hideWhenIdle] leaves the pair out while neither is possible (the document screen shows it only after an edit).
 */
@Composable
fun UndoRedoActions(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hideWhenIdle: Boolean = false,
    tint: Color = Color.Unspecified
) {
    if (hideWhenIdle && !canUndo && !canRedo) return
    val colour = if (tint == Color.Unspecified) LocalContentColor.current else tint
    val colours = IconButtonDefaults.iconButtonColors(contentColor = colour, disabledContentColor = colour.copy(alpha = 0.38f))
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onUndo, enabled = enabled && canUndo, colors = colours, modifier = Modifier.requiredSize(48.dp).testTag(UNDO_ACTION_TAG)) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
        }
        IconButton(onClick = onRedo, enabled = enabled && canRedo, colors = colours, modifier = Modifier.requiredSize(48.dp).testTag(REDO_ACTION_TAG)) {
            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo))
        }
    }
}

/** The pair driven by an [UndoStack] held by the caller: Undo and Redo replace it through [onChange]. */
@Composable
fun <T> UndoRedoActions(
    stack: UndoStack<T>,
    onChange: (UndoStack<T>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified
) = UndoRedoActions(stack.canUndo, stack.canRedo, { onChange(stack.undo()) }, { onChange(stack.redo()) }, modifier, enabled, tint = tint)
