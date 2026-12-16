package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.BlankPagesFound
import com.example.scanpro.feature.tools.ChoiceCard
import com.example.scanpro.feature.tools.ChoiceGroup
import com.example.scanpro.feature.tools.MoreOptions
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.fontOf
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.loadPdfFacts
import com.example.scanpro.feature.tools.rememberPdfFacts
import com.example.scanpro.core.ui.launchOrExplain
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.Slider
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import com.example.scanpro.core.designsystem.InkColourRow
import com.example.scanpro.imaging.PageNumberFont
import com.example.scanpro.imaging.editorFamily
import com.example.scanpro.imaging.DEFAULT_PAGE_NUMBER_COLOUR
import com.example.scanpro.imaging.PdfToolsEngine
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.feature.tools.PREF_SPLIT_MODE
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.saveToolChoice
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.InsertPagesEngine
import com.example.scanpro.imaging.PageInsertion
import com.example.scanpro.imaging.PageNumberFormat
import com.example.scanpro.imaging.PageNumberGeometry
import com.example.scanpro.imaging.PageNumberPosition
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.PageRanges
import com.example.scanpro.imaging.PdfNupTools
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.imaging.SplitMode
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList

/*
 * The page tools' option pages (F210): Split, Page numbers, N-up, Remove blank pages and Insert pages. Each shows the
 * picked PDF, works out before it runs exactly what will come out (files, pages, sheets, and a size where one can be
 * honestly guessed), and refuses input that makes no sense with the reason above the button. Page numbers and N-up
 * draw their result on the real first page.
 */

