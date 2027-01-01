package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.feature.tools.edit.fontOf
import com.example.scanpro.feature.tools.edit.familyName
import com.example.scanpro.feature.tools.edit.FAMILIES
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatLineSpacing
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Remove
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.DocAlign

internal const val DOC_FORMAT_BAR_TAG = "doc_format_bar"
internal const val DOC_DONE_TAG = "doc_format_done"
internal const val DOC_SIZE_FIELD_TAG = "doc_format_size_field"

/** The colours the bar offers, besides the block's own: black, dark grey, red, blue and green (0xRRGGBB). */
internal val DOC_PALETTE = listOf(
    0x000000 to R.string.doc_fmt_colour_black, 0x444444 to R.string.doc_fmt_colour_grey, 0xC62828 to R.string.doc_fmt_colour_red,
    0x1565C0 to R.string.doc_fmt_colour_blue, 0x2E7D32 to R.string.doc_fmt_colour_green
)

/** Which button's choices the bar shows in place of its everyday buttons. */
private enum class Choices { FONT, COLOUR, ALIGN, LIST, PARAGRAPH, SPACING }

private val TARGET = 48.dp
private val SIZE_VALUE = 48.dp

/**
 * The formatting bar (R4, plan §3): shown only while a block is being typed in, right above the keyboard (the screen keeps
 * it there; the bar adds no padding of its own). One row 48 dp high, never taller at large text sizes, whose buttons are
 * all on screen at 360 dp without scrolling: Bold, Italic, Underline, font and size, colour, alignment, list and Done. Every
 * target is 48 dp square, so where they do not all fit some are grouped rather than made smaller: font and size are one button
 * that opens minus, value, plus and the fonts, and on a narrow phone alignment and lists share one. Line spacing and indent are a button
 * among the choices of alignment (F1052). A group's choices take the bar's place
 * (not a menu in a window of its own, which would close the keyboard).
 */
