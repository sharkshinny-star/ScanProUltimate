package com.example.scanpro.feature.tools.edit

import com.example.scanpro.core.designsystem.barTonalElevation
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Subscript
import androidx.compose.material.icons.filled.Superscript
import androidx.compose.material.icons.filled.TextFormat
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.core.designsystem.MainButton
import com.example.scanpro.core.text.takeWhole

// ---- the sheets -----------------------------------------------------------------------------------------------

/** The sheet [state] has open, over a dimmed editor; a tap on the dimmed part closes it. */
@Composable
internal fun EditorSheets(state: EditorState, calls: EditorCalls) {
    val sheet = state.sheet ?: return
    val close = { calls.onSheet(null) }
    val edit = state.current
    // A sheet that changes the selection has nothing to show without one.
    if (edit == null && sheet !in setOf(EditorSheet.FIND, EditorSheet.CHANGES, EditorSheet.SAVE)) {
        LaunchedEffect(sheet) { close() }
        return
    }
    val apply: (PdfTextEditor.Edit) -> Unit = { draft -> calls.onChange { draft }; close() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close)
        )
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 24.dp, tonalElevation = barTonalElevation(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * 0.8f).imePadding()
                // Taps on the sheet itself must not fall through to the dimmed part and close it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        ) {
            CompositionLocalProvider(LocalOwnLetterSpacing provides state.ownLetterSpacing) {
            when (sheet) {
                EditorSheet.TEXT -> TextSheet(edit!!, close, calls.onSetText, calls.onTyped)
                EditorSheet.FONT -> FontSheet(edit!!, state.originalColour, close, apply)
                EditorSheet.PARAGRAPH -> ParagraphSheet(edit!!, close, apply)
                EditorSheet.COLOUR -> ColourSheet(edit!!, state.originalColour, close, apply)
                EditorSheet.TYPOGRAPHY -> TypographySheet(edit!!, state.originalColour, close, apply)
                EditorSheet.LISTS -> ListsSheet(edit!!, close, apply)
                EditorSheet.POSITION -> PositionSheet(edit!!, state.selectedBox, close, apply)
                EditorSheet.ACTIONS -> ActionsSheet(close, calls)
                EditorSheet.STYLES -> StylesSheet(edit!!, state.originalColour, close, apply)
                EditorSheet.FIND -> FindSheet(close, calls.onReplaceAll)
                EditorSheet.CHANGES -> ChangesSheet(state, close, calls)
                EditorSheet.SAVE -> SaveSheet(state, close, calls.onSave)
            }
            }
        }
    }
}

/** A sheet's frame: handle, title with a line under it, a close button, the controls, and one wide button. */
@Composable
private fun SheetFrame(
    title: String, subtitle: String?, onClose: () -> Unit, action: String?, onAction: () -> Unit,
    actionEnabled: Boolean = true, content: @Composable () -> Unit
) {
    Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 14.dp)) {
        Box(Modifier.padding(top = 8.dp, bottom = 8.dp).size(40.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant).align(Alignment.CenterHorizontally))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close), modifier = Modifier.size(18.dp))
                }
            }
        }
        Column(
            Modifier.weight(1f, fill = false).padding(top = 12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) { content() }
        if (action != null) {
            MainButton(onClick = onAction, enabled = actionEnabled, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Text(action)
            }
        }
    }
}

/** The words of the selection (or of new text): typed in a field, with line breaks where Enter is pressed. */
@Composable
private fun TextSheet(edit: PdfTextEditor.Edit, onClose: () -> Unit, onSetText: (String) -> Unit, onTyped: (String?) -> Unit) {
    var text by rememberSaveable(edit.page, edit.index, edit.id, edit.joined.size) { mutableStateOf(edit.text) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Back keeps the words typed so far, as Apply does; the close button leaves them out.
    val typed = text != edit.text && (!edit.isNew || text.isNotBlank())
    BackHandler { if (typed) onSetText(text) else onClose() }
    // Kept with the work as they are typed, so the app closing does not lose them.
    val tell by rememberUpdatedState(onTyped)
    LaunchedEffect(text, typed) { tell(text.takeIf { typed }) }
    DisposableEffect(Unit) { onDispose { tell(null) } }
    SheetFrame(
        stringResource(if (edit.isNew && edit.text.isEmpty()) R.string.tools_edit_new_title else R.string.tools_edit_dialog_title), null, onClose,
        action = stringResource(R.string.common_apply), onAction = { onSetText(text) },
        // Apply has something to do: words that differ from those there now (new text also needs some words).
        actionEnabled = typed
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.takeWhole(2000) },
            label = { Text(stringResource(R.string.tools_edit_text_label)) },
            minLines = 2,
            maxLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().focusRequester(focus)
        )
    }
}

