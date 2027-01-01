package com.example.scanpro.feature.document

import com.example.scanpro.core.operations.OperationRunner
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Reads the text of pages again that an edit drew anew without moving a word of them (a filter, the sliders). The page is on
 * screen as soon as it is drawn and keeps the text it had; a clearer picture can give better text, so it is read once more
 * when nothing else is being done (F887). What is still to be read is kept in memory only: should the app be closed first,
 * the pages keep the text they had, which says the same words; pages of a scan whose text was never read are read by its own work (F965).
 */
internal class TextAfterEdits(
    private val scope: CoroutineScope,
    private val operations: OperationRunner,
    /** Reads the text of one page of the document that is behind its picture; false when there is none. */
    private val readNext: suspend (documentId: String) -> Boolean
) {
    /** The documents with pages to read, and how often each was asked for: one asked for again meanwhile is not finished. */
    private val waiting = LinkedHashMap<String, Int>()
    private var job: Job? = null

    /** Called when an edit of [documentId] has left pages to be read again. */
    fun add(documentId: String) = synchronized(waiting) {
        waiting[documentId] = (waiting[documentId] ?: 0) + 1
        if (job == null) job = scope.launch(Dispatchers.Default) { readAll() }
    }

    private suspend fun readAll() {
        while (true) {
            // The next filter is often tried right after the last: only once that has stopped is the text worth reading.
            operations.busy.first { !it }
            delay(PAUSE_MS.milliseconds)
            val (documentId, asked) = synchronized(waiting) {
                waiting.entries.firstOrNull()?.toPair() ?: run { job = null; null }
            } ?: return
            var read = false
            while (true) {
                val more = try {
                    operations.inGap { readNext(documentId) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    false // The disk is full, the library is closed, memory is short: the pages keep the text they had (F969).
                }
                // Null: an edit came in between. The rest is read after it.
                if (more == null) break
                if (!more) {
                    synchronized(waiting) { if (waiting[documentId] == asked) waiting -= documentId }
                    break
                }
                read = true
            }
            if (read) operations.libraryChanged()
        }
    }

    internal companion object {
        /** How long nothing must have been done before the text is read. */
        const val PAUSE_MS = 700L
    }
}
