package com.example.scanpro.feature.tools.edit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.scanpro.imaging.PdfTextEditor

/**
 * The changes of an Edit PDF text session, kept outside the screen (R104). They used to live in `remember`: the list of
 * changes was saved with the screen, but the Undo and Redo steps were not, so the system ending the app in the
 * background left the edits with nothing to undo. Changes, Undo steps and Redo steps now go into the saved state as
 * they are made, within [SAVED_BUDGET_CHARS] so the bundle stays far under the platform's transaction limit: when the
 * steps are too many or too long, the oldest are dropped first (the changes themselves are always kept).
 */
// Retire after device check R355–R358 (the old line editor's state).
internal class EditPdfTextViewModel(private val saved: SavedStateHandle) : ViewModel() {
    /** The PDF these changes belong to; a different one starts a fresh session. */
    private var uri: String? = saved.get<String>(KEY_URI)

    var edits: List<PdfTextEditor.Edit> by mutableStateOf(restore(saved.get<ArrayList<Any>>(KEY_EDITS)))
        private set

    /** The sets of changes before each step, newest last. */
    val history = mutableStateListOf<List<PdfTextEditor.Edit>>().apply {
        addAll(restoreSteps(saved.get<ArrayList<ArrayList<Any>>>(KEY_HISTORY)))
    }

    /** The sets stepped back from, newest last. */
    val undone = mutableStateListOf<List<PdfTextEditor.Edit>>().apply {
        addAll(restoreSteps(saved.get<ArrayList<ArrayList<Any>>>(KEY_UNDONE)))
    }

    /** Starts the session for [source]; the same PDF again (after a rotation or a restart) keeps what was done. */
    fun begin(source: String) {
        if (uri == source) return
        uri = source
        saved[KEY_URI] = source
        reset()
    }

    /** Forgets everything: the editor was closed, or its changes were handed on to be saved. */
    fun clear() {
        uri = null
        saved.remove<String>(KEY_URI)
        reset()
    }

    private fun reset() {
        edits = emptyList()
        history.clear()
        undone.clear()
        persist()
    }

    /**
     * Starts the session for [source] with [snapshot]'s changes and Undo steps: Edit PDF stepping back into the text
     * editor (P2-1 step 3), so the next Undo takes back the last change made there.
     */
    fun restore(source: String, snapshot: TextSnapshot) {
        uri = source
        saved[KEY_URI] = source
        edits = snapshot.edits
        history.clear()
        history.addAll(snapshot.history)
        undone.clear()
        persist()
    }

    /** The changes and their Undo steps as they stand, for Edit PDF to keep when it leaves the text editor. */
    fun snapshot(): TextSnapshot = TextSnapshot(edits, history.toList())

    /** A new set of changes: the old one becomes an Undo step and the Redo steps are gone. */
    fun commit(next: List<PdfTextEditor.Edit>) {
        if (next == edits) return
        history.add(edits)
        undone.clear()
        edits = next
        persist()
    }

    /** Undo: back to the last step; false when there is none. */
    fun undo(): Boolean {
        if (history.isEmpty()) return false
        undone.add(edits)
        edits = history.removeAt(history.lastIndex)
        persist()
        return true
    }

    fun redo(): Boolean {
        if (undone.isEmpty()) return false
        history.add(edits)
        edits = undone.removeAt(undone.lastIndex)
        persist()
        return true
    }

    /** Replaces the changes without a step of their own (Replace all counts its own). */
    fun set(next: List<PdfTextEditor.Edit>) {
        edits = next
        persist()
    }

    private fun persist() {
        saved[KEY_EDITS] = encode(edits)
        // Newest steps first, until the budget is spent; Redo steps share what Undo steps leave.
        var budget = SAVED_BUDGET_CHARS - size(edits)
        fun keep(steps: List<List<PdfTextEditor.Edit>>): ArrayList<ArrayList<Any>> {
            val kept = ArrayList<ArrayList<Any>>()
            for (step in steps.asReversed()) {
                val cost = size(step)
                if (cost > budget || kept.size >= MAX_STEPS) break
                budget -= cost
                kept.add(encode(step))
            }
            kept.reverse()
            return kept
        }
        saved[KEY_HISTORY] = keep(history)
        saved[KEY_UNDONE] = keep(undone)
    }

    private fun size(step: List<PdfTextEditor.Edit>) = step.sumOf { it.text.length + EDIT_COST }

    private fun encode(step: List<PdfTextEditor.Edit>): ArrayList<Any> = ArrayList<Any>().also { out -> step.forEach { out.addAll(it.flat()) } }

    private fun restore(flat: List<Any>?): List<PdfTextEditor.Edit> =
        runCatching { flat.orEmpty().chunked(EDIT_FIELDS).filter { it.size == EDIT_FIELDS }.map(::editOf) }.getOrDefault(emptyList())

    private fun restoreSteps(steps: List<List<Any>>?): List<List<PdfTextEditor.Edit>> = steps.orEmpty().map(::restore)

    private companion object {
        const val KEY_URI = "editpdf_uri"
        const val KEY_EDITS = "editpdf_edits"
        const val KEY_HISTORY = "editpdf_history"
        const val KEY_UNDONE = "editpdf_undone"
        /** Characters (text plus a fixed cost per change) the saved steps may add up to: about 200 kB as a bundle. */
        const val SAVED_BUDGET_CHARS = 100_000
        const val EDIT_COST = 120
        const val MAX_STEPS = 50
    }
}
