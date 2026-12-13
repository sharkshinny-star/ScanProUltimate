package com.example.scanpro.data

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Deleting a tool result with Undo (F433, R214): the file leaves the list at once and is deleted for good only when the
 * Undo message goes without Undo. Held by the screen's ViewModel, so turning the phone keeps the Undo; [scope] is the
 * process scope, so the final delete still runs when the ViewModel is cleared mid-message (leaving the app), instead of
 * leaving a hidden file that comes back after a restart. [worker] must run one task at a time, in order.
 */
class PendingResultDelete(
    private val store: ToolResultsStore,
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher
) {
    private val _pending = MutableStateFlow<File?>(null)
    val pending: StateFlow<File?> = _pending.asStateFlow()

    /** Hides [file]; a result still waiting from an earlier delete is deleted for good first. */
    fun start(file: File) {
        settle()
        _pending.value = file
        scope.launch(worker) { store.hide(file) }
    }

    fun undo(file: File) {
        if (_pending.value != file) return
        _pending.value = null
        scope.launch(worker) { store.unhide(file) }
    }

    /** Deletes the waiting result for good; with [file], only if that is still the one waiting. */
    fun settle(file: File? = null) {
        val waiting = _pending.value ?: return
        if (file != null && file != waiting) return
        _pending.value = null
        scope.launch(worker) { store.delete(waiting) }
    }
}
