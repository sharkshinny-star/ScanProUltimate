package com.example.scanpro.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ChipColors
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * The app's filter chip (F1049): a full pill on the card colour whose fill glides to the chosen colour. Use it instead of
 * Material's own, which it wraps, so that chips look and move alike everywhere. [border] null leaves the thin line out,
 * for chips that stand straight on a page.
 */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = CircleShape,
    colors: SelectableChipColors? = null,
    border: BorderStroke? = chipLine(selected)
) {
    val scheme = MaterialTheme.colorScheme
    val fill = animateColorAsState(
        if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow,
        if (rememberMotionEnabled()) tween(MotionTokens.SMALL_MS) else snap(), label = "chipFill"
    ).value
    androidx.compose.material3.FilterChip(
        selected = selected, onClick = onClick, label = label, modifier = modifier, enabled = enabled,
        leadingIcon = leadingIcon, trailingIcon = trailingIcon, shape = shape, border = border,
        colors = colors ?: FilterChipDefaults.filterChipColors(containerColor = fill, selectedContainerColor = fill)
    )
}

/** The app's chip for an action, the same pill as [FilterChip]. */
@Composable
fun AssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = CircleShape,
    colors: ChipColors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    border: BorderStroke? = chipLine(selected = false)
) = androidx.compose.material3.AssistChip(
    onClick = onClick, label = label, modifier = modifier, enabled = enabled, leadingIcon = leadingIcon,
    trailingIcon = trailingIcon, shape = shape, colors = colors, border = border
)

@Composable
private fun chipLine(selected: Boolean) = BorderStroke(1.dp, if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant)
