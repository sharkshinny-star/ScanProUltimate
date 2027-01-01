package com.example.scanpro.feature.tools.convert

import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.feature.tools.image.OutcomePair
import com.example.scanpro.feature.tools.fitsWithin
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import com.example.scanpro.feature.tools.saveToolBool
import com.example.scanpro.feature.tools.readToolBool
import com.example.scanpro.feature.tools.paperSizeOptions
import com.example.scanpro.feature.tools.PageSizeCards
import com.example.scanpro.feature.tools.PREF_OFFICE_LANDSCAPE
import com.example.scanpro.feature.tools.PREF_OFFICE_PAGE_SIZE
import com.example.scanpro.feature.tools.MoreOptions
import com.example.scanpro.feature.tools.toolActionLabel
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.kind
import com.example.scanpro.feature.tools.image.ChangeBadge
import com.example.scanpro.feature.tools.image.ExtractImagesPicker
import com.example.scanpro.feature.tools.image.ExtractPreview
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.image.OutcomeColumn
import com.example.scanpro.feature.tools.rememberPdfFacts
import com.example.scanpro.feature.tools.sizeOf
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredHeight
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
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
import com.example.scanpro.feature.tools.PREF_IMG_EXPORT_DPI
import com.example.scanpro.feature.tools.PREF_IMG_EXPORT_FORMAT
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.readToolInt
import com.example.scanpro.feature.tools.saveToolChoice
import com.example.scanpro.feature.tools.saveToolInt
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.imaging.ImageExportFormat
import com.example.scanpro.imaging.ImageMargin
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.OfficeSurvey
import com.example.scanpro.imaging.OfficeToHtml
import com.example.scanpro.imaging.PageRanges
import com.example.scanpro.imaging.PaperSizes
import com.example.scanpro.imaging.PdfExporter
import com.example.scanpro.imaging.PdfImageSurvey
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfRepairEngine
import com.example.scanpro.imaging.PdfToImagesMath
import com.example.scanpro.imaging.PdfToolsEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import android.provider.OpenableColumns

/*
 * The convert and info tools' pages (F211): PDF to images, Images to PDF, Office to PDF, Extract images and Repair.
 * Each says, before anything runs, exactly what will come out (how many files, their pixel or page size, an honest
 * "About" size worked out from a real sample) and turns the button off with the reason when the input makes no sense.
 * File reading, rendering and sampling run off the main thread; estimates wait for the choices to settle.
 */

// ---------------------------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------------------------

/** A picked PDF opened once for a tool page: its facts, its page sizes and the renderer for samples. */
internal class OpenedPdf(
    /** Null when the phone's renderer cannot open the file. */
    val session: PdfPreviewSession?,
    val facts: PdfFacts,
    /** Every page's size in points, when asked for; otherwise only the first page's. */
    val pageSizes: List<Pair<Int, Int>>,
)

