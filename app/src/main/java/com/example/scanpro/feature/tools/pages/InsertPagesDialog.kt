package com.example.scanpro.feature.tools.pages

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.feature.tools.ChoiceCard
import com.example.scanpro.feature.tools.ChoiceGroup
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.loadPdfFacts
import com.example.scanpro.feature.tools.rememberPdfFacts
import com.example.scanpro.core.ui.launchOrExplain
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.imaging.InsertPagesEngine
import com.example.scanpro.imaging.PageInsertion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val POSITION_START = 0
private const val POSITION_AFTER = 1
private const val POSITION_END = 2

/**
 * Organise's "insert pages from another PDF", as a full page (F210): which PDF, which of its pages, and where among
 * the [keptPages] pages being organised; the second PDF's pages are counted as soon as it is picked, so the range and
 * the total are checked before anything runs, and a strip shows where the new pages land.
 */
@Composable
internal fun InsertPagesDialog(
    baseUri: Uri?,
    keptPages: Int,
    nameOf: (Uri) -> String,
    onDismiss: () -> Unit,
    onConfirm: (PageInsertion) -> Unit
) {
    val context = LocalContext.current
    var picked by rememberSaveable { mutableStateOf<Uri?>(null) }
    var allPages by rememberSaveable { mutableStateOf(true) }
    var rangeText by rememberSaveable { mutableStateOf("") }
    var position by rememberSaveable { mutableIntStateOf(POSITION_END) }
    var afterText by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) picked = uri
    }
    val source = picked
    val baseFacts = baseUri?.let { rememberPdfFacts(it).value }
    val sourceFacts by produceState<PdfFacts?>(null, source) {
        value = null
        if (source != null) value = withContext(Dispatchers.IO) { runCatching { loadPdfFacts(context, source) }.getOrNull() }
    }
    val sourcePages = sourceFacts?.pageCount
    val after = afterText.trim().toIntOrNull()
    val afterPosition = when (position) {
        POSITION_START -> 0
        POSITION_AFTER -> after ?: -1
        else -> keptPages
    }
    // The pages to take, checked the way the engine checks them (ranges, a page named twice, the page limit).
    val chosen: Result<List<Int>>? = remember(allPages, rangeText, sourcePages, keptPages) {
        if (sourcePages == null) null
        else runCatching {
            InsertPagesEngine.pagesToInsert(if (allPages) null else rangeText.trim(), sourcePages).also {
                InsertPagesEngine.requireWithinLimit(keptPages, it.size)
            }
        }
    }
    val inserting = chosen?.getOrNull()?.size

    val problem = when {
        source == null -> stringResource(R.string.pages_insert_pick_first)
        sourceFacts == null -> stringResource(R.string.pages_reading_pdf)
        !allPages && rangeText.isBlank() -> stringResource(R.string.tools_insert_range_label)
        chosen?.exceptionOrNull() != null -> chosen?.exceptionOrNull()?.message ?: stringResource(R.string.tools_insert_range_label)
        position == POSITION_AFTER && (after == null || after !in 1..keptPages) -> stringResource(R.string.tools_insert_after_label, keptPages)
        else -> null
    }

    // Something is still to be chosen or typed, or the PDF is being read; anything else is a value that cannot be used.
    val waiting = when {
        source == null || sourceFacts == null -> true
        !allPages && rangeText.isBlank() -> true
        chosen?.isFailure == true -> false
        else -> afterText.isBlank()
    }

    ToolPage(
        title = stringResource(R.string.tools_insert_title),
        onClose = onDismiss,
        unsaved = picked != null,
        actionLabel = stringResource(R.string.tools_insert_action),
        actionIcon = Icons.Default.PostAdd,
        onAction = { if (source != null && problem == null) onConfirm(PageInsertion(source, if (allPages) null else rangeText.trim(), afterPosition)) },
        actionEnabled = problem == null,
        actionSupport = problem,
        actionSupportIsHint = waiting,
        demoToolId = "insert_pages",
        // What Insert does is said once, in the folded "How it works", rather than as a paragraph above the choices.
        about = stringResource(R.string.tools_insert_body)
    ) {
        ToolSection(stringResource(R.string.tools_insert_choose_pdf)) {
            if (source != null) PickedFileRow(source)
            OutlinedButton(onClick = { picker.launchOrExplain(context, arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (source == null) stringResource(R.string.tools_insert_choose_pdf) else stringResource(R.string.pages_insert_change_pdf),
                    maxLines = 1
                )
            }
            if (source != null && sourceFacts != null && sourcePages == null) ImageToolNotice(stringResource(R.string.pages_count_unknown))
        }

        ToolSection(stringResource(R.string.tools_insert_which_pages)) {
            ChoiceGroup {
                ChoiceCard(
                    selected = allPages,
                    title = stringResource(R.string.tools_insert_all_pages),
                    subtitle = sourcePages?.let { pluralStringResource(R.plurals.pdf_outcome_pages, it, it) },
                    onClick = { allPages = true }
                )
                ChoiceCard(selected = !allPages, title = stringResource(R.string.tools_insert_page_range), onClick = { allPages = false })
            }
            if (!allPages) {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text(stringResource(R.string.tools_insert_range_label)) },
                    singleLine = true,
                    isError = chosen?.isFailure == true && rangeText.isNotBlank(),
                    supportingText = chosen?.exceptionOrNull()?.message?.takeIf { rangeText.isNotBlank() }?.let { message -> { Text(message) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        ToolSection(stringResource(R.string.tools_insert_where)) {
            ChoiceGroup {
                ChoiceCard(selected = position == POSITION_START, title = stringResource(R.string.tools_insert_at_start), onClick = { position = POSITION_START })
                ChoiceCard(selected = position == POSITION_AFTER, title = stringResource(R.string.tools_insert_after_page), onClick = { position = POSITION_AFTER })
                ChoiceCard(selected = position == POSITION_END, title = stringResource(R.string.tools_insert_at_end), onClick = { position = POSITION_END })
            }
            if (position == POSITION_AFTER) {
                OutlinedTextField(
                    value = afterText,
                    onValueChange = { typed -> if (typed.length <= 4) afterText = typed.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.tools_insert_after_label, keptPages)) },
                    singleLine = true,
                    isError = afterText.isNotEmpty() && (after == null || after !in 1..keptPages),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (inserting != null && afterPosition in 0..keptPages) {
                InsertRibbon(keptPages, inserting, afterPosition)
            }
        }

        val base = baseFacts
        if (base != null) {
            val before = PdfFacts(keptPages, base.sizeBytes, base.firstPage, base.pageWidthPt, base.pageHeightPt)
            val extra = sourceFacts
            val outcome = if (inserting == null || problem != null) null else {
                val baseShare = shareOf(base.sizeBytes, keptPages, base.pageCount ?: keptPages) ?: 0L
                val extraShare = extra?.let { shareOf(it.sizeBytes, inserting, it.pageCount ?: inserting) } ?: 0L
                PdfOutcome(pages = keptPages + inserting, bytes = (baseShare + extraShare).takeIf { it > 0 })
            }
            PdfOutcomeRow(before, outcome)
        }
    }
}

private val RIBBON_BAR = 27.dp
internal const val INSERT_RIBBON_TAG = "insert-ribbon"

/**
 * Where the join's page number starts, centred on [x] in a strip [width] wide, or null when it would come within [gap]
 * of the first or the last number: near an end they were drawn over each other (F946).
 */
internal fun joinLabelLeft(x: Float, own: Int, first: Int, last: Int, width: Float, gap: Float): Float? =
    (x - own / 2f).takeIf { it >= first + gap && it + own <= width - last - gap }

/**
 * Where the new pages land: the organised pages as grey blocks, the inserted ones in the accent colour, in order, with
 * the page numbers at the joins.
 */
@Composable
internal fun InsertRibbon(kept: Int, inserted: Int, after: Int) {
    val baseColour = MaterialTheme.colorScheme.surfaceContainerHighest
    val newColour = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val measurer = rememberTextMeasurer()
    val labelColour = MaterialTheme.colorScheme.onSurfaceVariant
    val description = if (after == 0) pluralStringResource(R.plurals.pages_insert_summary_start, inserted, inserted, kept + inserted)
        else pluralStringResource(R.plurals.pages_insert_summary, inserted, inserted, after, kept + inserted)
    // Measured first: the strip is as high as its bar and the numbers under it, whatever the font size (F946).
    val density = LocalDensity.current
    val style = TextStyle(color = labelColour, fontSize = 11.sp)
    val first = measurer.measure("1", style)
    val join = if (after in 1 until kept) measurer.measure("$after", style) else null
    val last = measurer.measure("${kept + inserted}", style)
    val labelHeight = with(density) { maxOf(first.size.height, last.size.height).toDp() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(RIBBON_BAR + 2.dp + labelHeight)
                .testTag(INSERT_RIBBON_TAG)
                .semantics { contentDescription = description }
        ) {
            val total = (kept + inserted).coerceAtLeast(1)
            val gap = 2.dp.toPx()
            val w = size.width
            val h = RIBBON_BAR.toPx()
            fun block(from: Int, to: Int, colour: Color) {
                if (to <= from) return
                val left = w * from / total
                val right = w * to / total
                drawRoundRect(colour, Offset(left + gap / 2f, 0f), Size((right - left - gap).coerceAtLeast(1f), h), CornerRadius(4.dp.toPx()))
            }
            block(0, after, baseColour)
            block(after, after + inserted, newColour)
            block(after + inserted, total, baseColour)
            drawRoundRect(outline, Offset.Zero, Size(w, h), CornerRadius(4.dp.toPx()), style = Stroke(1f))
            fun label(layout: TextLayoutResult, left: Float) = drawText(layout, topLeft = Offset(left, h + 2.dp.toPx()))
            label(first, 0f)
            label(last, (w - last.size.width).coerceAtLeast(0f))
            join?.let { number -> joinLabelLeft(w * after / total, number.size.width, first.size.width, last.size.width, w, 4.dp.toPx())?.let { label(number, it) } }
        }
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
