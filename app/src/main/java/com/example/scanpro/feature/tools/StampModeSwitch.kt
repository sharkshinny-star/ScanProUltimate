package com.example.scanpro.feature.tools

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

internal const val STAMP_MODE_SWITCH_TAG = "stamp_mode_switch"

/**
 * The switch at the top of the merged Stamp & watermark tool: "On a page" (a stamp or picture placed on the page shown,
 * page by page) or "Every page" (one mark on every page or a range). Both halves show it, so one tap changes half.
 */
@Composable
internal fun StampModeSwitch(mode: StampMode, onMode: (StampMode) -> Unit, modifier: Modifier = Modifier) {
    ChoiceCards(
        listOf(
            ChoiceOption(StampMode.ON_PAGE, stringResource(R.string.stamp_mode_on_page)),
            ChoiceOption(StampMode.EVERY_PAGE, stringResource(R.string.stamp_mode_every_page))
        ),
        mode,
        onMode,
        modifier.padding(vertical = 4.dp).testTag(STAMP_MODE_SWITCH_TAG)
    )
}
