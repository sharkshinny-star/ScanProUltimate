package com.example.scanpro.core.designsystem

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