/** Opens [uri] for the page's lifetime (one copy in the cache), off the main thread; null while opening. */
@Composable
internal fun rememberOpenedPdf(uri: Uri, allPageSizes: Boolean): State<OpenedPdf?> {
    val context = LocalContext.current
    return produceState<OpenedPdf?>(null, uri) {
        var session: PdfPreviewSession? = null
        // Closing waits for a sample being drawn; that wait belongs on a background thread, not the main one.
        fun closeSession() {
            session?.let { open -> Thread { open.close() }.start() }
        }
        try {
            value = withContext(Dispatchers.IO) {
                val bytes = sizeOf(context, uri)
                session = try {
                    PdfPreviewSession.open(context, uri)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
                val open = session ?: return@withContext OpenedPdf(null, PdfFacts(null, bytes, null, 0, 0), emptyList())
                val count = if (allPageSizes) open.pageCount else minOf(1, open.pageCount)
                val sizes = ArrayList<Pair<Int, Int>>(count)
                for (index in 0 until count) {
                    ensureActive()
                    sizes += open.pageSizePoints(index) ?: (595 to 842)
                }
                val first = sizes.firstOrNull() ?: (595 to 842)
                OpenedPdf(open, PdfFacts(open.pageCount, bytes, open.render(0, 900), first.first, first.second), sizes)
            }
        } catch (error: Throwable) {
            // Leaving the page while the pages were measured or the first was drawn never reached awaitDispose, so the
            // session (its renderer, file descriptor and copy of the PDF) was left open.
            closeSession()
            throw error
        }
        awaitDispose { closeSession() }
    }
}

/** What a look at a picked PDF with PDFBox found: the value, or why it could not be read. */
internal sealed interface Survey<out T> {
    class Ready<T>(val value: T) : Survey<T>
    object Locked : Survey<Nothing>
    object Failed : Survey<Nothing>
}

/** Reads [uri] with PDFBox off the main thread and hands the open document to [read]; null while reading. */
@Composable
internal fun <T> rememberPdfSurvey(uri: Uri, read: (PDDocument) -> T): State<Survey<T>?> {
    val context = LocalContext.current
    return produceState<Survey<T>?>(null, uri) {
        value = withContext(Dispatchers.IO) { FileLimits.stoppable { surveyPdf(context, uri, read) } }
    }
}

internal fun <T> surveyPdf(context: Context, uri: Uri, read: (PDDocument) -> T): Survey<T> {
    val temp = try {
        PdfToolsEngine.copyUriToTemp(context, uri, "survey_${UUID.randomUUID()}.pdf")
    } catch (_: Exception) {
        return Survey.Failed
    }
    return try {
        PdfToolsEngine.openPdf(temp).use { Survey.Ready(read(it)) }
    } catch (_: InvalidPasswordException) {
        Survey.Locked
    } catch (_: Exception) {
        Survey.Failed
    } catch (_: OutOfMemoryError) {
        Survey.Failed
    } finally {
        temp.delete()
    }
}

/** Now → After for tools whose input is not one PDF (pictures, an Office file): two short columns and the size change. */
@Composable
internal fun ConvertOutcomeRow(
    nowTitle: String,
    nowDetail: String,
    afterTitle: String?,
    afterDetail: String,
    beforeBytes: Long = 0,
    afterBytes: Long? = null,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        OutcomePair(now = {
            OutcomeColumn(stringResource(R.string.img_tool_now), nowTitle, nowDetail)
        }, after = {
            OutcomeColumn(stringResource(R.string.img_tool_after), afterTitle ?: "…", afterDetail)
            if (afterBytes != null && beforeBytes > 0) {
                val change = ((afterBytes - beforeBytes) * 100f / beforeBytes).roundToInt()
                if (change != 0) {
                    Spacer(Modifier.height(6.dp))
                    ChangeBadge(change)
                }
            }
        })
    }
}

