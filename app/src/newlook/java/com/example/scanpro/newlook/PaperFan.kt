package com.example.scanpro.newlook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.min

/** How far a paper leans, drops and shrinks when it is [offset] places from the middle of the fan. */
internal data class FanPose(val degrees: Float, val dropDp: Float, val scale: Float) {
    companion object {
        fun at(offset: Float): FanPose {
            val t = offset.coerceIn(-2.4f, 2.4f)
            return FanPose(degrees = t * 7f, dropDp = t * t * 2.5f, scale = 1f - min(abs(t), 2f) * 0.1f)
        }
    }
}

/** The order of the fan: the newest paper in the middle, the next ones by turns to its right and its left. */
internal fun <T> fanOrder(newestFirst: List<T>): List<T> {
    val out = ArrayDeque<T>()
    newestFirst.forEachIndexed { i, x -> if (i % 2 == 1) out.addFirst(x) else out.addLast(x) }
    return out.toList()
}

/**
 * The papers under the camera, fanned like a hand of cards: the one in the middle stands straight, its neighbours lean
 * away. Swiping turns the fan; [onTap] gets the place of a tapped paper (the caller opens the middle one and turns to
 * any other). Always [NewLookDimens.FAN_HEIGHT] tall.
 */
@Composable
fun PaperFan(
    papers: List<NewLookPaper>,
    pager: PagerState,
    thumbnail: @Composable (NewLookPaper, Modifier) -> Unit,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxWidth().requiredHeight(NewLookDimens.FAN_HEIGHT).testTag(NewLookTags.FAN)) {
        val side = ((maxWidth - NewLookDimens.FAN_STEP) / 2).coerceAtLeast(0.dp)
        HorizontalPager(
            state = pager, pageSize = PageSize.Fixed(NewLookDimens.FAN_STEP), contentPadding = PaddingValues(horizontal = side),
            beyondViewportPageCount = 2, verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxSize()
        ) { page ->
            val paper = papers.getOrNull(page) ?: return@HorizontalPager
            // The paper turns about the middle of its own lower edge; the room under it is for the ones that lean and drop.
            Box(Modifier.requiredSize(NewLookDimens.FAN_STEP, NewLookDimens.FAN_HEIGHT).zIndex(10f - abs(page - pager.currentPage) * 3f), contentAlignment = Alignment.TopCenter) {
                Box(
                    Modifier
                        .padding(top = 5.dp)
                        .requiredSize(NewLookDimens.FAN_CARD_WIDTH, NewLookDimens.FAN_CARD_HEIGHT)
                        .graphicsLayer {
                            // Read here, while drawing, so a swipe moves the papers without building the fan again each frame.
                            val pose = FanPose.at((page - pager.currentPage) - pager.currentPageOffsetFraction)
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            rotationZ = pose.degrees
                            translationY = pose.dropDp.dp.toPx()
                            scaleX = pose.scale
                            scaleY = pose.scale
                        }
                        .shadow(6.dp, RoundedCornerShape(9.dp))
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color.White)
                        .clickable(role = Role.Button) { onTap(page) }
                        .semantics { contentDescription = paper.title }
                ) { thumbnail(paper, Modifier.fillMaxSize()) }
            }
        }
    }
}
