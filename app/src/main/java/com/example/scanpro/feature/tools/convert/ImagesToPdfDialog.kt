package com.example.scanpro.feature.tools.convert

import com.example.scanpro.core.designsystem.onPaperAccent
import com.example.scanpro.feature.tools.MoreOptions
import com.example.scanpro.feature.tools.PageSizeCards
import com.example.scanpro.feature.tools.PageSizeOption
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.sizeOf
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.feature.tools.PREF_IMG2PDF_MARGIN
import com.example.scanpro.feature.tools.PREF_IMG2PDF_QUALITY
import com.example.scanpro.feature.tools.PREF_IMG2PDF_SIZE
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.saveToolChoice
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.imaging.ImageMargin
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PaperSizes
import com.example.scanpro.imaging.PdfExporter
import com.example.scanpro.imaging.PdfToImagesMath
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------------------------
// Images to PDF
// ---------------------------------------------------------------------------------------------------------------

/** A picked picture as it will be placed: its size as shown (EXIF rotation applied) and its file. */
private class PickedImage(val width: Int, val height: Int, val bytes: Long, val path: String?)

private class PickedImages(val items: List<PickedImage>, val first: Bitmap?) {
    val totalBytes: Long get() = items.sumOf { it.bytes }
}

private fun readPicked(context: Context, uri: Uri): PickedImage? = runCatching {
    val path = if (uri.scheme == "file") uri.path else null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val rotation: Int
    val bytes: Long
    if (path != null) {
        BitmapFactory.decodeFile(path, bounds)
        rotation = runCatching { ExifInterface(path).rotationDegrees }.getOrDefault(0)
        bytes = File(path).length()
    } else {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        rotation = runCatching { context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } }.getOrNull() ?: 0
        bytes = sizeOf(context, uri)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    val turned = rotation % 180 != 0
    PickedImage(if (turned) bounds.outHeight else bounds.outWidth, if (turned) bounds.outWidth else bounds.outHeight, bytes, path)
}.getOrNull()

/** The picture's pixels as the PDF stores them: no longer side than [quality]'s limit. */
private fun storedPixels(image: PickedImage, quality: PdfQuality): Pair<Int, Int> {
    val long = maxOf(image.width, image.height)
    val k = minOf(1f, quality.maxImageDimension.toFloat() / long)
    return (image.width * k).toInt().coerceAtLeast(1) to (image.height * k).toInt().coerceAtLeast(1)
}

/** The PDF's size: up to three pictures are encoded as the PDF stores them, and scaled to every picture's pixels. */
private fun estimateImagesPdf(images: List<PickedImage>, quality: PdfQuality): Long? {
    if (images.isEmpty()) return null
    var sampleBytes = 0L
    var samplePixels = 0L
    for (image in listOf(images.first(), images[images.size / 2], images.last()).distinct()) {
        val path = image.path ?: continue
        val bitmap = ImageProcessor.decodeOrientedScaled(path, 1200)?.let(PdfExporter::onWhite) ?: continue
        try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, PdfExporter.jpegQualityFor(quality), out)
            // A sample is never larger than the stored picture: count it at the size it really has.
            sampleBytes += out.size()
            samplePixels += bitmap.width.toLong() * bitmap.height
        } finally {
            bitmap.recycle()
        }
    }
    if (samplePixels <= 0) return null
    val total = images.sumOf { storedPixels(it, quality).let { (w, h) -> w.toLong() * h } }
    // About 2 kB a page for the page's own objects.
    return PdfToImagesMath.scaleBytes(sampleBytes, samplePixels, total) + images.size * 2_000L
}

/** Pictures with fewer dots per inch than this on the page look soft when printed. */
private const val SOFT_PRINT_DPI = 100