/** One fact as a label and a value on a line, or under each other when the label's words are too long for its column. */
@Composable
internal fun FactRow(label: String, value: String) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        val column = with(LocalDensity.current) { ((maxWidth - 12.dp) * 0.42f).roundToPx() }
        if (measurer.fitsWithin(label, style, column, maxLines = 4)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
                Text(value, style = style, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.58f))
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = style, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** Facts on a card. */
@Composable
internal fun FactsCard(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Office to PDF
// ---------------------------------------------------------------------------------------------------------------

private fun readOfficeSurvey(context: Context, uri: Uri): OfficeSurvey = try {
    val resolver = context.contentResolver
    val name = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.takeIf { uri.scheme == "file" }
    val kind = OfficeToHtml.kindOf(resolver.getType(uri), name)
    resolver.openInputStream(uri)?.use { OfficeSurvey.of(kind, it) } ?: OfficeSurvey(kind, problem = OfficeSurvey.Problem.UNREADABLE)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    OfficeSurvey(null, problem = OfficeSurvey.Problem.UNREADABLE)
}

/** Office to PDF's page: what the file is, what the PDF will hold and what it leaves out, before converting. */
@Composable
internal fun OfficeToPdfPage(uri: Uri, onDismiss: () -> Unit, onConfirm: (PdfPageSize, landscape: Boolean) -> Unit) {
    val context = LocalContext.current
    // A4 upright until the user picks another paper; the last choice comes back.
    var paper by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_OFFICE_PAGE_SIZE, PdfPageSize.A4).takeIf { it != PdfPageSize.AUTO } ?: PdfPageSize.A4) }
    var landscape by rememberSaveable { mutableStateOf(readToolBool(context, PREF_OFFICE_LANDSCAPE, false)) }
    val paperName = stringResource(paper.labelRes)
    val survey by produceState<OfficeSurvey?>(null, uri) { value = withContext(Dispatchers.IO) { readOfficeSurvey(context, uri) } }
    val bytes by produceState(0L, uri) { value = withContext(Dispatchers.IO) { sizeOf(context, uri) } }
    val found = survey
    val problem = found?.problem
    val kindLabel = found?.kind?.let { stringResource(officeKindLabel(it)) } ?: stringResource(R.string.cvt_office_kind_unknown)
    val pages: String = when {
        found == null -> "…"
        found.slides != null -> pluralStringResource(R.plurals.cvt_office_slides, found.slides, found.slides)
        found.sheets != null -> pluralStringResource(R.plurals.cvt_office_sheets, found.sheets, found.sheets)
        found.lines != null -> pluralStringResource(R.plurals.cvt_office_lines, found.lines, found.lines)
        else -> stringResource(R.string.cvt_office_pages_later)
    }

    ToolPage(
        title = stringResource(R.string.tools_card_office),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.cvt_office_action),
        onAction = {
            saveToolChoice(context, PREF_OFFICE_PAGE_SIZE, paper)
            saveToolBool(context, PREF_OFFICE_LANDSCAPE, landscape)
            onConfirm(paper, landscape)
        },
        actionEnabled = found != null && problem == null,
        actionSupportIsHint = found == null,
        actionSupport = when {
            found == null -> stringResource(R.string.cvt_office_reading)
            problem == OfficeSurvey.Problem.LEGACY_OR_LOCKED -> stringResource(R.string.cvt_office_legacy)
            problem == OfficeSurvey.Problem.UNSUPPORTED -> stringResource(R.string.tools_err_office_unsupported)
            problem == OfficeSurvey.Problem.UNREADABLE -> stringResource(R.string.tools_err_office_unreadable)
            else -> stringResource(R.string.cvt_office_support)
        },
        demoToolId = "office"
    ) {
        PickedFileRow(uri)
        ConvertOutcomeRow(
            nowTitle = kindLabel,
            nowDetail = formatBytes(context, bytes),
            afterTitle = if (found == null) null else stringResource(R.string.cvt_office_after_pdf),
            afterDetail = pages
        )
        if (found != null && problem == null) {
            ToolSection(stringResource(R.string.tools_img2pdf_page_size)) {
                PageSizeCards(paperSizeOptions(landscape), paper, { paper = it })
                SegmentedChoice(
                    options = listOf(false to stringResource(R.string.cvt_portrait), true to stringResource(R.string.cvt_landscape)),
                    selected = landscape,
                    onSelect = { landscape = it }
                )
            }
            FactsCard {
                found.slides?.let { FactRow(stringResource(R.string.cvt_office_fact_slides), it.toString()) }
                found.sheets?.let { FactRow(stringResource(R.string.cvt_office_fact_sheets), it.toString()) }
                found.lines?.let { FactRow(stringResource(R.string.cvt_office_fact_lines), it.toString()) }
                if (found.kind != OfficeToHtml.Kind.TEXT && found.kind != OfficeToHtml.Kind.CSV) {
                    FactRow(stringResource(R.string.cvt_office_fact_pictures), found.pictures.toString())
                }
                FactRow(stringResource(R.string.cvt_office_fact_paper), stringResource(R.string.cvt_office_paper_value, paperName + " · " + stringResource(if (landscape) R.string.cvt_landscape else R.string.cvt_portrait)))
            }
            found.kind?.let { ToolHint(stringResource(officeKeptHint(it), paperName)) }
            if (found.hiddenSheets > 0) ImageToolNotice(pluralStringResource(R.plurals.cvt_office_hidden_sheets, found.hiddenSheets, found.hiddenSheets))
            if ((found.slides ?: 0) > OFFICE_MAX_SLIDES) ImageToolNotice(stringResource(R.string.office_note_slides_truncated, OFFICE_MAX_SLIDES.toString()))
        }
    }
}

/** The converter's own slide limit (OfficeToHtml's Pptx.MAX_SLIDES). */
private const val OFFICE_MAX_SLIDES = 500

private fun officeKindLabel(kind: OfficeToHtml.Kind): Int = when (kind) {
    OfficeToHtml.Kind.DOCX -> R.string.cvt_office_kind_docx
    OfficeToHtml.Kind.XLSX -> R.string.cvt_office_kind_xlsx
    OfficeToHtml.Kind.PPTX -> R.string.cvt_office_kind_pptx
    OfficeToHtml.Kind.TEXT -> R.string.cvt_office_kind_text
    OfficeToHtml.Kind.CSV -> R.string.cvt_office_kind_csv
    OfficeToHtml.Kind.HTML -> R.string.cvt_office_kind_html
}

