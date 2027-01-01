package com.example.scanpro.feature.tools.pages

import com.example.scanpro.core.ui.rememberChangedFromStart
import androidx.compose.foundation.layout.heightIn
import com.example.scanpro.core.designsystem.isLargeText
import com.example.scanpro.feature.tools.ChoiceCard
import com.example.scanpro.feature.tools.ChoiceGroup
import com.example.scanpro.feature.tools.MoreOptions
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.HeaderFooterRoomRow
import com.example.scanpro.feature.tools.edit.drawWithRoom
import com.example.scanpro.feature.tools.edit.fontOf
import com.example.scanpro.feature.tools.edit.labelRes
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.rememberPdfFacts
import com.example.scanpro.feature.tools.PREF_PN_POSITION
import com.example.scanpro.feature.tools.PREF_PN_FORMAT
import com.example.scanpro.feature.tools.PREF_PN_SKIP_COVER
import com.example.scanpro.feature.tools.PREF_PN_COUNT_COVER
import com.example.scanpro.feature.tools.PREF_PN_FONT
import com.example.scanpro.feature.tools.PREF_PN_BOLD
import com.example.scanpro.feature.tools.PREF_PN_ITALIC
import com.example.scanpro.feature.tools.PREF_PN_UNDERLINE
import com.example.scanpro.feature.tools.PREF_PN_SIZE
import com.example.scanpro.feature.tools.PREF_PN_COLOUR
import com.example.scanpro.feature.tools.PREF_PN_ROOM
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.readToolBool
import com.example.scanpro.feature.tools.readToolFloat
import com.example.scanpro.feature.tools.saveToolChoice
import com.example.scanpro.feature.tools.saveToolBool
import com.example.scanpro.feature.tools.saveToolFloat
import com.example.scanpro.feature.tools.saveToolInt
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatListNumbered
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.example.scanpro.data.prefs.ToolUiPrefs
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.imaging.PageNumberFormat
import com.example.scanpro.imaging.PageNumberGeometry
import com.example.scanpro.imaging.PageNumberPosition
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.RoomMode
import com.example.scanpro.imaging.RoomPlan
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import com.example.scanpro.imaging.BatesConfig
import com.example.scanpro.imaging.PdfStampTools
import com.example.scanpro.feature.tools.PickedFileRow

private val PageNumberPosition.atTop: Boolean
    get() = this == PageNumberPosition.TOP_LEFT || this == PageNumberPosition.TOP_CENTER || this == PageNumberPosition.TOP_RIGHT

/** 0 left, 1 centre, 2 right. */
private val PageNumberPosition.column: Int
    get() = when (this) {
        PageNumberPosition.TOP_LEFT, PageNumberPosition.BOTTOM_LEFT -> 0
        PageNumberPosition.TOP_CENTER, PageNumberPosition.BOTTOM_CENTER -> 1
        PageNumberPosition.TOP_RIGHT, PageNumberPosition.BOTTOM_RIGHT -> 2
    }

private fun numberPosition(top: Boolean, column: Int): PageNumberPosition = when (column) {
    0 -> if (top) PageNumberPosition.TOP_LEFT else PageNumberPosition.BOTTOM_LEFT
    2 -> if (top) PageNumberPosition.TOP_RIGHT else PageNumberPosition.BOTTOM_RIGHT
    else -> if (top) PageNumberPosition.TOP_CENTER else PageNumberPosition.BOTTOM_CENTER
}

