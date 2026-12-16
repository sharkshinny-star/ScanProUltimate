package com.example.scanpro.feature.tools.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatLineSpacing
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material.icons.filled.Subscript
import androidx.compose.material.icons.filled.Superscript
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfTextEditor
import java.util.Locale
import androidx.compose.ui.text.font.Font

// ---- what the controls offer ----------------------------------------------------------------------------------

/** The colours offered for text, 0xRRGGBB. */
internal val THEME_COLOURS = listOf(
    0x000000, 0x1E2A4A, 0x64748B, 0xFFFFFF, 0x3344D6, 0x1E6FD9, 0x12A594, 0x1A9E5C,
    0xE5A823, 0xE5484D, 0xE8703A, 0x9B4DCA, 0xE0458B, 0x5B7BE8, 0x8DB33A, 0x2AA5DC
)

/** The marker colours offered behind text, 0xRRGGBB. */
internal val HIGHLIGHT_COLOURS = listOf(0xFFF176, 0xB9F0D0, 0xC9D8FF, 0xFFC9D2, 0xE3CFF7)

/** The spoken name of each [THEME_COLOURS] entry, in the same order, so TalkBack says "Navy" rather than "#1E2A4A". */
internal val THEME_COLOUR_NAMES = listOf(
    R.string.tools_edit_colour_name_black, R.string.tools_edit_colour_name_navy, R.string.tools_edit_colour_name_slate,
    R.string.tools_edit_colour_name_white, R.string.tools_edit_colour_name_indigo, R.string.tools_edit_colour_name_blue,
    R.string.tools_edit_colour_name_teal, R.string.tools_edit_colour_name_green, R.string.tools_edit_colour_name_gold,
    R.string.tools_edit_colour_name_red, R.string.tools_edit_colour_name_orange, R.string.tools_edit_colour_name_purple,
    R.string.tools_edit_colour_name_pink, R.string.tools_edit_colour_name_soft_blue, R.string.tools_edit_colour_name_lime,
    R.string.tools_edit_colour_name_sky
)

/** The spoken name of each [HIGHLIGHT_COLOURS] entry, in the same order. */
internal val HIGHLIGHT_COLOUR_NAMES = listOf(
    R.string.tools_edit_colour_name_hl_yellow, R.string.tools_edit_colour_name_hl_mint, R.string.tools_edit_colour_name_hl_blue,
    R.string.tools_edit_colour_name_hl_pink, R.string.tools_edit_colour_name_hl_lavender
)

/** The fonts offered, in the order shown: the PDF's own, the four the app carries, then the standard PDF fonts. */
internal val FAMILIES = listOf(
    PdfTextEditor.Family.ORIGINAL, PdfTextEditor.Family.ROBOTO, PdfTextEditor.Family.INTER, PdfTextEditor.Family.GELASIO,
    PdfTextEditor.Family.MONTSERRAT, PdfTextEditor.Family.SANS, PdfTextEditor.Family.SERIF, PdfTextEditor.Family.MONO
)

/** A font's name as shown: font names are proper names and are not translated. */
@Composable
internal fun familyName(family: PdfTextEditor.Family): String = when (family) {
    PdfTextEditor.Family.ORIGINAL -> stringResource(R.string.tools_edit_font_same)
    PdfTextEditor.Family.SANS -> stringResource(R.string.tools_edit_font_sans)
    PdfTextEditor.Family.SERIF -> stringResource(R.string.tools_edit_font_serif)
    PdfTextEditor.Family.MONO -> stringResource(R.string.tools_edit_font_mono)
    PdfTextEditor.Family.ROBOTO -> "Roboto"
    PdfTextEditor.Family.INTER -> "Inter"
    PdfTextEditor.Family.GELASIO -> "Gelasio"
    PdfTextEditor.Family.MONTSERRAT -> "Montserrat"
}

private fun carriedFamily(regular: Int, bold: Int, italic: Int, boldItalic: Int) = FontFamily(
    Font(regular),
    Font(bold, FontWeight.Bold),
    Font(italic, FontWeight.Normal, FontStyle.Italic),
    Font(boldItalic, FontWeight.Bold, FontStyle.Italic)
)

