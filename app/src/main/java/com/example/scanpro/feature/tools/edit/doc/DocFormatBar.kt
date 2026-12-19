package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.DocAlign

internal const val DOC_FORMAT_BAR_TAG = "doc_format_bar"

/** The colours the bar offers, besides the block's own: black, dark grey, red, blue and green (0xRRGGBB). */
internal val DOC_PALETTE = listOf(
    0x000000 to R.string.doc_fmt_colour_black, 0x444444 to R.string.doc_fmt_colour_grey, 0xC62828 to R.string.doc_fmt_colour_red,
    0x1565C0 to R.string.doc_fmt_colour_blue, 0x2E7D32 to R.string.doc_fmt_colour_green
)

/**
 * The formatting bar (R4, plan §3): shown only while a block is being typed in, above the keyboard. One row 48 dp high that
 * scrolls sideways, so it is never taller at large text sizes: Bold, Italic, Underline, size - / value / +, colour, the four
 * alignments, bullets and numbers. Each button is 48 dp square, has a description and says whether it is on.
 */
@Composable
internal fun DocFormatBar(state: FormatState, ownColour: Int?, onOp: (FormatOp) -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().imePadding(), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().requiredHeight(48.dp).horizontalScroll(rememberScrollState()).testTag(DOC_FORMAT_BAR_TAG),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Toggle(Icons.Default.FormatBold, R.string.doc_fmt_bold, state.bold) { onOp(FormatOp.Bold) }
            Toggle(Icons.Default.FormatItalic, R.string.doc_fmt_italic, state.italic) { onOp(FormatOp.Italic) }
            Toggle(Icons.Default.FormatUnderlined, R.string.doc_fmt_underline, state.underline) { onOp(FormatOp.Underline) }
            Press(Icons.Default.Remove, R.string.doc_fmt_size_down, state.size > RichFormat.MIN_SIZE) { onOp(FormatOp.SizeBy(-1f)) }
            val size = state.size.let { if (it % 1f == 0f) it.toInt().toString() else "%.1f".format(it) }
            val sizeText = stringResource(R.string.doc_fmt_size_value, size)
            Box(Modifier.requiredHeight(48.dp).requiredWidthIn(min = 36.dp).semantics { contentDescription = sizeText }, contentAlignment = Alignment.Center) {
                Text(size, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            Press(Icons.Default.Add, R.string.doc_fmt_size_up, state.size < RichFormat.MAX_SIZE) { onOp(FormatOp.SizeBy(1f)) }
            ColourButton(state.colour, ownColour) { onOp(FormatOp.Colour(it)) }
            Toggle(Icons.Default.FormatAlignLeft, R.string.doc_fmt_align_left, state.align == DocAlign.LEFT) { onOp(FormatOp.Align(DocAlign.LEFT)) }
            Toggle(Icons.Default.FormatAlignCenter, R.string.doc_fmt_align_centre, state.align == DocAlign.CENTRE) { onOp(FormatOp.Align(DocAlign.CENTRE)) }
            Toggle(Icons.Default.FormatAlignRight, R.string.doc_fmt_align_right, state.align == DocAlign.RIGHT) { onOp(FormatOp.Align(DocAlign.RIGHT)) }
            Toggle(Icons.Default.FormatAlignJustify, R.string.doc_fmt_align_justify, state.align == DocAlign.JUSTIFY) { onOp(FormatOp.Align(DocAlign.JUSTIFY)) }
            Toggle(Icons.Default.FormatListBulleted, R.string.doc_fmt_bullets, state.list == ListStyle.BULLET) { onOp(FormatOp.ListOf(ListStyle.BULLET)) }
            Toggle(Icons.Default.FormatListNumbered, R.string.doc_fmt_numbers, state.list == ListStyle.NUMBER) { onOp(FormatOp.ListOf(ListStyle.NUMBER)) }
        }
    }
}

@Composable
private fun Toggle(icon: ImageVector, description: Int, on: Boolean, onClick: () -> Unit) {
    val text = stringResource(description)
    IconToggleButton(on, { onClick() }, Modifier.size(48.dp).semantics { selected = on }) {
        Icon(icon, contentDescription = text, tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Press(icon: ImageVector, description: Int, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp), enabled = enabled) { Icon(icon, contentDescription = stringResource(description)) }
}

/** The colour button: a dot in the current colour; its menu is the palette plus the block's own colour. */
@Composable
private fun ColourButton(current: Int, ownColour: Int?, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.doc_fmt_colour)
    Box {
        IconButton({ open = true }, Modifier.size(48.dp).semantics { contentDescription = label }) {
            Box(Modifier.size(24.dp).background(Color(0xFF000000.toInt() or current), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
        }
        DropdownMenu(open, { open = false }) {
            val entries = DOC_PALETTE.map { it.first to stringResource(it.second) } +
                listOfNotNull(ownColour?.takeIf { c -> DOC_PALETTE.none { it.first == c } }?.let { it to stringResource(R.string.doc_fmt_colour_original) })
            Row {
                for ((rgb, name) in entries) {
                    IconButton({ open = false; onPick(rgb) }, Modifier.size(48.dp).semantics { contentDescription = name; selected = rgb == current }) {
                        Box(Modifier.size(28.dp).background(Color(0xFF000000.toInt() or rgb), CircleShape).border(if (rgb == current) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                    }
                }
            }
        }
    }
}
