package com.example.scanpro.feature.tools.edit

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
import com.example.scanpro.feature.tools.rememberPdfFacts
import com.example.scanpro.feature.tools.PREF_HF_HEADER
import com.example.scanpro.feature.tools.PREF_HF_FOOTER
import com.example.scanpro.feature.tools.PREF_HF_ALIGN
import com.example.scanpro.feature.tools.PREF_HF_SKIP_FIRST
import com.example.scanpro.feature.tools.PREF_HF_SIZE
import com.example.scanpro.feature.tools.PREF_HF_ROOM
import com.example.scanpro.feature.tools.readToolBool
import com.example.scanpro.feature.tools.readToolFloat
import com.example.scanpro.feature.tools.saveToolBool
import com.example.scanpro.feature.tools.saveToolFloat
import com.example.scanpro.data.prefs.ToolUiPrefs
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.padding
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfHeaderFooterTools
import com.example.scanpro.imaging.PdfTextImage
import com.example.scanpro.imaging.RoomMode
import com.example.scanpro.imaging.RoomPlan
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlin.math.roundToInt

/** The text sizes offered, in points; the tool's default is the middle one. */
private val HF_SIZES = listOf(8f, 10f, 13f)

/** The mode's name on its chip. */
internal val RoomMode.labelRes: Int
    get() = when (this) {
        RoomMode.AUTO -> R.string.edit_hf_room_auto
        RoomMode.SHRINK -> R.string.edit_hf_room_shrink
        RoomMode.MARGIN -> R.string.edit_hf_room_margin
        RoomMode.OVERLAY -> R.string.edit_hf_room_overlay
    }

/**
 * "Space for header/footer": what to do when the page already has text where the line goes. Wraps on narrow screens.
 * [title] and [hint]: in the words of the tool it is on (Page numbers has its own).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeaderFooterRoomRow(
    selected: RoomMode,
    title: String = stringResource(R.string.edit_hf_room_section),
    hint: String = stringResource(R.string.edit_hf_room_hint),
    onSelect: (RoomMode) -> Unit
) {
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            RoomMode.entries.forEach { mode ->
                FilterChip(selected = selected == mode, onClick = { onSelect(mode) }, label = { Text(stringResource(mode.labelRes), maxLines = 1) })
            }
        }
        ToolHint(hint)
    }
}

/**
 * Draws [picture], of a page [widthPt] × [heightPt] points, over [page] as it will be once room was made ([plan]): the content
 * smaller, or the page taller. Gives the new paper, on which the new line is placed.
 */
internal fun DrawScope.drawWithRoom(page: Rect, picture: Bitmap, widthPt: Float, heightPt: Float, plan: RoomPlan): Rect {
    if (!plan.any || widthPt <= 0f || heightPt <= 0f) return page
    val s = if (plan.extends) page.height / (heightPt + plan.extendTopPt + plan.extendBottomPt) else page.width / widthPt * plan.scale
    val contentW = widthPt * s
    val contentH = heightPt * s
    val x = page.left + (page.width - contentW) / 2f
    val y = if (plan.extends) page.top + plan.extendTopPt * s else page.top + (page.height - contentH) / 2f
    drawRect(Color.White, page.topLeft, page.size)
    drawIntoCanvas { it.nativeCanvas.drawBitmap(picture, null, android.graphics.RectF(x, y, x + contentW, y + contentH), null) }
    // The paper keeps its size when the content shrinks; with a strip added it is as wide as the content.
    return if (plan.extends) Rect(x, page.top, x + contentW, page.bottom) else page
}

/** One header or footer line on the first page, as the tool will place it (display points, top-left origin). */
internal class PlacedLine(val text: String, val sizePt: Float, val xPt: Float, val baselinePt: Float, val widthPt: Float, val picture: Boolean)

/**
 * Where [raw] lands on a page [seenWidth] × [seenHeight] points as shown: the same substitution, font, shrink-to-fit
 * and placement the tool uses ([PdfHeaderFooterTools.edgeStamp] works in this same "as shown" space).
 */