private val RobotoFamily = carriedFamily(R.font.roboto_regular, R.font.roboto_bold, R.font.roboto_italic, R.font.roboto_bold_italic)
private val InterFamily = carriedFamily(R.font.inter_regular, R.font.inter_bold, R.font.inter_italic, R.font.inter_bold_italic)
private val GelasioFamily = carriedFamily(R.font.gelasio_regular, R.font.gelasio_bold, R.font.gelasio_italic, R.font.gelasio_bold_italic)
private val MontserratFamily = carriedFamily(R.font.montserrat_regular, R.font.montserrat_bold, R.font.montserrat_italic, R.font.montserrat_bold_italic)

/** The screen's font for a sample of [family]: the very file that goes into the PDF for the fonts the app carries. */
internal fun fontOf(family: PdfTextEditor.Family): FontFamily = when (family) {
    PdfTextEditor.Family.SERIF -> FontFamily.Serif
    PdfTextEditor.Family.MONO -> FontFamily.Monospace
    PdfTextEditor.Family.SANS -> FontFamily.SansSerif
    PdfTextEditor.Family.ORIGINAL -> FontFamily.Default
    PdfTextEditor.Family.ROBOTO -> RobotoFamily
    PdfTextEditor.Family.INTER -> InterFamily
    PdfTextEditor.Family.GELASIO -> GelasioFamily
    PdfTextEditor.Family.MONTSERRAT -> MontserratFamily
}

internal fun number(value: Float): String =
    if (value == value.toInt().toFloat()) value.toInt().toString() else String.format(Locale.getDefault(), "%.1f", value)

/** Sizes step by one point, or half a point for small print. */
internal fun stepSize(size: Float, up: Boolean): Float {
    val step = if (size < 12f || (size == 12f && !up)) 0.5f else 1f
    return (size + if (up) step else -step).coerceIn(4f, 144f)
}

/** How a sample of [edit] looks, as near as the screen's fonts come to it. */
internal fun sampleStyle(edit: PdfTextEditor.Edit, originalColour: Int, size: Float = 20f) = TextStyle(
    fontFamily = fontOf(edit.family),
    fontWeight = if (edit.bold) FontWeight.Bold else FontWeight.Normal,
    fontStyle = if (edit.italic) FontStyle.Italic else FontStyle.Normal,
    fontSize = size.sp,
    letterSpacing = edit.letterSpacing.sp,
    color = Color(0xFF000000.toInt() or (edit.colour ?: originalColour)),
    background = edit.highlight?.let { Color(0xFF000000.toInt() or it) } ?: Color.Unspecified,
    textDecoration = TextDecoration.combine(
        listOfNotNull(TextDecoration.Underline.takeIf { edit.underline }, TextDecoration.LineThrough.takeIf { edit.strike })
    )
)

/** [text] with a capital only at the start of each sentence. */
internal fun sentenceCase(text: String): String {
    val out = StringBuilder(text.lowercase())
    var start = true
    for (i in out.indices) {
        val c = out[i]
        if (start && c.isLetter()) { out[i] = c.uppercaseChar(); start = false }
        if (c == '.' || c == '!' || c == '?' || c == '\n') start = true
    }
    return out.toString()
}

// ---- the panel at the bottom ----------------------------------------------------------------------------------

/**
 * The formatting panel under the page: Home (font, size, bold to strike-through, colour, alignment, wrapping), Insert,
 * Layout and Review. Its controls change the selected line at once; with nothing selected they are dimmed.
 */
