package com.example.scanpro.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.example.scanpro.core.security.FolderLock
import kotlin.math.roundToInt

internal const val FILE_DRAG_BADGE_TAG = "file_drag_badge"
internal const val FILE_DRAG_DOCK_TAG = "file_drag_dock"

/** A folder chip or tile's place on screen: [priority] 1 for the chips of the line over the list, 0 for the list's own. */
private data class DropKey(val name: String, val priority: Int)

/**
 * A file (or the selection) being dragged onto a folder in Files. The cards report the finger, the folder chips and
 * tiles report where they are, and the screen is told what was dropped where. Nothing is moved here: the drop calls the
 * screen's existing Move, with its message and Undo; a drop anywhere else changes nothing.
 */
@Stable
internal class FileDragState {
    /** The document under the finger while a drag is on; null otherwise. */
    var active by mutableStateOf<String?>(null)
        private set
    /** How many documents travel with it (the selection's size while selecting). */
    var count by mutableIntStateOf(1)
        private set
    /** The finger, in root coordinates. */
    var position by mutableStateOf(Offset.Zero)
        private set
    private val targets = mutableStateMapOf<DropKey, Rect>()
    /** Where the line of folders over the list is while it shows; the list's own folders behind it take no drop. */
    var dock by mutableStateOf(Rect.Zero)

    /** The folder the finger is over, or null. */
    val hovered: String? by derivedStateOf {
        if (active == null) null
        else {
            val onDock = dock.contains(position)
            targets.entries.firstOrNull { (it.key.priority > 0) == onDock && it.value.contains(position) }?.key?.name
        }
    }

    /** Returns how many documents the drag carries. */
    var onStart: (documentId: String) -> Int = { 1 }
    var onDrop: (documentId: String, folder: String) -> Unit = { _, _ -> }
    var onCancel: () -> Unit = {}

    fun start(documentId: String, at: Offset) {
        position = at
        count = onStart(documentId).coerceAtLeast(1)
        active = documentId
    }

    fun moveTo(at: Offset) { if (active != null) position = at }

    /** The finger lifted: over a folder it is a drop, anywhere else nothing moves. */
    fun release() {
        val id = active ?: return
        val folder = hovered
        active = null
        if (folder != null) onDrop(id, folder) else onCancel()
    }

    fun cancel() {
        if (active == null) return
        active = null
        onCancel()
    }

    fun register(name: String, priority: Int, bounds: Rect) {
        val key = DropKey(name, priority)
        if (targets[key] != bounds) targets[key] = bounds
    }

    fun unregister(name: String, priority: Int) { targets.remove(DropKey(name, priority)) }
}

/**
 * Runs [move] into [folder]: at once, or, when it is a locked folder that is closed ([hidden], see FolderLock.hides),
 * only after the phone's own [unlock], which also opens the folder for this session so that Undo can take the document
 * out again. A refused unlock moves nothing.
 */
internal fun moveAfterUnlock(folder: String, hidden: Set<String>, unlock: (onSuccess: () -> Unit) -> Unit, onUnlockFolder: (String) -> Unit, move: () -> Unit) {
    if (FolderLock.hides(hidden, folder)) unlock { onUnlockFolder(folder); move() } else move()
}

/** The Files screen's drag, or null where files cannot be dropped on a folder (Home, Search, inside a folder). */
internal val LocalFileDrag = compositionLocalOf<FileDragState?> { null }

private class CoordinatesHolder { var value: LayoutCoordinates? = null }

/**
 * Press and hold, then move: the file is picked up. The press and hold itself is still the card's own (the preview
 * card, or selecting); only movement past the touch slop after it starts the drag, and [onLift] then closes the preview.
 * Placed after the card's click modifier, so the drag sees the finger before the click handling does.
 */
@Composable
internal fun Modifier.fileDragSource(documentId: String, enabled: Boolean, onLift: () -> Unit): Modifier {
    val drag = LocalFileDrag.current
    if (drag == null || !enabled) return this
    val slop = LocalViewConfiguration.current.touchSlop
    val lift by rememberUpdatedState(onLift)
    val holder = remember { CoordinatesHolder() }
    return this
        .onGloballyPositioned { holder.value = it }
        .pointerInput(drag, documentId, slop) {
            var moved = Offset.Zero
            var started = false
            detectDragGesturesAfterLongPress(
                onDragStart = { moved = Offset.Zero; started = false },
                onDrag = { change, amount ->
                    moved += amount
                    val root = holder.value?.takeIf { it.isAttached }?.localToRoot(change.position)
                    if (root != null) {
                        if (!started && moved.getDistance() > slop) {
                            started = true
                            lift()
                            drag.start(documentId, root)
                        }
                        if (started) drag.moveTo(root)
                    }
                },
                onDragEnd = { if (started) drag.release() },
                onDragCancel = { if (started) drag.cancel() }
            )
        }
}