@Composable
internal fun PageNumbersPdfDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (PageNumbersConfig) -> Unit,
    /** Only take the PDF's own page numbers out (F295). */
    onRemove: () -> Unit = {},
    /** Show the numbered result for a last check before confirming (tests that only read the settings turn it off). */
    reviewFirst: Boolean = true
) {
    val context = LocalContext.current
    val facts by rememberPdfFacts(uri)
    var position by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_PN_POSITION, PageNumberPosition.BOTTOM_CENTER)) }
    var format by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_PN_FORMAT, PageNumberFormat.PAGE_N_OF_M)) }
    var skipCover by rememberSaveable { mutableStateOf(readToolBool(context, PREF_PN_SKIP_COVER, false)) }
    var countCover by rememberSaveable { mutableStateOf(readToolBool(context, PREF_PN_COUNT_COVER, true)) }
    // Style (F242): font, bold / italic / underline, size and colour, all shown live on the page and in the close-up.
    var font by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_PN_FONT, PageNumberFont.SANS)) }
    var bold by rememberSaveable { mutableStateOf(readToolBool(context, PREF_PN_BOLD, false)) }
    var italic by rememberSaveable { mutableStateOf(readToolBool(context, PREF_PN_ITALIC, false)) }
    var underline by rememberSaveable { mutableStateOf(readToolBool(context, PREF_PN_UNDERLINE, false)) }
    var sizePt by rememberSaveable { mutableFloatStateOf(readToolFloat(context, PREF_PN_SIZE, 11f)) }
    var colourArgb by rememberSaveable { mutableIntStateOf(ToolUiPrefs(context).getInt(PREF_PN_COLOUR, DEFAULT_PAGE_NUMBER_COLOUR)) }
    // What happens to text already where the number goes (R346): moved out of the way, or printed over.
    var room by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_PN_ROOM, RoomMode.AUTO)) }
    // Bates numbering (N11): in place of a page-number format, a prefix and a running number on every numbered page.
    var batesOn by rememberSaveable { mutableStateOf(false) }
    var batesPrefix by rememberSaveable { mutableStateOf("") }
    var batesStart by rememberSaveable { mutableStateOf("1") }
    var batesDigits by rememberSaveable { mutableIntStateOf(6) }
    // Page numbers the PDF already has (F295): found when the page opens; the user then replaces them (the default),
    // adds new ones as well, or only takes them out. Replacing starts from where and how the old ones were.
    var existing by remember(uri) { mutableStateOf<PdfStampTools.PageNumberFinding?>(null) }
    var existingChoice by rememberSaveable { mutableIntStateOf(EXISTING_REPLACE) }
    var preset by rememberSaveable(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        val found = runCatching { PdfStampTools.inspectPageNumbers(context, uri) }.getOrNull()
        existing = found
        if (found != null && !preset) {
            position = found.position
            found.format?.let { format = it }
            skipCover = found.firstNumberedPage == 2
            preset = true
        }
    }
    val existingFound = existing
    // The notice arrives after the page is drawn: brought into view at the top, where it is put, so it is never
    // above the visible part of the page (seen in a render, F295).
    val pageScroll = rememberScrollState()
    LaunchedEffect(existingFound != null) { if (existingFound != null) pageScroll.scrollTo(0) }
    val removeOnly = existingFound != null && existingChoice == EXISTING_REMOVE
    val loaded = facts
    val pages = loaded?.pageCount
    val batesFirst = batesStart.toIntOrNull()?.takeIf { it >= 0 }
    val bates = if (batesOn) BatesConfig(batesPrefix, batesFirst ?: 1, batesDigits) else null
    // "Page N of M" in the app's language (#31); the engine runs off the UI thread, so the words are passed in.
    val resources = androidx.compose.ui.platform.LocalResources.current
    val pageOf: (Int, Int) -> String = remember(resources) { { page, total -> resources.getString(R.string.pn_page_of, page, total) } }
    val config = PageNumbersConfig(
        pageOf = pageOf,
        position = position, format = format, skipFirstPage = skipCover, countCover = countCover, fontSizePt = sizePt,
        colourArgb = colourArgb, font = font, bold = bold, italic = italic, underline = underline,
        replaceExisting = existingFound != null && existingChoice == EXISTING_REPLACE,
        bates = bates, roomMode = room
    )
    // What making room will do to the pages, from the same plan the tool uses. It reads a copy of the PDF, so it is
    // worked out again only for what can change it (not colour, font or format), once the choices have settled. The last
    // answer stays until the next one is ready, so the size slider does not move while it is dragged.
    val roomPlan by produceState(RoomPlan(), uri, position.atTop, sizePt, skipCover, config.replaceExisting, room, removeOnly) {
        if (removeOnly || room == RoomMode.OVERLAY) { value = RoomPlan(); return@produceState }
        delay(300)
        value = PdfToolsEngine.planPageNumberRoom(context, uri, config) ?: RoomPlan()
    }

    // With the cover skipped, the preview shows page 2: the first page that gets a number. It is drawn once, the first
    // time it is wanted, and kept while the page is open; each turn of the switch used to copy the whole PDF again.
    val secondPage by produceState<Bitmap?>(null, uri) {
        value = null
        snapshotFlow { skipCover && (facts?.pageCount ?: 0) > 1 }.first { it }
        value = withContext(Dispatchers.IO) {
            try {
                PdfPreviewSession.open(context, uri).use { it.render(1, 900) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
        }
    }
    val shownFacts = loaded?.let { base ->
        val second = secondPage
        if (skipCover && second != null) PdfFacts(base.pageCount, base.sizeBytes, second, base.pageWidthPt, base.pageHeightPt) else base
    }
    // The first numbered page's number and total, as the tool writes them (A08: the cover counted or not).
    val (shownPage, total) = PageNumberGeometry.numberFor(if (skipCover) 1 else 0, pages ?: 1, skipCover, countCover)
    val numbered = if (pages == null) 0 else if (skipCover) pages - 1 else pages
    val measurer = rememberTextMeasurer()
    val ink = Color(colourArgb)
    // The look on screen: the very font file for the fonts the app carries; for Helvetica, Times and Courier the
    // phone's own sans, serif and mono, which are close but not the same letters.
    val numberStyle = TextStyle(
        color = ink,
        fontFamily = fontOf(font.editorFamily),
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (underline) TextDecoration.Underline else null
    )

    // What the first numbered page gets: the Bates stamp, or the chosen format.
    val shownLabel = bates?.label(0) ?: PageNumberGeometry.text(format, shownPage, total, pageOf)

    val problem = when {
        loaded == null -> stringResource(R.string.pages_reading_pdf)
        pages != null && numbered <= 0 -> stringResource(R.string.pages_numbers_only_cover)
        batesOn && batesFirst == null -> stringResource(R.string.pn_bates_need_start)
        else -> null
    }

    var reviewing by rememberSaveable { mutableStateOf(false) }
    if (reviewing && !removeOnly) {
        PageNumbersResultPreview(
            uri = uri,
            config = config,
            confirmLabel = stringResource(R.string.tools_page_numbers_action),
            onConfirm = { reviewing = false; rememberPageNumberStyle(context, config); onConfirm(config) },
            onBack = { reviewing = false }
        )
    }
    val changed = rememberChangedFromStart(
        position, format, skipCover, countCover, sizePt, colourArgb, font, bold, italic, underline, room, existingChoice, batesOn, batesPrefix, batesStart, batesDigits,
        key = preset
    )
    ToolPage(
        title = stringResource(R.string.tools_card_page_numbers),
        onClose = onDismiss,
        unsaved = changed,
        actionLabel = stringResource(
            when {
                existingFound == null -> R.string.tools_page_numbers_action
                existingChoice == EXISTING_REMOVE -> R.string.pn_action_remove
                existingChoice == EXISTING_REPLACE -> R.string.pn_action_replace
                else -> R.string.tools_page_numbers_action
            }
        ),
        actionIcon = Icons.Default.FormatListNumbered,
        onAction = {
            // Adding numbers first shows the numbered result; Confirm then saves it.
            if (removeOnly) onRemove() else if (reviewFirst) reviewing = true else { rememberPageNumberStyle(context, config); onConfirm(config) }
        },
        actionEnabled = removeOnly || problem == null,
        actionSupportIsHint = loaded == null,
        actionSupport = if (removeOnly) null else problem ?: if (pages != null) pluralStringResource(R.plurals.pages_numbers_numbered, numbered, numbered) else null,
        demoToolId = "page_numbers",
        scrollState = pageScroll
    ) {
        PickedFileRow(uri)
        if (existingFound != null) {
            ToolSection(stringResource(R.string.pn_existing_title)) {
                Text(
                    pluralStringResource(R.plurals.pn_existing_body, existingFound.pages, existingFound.pages, existingFound.sample),
                    style = MaterialTheme.typography.bodyMedium
                )
                SegmentedChoice(
                    options = listOf(
                        EXISTING_REPLACE to stringResource(R.string.pn_existing_replace),
                        EXISTING_ADD to stringResource(R.string.pn_existing_add),
                        EXISTING_REMOVE to stringResource(R.string.pn_existing_remove)
                    ),
                    selected = existingChoice,
                    onSelect = { existingChoice = it }
                )
                ToolHint(
                    stringResource(
                        when (existingChoice) {
                            EXISTING_REMOVE -> R.string.pn_existing_remove_hint
                            EXISTING_ADD -> R.string.pn_existing_add_hint
                            else -> R.string.pn_existing_replace_hint
                        }
                    )
                )
            }
            if (removeOnly) return@ToolPage
        }
        PdfResultPreview(
            onOpen = if (problem == null) ({ reviewing = true }) else null,
            facts = shownFacts,
            resultOnPage = { shown, _, picture ->
                // The same text, size and place as the engine: points scaled to the page as drawn, once room was made on it.
                val widthPt = (loaded?.pageWidthPt ?: 0).takeIf { it > 0 }?.toFloat() ?: 595f
                val heightPt = (loaded?.pageHeightPt ?: 0).takeIf { it > 0 }?.toFloat() ?: 842f
                val page = drawWithRoom(shown, picture, widthPt, heightPt, roomPlan)
                val pxPerPt = page.width / widthPt
                val grow = PageNumberGeometry.sizeScale(widthPt, heightPt)
                val margin = config.marginPt * grow
                val text = shownLabel
                val style = numberStyle.copy(fontSize = 11.sp)
                val unit = measurer.measure(text, style)
                // Width of the text per point of font size, from the measured layout at 11 sp.
                val widthPerPoint = unit.size.width / 11.sp.toPx()
                val fontPt = PageNumberGeometry.fittedFontSize(config.fontSizePt * grow, widthPerPoint, margin, widthPt)
                val fontPx = fontPt * pxPerPt
                val layout = measurer.measure(text, style.copy(fontSize = fontPx.toSp()))
                val x = when (position.column) {
                    0 -> page.left + margin * pxPerPt
                    2 -> page.right - margin * pxPerPt - layout.size.width
                    else -> page.center.x - layout.size.width / 2f
                }
                val baseline = if (position.atTop) page.top + (margin + fontPt) * pxPerPt else page.bottom - margin * pxPerPt
                val top = baseline - layout.firstBaseline
                drawRoundRect(Color(0x33FFD54F), Offset(x - fontPx * 0.4f, top - fontPx * 0.15f), Size(layout.size.width + fontPx * 0.8f, layout.size.height + fontPx * 0.3f), CornerRadius(fontPx * 0.3f))
                drawText(layout, topLeft = Offset(x, top))
            }
        )
        // Counted as the finished message counts them, so both say the same.
        if (roomPlan.shrinks) ImageToolNotice(stringResource(R.string.tools_room_shrunk, ((1f - roomPlan.scale) * 100f).toInt().coerceAtLeast(1)))
        else if (roomPlan.extends) ImageToolNotice(stringResource(R.string.tools_room_extended, kotlin.math.ceil(roomPlan.extendPt).toInt()))
        if (skipCover && pages != null && pages > 1) ToolHint(stringResource(R.string.pages_numbers_preview_page_two))
        // On a whole page the number is a few pixels high: here it is large enough to judge font, style and colour.
        NumberCloseUp(shownLabel, numberStyle)

        ToolSection(stringResource(R.string.pages_numbers_where)) {
            SegmentedChoice(
                options = listOf(true to stringResource(R.string.pages_numbers_edge_top), false to stringResource(R.string.pages_numbers_edge_bottom)),
                selected = position.atTop,
                onSelect = { position = numberPosition(it, position.column) }
            )
            SegmentedChoice(
                options = listOf(
                    0 to stringResource(R.string.pages_numbers_align_left),
                    1 to stringResource(R.string.pages_numbers_align_centre),
                    2 to stringResource(R.string.pages_numbers_align_right)
                ),
                selected = position.column,
                onSelect = { position = numberPosition(position.atTop, it) }
            )
        }

        ToolSection(stringResource(R.string.pages_numbers_look)) {
            NumberStyleControls(
                font = font, onFont = { font = it },
                bold = bold, italic = italic, underline = underline,
                onStyle = { b, i, u -> bold = b; italic = i; underline = u },
                sizePt = sizePt, onSize = { sizePt = it },
                colour = ink, onColour = { colourArgb = it.toArgb() }
            )
        }

        ToolSection(stringResource(R.string.tools_page_numbers_format_label)) {
            ChoiceGroup {
                PageNumberFormat.entries.forEach { item ->
                    ChoiceCard(
                        selected = !batesOn && format == item,
                        title = PageNumberGeometry.text(item, shownPage, total, pageOf),
                        onClick = { format = item; batesOn = false }
                    )
                }
                ChoiceCard(
                    selected = batesOn,
                    title = stringResource(R.string.pn_bates_title),
                    subtitle = stringResource(R.string.pn_bates_sub),
                    onClick = { batesOn = true }
                )
            }
            if (batesOn) {
                BatesFields(
                    prefix = batesPrefix, onPrefix = { batesPrefix = it },
                    start = batesStart, onStart = { batesStart = it },
                    digits = batesDigits, onDigits = { batesDigits = it },
                    firstLabel = bates?.label(0),
                    lastLabel = bates?.label((numbered - 1).coerceAtLeast(0)),
                    startValid = batesFirst != null
                )
            }
        }

        // Leaving the cover plain is a rarer wish: folded away, still applied while folded.
        ToolTour("page_numbers", ready = pages != null)
        val chosenInside = listOfNotNull(
            if (skipCover) stringResource(R.string.tools_page_numbers_skip_cover) else null,
            if (room != RoomMode.AUTO) stringResource(room.labelRes) else null
        ).joinToString(" · ")
        MoreOptions(Modifier.coachTarget("numbers-more"), summary = chosenInside.ifEmpty { null }) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .toggleable(value = skipCover, role = Role.Switch, onValueChange = { skipCover = it })
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.tools_page_numbers_skip_cover), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.pages_numbers_cover_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = skipCover, onCheckedChange = null)
                }
            }
            if (skipCover) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .toggleable(value = countCover, role = Role.Switch, onValueChange = { countCover = it })
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.tools_page_numbers_count_cover), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(if (countCover) R.string.tools_page_numbers_count_cover_on else R.string.tools_page_numbers_count_cover_off),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = countCover, onCheckedChange = null)
                    }
                }
            }
            HeaderFooterRoomRow(room, stringResource(R.string.pn_room_section), stringResource(R.string.pn_room_hint)) { room = it }
        }

        if (loaded != null) {
            PdfOutcomeRow(loaded, PdfOutcome(pages = pages, bytes = loaded.sizeBytes.takeIf { it > 0 }?.let { it + numbered * 220L }))
        }
    }
}

