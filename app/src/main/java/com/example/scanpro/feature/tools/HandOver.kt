package com.example.scanpro.feature.tools

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.example.scanpro.core.ui.LeaveGuard
import com.example.scanpro.core.ui.UnsavedChangesSheet
import com.example.scanpro.core.ui.UnsavedWorkRegistry
import com.example.scanpro.core.ui.unsavedBody
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * In a waiting request (the tool, then its files): the file the save running now will make. Organise asks for this when
 * Save was chosen before going to another mode or tool, which then opens on the saved PDF.
 */
internal const val ON_SAVED_RESULT = "saved_result"

/** [request] with the file just [saved] in the place that waited for it. */
internal fun handOverOn(request: List<String>, saved: Uri): List<String> =
    request.map { if (it == ON_SAVED_RESULT) saved.toString() else it }

/**
 * The question before a file from another screen ends the work open here. With changes in more than one editor, Save saves
 * the one on top; the others are asked about after it ([AskAboutTheRest], or once its result was seen).
 */
@Composable
internal fun HandOverQuestion(registry: UnsavedWorkRegistry, onSave: (LeaveGuard) -> Unit, onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    val top = registry.changed.lastOrNull()
    UnsavedChangesSheet(
        body = unsavedBody(top?.changedPages?.invoke() ?: 0),
        onSave = if (top?.canSave == true) ({ onSave(top) }) else null,
        onDiscard = onDiscard,
        onKeepEditing = onKeepEditing
    )
}

/** The editor whose Save was chosen ([top]) and the others that were open with it. */
internal class SavingOnTop(val top: LeaveGuard, val others: List<LeaveGuard>)

private const val CHECK_MS = 200L
private const val CHECKS = 25

/**
 * An editor that saves into the one under it (a crop into its picture) closes without a result to wait for: when it has
 * gone, [onAsk] brings the question back for what is still unsaved. While its save runs ([busy]) nothing is asked here.
 */
@Composable
internal fun AskAboutTheRest(saving: SavingOnTop?, registry: UnsavedWorkRegistry, busy: () -> Boolean, onAsk: () -> Unit) {
    val running by rememberUpdatedState(busy)
    val ask by rememberUpdatedState(onAsk)
    LaunchedEffect(saving) {
        val now = saving ?: return@LaunchedEffect
        if (now.others.isEmpty()) return@LaunchedEffect
        snapshotFlow { registry.isOpen(now.top) }.first { !it }
        // The editor under it may take a moment to take the change in.
        repeat(CHECKS) {
            if (running()) return@LaunchedEffect
            if (now.others.any { registry.isOpen(it) && it.hasChanges() }) { ask(); return@LaunchedEffect }
            delay(CHECK_MS)
        }
    }
}