@Composable
internal fun FormatPanel(state: EditorState, calls: EditorCalls, initialTab: Int = 0) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val edit = state.current
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 16.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
            Box(Modifier.padding(top = 8.dp, bottom = 6.dp).size(40.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant).align(Alignment.CenterHorizontally))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tools_edit_panel_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                // "Text selected", not "Aa Active" (design review 2026-12-16); bounded so a long translation leaves room for the title.
                if (edit != null) Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.widthIn(max = 180.dp)) {
                    Text(
                        stringResource(R.string.tools_edit_active), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                listOf(R.string.tools_edit_tab_home, R.string.tools_edit_tab_insert, R.string.tools_edit_tab_layout, R.string.tools_edit_tab_review).forEachIndexed { index, label ->
                    val chosen = tab == index
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Tab) { tab = index }.padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            stringResource(label), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent))
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Column(Modifier.fillMaxWidth().heightIn(min = 148.dp).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (tab) {
                    0 -> HomeTab(state, calls)
                    1 -> InsertTab(state, calls)
                    2 -> LayoutTab(state, calls)
                    else -> ReviewTab(state, calls)
                }
            }
        }
    }
}

@Composable
private fun HomeTab(state: EditorState, calls: EditorCalls) {
    val edit = state.current
    val on = edit != null
    val shown = edit ?: PdfTextEditor.Edit(0, 0, "", bold = false, italic = false, size = 12f)
    Column(Modifier.alpha(if (on) 1f else 0.42f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Outlined(Modifier.weight(1.5f).heightIn(min = 48.dp).clickable(enabled = on) { calls.onSheet(EditorSheet.FONT) }) {
                Text(
                    familyName(shown.family), fontFamily = fontOf(shown.family), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 14.dp)
                )
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Stepper(
                number(shown.size), enabled = on, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                minusLabel = stringResource(R.string.tools_edit_smaller), plusLabel = stringResource(R.string.tools_edit_larger),
                onMinus = { calls.onChange { it.copy(size = stepSize(it.size, up = false)) } },
                onPlus = { calls.onChange { it.copy(size = stepSize(it.size, up = true)) } }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Square(Icons.Default.FormatBold, stringResource(R.string.tools_edit_bold), shown.bold, on) { calls.onChange { it.copy(bold = !it.bold) } }
            Square(Icons.Default.FormatItalic, stringResource(R.string.tools_edit_italic), shown.italic, on) { calls.onChange { it.copy(italic = !it.italic) } }
            Square(Icons.Default.FormatUnderlined, stringResource(R.string.tools_edit_underline), shown.underline, on) { calls.onChange { it.copy(underline = !it.underline) } }
            Square(Icons.Default.StrikethroughS, stringResource(R.string.tools_edit_strike), shown.strike, on) { calls.onChange { it.copy(strike = !it.strike) } }
            // The letter A over a bar of the text's colour.
            val colourLabel = stringResource(R.string.tools_edit_colour)
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .clickable(enabled = on, role = Role.Button) { calls.onSheet(EditorSheet.COLOUR) }
                    .semantics { contentDescription = colourLabel },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("A", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Box(Modifier.size(18.dp, 3.dp).clip(CircleShape).background(Color(0xFF000000.toInt() or (shown.colour ?: state.originalColour))))
                }
            }
            Box(Modifier.padding(horizontal = 2.dp).size(1.dp, 24.dp).background(MaterialTheme.colorScheme.outlineVariant))
            // A single-choice group of its own: the style buttons and colour box beside it are not part of it.
            Row(Modifier.weight(4f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(
                Triple(PdfTextEditor.Align.LEFT, Icons.AutoMirrored.Filled.FormatAlignLeft, R.string.tools_edit_align_left),
                Triple(PdfTextEditor.Align.CENTRE, Icons.Default.FormatAlignCenter, R.string.tools_edit_align_centre),
                Triple(PdfTextEditor.Align.RIGHT, Icons.AutoMirrored.Filled.FormatAlignRight, R.string.tools_edit_align_right),
                Triple(PdfTextEditor.Align.JUSTIFY, Icons.Default.FormatAlignJustify, R.string.tools_edit_align_justify)
            ).forEach { (align, icon, label) ->
                Square(icon, stringResource(label), shown.align == align, on, bordered = false, radio = true) {
                    // Justify only shows on text that runs over several lines, so it turns wrapping on.
                    calls.onChange { it.copy(align = align, wrap = it.wrap || align == PdfTextEditor.Align.JUSTIFY) }
                }
            }
            }
        }
    }
    if (!on) {
        Text(stringResource(R.string.tools_edit_select_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Segment(Icons.AutoMirrored.Filled.WrapText, stringResource(R.string.tools_edit_wrapping), Modifier.weight(1f)) { calls.onSheet(EditorSheet.PARAGRAPH) }
            // A switch with a 48 dp touch area round the pill; the pill grows with large text rather than clipping it.
            val wrapLabel = stringResource(R.string.tools_edit_wrapping)
            Box(
                Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(RoundedCornerShape(14.dp))
                    .toggleable(value = shown.wrap, role = Role.Switch, onValueChange = { on -> calls.onChange { it.copy(wrap = on) } })
                    .semantics { contentDescription = wrapLabel },
                contentAlignment = Alignment.Center
            ) {
                Outlined(Modifier.heightIn(min = 32.dp)) {
                    Text(
                        stringResource(if (shown.wrap) R.string.tools_edit_wrap_auto else R.string.common_off), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }
            }
            // Styles and colours, and the finer typography: icons, to leave the row to the wrapping control.
            IconButton(onClick = { calls.onSheet(EditorSheet.STYLES) }) { Icon(Icons.Default.Palette, contentDescription = stringResource(R.string.tools_edit_styles), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
            IconButton(onClick = { calls.onSheet(EditorSheet.TYPOGRAPHY) }) { Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.tools_edit_sheet_typo), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun InsertTab(state: EditorState, calls: EditorCalls) {
    val on = state.current != null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(stringResource(R.string.tools_edit_add_text), Icons.Default.TextFields, selected = state.adding, modifier = Modifier.weight(1f), onClick = calls.onAddText)
        Tile(stringResource(R.string.tools_edit_duplicate), Icons.Default.ContentCopy, selected = false, enabled = on, modifier = Modifier.weight(1f), onClick = calls.onDuplicate)
        Tile(stringResource(R.string.tools_edit_list_style), Icons.AutoMirrored.Filled.FormatListBulleted, selected = false, enabled = on, modifier = Modifier.weight(1f)) { calls.onSheet(EditorSheet.LISTS) }
    }
    Text(
        stringResource(if (state.adding) R.string.tools_edit_add_hint else R.string.tools_edit_select_hint),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun LayoutTab(state: EditorState, calls: EditorCalls) {
    val on = state.current != null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(stringResource(R.string.tools_edit_sheet_para), Icons.AutoMirrored.Filled.WrapText, selected = false, enabled = on, modifier = Modifier.weight(1f)) { calls.onSheet(EditorSheet.PARAGRAPH) }
        Tile(stringResource(R.string.tools_edit_sheet_lists), Icons.Default.FormatLineSpacing, selected = false, enabled = on, modifier = Modifier.weight(1f)) { calls.onSheet(EditorSheet.LISTS) }
        Tile(stringResource(R.string.tools_edit_sheet_position), Icons.Default.OpenWith, selected = false, enabled = on, modifier = Modifier.weight(1f)) { calls.onSheet(EditorSheet.POSITION) }
    }
    Row(Modifier.alpha(if (on) 1f else 0.42f), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tools_edit_move), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        MoveArrows(enabled = on) { dx, dy -> calls.onChange { it.copy(dx = it.dx + dx, dy = it.dy + dy) } }
    }
}

@Composable
private fun ReviewTab(state: EditorState, calls: EditorCalls) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(stringResource(R.string.tools_edit_find_replace), Icons.Default.FindReplace, selected = false, modifier = Modifier.weight(1f)) { calls.onSheet(EditorSheet.FIND) }
        Tile(
            pluralStringResource(R.plurals.tools_edit_changes, state.edits.size, state.edits.size), Icons.Default.History, selected = false,
            enabled = state.edits.isNotEmpty(), modifier = Modifier.weight(1f)
        ) { calls.onSheet(EditorSheet.CHANGES) }
        Tile(stringResource(R.string.tools_edit_save), Icons.Default.Save, selected = false, enabled = state.edits.isNotEmpty(), modifier = Modifier.weight(1f)) { calls.onSheet(EditorSheet.SAVE) }
    }
    Text(stringResource(R.string.tools_edit_save_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

