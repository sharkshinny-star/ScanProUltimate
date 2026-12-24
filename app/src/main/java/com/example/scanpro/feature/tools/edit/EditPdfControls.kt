package com.example.scanpro.feature.tools.edit

import androidx.compose.material.icons.filled.FormatColorReset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfTextEditor
import java.util.Locale

// ---- small parts ----------------------------------------------------------------------------------------------

/** A small heading over a group of controls. */
@Composable
internal fun Label(text: String) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelSmall, letterSpacing = 0.8.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
    )
}

/** A rounded outline round a row of content. */
@Composable
internal fun Outlined(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).then(modifier),
        verticalAlignment = Alignment.CenterVertically, content = content
    )
}

/** Minus, a value and plus in one outline; [lead] names the value, beside it or (when [stacked]) above it. */
@Composable
internal fun Stepper(
    value: String, modifier: Modifier = Modifier, enabled: Boolean = true, lead: String? = null, stacked: Boolean = false,
    /** Sizes to its value (at least the modifier's minimum) instead of sharing the row: for a row that scrolls sideways, where large text cut the value off. */
    compact: Boolean = false,
    minusLabel: String = stringResource(R.string.tools_edit_smaller), plusLabel: String = stringResource(R.string.tools_edit_larger),
    onMinus: () -> Unit, onPlus: () -> Unit
) {
    Outlined(modifier) {
        if (lead != null && !stacked) Text(lead, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 14.dp))
        IconButton(onClick = onMinus, enabled = enabled, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Remove, contentDescription = minusLabel, modifier = Modifier.size(18.dp)) }
        Column(if (compact) Modifier.widthIn(min = 36.dp) else if (lead != null && !stacked) Modifier else Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (lead != null && stacked) Text(lead, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                color = if (lead != null && !stacked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(onClick = onPlus, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Add, contentDescription = plusLabel, modifier = Modifier.size(18.dp), tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A square on/off button with an icon, as wide as its share of the row (or [fixed] at 48 dp). */
@Composable
internal fun RowScope.Square(
    icon: ImageVector, label: String, selected: Boolean, enabled: Boolean, bordered: Boolean = true, radio: Boolean = false,
    /** A 48 dp square of its own instead of a share of the row: for a row that scrolls sideways. */
    fixed: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        (if (fixed) Modifier.size(48.dp) else Modifier.weight(1f).heightIn(min = 48.dp)).clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .then(if (bordered || selected) Modifier.border(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant, shape) else Modifier)
            // Reports on/off (or chosen) to TalkBack, not just a colour: toggleable for styles, selectable for a choice of one.
            .then(
                if (radio) Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                else Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) }
}

/** One part of the bar under the Home controls: an icon and a word, opening a sheet. */
@Composable
internal fun Segment(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A tile with an icon (or a few letters) over its name; tinted when chosen. */
@Composable
internal fun Tile(
    label: String, icon: ImageVector?, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
    glyph: String? = null, tint: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.alpha(if (enabled) 1f else 0.42f).clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else tint)
        if (glyph != null) Text(glyph, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text(
            label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Bold, italic, underline and strike-through as four tiles. */
@Composable
internal fun StyleTiles(draft: PdfTextEditor.Edit, onDraft: (PdfTextEditor.Edit) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(stringResource(R.string.tools_edit_bold), Icons.Default.FormatBold, draft.bold, Modifier.weight(1f)) { onDraft(draft.copy(bold = !draft.bold)) }
        Tile(stringResource(R.string.tools_edit_italic), Icons.Default.FormatItalic, draft.italic, Modifier.weight(1f)) { onDraft(draft.copy(italic = !draft.italic)) }
        Tile(stringResource(R.string.tools_edit_underline), Icons.Default.FormatUnderlined, draft.underline, Modifier.weight(1f)) { onDraft(draft.copy(underline = !draft.underline)) }
        Tile(stringResource(R.string.tools_edit_strike), Icons.Default.StrikethroughS, draft.strike, Modifier.weight(1f)) { onDraft(draft.copy(strike = !draft.strike)) }
    }
}

/** Left, centre, right and justify as four tiles. */
@Composable
internal fun AlignTiles(draft: PdfTextEditor.Edit, onDraft: (PdfTextEditor.Edit) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(PdfTextEditor.Align.LEFT, Icons.AutoMirrored.Filled.FormatAlignLeft, R.string.tools_edit_align_left),
            Triple(PdfTextEditor.Align.CENTRE, Icons.Default.FormatAlignCenter, R.string.tools_edit_align_centre),
            Triple(PdfTextEditor.Align.RIGHT, Icons.AutoMirrored.Filled.FormatAlignRight, R.string.tools_edit_align_right),
            Triple(PdfTextEditor.Align.JUSTIFY, Icons.Default.FormatAlignJustify, R.string.tools_edit_align_justify)
        ).forEach { (align, icon, label) ->
            Tile(stringResource(label), icon, draft.align == align, Modifier.weight(1f)) {
                onDraft(draft.copy(align = align, wrap = draft.wrap || align == PdfTextEditor.Align.JUSTIFY))
            }
        }
    }
}

/** Wrap long lines, and whether the lines under this one move down for it. */
@Composable
internal fun WrapSwitches(draft: PdfTextEditor.Edit, onDraft: (PdfTextEditor.Edit) -> Unit) {
    SwitchRow(stringResource(R.string.tools_edit_wrap_long), stringResource(R.string.tools_edit_wrap_long_sub), draft.wrap) { onDraft(draft.copy(wrap = it)) }
    // Added text sits where it was put and pushes nothing.
    if (!draft.isNew) SwitchRow(stringResource(R.string.tools_edit_push), stringResource(R.string.tools_edit_push_sub), draft.pushBelow) { onDraft(draft.copy(pushBelow = it)) }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** The room above the text and below each of its paragraphs. */
@Composable
internal fun SpacingSteppers(draft: PdfTextEditor.Edit, onDraft: (PdfTextEditor.Edit) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper(
            stringResource(R.string.tools_edit_size_value, number(draft.spaceBefore)), modifier = Modifier.weight(1f).heightIn(min = 54.dp), lead = stringResource(R.string.tools_edit_before), stacked = true,
            onMinus = { onDraft(draft.copy(spaceBefore = (draft.spaceBefore - 2f).coerceAtLeast(0f))) }, onPlus = { onDraft(draft.copy(spaceBefore = (draft.spaceBefore + 2f).coerceAtMost(72f))) }
        )
        Stepper(
            stringResource(R.string.tools_edit_size_value, number(draft.spaceAfter)), modifier = Modifier.weight(1f).heightIn(min = 54.dp), lead = stringResource(R.string.tools_edit_after), stacked = true,
            onMinus = { onDraft(draft.copy(spaceAfter = (draft.spaceAfter - 2f).coerceAtLeast(0f))) }, onPlus = { onDraft(draft.copy(spaceAfter = (draft.spaceAfter + 2f).coerceAtMost(72f))) }
        )
    }
}

/** Left, up, down and right: each press moves the text [step] points. */
@Composable
internal fun MoveArrows(enabled: Boolean, step: Float = 1f, onMove: (Float, Float) -> Unit) {
    IconButton(onClick = { onMove(-step, 0f) }, enabled = enabled) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.tools_edit_move_left)) }
    IconButton(onClick = { onMove(0f, -step) }, enabled = enabled) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.tools_edit_move_up)) }
    IconButton(onClick = { onMove(0f, step) }, enabled = enabled) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.tools_edit_move_down)) }
    IconButton(onClick = { onMove(step, 0f) }, enabled = enabled) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.tools_edit_move_right)) }
}

