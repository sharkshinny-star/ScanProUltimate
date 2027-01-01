package com.example.scanpro.feature.tools

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import com.example.scanpro.core.designsystem.softLift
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

/**
 * Layout revamp (2026-11-18): each group of tools sits on one rounded panel, drawn by its list items in turn (heading,
 * rows, last row), so the page reads as a few tidy blocks instead of a wall of separate grey cards.
 *
 * F1049: no outline (the D2 hairline went with the new dark greys). In a light theme the panel has the cards' soft shadow:
 * each part draws the shadow of the whole panel, cut off where the next part begins, so no seam shows between them.
 */
@Composable
internal fun Modifier.panel(part: PanelPart): Modifier {
    val fill = MaterialTheme.colorScheme.surfaceContainerLow
    return drawWithContent {
        val room = PanelShadowRoom.toPx()
        clipRect(
            -room, if (part == PanelPart.TOP) -room else 0f, size.width + room, if (part == PanelPart.BOTTOM) size.height + room else size.height
        ) { this@drawWithContent.drawContent() }
    }.softLift(PanelOutline(part)).background(fill, panelShape(part))
}

private val PanelShadowRoom = 32.dp

/** The corners [part] has of its own. */
internal fun panelShape(part: PanelPart): Shape = when (part) {
    PanelPart.TOP -> RoundedCornerShape(topStart = PanelRadius, topEnd = PanelRadius)
    PanelPart.MIDDLE -> RectangleShape
    PanelPart.BOTTOM -> RoundedCornerShape(bottomStart = PanelRadius, bottomEnd = PanelRadius)
}

/** The whole panel as seen from [part]: it runs on past the sides where other parts join, so the shadow does too. */
private data class PanelOutline(val part: PanelPart) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val on = PanelShadowRoom.toPx() * 2
        Outline.Rounded(
            RoundRect(
                0f, if (part == PanelPart.TOP) 0f else -on, size.width, size.height + if (part == PanelPart.BOTTOM) 0f else on,
                CornerRadius(PanelRadius.toPx())
            )
        )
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
    val shape = if (open) panelShape(PanelPart.TOP) else RoundedCornerShape(PanelRadius)
    val action = stringResource(if (open) R.string.tools_advanced_hide else R.string.tools_advanced_show)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .then(
                if (open) Modifier.panel(PanelPart.TOP)
                else Modifier.softLift(shape).background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
            )
            .clip(shape)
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