/** Screen 02: the font family (each shown in its own face), the size and the style. */
@Composable
private fun FontSheet(current: PdfTextEditor.Edit, originalColour: Int, onClose: () -> Unit, onApply: (PdfTextEditor.Edit) -> Unit) {
    var draft by rememberSaveable(current.page, current.index, current.id, stateSaver = EditSaver) { mutableStateOf(current) }
    SheetFrame(stringResource(R.string.tools_edit_sheet_font), stringResource(R.string.tools_edit_sheet_font_sub), onClose, stringResource(R.string.tools_edit_apply_font), { onApply(draft) }) {
        Label(stringResource(R.string.tools_edit_font))
        Outlined(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                FAMILIES.forEach { family ->
                    val chosen = draft.family == family
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { draft = draft.copy(family = family) }
                            .background(if (chosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            familyName(family), fontFamily = fontOf(family), fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f)
                        )
                        Text("Aa " + stringResource(R.string.tools_edit_preview), fontFamily = fontOf(family), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent)
                    }
                }
            }
        }
        Label(stringResource(R.string.tools_edit_size))
        Stepper(
            stringResource(R.string.tools_edit_size_value, number(draft.size)), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            minusLabel = stringResource(R.string.tools_edit_smaller), plusLabel = stringResource(R.string.tools_edit_larger),
            onMinus = { draft = draft.copy(size = stepSize(draft.size, up = false)) }, onPlus = { draft = draft.copy(size = stepSize(draft.size, up = true)) }
        )
        Label(stringResource(R.string.tools_edit_style))
        StyleTiles(draft) { draft = it }
        Sample(draft, originalColour)
    }
}

/** Screen 03: how the text is lined up and whether long lines wrap, with the room around its paragraphs. */
@Composable
private fun ParagraphSheet(current: PdfTextEditor.Edit, onClose: () -> Unit, onApply: (PdfTextEditor.Edit) -> Unit) {
    var draft by rememberSaveable(current.page, current.index, current.id, stateSaver = EditSaver) { mutableStateOf(current) }
    SheetFrame(stringResource(R.string.tools_edit_sheet_para), stringResource(R.string.tools_edit_sheet_para_sub), onClose, stringResource(R.string.tools_edit_apply_layout), { onApply(draft) }) {
        Label(stringResource(R.string.tools_edit_alignment))
        AlignTiles(draft) { draft = it }
        Label(stringResource(R.string.tools_edit_wrapping))
        WrapSwitches(draft) { draft = it }
        Label(stringResource(R.string.tools_edit_para_spacing))
        SpacingSteppers(draft) { draft = it }
    }
}

/** Screen 04: the text's colour, from the theme's or typed as a hex code, with a sample. */
@Composable
private fun ColourSheet(current: PdfTextEditor.Edit, originalColour: Int, onClose: () -> Unit, onApply: (PdfTextEditor.Edit) -> Unit) {
    var draft by rememberSaveable(current.page, current.index, current.id, stateSaver = EditSaver) { mutableStateOf(current) }
    SheetFrame(stringResource(R.string.tools_edit_sheet_colour), stringResource(R.string.tools_edit_sheet_colour_sub), onClose, stringResource(R.string.tools_edit_apply_colour), { onApply(draft) }) {
        Sample(draft, originalColour)
        Label(stringResource(R.string.tools_edit_theme_colours))
        ColourGrid(draft.colour, originalColour) { draft = draft.copy(colour = it) }
        Label(stringResource(R.string.tools_edit_custom_colour))
        HexField(draft.colour ?: originalColour) { draft = draft.copy(colour = it) }
    }
}