/** Page size, margin and quality for Images to PDF, with the first page drawn as it will come out. */
@Composable
internal fun ImagesToPdfDialog(
    images: List<Uri>,
    onDismiss: () -> Unit,
    onConfirm: (PdfPageSize, PdfQuality, ImageMargin) -> Unit
) {
    val context = LocalContext.current
    var size by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_IMG2PDF_SIZE, PdfPageSize.AUTO)) }
    var quality by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_IMG2PDF_QUALITY, PdfQuality.BALANCED)) }
    var margin by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_IMG2PDF_MARGIN, ImageMargin.SMALL)) }
    val picked by produceState<PickedImages?>(null, images) {
        value = withContext(Dispatchers.IO) {
            val items = images.mapNotNull { readPicked(context, it) }
            val first = items.firstOrNull()?.path?.let { ImageProcessor.decodeOrientedScaled(it, 720) }
            PickedImages(items, first)
        }
    }
    val loaded = picked
    val estimate by produceState<Estimate?>(null, loaded, quality) {
        value = null
        val items = loaded?.items ?: return@produceState
        delay(250)
        value = Estimate(withContext(BackgroundWork.tools) { runCatching { estimateImagesPdf(items, quality) }.getOrNull() })
    }
    // Pictures that will be printed at too few dots per inch for the chosen page.
    val soft = remember(loaded, size, margin, quality) {
        loaded?.items?.count { image ->
            val (w, h) = storedPixels(image, quality)
            val layout = PdfExporter.layoutPage(size, null, w, h, pageNumbers = false, border = margin.points)
            layout.width > 0f && w / (layout.width / 72f) < SOFT_PRINT_DPI
        } ?: 0
    }
    val unreadable = loaded?.let { images.size - it.items.size } ?: 0
    val count = loaded?.items?.size ?: images.size

    ToolPage(
        title = pluralStringResource(R.plurals.tools_img2pdf_title, count, count),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_img2pdf_create),
        onAction = {
            saveToolChoice(context, PREF_IMG2PDF_SIZE, size)
            saveToolChoice(context, PREF_IMG2PDF_QUALITY, quality)
            saveToolChoice(context, PREF_IMG2PDF_MARGIN, margin)
            onConfirm(size, quality, margin)
        },
        actionEnabled = loaded != null && loaded.items.isNotEmpty(),
        actionSupportIsHint = loaded == null,
        actionSupport = when {
            loaded == null -> stringResource(R.string.cvt_reading_images)
            loaded.items.isEmpty() -> stringResource(R.string.tools_err_no_images)
            else -> pluralStringResource(R.plurals.cvt_img2pdf_support, count, count)
        },
        demoToolId = "img2pdf"
    ) {
        if (loaded != null) {
            loaded.items.firstOrNull()?.let { first -> PagePlacementPreview(first, loaded.first, size, margin, quality) }
        }
        if (unreadable > 0) ImageToolNotice(pluralStringResource(R.plurals.cvt_img2pdf_unreadable, unreadable, unreadable))
        if (soft > 0) ImageToolNotice(pluralStringResource(R.plurals.cvt_img2pdf_soft, soft, soft, SOFT_PRINT_DPI))

        ToolSection(stringResource(R.string.tools_img2pdf_page_size)) {
            PageSizeCards(
                options = PdfPageSize.entries.map {
                    when (it) {
                        PdfPageSize.A4 -> PageSizeOption(it, stringResource(it.labelRes), 210, 297)
                        PdfPageSize.LETTER -> PageSizeOption(it, stringResource(it.labelRes), 216, 279)
                        PdfPageSize.LEGAL -> PageSizeOption(it, stringResource(it.labelRes), 216, 356)
                        PdfPageSize.AUTO -> PageSizeOption(it, stringResource(it.labelRes), note = stringResource(R.string.choice_page_fits_image))
                    }
                },
                selected = size,
                onSelect = { size = it }
            )
            ToolHint(
                if (size == PdfPageSize.AUTO) stringResource(R.string.tools_img2pdf_auto_hint)
                else stringResource(R.string.tools_img2pdf_fitted_hint, stringResource(size.labelRes)) + "\n" + stringResource(R.string.cvt_img2pdf_orientation)
            )
        }
        ToolSection(stringResource(R.string.tools_img2pdf_quality)) {
            SegmentedChoice(
                options = PdfQuality.entries.map { it to stringResource(it.labelRes) },
                selected = quality,
                onSelect = { quality = it }
            )
            ToolHint(stringResource(R.string.cvt_img2pdf_quality_hint, quality.maxImageDimension))
        }
        // The margin is seldom changed and the page preview above already shows it: folded away, still applied.
        MoreOptions {
            ToolSection(stringResource(R.string.cvt_margin)) {
                SegmentedChoice(
                    options = listOf(
                        ImageMargin.NONE to stringResource(R.string.cvt_margin_none),
                        ImageMargin.SMALL to stringResource(R.string.cvt_margin_small),
                        ImageMargin.LARGE to stringResource(R.string.cvt_margin_large)
                    ),
                    selected = margin,
                    onSelect = { margin = it }
                )
                ToolHint(stringResource(R.string.cvt_margin_hint, PaperSizes.toMillimetres(margin.points).roundToInt()))
            }
        }

        if (loaded != null) {
            val after = estimate
            ConvertOutcomeRow(
                nowTitle = pluralStringResource(R.plurals.cvt_pictures, loaded.items.size, loaded.items.size),
                nowDetail = formatBytes(context, loaded.totalBytes),
                afterTitle = pluralStringResource(R.plurals.pdf_outcome_pages, loaded.items.size, loaded.items.size),
                afterDetail = when {
                    after == null -> stringResource(R.string.img_tool_estimating)
                    after.bytes == null -> stringResource(R.string.pdf_outcome_size_unknown)
                    else -> stringResource(R.string.img_tool_about, formatBytes(context, after.bytes))
                },
                beforeBytes = loaded.totalBytes,
                afterBytes = after?.bytes
            )
        }
    }
}

