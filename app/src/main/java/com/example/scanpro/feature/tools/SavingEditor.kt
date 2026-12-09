package com.example.scanpro.feature.tools

/** The editors that stay open, hidden, while their Save runs (see savingEditor in PdfToolsScreen). */
internal const val EDITOR_FILL_SCAN = "fill_scan"
internal const val EDITOR_BOOKMARKS = "bookmarks"
/** The one Edit PDF screen (P2-1): text, mark-up and pictures in one session. */
internal const val EDITOR_EDIT_SESSION = "edit_pdf_session"

/** What an editor whose Save was started does next. */
internal enum class SaveOutcome {
    /** The save is running, or its failure is on screen: the editor stays hidden with its work held. */
    WAIT,
    /** The save finished: the editor and its work go. */
    CLOSE,
    /** The save was cancelled or refused with nothing to show: the editor comes back with everything in it. */
    REOPEN
}

internal fun saveOutcome(running: Boolean, hasResult: Boolean, hasFailure: Boolean): SaveOutcome = when {
    running -> SaveOutcome.WAIT
    hasResult -> SaveOutcome.CLOSE
    hasFailure -> SaveOutcome.WAIT
    else -> SaveOutcome.REOPEN
}

/**
 * Settles an editor's save (R104, R107): the work is dropped through [close] only for a finished result; a failed or
 * cancelled save leaves it where it is. Returns true when the editor is no longer waiting (shown again or closed).
 */
internal fun settleEditorSave(outcome: SaveOutcome, close: () -> Unit): Boolean {
    if (outcome == SaveOutcome.CLOSE) close()
    return outcome != SaveOutcome.WAIT
}