private fun officeKeptHint(kind: OfficeToHtml.Kind): Int = when (kind) {
    OfficeToHtml.Kind.DOCX -> R.string.cvt_office_kept_docx
    OfficeToHtml.Kind.XLSX -> R.string.cvt_office_kept_xlsx
    OfficeToHtml.Kind.PPTX -> R.string.cvt_office_kept_pptx
    OfficeToHtml.Kind.TEXT, OfficeToHtml.Kind.CSV -> R.string.cvt_office_kept_text
    OfficeToHtml.Kind.HTML -> R.string.cvt_office_kept_html
}

// ---------------------------------------------------------------------------------------------------------------
// Extract images
// ---------------------------------------------------------------------------------------------------------------

/** T26: which extracted pictures count as "tiny" (logos, rules, bullets) for the Skip tiny pictures switch. Pure, for tests. */
internal object ExtractTiny {
    /** A picture whose short side is under this many pixels is skipped while the switch is on. */
    const val MIN_SIDE = 100

    /** Indices of the pictures of [sizes] (width to height) that are tiny; an unreadable size (0) counts as tiny. */
    fun indices(sizes: List<Pair<Int, Int>>): Set<Int> =
        sizes.indices.filter { minOf(sizes[it].first, sizes[it].second) < MIN_SIDE }.toSet()

    /** The pictures to save: all of them, or all but the tiny ones when [skip]. */
    fun chosen(sizes: List<Pair<Int, Int>>, skip: Boolean): Set<Int> = sizes.indices.toSet() - (if (skip) indices(sizes) else emptySet())

    /** How many pictures the inline strip shows. */
    const val STRIP_MAX = 8
}

/**
 * Extract images' page: how many pictures the PDF holds, in which formats and about how large, before saving them.
 * "Choose pictures" opens a picker to save only some; left alone, every picture is saved as before.
 */
