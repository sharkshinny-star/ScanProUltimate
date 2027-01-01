package com.example.scanpro.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A file a PDF or image tool made: compressed, converted, merged, signed and so on. */
data class ToolResultFile(val file: File, val sizeBytes: Long, val modifiedAt: Long) {
    val name: String get() = file.name
}

/**
 * True for a result that [ToolResultsStore.keep] could neither copy nor move into its folder: it is still in the cache,
 * which is emptied after a day, so the person has to be told to save or share it now.
 */
fun File.isOnlyInCache(context: Context): Boolean = startsWith(context.cacheDir)

/**
 * Every file the tools have made, kept in the app's own storage until the user deletes it (iLovePDF's "Processed
 * files"). Tool outputs used to sit in the cache and were deleted after a day, so a result closed without Save or
 * Share was lost. Nothing here leaves the phone; the folder is private to ScanPro and shared only on request.
 */
@Singleton
class ToolResultsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val _items = MutableStateFlow<List<ToolResultFile>>(emptyList())
    val items: StateFlow<List<ToolResultFile>> = _items.asStateFlow()

    /** Replaceable in tests, which have no Android context. */
    internal var dirProvider: () -> File = { File(context.filesDir, DIR) }

    /** Replaceable in tests, to stand in for a full disk. */
    internal var copyFile: (File, File) -> Unit = { from, to -> from.copyTo(to) }

    /** Files the user deleted but can still bring back with Undo: off the list, still on disk (F433). */
    private val hidden = HashSet<String>()

    init {
        CoroutineScope(Dispatchers.IO).launch { refresh() }
    }

    fun dir(): File = dirProvider().also { it.mkdirs() }

    /**
     * Moves a finished output into the results folder and returns where it now is. A name already taken gets " (2)",
     * so an earlier result is never replaced. Anything already kept, or that is not a plain file, is left where it is.
     */
    fun keep(output: File): File = keepAll(listOf(output)).first()

    /** [keep] for every file of a result. The folder is listed once at the end: after each part of a split into hundreds it took ever longer. */
    fun keepAll(outputs: List<File>): List<File> = try { outputs.map(::moveIn) } finally { refresh() }

    @Synchronized
    private fun moveIn(output: File): File {
        if (!output.isFile) return output
        val dir = dir()
        if (output.parentFile?.canonicalPath == dir.canonicalPath) return output
        // Copied, not renamed: a rename keeps the cache folder's storage group, so Android would go on counting the
        // file as cache in the app's storage figures. The copy has a hidden name until it is whole, so a process that ends
        // half-way never leaves a cut-off file in the list; CacheCleaner removes what is left of it.
        val partial = File(dir, ".restoring_${UUID.randomUUID()}")
        val copied = runCatching { copyFile(output, partial) }.isSuccess
        val kept = if (copied) place(partial, dir, output.name) else null
        if (kept != null) output.delete() else partial.delete()
        // The copy needs the file's size free a second time. On a nearly full phone the file itself is moved instead (same
        // volume, no extra space): counted as cache in the storage figures, but not deleted with the cache after a day.
        return kept ?: place(output, dir, output.name) ?: output
    }

    /** Renames [from] into [dir] under a free version of [name]; null, with [from] left as it was, if that fails. */
    private fun place(from: File, dir: File, name: String): File? {
        // With no space at all even the empty claim cannot be created, while a rename may still work.
        val claim = runCatching { claimFreeName(dir, name) }.getOrNull()
        val target = claim ?: freeName(dir, name)
        if (from.renameTo(target)) return target
        claim?.delete()
        return null
    }

    @Synchronized
    fun delete(file: File): Boolean {
        val inside = file.parentFile?.canonicalPath == dir().canonicalPath
        val gone = inside && file.delete()
        hidden -= file.absolutePath
        refresh()
        return gone
    }

    /** Takes [file] off the list without deleting it; [delete] or [unhide] settles it. */
    @Synchronized
    fun hide(file: File) {
        hidden += file.absolutePath
        refresh()
    }

    @Synchronized
    fun unhide(file: File) {
        hidden -= file.absolutePath
        refresh()
    }

    @Synchronized
    fun refresh() {
        _items.value = dir().listFiles { f -> f.isFile && !f.name.startsWith(".") && f.absolutePath !in hidden }
            .orEmpty()
            .map { ToolResultFile(it, it.length(), it.lastModified()) }
            .sortedByDescending { it.modifiedAt }
    }

    companion object {
        const val DIR = "tool_results"

        /**
         * B1: like [freeName], but the name is claimed (an empty file is created for it, atomically) before it is returned, so
         * a tool finishing at the same moment cannot take it between the check and the rename; the caller renames its finished
         * file over the claim. The caller deletes the claim if it gives up.
         */
        internal fun claimFreeName(dir: File, name: String): File {
            while (true) {
                val candidate = freeName(dir, name)
                if (candidate.createNewFile()) return candidate
            }
        }

        internal fun freeName(dir: File, name: String): File {
            val plain = File(dir, name)
            if (!plain.exists()) return plain
            val base = name.substringBeforeLast('.')
            val extension = name.substringAfterLast('.', "").let { if (it.isEmpty() || it == name) "" else ".$it" }
            var n = 2
            while (true) {
                val candidate = File(dir, "$base ($n)$extension")
                if (!candidate.exists()) return candidate
                n++
            }
        }
    }
}
