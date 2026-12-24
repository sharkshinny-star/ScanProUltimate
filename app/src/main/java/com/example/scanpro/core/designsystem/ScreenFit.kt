package com.example.scanpro.core.designsystem

import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** As wide as a page of rows, choices or fields gets on a tablet; wider, the eye loses the line. */
val PAGE_MAX_WIDTH = 720.dp

/**
 * Takes the whole width on offer up to [max], and stands in the middle of it when there is more. Use this and not
 * `fillMaxWidth().widthIn(max = …)`: once the width is filled, `widthIn` has nothing left to say and the page runs from
 * edge to edge on a tablet.
 */
fun Modifier.centredWidth(max: Dp = PAGE_MAX_WIDTH): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/**
 * For a bar at the foot of a full-screen window: clear of the navigation bar, wherever it stands, and of a camera
 * cut-out at the side of a phone lying on its side. Counted once: what is used here is used up for what lies inside.
 */
@Composable
fun Modifier.bottomBarPadding(): Modifier =
    windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))

/** The same at the sides only, for a bar at the top that already clears the status bar by itself. */
@Composable
fun Modifier.sideBarsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))

/** Whether text is so large that a control beside it should stand under it instead. */
@Composable
fun isLargeText(): Boolean = LocalDensity.current.fontScale > 1.3f

/**
 * The narrowest window that has room for a panel of controls beside the picture. Not wider: an older 568 x 320 dp phone
 * on its side can report 520 dp, because the navigation bar at its side is left out.
 */
private const val SIDE_PANEL_MIN_WINDOW_DP = 520

/**
 * Whether the controls go beside the picture instead of under it. Being wider than tall is not enough: so is a small
 * split-screen window 360 dp wide, where the panel would leave the picture next to nothing.
 */
internal fun sidePanelFits(landscape: Boolean, widthDp: Int): Boolean = landscape && widthDp >= SIDE_PANEL_MIN_WINDOW_DP

/** The same for the window this is drawn in. */
@Composable
internal fun sidePanelFits(): Boolean = LocalConfiguration.current.let {
    sidePanelFits(it.orientation == Configuration.ORIENTATION_LANDSCAPE, it.screenWidthDp)
}
