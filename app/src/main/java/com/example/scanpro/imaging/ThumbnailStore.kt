package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Small page previews kept on disk, so the library and document screens don't decode every full-size
 * page JPEG again after each process start. Each page gets its own folder (a hash of the page's path),
 * holding one file per decode size, named after the page file's size and timestamp; a page that is
 * re-rendered in place therefore misses the cache once and replaces its old preview.
 *
 * Only pages in the app's permanent storage are cached. Files in the cache folder (camera sessions,
 * imports in progress) are short-lived, so a copy of their preview would only be wasted work.
 */
object ThumbnailStore {
    private const val DIR_NAME = "thumbnails"
    private const val JPEG_QUALITY = 88
    private const val MAX_BYTES = 64L * 1024 * 1024
    private const val TRIM_TO_BYTES = 48L * 1024 * 1024

    /**
     * The preview of [path] at [maxDimension]: from disk when a copy matches the file's current version,
     * otherwise decoded from the page and written for next time. Null when the page can't be decoded.
     */
    fun load(context: Context, path: String, maxDimension: Int): Bitmap? {
        val source = File(path)
        val length = source.length()
        if (length <= 0L) return null
        if (!isPermanent(context, source)) return ImageProcessor.decodeScaled(path, maxDimension)?.let { compact(path, it) }

        val folder = folderFor(context, path)
        val target = File(folder, "$maxDimension-${source.lastModified()}-$length.jpg")
        if (target.isFile) {
            // Previews on disk are JPEG, so always opaque: RGB_565 keeps them at half the memory (P8).
            BitmapFactory.decodeFile(target.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })?.let { return it }
            target.delete() // A half-written or corrupt preview: make it again below.
        }
        val bitmap = ImageProcessor.decodeScaled(path, maxDimension) ?: return null
        runCatching { write(folder, target, bitmap, maxDimension) }
        return compact(path, bitmap)
    }

    /**
     * P8: a thumbnail only gets drawn, never read back, so a page that cannot have transparency (a JPEG) is held as
     * RGB_565, half the memory of ARGB_8888, which doubles what the thumbnail cache's byte budget holds. Any other
     * source (a PNG may carry alpha) keeps its config so transparent pixels are not turned black.
     */
    internal fun compact(path: String, bitmap: Bitmap): Bitmap {
        if (bitmap.config != Bitmap.Config.ARGB_8888) return bitmap
        val mime = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }.outMimeType
        if (mime != "image/jpeg") return bitmap
        val small = runCatching { bitmap.copy(Bitmap.Config.RGB_565, false) }.getOrNull() ?: return bitmap
        if (small !== bitmap) bitmap.recycle()
        return small
    }

    /** Drops every cached preview of [path], for when the page's own files are deleted. */
    fun forget(context: Context, path: String) {
        folderFor(context, path).deleteRecursively()
    }

    /** Keeps the cache under its size budget by dropping the previews written longest ago. */
    fun trim(context: Context) {
        val files = File(context.cacheDir, DIR_NAME).walkBottomUp().filter { it.isFile }.toList()
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= TRIM_TO_BYTES) break
            val size = file.length()
            if (file.delete()) {
                total -= size
                file.parentFile?.delete() // Only succeeds once the page's folder is empty.
            }
        }
    }

    private fun write(folder: File, target: File, bitmap: Bitmap, maxDimension: Int) {
        folder.mkdirs()
        // Earlier versions of this page at the same size are stale now.
        // (Another writer's temporary file is not stale: leave it, or its picture is deleted mid-write.)
        folder.listFiles { file -> file.name.startsWith("$maxDimension-") && file != target && !file.name.endsWith(".tmp") }?.forEach { it.delete() }
        // A name of its own: two writers of the same page shared one temporary file and could publish a half-written picture.
        val temp = File(folder, "${target.name}.${System.nanoTime()}.tmp")
        FileOutputStream(temp).buffered().use { out -> check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) }
        if (!temp.renameTo(target)) temp.delete()
    }

    private fun isPermanent(context: Context, file: File): Boolean =
        !file.absolutePath.startsWith(context.cacheDir.absolutePath + File.separator)

    private fun folderFor(context: Context, path: String) = File(File(context.cacheDir, DIR_NAME), hash(path))

    private fun hash(path: String): String =
        MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
}
