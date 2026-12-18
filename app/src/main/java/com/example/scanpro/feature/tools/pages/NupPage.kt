package com.example.scanpro.feature.tools.pages

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.example.scanpro.feature.tools.SegmentedChoice
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.feature.tools.ChoiceSurface
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.rememberPdfFacts
import com.example.scanpro.imaging.PdfNupTools
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

/** The "Custom" card; the other cards hold their own pages-per-sheet number. */
private const val NUP_CUSTOM = 0

/**
 * N-up (Pages per sheet): 2, 4, 6, 9 or a typed Custom count (1 to 16) as grid-icon cards, a preview of the first sheet
 * with every slot drawn (real thumbnails for the placed pages, an outlined empty cell for a slot the last sheet leaves
 * blank), and "Make sheets" first shows every sheet in the shared result preview before anything is saved.
 */
@Composable
internal fun NupDialog(uri: Uri, onDismiss: () -> Unit, onConfirm: (grid: PdfNupTools.NupGrid) -> Unit) {
    val facts by rememberPdfFacts(uri)
    var choice by rememberSaveable { mutableIntStateOf(2) }
    var customText by rememberSaveable { mutableStateOf("") }
    // Custom is a typed count (the automatic grid) or an exact grid, for example 3 across by 5 down.
    var byGrid by rememberSaveable { mutableStateOf(false) }
    var columnsText by rememberSaveable { mutableStateOf("") }
    var rowsText by rememberSaveable { mutableStateOf("") }
    var checking by rememberSaveable { mutableStateOf(false) }
    val loaded = facts
    val pages = loaded?.pageCount
    val custom = customText.toIntOrNull()?.takeIf { it in 1..PdfNupTools.CUSTOM_MAX_PER_SHEET }
    val typedGrid = PdfNupTools.NupGrid.ofOrNull(columnsText.toIntOrNull(), rowsText.toIntOrNull())
    val chosen: PdfNupTools.NupGrid? = when {
        choice != NUP_CUSTOM -> PdfNupTools.NupGrid.automatic(choice)
        byGrid -> typedGrid
        else -> custom?.let { PdfNupTools.NupGrid.automatic(it) }
    }
    val grid = chosen ?: PdfNupTools.NupGrid.automatic(2)
    val perSheet = grid.perSheet
    val sheets = pages?.let { PdfNupTools.sheetCount(it, perSheet) }
    val measurer = rememberTextMeasurer()
    val backdrop = MaterialTheme.colorScheme.background
    val placeholder = MaterialTheme.colorScheme.surfaceContainerHighest
    val placeholderInk = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val emptyOutline = MaterialTheme.colorScheme.outline

    // The geometry the engine uses, from the first page as seen.
    val widthPt = (loaded?.pageWidthPt ?: 0).takeIf { it > 0 }?.toFloat() ?: 595f
    val heightPt = (loaded?.pageHeightPt ?: 0).takeIf { it > 0 }?.toFloat() ?: 842f
    val (sheetW, sheetH) = PdfNupTools.sheetSize(grid, widthPt, heightPt)
    val cells = PdfNupTools.cells(grid, sheetW, sheetH)
    val scalePercent = (PdfNupTools.fitScale(cells.first(), widthPt, heightPt) * 100).roundToInt()
    val image = remember(loaded?.firstPage) { loaded?.firstPage?.asImageBitmap() }

    // Pictures of every page placed on the first sheet (page 1 comes with the facts).
    val session by rememberPdfPreviewSession(uri)
    val thumbs by produceState(emptyMap<Int, androidx.compose.ui.graphics.ImageBitmap>(), session, perSheet, pages) {
        val open = session ?: return@produceState
        val placed = min(perSheet, pages ?: 0)
        value = withContext(Dispatchers.IO) {
            (1 until placed).mapNotNull { index -> open.render(index, NUP_THUMB_WIDTH)?.let { index to it.asImageBitmap() } }.toMap()
        }
    }

    val problem = when {
        loaded == null -> stringResource(R.string.pages_reading_pdf)
        pages != null && pages < 2 -> stringResource(R.string.tools_nup_err_one_page)
        chosen == null && byGrid -> stringResource(R.string.pages_nup_grid_error, PdfNupTools.MAX_SIDE, PdfNupTools.CUSTOM_MAX_PER_SHEET)
        chosen == null -> stringResource(R.string.pages_nup_custom_error, PdfNupTools.CUSTOM_MAX_PER_SHEET)
        else -> null
    }

    ToolPage(
        title = stringResource(R.string.tools_card_nup),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_nup_action),
        actionIcon = Icons.Default.GridView,
        onAction = { checking = true },
        actionEnabled = problem == null,
        actionSupport = problem,
        demoToolId = "nup",
        about = stringResource(R.string.tools_nup_body)
    ) {
        PdfResultPreview(
            facts = loaded,
            result = { _, _ ->
                // The first sheet in place of the page: the canvas cleared, the sheet fitted in, every placed page in
                // its cell (a picture, or its number until it has loaded) and an outlined empty cell for each slot
                // beyond the last page.
                drawRect(backdrop, Offset.Zero, size)
                val fit = minOf(size.width * 0.94f / sheetW, size.height * 0.94f / sheetH)
                val sheet = Rect(Offset((size.width - sheetW * fit) / 2f, (size.height - sheetH * fit) / 2f), Size(sheetW * fit, sheetH * fit))
                drawRect(Color.Black.copy(alpha = 0.12f), sheet.topLeft + Offset(0f, 6f), sheet.size)
                drawRect(Color.White, sheet.topLeft, sheet.size)
                val placed = pages ?: perSheet
                cells.forEachIndexed { slot, cell ->
                    // Cell in sheet points, y up: to canvas pixels, y down.
                    val cellRect = Rect(
                        Offset(sheet.left + cell.x * fit, sheet.bottom - (cell.y + cell.height) * fit),
                        Size(cell.width * fit, cell.height * fit)
                    )
                    if (slot >= placed) {
                        drawRoundRect(
                            emptyOutline, cellRect.topLeft, cellRect.size, CornerRadius(2f),
                            style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                        )
                        return@forEachIndexed
                    }
                    val s = PdfNupTools.fitScale(cell, widthPt, heightPt) * fit
                    val pageRect = Rect(
                        Offset(cellRect.center.x - widthPt * s / 2f, cellRect.center.y - heightPt * s / 2f),
                        Size(widthPt * s, heightPt * s)
                    )
                    val picture = if (slot == 0) image else thumbs[slot]
                    if (picture != null) {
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
            NupCards(choice, onSelect = { choice = it })
            if (choice == NUP_CUSTOM) {
                SegmentedChoice(
                    options = listOf(false to stringResource(R.string.pages_nup_by_count), true to stringResource(R.string.pages_nup_by_grid)),
                    selected = byGrid,
                    onSelect = { byGrid = it }
                )
                if (byGrid) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = columnsText,
                            onValueChange = { columnsText = it.filter(Char::isDigit).take(1) },
                            label = { Text(stringResource(R.string.pages_nup_columns), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            isError = chosen == null && columnsText.isNotEmpty() && rowsText.isNotEmpty(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag("nup_columns")
                        )
                        OutlinedTextField(
                            value = rowsText,
                            onValueChange = { rowsText = it.filter(Char::isDigit).take(1) },
                            label = { Text(stringResource(R.string.pages_nup_rows), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            isError = chosen == null && columnsText.isNotEmpty() && rowsText.isNotEmpty(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag("nup_rows")
                        )
                    }
                    Text(
                        if (typedGrid != null) stringResource(R.string.pages_nup_grid_summary, typedGrid.columns!!, typedGrid.rows!!, typedGrid.perSheet)
                        else stringResource(R.string.pages_nup_grid_error, PdfNupTools.MAX_SIDE, PdfNupTools.CUSTOM_MAX_PER_SHEET),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (typedGrid != null || columnsText.isEmpty() || rowsText.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                } else {
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it.filter(Char::isDigit).take(2) },
                        label = { Text(stringResource(R.string.pages_nup_custom_label, PdfNupTools.CUSTOM_MAX_PER_SHEET)) },
                        singleLine = true,
                        isError = chosen == null,
                        supportingText = {
                            if (custom != null) {
                                val (columns, rows) = PdfNupTools.resolve(grid, sheetW, sheetH)
                                Text(stringResource(R.string.pages_nup_custom_grid, columns, rows))
                            } else {
                                Text(stringResource(R.string.pages_nup_custom_error, PdfNupTools.CUSTOM_MAX_PER_SHEET))
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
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
    if (checking && chosen != null) {
        NupResultPreview(uri, chosen, confirmLabel = stringResource(R.string.tools_nup_action), onConfirm = { checking = false; onConfirm(chosen) }, onBack = { checking = false })
    }
}

private const val NUP_THUMB_WIDTH = 240

/** 2, 4, 6, 9 and Custom as cards that each draw their grid. Five in a row at normal text size, three when it is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NupCards(selected: Int, onSelect: (Int) -> Unit) {
    val perRow = if (LocalDensity.current.fontScale > 1.15f) 3 else 5
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = perRow
    ) {
        (PdfNupTools.PER_SHEET_CHOICES + NUP_CUSTOM).forEach { option ->
            val isSelected = option == selected
            val description = if (option == NUP_CUSTOM) stringResource(R.string.pages_nup_custom) else pluralStringResource(R.plurals.pages_nup_option, option, option)
            ChoiceSurface(isSelected, true, { onSelect(option) }, Modifier.weight(1f).fillMaxHeight(), description) {
                Column(
                    Modifier.padding(horizontal = 4.dp, vertical = 8.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (option == NUP_CUSTOM) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.requiredHeight(28.dp))
                    } else {
                        NupGridIcon(option, MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (option == NUP_CUSTOM) stringResource(R.string.pages_nup_custom) else "$option",
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

/** A small page with its cells drawn as [perSheet] outlined squares, the way the engine lays them out on a portrait page. */
@Composable
private fun NupGridIcon(perSheet: Int, ink: Color) {
    val (sheetW, sheetH) = PdfNupTools.sheetSize(perSheet, 595f, 842f)
    val (columns, rows) = PdfNupTools.grid(perSheet, sheetW, sheetH)
    Canvas(Modifier.requiredHeight(28.dp).aspectRatio(sheetW / sheetH)) {
        drawRoundRect(ink, Offset.Zero, size, CornerRadius(3f), style = Stroke(2f))
        val pad = 4f
        val gap = 3f
        val cw = (size.width - 2 * pad - (columns - 1) * gap) / columns
        val ch = (size.height - 2 * pad - (rows - 1) * gap) / rows
        for (r in 0 until rows) for (c in 0 until columns) {
            drawRect(ink.copy(alpha = 0.55f), Offset(pad + c * (cw + gap), pad + r * (ch + gap)), Size(cw, ch))
        }
    }
}

private class NupPreview(val file: File, val session: PdfPreviewSession, val pageCount: Int)

/**
 * The sheets as they would be saved, laid out into a temporary file in the app cache (the same engine and count as the
 * saved result) and shown large in the shared [ResultPreviewScreen]. The file is deleted when the preview closes.
 */
@Composable
private fun NupResultPreview(uri: Uri, grid: PdfNupTools.NupGrid, confirmLabel: String, onConfirm: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    var built by remember { mutableStateOf<NupPreview?>(null) }
    val state by produceState<NupPreview?>(null, uri, grid) {
        value = try {
            val out = File(context.cacheDir, "nup_preview_${UUID.randomUUID()}.pdf")
            val result = PdfNupTools.nup(context, uri, grid, out)
            val session = try { PdfPreviewSession.open(context, Uri.fromFile(out)) } catch (error: Throwable) { out.delete(); throw error }
            NupPreview(out, session, result.pageCount).also { built = it }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
            null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val done = built
            built = null
            Thread { done?.session?.close(); done?.file?.delete() }.start()
        }
    }
    val ready = state
    when {
        failed -> AlertDialog(
            onDismissRequest = onBack,
            text = { Text(stringResource(R.string.tools_nup_err_failed), color = MaterialTheme.colorScheme.error) },
            confirmButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.orgp_back_to_edit)) } }
        )
        ready == null -> AlertDialog(
            onDismissRequest = onBack,
            text = { FileLoadingState(stringResource(R.string.tools_nup_progress), Modifier.fillMaxWidth()) },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.common_cancel)) } }
        )
        else -> {
            val render: suspend (Int, Int) -> Bitmap? = { index, width -> withContext(Dispatchers.IO) { ready.session.render(index, width) } }
            ResultPreviewScreen(
                title = stringResource(R.string.tools_card_nup),
                pageCount = ready.pageCount,
                render = render,
                confirmLabel = confirmLabel,
                onConfirm = onConfirm,
                onBack = onBack
            )
        }
    }
}
