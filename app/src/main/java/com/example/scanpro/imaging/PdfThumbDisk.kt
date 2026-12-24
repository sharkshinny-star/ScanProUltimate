package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/**
 * The small first-page pictures of the phone's own PDFs, kept between starts (F798, the owner's decision): a list of PDFs
 * used to open each file and draw its first page again after every start, two at a time, while the rows stood empty.
 *
 * Privacy, as `SECURITY.md` says: app-private `cache/file_thumbs`, file names that are hashes, a fixed budget. Only for a
 * file the app reads where it lies ([mayKeep]); never for a file in the app's own folders, which is where unlocked copies
 * of protected PDFs and the tools' results live. [clear] and [forget] take them away with the list they belong to.
 */
internal object PdfThumbDisk {
    private const val DIR = "file_thumbs"
    private const val MAX_BYTES = 24L * 1024 * 1024
    private const val TRIM_TO_BYTES = 16L * 1024 * 1024
    private const val JPEG_QUALITY = 85
    /** The budget is checked once in this many writes: listing the folder each time would cost more than it saves. */
    private const val WRITES_PER_TRIM = 40
    private val writes = AtomicInteger()

    private fun folder(context: Context) = File(context.cacheDir, DIR)

    /** True for a `content://` link or a file outside the app's own folders: a picture of anything else is never kept. */
    fun mayKeep(context: Context, source: Any): Boolean = when (source) {
        is Uri -> when (source.scheme) {
            // Not the app's own provider: its links lead to files in the app's folders.
            "content" -> source.authority?.startsWith(context.packageName) != true
            "file" -> mayKeep(context, File(source.path.orEmpty()))
            else -> false
        }
        is File -> runCatching {
            val path = source.canonicalPath
            listOfNotNull(context.cacheDir, context.filesDir, context.dataDir, context.externalCacheDir, context.getExternalFilesDir(null))
                .none { own -> path.startsWith(own.canonicalPath + File.separator) }
        }.getOrDefault(false)
        else -> false
    }

    /** "<hash of the file's address>-<hash of its version and size>.jpg": [forget] finds a file's pictures by the first part. */
    private fun name(address: String, version: String) = hash(address) + "-" + hash(version) + ".jpg"

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    /** The picture kept for [address] in the [version] given (its modified time, the size asked for), or null. */
    fun read(context: Context, address: String, version: String): Bitmap? = runCatching {
        val file = File(folder(context), name(address, version))
        if (!file.isFile) return null
        // JPEG, so opaque: RGB_565 holds it at half the memory.
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) ?: run { file.delete(); null }
    }.getOrNull()

    /** Keeps [bitmap]; written whole beside its place, then moved there, so a write cut short leaves nothing half-made. */
    fun write(context: Context, address: String, version: String, bitmap: Bitmap) {
        runCatching {
            val dir = folder(context).apply { mkdirs() }
            // An older version of the same file is of no use any more.
            dir.listFiles { f -> f.name.startsWith(hash(address) + "-") }?.forEach { it.delete() }
            val target = File(dir, name(address, version))
            val part = File(dir, target.name + ".part")
            part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            if (!part.renameTo(target)) part.delete()
            if (writes.incrementAndGet() % WRITES_PER_TRIM == 0) trim(dir)
        }
    }

    /** The oldest go first once the folder is over its budget. */
    internal fun trim(dir: File, maxBytes: Long = MAX_BYTES, trimTo: Long = TRIM_TO_BYTES) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (file in files) {
            if (total <= trimTo) break
            total -= file.length()
            file.delete()
        }
    }

    /** The pictures of the file at [address] go: it was taken off its list. */
    fun forget(context: Context, address: String) {
        runCatching { folder(context).listFiles { f -> f.name.startsWith(hash(address) + "-") }?.forEach { it.delete() } }
    }

    /** All of them go ("Clear list"). */
    fun clear(context: Context) {
        runCatching { folder(context).deleteRecursively() }
    }
}