/** A folder chip or tile takes drops: it reports its place, and forgets it when it leaves the screen. */
@Composable
internal fun Modifier.folderDropTarget(name: String, priority: Int = 0): Modifier {
    val drag = LocalFileDrag.current ?: return this
    DisposableEffect(drag, name, priority) { onDispose { drag.unregister(name, priority) } }
    return onGloballyPositioned { drag.register(name, priority, it.boundsInRoot()) }
}

/**
 * How far the folder line scrolls this frame while a file is held near one of its ends: nothing in the middle, faster
 * the nearer the finger is to the end, never more than [maxStep]. Negative scrolls towards the start.
 */
internal fun chipRowAutoScrollStep(finger: Offset, row: Rect, edge: Float, maxStep: Float): Float {
    if (row.isEmpty || edge <= 0f || finger.y < row.top - edge || finger.y > row.bottom + edge) return 0f
    val fromStart = finger.x - row.left
    val fromEnd = row.right - finger.x
    return when {
        fromStart < edge -> -maxStep * ((edge - fromStart) / edge).coerceIn(0f, 1f)
        fromEnd < edge -> maxStep * ((edge - fromEnd) / edge).coerceIn(0f, 1f)
        else -> 0f
    }
}

/**
 * Where the badge is, in the list's box ([area], root coordinates): above and to the right of the finger so the finger
 * does not hide it, on its left near the right edge, and never outside the box (the top bar would cover it there).
 */
internal fun badgeOffset(finger: Offset, area: Rect, size: Float, gap: Float): IntOffset {
    val x = finger.x - area.left
    val y = finger.y - area.top
    val left = if (x + gap + size > area.width) x - gap - size else x + gap
    return IntOffset(
        left.coerceIn(0f, (area.width - size).coerceAtLeast(0f)).roundToInt(),
        (y - gap - size).coerceIn(0f, (area.height - size).coerceAtLeast(0f)).roundToInt()
    )
}

/**
 * Drawn over the document list while a file is dragged: the folders as a line across the top when the list's own
 * folder block has scrolled away ([showDock]), so there is always somewhere to drop, and the small badge that follows
 * the finger (a page for one file, the count for several). Sizes are fixed: a 40 dp badge, a one-line dock.
 */
@Composable
internal fun BoxScope.FileDragLayer(drag: FileDragState, tiles: List<FolderTile>, showDock: Boolean) {
    if (drag.active == null) return
    var area by remember { mutableStateOf(Rect.Zero) }
    DisposableEffect(drag) { onDispose { drag.dock = Rect.Zero } }
    Box(Modifier.matchParentSize().onGloballyPositioned { area = Rect(it.positionInRoot(), it.size.toSize()) }) {
        if (showDock) Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().wrapContentHeight()
                .onGloballyPositioned { drag.dock = it.boundsInRoot() }.testTag(FILE_DRAG_DOCK_TAG)
        ) {
            FolderTilesSection(tiles, onOpen = {}, onNewFolder = {}, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), dropOnly = true)
        }
        val badge = 40.dp
        Box(
            Modifier
                .offset { badgeOffset(drag.position, area, size = badge.toPx(), gap = 12.dp.toPx()) }
                .requiredSize(badge)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .border(2.dp, MaterialTheme.colorScheme.onPrimary, CircleShape)
                .testTag(FILE_DRAG_BADGE_TAG)
                // Decoration for the finger: TalkBack moves files with the Move action and hears the result.
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            if (drag.count > 1) Text(
                if (drag.count > 99) "99+" else drag.count.toString(),
                // A fixed size: the badge does not grow with the text size.
                style = MaterialTheme.typography.labelLarge.copy(fontSize = with(LocalDensity.current) { 14.dp.toSp() }),
                color = MaterialTheme.colorScheme.onPrimary, maxLines = 1
            ) else Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.requiredSize(20.dp))
        }
    }
}
