package com.example.scanpro.core.ui

import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.scanpro.core.designsystem.softLift
import com.example.scanpro.core.designsystem.pressSink
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/*
 * One file, one look (UX round 3, W2-K, U25): a row for lists and a card for grids, each with a thumbnail, the title
 * without its extension, ".pdf" as a small badge, and one line of "Where · size · when". Files and Home adopt these in
 * the next round; this file only adds them. Every size is bounded so the row never grows with its neighbours.
 */

/** What a file item shows. [where] is the place it lives in the app's words ("Scans", "Made with tools", "Download"). */
data class FileItemModel(
    val key: String,
    /** The file's name as stored, extension included. */
    val name: String,
    val where: String,
    /** 0 when unknown. */
    val sizeBytes: Long = 0L,
    /** Milliseconds since the epoch; 0 when unknown. */
    val modifiedAt: Long = 0L,
    /**
     * A type label to show instead of the extension ("Scan"). When set, [name] is already the title and is shown whole:
     * a scan called "Meeting 12.11" must not lose its ".11" to the extension rule.
     */
    val badge: String? = null
)

/** Height of a list row's thumbnail slot (and so its minimum row height is this plus padding). */
val FILE_ROW_THUMB_HEIGHT: Dp = 64.dp
val FILE_ROW_THUMB_WIDTH: Dp = 48.dp

/** The name without a trailing extension of up to five letters or digits; a dotfile or a bare extension keeps its name. */
fun fileTitleWithoutExtension(name: String): String {
    val dot = name.lastIndexOf('.')
    if (dot <= 0 || dot == name.length - 1) return name
    val extension = name.substring(dot + 1)
    return if (extension.length <= 5 && extension.all { it.isLetterOrDigit() }) name.substring(0, dot).ifBlank { name } else name
}

/** The extension as a badge (".pdf", lower case), or null when the name has none. */
fun fileExtensionBadge(name: String): String? {
    val title = fileTitleWithoutExtension(name)
    return if (title.length == name.length) null else name.substring(title.length).lowercase()
}

/** "Where · size · when", leaving out whatever is blank. */
fun fileMetaLine(where: String, size: String?, whenText: String?): String =
    listOfNotNull(where.takeIf { it.isNotBlank() }, size?.takeIf { it.isNotBlank() }, whenText?.takeIf { it.isNotBlank() }).joinToString(" · ")

/** [fileMetaLine] for a file of [sizeBytes] last changed (or opened) at [time]; 0 leaves either out. Rows and the file's sheet share it. */
@Composable
internal fun rememberFileMeta(where: String, sizeBytes: Long, time: Long): String {
    val context = LocalContext.current
    // Read as a composable string, so a language change gives the new word.
    val justNow = stringResource(R.string.common_just_now)
    return remember(where, sizeBytes, time, justNow) {
        fileMetaLine(
            where,
            sizeBytes.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) },
            time.takeIf { it > 0 }?.let { recentTime(it, System.currentTimeMillis(), justNow = justNow) }
        )
    }
}

/** A small pill with the file's extension. */
@Composable
private fun ExtensionBadge(text: String, modifier: Modifier = Modifier, fixedSize: Boolean = false) {
    // On a list row's 48 dp thumbnail the pill keeps its normal-size text whatever the font scale (the type is also in
    // the row's spoken description), so it never grows past the thumbnail; on a card it scales with the text.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides if (fixedSize) Density(density.density, 1f) else density) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = modifier) {
        // On the list row's 48 dp thumbnail the pill is tighter, so a longer word ("ஸ்கேன்") is not cut to its first letter.
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = if (fixedSize) 4.dp else 8.dp, vertical = 2.dp).testTag("file-item-badge"))
    }
    }
}

