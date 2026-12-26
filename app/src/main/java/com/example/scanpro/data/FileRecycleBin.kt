package com.example.scanpro.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Recycle bin's half for files (plan A3, "Replace the original"): before a PDF is written over, an exact copy of
 * the old bytes is put here, kept as long as the Recycle bin keeps documents (30 days unless changed in Settings), and
 * can be written back over the file it came from. Library documents keep using [DocumentTrash]; this holds versions
 * of files, which are not documents with pages.
 *
 * Each entry is two files in [dir]: `<id>.bin` (the bytes, never changed) and `<id>.properties` (name, where it came
 * from, when). The record is written before the bytes get their final name, so bytes are never kept without one; bytes
 * found without a readable record (left by an older version) are listed with an empty name, not hidden. Plain streams
 * only, so it is tested on the JVM.
 */
@Singleton
class FileRecycleBin internal constructor(private val dirProvider: () -> File, private val now: () -> Long) {

    @Inject constructor(@ApplicationContext context: Context) : this({ File(context.filesDir, DIR) }, System::currentTimeMillis)

    /** One earlier version of a file. [name] is the file's own name ("Invoice.pdf"); [originalUri] where it was. Both are empty when the record is lost. */
    data class Entry(val id: String, val name: String, val originalUri: String, val trashedAt: Long, val file: File) {
        val sizeBytes: Long get() = file.length()
    }

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    /** Newest first. Call [refresh] (or any change) to fill it. */
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** False while [entries] is empty only because the folder has not been read yet. Set after [entries]. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private fun dir(): File = dirProvider().also { it.mkdirs() }

    @Synchronized
    fun refresh(): List<Entry> {
        val list = dir().listFiles { f -> f.isFile && f.name.endsWith(DATA) }.orEmpty().map(::readEntry).sortedByDescending { it.trashedAt }
        _entries.value = list
        _loaded.value = true
        return list
    }

    /**
     * Copies what [read] gives into the bin as an earlier version of [name] (from [originalUri]). Fails, leaving
     * nothing behind, when nothing can be read or the copy is empty.
     */
    @Synchronized
    fun keepCopy(name: String, originalUri: String, read: () -> InputStream?): Entry {
        return store(name, originalUri) { part, data ->
            (read() ?: error("cannot read the file")).use { input -> part.outputStream().use { input.copyTo(it) } }
            if (part.length() == 0L) error("the file is empty")
            moveInPlace(part, data)
        }
    }

    /**
     * Moves [file] (a safety copy made before a replace) into the bin; it is copied when a rename is not possible. When
     * this fails (for example the record cannot be written), [file] is still where it was.
     */
    @Synchronized
    fun adopt(file: File, name: String, originalUri: String): Entry {
        require(file.isFile && file.length() > 0L) { "nothing to keep" }
        return store(name, originalUri) { part, data ->
            if (!file.renameTo(data)) {
                file.copyTo(part)
                moveInPlace(part, data)
                file.delete()
            }
        }
    }

    /**
     * Writes the record, then lets [fill] put the bytes in place: into `data` in one step, or by way of `part`, which is
     * never listed. Leaves nothing behind when either fails.
     */
    private fun store(name: String, originalUri: String, fill: (part: File, data: File) -> Unit): Entry {
        val id = UUID.randomUUID().toString()
        val data = File(dir(), "$id$DATA")
        val part = File(dir(), "$id$PART")
        val at = try {
            writeMeta(id, name, originalUri).also { fill(part, data) }
        } catch (error: Exception) {
            part.delete()
            File(dir(), "$id$META$TEMP").delete()
            File(dir(), "$id$META").delete()
            throw error
        }
        refresh()
        return Entry(id, name, originalUri, at, data)
    }

    private fun moveInPlace(part: File, data: File) {
        if (!part.renameTo(data)) error("cannot keep the file")
    }

    /** How a [restore] ended. */
    enum class Restore {
        /** The file holds the old bytes again; the version it had is now in the bin. */
        RESTORED,
        /** Nothing was written (the file cannot be written to, or its current version cannot be kept first): the entry stays in the bin. */
        NOT_WRITABLE,
        /** The write failed; the file was put back as it was and the entry stays. */
        FAILED
    }