/**
 * The Bates stamp's parts (N11): prefix (only what the PDF fonts can write is kept, as typed), the first number and
 * how many digits, with the run the pages will get. Each field is one line high and the page scrolls, so nothing here
 * can grow past its row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatesFields(
    prefix: String, onPrefix: (String) -> Unit,
    start: String, onStart: (String) -> Unit,
    digits: Int, onDigits: (Int) -> Unit,
    firstLabel: String?, lastLabel: String?,
    startValid: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = prefix,
                onValueChange = { onPrefix(BatesConfig.clean(it)) },
                label = { Text(stringResource(R.string.pn_bates_prefix)) },
                singleLine = true,
                modifier = Modifier.weight(1.4f).testTag("bates_prefix")
            )
            OutlinedTextField(
                value = start,
                onValueChange = { typed -> if (typed.length <= 9) onStart(typed.filter(Char::isDigit)) },
                label = { Text(stringResource(R.string.pn_bates_start)) },
                singleLine = true,
                isError = !startValid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("bates_start")
            )
        }
        Text(stringResource(R.string.pn_bates_digits), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(3, 4, 5, 6, 7, 8).forEach { n ->
                FilterChip(selected = digits == n, onClick = { onDigits(n) }, label = { Text(n.toString()) })
            }
        }
        if (firstLabel != null && lastLabel != null) {
            ToolHint(stringResource(R.string.pn_bates_run, firstLabel, lastLabel))
        }
    }
}

/** The fonts offered for page numbers, in this order. */
private val NUMBER_FONTS = listOf(
    PageNumberFont.SANS, PageNumberFont.SERIF, PageNumberFont.MONO, PageNumberFont.ROBOTO,
    PageNumberFont.INTER, PageNumberFont.MONTSERRAT, PageNumberFont.GELASIO
)

