package com.example.scanpro.feature.tools.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.InkColourPickerDialog
import com.example.scanpro.core.designsystem.OwnColours
import com.example.scanpro.core.designsystem.RainbowBrush
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation

/** One button of the small bar beside a selected mark, in dp; the bar is as wide as its buttons. */
internal const val MARK_BAR_BUTTON = 48

/** What the small bar beside the selected mark can do. */
internal class MarkActions(
    val onDelete: () -> Unit,
    val onColour: (Int) -> Unit,
    val onDuplicate: () -> Unit,
    val onEditText: () -> Unit
)

/**
 * Where the bar goes, as its top left corner: above the mark [mark], below it when there is no room, else at the top of
 * the page area; always whole inside [areaW] x [areaH]. [gap] keeps it off the mark's handles. All pixels.
 */
internal fun markBarPlace(mark: Rect, barW: Float, barH: Float, gap: Float, areaW: Float, areaH: Float): IntOffset {
    val x = (mark.center.x - barW / 2f).coerceIn(0f, (areaW - barW).coerceAtLeast(0f))
    val above = mark.top - gap - barH
    val below = mark.bottom + gap
    val y = when {
        above >= 0f -> above
        below + barH <= areaH -> below
        else -> 0f
    }
    return IntOffset(x.toInt(), y.coerceAtMost((areaH - barH).coerceAtLeast(0f)).toInt())
}

/** How many buttons [mark] gets; [onWords]: it sits on words and has no copy. */
internal fun markBarButtons(mark: PageAnnotation, onWords: Boolean): Int =
    2 + (if (onWords) 0 else 1) + (if (mark.kind == Kind.NOTE || mark.kind == Kind.TEXTBOX) 1 else 0)

/** The selected mark's own small bar: its text, its colour, a copy of it, and Delete. */
@Composable
internal fun MarkBar(mark: PageAnnotation, onWords: Boolean, actions: MarkActions, place: IntOffset) {
    var colours by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 4.dp,
        modifier = Modifier.offset { place }.wrapContentWidth().requiredHeight(MARK_BAR_BUTTON.dp).testTag("annotate_mark_bar")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (mark.kind == Kind.NOTE || mark.kind == Kind.TEXTBOX) {
                IconButton(onClick = actions.onEditText, modifier = Modifier.requiredSize(MARK_BAR_BUTTON.dp).testTag("annotate_edit_text")) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(if (mark.kind == Kind.TEXTBOX) R.string.ep2_annot_textbox_edit else R.string.annotate_note_edit))
                }
            }
            Box {
                IconButton(onClick = { colours = true }, modifier = Modifier.requiredSize(MARK_BAR_BUTTON.dp).testTag("annotate_mark_colour")) {
                    val label = stringResource(R.string.annotate_colour_now, annotateColourName(mark.colour))
                    Box(Modifier.semantics { contentDescription = label }) { ColourDot(mark.colour, chosen = false) }
                }
                ColourMenu(colours, OwnColours.kindFor(mark.kind), mark.colour, onDismiss = { colours = false }, onColour = actions.onColour)
            }
            if (!onWords) {
                IconButton(onClick = actions.onDuplicate, modifier = Modifier.requiredSize(MARK_BAR_BUTTON.dp).testTag("annotate_duplicate")) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.tools_edit_duplicate))
                }
            }
            IconButton(onClick = actions.onDelete, modifier = Modifier.requiredSize(MARK_BAR_BUTTON.dp).testTag("annotate_delete")) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.common_delete))
            }
        }
    }
}

/** Highlighter colours are kept apart from the ones made for pens and shapes, as in the viewer. */
internal fun OwnColours.kindFor(kind: Kind?): String = if (kind == Kind.HIGHLIGHT) HIGHLIGHTER else PEN

/** The colours in a small menu, four to a row, so all of them show whatever the phone's width. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColourMenu(open: Boolean, kind: String, shown: Int, onDismiss: () -> Unit, onColour: (Int) -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        FlowRow(Modifier.padding(horizontal = 8.dp).widthIn(max = 192.dp).testTag("annotate_colour_menu"), maxItemsInEachRow = 4) {
            ColourChoices(kind, shown) { onDismiss(); onColour(it) }
        }
    }
}

/** The ready colours, the ones the user made, and the palette for any other; 48 dp each. [kind]: see [OwnColours]. */
@Composable
internal fun ColourChoices(kind: String, shown: Int, onColour: (Int) -> Unit) {
    val context = LocalContext.current
    var own by remember(kind) { mutableStateOf(OwnColours.read(context, kind)) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val any = stringResource(R.string.doc_ink_custom)
    if (picking) {
        InkColourPickerDialog(
            initial = Color(shown),
            onDismiss = { picking = false },
            onPick = {
                picking = false
                val colour = it.toArgb()
                if (colour !in ANNOTATE_COLOURS) own = OwnColours.add(context, kind, colour)
                onColour(colour)
            }
        )
    }
    for (colour in ANNOTATE_COLOURS + own.filter { it !in ANNOTATE_COLOURS }) {
        Choice(colour == shown, annotateColourName(colour), CircleShape, fill = false, { onColour(colour) }) { ColourDot(colour, colour == shown) }
    }
    Box(
        Modifier.requiredSize(48.dp).clip(CircleShape).clickable(role = Role.Button) { picking = true }
            .semantics { contentDescription = any }.testTag("annotate_any_colour"),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.requiredSize(24.dp).background(RainbowBrush, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.requiredSize(16.dp))
        }
    }
}
