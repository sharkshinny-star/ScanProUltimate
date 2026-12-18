package com.example.scanpro.feature.tools

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.RectangleShape

/** Which part of a group's panel an item is: the heading on top, rows of tools, the last row. */
internal enum class PanelPart { TOP, MIDDLE, BOTTOM }

private val PanelRadius = 24.dp
private val PanelEdgeWidth = 1.dp

/**
 * Layout revamp (2026-11-18): each group of tools sits on one rounded panel, drawn by its list items in turn (heading,
 * rows, last row), so the page reads as a few tidy blocks instead of a wall of separate grey cards.
 *
 * D2 (2026-12-12): in a dark theme the panel is only about 1.08:1 against the page, so it gets the same 1 dp hairline as
 * the document cards and Settings groups. Each part draws only its share of the outline (the top its top and sides, a
 * middle row its sides, the foot its bottom and sides), so the three read as one outlined card with no line between
 * them. A light theme draws exactly what it did before.
 */
@Composable
internal fun Modifier.panel(part: PanelPart): Modifier {
    val shape = when (part) {
        PanelPart.TOP -> RoundedCornerShape(topStart = PanelRadius, topEnd = PanelRadius)
        PanelPart.MIDDLE -> RectangleShape
        PanelPart.BOTTOM -> RoundedCornerShape(bottomStart = PanelRadius, bottomEnd = PanelRadius)
    }
    val filled = this.background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
    val edge = panelEdgeColor(MaterialTheme.colorScheme) ?: return filled
    return filled.drawWithCache {
        val stroke = PanelEdgeWidth.toPx()
        val path = panelEdgePath(part, size.width, size.height, PanelRadius.toPx(), stroke)
        val style = Stroke(width = stroke)
        onDrawBehind { drawPath(path, edge, style = style) }
    }
}

/** The panels' hairline: the document cards' and Settings groups' dark edge, or null in a light theme (none drawn). */
internal fun panelEdgeColor(scheme: ColorScheme): Color? =
    if (scheme.surface.luminance() < 0.5f) scheme.outlineVariant.copy(alpha = 0.6f) else null

/**
 * The share of the panel's outline that [part] draws in a [width] by [height] box: an open path, stroked [stroke] wide
 * along a line [stroke] / 2 inside the box so none of it is clipped. The sides run to the very edge where the part
 * meets the next one, so the parts' lines join without a gap or a cross line.
 */
internal fun panelEdgePath(part: PanelPart, width: Float, height: Float, radius: Float, stroke: Float): Path {
    val inset = stroke / 2f
    val left = inset
    val right = width - inset
    val r = radius.coerceAtMost(minOf(width / 2f, height)).coerceAtLeast(inset)
    return Path().apply {
        when (part) {
            PanelPart.TOP -> {
                moveTo(left, height)
                lineTo(left, r)
                arcTo(Rect(left, inset, 2 * r - inset, 2 * r - inset), 180f, 90f, false)
                lineTo(width - r, inset)
                arcTo(Rect(width - 2 * r + inset, inset, right, 2 * r - inset), 270f, 90f, false)
                lineTo(right, height)
            }
            PanelPart.MIDDLE -> {
                moveTo(left, 0f)
                lineTo(left, height)
                moveTo(right, 0f)
                lineTo(right, height)
            }
            PanelPart.BOTTOM -> {
                val bottom = height - inset
                moveTo(left, 0f)
                lineTo(left, height - r)
                arcTo(Rect(left, height - 2 * r + inset, 2 * r - inset, bottom), 180f, -90f, false)
                lineTo(width - r, bottom)
                arcTo(Rect(width - 2 * r + inset, height - 2 * r + inset, right, bottom), 90f, -90f, false)
                lineTo(right, 0f)
            }
        }
    }
}

/**
 * A group's heading at the top of its panel: its name and a few words on what its tools are for, on one line each.
 * Declutter (2026-11-19): the count badge on every panel went; a folded panel's "Show all (n)" says how many there are.
 */
@Composable
internal fun PanelHeading(text: String, subtitle: String?, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .panel(PanelPart.TOP)
            .padding(start = 16.dp, end = if (trailing != null) 4.dp else 16.dp, top = if (trailing != null) 8.dp else 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
    Column(Modifier.weight(1f)) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    trailing?.invoke()
    }
}

/**
 * The heading of the Advanced group, which is also its switch: folded it is the whole panel (rounded all round), open
 * it is the top of the panel like any other heading.
 */
@Composable
internal fun FoldingPanelHeading(text: String, subtitle: String, open: Boolean, onToggle: () -> Unit) {
    val shape = if (open) RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else RoundedCornerShape(24.dp)
    val action = stringResource(if (open) R.string.tools_advanced_hide else R.string.tools_advanced_show)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClickLabel = action, role = Role.Button, onClick = onToggle)
            .testTag("tools-advanced-toggle")
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = if (open) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(24.dp))
    }
}

/** How many rows of tiles a group shows before its "Show all (n)" (declutter, 2026-11-19). */
internal const val PANEL_ROWS = 2

/** A group folds only when the fold would hide at least this many tiles; one or two are simply shown (U18). */
internal const val FOLD_MIN_HIDDEN = 3

/** The foot of a folded group's panel: "Show all (n)" opens the rest of its tools, "Show fewer" folds them again. */
@Composable
internal fun PanelShowAll(open: Boolean, total: Int, onToggle: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .panel(PanelPart.BOTTOM)
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
    ) {
        TextButton(onClick = onToggle, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(
                if (open) stringResource(R.string.tools_results_show_less) else stringResource(R.string.tools_results_show_all, total),
                style = MaterialTheme.typography.labelLarge
            )
            Spacer(Modifier.width(4.dp))
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

/** A heading on the Tools page, with how many tools it holds (F140). */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier, count: Int? = null) {
    Row(modifier.padding(top = 18.dp, bottom = 10.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 1.dp)
            )
        }
    }
}