/** A font's name as shown; font names are proper names and are not translated. */
private fun numberFontName(family: PageNumberFont): String = when (family) {
    PageNumberFont.SERIF -> "Times New Roman"
    PageNumberFont.MONO -> "Courier"
    PageNumberFont.ROBOTO -> "Roboto"
    PageNumberFont.INTER -> "Inter"
    PageNumberFont.MONTSERRAT -> "Montserrat"
    PageNumberFont.GELASIO -> "Gelasio"
    else -> "Arial"
}

/** Colours offered in one tap; the last swatch opens the full picker (any colour, or a hex code). */
private val NUMBER_COLOURS = listOf(
    R.string.pages_numbers_colour_grey to Color(DEFAULT_PAGE_NUMBER_COLOUR),
    R.string.doc_ink_black to Color(0xFF000000),
    R.string.doc_ink_blue to Color(0xFF1A47B8),
    R.string.pages_numbers_colour_red to Color(0xFFC62828),
    R.string.pages_numbers_colour_green to Color(0xFF2E7D32)
)

/** The number large on a strip of paper, in the chosen style. */
@Composable
private fun NumberCloseUp(text: String, style: TextStyle) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        // The number goes under the words where it leaves them less than a line (large text).
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.pages_numbers_closeup), style = MaterialTheme.typography.labelMedium, color = Color(0xFF6B6B6B), modifier = Modifier.padding(end = 12.dp))
            Text(text, style = style.copy(fontSize = 22.sp), maxLines = 1)
        }
    }
}

