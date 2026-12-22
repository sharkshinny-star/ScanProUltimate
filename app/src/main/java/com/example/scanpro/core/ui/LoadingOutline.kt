package com.example.scanpro.core.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.designsystem.scenes.rememberDelayedVisibility

// Loading outlines: where the content has a known shape (a list of file rows, a grid of cards, a page thumbnail), grey
// rounded blocks of that shape stand in for it while it really loads, in place of a bare spinner. They add no delay:
// they go the moment the data is there, and a load shorter than OUTLINE_DELAY_MS never shows them (no flash).

/** A load must last this long before its outline is drawn. */
const val OUTLINE_DELAY_MS = 150L

/** How strongly the blocks of the enclosing [LoadingOutline] are drawn right now: 1 when nothing pulses. */
private val LocalOutlinePulse = compositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }

/**
 * True once [loading] has lasted [delayMs]; false again as soon as it ends (no minimum time on screen). A caller that
 * waits before it starts loading (the search box's pause after the last letter) adds that wait to [delayMs].
 */
@Composable
fun rememberOutlineVisible(loading: Boolean, delayMs: Long = OUTLINE_DELAY_MS): Boolean = rememberDelayedVisibility(loading, delayMs = delayMs, minShownMs = 0L)

/**
 * Draws [content] (blocks from [OutlineBlock], [FileRowOutline], [ListOutline] or [GridOutline]) while [loading] has
 * lasted long enough to be worth showing. The blocks pulse gently, and stand still when the phone's animations are off.
 * A screen reader hears one "Loading" for the group, not each block. The caller's [modifier] bounds it.
 */
@Composable
fun LoadingOutline(loading: Boolean, modifier: Modifier = Modifier, delayed: Boolean = true, content: @Composable () -> Unit) {
    // [delayed] false: the caller already waited (rememberOutlineVisible), e.g. to add a list item only once it shows.
    if (!(if (delayed) rememberOutlineVisible(loading) else loading)) return
    val pulse: State<Float> = if (rememberMotionEnabled()) {
        rememberInfiniteTransition(label = "outline").animateFloat(
            initialValue = 0.55f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "outlinePulse"
        )
    } else remember { mutableFloatStateOf(1f) }
    val label = stringResource(R.string.r5_loading)
    CompositionLocalProvider(LocalOutlinePulse provides pulse) {
        Box(modifier.clearAndSetSemantics { contentDescription = label }) { content() }
    }
}

/** One grey rounded block; the caller's [modifier] gives it the size of what it stands for. */
@Composable
fun OutlineBlock(modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    val pulse = LocalOutlinePulse.current
    Box(
        modifier
            .graphicsLayer { alpha = pulse.value }
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(corner))
    )
}

/** The outline of one file row ([FileItemRow]): its 72 dp card, the 48 × 64 dp thumbnail and two lines of text. */
@Composable
fun FileRowOutline(modifier: Modifier = Modifier, height: Dp = 72.dp, thumbWidth: Dp = FILE_ROW_THUMB_WIDTH, thumbHeight: Dp = FILE_ROW_THUMB_HEIGHT) {
    Row(
        modifier
            .fillMaxWidth()
            .requiredHeight(height)
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlineBlock(Modifier.requiredSize(thumbWidth, thumbHeight))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            OutlineBlock(Modifier.fillMaxWidth(0.7f).height(14.dp), corner = 4.dp)
            Spacer(Modifier.height(10.dp))
            OutlineBlock(Modifier.fillMaxWidth(0.4f).height(10.dp), corner = 4.dp)
        }
    }
}

/** [rows] row outlines, [spacing] apart, as the list they stand for. */
@Composable
fun ListOutline(rows: Int, modifier: Modifier = Modifier, rowHeight: Dp = 72.dp, spacing: Dp = 8.dp, thumbWidth: Dp = FILE_ROW_THUMB_WIDTH, thumbHeight: Dp = FILE_ROW_THUMB_HEIGHT) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        repeat(rows) { FileRowOutline(height = rowHeight, thumbWidth = thumbWidth, thumbHeight = thumbHeight) }
    }
}

/** [cells] card outlines in [columns] columns: a picture of [pictureHeight] and one line of text under it. */
@Composable
fun GridOutline(columns: Int, cells: Int, modifier: Modifier = Modifier, pictureHeight: Dp = 180.dp, spacing: Dp = 12.dp) {
    val perRow = columns.coerceAtLeast(1)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        repeat((cells + perRow - 1) / perRow) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                repeat(perRow) {
                    Column(Modifier.weight(1f)) {
                        OutlineBlock(Modifier.fillMaxWidth().requiredHeight(pictureHeight), corner = 16.dp)
                        Spacer(Modifier.height(8.dp))
                        OutlineBlock(Modifier.fillMaxWidth(0.7f).height(14.dp), corner = 4.dp)
                    }
                }
            }
        }
    }
}
