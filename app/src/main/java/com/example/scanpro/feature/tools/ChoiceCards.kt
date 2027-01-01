package com.example.scanpro.feature.tools

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.LocalContentColor
import com.example.scanpro.core.ui.AppBottomSheet
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.model.PdfPageSize

/**
 * A1 of the app-wide UX plan: one look for choices. Selection is shown by the fill and a heavier outline alone (no
 * tick, no radio dot; a [ChoiceSheet] has a tick), labels wrap to two lines, and every card is at least 48 dp tall.
 */
internal data class ChoiceOption<T>(
    val value: T,
    val label: String,
    /** One line saying what choosing it means ("About 1.2 MB per page"). Shown under the label in vertical cards and in sheets. */
    val example: String? = null,
    val enabled: Boolean = true,
    /** Why it cannot be chosen, shown under the option when [enabled] is false. */
    val disabledReason: String? = null,
    /** A picture for the option, shown in [ChoiceSheet] only. */
    val icon: ImageVector? = null
)

/** Side-by-side pills read badly with four or more options or with large text, so those switch to vertical cards. */
internal fun choiceUsesCards(optionCount: Int, fontScale: Float): Boolean = optionCount >= 4 || fontScale > 1.15f

@Composable
private fun choiceFill(selected: Boolean) = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow

/**
 * The colour of the smaller line in a card that is tinted when chosen. On the tint (`primaryContainer`, a strong mid-tone
 * in the Ocean, Emerald, Sunset and Berry themes) the usual grey is as low as 1.9:1; only the container's on-colour reads
 * in every palette, light and dark (F805).
 */
@Composable
internal fun choiceHintColour(chosen: Boolean): Color =
    if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun ChoiceSurface(selected: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier, description: String? = null, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = choiceFill(selected),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        content = content
    )
}

/**
 * A single choice. Side by side as equal pills for two or three short options at normal text size; as a column of
 * option cards (with each option's [ChoiceOption.example]) at four or more options or when text is larger than 115 %.
 */