/** Screen 05: the finer points: style, room between letters, highlight, small raised or lowered text, capitals. */
@Composable
private fun TypographySheet(current: PdfTextEditor.Edit, originalColour: Int, onClose: () -> Unit, onApply: (PdfTextEditor.Edit) -> Unit) {
    var draft by rememberSaveable(current.page, current.index, current.id, stateSaver = EditSaver) { mutableStateOf(current) }
    SheetFrame(stringResource(R.string.tools_edit_sheet_typo), stringResource(R.string.tools_edit_sheet_typo_sub), onClose, stringResource(R.string.tools_edit_apply_typo), { onApply(draft) }) {
        Sample(draft, originalColour)
        Label(stringResource(R.string.tools_edit_font) + " · " + stringResource(R.string.tools_edit_size))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Outlined(Modifier.weight(1f).heightIn(min = 48.dp).clickable {
                draft = draft.copy(family = FAMILIES[(FAMILIES.indexOf(draft.family) + 1) % FAMILIES.size])
            }) {
                Text(familyName(draft.family), fontFamily = fontOf(draft.family), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 14.dp))
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Stepper(
                stringResource(R.string.tools_edit_size_value, number(draft.size)), modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                minusLabel = stringResource(R.string.tools_edit_smaller), plusLabel = stringResource(R.string.tools_edit_larger),
                onMinus = { draft = draft.copy(size = stepSize(draft.size, up = false)) }, onPlus = { draft = draft.copy(size = stepSize(draft.size, up = true)) }
            )
        }
        Label(stringResource(R.string.tools_edit_style))
        StyleTiles(draft) { draft = it }
        Label(stringResource(R.string.tools_edit_char_spacing))
        Stepper(
            stringResource(R.string.tools_edit_size_value, number(draft.letterSpacing)), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            onMinus = { draft = draft.copy(letterSpacing = (draft.letterSpacing - 0.5f).coerceAtLeast(-2f)) },
            onPlus = { draft = draft.copy(letterSpacing = (draft.letterSpacing + 0.5f).coerceAtMost(12f)) }
        )
        Label(stringResource(R.string.tools_edit_effects))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(stringResource(R.string.tools_edit_highlight), Icons.Default.Highlight, draft.highlight != null, Modifier.weight(1f)) {
                draft = draft.copy(highlight = if (draft.highlight == null) HIGHLIGHT_COLOURS.first() else null)
            }
            Tile(stringResource(R.string.tools_edit_subscript), Icons.Default.Subscript, draft.script == PdfTextEditor.Script.SUB, Modifier.weight(1f)) {
                draft = draft.copy(script = if (draft.script == PdfTextEditor.Script.SUB) PdfTextEditor.Script.NONE else PdfTextEditor.Script.SUB)
            }
            Tile(stringResource(R.string.tools_edit_superscript), Icons.Default.Superscript, draft.script == PdfTextEditor.Script.SUPER, Modifier.weight(1f)) {
                draft = draft.copy(script = if (draft.script == PdfTextEditor.Script.SUPER) PdfTextEditor.Script.NONE else PdfTextEditor.Script.SUPER)
            }
        }
        Label(stringResource(R.string.tools_edit_case))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(stringResource(R.string.tools_edit_case_sentence), null, false, Modifier.weight(1f), glyph = "Aa") { draft = draft.copy(text = sentenceCase(draft.text)) }
            Tile(stringResource(R.string.tools_edit_case_upper), null, false, Modifier.weight(1f), glyph = "AA") { draft = draft.copy(text = draft.text.uppercase()) }
            Tile(stringResource(R.string.tools_edit_case_lower), null, false, Modifier.weight(1f), glyph = "aa") { draft = draft.copy(text = draft.text.lowercase()) }
        }
    }
}

