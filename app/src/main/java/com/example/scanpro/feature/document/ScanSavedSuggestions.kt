package com.example.scanpro.feature.document

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

internal const val SCAN_SAVED_NAMES_TAG = "scanSavedNames"
internal fun scanSavedNameChipTag(index: Int) = "scanSavedNameChip$index"

/**
 * W4-D: up to three name suggestions under the Name field. One tap hands the name to [onPick]; the caller decides when to
 * show them (never once the user has typed a name of their own). Each chip is one line, at most [MAX_CHIP_WIDTH] wide,
 * in a single row that scrolls sideways.
 */
@Composable
internal fun NameSuggestionChips(suggestions: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    if (suggestions.isEmpty()) return
    val label = stringResource(R.string.r4_names_row_label)
    ChipRow(modifier.testTag(SCAN_SAVED_NAMES_TAG).semantics { contentDescription = label }) {
        suggestions.take(MAX_NAME_SUGGESTIONS).forEachIndexed { index, name ->
            AssistChip(
                onClick = { onPick(name) },
                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.widthIn(max = MAX_CHIP_WIDTH).testTag(scanSavedNameChipTag(index))
            )
        }
    }
}

/** The widest a chip gets; a longer label is cut with an ellipsis, so one long name never fills the row. */
internal val MAX_CHIP_WIDTH = 320.dp

/**
 * One line of chips that scrolls sideways when they are wider than the sheet, so the chips never push Share as PDF further
 * down (three stacked chips took about 140 dp). The end edge fades while more chips lie beyond it.
 */
@Composable
private fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    Row(
        modifier.fillMaxWidth().endFade(scroll.canScrollForward).horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

internal const val MAX_NAME_SUGGESTIONS = 3
