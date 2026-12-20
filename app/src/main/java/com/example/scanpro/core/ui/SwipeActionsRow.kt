package com.example.scanpro.core.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One action behind a swiped row: its words, icon, test tag and what it does. */
class SwipeRowAction(val label: String, val icon: ImageVector, val tag: String, val onClick: () -> Unit)

/** The width of one action revealed by a swipe to the right (a 48 dp target with room for a short label). */
val SWIPE_ACTION_WIDTH: Dp = 72.dp

/** How far left a row must be dragged, as a share of its width, for the end action to run when it is let go. */
const val SWIPE_COMMIT_FRACTION = 0.4f

/** The coloured panel under a row while it is swiped left. */
const val SWIPE_END_PANEL_TAG = "swipe-end-panel"

/**
 * A row that can be swiped sideways (list rows only). To the right it uncovers [startActions] as buttons and stays
 * open until one is tapped, the row is tapped or it is swiped back; less than half way and it closes again. To the
 * left it uncovers [endAction] and runs it when the row is let go past [SWIPE_COMMIT_FRACTION] of its width; let go
 * earlier, the row returns and nothing happens. The row always ends closed.
 *
 * Only distance counts, never speed: a quick flick while scrolling must not run the end action (which is why this is a
 * plain horizontal `draggable` with its own settle rule, and not `SwipeToDismissBox`, whose fling commits on velocity).
 * A sideways drag is claimed only after the horizontal touch slop, so the list still scrolls. [enabled] false (while
 * selecting, or renaming in place) closes the row and ignores drags. The same actions must also be offered to
 * TalkBack as custom actions on the row itself: the caller's content does that.
 */
@Composable
fun SwipeActionsRow(
    enabled: Boolean,
    startActions: List<SwipeRowAction>,
    endAction: SwipeRowAction,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val motion = rememberMotionEnabled()
    // TODO(AppHaptics): use the shared haptics helper once core/ui/AppHaptics.kt lands.
    val haptic = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val revealPx = with(LocalDensity.current) { (SWIPE_ACTION_WIDTH * startActions.size).toPx() }
    var width by remember { mutableIntStateOf(0) }
    // Positive: towards the end (the start actions show). Negative: towards the start (the end action shows).
    var offsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val currentEnd by rememberUpdatedState(endAction)

    suspend fun settle(target: Float) {
        if (!motion) { offsetPx = target; return }
        animate(offsetPx, target, animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f)) { value, _ -> offsetPx = value }
    }
    fun close() { settleJob?.cancel(); settleJob = scope.launch { settle(0f) } }
    LaunchedEffect(enabled) { if (!enabled) { settleJob?.cancel(); offsetPx = 0f } }

    val commitPx = width * SWIPE_COMMIT_FRACTION
    val dragState = rememberDraggableState { delta ->
        val before = offsetPx
        offsetPx = (before + if (rtl) -delta else delta).coerceIn(-width.toFloat(), revealPx)
        // One tick as the row passes the point where letting go deletes (and again on the way back).
        if (commitPx > 0f && (before > -commitPx) != (offsetPx > -commitPx)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width }) {
        if (offsetPx > 0f) {
            Row(Modifier.matchParentSize().clip(shape).background(MaterialTheme.colorScheme.secondaryContainer)) {
                startActions.forEach { action ->
                    SwipePanelAction(action, MaterialTheme.colorScheme.onSecondaryContainer, Modifier.requiredWidth(SWIPE_ACTION_WIDTH).fillMaxHeight()) {
                        close(); action.onClick()
                    }
                }
            }
        } else if (offsetPx < 0f) {
            val armed = offsetPx <= -commitPx
            Box(
                Modifier.matchParentSize().clip(shape)
                    .background(if (armed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.errorContainer)
                    .testTag(SWIPE_END_PANEL_TAG),
                contentAlignment = Alignment.CenterEnd
            ) {
                SwipePanelAction(
                    endAction, if (armed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onErrorContainer,
                    Modifier.requiredWidth(SWIPE_ACTION_WIDTH).fillMaxHeight(), onClick = null
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offsetPx.roundToInt(), 0) }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = enabled,
                    onDragStarted = { settleJob?.cancel() },
                    onDragStopped = {
                        val x = offsetPx
                        settleJob?.cancel()
                        settleJob = scope.launch {
                            when {
                                commitPx > 0f && x <= -commitPx -> { currentEnd.onClick(); settle(0f) }
                                x >= revealPx / 2f -> settle(revealPx)
                                else -> settle(0f)
                            }
                        }
                    }
                )
        ) {
            content()
            // While the buttons are uncovered, a tap on the row closes it instead of opening the file.
            if (offsetPx > 0f) {
                Box(Modifier.matchParentSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = ::close))
            }
        }
    }
}

/** An action on the panel under a swiped row: its icon over its label (the icon alone at a large text size). */
@Composable
private fun SwipePanelAction(action: SwipeRowAction, tint: Color, modifier: Modifier, onClick: (() -> Unit)?) {
    val labelled = LocalDensity.current.fontScale <= 1.3f
    Column(
        modifier
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = action.label, onClick = onClick).testTag(action.tag) else Modifier)
            .then(if (!labelled && onClick != null) Modifier.semantics { contentDescription = action.label } else Modifier)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(action.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        if (labelled) Text(action.label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