@Composable
internal fun DocFormatBar(
    state: FormatState, ownColour: Int?, onOp: (FormatOp) -> Unit, ownStyles: List<RunStyle> = emptyList(),
    /** Typing is over: the keyboard goes, the text stays. */
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    /** Identifies the block being edited so switching blocks resets any open size input. */
    blockKey: Any = Unit,
    /** Called just before the bar's size field borrows focus from the document text field. */
    onBorrowFocus: () -> Unit = {},
    /** Called when the size field finishes; when true, focus and selection return to the block. */
    onReleaseFocus: (restore: Boolean) -> Unit = {},
    /** Opens the Insert sheet (F1036); null where nothing can be put in (text selected over several blocks). */
    onInsert: (() -> Unit)? = null
) {
    var choices by remember { mutableStateOf<Choices?>(null) }
    var editingSize by remember(blockKey) { mutableStateOf(false) }
    val sizeField = remember(blockKey) { TextFieldState() }
    var sizeInitial by remember(blockKey) { mutableStateOf("") }
    // Cancel an in-progress size edit if the size changes externally (for instance via Undo/Redo).
    LaunchedEffect(state.size) {
        if (editingSize) { editingSize = false; onReleaseFocus(false) }
    }

    fun startSizeEdit() {
        onBorrowFocus()
        val initial = sizeWords(state.size)
        sizeInitial = initial
        sizeField.edit { replace(0, length, initial); selection = TextRange(0, initial.length) }
        editingSize = true
    }

    fun commitSizeEdit(returnFocus: Boolean) {
        if (!editingSize) return
        editingSize = false
        val text = sizeField.text.toString()
        val typed = parseTypedSize(text)
        if (typed != null && text != sizeInitial) onOp(FormatOp.SizeTo(typed))
        onReleaseFocus(returnFocus)
    }

    fun stepSizeFromBar(delta: Float) {
        if (editingSize) {
            val base = parseTypedSize(sizeField.text.toString()) ?: state.size
            editingSize = false
            val target = (base + delta).coerceIn(RichFormat.MIN_SIZE, RichFormat.MAX_SIZE)
            if (target != state.size) onOp(FormatOp.SizeTo(target))
            onReleaseFocus(true)
        } else {
            onOp(FormatOp.SizeBy(delta))
        }
    }

    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().requiredHeight(TARGET).testTag(DOC_FORMAT_BAR_TAG)) {
            // Room for minus, value and plus on the bar itself; and for alignment and lists as two buttons.
            val more = if (onInsert != null) 1 else 0
            val sizeInline = maxWidth >= TARGET * (10 + more) + SIZE_VALUE
            val listApart = maxWidth >= TARGET * (8 + more)
            // With Insert on it, the bar of a narrow phone has Underline with the font's choices.
            val underlineApart = maxWidth >= TARGET * (7 + more)
            val pick: (FormatOp) -> Unit = { commitSizeEdit(returnFocus = true); choices = null; onOp(it) }
            val runOp: (FormatOp) -> Unit = { commitSizeEdit(returnFocus = true); onOp(it) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Outside the row that scrolls: the fonts are longer than a phone is wide, and the way back must not scroll off.
                if (choices != null) Press(Icons.AutoMirrored.Filled.KeyboardArrowLeft, R.string.doc_fmt_other_buttons, true) {
                    commitSizeEdit(returnFocus = true)
                    choices = null
                }
                // Scrolls only on a screen narrower than any phone's (a split window): Done stays in place.
                Row(
                    Modifier.weight(1f).horizontalScroll(remember(choices) { ScrollState(0) }).widthIn(min = if (choices == null) this@BoxWithConstraints.maxWidth - TARGET else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (choices == null) Arrangement.SpaceBetween else Arrangement.Start
                ) {
                    when (choices) {
                        null -> {
                            Toggle(Icons.Default.FormatBold, R.string.doc_fmt_bold, state.bold) { runOp(FormatOp.Bold) }
                            Toggle(Icons.Default.FormatItalic, R.string.doc_fmt_italic, state.italic) { runOp(FormatOp.Italic) }
                            if (underlineApart) Toggle(Icons.Default.FormatUnderlined, R.string.doc_fmt_underline, state.underline) { runOp(FormatOp.Underline) }
                            FontButton(state, withSize = !sizeInline) { commitSizeEdit(returnFocus = true); choices = Choices.FONT }
                            if (sizeInline) SizeSteps(
                                state.size, editingSize, sizeField,
                                onStartEdit = ::startSizeEdit,
                                onCommitEdit = { commitSizeEdit(returnFocus = true) },
                                onFocusLost = { commitSizeEdit(returnFocus = false) },
                                onStep = ::stepSizeFromBar
                            )
                            ColourButton(state.colour) { commitSizeEdit(returnFocus = true); choices = Choices.COLOUR }
                            val align = alignIcon(state.align)
                            if (listApart) {
                                Press(align, R.string.doc_fmt_align, true) { commitSizeEdit(returnFocus = true); choices = Choices.ALIGN }
                                Press(
                                    if (state.list == ListStyle.NUMBER) Icons.Default.FormatListNumbered else Icons.Default.FormatListBulleted,
                                    R.string.doc_fmt_list, true, on = state.list == ListStyle.BULLET || state.list == ListStyle.NUMBER
                                ) { commitSizeEdit(returnFocus = true); choices = Choices.LIST }
                            } else Press(align, R.string.doc_fmt_paragraph, true) { commitSizeEdit(returnFocus = true); choices = Choices.PARAGRAPH }
                            if (onInsert != null) Press(Icons.Default.AddCircleOutline, R.string.doc_insert, true) { commitSizeEdit(returnFocus = true); onInsert() }
                        }
                        Choices.FONT -> {
                            if (!underlineApart) Toggle(Icons.Default.FormatUnderlined, R.string.doc_fmt_underline, state.underline) { runOp(FormatOp.Underline) }
                            if (!sizeInline) SizeSteps(
                                state.size, editingSize, sizeField,
                                onStartEdit = ::startSizeEdit,
                                onCommitEdit = { commitSizeEdit(returnFocus = true) },
                                onFocusLost = { commitSizeEdit(returnFocus = false) },
                                onStep = ::stepSizeFromBar
                            )
                            // Stays open, as the size steps do, so fonts can be compared on the page.
                            FontChoices(state.family) { commitSizeEdit(returnFocus = true); onOp(FormatOp.Font(it, ownStyles)) }
                        }
                        Choices.COLOUR -> ColourChoices(state.colour, ownColour) { pick(FormatOp.Colour(it)) }
                        Choices.ALIGN -> {
                            AlignChoices(state.align) { pick(FormatOp.Align(it)) }
                            SpacingButton(state) { commitSizeEdit(returnFocus = true); choices = Choices.SPACING }
                        }
                        Choices.LIST -> ListChoices(state.list) { pick(FormatOp.ListOf(it)) }
                        Choices.PARAGRAPH -> {
                            AlignChoices(state.align) { pick(FormatOp.Align(it)) }
                            ListChoices(state.list) { pick(FormatOp.ListOf(it)) }
                            SpacingButton(state) { commitSizeEdit(returnFocus = true); choices = Choices.SPACING }
                        }
                        // Stays open, as the size steps do: an indent is often several steps, and spacings are compared on the page.
                        Choices.SPACING -> {
                            Press(Icons.AutoMirrored.Filled.FormatIndentDecrease, R.string.doc_fmt_indent_less, state.indentLess) { runOp(FormatOp.Indent(false)) }
                            Press(Icons.AutoMirrored.Filled.FormatIndentIncrease, R.string.doc_fmt_indent_more, state.indentMore) { runOp(FormatOp.Indent(true)) }
                            SpacingChoices(state.spacing, state.spaced) { runOp(FormatOp.Spacing(it)) }
                        }
                    }
                }
                // While choices are open they need the width of a narrow phone; Back or a choice brings Done back.
                if (choices == null || this@BoxWithConstraints.maxWidth >= TARGET * 8) DoneButton { commitSizeEdit(returnFocus = false); onDone() }
            }
        }
    }
}

