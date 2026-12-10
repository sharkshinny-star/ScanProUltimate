package com.example.scanpro.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/** Windows at least this wide show Files and the open document side by side (UI audit row 16; Material "expanded"). */
const val LIST_DETAIL_DP = 840

internal const val LIST_PANE_TAG = "list_pane"
internal const val DETAIL_PANE_TAG = "detail_pane"
/** The detail pane's start: no document open. */
internal const val PANE_EMPTY = "pane_empty"

/** True for a window at least [LIST_DETAIL_DP] wide: a tablet on its side or a large unfolded phone, never a phone. */
@Composable
fun isListDetailWindow(): Boolean {
    // The app's own window, as for the side rail: split-screen and freeform windows count by their real width.
    val widthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { widthPx.toDp() } >= LIST_DETAIL_DP.dp
}

/**
 * With [twoPane] the list sits on the start side, 40 % of the width kept between 360 and 480 dp (a phone-sized list,
 * which its own tests cover), and [detail] fills the rest. Without it the list fills the screen and [detail] is not
 * composed, as on a phone. The list is composed from the same place either way, so turning a tablet, or a window
 * crossing [LIST_DETAIL_DP], keeps what the list holds (a selection, an open dialog, the tab, the scroll position)
 * instead of building it again.
 */
@Composable
internal fun ListDetailLayout(
    twoPane: Boolean,
    list: @Composable () -> Unit,
    detail: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    // The window's width, as isListDetailWindow reads it; no subcomposition, so a phone's layout work is a Row and a Box.
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    Row(modifier.fillMaxSize()) {
        val listModifier = if (twoPane) Modifier.requiredWidth((windowWidth * 0.4f).coerceIn(360.dp, 480.dp)) else Modifier.weight(1f)
        Box(listModifier.fillMaxHeight().testTag(LIST_PANE_TAG)) { list() }
        if (twoPane) {
            VerticalDivider()
            Box(Modifier.weight(1f).fillMaxHeight().testTag(DETAIL_PANE_TAG)) { detail() }
        }
    }
}

/** The detail pane with no document open yet. */
@Composable
internal fun DocumentPaneEmpty() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
        Text(
            stringResource(R.string.files_pane_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp)
        )
    }
}
