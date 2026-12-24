package com.example.scanpro.feature.tools

import com.example.scanpro.core.concurrent.BackgroundWork
import androidx.core.graphics.createBitmap
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.Dp
import com.example.scanpro.core.memory.MemoryTrim
import com.example.scanpro.imaging.PdfThumbDisk

private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

private fun iconFor(extension: String): ImageVector = when (extension.lowercase()) {
    "zip" -> Icons.Default.FolderZip
    "txt", "docx", "xlsx", "pptx" -> Icons.Default.Description
    in IMAGE_EXTENSIONS -> Icons.Default.Image
    else -> Icons.Default.PictureAsPdf
}

/** Small first-page and picture thumbnails, kept while the app runs so scrolling a list does not render them again. */
private object ThumbCache {
    private val cache = MemoryTrim.track(object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    })

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) { cache.put(key, bitmap) }
}

/** Why a thumbnail could not be drawn: a protected PDF shows a lock, anything else its type icon. */
private sealed interface Thumb {
    class Picture(val bitmap: Bitmap) : Thumb
    class Symbol(val icon: ImageVector) : Thumb
}

private fun openDescriptor(context: Context, source: Any): ParcelFileDescriptor? = when (source) {
    is File -> ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
    is Uri -> if (source.scheme == "file") ParcelFileDescriptor.open(File(source.path.orEmpty()), ParcelFileDescriptor.MODE_READ_ONLY)
        else context.contentResolver.openFileDescriptor(source, "r")
    else -> null
}

/**
 * Width in pixels of a first-page thumbnail [heightPx] tall: the page's own shape, but never wider than four times its
 * height, so a banner-shaped or damaged page (width far above height, or a height of 0) cannot ask for a huge bitmap.
 */
internal fun firstPageThumbWidth(pageWidth: Int, pageHeight: Int, heightPx: Int): Int {
    val height = heightPx.coerceAtLeast(1)
    val scale = height.toFloat() / pageHeight.coerceAtLeast(1)
    return (pageWidth * scale).toInt().coerceIn(1, height * 4)
}

/** First page of a PDF or the picture itself, [heightPx] tall. Reads disk: call off the main thread. */
private fun loadThumb(context: Context, source: Any, extension: String, heightPx: Int): Thumb = runCatching<Thumb> {
    when (extension.lowercase()) {
        "pdf" -> try {
            openDescriptor(context, source)?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount == 0) return@use Thumb.Symbol(Icons.Default.PictureAsPdf)
                    renderer.openPage(0).use { page ->
                        val bitmap = createBitmap(firstPageThumbWidth(page.width, page.height, heightPx), heightPx)
                        bitmap.eraseColor(AndroidColor.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        Thumb.Picture(bitmap)
                    }
                }
            } ?: Thumb.Symbol(Icons.Default.PictureAsPdf)
        } catch (_: SecurityException) {
            Thumb.Symbol(Icons.Default.Lock)
        }
        in IMAGE_EXTENSIONS -> openDescriptor(context, source)?.use { pfd ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, bounds)
            var sample = 1
            while (bounds.outHeight / (sample * 2) >= heightPx) sample *= 2
            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.let { Thumb.Picture(it) }
        } ?: Thumb.Symbol(iconFor(extension))
        else -> Thumb.Symbol(iconFor(extension))
    }
}.getOrElse { Thumb.Symbol(iconFor(extension)) }

/**
 * A portrait thumbnail of a file, the way iLovePDF lists files: the PDF's first page or the picture, a type icon for
 * anything else. [cacheKey] must change when the file does (include its modified time).
 */
@Composable
internal fun FileThumbnail(
    source: Any,
    extension: String,
    cacheKey: String,
    modifier: Modifier = Modifier,
    /** How tall to render the page: Home's cards (F140) are 175 dp, the list rows 60 dp. */
    renderHeight: Dp = 64.dp,
    /**
     * Keep a PDF's picture between starts ([PdfThumbDisk]); only where [cacheKey] changes with the file, and only ever for a
     * file the app reads in place: one in the app's own folders (a tool's result, an unlocked copy) is never kept.
     */
    keepOnDisk: Boolean = false
) {
    val context = LocalContext.current
    val heightPx = with(LocalDensity.current) { renderHeight.roundToPx() }
    val thumb by produceState<Thumb?>(ThumbCache.get(cacheKey)?.let { Thumb.Picture(it) }, cacheKey) {
        if (value != null) return@produceState
        value = withContext(BackgroundWork.thumbnails) {
            val keeps = keepOnDisk && extension.equals("pdf", ignoreCase = true) && PdfThumbDisk.mayKeep(context, source)
            val version = "$cacheKey|$heightPx"
            val kept = if (keeps) PdfThumbDisk.read(context, source.toString(), version)?.let { Thumb.Picture(it) } else null
            (kept ?: loadThumb(context, source, extension, heightPx).also { if (keeps && it is Thumb.Picture) PdfThumbDisk.write(context, source.toString(), version, it.bitmap) })
                .also { if (it is Thumb.Picture) ThumbCache.put(cacheKey, it.bitmap) }
        }
    }
    val thumbSizeModifier = if (renderHeight == 64.dp) Modifier.size(width = 46.dp, height = 60.dp) else Modifier
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .then(thumbSizeModifier)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
    ) {
        when (val t = thumb) {
            is Thumb.Picture -> Image(
                bitmap = t.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
            )
            is Thumb.Symbol -> Box(contentAlignment = Alignment.Center) {
                Icon(t.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
            null -> Unit
        }
    }
}

/** Size of a picked file, from its provider. Reads the provider: call off the main thread. */
internal fun sizeOf(context: Context, uri: Uri): Long = runCatching {
    if (uri.scheme == "file") File(uri.path.orEmpty()).length()
    else context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
    } ?: 0L
}.getOrDefault(0L)

internal fun recentTime(time: Long, now: Long): String = com.example.scanpro.core.ui.recentTime(time, now)
