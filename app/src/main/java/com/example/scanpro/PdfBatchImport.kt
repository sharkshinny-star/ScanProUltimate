package com.example.scanpro

import android.content.Context
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.core.text.takeWhole

/**
 * What became of several PDFs imported together: each file is its own queued operation, and the last one says once how
 * many came in and which did not. A message per file was replaced by the next file's, so a failure went unseen.
 * A file that waits for its password or was stopped counts as neither. Used by one operation at a time.
 * [note]: something else to say about the same share (files that are not PDFs were left out), at the end of the message.
 */
internal class PdfBatchTally(private val note: String? = null) {
    private var imported = 0
    private val failedNames = mutableListOf<String>()
    private val reasons = mutableSetOf<String?>()

    private val hasFailures: Boolean get() = failedNames.isNotEmpty()

    /** Whether [message] says anything a "Stopped" must not swallow. */
    val hasProblems: Boolean get() = hasFailures || note != null

    fun imported() { imported++ }

    /** [reason]: the app's own words for it (null when there are none), shown when it holds for every failed file. */
    fun failed(name: String, reason: String?) {
        failedNames += name
        reasons += reason
    }

    /** The one message for the whole batch, or null when there is nothing to say (every file waits for its password). */
    fun message(context: Context): UiMessage? {
        val outcome = outcome(context)
        return if (note == null) outcome else UiMessage(listOfNotNull(outcome?.text, note).joinToString("\n"), isError = true)
    }

    /** What the notice says when the app was left meanwhile. A notice never names a document, so [message] cannot serve. */
    fun notice(context: Context): Notice = when {
        // Reasons that differ are not told one by one: the app shows which files they were.
        hasFailures -> Notice(reasons.singleOrNull() ?: context.getString(R.string.notify_open_to_see), failed = true)
        else -> Notice(message(context)?.text ?: context.getString(R.string.notify_open_to_see), failed = false)
    }

    class Notice(val detail: String, val failed: Boolean)

    private fun outcome(context: Context): UiMessage? {
        val resources = context.resources
        if (!hasFailures) {
            if (imported == 0) return null
            return UiMessage(resources.getQuantityString(R.plurals.msg_pdfs_imported, imported, imported))
        }
        val total = imported + failedNames.size
        val more = failedNames.size - MAX_NAMES
        val names = failedNames.take(MAX_NAMES).joinToString { if (it.length > MAX_NAME_LENGTH) it.takeWhole(MAX_NAME_LENGTH) + "…" else it } +
            if (more > 0) " " + resources.getQuantityString(R.plurals.tools_batch_files_more, more, more) else ""
        val text = resources.getQuantityString(R.plurals.msg_pdfs_imported_some_failed, total, imported, total, names)
        val reason = reasons.singleOrNull()
        return UiMessage(if (reason == null) text else "$text\n$reason", isError = true)
    }

    companion object {
        /** A share can hold 200 files; the message names the first few and counts the rest. */
        const val MAX_NAMES = 3
        private const val MAX_NAME_LENGTH = 60
    }
}