@Composable
internal fun ExtractImagesPage(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    /** Called with the picker's folder and the chosen files; the folder is the caller's to clean up from then on. */
    onConfirmChosen: (previewDir: File, chosen: List<File>) -> Unit
) {
    val facts by rememberPdfFacts(uri)
    val surveyed by rememberPdfSurvey(uri) { PdfImageSurvey.of(it) }
    val result = surveyed
    val survey = (result as? Survey.Ready<PdfImageSurvey>)?.value
    var preview by remember(uri) { mutableStateOf<ExtractPreview?>(null) }
    var chosen by remember(uri) { mutableStateOf<Set<Int>>(emptySet()) }
    var pickerOpen by remember(uri) { mutableStateOf(false) }
    // T26: logos, rules and bullets are left out unless this is switched off.
    var skipTiny by rememberSaveable(uri) { mutableStateOf(true) }
    var handedOver by remember(uri) { mutableStateOf(false) }
    // Pictures saved only for the picker are removed again when the page closes without using them.
    DisposableEffect(uri) {
        onDispose {
            if (!handedOver) preview?.dir?.let { dir -> Thread { dir.deleteRecursively() }.start() }
        }
    }
    val picked = preview
    // The pictures' pixel sizes, read from the saved files (header only), once the preview exists.
    val sizes by produceState<List<Pair<Int, Int>>>(emptyList(), picked) {
        value = picked?.let { p ->
            withContext(Dispatchers.IO) {
                p.images.map { img ->
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    runCatching { BitmapFactory.decodeFile(img.file.absolutePath, o) }
                    o.outWidth.coerceAtLeast(0) to o.outHeight.coerceAtLeast(0)
                }
            }
        }.orEmpty()
    }
    val surveyPictures = survey?.pictures ?: 0
    // Save the pictures once the PDF is known to hold some, so the strip can show them (the picker reuses them).
    val loadContext = LocalContext.current
    LaunchedEffect(uri, surveyPictures, preview) {
        if (preview != null || surveyPictures == 0) return@LaunchedEffect
        val dir = File(loadContext.cacheDir, "ximg_preview/${UUID.randomUUID()}")
        try {
            val images = com.example.scanpro.imaging.PdfCleanupTools.extractImagesWithPages(loadContext, uri, dir)
            preview = ExtractPreview(dir, images)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            dir.deleteRecursively()
            throw cancelled
        } catch (_: Throwable) {
            dir.deleteRecursively()
        }
    }
    // The first time the sizes are known, and whenever the switch moves, the ticked pictures follow the rule.
    LaunchedEffect(sizes, skipTiny) {
        if (sizes.isNotEmpty()) chosen = ExtractTiny.chosen(sizes, skipTiny)
    }
    // Once the picker has run, its count (which also drops unreadable pictures) is the truth.
    val pictures = if (picked != null) chosen.size else surveyPictures
    val formats = survey?.let { s ->
        listOfNotNull(
            s.jpeg.takeIf { it > 0 }?.let { "$it JPG" },
            (s.pictures - s.jpeg).takeIf { it > 0 }?.let { "$it PNG" }
        ).joinToString(" · ")
    }

    ToolPage(
        title = stringResource(R.string.tools_card_extract_images),
        onClose = onDismiss,
        actionLabel = toolActionLabel("extract_images", pictures),
        onAction = {
            if (picked != null) {
                handedOver = true
                onConfirmChosen(picked.dir, picked.images.filterIndexed { index, _ -> index in chosen }.map { it.file })
            } else onConfirm()
        },
        actionEnabled = pictures > 0,
        actionSupportIsHint = result == null || (result is Survey.Ready && surveyPictures > 0),
        actionSupport = when (result) {
            null -> stringResource(R.string.cvt_ximg_looking)
            Survey.Locked -> stringResource(R.string.cvt_pdf_locked)
            Survey.Failed -> stringResource(R.string.cvt_pdf_unreadable)
            is Survey.Ready -> if (surveyPictures == 0) stringResource(R.string.tools_ximg_err_none)
                else if (pictures == 0) stringResource(R.string.cvt_ximg_none_ticked)
                else if (pictures > 1) stringResource(R.string.cvt_ximg_zip) else null
        },
        demoToolId = "extract_images"
    ) {
        PickedFileRow(uri)
        facts?.let { before ->
            val after = when {
                result == null -> null
                survey == null || surveyPictures == 0 || pictures == 0 -> PdfOutcome(pages = null, bytes = null)
                // A subset is sized in proportion: the pictures differ, so this stays an approximation.
                else -> PdfOutcome(pages = pictures, bytes = survey.storedBytes * pictures / surveyPictures, approximate = true, files = pictures, pagesLabel = formats.takeIf { picked == null })
            }
            PdfOutcomeRow(before, after)
        }
        // Keyed on what the PDF holds, not on what is ticked: with nothing ticked the picker must stay reachable.
        if (survey != null && surveyPictures > 0) {
            FactsCard {
                FactRow(stringResource(R.string.cvt_ximg_fact_pictures), surveyPictures.toString())
                FactRow(stringResource(R.string.cvt_ximg_fact_pages), survey.pagesWithPictures.toString())
                if (!formats.isNullOrEmpty()) FactRow(stringResource(R.string.cvt_ximg_fact_formats), formats)
            }
            if (picked != null && picked.images.isNotEmpty()) {
                ExtractThumbStrip(picked.images.map { it.file }, if (skipTiny) ExtractTiny.indices(sizes) else emptySet())
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = skipTiny, role = Role.Switch, onValueChange = { skipTiny = it }),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.r7_ximg_skip_tiny), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Switch(checked = skipTiny, onCheckedChange = null)
            }
            ChoosePicturesRow(
                summary = when {
                    picked == null -> stringResource(R.string.cvt_ximg_choose_unopened)
                    chosen.size == picked.images.size -> stringResource(R.string.cvt_ximg_all_selected, picked.images.size)
                    else -> stringResource(R.string.cvt_ximg_selected_of, chosen.size, picked.images.size)
                },
                onClick = { pickerOpen = true }
            )
            ToolHint(stringResource(R.string.cvt_ximg_hint))
            if (survey.tiny > 0) ToolHint(pluralStringResource(R.plurals.cvt_ximg_tiny, survey.tiny, survey.tiny))
            if (survey.maybeUnreadable > 0) ImageToolNotice(pluralStringResource(R.plurals.cvt_ximg_unreadable, survey.maybeUnreadable, survey.maybeUnreadable))
        }
    }
    if (pickerOpen) {
        ExtractImagesPicker(
            uri = uri,
            preview = preview,
            selected = chosen,
            onLoaded = { loaded -> preview = loaded },
            onSelectedChange = { chosen = it },
            onDismiss = { pickerOpen = false }
        )
    }
}

