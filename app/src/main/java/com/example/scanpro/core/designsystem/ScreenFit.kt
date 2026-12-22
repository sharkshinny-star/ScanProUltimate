package com.example.scanpro.core.designsystem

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
