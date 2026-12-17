package com.example.scanpro.feature.tools

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.pressTilt
import androidx.compose.foundation.layout.Box
import com.example.scanpro.core.ui.cardTitleLines

/**
 * A tool as a card (F140): its icon, its name and one line on what it does. Pressing it shrinks it a touch, so a tap
 * feels answered at once; a long press pins or unpins it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolCard(
    tool: PdfToolCard,
    pinned: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
    /** Three or more to a row: the icon and the name, centred. What the tool does is still read out and searchable. */
    compact: Boolean = false
) {
    val name = stringResource(tool.title)
    val description = TOOL_DESCRIPTIONS[tool.id]?.let { stringResource(it) }
    val pinLabel = stringResource(if (pinned) R.string.tools_unpin_action else R.string.tools_pin_action)
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            // Tilts towards the finger and springs back, like a physical tile (F197).
            .pressTilt(interaction)
            .clip(RoundedCornerShape(16.dp))
            // On the group's panel a tile has no box of its own, wide or compact (declutter, 2026-11-19: the wide card's
            // own surface made a card inside a card).
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = name,
                onClick = onClick,
                onLongClickLabel = pinLabel,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onTogglePin() }
            )
            .semantics {
                // Read once, name then what it does (the texts below are covered by this).
                contentDescription = if (description != null) "$name. $description" else name
                customActions = listOf(CustomAccessibilityAction(pinLabel) { onTogglePin(); true })
            }
            // Compact tiles are about 99 dp wide at 360 dp: 2 dp each side leaves the labels about 95 dp, enough for the
            // longer Indian-language words that broke in the middle at 8 dp.
            .padding(horizontal = if (compact) 2.dp else 8.dp, vertical = 12.dp),
        horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start
    ) {
        if (compact) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                IconTile(tool.icon, tool.tone, size = 48.dp, corner = 15.dp, iconSize = 24.dp)
                if (pinned) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.TopEnd).size(14.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            // The short label (U18), in a slot of exactly two lines: every tile in a row is as tall as its neighbours
            // whether its label takes one line or two, and a label that needs a third is caught by the render test
            // (ToolsLandingLanguagesTest) instead of being cut off here.
            Text(
                stringResource(tool.label),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(TOOL_LABEL_TAG)
            )
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            IconTile(tool.icon, tool.tone, size = 42.dp, corner = 13.dp, iconSize = 22.dp)
            Spacer(Modifier.weight(1f))
            if (tool.beta) BetaBadge()
            if (pinned) {
                Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        // One line at most; the whole line is still read out (see the semantics above). From 150 % text the line held
        // only a word or two ("Combine …"), so it is left out there and the tool's name stands alone (design review).
        if (description != null && LocalDensity.current.fontScale < TILE_DESCRIPTION_MAX_FONT_SCALE) {
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A tool on a panel of its own, the full width: icon, name, what it does. A long press pins or unpins it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WideToolRow(tool: PdfToolCard, pinned: Boolean, onClick: () -> Unit, onTogglePin: () -> Unit) {
    val name = stringResource(tool.title)
    val description = TOOL_DESCRIPTIONS[tool.id]?.let { stringResource(it) }
    val pinLabel = stringResource(if (pinned) R.string.tools_unpin_action else R.string.tools_pin_action)
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            // Match the compact tool tiles: the wide row responds to touch with the same gentle physical tilt.
            .pressTilt(interaction)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f), shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = name,
                onClick = onClick,
                onLongClickLabel = pinLabel,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onTogglePin() }
            )
            .semantics {
                contentDescription = if (description != null) "$name. $description" else name
                customActions = listOf(CustomAccessibilityAction(pinLabel) { onTogglePin(); true })
            }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(tool.icon, tool.tone, size = 48.dp, corner = 15.dp, iconSize = 24.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (pinned) Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
    }
}

/** Test tag of the short label under a compact tile. */
internal const val TOOL_LABEL_TAG = "tool-label"

/** One row of cards, all as tall as the tallest, so a name that wraps doesn't leave its neighbour short. */
@Composable
internal fun ToolCardRow(
    tools: List<PdfToolCard>,
    perRow: Int,
    memory: ToolsMemory,
    onLaunch: (PdfToolCard) -> Unit,
    last: Boolean = true,
    /** Names the group in each tile's test tag ("most-used-merge"), since a tool can have a tile in two groups. */
    group: String = "tile"
) {
    Row(
        Modifier
            .fillMaxWidth()
            .panel(if (last) PanelPart.BOTTOM else PanelPart.MIDDLE)
            .padding(horizontal = 8.dp)
            .padding(bottom = if (last) 12.dp else 8.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tools.forEach { tool ->
            ToolCard(
                tool = tool,
                pinned = memory.isPinned(tool.id),
                onClick = { memory.used(tool.id); onLaunch(tool) },
                onTogglePin = { memory.togglePin(tool.id) },
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("$group-${tool.id}"),
                compact = perRow >= 3
            )
        }
        // A short last row keeps its cards the same width as the rows above.
        repeat(perRow - tools.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** A pill for the quick-access strip: one tap runs the tool again; a long press pins or unpins it. */
@Composable
internal fun QuickToolChip(tool: PdfToolCard, pinned: Boolean, onClick: () -> Unit, onTogglePin: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val pinLabel = stringResource(if (pinned) R.string.tools_unpin_action else R.string.tools_pin_action)
    val name = stringResource(tool.title)
    Row(
        Modifier
            .testTag("recent-${tool.id}")
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = name,
                onClick = onClick,
                onLongClickLabel = pinLabel,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onTogglePin() }
            )
            .semantics { customActions = listOf(CustomAccessibilityAction(pinLabel) { onTogglePin(); true }) }
            .padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(tool.icon, tool.tone, size = 32.dp, corner = 16.dp, iconSize = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        if (pinned) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
internal fun SearchResultRow(hit: SearchHit, onClick: () -> Unit) {
    val name = stringResource(hit.tool.title)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(role = Role.Button, onClickLabel = name, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(hit.tool.icon, hit.tool.tone, size = 40.dp, corner = 12.dp, iconSize = 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                TOOL_DESCRIPTIONS[hit.tool.id]?.let { stringResource(it) } ?: stringResource(hit.sectionTitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = cardTitleLines(),
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Font scale from which a tool tile shows its name only (its description is still read out). */
internal const val TILE_DESCRIPTION_MAX_FONT_SCALE = 1.5f
