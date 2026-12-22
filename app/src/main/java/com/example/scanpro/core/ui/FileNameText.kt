package com.example.scanpro.core.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

/** How much of the end of a name is kept when it does not fit: enough for "_protected" or " (2) copy". */
private const val NAME_TAIL = 12

/**
 * [name] cut in the middle to about [fits] characters. Tools add to the end of a name ("_protected", "_signed"), so with
 * the end cut off two files made from one looked the same in a list.
 */
internal fun cutInTheMiddle(name: String, fits: Int): String {
    if (name.length <= fits) return name
    val tail = minOf(NAME_TAIL, fits / 2).coerceAtLeast(1)
    val head = (fits - tail - 1).coerceAtLeast(1)
    // Never through the middle of a character made of two units (an emoji).
    val from = (name.length - tail).let { if (it > 0 && name[it].isLowSurrogate()) it + 1 else it }
    val to = if (name[head - 1].isHighSurrogate()) head - 1 else head
    return name.take(to).trimEnd() + "\u2026" + name.substring(from).trimStart()
}

/** A file's name on up to [maxLines] lines; one that is too long loses its middle, not its end. Read out in full. */
@Composable
internal fun FileNameText(name: String, style: TextStyle, maxLines: Int, modifier: Modifier = Modifier) {
    // Compose cuts the middle of one line only, so for more lines the shorter text is worked out from what was laid out.
    var shown by remember(name, style, maxLines) { mutableStateOf(name) }
    var layout by remember(name, style, maxLines) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        shown,
        style = style,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { laid ->
            layout = laid
            if (laid.hasVisualOverflow && shown.length > 4) {
                val visible = laid.getLineEnd(laid.lineCount - 1, visibleEnd = true)
                shown = cutInTheMiddle(name, minOf(visible, shown.length) - 2)
            }
        },
        modifier = modifier.clearAndSetSemantics {
            text = AnnotatedString(name)
            // Where each letter stands, for TalkBack: only while the name is shown whole, or the places would not match it.
            if (shown == name) getTextLayoutResult { out -> layout?.let(out::add) ?: false }
        }
    )
}
