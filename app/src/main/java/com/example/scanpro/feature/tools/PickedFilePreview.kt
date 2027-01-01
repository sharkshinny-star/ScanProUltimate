package com.example.scanpro.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import com.example.scanpro.feature.phonepdfs.PhoneThumbnails
import com.example.scanpro.feature.tools.pages.OrganizerPageViewer
import com.example.scanpro.feature.tools.pages.PageEdits
import com.example.scanpro.feature.tools.pages.PreviewCapabilities
import com.example.scanpro.feature.tools.pages.ThumbnailPageModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The picked file full screen, over the tool's page (F1026): swipe its pages, pinch to zoom, Back to the options as they were. Nothing
 * is written anywhere, so it is safe for the unlocked copy of a protected PDF too. [pages] is null for a picture.
 */
@Composable
internal fun PickedFilePreview(uri: Uri, pages: Int?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val models = remember(pages) { List(pages ?: 1) { ThumbnailPageModel(it) } }
    val none = remember { PageEdits(PreviewCapabilities(canMove = false, canRotate = false, canRemove = false), { _, _ -> }, { _, _ -> }, {}) }
    OrganizerPageViewer(
        models, 0,
        render = { index, width -> withContext(Dispatchers.IO) { if (pages != null) pdfPage(context, uri, index, width) else picture(context, uri, width) } },
        edits = none, onDismiss = onDismiss
    )
}

/** A very long page (a receipt) is drawn narrower rather than in a bitmap too large for the phone. */
private const val LONGEST = 4_096

private fun pdfPage(context: Context, uri: Uri, index: Int, width: Int): Bitmap? = runCatching {
    context.contentResolver.openFileDescriptor(uri, "r")?.use { file ->
        PdfRenderer(file).use { renderer ->
            renderer.openPage(index).use { page ->
                val scale = minOf(width.toFloat() / page.width, LONGEST.toFloat() / page.height)
                createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1)).also {
                    it.eraseColor(Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }
}.getOrNull()

private fun picture(context: Context, uri: Uri, width: Int): Bitmap? = runCatching {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
    var sample = 1
    while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= width) sample *= 2
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?.let { PhoneThumbnails.upright(context, uri, it) }
}.getOrNull()