@Composable
internal fun NupDialog(uri: Uri, onDismiss: () -> Unit, onConfirm: (perSheet: Int) -> Unit) {
    val facts by rememberPdfFacts(uri)
    var perSheet by rememberSaveable { mutableIntStateOf(2) }
    val loaded = facts
    val pages = loaded?.pageCount
    val sheets = pages?.let { PdfNupTools.sheetCount(it, perSheet) }
    val measurer = rememberTextMeasurer()
    val backdrop = MaterialTheme.colorScheme.background
    val placeholder = MaterialTheme.colorScheme.surfaceContainerHighest
    val placeholderInk = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary

    // The geometry the engine uses, from the first page as seen.
    val widthPt = (loaded?.pageWidthPt ?: 0).takeIf { it > 0 }?.toFloat() ?: 595f
    val heightPt = (loaded?.pageHeightPt ?: 0).takeIf { it > 0 }?.toFloat() ?: 842f
    val (sheetW, sheetH) = PdfNupTools.sheetSize(perSheet, widthPt, heightPt)
    val cells = PdfNupTools.cells(perSheet, sheetW, sheetH)
    val scalePercent = (PdfNupTools.fitScale(cells.first(), widthPt, heightPt) * 100).roundToInt()
    val image = remember(loaded?.firstPage) { loaded?.firstPage?.asImageBitmap() }

    val problem = when {
        loaded == null -> stringResource(R.string.pages_reading_pdf)
        pages != null && pages < 2 -> stringResource(R.string.tools_nup_err_one_page)
        else -> null
    }

    ToolPage(
        title = stringResource(R.string.tools_card_nup),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_nup_action),
        actionIcon = Icons.Default.GridView,
        onAction = { onConfirm(perSheet) },
        actionEnabled = problem == null,
        actionSupport = problem,
        demoToolId = "nup",
        about = stringResource(R.string.tools_nup_body)
    ) {
        PdfResultPreview(
            facts = loaded,
            result = { _ ->
                // The first sheet in place of the page: the canvas cleared, the sheet fitted in, page 1 in its cell
                // and numbered stand-ins for the rest.
                drawRect(backdrop, Offset.Zero, size)
                val fit = minOf(size.width * 0.94f / sheetW, size.height * 0.94f / sheetH)
                val sheet = Rect(Offset((size.width - sheetW * fit) / 2f, (size.height - sheetH * fit) / 2f), Size(sheetW * fit, sheetH * fit))
                drawRect(Color.Black.copy(alpha = 0.12f), sheet.topLeft + Offset(0f, 6f), sheet.size)
                drawRect(Color.White, sheet.topLeft, sheet.size)
                val onSheet = pages ?: perSheet
                cells.forEachIndexed { slot, cell ->
                    // Cell in sheet points, y up: to canvas pixels, y down.
                    val cellRect = Rect(
                        Offset(sheet.left + cell.x * fit, sheet.bottom - (cell.y + cell.height) * fit),
                        Size(cell.width * fit, cell.height * fit)
                    )
                    val s = PdfNupTools.fitScale(cell, widthPt, heightPt) * fit
                    val pageRect = Rect(
                        Offset(cellRect.center.x - widthPt * s / 2f, cellRect.center.y - heightPt * s / 2f),
                        Size(widthPt * s, heightPt * s)
                    )
                    if (slot >= onSheet) return@forEachIndexed
                    val picture = image
                    if (slot == 0 && picture != null) {
                        drawImage(
                            picture,
                            dstOffset = IntOffset(pageRect.left.roundToInt(), pageRect.top.roundToInt()),
                            dstSize = IntSize(pageRect.width.roundToInt().coerceAtLeast(1), pageRect.height.roundToInt().coerceAtLeast(1))
                        )
                    } else {
                        drawRect(placeholder, pageRect.topLeft, pageRect.size)
                        val label = measurer.measure("${slot + 1}", TextStyle(color = placeholderInk, fontSize = (pageRect.height * 0.22f).toSp(), fontWeight = FontWeight.SemiBold))
                        drawText(label, topLeft = Offset(pageRect.center.x - label.size.width / 2f, pageRect.center.y - label.size.height / 2f))
                    }
                    drawRect(accent.copy(alpha = 0.55f), pageRect.topLeft, pageRect.size, style = Stroke(1.2f))
                }
            }
        )

        ToolSection(stringResource(R.string.pages_nup_per_sheet_title)) {
            SegmentedChoice(
                options = PdfNupTools.PER_SHEET_CHOICES.map { it to "$it" },
                selected = perSheet,
                onSelect = { perSheet = it }
            )
            ToolHint(stringResource(R.string.pages_nup_scale, scalePercent))
            if (scalePercent < 35) ImageToolNotice(stringResource(R.string.pages_nup_small_print))
            if (pages != null && pages >= 2) {
                val last = pages % perSheet
                if (last != 0) ToolHint(pluralStringResource(R.plurals.pages_nup_last_sheet, last, last))
            }
        }
        if (loaded != null) {
            PdfOutcomeRow(
                loaded,
                if (sheets == null || problem != null) null
                else PdfOutcome(pages = sheets, bytes = loaded.sizeBytes.takeIf { it > 0 }?.let { it + sheets * 400L }, pagesLabel = pluralStringResource(R.plurals.pages_nup_sheets, sheets, sheets))
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Remove blank pages
// ---------------------------------------------------------------------------------------------------------------

/**
 * What the blank-page check found, page by page with a picture of each, all ticked to go. Untick any to keep it:
 * nothing is removed that the person has not seen (F210; the old pop-up only listed the page numbers).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BlankPagesDialog(found: BlankPagesFound, onDismiss: () -> Unit, onRemove: (List<Int>) -> Unit) {
    val context = LocalContext.current
    val facts by rememberPdfFacts(found.uri)
    val ticked = rememberSaveable(
        found,
        saver = listSaver<SnapshotStateList<Int>, Int>(
            save = { it.toList() },
            restore = { mutableStateListOf(*it.toTypedArray()) }
        )
    ) { mutableStateListOf(*found.blankPages.toTypedArray()) }
    val session by rememberPdfPreviewSession(found.uri)
    val count = found.blankPages.size
    val removing = found.blankPages.filter { it in ticked }
    val everyPage = count >= found.pageCount
    val problem = when {
        count == 0 -> null
        everyPage -> stringResource(R.string.tools_blank_all_blank)
        removing.isEmpty() -> stringResource(R.string.pages_blank_none_ticked)
        else -> null
    }

    ToolPage(
        title = stringResource(if (count == 0) R.string.tools_blank_none_title else R.string.tools_blank_found_title),
        onClose = onDismiss,
        actionLabel = if (count == 0 || everyPage) stringResource(R.string.common_close)
            else pluralStringResource(R.plurals.tools_blank_remove_action, removing.size.coerceAtLeast(1), removing.size),
        actionIcon = if (count == 0 || everyPage) null else Icons.Default.DeleteSweep,
        onAction = { if (count == 0 || everyPage) onDismiss() else onRemove(removing) },
        actionEnabled = count == 0 || everyPage || removing.isNotEmpty(),
        actionSupport = problem,
        demoToolId = "blank_pages"
    ) {
        PickedFileRow(found.uri)
        when {
            count == 0 -> ImageToolNotice(stringResource(R.string.tools_blank_none_body))
            everyPage -> ImageToolNotice(stringResource(R.string.tools_blank_all_blank))
            else -> ToolSection(pluralStringResource(R.plurals.pages_blank_found_count, count, count, found.pageCount)) {
                ToolHint(stringResource(R.string.pages_blank_review))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    found.blankPages.forEach { index ->
                        BlankPageTile(
                            index = index,
                            session = session,
                            checked = index in ticked,
                            onToggle = { if (index in ticked) ticked.remove(index) else ticked.add(index) }
                        )
                    }
                }
                ToolHint(stringResource(R.string.pages_blank_copy_note))
            }
        }
        val loaded = facts
        if (loaded != null) {
            val kept = found.pageCount - removing.size
            PdfOutcomeRow(
                // The check already counted the pages, so "Now" never shows "—" when the facts could not count them.
                if (loaded.pageCount != null) loaded
                else PdfFacts(found.pageCount, loaded.sizeBytes, loaded.firstPage, loaded.pageWidthPt, loaded.pageHeightPt),
                if (count == 0 || everyPage) PdfOutcome(pages = found.pageCount, bytes = loaded.sizeBytes.takeIf { it > 0 })
                else PdfOutcome(pages = kept, bytes = shareOf(loaded.sizeBytes, kept, found.pageCount))
            )
        }
    }
}

@Composable
private fun BlankPageTile(index: Int, session: PdfPreviewSession?, checked: Boolean, onToggle: () -> Unit) {
    val thumbnail by produceState<Bitmap?>(null, session, index) {
        val preview = session ?: return@produceState
        value = withContext(BackgroundWork.thumbnails) { preview.render(index, 240) }
    }
    val name = stringResource(R.string.tools_page_number, index + 1)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (checked) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(96.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics(mergeDescendants = true) { contentDescription = name }
    ) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bitmap = thumbnail
                if (bitmap != null) {
                    Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (checked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (checked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Insert pages
// ---------------------------------------------------------------------------------------------------------------