/** The first few extracted pictures as small fixed-size tiles; the tiny ones are dimmed while they are being skipped. */
@Composable
private fun ExtractThumbStrip(files: List<File>, skipped: Set<Int>) {
    val shown = files.take(ExtractTiny.STRIP_MAX)
    LazyRow(Modifier.fillMaxWidth().requiredHeight(72.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(shown) { index, file ->
            val bitmap by produceState<Bitmap?>(null, file) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, bounds)
                        val sample = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 192)
                        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                    }.getOrNull()
                }
            }
            Box(
                Modifier.requiredSize(72.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    .alpha(if (index in skipped) 0.35f else 1f)
            ) {
                bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.requiredSize(72.dp)) }
            }
        }
    }
}

/** The row under the facts that opens the picture picker, with what is selected now. */
@Composable
private fun ChoosePicturesRow(summary: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cvt_ximg_choose_title), style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Repair
// ---------------------------------------------------------------------------------------------------------------

/** What the damaged file looks like to the phone's viewer and to the forgiving parser. */
private class RepairCheck(val looksLikePdf: Boolean, val viewerPages: Int?, val parserPages: Int?, val locked: Boolean) {
    val expected: Int get() = maxOf(viewerPages ?: 0, parserPages ?: 0)
}

private fun checkForRepair(context: Context, uri: Uri): RepairCheck? {
    val temp = try {
        PdfToolsEngine.copyUriToTemp(context, uri, "repair_check_${UUID.randomUUID()}.pdf")
    } catch (_: Exception) {
        return null
    }
    try {
        val head = temp.inputStream().use { input -> ByteArray(1024).let { buffer -> String(buffer, 0, input.read(buffer).coerceAtLeast(0), Charsets.ISO_8859_1) } }
        val viewer = PdfRepairEngine.viewerPageCount(temp)
        var locked = false
        val parser = try {
            PdfToolsEngine.openPdf(temp).use { it.numberOfPages }
        } catch (_: InvalidPasswordException) {
            locked = true
            null
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
        return RepairCheck(head.contains("%PDF-"), viewer, parser, locked)
    } finally {
        temp.delete()
    }
}

/** Repair's page: what is wrong with the file and how many pages will come back, before repairing. */
@Composable
internal fun RepairPage(uri: Uri, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val context = LocalContext.current
    val facts by rememberPdfFacts(uri)
    val check by produceState<RepairCheck?>(null, uri) { value = withContext(Dispatchers.IO) { FileLimits.stoppable { checkForRepair(context, uri) } } }
    val found = check
    val nothing = found != null && !found.locked && found.expected == 0
    val viewer = found?.viewerPages
    val parser = found?.parserPages

    ToolPage(
        title = stringResource(R.string.tools_card_repair),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.cvt_repair_action),
        onAction = onConfirm,
        actionEnabled = found != null && !found.locked && !nothing,
        actionSupportIsHint = found == null,
        actionSupport = when {
            found == null -> stringResource(R.string.cvt_repair_checking)
            found.locked -> stringResource(R.string.tools_err_repair_protected)
            nothing -> stringResource(if (found.looksLikePdf) R.string.cvt_repair_nothing else R.string.cvt_repair_not_pdf)
            else -> null
        },
        demoToolId = "repair"
    ) {
        PickedFileRow(uri)
        val before = facts
        if (before != null && found != null && !found.locked && !nothing) {
            PdfOutcomeRow(before, PdfOutcome(pages = found.expected, bytes = null), sized = false)
        }
        if (found != null) {
            FactsCard {
                FactRow(
                    stringResource(R.string.cvt_repair_viewer),
                    if (viewer != null) pluralStringResource(R.plurals.cvt_repair_opens, viewer, viewer) else stringResource(R.string.cvt_repair_cannot_open)
                )
                FactRow(
                    stringResource(R.string.cvt_repair_structure),
                    when {
                        found.locked -> stringResource(R.string.cvt_repair_password)
                        parser != null && parser > 0 -> pluralStringResource(R.plurals.cvt_repair_reads, parser, parser)
                        else -> stringResource(R.string.cvt_repair_damaged)
                    }
                )
            }
            if (!found.locked && !nothing) {
                val plan = when {
                    parser != null && parser > 0 && (viewer == null || viewer == parser) -> pluralStringResource(R.plurals.cvt_repair_plan_clean, parser, parser)
                    parser != null && parser > 0 && viewer != null && viewer > parser -> stringResource(R.string.cvt_repair_plan_missing, parser, viewer)
                    viewer != null && viewer > 0 -> pluralStringResource(R.plurals.cvt_repair_plan_pictures, viewer, viewer)
                    else -> null
                }
                plan?.let { ToolHint(it) }
            }
        }
    }
}