/** Screen 06: alignment, list markers, the room between lines, indents and the room between paragraphs. */
@Composable
private fun ListsSheet(current: PdfTextEditor.Edit, onClose: () -> Unit, onApply: (PdfTextEditor.Edit) -> Unit) {
    var draft by rememberSaveable(current.page, current.index, current.id, stateSaver = EditSaver) { mutableStateOf(current) }
    SheetFrame(stringResource(R.string.tools_edit_sheet_lists), stringResource(R.string.tools_edit_sheet_lists_sub), onClose, stringResource(R.string.tools_edit_apply_para), { onApply(draft) }) {
        Label(stringResource(R.string.tools_edit_alignment))
        AlignTiles(draft) { draft = it }
        Label(stringResource(R.string.tools_edit_list_style))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(PdfTextEditor.ListStyle.BULLET, Icons.AutoMirrored.Filled.FormatListBulleted, R.string.tools_edit_bullets),
                Triple(PdfTextEditor.ListStyle.NUMBER, Icons.Default.FormatListNumbered, R.string.tools_edit_numbered),
                Triple(PdfTextEditor.ListStyle.CHECK, Icons.Default.Checklist, R.string.tools_edit_checklist)
            ).forEach { (style, icon, label) ->
                // A second tap on the chosen marker takes it off again.
                Tile(stringResource(label), icon, draft.list == style, Modifier.weight(1f)) {
                    draft = draft.copy(list = if (draft.list == style) PdfTextEditor.ListStyle.NONE else style)
                }
            }
        }
        Label(stringResource(R.string.tools_edit_line_spacing))
        Stepper(
            stringResource(R.string.tools_edit_times, number(draft.lineSpacing)), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), lead = stringResource(R.string.tools_edit_line_height),
            onMinus = { draft = draft.copy(lineSpacing = (draft.lineSpacing - 0.1f).coerceAtLeast(0.8f).let { Math.round(it * 10f) / 10f }) },
            onPlus = { draft = draft.copy(lineSpacing = (draft.lineSpacing + 0.1f).coerceAtMost(3f).let { Math.round(it * 10f) / 10f }) }
        )
        Label(stringResource(R.string.tools_edit_indentation))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stepper(
                stringResource(R.string.tools_edit_size_value, number(draft.indentLeft)), modifier = Modifier.weight(1f).heightIn(min = 54.dp), lead = stringResource(R.string.tools_edit_indent_left), stacked = true,
                onMinus = { draft = draft.copy(indentLeft = (draft.indentLeft - 6f).coerceAtLeast(0f)) }, onPlus = { draft = draft.copy(indentLeft = (draft.indentLeft + 6f).coerceAtMost(144f)) }
            )
            Stepper(
                stringResource(R.string.tools_edit_size_value, number(draft.indentRight)), modifier = Modifier.weight(1f).heightIn(min = 54.dp), lead = stringResource(R.string.tools_edit_indent_right), stacked = true,
                onMinus = { draft = draft.copy(indentRight = (draft.indentRight - 6f).coerceAtLeast(0f)) }, onPlus = { draft = draft.copy(indentRight = (draft.indentRight + 6f).coerceAtMost(144f)) }
            )
        }
        Label(stringResource(R.string.tools_edit_para_spacing))
        SpacingSteppers(draft) { draft = it }
    }
}

/** Screen 07: how the text flows (wrapping, and whether the lines under it move) and exactly where it sits. */
@Composable
private fun PositionSheet(current: PdfTextEditor.Edit, box: PageBox?, onClose: () -> Unit, onApply: (PdfTextEditor.Edit) -> Unit) {
    var draft by rememberSaveable(current.page, current.index, current.id, stateSaver = EditSaver) { mutableStateOf(current) }
    SheetFrame(stringResource(R.string.tools_edit_sheet_position), stringResource(R.string.tools_edit_sheet_position_sub), onClose, stringResource(R.string.tools_edit_apply_wrap), { onApply(draft) }) {
        Label(stringResource(R.string.tools_edit_wrapping))
        WrapSwitches(draft) { draft = it }
        Label(stringResource(R.string.tools_edit_precise))
        // Where the box's top-left corner is on the page, in points; the steppers move it a point at a time.
        val x = (box?.left ?: draft.x) + (draft.dx - current.dx)
        val y = (box?.top ?: draft.y) + (draft.dy - current.dy)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stepper(
                stringResource(R.string.tools_edit_size_value, number(Math.round(x * 10f) / 10f)), modifier = Modifier.weight(1f).heightIn(min = 54.dp), lead = stringResource(R.string.tools_edit_pos_x), stacked = true,
                minusLabel = stringResource(R.string.tools_edit_move_left), plusLabel = stringResource(R.string.tools_edit_move_right),
                onMinus = { draft = draft.copy(dx = draft.dx - 1f) }, onPlus = { draft = draft.copy(dx = draft.dx + 1f) }
            )
            Stepper(
                stringResource(R.string.tools_edit_size_value, number(Math.round(y * 10f) / 10f)), modifier = Modifier.weight(1f).heightIn(min = 54.dp), lead = stringResource(R.string.tools_edit_pos_y), stacked = true,
                minusLabel = stringResource(R.string.tools_edit_move_up), plusLabel = stringResource(R.string.tools_edit_move_down),
                onMinus = { draft = draft.copy(dy = draft.dy - 1f) }, onPlus = { draft = draft.copy(dy = draft.dy + 1f) }
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tools_edit_move), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            MoveArrows(enabled = true, step = 5f) { dx, dy -> draft = draft.copy(dx = draft.dx + dx, dy = draft.dy + dy) }
        }
    }
}

