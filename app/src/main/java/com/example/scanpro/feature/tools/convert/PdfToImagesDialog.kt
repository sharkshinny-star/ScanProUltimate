package com.example.scanpro.feature.tools.convert

import com.example.scanpro.feature.tools.MoreOptions
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.image.ImageToolNotice
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.platform.testTag
import android.text.format.Formatter
import com.example.scanpro.feature.tools.edit.PageSetSaver
import com.example.scanpro.feature.tools.pages.PageRangePicker
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.feature.tools.PREF_IMG_EXPORT_DPI
import com.example.scanpro.feature.tools.PREF_IMG_EXPORT_FORMAT
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.readToolInt
import com.example.scanpro.feature.tools.saveToolChoice
import com.example.scanpro.feature.tools.saveToolInt
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.ImageExportFormat
import com.example.scanpro.imaging.PageRanges
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfToImagesMath
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.ExperimentalLayoutApi

/** Encodes [bitmap] as the engine does for [format]. */
private fun encodeLike(bitmap: Bitmap, format: ImageExportFormat, out: OutputStream) {
    when (format) {
        ImageExportFormat.JPEG -> bitmap.compress(Bitmap.CompressFormat.JPEG, PdfToImagesMath.JPEG_QUALITY, out)
        ImageExportFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, PdfToImagesMath.WEBP_QUALITY, out)
        } else {
            @Suppress("DEPRECATION")
            bitmap.compress(Bitmap.CompressFormat.WEBP, PdfToImagesMath.WEBP_QUALITY, out)
        }
    }
}

private fun formatName(format: ImageExportFormat): String = when (format) {
    ImageExportFormat.JPEG -> "JPG"
    ImageExportFormat.PNG -> "PNG"
    else -> "WebP"
}

// ---------------------------------------------------------------------------------------------------------------
// PDF to images
// ---------------------------------------------------------------------------------------------------------------

/**
 * Samples are drawn at most this wide; the size of the full picture is scaled up from them by pixel count. A smaller
 * sample packs more detail into each pixel and tends to overstate the size, so this keeps the default 150 dpi on A4
 * and Letter (1240 and 1275 px) at full size; at about 9 MB for an A4 page a sample fits the session's page cache,
 * where 2000 px (22.6 MB at 300 dpi) emptied it.
 */
private const val SAMPLE_MAX_WIDTH = 1280

/**
 * Bytes the export will take: up to three of the chosen pages (first, middle, last) are drawn at the chosen size
 * (or [SAMPLE_MAX_WIDTH] wide when larger) and encoded as the engine encodes them, and the bytes per pixel are
 * scaled to every chosen page's pixels. Null when no sample could be drawn. Cancelling stops it before the next
 * drawing or encoding; one already running goes to its end.
 */
private suspend fun estimatePdfImages(session: PdfPreviewSession, chosen: List<Int>, sizes: List<Pair<Int, Int>>, scale: Float, format: ImageExportFormat): Long? {
    if (chosen.isEmpty()) return null
    fun pixelsOf(page: Int): Pair<Int, Int> {
        val (w, h) = sizes.getOrNull(page - 1) ?: (595 to 842)
        return PdfToImagesMath.pixelSize(w, h, scale)
    }
    var sampleBytes = 0L
    var samplePixels = 0L
    for (page in listOf(chosen.first(), chosen[chosen.size / 2], chosen.last()).distinct()) {
        currentCoroutineContext().ensureActive()
        val (width, _) = pixelsOf(page)
        // A cached page belongs to the session: it is read here, never recycled.
        val bitmap = session.render(page - 1, minOf(width, SAMPLE_MAX_WIDTH)) ?: continue
        currentCoroutineContext().ensureActive()
        val out = ByteArrayOutputStream()
        encodeLike(bitmap, format, out)
        sampleBytes += out.size()
        samplePixels += bitmap.width.toLong() * bitmap.height
    }
    if (samplePixels <= 0) return null
    val total = chosen.sumOf { page -> pixelsOf(page).let { (w, h) -> w.toLong() * h } }
    return PdfToImagesMath.scaleBytes(sampleBytes, samplePixels, total)
}

