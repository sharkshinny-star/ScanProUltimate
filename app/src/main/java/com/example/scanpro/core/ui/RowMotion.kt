package com.example.scanpro.core.ui

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.scanpro.core.designsystem.rememberMotionEnabled

/**
 * A list row that slides into its new place when a neighbour is deleted, moved, restored or re-sorted, and fades in and
 * out itself. Nothing at all when the phone's "Remove animations" is on (animator duration scale 0): the rows then jump.
 */
@Composable
fun LazyItemScope.rowMotion(): Modifier = if (rememberMotionEnabled()) Modifier.animateItem() else Modifier

/** [rowMotion] for a tile in a lazy grid. */
@Composable
fun LazyGridItemScope.rowMotion(): Modifier = if (rememberMotionEnabled()) Modifier.animateItem() else Modifier