    /**
     * Writes [entry]'s bytes back through [writeOriginal] and reads them back through [readCurrent] to check them. The
     * version the file holds now is put into the bin first, so a restore never loses the later edits. On success the
     * restored entry leaves the bin.
     */
    @Synchronized
    fun restore(entry: Entry, readCurrent: () -> InputStream?, writeOriginal: () -> OutputStream?): Restore {
        if (!entry.file.isFile) return Restore.FAILED
        // No safety copy of the version the file holds now (unreadable, write-only grant, empty): write nothing, so the
        // caller keeps the earlier version as a new file instead and the later edits are never lost.
        val current = runCatching { keepCopy(entry.name, entry.originalUri, readCurrent) }.getOrNull()
            ?: return Restore.NOT_WRITABLE
        var started = false
        try {
            (writeOriginal() ?: return Restore.NOT_WRITABLE.also { delete(current) }).use { out ->
                started = true
                entry.file.inputStream().use { it.copyTo(out) }
            }
            val back = (readCurrent() ?: error("cannot read the file back")).use(::sha256)
            if (!back.contentEquals(entry.file.inputStream().use(::sha256))) error("the restored file differs")
            delete(entry)
            refresh()
            return Restore.RESTORED
        } catch (error: Exception) {
            if (!started) {
                delete(current)
                return Restore.NOT_WRITABLE
            }
            // Put the later version back; if that fails too, it is still in the bin.
            runCatching {
                (writeOriginal() ?: error("cannot write")).use { out -> current.file.inputStream().use { it.copyTo(out) } }
            }
            refresh()
            return Restore.FAILED
        }
    }

    @Synchronized
    fun delete(entry: Entry) {
        File(dir(), "${entry.id}$DATA").delete()
        File(dir(), "${entry.id}$META").delete()
        refresh()
    }

    @Synchronized
    fun clear() {
        dir().listFiles().orEmpty().forEach { it.delete() }
        refresh()
    }

    /** Deletes entries older than [retentionDays]; returns how many. The caller checks the clock first (TrashClock). */
    @Synchronized
    fun purgeExpired(retentionDays: Int): Int {
        val cutoff = now() - retentionDays.coerceAtLeast(1) * DAY_MS
        val expired = refresh().filter { it.trashedAt < cutoff }
        expired.forEach(::delete)
        // What a crash while keeping a file left: a half-made copy, or a record whose bytes never came. Never kept bytes.
        dir().listFiles { f ->
            val leftover = f.name.endsWith(PART) || f.name.endsWith(TEMP) ||
                (f.name.endsWith(META) && !File(f.parentFile, f.name.removeSuffix(META) + DATA).exists())
            leftover && f.lastModified() < cutoff
        }.orEmpty().forEach { it.delete() }
        return expired.size
    }

    /** Writes the record of [id] and returns its date. */
    private fun writeMeta(id: String, name: String, originalUri: String): Long {
        val at = now()
        val props = Properties().apply {
            setProperty("name", name)
            setProperty("uri", originalUri)
            setProperty("at", at.toString())
        }
        val meta = File(dir(), "$id$META")
        val temp = File(dir(), "$id$META$TEMP")
        temp.outputStream().use { props.store(it, null) }
        if (!temp.renameTo(meta)) { temp.copyTo(meta, overwrite = true); temp.delete() }
        return at
    }

    // A record that is missing, damaged or without its date (a crash or a full disk) takes the kept bytes' date, not 0,
    // so the next purge does not delete a version the user was told is kept.
    private fun readEntry(data: File): Entry {
        val id = data.name.removeSuffix(DATA)
        val props = Properties()
        runCatching { File(data.parentFile, "$id$META").inputStream().use { props.load(it) } }
        return Entry(id, props.getProperty("name").orEmpty(), props.getProperty("uri").orEmpty(), props.getProperty("at")?.toLongOrNull() ?: data.lastModified(), data)
    }

    companion object {
        const val DIR = "recycle_bin_files"
        private const val DATA = ".bin"
        private const val META = ".properties"
        private const val PART = ".part"
        private const val TEMP = ".tmp"
        private const val DAY_MS = 24L * 60L * 60L * 1000L

        internal fun sha256(input: InputStream): ByteArray {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
            return digest.digest()
        }
    }
}
