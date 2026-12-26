package com.example.scanpro.core.util

import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import android.provider.OpenableColumns
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.userError
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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

    /** Refuses [uri] when it says it is over [limit]: shows the pop-up and throws. A file of unknown size passes. */
    fun check(context: Context, uri: Uri, limit: Long) {
        val size = sizeOf(context, uri) ?: return
        if (size > limit) refuse(context, uri, size, limit)
    }

    /**
     * Copies [uri] to [target]: refused before the first byte when it is over [limit] or the phone has no room for it,
     * and stopped on the way when its size was not known. Nothing half-copied is left behind.
     * Cancelling [stop] ends the copy, also when the provider has stalled: the stream is closed under the waiting read.
     */
    fun copy(
        context: Context,
        uri: Uri,
        target: File,
        limit: Long,
        unreadable: Int = R.string.err_could_not_open_selected_file,
        stop: CancellationSignal? = null,
    ) {
        check(context, uri, limit)
        sizeOf(context, uri)?.let { StorageSpace.requireFree(target.parentFile, it) }
        try {
            val input = context.contentResolver.openInputStream(uri) ?: userError(unreadable)
            val copied = input.use { from ->
                stop?.setOnCancelListener { runCatching { from.close() } }
                target.outputStream().use { to -> pour(from, to, limit, stop) { refuse(context, uri, null, limit) } }
            }
            if (copied == 0L) userError(R.string.err_file_empty)
        } catch (error: Throwable) {
            target.delete()
            throw error
        } finally {
            stop?.setOnCancelListener(null)
        }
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

    private fun refuse(context: Context, uri: Uri, size: Long?, limit: Long): Nothing {
        _tooBig.value = TooBigFile(runCatching { queryDisplayName(context, uri) }.getOrNull(), size, limit, uri)
        throw UserFacingException(R.string.err_file_too_large_to_open, (limit / (1024 * 1024)).toInt())
    }
}
