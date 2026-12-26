package com.example.scanpro.core.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.scanpro.R
import com.example.scanpro.core.diagnostics.SafeLog
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.core.util.queryDisplayName
import com.example.scanpro.imaging.OriginalPdfReplace
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** How a Save to device ended. */
sealed interface PickedSave {
    data object Saved : PickedSave

    /** Nothing was saved; a file that was to be replaced is as it was, as far as that could be managed. */
    data object Failed : PickedSave

    /** The person stopped it; otherwise as [Failed]. */
    data object Stopped : PickedSave

    /** Nothing was saved and the replaced file could not be put back: what it held is in Made with tools as [keptAs]. */
    data class Damaged(val keptAs: String) : PickedSave
}

/** What to tell the person when a save did not work: [plain], or where the replaced file's old content now is. */
fun PickedSave.failureMessage(context: Context, plain: Int): String =
    if (this is PickedSave.Damaged) context.getString(R.string.save_replaced_file_damaged, keptAs) else context.getString(plain)

/**
 * True when the document the save dialog returned is one it has just made, so a save that fails may delete it again. Ask
 * before writing. Only a size the provider gives as 0 counts: without a size it may be a file the person chose to replace.
 */
fun isNewPickedFile(context: Context, destination: Uri): Boolean = FileLimits.reportedSize(context, destination) == 0L

/**
 * Copies [sourcePath] into the document the system save dialog returned ([replacePickedFile]); when that fails and the
 * dialog had just created the document, it is deleted ([delete]), so no empty or half-written file is left where the
 * person chose. A file that may have been there before is never deleted ([isNewPickedFile]).
 */
fun copyFileToPickedUri(
    context: Context,
    sourcePath: String,
    destination: Uri,
    keep: (File) -> File,
    delete: (Uri) -> Unit = { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } }
): PickedSave {
    val isNew = isNewPickedFile(context, destination)
    val result = replacePickedFile(context, sourcePath, destination, isNew, keep)
    if (isNew && result != PickedSave.Saved) delete(destination)
    return result
}

/**
 * Writes the file at [sourcePath] over [destination]. Unless that [isNew], what it holds is first copied to the app's private
 * cache (when it can be read and there is room) and written back if the save fails or is [stopped]. If writing it back
 * fails too, [keep] moves the copy to Made with tools. The copy is gone at the end; CacheCleaner removes one a crash left.
 */
internal fun replacePickedFile(
    context: Context,
    sourcePath: String,
    destination: Uri,
    isNew: Boolean,
    keep: (File) -> File,
    stopped: () -> Boolean = { false }
): PickedSave {
    var before: File? = null
    try {
        // The source is opened first, so a missing one never empties a file the person chose to replace.
        File(sourcePath).inputStream().use { input ->
            if (!isNew) before = copyBefore(context, destination, File(sourcePath).length(), stopped)
            // "wt" truncates: plain "w" can leave the tail of a larger old file behind and corrupt the PDF.
            val output = context.contentResolver.openOutputStream(destination, "wt") ?: throw IOException("Could not open the chosen file")
            output.use { pour(input, it, stopped) }
        }
        return PickedSave.Saved
    } catch (error: Throwable) {
        val ended = if (error is SaveStopped) PickedSave.Stopped else PickedSave.Failed
        if (ended == PickedSave.Failed) SafeLog.w("PickedFileSave", "Copy to the chosen file failed", error)
        val old = before ?: return ended
        if (holds(context, destination, old) || writeBack(context, old, destination) || old.length() == 0L) return ended
        val kept = runCatching { keep(old) }.getOrNull()
        return if (kept != null && kept != old && kept.isFile) PickedSave.Damaged(kept.name) else ended
    } finally {
        before?.parentFile?.deleteRecursively()
    }
}

/** The person pressed Stop while a file was being copied. */
private class SaveStopped : IOException("Stopped")

/** Cache folder names; CacheCleaner sweeps what starts with this. */
internal const val REPLACED_FILE_PREFIX = "replaced_file_"

/** A copy of what [destination] holds now, or null when it cannot be read or there is no room for it beside [newBytes]. */
private fun copyBefore(context: Context, destination: Uri, newBytes: Long, stopped: () -> Boolean): File? {
    val said = FileLimits.reportedSize(context, destination) ?: 0L
    val room = StorageSpace.availableBytes(context.cacheDir) - StorageSpace.MARGIN_BYTES
    if (maxOf(said, newBytes) > room) return null
    val name = queryDisplayName(context, destination).orEmpty()
    val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else "." + fileSafeName(it) }
    val folder = File(context.cacheDir, REPLACED_FILE_PREFIX + UUID.randomUUID())
    val copy = File(folder, fileSafeName(name.substringBeforeLast('.')) + extension)
    return try {
        folder.mkdirs()
        val input = context.contentResolver.openInputStream(destination) ?: throw IOException("Could not read the chosen file")
        input.use { from -> copy.outputStream().use { pour(from, it, stopped, limit = room) } }
        if (copy.length() == 0L && said > 0L) throw IOException("The chosen file read as empty")
        copy
    } catch (stop: SaveStopped) {
        folder.deleteRecursively()
        throw stop
    } catch (error: Exception) {
        folder.deleteRecursively()
        SafeLog.w("PickedFileSave", "The file being replaced could not be copied first", error)
        null
    }
}

private fun writeBack(context: Context, old: File, destination: Uri): Boolean = runCatching {
    val output = context.contentResolver.openOutputStream(destination, "wt") ?: return false
    output.use { out -> old.inputStream().use { it.copyTo(out) } }
}.isSuccess && holds(context, destination, old)

/** Whether [destination] holds exactly the bytes of [file]; false when it cannot be read. */
private fun holds(context: Context, destination: Uri, file: File): Boolean = runCatching {
    val now = context.contentResolver.openInputStream(destination)?.use(OriginalPdfReplace::sha256) ?: return false
    now.contentEquals(file.inputStream().use(OriginalPdfReplace::sha256))
}.getOrDefault(false)

private fun pour(from: InputStream, to: OutputStream, stopped: () -> Boolean, limit: Long = Long.MAX_VALUE) {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = from.read(buffer)
        if (read < 0) return
        if (stopped()) throw SaveStopped()
        total += read
        if (total > limit) throw IOException("No room for the copy")
        to.write(buffer, 0, read)
    }
}