/** Screen 08: everything that can be done with the selection. */
@Composable
private fun ActionsSheet(onClose: () -> Unit, calls: EditorCalls) {
    SheetFrame(stringResource(R.string.tools_edit_sheet_actions), stringResource(R.string.tools_edit_sheet_actions_sub), onClose, stringResource(R.string.tools_edit_edit_selected), { calls.onSheet(EditorSheet.TEXT) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(stringResource(R.string.tools_edit_dialog_title), Icons.Default.Edit, true, Modifier.weight(1f)) { calls.onSheet(EditorSheet.TEXT) }
            Tile(stringResource(R.string.tools_edit_format), Icons.Default.TextFormat, false, Modifier.weight(1f)) { calls.onSheet(EditorSheet.FONT) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(stringResource(R.string.tools_edit_duplicate), Icons.Default.ContentCopy, false, Modifier.weight(1f)) { calls.onDuplicate(); onClose() }
            Tile(stringResource(R.string.tools_edit_move), Icons.Default.OpenWith, false, Modifier.weight(1f)) { calls.onSheet(EditorSheet.POSITION) }
            Tile(stringResource(R.string.tools_edit_delete), Icons.Default.Delete, false, Modifier.weight(1f), tint = MaterialTheme.colorScheme.error) { calls.onDelete(); onClose() }
        }
        // The whole paragraph the line is in, as one block that wraps again when its words change (PLAN-edit-2).
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(stringResource(R.string.tools_edit_paragraph_block), Icons.AutoMirrored.Filled.WrapText, false, Modifier.weight(1f).testTag("edit_paragraph")) { calls.onEditParagraph() }
        }
    }
}

/** Screen 09: ready-made styles, colours for the words and for a marker behind them. */
@Composable
private fun StylesSheet(current: PdfTextEditor.Edit, originalColour: Int, onClose: () -> Unit, onApply: (PdfTextEditor.Edit) -> Unit) {
    var draft by rememberSaveable(current.page, current.index, current.id, stateSaver = EditSaver) { mutableStateOf(current) }
    SheetFrame(stringResource(R.string.tools_edit_sheet_styles), stringResource(R.string.tools_edit_sheet_styles_sub), onClose, stringResource(R.string.tools_edit_apply_style), { onApply(draft) }) {
        Label(stringResource(R.string.tools_edit_quick_styles))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Triple("Aa", R.string.tools_edit_style_body, 11f), Triple("H1", R.string.tools_edit_style_h1, 20f), Triple("H2", R.string.tools_edit_style_h2, 15f)).forEach { (glyph, label, size) ->
                val heading = glyph != "Aa"
                Tile(stringResource(label), null, draft.size == size && draft.bold == heading, Modifier.weight(1f), glyph = glyph) {
                    draft = draft.copy(size = size, bold = heading, italic = false)
                }
            }
        }
        Label(stringResource(R.string.tools_edit_theme_colours))
        ColourGrid(draft.colour, originalColour) { draft = draft.copy(colour = it) }
        Label(stringResource(R.string.tools_edit_highlight_colour))
        // 4 dp gaps keep all six targets at least 48 dp wide on a 360 dp phone.
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            HIGHLIGHT_COLOURS.forEach { colour ->
                Swatch(
                    Color(0xFF000000.toInt() or colour),
                    draft.highlight == colour,
                    Modifier.weight(1f),
                    RoundedCornerShape(10.dp),
                    description = colourName(colour, HIGHLIGHT_COLOURS, HIGHLIGHT_COLOUR_NAMES)
                ) { draft = draft.copy(highlight = colour) }
            }
            val none = stringResource(R.string.tools_edit_none)
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected = draft.highlight == null, role = Role.RadioButton) { draft = draft.copy(highlight = null) }
                    .semantics { contentDescription = none },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (draft.highlight == null) 2.dp else 1.dp, if (draft.highlight == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Label(stringResource(R.string.tools_edit_custom_colour))
        HexField(draft.colour ?: originalColour) { draft = draft.copy(colour = it) }
        Sample(draft, originalColour)
    }
}

