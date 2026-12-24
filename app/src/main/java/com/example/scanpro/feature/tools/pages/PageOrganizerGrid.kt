package com.example.scanpro.feature.tools.pages

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.platform.testTag
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.TouchApp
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
 * the page offers (Organise: its menu, Rotate: a preview). A chosen page has a 3 dp border and a numbered pill above the
 * page picture; there is no tick. Nothing is drawn over the page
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
    onLongClick: (() -> Unit)? = null,
    /**
     * The number in the chosen page's pill: the order it was picked in (Organise, Rotate) or its place in the result
     * (Extract). Null shows the pill without a number.
     */
    pickOrder: Int? = null,
    modifier: Modifier = Modifier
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
    // On a chosen card the tint is under the icons: its on-colour (the usual grey is under 3:1 there in some themes; F805).
    val cardIcon = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    // The chosen look (P3, no ticks): a 3 dp border in the primary colour and a numbered pill on the card's top corner.
    // The card starts 8 dp lower and the page 12 dp under that, so the 20 dp pill ends where the page begins.
    Box(modifier.fillMaxWidth()) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (chosen) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
        shadowElevation = if (isDragging) 8.dp else 0.dp,
        modifier = Modifier
            .padding(top = SELECTION_PILL_OVERHANG)
            .fillMaxWidth()
            .testTag(ORGANIZER_CARD_TAG)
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
                    .padding(start = 10.dp, end = 10.dp, top = 12.dp)
                    .testTag(ORGANIZER_PAGE_IMAGE_TAG),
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
                // The page's number, under the page and never on it (P8). In Organise it is also the 48 dp target
                // that selects the page; the chosen state is the border and the pill, not a tick.
                if (mode == "organize" && onTogglePick != null) {
                    Box(
                        Modifier.requiredSize(48.dp).clickable(role = Role.Checkbox, onClickLabel = selectLabel, onClick = onTogglePick),
                        contentAlignment = Alignment.Center
                    ) { PageNumberBadge(position) }
                } else {
                    PageNumberBadge(position)
                }
                Spacer(Modifier.weight(1f))
                when (mode) {
                    // Extract: the border and the pill say the page is chosen; nothing more is drawn here.
                    "extract" -> Unit
                    "organize" -> IconButton(onClick = onMore, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more), tint = cardIcon)
                    }
                    else -> {
                        val rotateLeft = onRotateLeft.takeIf { mode == "rotate" }
                        // Three cards across a 360 dp phone leave about 65 dp beside the number: room for one 48 dp button.
                        // Rotate then keeps "turn left"; the page still opens large from the review step (and as TalkBack's action).
                        BoxWithConstraints {
                            val roomForBoth = maxWidth >= 96.dp
                            Row {
                                if (rotateLeft != null) IconButton(onClick = rotateLeft, modifier = Modifier.requiredSize(48.dp).testTag(ORGANIZER_CARD_LEFT_TAG)) {
                                    Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = stringResource(R.string.prp_rotate_page_left, position), tint = cardIcon)
                                }
                                if (rotateLeft == null || roomForBoth) IconButton(onClick = onPreview, modifier = Modifier.requiredSize(48.dp).testTag(ORGANIZER_CARD_PREVIEW_TAG)) {
                                    Icon(Icons.Default.Fullscreen, contentDescription = previewLabel, tint = cardIcon)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (chosen) SelectionPill(pickOrder, Modifier.align(Alignment.TopEnd).padding(end = 6.dp))
    }
}

/** How far the chosen page's pill stands above its card; the card leaves this much room so nothing moves when it shows. */
internal val SELECTION_PILL_OVERHANG = 8.dp
internal const val ORGANIZER_CARD_TAG = "organizer_page_card"
internal const val ORGANIZER_PAGE_IMAGE_TAG = "organizer_page_image"
internal const val ORGANIZER_CARD_LEFT_TAG = "organizer_card_rotate_left"
internal const val ORGANIZER_CARD_PREVIEW_TAG = "organizer_card_preview"
internal const val SELECTION_PILL_TAG = "selection_pill"

/**
 * The mark of a chosen page: a pill in the primary colour with the pick order in it, on the card's top corner and
 * above the page picture. The same look as the Files selection (3 dp border, numbered pill, no tick), kept here until
 * the two share one component.
 */
@Composable
internal fun SelectionPill(order: Int?, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier.requiredHeight(20.dp).widthIn(min = 24.dp).testTag(SELECTION_PILL_TAG).clearAndSetSemantics { }
    ) {
        Box(Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(order?.toString().orEmpty(), style = MaterialTheme.typography.labelSmall.cappedFontScale(), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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

/** The page's number, small and round, in the footer under its thumbnail (wider for three digits). */
@Composable
internal fun PageNumberBadge(position: Int, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.requiredHeight(24.dp).widthIn(min = 24.dp).testTag("page_number_badge").clearAndSetSemantics { }
    ) {
        Box(Modifier.padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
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