/** Font, style, size and colour for page numbers: chips, a slider and swatches, each a tap or a drag. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NumberStyleControls(
    font: PageNumberFont,
    onFont: (PageNumberFont) -> Unit,
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    onStyle: (bold: Boolean, italic: Boolean, underline: Boolean) -> Unit,
    sizePt: Float,
    onSize: (Float) -> Unit,
    colour: Color,
    onColour: (Color) -> Unit,
) {
    val label = MaterialTheme.typography.labelLarge
    Text(stringResource(R.string.pages_numbers_font), style = label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NUMBER_FONTS.forEach { family ->
            // Each name in its own font, so the choice is seen, not read.
            FilterChip(
                selected = font == family,
                onClick = { onFont(family) },
                // The fonts' own line heights differ; in large text the chips of a row then did too.
                modifier = Modifier.heightIn(min = if (isLargeText()) 40.dp else 32.dp),
                label = { Text(numberFontName(family), fontFamily = fontOf(family.editorFamily)) }
            )
        }
    }
    if (font == PageNumberFont.SANS || font == PageNumberFont.SERIF) {
        ToolHint(stringResource(R.string.pages_numbers_font_twins))
    }

    Text(stringResource(R.string.pages_numbers_style), style = label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(
            selected = !bold && !italic && !underline,
            onClick = { onStyle(false, false, false) },
            label = { Text(stringResource(R.string.pages_numbers_regular)) }
        )
        FilterChip(
            selected = bold,
            onClick = { onStyle(!bold, italic, underline) },
            leadingIcon = { Icon(Icons.Default.FormatBold, contentDescription = null, modifier = Modifier.size(18.dp)) },
            label = { Text(stringResource(R.string.pages_numbers_bold), fontWeight = FontWeight.Bold) }
        )
        FilterChip(
            selected = italic,
            onClick = { onStyle(bold, !italic, underline) },
            leadingIcon = { Icon(Icons.Default.FormatItalic, contentDescription = null, modifier = Modifier.size(18.dp)) },
            label = { Text(stringResource(R.string.pages_numbers_italic), fontStyle = FontStyle.Italic) }
        )
        FilterChip(
            selected = underline,
            onClick = { onStyle(bold, italic, !underline) },
            leadingIcon = { Icon(Icons.Default.FormatUnderlined, contentDescription = null, modifier = Modifier.size(18.dp)) },
            label = { Text(stringResource(R.string.pages_numbers_underline), textDecoration = TextDecoration.Underline) }
        )
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.pages_numbers_size), style = label, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.pages_numbers_size_value, sizePt.roundToInt()), style = MaterialTheme.typography.labelLarge)
    }
    val sizeName = stringResource(R.string.pages_numbers_size)
    Slider(
        value = sizePt,
        onValueChange = { onSize(it.roundToInt().toFloat()) },
        valueRange = PdfToolsEngine.MIN_PAGE_NUMBER_PT..PdfToolsEngine.MAX_PAGE_NUMBER_PT,
        modifier = Modifier.semantics { contentDescription = sizeName }
    )

    Text(stringResource(R.string.pages_numbers_colour), style = label)
    InkColourRow(presets = NUMBER_COLOURS, selected = colour, onSelect = onColour)
}

// ---------------------------------------------------------------------------------------------------------------
// N-up
// ---------------------------------------------------------------------------------------------------------------

/** What to do with page numbers a PDF already has (F295). */
private const val EXISTING_REPLACE = 0
private const val EXISTING_ADD = 1
private const val EXISTING_REMOVE = 2

/** Keeps the options of a run, so the next Page numbers starts where this one ended. */
internal fun rememberPageNumberStyle(context: android.content.Context, config: PageNumbersConfig) {
    saveToolChoice(context, PREF_PN_POSITION, config.position)
    saveToolChoice(context, PREF_PN_FORMAT, config.format)
    saveToolBool(context, PREF_PN_SKIP_COVER, config.skipFirstPage)
    saveToolBool(context, PREF_PN_COUNT_COVER, config.countCover)
    saveToolChoice(context, PREF_PN_FONT, config.font)
    saveToolBool(context, PREF_PN_BOLD, config.bold)
    saveToolBool(context, PREF_PN_ITALIC, config.italic)
    saveToolBool(context, PREF_PN_UNDERLINE, config.underline)
    saveToolFloat(context, PREF_PN_SIZE, config.fontSizePt)
    saveToolInt(context, PREF_PN_COLOUR, config.colourArgb)
    saveToolChoice(context, PREF_PN_ROOM, config.roomMode)
}
