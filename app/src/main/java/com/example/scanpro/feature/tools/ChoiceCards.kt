package com.example.scanpro.feature.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/**
 * A1 of the app-wide UX plan: one look for choices. Selection is shown by the fill and a heavier outline alone (no
 * tick, no radio dot), labels wrap to two lines, and every card is at least 48 dp tall.
 */
internal data class ChoiceOption<T>(
    val value: T,
    val label: String,
    /** One line saying what choosing it means ("About 1.2 MB per page"). Shown under the label in vertical cards and in sheets. */
    val example: String? = null,
    val enabled: Boolean = true,
    /** Why it cannot be chosen, shown under the option when [enabled] is false. */
    val disabledReason: String? = null
)

/** Side-by-side pills read badly with four or more options or with large text, so those switch to vertical cards. */
internal fun choiceUsesCards(optionCount: Int, fontScale: Float): Boolean = optionCount >= 4 || fontScale > 1.15f

@Composable
private fun choiceFill(selected: Boolean) = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow

@Composable
internal fun ChoiceSurface(selected: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier, description: String? = null, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = choiceFill(selected),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        content = content
    )
}

/**
 * A single choice. Side by side as equal pills for two or three short options at normal text size; as a column of
 * option cards (with each option's [ChoiceOption.example]) at four or more options or when text is larger than 115 %.
 */
@Composable
internal fun <T> ChoiceCards(
    options: List<ChoiceOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    /** Always the vertical cards, so each option's one-line example shows at normal text size too. */
    showExamples: Boolean = false
) {
    if (showExamples || choiceUsesCards(options.size, LocalDensity.current.fontScale)) {
        Column(modifier.fillMaxWidth().widthIn(max = 560.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option -> ChoiceOptionCard(option, option.value == selected, onSelect) }
        }
    } else {
        Row(modifier.fillMaxWidth().widthIn(max = 560.dp).height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                ChoiceSurface(option.value == selected, option.enabled, { onSelect(option.value) }, Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(
                            option.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                            fontWeight = if (option.value == selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun <T> ChoiceOptionCard(option: ChoiceOption<T>, selected: Boolean, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    ChoiceSurface(selected, option.enabled, { onSelect(option.value) }, modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
            val alpha = if (option.enabled) 1f else 0.38f
            Text(
                option.label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
            )
            val line = if (!option.enabled && option.disabledReason != null) option.disabledReason else option.example
            if (!line.isNullOrBlank()) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * A pick-one list in a bottom sheet: the title and the question on top, a close X in the corner, one card per option
 * with a one-line example. Tapping an option selects it and closes the sheet (no Cancel, no OK).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> ChoiceSheet(
    title: String,
    options: List<ChoiceOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    question: String? = null
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(top = 8.dp).semantics { heading() }
                )
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) }
            }
            if (!question.isNullOrBlank()) {
                Text(question, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    ChoiceOptionCard(option, option.value == selected, { onSelect(it); onDismiss() })
                }
            }
        }
    }
}

/** A paper size with its real dimensions; [widthMm] and [heightMm] are null for "Auto" and "Free". */
internal data class PageSizeOption<T>(val value: T, val label: String, val widthMm: Int? = null, val heightMm: Int? = null)

/** Page sizes as page-shaped mini cards with their size ("A4", "210 × 297 mm"); two to a row when text is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> PageSizeCards(options: List<PageSizeOption<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val perRow = if (LocalDensity.current.fontScale > 1.15f) 2 else 4
    FlowRow(
        modifier.fillMaxWidth().widthIn(max = 560.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = perRow
    ) {
        options.forEach { option ->
            val isSelected = option.value == selected
            ChoiceSurface(isSelected, true, { onSelect(option.value) }, Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.padding(8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val w = option.widthMm
                    val h = option.heightMm
                    val ratio = if (w != null && h != null) w.toFloat() / h else 0.77f
                    Box(
                        Modifier
                            .height(44.dp)
                            .aspectRatio(ratio)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline), RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(option.label, style = MaterialTheme.typography.labelLarge, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (w != null && h != null) {
                        Text(stringResource(R.string.choice_page_dimensions, w, h), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}
