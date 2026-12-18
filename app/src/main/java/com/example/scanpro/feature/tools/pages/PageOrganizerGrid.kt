package com.example.scanpro.feature.tools.pages

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.testTag
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import com.example.scanpro.core.designsystem.scenes.LoadingShimmer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import androidx.compose.foundation.BorderStroke
import com.example.scanpro.core.designsystem.DragHintLayout
import com.example.scanpro.core.designsystem.DragToReorderHint

/** A short line above the pages: how to use the screen, or why the action is not available. */
/**
 * The reorder tip with a small demonstration beside it: a finger presses and holds an item, then drags it into
 * place. Used wherever items are reordered by press and hold (Merge, Organise pages, Images to PDF).
 */
@Composable
internal fun ReorderHintBanner(text: String, layout: DragHintLayout, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DragToReorderHint(
            layout = layout,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surface)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun OrganizerBanner(text: String, warning: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (warning) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (warning) Icons.Default.Info else Icons.Default.TouchApp,
            contentDescription = null,
            tint = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * One page in the organiser: a portrait thumbnail and, under it, a footer with the page's current position and what
 * the page offers (Organise: its menu, Rotate: a preview, Extract: whether it is ticked). Nothing is drawn over the page
 * itself, so the controls never hide its content. A tap does what the tool does (Organise: open the page menu, whose
 * "View" shows the page large; Rotate: turn it; Extract: tick it). Pressing and holding picks the page up to move it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OrganizerPageCard(
    item: ThumbnailPageModel,
    position: Int,
    thumbnail: Bitmap?,
    mode: String,
    isDragging: Boolean,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onMore: () -> Unit,
    /** Organise: this page is selected for the bar's actions (a tap selects; the bar acts on every selected page). */
    picked: Boolean = false,
    /** Organise: the page's original number when it is no longer where it was, shown as a badge. */
    movedFrom: Int? = null,
    /** Organise: selects or unselects this page from its circle, whatever a tap on the page itself does. */
    onTogglePick: (() -> Unit)? = null,
    /** Rotate: turns this page a quarter anticlockwise (a tap on the page turns it clockwise); null hides the button. */
    onRotateLeft: (() -> Unit)? = null,
    /** Extract and Delete: a long press marks the start of a range; the next tap chooses every page up to that one. */
    onLongClick: (() -> Unit)? = null
) {
    val extract = mode == "extract"
    val removed = (mode == "organize" || mode == "delete") && !item.selected
    val chosen = (extract && item.selected) || ((mode == "organize" || mode == "rotate") && picked)
    val pageName = stringResource(R.string.tools_page_number, position)
    val removedLabel = stringResource(R.string.tools_page_removed_label)
    val turned = item.rotation % 360
    val turnedLabel = if (turned != 0) stringResource(R.string.tools_page_turned_state, turned) else null
    val previewLabel = stringResource(R.string.tools_organizer_preview_page, position)
    val pickedLabel = stringResource(R.string.ux3_org_state_selected)
    val optionsLabel = stringResource(R.string.ux3_org_page_options)
    val movedLabel = movedFrom?.let { stringResource(R.string.orgp_moved_desc, it) }
    val selectLabel = stringResource(R.string.orgp_select_page, position)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (chosen) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        shadowElevation = if (isDragging) 8.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if ((extract || mode == "delete") && onLongClick != null) Modifier
                    .combinedClickable(role = Role.Checkbox, onClick = onClick, onLongClick = onLongClick)
                    .semantics { toggleableState = ToggleableState(if (extract) item.selected else removed) }
                else if (extract) Modifier.toggleable(value = item.selected, role = Role.Checkbox, onValueChange = { onClick() })
                // Delete pages: a checkbox that is checked when the page is marked for deletion (R257), so TalkBack
                // says "checked" or "not checked"; the touch behaviour is the same single tap.
                else if (mode == "delete") Modifier.toggleable(value = removed, role = Role.Checkbox, onValueChange = { onClick() })
                // Rotate: a long press selects the page for the bar's "Rotate selected" (a tap still turns it).
                else if (mode == "rotate" && onTogglePick != null) Modifier.combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onTogglePick)
                else Modifier.clickable(role = Role.Button, onClick = onClick)
            )
            .semantics {
                // The name stays constant; "Removed" and the turn are the state, so TalkBack announces them when they change.
                contentDescription = pageName
                val stateText = listOfNotNull(if (removed) removedLabel else null, turnedLabel, movedLabel, if ((mode == "organize" || mode == "rotate") && picked) pickedLabel else null).joinToString(", ")
                if (stateText.isNotEmpty()) stateDescription = stateText
                // Organise: a tap selects, so the page's own menu is also offered to screen readers as an action.
                if (mode == "organize") customActions = listOf(CustomAccessibilityAction(optionsLabel) { onMore(); true })
                // Rotate turns the page on a tap, so its preview is offered to screen readers as an action too.
                if (mode == "rotate") customActions = listOf(CustomAccessibilityAction(previewLabel) { onPreview(); true })
            }
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .padding(start = 10.dp, end = 10.dp, top = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val bitmap = thumbnail
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                rotationZ = item.rotation.toFloat()
                                // A page turned on its side must still fit the card: shrunk by exactly as much as its
                                // shape needs (F210; a fixed 78% left landscape pages smaller than they had to be).
                                val fit = turnedFitScale(bitmap.width, bitmap.height, size.width, size.height, item.rotation)
                                scaleX = fit
                                scaleY = fit
                                alpha = if (removed) 0.35f else 1f
                            }
                    )
                } else {
                    // A blank page that shimmers until its thumbnail is drawn.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    ) { LoadingShimmer(Modifier.matchParentSize()) }
                }
                // W2-D: the page's number on the page itself, so it is read at a glance in a grid of three.
                PageNumberBadge(position, Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = 4.dp))
                // What changed on this page, at a glance: turned (degrees) and moved (where it was).
                if (!removed && (turned != 0 || movedFrom != null)) {
                    Row(Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (turned != 0) ChangeBadge(Icons.AutoMirrored.Filled.RotateRight, "$turned°")
                        if (movedFrom != null) ChangeBadge(Icons.Default.SwapVert, "$movedFrom")
                    }
                }
                if (removed) {
                    // On a faded page, in a chip of its own so it reads over any content.
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer) {
                        Text(
                            removedLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = if (mode == "organize" && onTogglePick != null) 0.dp else 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The position is the badge on the page above; Organise shows here whether the page is selected.
                if (mode == "organize") {
                    val circle: @Composable () -> Unit = {
                        Icon(
                            if (picked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    if (onTogglePick != null) {
                        Box(
                            Modifier.requiredSize(48.dp).clickable(role = Role.Checkbox, onClickLabel = selectLabel, onClick = onTogglePick),
                            contentAlignment = Alignment.Center
                        ) { circle() }
                    } else {
                        Box(Modifier.padding(start = 2.dp)) { circle() }
                    }
                }
                Spacer(Modifier.weight(1f))
                when (mode) {
                    "extract" -> Icon(
                        if (item.selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (item.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(end = 8.dp).size(24.dp)
                    )
                    "organize" -> IconButton(onClick = onMore, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        if (mode == "rotate" && onRotateLeft != null) {
                            IconButton(onClick = onRotateLeft, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = stringResource(R.string.prp_rotate_page_left, position), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = onPreview, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Fullscreen, contentDescription = previewLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/**
 * How much a page drawn [bitmapW] x [bitmapH] and fitted into a [boxW] x [boxH] box must shrink so that, turned by
 * [rotation], it still fits the box: 1 when it is upright or upside down, or when its turned shape fits already.
 */
internal fun turnedFitScale(bitmapW: Int, bitmapH: Int, boxW: Float, boxH: Float, rotation: Int): Float {
    if (rotation % 180 == 0 || bitmapW <= 0 || bitmapH <= 0 || boxW <= 0f || boxH <= 0f) return 1f
    // The page as fitted upright (ContentScale.Fit), then the same size turned a quarter.
    val fit = minOf(boxW / bitmapW, boxH / bitmapH)
    val w = bitmapW * fit
    val h = bitmapH * fit
    return minOf(1f, boxW / h, boxH / w)
}

/** The page's number, small and round, on the corner of its thumbnail. */
@Composable
internal fun PageNumberBadge(position: Int, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = modifier.requiredSize(24.dp).testTag("page_number_badge").clearAndSetSemantics { }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("$position", style = MaterialTheme.typography.labelSmall.cappedFontScale(), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

/** A small chip on a thumbnail saying what changed on the page: an icon and a short value ("90°", or the page's old number). */
@Composable
private fun ChangeBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.requiredHeight(20.dp).clearAndSetSemantics { }
    ) {
        Row(Modifier.padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp))
            Text(text, style = MaterialTheme.typography.labelSmall.cappedFontScale(), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}