internal fun placeLine(raw: String, top: Boolean, config: PdfHeaderFooterTools.HeaderFooterConfig, seenWidth: Float, seenHeight: Float, page: Int, total: Int, sizedForHeight: Float = seenHeight): PlacedLine? {
    if (raw.isBlank()) return null
    val text = PdfHeaderFooterTools.substitute(raw.trim(), page, total, PdfHeaderFooterTools.todayText(), "{name}")
    val font = PDType1Font.HELVETICA
    // Grown with the page as the tool does it (A03), from the same function.
    val (fontSize, margin) = PdfHeaderFooterTools.sizeAndMargin(config, seenWidth, sizedForHeight)
    val encodable = PdfTextImage.canEncode(font, text)
    fun widthAt(size: Float) = if (encodable) font.getStringWidth(text) / 1000f * size else PdfTextImage.widthPt(text, size, bold = false)
    val size = PdfHeaderFooterTools.fittedFontSize(fontSize, widthAt(fontSize), seenWidth - 2f * margin)
    val width = widthAt(size)
    val x = when (config.align) {
        PdfHeaderFooterTools.Align.LEFT -> margin
        PdfHeaderFooterTools.Align.CENTER -> (seenWidth - width) / 2f
        PdfHeaderFooterTools.Align.RIGHT -> seenWidth - margin - width
    }
    val baseline = if (top) margin + size else seenHeight - margin
    return PlacedLine(text, size, x, baseline, width, picture = !encodable)
}