private fun alignIcon(align: DocAlign?): ImageVector = when (align) {
    DocAlign.CENTRE -> Icons.Default.FormatAlignCenter
    DocAlign.RIGHT -> Icons.Default.FormatAlignRight
    DocAlign.JUSTIFY -> Icons.Default.FormatAlignJustify
    else -> Icons.Default.FormatAlignLeft
}

@Composable
private fun AlignChoices(now: DocAlign?, onPick: (DocAlign) -> Unit) {
    for ((align, text) in listOf(
        DocAlign.LEFT to R.string.doc_fmt_align_left, DocAlign.CENTRE to R.string.doc_fmt_align_centre,
        DocAlign.RIGHT to R.string.doc_fmt_align_right, DocAlign.JUSTIFY to R.string.doc_fmt_align_justify
    )) Toggle(alignIcon(align), text, now == align) { onPick(align) }
}

@Composable
private fun ListChoices(now: ListStyle?, onPick: (ListStyle) -> Unit) {
    Toggle(Icons.Default.FormatListBulleted, R.string.doc_fmt_bullets, now == ListStyle.BULLET) { onPick(ListStyle.BULLET) }
    Toggle(Icons.Default.FormatListNumbered, R.string.doc_fmt_numbers, now == ListStyle.NUMBER) { onPick(ListStyle.NUMBER) }
}

@Composable
private fun SpacingButton(state: FormatState, onClick: () -> Unit) = Press(Icons.Default.FormatLineSpacing, R.string.doc_fmt_spacing, state.spaced, onClick = onClick)