/** Find and replace: the words to look for, what to put in their place, everywhere in the PDF. */
@Composable
private fun FindSheet(onClose: () -> Unit, onReplaceAll: (String, String, Boolean) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var replacement by rememberSaveable { mutableStateOf("") }
    var matchCase by rememberSaveable { mutableStateOf(false) }
    SheetFrame(
        stringResource(R.string.tools_edit_find_replace), stringResource(R.string.tools_edit_find_hint), onClose,
        stringResource(R.string.tools_edit_replace_all), { onReplaceAll(query, replacement, matchCase) }, actionEnabled = query.isNotEmpty() && query != replacement
    ) {
        OutlinedTextField(query, { query = it.replace('\n', ' ').takeWhole(200) }, singleLine = true, label = { Text(stringResource(R.string.tools_edit_find_label)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(replacement, { replacement = it.replace('\n', ' ').takeWhole(200) }, singleLine = true, label = { Text(stringResource(R.string.tools_edit_replace_label)) }, modifier = Modifier.fillMaxWidth())
        FilterChip(selected = matchCase, onClick = { matchCase = !matchCase }, label = { Text(stringResource(R.string.tools_edit_match_case)) })
    }
}

/** The changes made so far, page by page: a tap goes to its page, the cross takes it back. */
@Composable
private fun ChangesSheet(state: EditorState, onClose: () -> Unit, calls: EditorCalls) {
    SheetFrame(
        stringResource(R.string.tools_edit_changes_title), pluralStringResource(R.plurals.tools_edit_changes, state.edits.size, state.edits.size), onClose,
        stringResource(R.string.common_done), onClose
    ) {
        state.edits.sortedWith(compareBy({ it.page }, { it.index }, { it.id })).forEach { edit ->
            val old = state.before[edit.target].orEmpty()
            val kind = when {
                edit.isNew -> stringResource(R.string.tools_edit_change_added)
                edit.text.isEmpty() -> stringResource(R.string.tools_edit_change_deleted)
                else -> null
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { calls.onOpenChange(edit) }
            ) {
                Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            listOfNotNull(stringResource(R.string.tools_edit_change_page, edit.page + 1), kind).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (old.isNotEmpty()) Text(
                            old, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (edit.text.isNotEmpty()) Text(edit.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { calls.onRemoveChange(edit) }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.tools_edit_change_remove)) }
                }
            }
        }
    }
}

/** The Save name as typed: on one line, 80 characters at most, never cut in the middle of an emoji. */
internal fun typedSaveName(typed: String): String = typed.replace('\n', ' ').takeWhole(80)

/** Save: the new PDF's name, and a reminder that the original stays as it is. */
@Composable
private fun SaveSheet(state: EditorState, onClose: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(state.suggestedName) }
    SheetFrame(
        stringResource(R.string.tools_edit_save_title), pluralStringResource(R.plurals.tools_edit_changes, state.edits.size, state.edits.size), onClose,
        stringResource(R.string.tools_edit_save), { onSave(name.trim()) }, actionEnabled = name.isNotBlank() && state.edits.isNotEmpty()
    ) {
        OutlinedTextField(
            value = name, onValueChange = { name = typedSaveName(it) }, singleLine = true,
            label = { Text(stringResource(R.string.tools_edit_save_name)) }, suffix = { Text(".pdf") }, modifier = Modifier.fillMaxWidth()
        )
        Text(stringResource(R.string.tools_edit_save_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
