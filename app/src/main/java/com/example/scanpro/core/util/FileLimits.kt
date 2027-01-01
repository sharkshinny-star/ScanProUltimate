package com.example.scanpro.core.util

import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.OpenableColumns
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.userError
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file that was refused for its size: what the pop-up says. [bytes] is null when only the copying found out. */
data class TooBigFile(val name: String?, val bytes: Long?, val limit: Long, val uri: Uri)

/**
 * The size limits of picked, shared and opened files, in one place (owner's request, 2026-12-22): the size is asked for
 * before anything is copied, and a file over the limit is explained in one pop-up wherever it was picked, instead of a
 * line that differs from tool to tool. An empty file and a phone without the room for the copy are said as such.
 */
object FileLimits {
    private val _tooBig = MutableStateFlow<TooBigFile?>(null)
    /** Waits for the app's pop-up; the newest one wins. */
    val tooBig: StateFlow<TooBigFile?> = _tooBig
    fun clear() { _tooBig.value = null }

    /** The size the provider says [uri] has, or null when it does not know. */
    fun sizeOf(context: Context, uri: Uri): Long? = reportedSize(context, uri)?.takeIf { it > 0 || uri.scheme == "file" }

    /** As [sizeOf], but 0 when the provider itself says the file is empty, which is not the same as giving no size. */
    fun reportedSize(context: Context, uri: Uri): Long? = runCatching {
        if (uri.scheme == "file") return uri.path?.let(::File)?.takeIf { it.isFile }?.length()
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            // By name: a provider that ignores the columns asked for may put another one first.
            val column = c.getColumnIndex(OpenableColumns.SIZE)
            if (column >= 0 && c.moveToFirst() && !c.isNull(column)) c.getLong(column) else null
        }?.takeIf { it >= 0 }
    }.getOrNull()

    /** Refuses [uri] when it says it is over [limit]: shows the pop-up (unless not [popUp]) and throws. A file of unknown size passes. */
    fun check(context: Context, uri: Uri, limit: Long, popUp: Boolean = true) {
        val size = sizeOf(context, uri) ?: return
        if (size > limit) refuse(context, uri, size, limit, popUp)
    }

    /** What ends a copy made by the work that is going on ([stoppable]); null outside of it. */
    private val stopHere = ThreadLocal<CancellationSignal?>()

    /** See [stopHere]: for a read other than [copy] that can be handed one. */
    fun stopOfThisWork(): CancellationSignal? = stopHere.get()

    /**
     * Runs [work] so that stopping it ends a [copy] in it at once, however deep. A copy is one blocking read after the
     * other, which cancelling alone does not reach: Stop used to wait until the rest of a large file had come down from the
     * cloud, for every tool, the viewer and added photos (F889).
     */
    suspend fun <T> stoppable(work: suspend () -> T): T = coroutineScope {
        val stop = CancellationSignal()
        // Told on another thread than the one waiting for the file.
        val watcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { stop.cancel() }
        }
        try {
            withContext(stopHere.asContextElement(stop)) { work() }
        } catch (error: Throwable) {
            // A stream closed by Stop fails in its own way: that is "stopped", not an unreadable file.
            ensureActive()
            throw error
        } finally {
            watcher.cancel()
        }
    }

    /** With NonCancellable, for a step inside [stoppable] that must be finished once begun: its copies are not ended either. */
    fun toTheEnd(): CoroutineContext.Element = stopHere.asContextElement(null)

    /**
     * Copies [uri] to [target]: refused before the first byte when it is over [limit] or the phone has no room for it,
     * and stopped on the way when its size was not known. Nothing half-copied is left behind.
     * Cancelling [stop], or else the work it is part of ([stoppable]), ends the copy, also when the provider has stalled: the
     * stream is closed under the waiting read. [unreadable], with [named] in it, is said when there is nothing to read.
     * Without [popUp] a file that is too big is only refused: the caller says so in a list of its own.
     */
    fun copy(
        context: Context,
        uri: Uri,
        target: File,
        limit: Long,
        unreadable: Int = R.string.err_could_not_open_selected_file,
        vararg named: Any,
        stop: CancellationSignal? = null,
        popUp: Boolean = true,
    ) {
        check(context, uri, limit, popUp)
        sizeOf(context, uri)?.let { StorageSpace.requireFree(target.parentFile, it) }
        val around = if (stop == null) stopHere.get() else null
        val ending = stop ?: around
        try {
            val input = open(context, uri, ending) ?: userError(unreadable, *named)
            val copied = input.use { from ->
                ending?.setOnCancelListener { runCatching { from.close() } }
                target.outputStream().use { to -> pour(from, to, limit, ending) { refuse(context, uri, null, limit, popUp) } }
            }
            if (copied == 0L) userError(R.string.err_file_empty)
        } catch (error: Throwable) {
            target.delete()
            // As anything else that is stopped with its coroutine.
            if (around?.isCanceled == true) throw CancellationException("The copy was stopped").apply { initCause(error) }
            throw error
        } finally {
            ending?.setOnCancelListener(null)
        }
    }

    /**
     * [uri] opened for reading, waited for no longer than [stop] lets it: a cloud drive may fetch the whole file before this
     * call returns, and nothing ends the call itself. It is left to finish on a thread of its own; what it opens then is closed.
     */
    private fun open(context: Context, uri: Uri, stop: CancellationSignal?): InputStream? {
        if (stop == null) return context.contentResolver.openInputStream(uri)
        stop.throwIfCanceled()
        val opened = CompletableFuture<InputStream?>()
        stop.setOnCancelListener { opened.completeExceptionally(OperationCanceledException()) }
        Thread({
            try {
                val stream = context.contentResolver.openInputStream(uri)
                if (!opened.complete(stream)) runCatching { stream?.close() }
            } catch (error: Throwable) {
                opened.completeExceptionally(error)
            }
        }, "open-file").start()
        return try { opened.get() } catch (failed: ExecutionException) { throw failed.cause ?: failed }
    }

    private inline fun pour(from: InputStream, to: OutputStream, limit: Long, stop: CancellationSignal?, tooMuch: () -> Nothing): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            stop?.throwIfCanceled()
            val n = from.read(buffer)
            // Again after the read: a stream closed by Stop may answer "end of file", which is not a finished copy.
            stop?.throwIfCanceled()
            if (n < 0) return total
            total += n
            if (total > limit) tooMuch()
            to.write(buffer, 0, n)
        }
    }

    private fun refuse(context: Context, uri: Uri, size: Long?, limit: Long, popUp: Boolean): Nothing {
        if (popUp) _tooBig.value = TooBigFile(runCatching { queryDisplayName(context, uri) }.getOrNull(), size, limit, uri)
        throw UserFacingException(R.string.err_file_too_large_to_open, (limit / (1024 * 1024)).toInt())
    }
}