private val PICKER_HEIGHT = 300.dp
private const val PICKER_THUMB_WIDTH = 200
internal const val PER_PAGE_SIZE_TAG = "pdf2img_per_page_size"

/** A finished size estimate; [bytes] is null when no sample could be drawn. Null itself means still working it out. */
internal class Estimate(val bytes: Long?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PdfToImagesDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (format: ImageExportFormat, pages: List<Int>?, scale: Float) -> Unit
) {
    val context = LocalContext.current
    var format by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_IMG_EXPORT_FORMAT, ImageExportFormat.JPEG)) }
    var dpi by rememberSaveable {
        mutableIntStateOf(readToolInt(context, PREF_IMG_EXPORT_DPI, PdfToImagesMath.DPI_CHOICES, PdfToImagesMath.DEFAULT_DPI))
    }
    var allPages by rememberSaveable { mutableStateOf(true) }
    var picked by rememberSaveable(stateSaver = PageSetSaver) { mutableStateOf<Set<Int>>(emptySet()) }
    val opened by rememberOpenedPdf(uri, allPageSizes = true)
    val pdf = opened
    val pageCount = pdf?.facts?.pageCount
    val scale = PdfToImagesMath.scaleFor(dpi)

    // The pages to export, from the choice and the typed ranges: null while there is nothing valid to export.
    val parsed: Result<List<Int>>? = when {
        pageCount == null || pageCount <= 0 -> null
        allPages -> Result.success((1..pageCount).toList())
        picked.isEmpty() -> null
        else -> Result.success(PdfToImagesMath.chosenPages(picked.map { it + 1 }, pageCount))
    }
    val chosen = parsed?.getOrNull()
    val sizes = pdf?.pageSizes.orEmpty()
    val pixelSizes = remember(chosen, sizes, scale) {
        chosen?.map { page -> sizes.getOrNull(page - 1)?.let { (w, h) -> PdfToImagesMath.pixelSize(w, h, scale) } ?: (0 to 0) }
    }
    val capped = remember(chosen, sizes, scale) {
        chosen?.count { page -> sizes.getOrNull(page - 1)?.let { (w, h) -> PdfToImagesMath.isCapped(w, h, scale) } == true } ?: 0
    }
    val estimate by produceState<Estimate?>(null, pdf?.session, chosen, scale, format) {
        value = null
        val session = pdf?.session
        if (session == null || chosen.isNullOrEmpty()) return@produceState
        delay(300)
        // At low priority, so the samples step aside for the screen; on Dispatchers.Default a changed choice left the
        // old estimate drawing and encoding all its samples next to the new one.
        value = Estimate(withContext(BackgroundWork.tools) {
            try {
                estimatePdfImages(session, chosen, sizes, scale, format)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
        })
    }

    val count = chosen?.size ?: 0
    val largest = pixelSizes?.maxByOrNull { (w, h) -> w.toLong() * h }
    val sameSize = pixelSizes?.distinct()?.size == 1
    val dims = largest?.let { (w, h) -> stringResource(R.string.img_tool_dims, w, h) }
    val dimsLabel = dims?.let { if (sameSize) it else stringResource(R.string.cvt_up_to, it) }
    val name = formatName(format)
    val support = when {
        pdf == null -> stringResource(R.string.cvt_reading_pdf)
        pdf.session == null || pageCount == null -> stringResource(R.string.cvt_pdf_unreadable)
        !allPages && picked.isEmpty() -> stringResource(R.string.cvt_pages_choose)
        parsed?.isFailure == true -> parsed?.exceptionOrNull()?.localizedMessage ?: stringResource(R.string.cvt_pages_choose)
        count > 1 -> pluralStringResource(R.plurals.cvt_pdf2img_zip, count, count, name)
        else -> stringResource(R.string.cvt_pdf2img_single, name)
    }

    ToolPage(
        title = stringResource(R.string.tools_card_pdf2img),
        onClose = onDismiss,
        actionLabel = if (count > 0) pluralStringResource(R.plurals.cvt_pdf2img_action, count, count) else stringResource(R.string.tools_pdf2img_export_button),
        onAction = {
            if (chosen != null) {
                saveToolChoice(context, PREF_IMG_EXPORT_FORMAT, format)
                saveToolInt(context, PREF_IMG_EXPORT_DPI, dpi)
                onConfirm(format, if (allPages) null else chosen, scale)
            }
        },
        actionEnabled = !chosen.isNullOrEmpty(),
        actionSupport = support,
        actionSupportIsHint = pdf == null || (pdf?.session != null && !allPages && picked.isEmpty()),
        demoToolId = "pdf2img"
    ) {
        PickedFileRow(uri)
        PdfResultPreview(pdf?.facts, height = 180.dp)
        if (capped > 0) {
            ImageToolNotice(pluralStringResource(R.plurals.cvt_pdf2img_capped, capped, capped, PdfToImagesMath.MAX_SIDE))
        }
        if (pixelSizes != null && !sameSize) ToolHint(stringResource(R.string.cvt_pdf2img_mixed))

        ToolTour("pdf2img", ready = pageCount != null && allPages)
        ToolSection(stringResource(R.string.tools_pdf2img_pages)) {
            SegmentedChoice(
                options = listOf(
                    true to (pageCount?.let { stringResource(R.string.tools_pdf2img_all_count, it) } ?: stringResource(R.string.tools_pdf2img_all)),
                    false to stringResource(R.string.tools_pdf2img_some)
                ),
                selected = allPages,
                onSelect = { allPages = it },
                modifier = Modifier.coachTarget("pdf2img-pages")
            )
            if (!allPages && pageCount != null) {
                // A fixed height: the grid scrolls inside it, and the page's own scroll keeps its place around it.
                PageRangePicker(
                    pageCount = pageCount,
                    selected = picked,
                    onSelectedChange = { picked = it },
                    modifier = Modifier.requiredHeight(PICKER_HEIGHT),
                    currentPage = 0,
                    thumbnail = { page -> pdf?.session?.render(page, PICKER_THUMB_WIDTH) },
                    tileMinSize = 80.dp
                )
            }
        }

        ToolSection(stringResource(R.string.tools_pdf2img_resolution)) {
            SegmentedChoice(
                options = PdfToImagesMath.DPI_CHOICES.map { it to stringResource(R.string.cvt_dpi, it) },
                selected = dpi,
                onSelect = { dpi = it }
            )
            ToolHint(
                stringResource(
                    when (dpi) {
                        96 -> R.string.cvt_dpi_screen
                        150 -> R.string.cvt_dpi_standard
                        220 -> R.string.cvt_dpi_sharp
                        else -> R.string.cvt_dpi_print
                    }
                ) + (dims?.let { "\n" + stringResource(R.string.cvt_dpi_pixels, dpi, it) } ?: "")
            )
            // What one page costs at this resolution and format, from the same samples as the total below.
            val perPageBytes = estimate?.bytes?.takeIf { count > 0 }?.div(count)
            if (perPageBytes != null) {
                Text(
                    stringResource(R.string.cvt_pdf2img_per_page, Formatter.formatShortFileSize(context, perPageBytes), dpi, name),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(PER_PAGE_SIZE_TAG)
                )
            }
        }

        // JPG suits most people; the other formats are folded away (still applied while folded).
        val formatChoices = listOf(ImageExportFormat.JPEG to "JPG", ImageExportFormat.PNG to "PNG", ImageExportFormat.WEBP to "WebP")
        MoreOptions(summary = formatChoices.firstOrNull { it.first == format }?.second) {
            ToolSection(stringResource(R.string.tools_pdf2img_format)) {
                SegmentedChoice(
                    options = formatChoices,
                    selected = format,
                    onSelect = { format = it }
                )
                ToolHint(
                    stringResource(
                        when (format) {
                            ImageExportFormat.JPEG -> R.string.cvt_format_jpg
                            ImageExportFormat.PNG -> R.string.cvt_format_png
                            else -> R.string.cvt_format_webp
                        }
                    )
                )
            }
        }

        if (pdf != null) {
            val after = when {
                chosen.isNullOrEmpty() -> PdfOutcome(pages = null, bytes = null)
                estimate == null -> null
                else -> PdfOutcome(pages = count, bytes = estimate?.bytes, approximate = true, files = count, pagesLabel = dimsLabel)
            }
            PdfOutcomeRow(pdf.facts, after)
        }
    }
}