/** The selection's own words (or a stock phrase) as they will look, on white like the page. */
@Composable
internal fun Sample(edit: PdfTextEditor.Edit, originalColour: Int) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(stringResource(R.string.tools_edit_preview).uppercase(), style = MaterialTheme.typography.labelSmall, letterSpacing = 0.8.sp, color = Color(0xFF6B7280))
        Text(
            edit.text.lineSequence().firstOrNull { it.isNotBlank() } ?: stringResource(R.string.tools_edit_preview_text),
            style = sampleStyle(edit, originalColour, ownSpacing = LocalOwnLetterSpacing.current), maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** A round (or [shape]d) patch of [colour] to pick; ringed and ticked when chosen. */
@Composable
internal fun Swatch(
    colour: Color,
    selected: Boolean,
    modifier: Modifier,
    shape: androidx.compose.ui.graphics.Shape = CircleShape,
    mark: ImageVector? = null,
    description: String? = null,
    onClick: () -> Unit
) {
    val light = colour.red * 0.299f + colour.green * 0.587f + colour.blue * 0.114f > 0.6f
    Box(
        modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.fillMaxWidth().height(32.dp).clip(shape).background(colour)
                .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (light) Color.Black else Color.White)
            else if (mark != null) Icon(mark, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (light) Color.Black else Color.White)
        }
    }
}

/** The theme's colours in four rows of four (wide enough to tap); the first patch of all is the colour the line has in the PDF. */
@Composable
internal fun ColourGrid(chosen: Int?, originalColour: Int, onPick: (Int?) -> Unit) {
    val same = stringResource(R.string.tools_edit_colour_same)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val all: List<Int?> = listOf<Int?>(null) + THEME_COLOURS.drop(1)
        all.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { colour ->
                    val label = if (colour == null) same else colourName(colour, THEME_COLOURS, THEME_COLOUR_NAMES)
                    Swatch(
                        Color(0xFF000000.toInt() or (colour ?: originalColour)),
                        chosen == colour,
                        Modifier.weight(1f),
                        // A "colour as it was" icon for the PDF's own colour (design review 2026-12-16: "=" said nothing).
                        mark = if (colour == null) Icons.Default.FormatColorReset else null,
                        description = label
                    ) { onPick(colour) }
                }
            }
        }
    }
}

/** The spoken name of [colour] from [names] (same order as [colours]), or its hex code if it has none. */
@Composable
internal fun colourName(colour: Int, colours: List<Int>, names: List<Int>): String {
    val at = colours.indexOf(colour)
    return if (at in names.indices) stringResource(names[at]) else String.format(Locale.ROOT, "#%06X", colour and 0xFFFFFF)
}

/** A colour typed as six hex digits, with a patch showing it. */
@Composable
internal fun HexField(colour: Int, onColour: (Int) -> Unit) {
    var text by remember(colour) { mutableStateOf(String.format(Locale.ROOT, "%06X", colour and 0xFFFFFF)) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF000000.toInt() or colour)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)))
        OutlinedTextField(
            value = text,
            onValueChange = { typed ->
                text = typed.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                if (text.length == 6) onColour(text.toInt(16))
            },
            singleLine = true,
            label = { Text(stringResource(R.string.doc_colour_hex)) },
            prefix = { Text("#") },
            modifier = Modifier.weight(1f)
        )
    }
}