@Composable
internal fun <T> ChoiceCards(
    options: List<ChoiceOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    /** Always the vertical cards, so each option's one-line example shows at normal text size too. */
    showExamples: Boolean = false
) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val cell = with(LocalDensity.current) { ((maxWidth - CARD_GAP * (options.size - 1)) / options.size - 16.dp).roundToPx() }
        val stacked = showExamples || choiceUsesCards(options.size, LocalDensity.current.fontScale) ||
            options.any { !measurer.fitsWithin(it.label, style, cell, maxLines = 2) }
        if (stacked) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                options.forEach { option -> ChoiceOptionCard(option, option.value == selected, onSelect) }
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                options.forEach { option ->
                    ChoiceSurface(option.value == selected, option.enabled, { onSelect(option.value) }, Modifier.weight(1f).fillMaxHeight()) {
                        Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                option.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                                fontWeight = if (option.value == selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Whether [SegmentedChoice] shows [labels] under each other in [width], as [ChoiceCards] decides. */
@Composable
internal fun choicesStack(labels: List<String>, width: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val cell = with(LocalDensity.current) { ((width - CARD_GAP * (labels.size - 1)) / labels.size - 16.dp).roundToPx() }
    return choiceUsesCards(labels.size, LocalDensity.current.fontScale) || labels.any { !measurer.fitsWithin(it, style, cell, maxLines = 2) }
}

/** The space between two choice cards, in a row and in a column. */
private val CARD_GAP = 8.dp

/**
 * Cards in rows of up to [perRow], fewer when a card would be too narrow for a word of its [label] (and never one alone in the last row): as tall as the
 * tallest of their row and all of one width, also in a last row that is not full. (A FlowRow gives each card its own
 * height and stretches the last row's cards.) [cardPadding] is the space a card keeps at each side of its label.
 */
@Composable
internal fun <T> CardRows(options: List<T>, perRow: Int, label: @Composable (T) -> String, cardPadding: Dp, card: @Composable (option: T, modifier: Modifier) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val labels = options.map { label(it) }
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val density = LocalDensity.current
        val columns = remember(labels, perRow, maxWidth, density, style) {
            (perRow downTo 2).filter { n -> n == 2 || n == perRow || options.size % n != 1 }.firstOrNull { n ->
                val cell = with(density) { ((maxWidth - CARD_GAP * (n - 1)) / n - cardPadding * 2).roundToPx() }
                labels.all { measurer.fitsWithin(it, style, cell, maxLines = 2) }
            } ?: 1
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            options.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                    row.forEach { card(it, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Whether [text] shows whole in [width] pixels: at most [maxLines] lines, and no word broken in the middle. */
internal fun TextMeasurer.fitsWithin(text: String, style: TextStyle, width: Int, maxLines: Int): Boolean {
    if (width <= 0) return false
    if (text.split(' ', '\n').any { it.isNotEmpty() && measure(it, style, softWrap = false, maxLines = 1).size.width > width }) return false
    return !measure(text, style, maxLines = maxLines, constraints = Constraints(maxWidth = width)).hasVisualOverflow
}

@Composable
internal fun <T> ChoiceOptionCard(option: ChoiceOption<T>, selected: Boolean, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    ChoiceSurface(selected, option.enabled, { onSelect(option.value) }, modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
            val alpha = if (option.enabled) 1f else 0.38f
            Text(
                option.label, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                // The card's own content colour: on a chosen card only its on-colour reads in every palette (F805).
                color = LocalContentColor.current.copy(alpha = alpha)
            )
            val line = if (!option.enabled && option.disabledReason != null) option.disabledReason else option.example
            if (!line.isNullOrBlank()) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = choiceHintColour(selected), maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The corners of a [ChoiceSheet]'s group: round at its outside, nearly square where two options meet. */
private fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) 20.dp else 4.dp
    val bottom = if (index == count - 1) 20.dp else 4.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/**
 * One option of a [ChoiceSheet] (F987): the options sit in one group, and the chosen one has the tint and a tick. The tick's place is kept
 * in every row, so no word moves when another option is chosen.
 */
@Composable
private fun <T> ChoiceGroupRow(option: ChoiceOption<T>, selected: Boolean, shape: Shape, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest, label = "choiceFill")
    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val alpha = if (option.enabled) 1f else 0.38f
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(fill)
            .selectable(selected = selected, enabled = option.enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        option.icon?.let {
            Icon(it, contentDescription = null, tint = (if (selected) content else MaterialTheme.colorScheme.primary).copy(alpha = alpha), modifier = Modifier.requiredSize(24.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                option.label, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = content.copy(alpha = alpha)
            )
            val line = if (!option.enabled && option.disabledReason != null) option.disabledReason else option.example
            if (!line.isNullOrBlank()) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = choiceHintColour(selected), maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.requiredSize(20.dp)) { if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = content, modifier = Modifier.requiredSize(20.dp)) }
    }
}

/**
 * A pick-one list in a bottom sheet: a close X at the start, the title and the question in the middle, the options in one group with a
 * one-line example each. Tapping an option selects it and closes the sheet (no Cancel, no OK).
 */
@Composable
internal fun <T> ChoiceSheet(
    title: String,
    options: List<ChoiceOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    question: String? = null
) {
    // Opened whole: half open, a small phone showed the chosen option cut in two.
    AppBottomSheet(onDismissRequest = onDismiss, fullHeightOnly = true) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                IconButton(onClick = onDismiss, modifier = Modifier.requiredSize(48.dp)) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) }
                Text(
                    title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(top = 10.dp).semantics { heading() }
                )
                // As wide as the X, so the title stands in the middle of the sheet.
                Spacer(Modifier.width(48.dp))
            }
            if (!question.isNullOrBlank()) {
                Text(
                    question, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp)
                )
            }
            Column(
                Modifier.padding(top = 16.dp).weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup().padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                options.forEachIndexed { i, option ->
                    ChoiceGroupRow(option, option.value == selected, groupShape(i, options.size)) { onSelect(option.value); onDismiss() }
                }
            }
        }
    }
}

/**
 * A paper size with its real dimensions; [widthMm] and [heightMm] are null for "Auto" and "Free", which say in [note]
 * what they do instead ("Fits each image"), so every card in a row has the same two lines.
 */
internal data class PageSizeOption<T>(val value: T, val label: String, val widthMm: Int? = null, val heightMm: Int? = null, val note: String? = null)

/** The paper sizes A4, Letter and Legal for [PageSizeCards], upright or on their side. */
@Composable
internal fun paperSizeOptions(landscape: Boolean = false): List<PageSizeOption<PdfPageSize>> =
    listOf(Triple(PdfPageSize.A4, 210, 297), Triple(PdfPageSize.LETTER, 216, 279), Triple(PdfPageSize.LEGAL, 216, 356)).map { (size, short, long) ->
        PageSizeOption(size, stringResource(size.labelRes), if (landscape) long else short, if (landscape) short else long)
    }

/** How [PageSizeCards] lays its cards out: how many share a row, and whether the page picture stands beside the text. */
private enum class PageSizeGrid(val perRow: Int, val pictureBeside: Boolean) { FOUR(4, false), TWO(2, true), ONE(1, true) }

private val PAGE_PICTURE_WIDTH = 36.dp
private val PAGE_PICTURE_HEIGHT = 44.dp

/**
 * Page sizes as page-shaped mini cards with their size ("A4", "210 × 297 mm"). Four share a row where every size fits
 * on one line; otherwise they go two by two, and one below the other in very large text. A size is never broken
 * before its "mm", and the cards of one row are always equally tall with their pictures and titles in line.
 */
@Composable
internal fun <T> PageSizeCards(options: List<PageSizeOption<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val titleStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val lineStyle = MaterialTheme.typography.bodySmall
    val lines = options.map { if (it.widthMm != null && it.heightMm != null) stringResource(R.string.choice_page_dimensions, it.widthMm, it.heightMm) else it.note }
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val density = LocalDensity.current
        val grid = PageSizeGrid.entries.firstOrNull { grid ->
            val card = (maxWidth - CARD_GAP * (grid.perRow - 1)) / grid.perRow
            val room = with(density) { (card - 16.dp - if (grid.pictureBeside) PAGE_PICTURE_WIDTH + 8.dp else 0.dp).roundToPx() }
            options.indices.all { i ->
                measurer.fitsWithin(options[i].label, titleStyle, room, maxLines = 1) &&
                    lines[i]?.let { measurer.fitsWithin(it, lineStyle, room, maxLines = if (options[i].widthMm != null) 1 else 2) } != false
            }
        } ?: PageSizeGrid.ONE
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            options.indices.chunked(grid.perRow).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                    row.forEach { i ->
                        PageSizeCard(options[i], lines[i], options[i].value == selected, grid.pictureBeside, { onSelect(options[i].value) }, Modifier.weight(1f).fillMaxHeight())
                    }
                    repeat(grid.perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun <T> PageSizeCard(option: PageSizeOption<T>, line: String?, selected: Boolean, pictureBeside: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val align = if (pictureBeside) TextAlign.Start else TextAlign.Center
    val picture = @Composable {
        // One frame for every shape, so the text beside or below starts at the same place whatever the page's proportions.
        Box(Modifier.size(PAGE_PICTURE_WIDTH, PAGE_PICTURE_HEIGHT), contentAlignment = Alignment.Center) {
            val ratio = if (option.widthMm != null && option.heightMm != null) option.widthMm.toFloat() / option.heightMm else 0.77f
            Box(
                Modifier
                    // A page on its side is as wide as the frame, an upright one as tall.
                    .height(minOf(PAGE_PICTURE_HEIGHT, PAGE_PICTURE_WIDTH / ratio))
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline), RoundedCornerShape(3.dp))
            )
        }
    }
    val text = @Composable {
        Text(option.label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, textAlign = align, maxLines = 2)
        if (line != null) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align, maxLines = 3)
    }
    ChoiceSurface(selected, true, onClick, modifier) {
        if (pictureBeside) {
            Row(Modifier.padding(8.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                picture()
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f).heightIn(min = PAGE_PICTURE_HEIGHT), verticalArrangement = Arrangement.Center) { text() }
            }
        } else {
            Column(Modifier.padding(8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                picture()
                Spacer(Modifier.height(6.dp))
                text()
            }
        }
    }
}