/**
 * Header and footer (F173, page F212): the first page with the header and footer drawn at their real place and size
 * ({page} and {total} filled in, long text shrunk to fit as the tool does), quick patterns for page numbers, a text
 * size, and the button held back with the reason when there is nothing to add.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeaderFooterDialog(uri: Uri, onDismiss: () -> Unit, onConfirm: (PdfHeaderFooterTools.HeaderFooterConfig) -> Unit) {
    val context = LocalContext.current
    // The last run's options come back; closing without changing them just closes.
    val prefs = remember { ToolUiPrefs(context) }
    val startHeader = remember { prefs.getString(PREF_HF_HEADER, null).orEmpty() }
    val startFooter = remember { prefs.getString(PREF_HF_FOOTER, null).orEmpty() }
    val startAlign = remember {
        PdfHeaderFooterTools.Align.entries.firstOrNull { it.name == prefs.getString(PREF_HF_ALIGN, null) }?.name
            ?: PdfHeaderFooterTools.Align.CENTER.name
    }
    val startSkip = remember { readToolBool(context, PREF_HF_SKIP_FIRST, false) }
    val startSize = remember { readToolFloat(context, PREF_HF_SIZE, 10f).let { saved -> HF_SIZES.firstOrNull { it == saved } ?: 10f } }
    var header by rememberSaveable { mutableStateOf(startHeader) }
    var footer by rememberSaveable { mutableStateOf(startFooter) }
    var align by rememberSaveable { mutableStateOf(startAlign) }
    var skipFirst by rememberSaveable { mutableStateOf(startSkip) }
    var sizePt by rememberSaveable { mutableFloatStateOf(startSize) }
    val startRoom = remember { RoomMode.entries.firstOrNull { it.name == prefs.getString(PREF_HF_ROOM, null) } ?: RoomMode.AUTO }
    var room by rememberSaveable { mutableStateOf(startRoom) }
    // Back or Close after changing the text or style asks before throwing it away, as the other editors do.
    val changed = header != startHeader || footer != startFooter || align != startAlign || skipFirst != startSkip || sizePt != startSize || room != startRoom
    val config = PdfHeaderFooterTools.HeaderFooterConfig(
        headerText = header,
        footerText = footer,
        align = PdfHeaderFooterTools.Align.valueOf(align),
        fontSizePt = sizePt,
        skipFirstPage = skipFirst,
        roomMode = room
    )
    val facts by rememberPdfFacts(uri)
    val f = facts
    val pages = f?.pageCount
    val widthPt = f?.pageWidthPt?.toFloat() ?: 0f
    val heightPt = f?.pageHeightPt?.toFloat() ?: 0f
    // Whether existing text is in the way, and what making room does about it (the same plan the tool will use).
    // It reads the text of the whole PDF, so it is worked out again only for what can change it (not the words or the
    // alignment). The last answer stays until the next one is ready.
    val plan by produceState<RoomPlan?>(null, uri, header.isNotBlank(), footer.isNotBlank(), sizePt, skipFirst, room) {
        if (!config.hasAny || config.roomMode == RoomMode.OVERLAY) { value = RoomPlan(); return@produceState }
        delay(300)
        value = PdfHeaderFooterTools.planRoom(context, uri, config)
    }
    val roomPlan = plan ?: RoomPlan()
    val newHeight = heightPt + roomPlan.extendTopPt + roomPlan.extendBottomPt
    // Placed with Helvetica's widths, which waited for PDFBox's fonts to load on the first keystroke; until they have
    // loaded (see rememberWithStandardFonts) nothing is drawn.
    val lines = rememberWithStandardFonts<List<PlacedLine>>(listOf(config, widthPt, heightPt, pages, roomPlan), fallback = emptyList()) {
        if (widthPt <= 0f || heightPt <= 0f) emptyList()
        else listOfNotNull(
            placeLine(config.headerText, true, config, widthPt, newHeight, 1, pages ?: 1, sizedForHeight = heightPt),
            placeLine(config.footerText, false, config, widthPt, newHeight, 1, pages ?: 1, sizedForHeight = heightPt)
        )
    }
    val onlyPageSkipped = skipFirst && pages == 1
    val stamped = when {
        pages == null -> 0
        skipFirst -> (pages - 1).coerceAtLeast(0)
        else -> pages
    }
    val shrunk = lines.minOfOrNull { it.sizePt }?.takeIf { it < sizePt - 0.05f }

    ToolPage(
        title = stringResource(R.string.tools_card_header_footer),
        onClose = onDismiss,
        unsaved = changed,
        actionLabel = stringResource(R.string.tools_hf_action),
        onAction = {
            prefs.putString(PREF_HF_HEADER, config.headerText)
            prefs.putString(PREF_HF_FOOTER, config.footerText)
            prefs.putString(PREF_HF_ALIGN, config.align.name)
            prefs.putString(PREF_HF_ROOM, config.roomMode.name)
            saveToolBool(context, PREF_HF_SKIP_FIRST, config.skipFirstPage)
            saveToolFloat(context, PREF_HF_SIZE, config.fontSizePt)
            onConfirm(config)
        },
        actionEnabled = config.hasAny && !onlyPageSkipped && pages != null,
        actionSupport = when {
            f != null && pages == null -> stringResource(R.string.edit_err_cannot_read)
            !config.hasAny -> stringResource(R.string.edit_hf_err_empty)
            onlyPageSkipped -> stringResource(R.string.edit_hf_err_only_page_skipped)
            else -> null
        },
        actionSupportIsHint = (f == null || pages != null) && !config.hasAny,
        demoToolId = "header_footer",
        // Said once, in the folded "How it works", instead of a "What happens" section under the options.
        about = stringResource(R.string.tools_hf_body)
    ) {
        PickedFileRow(uri)
        val ink = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF; color = 0xFF404040.toInt() } }
        val marks: (DrawScope.(Rect, Int, Bitmap) -> Unit)? = if (lines.isEmpty() || widthPt <= 0f) null else fun DrawScope.(page: Rect, index: Int, pageBitmap: Bitmap) {
            // The first page can be left out; the lines go on every other page (T3: each page shows its own result).
            if (skipFirst && index == 0) return
            // The paper as it will be, on every page: the content smaller, or the page taller, before the lines go on.
            val paper = drawWithRoom(page, pageBitmap, widthPt, heightPt, roomPlan)
            val s = paper.width / widthPt
            drawIntoCanvas { canvas ->
                lines.forEach { line ->
                    ink.textScaleX = 1f
                    ink.textSize = line.sizePt * s
                    val measured = ink.measureText(line.text)
                    // Stretched to the width Helvetica gives it in the PDF, so the preview is as wide as the result.
                    if (measured > 0f && !line.picture) ink.textScaleX = (line.widthPt * s / measured).coerceIn(0.6f, 1.6f)
                    canvas.nativeCanvas.drawText(line.text, paper.left + line.xPt * s, paper.top + line.baselinePt * s, ink)
                }
            }
        }
        PdfResultPreview(f, resultOnPage = marks, uri = uri)
        if (skipFirst && config.hasAny && !onlyPageSkipped) ToolHint(stringResource(R.string.edit_hf_first_skipped))
        if (plan != null && roomPlan.shrinks) ImageToolNotice(stringResource(R.string.tools_room_shrunk, ((1f - roomPlan.scale) * 100f).roundToInt().coerceAtLeast(1)))
        else if (plan != null && roomPlan.extends) ImageToolNotice(stringResource(R.string.tools_room_extended, kotlin.math.ceil(roomPlan.extendPt).toInt()))
        if (shrunk != null) ImageToolNotice(stringResource(R.string.edit_hf_shrunk, shrunk.roundToInt().coerceAtLeast(1)))

        ToolTour("header_footer", ready = f != null)
        ToolSection(stringResource(R.string.edit_hf_section_text)) {
            OutlinedTextField(
                value = header,
                onValueChange = { header = it.replace('\n', ' ') },
                label = { Text(stringResource(R.string.tools_hf_header_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = footer,
                onValueChange = { footer = it.replace('\n', ' ') },
                label = { Text(stringResource(R.string.tools_hf_footer_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            ToolHint(stringResource(R.string.tools_hf_placeholders_hint) + " " + stringResource(R.string.edit_hf_placeholders_more))
            Text(stringResource(R.string.edit_hf_quick_footer), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(Modifier.coachTarget("footer-quick"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(stringResource(R.string.edit_hf_quick_page_of), "{page} / {total}", "{page}").forEach { pattern ->
                    FilterChip(selected = footer == pattern, onClick = { footer = pattern }, label = { Text(pattern, maxLines = 1) })
                }
            }
        }
        // Alignment, size and the first page are seldom changed, and the preview above shows them: folded away,
        // still applied while folded.
        MoreOptions(Modifier.coachTarget("footer-more"), summary = if (skipFirst) stringResource(R.string.tools_hf_skip_first) else null) {
            ToolSection(stringResource(R.string.edit_hf_section_look)) {
                SegmentedChoice(
                    options = listOf(
                        PdfHeaderFooterTools.Align.LEFT.name to stringResource(R.string.tools_hf_align_left),
                        PdfHeaderFooterTools.Align.CENTER.name to stringResource(R.string.tools_hf_align_centre),
                        PdfHeaderFooterTools.Align.RIGHT.name to stringResource(R.string.tools_hf_align_right)
                    ),
                    selected = align,
                    onSelect = { align = it }
                )
                SegmentedChoice(
                    options = listOf(
                        HF_SIZES[0] to stringResource(R.string.edit_hf_size_small),
                        HF_SIZES[1] to stringResource(R.string.edit_hf_size_medium),
                        HF_SIZES[2] to stringResource(R.string.edit_hf_size_large)
                    ),
                    selected = sizePt,
                    onSelect = { sizePt = it }
                )
                HeaderFooterRoomRow(room) { room = it }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = skipFirst, role = Role.Switch, onValueChange = { skipFirst = it })
                ) {
                    Text(stringResource(R.string.tools_hf_skip_first), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
                    Switch(checked = skipFirst, onCheckedChange = null)
                }
            }
        }

        if (f != null) {
            val perPage = if (lines.any { it.picture }) 3_500L else 150L
            PdfOutcomeRow(f, pages?.let { PdfOutcome(it, f.sizeBytes + perPage * stamped, approximate = true) })
        }
    }
}
