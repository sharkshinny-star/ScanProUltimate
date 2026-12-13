package com.example.scanpro.core.ui

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Adds finished pictures (PDF to images, Extract images) to the phone's gallery as Pictures/Document Scanner-PDF Converter/<name> through
 * MediaStore. Android 10 and later only, where this needs no storage permission; on older Android it saves nothing and
 * the result card offers Share and Save to device instead.
 */
object GallerySaver {
    /** Whether this Android can save to the gallery without asking for a permission. */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** The picture type MediaStore is told for [file]; null for a file that is not a picture the gallery shows. */
    fun imageMimeFor(file: File): String? = when (file.extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> null
    }

    /**
     * Copies each picture in [files] into the gallery and returns how many were saved. Files that are not pictures are
     * skipped. Call it off the main thread. An entry whose copy fails is removed again, so no half-written, invisible
     * picture is left behind.
     */
    fun save(context: Context, files: List<File>): Int {
        if (!isSupported) return 0
        val resolver = context.contentResolver
        var saved = 0
        for (file in files) {
            val mime = imageMimeFor(file) ?: continue
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Document Scanner-PDF Converter")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: continue
            val written = runCatching {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
            }.getOrDefault(false)
            if (!written) {
                runCatching { resolver.delete(uri, null, null) }
                continue
            }
            val published = runCatching {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }.isSuccess
            if (published) saved++ else runCatching { resolver.delete(uri, null, null) }
        }
        return saved
    }
}