/** The line spacings by their numbers, as a word processor names them: 1, 1.15, 1.5, 2. */
@Composable
private fun SpacingChoices(now: Float?, enabled: Boolean, onPick: (Float) -> Unit) {
    for (times in RichFormat.SPACINGS) {
        val on = times == now
        val number = if (times % 1f == 0f) times.toInt().toString() else times.toString()
        val spoken = stringResource(R.string.doc_fmt_spacing_value, number)
        Box(
            Modifier.size(TARGET).clip(RoundedCornerShape(12.dp)).selectable(on, enabled, role = Role.RadioButton) { onPick(times) }
                .semantics { contentDescription = spoken },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(40.dp).background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                // Capped, so the longest stays on one line inside its 48 dp at large text sizes. (Said with its name above.)
                Text(
                    number, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge.cappedFontScale(1.15f), maxLines = 1, softWrap = false,
                    color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

private fun sizeWords(size: Float) = if (size % 1f == 0f) size.toInt().toString() else "%.1f".format(size)

private fun parseTypedSize(text: String): Float? =
    text.replace(',', '.').toFloatOrNull()?.coerceIn(RichFormat.MIN_SIZE, RichFormat.MAX_SIZE)

private fun filterSizeInput(raw: String): String {
    var dot = false
    val out = StringBuilder(raw.length)
    for (c in raw) {
        when {
            c in '0'..'9' -> out.append(c)
            (c == '.' || c == ',') && !dot -> { dot = true; out.append('.') }
        }
    }
    return if (out.length > 5) out.substring(0, 5) else out.toString()
}

@Composable
private fun SizeSteps(
    size: Float,
    editing: Boolean,
    field: TextFieldState,
    onStartEdit: () -> Unit,
    onCommitEdit: () -> Unit,
    onFocusLost: () -> Unit,
    onStep: (Float) -> Unit
) {
    val shownSize = if (editing) parseTypedSize(field.text.toString()) ?: size else size
    Press(Icons.Default.Remove, R.string.doc_fmt_size_down, shownSize > RichFormat.MIN_SIZE) { onStep(-1f) }
    val spoken = stringResource(R.string.doc_fmt_size_value, sizeWords(size))
    if (editing) {
        val requester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        var hasFocus by remember { mutableStateOf(false) }
        var hadFocus by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            runCatching { requester.requestFocus() }
            keyboard?.show()
        }
        LaunchedEffect(hasFocus) {
            if (hadFocus && !hasFocus) onFocusLost()
        }
        Box(
            Modifier.requiredHeight(TARGET).widthIn(min = SIZE_VALUE).padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .requiredHeight(36.dp)
                    .widthIn(min = 44.dp, max = 60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicTextField(
                    state = field,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    inputTransformation = InputTransformation {
                        val filtered = filterSizeInput(toString())
                        if (filtered != toString()) replace(0, length, filtered)
                    },
                    textStyle = MaterialTheme.typography.labelLarge.cappedFontScale().copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    onKeyboardAction = { onCommitEdit() },
                    modifier = Modifier
                        .widthIn(min = 32.dp, max = 48.dp)
                        .focusRequester(requester)
                        .onFocusChanged {
                            hasFocus = it.hasFocus
                            if (it.hasFocus) hadFocus = true
                        }
                        .semantics { contentDescription = spoken }
                        .testTag(DOC_SIZE_FIELD_TAG)
                )
            }
        }
    } else {
        Box(
            Modifier
                .requiredHeight(TARGET)
                .widthIn(min = SIZE_VALUE)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onStartEdit)
                .semantics { contentDescription = spoken }
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .requiredHeight(36.dp)
                    .widthIn(min = 44.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(sizeWords(size), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1, softWrap = false)
            }
        }
    }
    Press(Icons.Default.Add, R.string.doc_fmt_size_up, shownSize < RichFormat.MAX_SIZE) { onStep(1f) }
}

/** The font (a sample in it) and, [withSize], the size, in a frame that says it can be tapped; opens their choices. */
@Composable
private fun FontButton(state: FormatState, withSize: Boolean, onClick: () -> Unit) {
    val spoken = if (withSize) stringResource(R.string.doc_fmt_font_size, familyName(state.family), sizeWords(state.size))
    else stringResource(R.string.doc_fmt_font_value, familyName(state.family))
    Box(
        Modifier.size(TARGET).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.size(width = 42.dp, height = 40.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            // Capped, so the two lines stay inside the frame at large text sizes.
            val line = MaterialTheme.typography.labelMedium.cappedFontScale(1f).copy(lineHeight = TextUnit.Unspecified)
            Text("Aa", style = line, fontFamily = fontOf(state.family), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            if (withSize) Text(sizeWords(state.size), style = line, maxLines = 1, softWrap = false)
        }
    }
}

/** Every font by name, each written in itself, the PDF's own first; the row scrolls sideways. */
@Composable
private fun FontChoices(now: PdfTextEditor.Family, onPick: (PdfTextEditor.Family) -> Unit) {
    for (family in FAMILIES) {
        val on = family == now
        Box(
            Modifier.requiredHeight(TARGET).widthIn(min = TARGET).clip(RoundedCornerShape(12.dp))
                .selectable(on, role = Role.RadioButton) { onPick(family) }.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.requiredHeight(36.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    familyName(family), style = MaterialTheme.typography.labelLarge.cappedFontScale(), fontFamily = fontOf(family), maxLines = 1, softWrap = false,
                    color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** A button that is on or off: on, it is filled as well as tinted. */
@Composable
private fun Toggle(icon: ImageVector, description: Int, on: Boolean, onClick: () -> Unit) {
    val text = stringResource(description)
    Box(
        Modifier.size(TARGET).clip(RoundedCornerShape(12.dp)).toggleable(on, role = Role.Checkbox) { onClick() }
            .semantics { contentDescription = text; selected = on },
        contentAlignment = Alignment.Center
    ) { BarIcon(icon, on) }
}

@Composable
private fun BarIcon(icon: ImageVector, on: Boolean) {
    Box(
        Modifier.size(40.dp).background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun Press(icon: ImageVector, description: Int, enabled: Boolean, on: Boolean = false, onClick: () -> Unit) {
    val text = stringResource(description)
    IconButton(onClick, Modifier.size(TARGET).semantics { contentDescription = text }, enabled = enabled) {
        if (enabled) BarIcon(icon, on) else Icon(icon, contentDescription = null)
    }
}

/** Ends typing: filled in the primary colour, always in the same place at the bar's end. */
@Composable
private fun DoneButton(onClick: () -> Unit) {
    val text = stringResource(R.string.common_done)
    IconButton(onClick, Modifier.size(TARGET).testTag(DOC_DONE_TAG).semantics { contentDescription = text }) {
        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

/** The colour button: a dot in the current colour. */
@Composable
private fun ColourButton(current: Int, onClick: () -> Unit) {
    val label = stringResource(R.string.doc_fmt_colour)
    IconButton(onClick, Modifier.size(TARGET).semantics { contentDescription = label }) {
        Box(Modifier.size(24.dp).background(Color(0xFF000000.toInt() or current), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
    }
}

/** The palette plus the block's own colour. */
@Composable
private fun ColourChoices(current: Int, ownColour: Int?, onPick: (Int) -> Unit) {
    val entries = DOC_PALETTE.map { it.first to stringResource(it.second) } +
        listOfNotNull(ownColour?.takeIf { c -> DOC_PALETTE.none { it.first == c } }?.let { it to stringResource(R.string.doc_fmt_colour_original) })
    for ((rgb, name) in entries) {
        IconButton({ onPick(rgb) }, Modifier.size(TARGET).semantics { contentDescription = name; selected = rgb == current }) {
            Box(Modifier.size(28.dp).background(Color(0xFF000000.toInt() or rgb), CircleShape).border(if (rgb == current) 3.dp else 1.dp, if (rgb == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape))
        }
    }
}
