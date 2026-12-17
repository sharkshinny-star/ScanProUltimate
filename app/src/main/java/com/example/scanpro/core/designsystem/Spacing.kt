package com.example.scanpro.core.designsystem

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing tokens (U8, 2026-12-17). A small scale on a 4 dp grid, plus the list-row anatomy Settings is built from, so
 * every row, note and banner shares one text column instead of each page picking its own numbers. Settings uses them
 * first; other screens can move over one at a time.
 */
object Spacing {
    val XSmall: Dp = 4.dp
    val Small: Dp = 8.dp
    val Medium: Dp = 12.dp
    val Large: Dp = 16.dp
    val XLarge: Dp = 20.dp
    val XXLarge: Dp = 24.dp

    /** A list row's inset from its card's edge, both sides. */
    val RowInset: Dp = Large
    /** A plain leading icon in a list row. */
    val RowIcon: Dp = XXLarge
    /** Between a row's leading icon and its text. */
    val RowIconGap: Dp = Large
    /** Where a row's text starts, measured from its card's edge: inset, icon, gap (56 dp). Notes and banners use it too. */
    val RowTextStart: Dp = RowInset + RowIcon + RowIconGap
    /** A row's top and bottom padding. */
    val RowVertical: Dp = Medium
    /** Between groups (cards) on a page. */
    val GroupGap: Dp = XLarge
    /** Between a group's heading and its card. */
    val HeadingGap: Dp = Small
}