/**
 * A file as a list row. [thumbnail] receives the longest side in pixels to decode at (the slot is 48 x 64 dp), so the
 * caller loads a row-sized bitmap and not a full-size one. [onMore] shows a 48 dp "More options" button.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileItemRow(
    model: FileItemModel,
    thumbnail: @Composable (maxDimensionPx: Int) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    /** The item's place in the pick order while [selected] (1, 2, 3); 0 when the caller keeps no order. */
    selectionOrder: Int = 0,
    /** What TalkBack says a press and hold does. */
    onLongClickLabel: String? = null,
    /** Keeps the More button's 48 dp free while [onMore] is null, so the name does not reflow when a selection starts. */
    reserveMore: Boolean = false,
    /** Stands in the name's place while the file is renamed on its own row. */
    titleEditor: (@Composable () -> Unit)? = null
) {
    val title = remember(model.name, model.badge) { if (model.badge != null) model.name else fileTitleWithoutExtension(model.name) }
    val badge = remember(model.name, model.badge) { model.badge ?: fileExtensionBadge(model.name) }
    val meta = rememberFileMeta(model.where, model.sizeBytes, model.modifiedAt)
    val thumbPx = with(LocalDensity.current) { FILE_ROW_THUMB_HEIGHT.roundToPx() }
    val shape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .pressSink(interaction)
            .then(if (selected) Modifier else Modifier.softLift(shape))
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
            .heightIn(min = 72.dp)
            .testTag("file-item-row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The clickable, merged part is the thumbnail and the texts; the More button is its sibling, so a screen reader
        // reaches it on its own and its tap is not the row's.
        Row(
            Modifier
                .weight(1f)
                .combinedClickable(interaction, ripple(), onClick = onClick, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    this.selected = selected
                    contentDescription = listOfNotNull(title, badge, meta.takeIf { it.isNotBlank() }).joinToString(", ")
                }
                .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = if (onMore != null || reserveMore) 0.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.requiredSize(FILE_ROW_THUMB_WIDTH, FILE_ROW_THUMB_HEIGHT).clip(RoundedCornerShape(8.dp)).testTag("file-item-thumb")) {
                thumbnail(thumbPx)
                if (badge != null) ExtensionBadge(badge, Modifier.align(Alignment.BottomStart).padding(2.dp), fixedSize = true)
                if (selected) SelectionMark(selectionOrder, Modifier.align(Alignment.TopEnd).padding(2.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (titleEditor != null) titleEditor()
                else FileNameText(title, MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, Modifier.testTag("file-item-title"))
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("file-item-meta"))
                }
            }
        }
        if (onMore != null) {
            IconButton(onClick = onMore, modifier = Modifier.requiredSize(48.dp).testTag("file-item-more")) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.phone_pdfs_more, title))
            }
        } else if (reserveMore) Spacer(Modifier.requiredSize(48.dp))
    }
}

/**
 * A file as a grid card: the thumbnail (3:4) over the title and the meta line, ".pdf" on its corner. The card takes the width the grid gives
 * it; its height follows from that, plus at most two lines each for title and meta. [thumbnail] gets the pixel size to
 * decode at (the card's width is not known here, so it is [GRID_THUMB_PX]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileItemCard(
    model: FileItemModel,
    thumbnail: @Composable (maxDimensionPx: Int) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    /** The item's place in the pick order while [selected] (1, 2, 3); 0 when the caller keeps no order. */
    selectionOrder: Int = 0
) {
    val title = remember(model.name, model.badge) { if (model.badge != null) model.name else fileTitleWithoutExtension(model.name) }
    val badge = remember(model.name, model.badge) { model.badge ?: fileExtensionBadge(model.name) }
    val meta = rememberFileMeta(model.where, model.sizeBytes, model.modifiedAt)
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
            .testTag("file-item-card")
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    this.selected = selected
                    contentDescription = listOfNotNull(title, badge, meta.takeIf { it.isNotBlank() }).joinToString(", ")
                }
                .padding(8.dp)
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(10.dp)).testTag("file-item-thumb")) {
                thumbnail(GRID_THUMB_PX)
                if (badge != null) ExtensionBadge(badge, Modifier.align(Alignment.BottomStart).padding(6.dp))
                if (selected) SelectionMark(selectionOrder, Modifier.align(Alignment.BottomEnd).padding(6.dp))
            }
            Column(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 6.dp)) {
                FileNameText(title, MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, Modifier.testTag("file-item-title"))
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("file-item-meta"))
                }
            }
        }
        if (onMore != null) {
            // Over the thumbnail's top corner, on a soft disc so it reads on any page; a sibling of the clickable part.
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
            ) {
                IconButton(onClick = onMore, modifier = Modifier.requiredSize(48.dp).testTag("file-item-more")) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.phone_pdfs_more, title))
                }
            }
        }
    }
}

/** The longest side, in pixels, grid cards ask their thumbnail to decode at: enough for a 3-column card on a phone. */
const val GRID_THUMB_PX = 420