/** The first page as it will come out: the page, its margin and the picture placed exactly as the PDF places it. */
@Composable
private fun PagePlacementPreview(first: PickedImage, thumbnail: Bitmap?, pageSize: PdfPageSize, margin: ImageMargin, quality: PdfQuality) {
    val (w, h) = storedPixels(first, quality)
    val layout = PdfExporter.layoutPage(pageSize, null, w, h, pageNumbers = false, border = margin.points)
    val image = remember(thumbnail) { thumbnail?.asImageBitmap() }
    val paper = PaperSizes.name(layout.pageWidth.toFloat(), layout.pageHeight.toFloat())
    val mm = stringResource(
        R.string.cvt_size_mm,
        PaperSizes.toMillimetres(layout.pageWidth.toFloat()).roundToInt(),
        PaperSizes.toMillimetres(layout.pageHeight.toFloat()).roundToInt()
    )
    val orientation = stringResource(if (layout.pageWidth > layout.pageHeight) R.string.cvt_landscape else R.string.cvt_portrait)
    val caption = listOfNotNull(paper, mm, orientation).joinToString(" · ")
    val outline = MaterialTheme.colorScheme.outlineVariant
    val marginColour = onPaperAccent().copy(alpha = 0.35f)
    val placeholder = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = caption }) {
            val k = minOf(size.width * 0.9f / layout.pageWidth, size.height * 0.94f / layout.pageHeight)
            val pw = layout.pageWidth * k
            val ph = layout.pageHeight * k
            val left = (size.width - pw) / 2f
            val top = (size.height - ph) / 2f
            drawRoundRect(Color.Black.copy(alpha = 0.12f), Offset(left, top + 6f), Size(pw, ph), CornerRadius(6f))
            drawRect(Color.White, Offset(left, top), Size(pw, ph))
            val m = margin.points * k
            if (m > 0f) drawRect(marginColour, Offset(left + m, top + m), Size(pw - 2 * m, ph - 2 * m), style = Stroke(1.5f))
            val px = left + layout.left * k
            val py = top + layout.top * k
            val iw = layout.width * k
            val ih = layout.height * k
            if (image != null) {
                drawImage(image, dstOffset = IntOffset(px.roundToInt(), py.roundToInt()), dstSize = IntSize(iw.roundToInt().coerceAtLeast(1), ih.roundToInt().coerceAtLeast(1)))
            } else {
                drawRect(placeholder, Offset(px, py), Size(iw, ih))
            }
            drawRect(outline, Offset(left, top), Size(pw, ph), style = Stroke(1f))
        }
        Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
