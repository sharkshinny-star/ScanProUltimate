package com.example.scanpro.feature.document

import com.example.scanpro.core.designsystem.sharedDocumentThumbnail
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Tag
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import com.example.scanpro.core.ui.dragTarget
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.THUMBNAIL_LARGE
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage

/** The large page the Pages tab opens on (the one the chip row acts on). */
internal const val DOC_LARGE_PAGE_TAG = "docLargePage"

/** The line under the title: folder chip, page count, size and date (U31). */
internal const val DOC_DETAILS_LINE_TAG = "docDetailsLine"

/** The strip of small pages under the large one. */
internal const val DOC_PAGE_STRIP_TAG = "docPageStrip"

/** The page strip's cell is 56 x 80 dp with 3 dp inside: its thumbnail is decoded at its longer side in pixels, not at the grid's 420 px. */
internal fun stripThumbnailPx(density: Float): Int = kotlin.math.ceil(74f * density).toInt().coerceAtLeast(1)

/** Height of the large page before the rest of the tab has been measured: an estimate of what the header, the tool chips and the strip take. */
internal fun largePageHeight(available: Dp, fontScale: Float = 1f): Dp {
    // Large text makes the header, the chips and the bar taller, so the page gives way (never below 100 dp) and the tool
    // chips and the strip stay above the bottom bar (R6 polish); at normal text it is as before.
    val extra = if (fontScale > 1f) (110f * (fontScale - 1f).coerceAtMost(1f)).dp else 0.dp
    return (available - 260.dp - extra).coerceIn(largePageFloor(fontScale), 560.dp)
}

/** The least the large page is given, however much the rest of the tab takes. */
internal fun largePageFloor(fontScale: Float): Dp = if (fontScale > 1.3f) 100.dp else 170.dp

/**
 * Height of the large page once the other parts of the tab are measured: exactly what they leave of [available]
 * ([others] is their summed height, [gaps] the spacing and padding between them), so no band of empty space is left
 * under the page strip when the estimate of [largePageHeight] was too careful (UX audit 2026-12-19, item 1: about
 * 100 dp was left empty at 200 % text). Never under [largePageFloor] nor over 560 dp.
 */
internal fun largePageHeightMeasured(available: Dp, others: Dp, gaps: Dp, fontScale: Float): Dp =
    (available - others - gaps).coerceIn(largePageFloor(fontScale), 560.dp)

/**
 * Where the document lives and what it is (U31): the folder as a chip that opens Move to folder, then "2 pages ·
 * 412 kB · 16 Dec"; tags follow as chips that open the Tags sheet. Every part is bounded so a long folder name or 200 %
 * text wraps or cuts instead of pushing the page off the screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DocumentDetailsHeader(
    document: ScanDocument,
    enabled: Boolean,
    onFolder: () -> Unit,
    onTags: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pages = pluralStringResource(R.plurals.doc_page_count, document.pageCount, document.pageCount)
    val pagesAndSize = if (document.sizeBytes > 0) stringResource(R.string.doc_pages_and_size, pages, formatBytes(context, document.sizeBytes)) else pages
    val date = remember(document.createdAt) {
        DateUtils.formatDateTime(context, document.createdAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
    val folder = document.folderName.ifBlank { stringResource(R.string.lib_no_folder) }
    val folderDescription = stringResource(R.string.doc_details_folder, folder)
    // Large text (over 130 %): the folder, the details and the tags share one line that scrolls sideways, so the header
    // stays one chip tall and the page under it keeps the height (UX audit 2026-12-19, item 1). Nothing is cut: the
    // details are on one line of their own width and the line scrolls to the last tag.
    if (LocalDensity.current.fontScale > 1.3f) {
        Row(
            modifier.fillMaxWidth().testTag(DOC_DETAILS_LINE_TAG).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = onFolder,
                enabled = enabled,
                label = { Text(folder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                modifier = Modifier.widthIn(max = 260.dp).semantics { contentDescription = folderDescription }
            )
            Text(
                stringResource(R.string.r4_doc_details_with_date, pagesAndSize, date),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (document.tags.isEmpty()) {
                IconButton(onClick = onTags, enabled = enabled) {
                    Icon(Icons.Default.Tag, contentDescription = stringResource(R.string.doc_tags), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            document.tags.forEach { tag ->
                AssistChip(
                    onClick = onTags,
                    enabled = enabled,
                    label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Tag, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                    modifier = Modifier.widthIn(max = 260.dp)
                )
            }
        }
        return
    }
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth().testTag(DOC_DETAILS_LINE_TAG)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AssistChip(
                onClick = onFolder,
                enabled = enabled,
                label = { Text(folder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                modifier = Modifier.widthIn(max = 160.dp).semantics { contentDescription = folderDescription }
            )
            Text(
                stringResource(R.string.r4_doc_details_with_date, pagesAndSize, date),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp)
            )
            // With no tags yet, a quiet way to add one; once there are tags, they are the way in.
            if (document.tags.isEmpty()) {
                IconButton(onClick = onTags, enabled = enabled) {
                    Icon(Icons.Default.Tag, contentDescription = stringResource(R.string.doc_tags), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (document.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                document.tags.forEach { tag ->
                    AssistChip(
                        onClick = onTags,
                        enabled = enabled,
                        label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Default.Tag, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                        modifier = Modifier.widthIn(max = 200.dp)
                    )
                }
            }
        }
    }
}

/**
 * The current page, large (U31, as in the scan review). A tap shows the finished page full screen (Crop is there); a
 * long press the rest of the page's tools. [height] is fixed by the caller, so the card never grows with the image.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LargePageCard(
    page: ScanPage,
    index: Int,
    count: Int,
    enabled: Boolean,
    height: Dp,
    onOpen: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    /** Set for the first page: the document's thumbnail in Files or Home grows into this picture ([sharedDocumentThumbnail]). */
    sharedDocumentId: String? = null,
    turns: PageTurns = remember { PageTurns() }
) {
    val turning = rememberTurning(page, turns)
    val shape = RoundedCornerShape(12.dp)
    val description = stringResource(R.string.viewer_page_of, index + 1, count)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .requiredHeight(height)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .testTag(DOC_LARGE_PAGE_TAG)
                .combinedClickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.doc_view_page, index + 1),
                    onLongClickLabel = stringResource(R.string.doc_page_options),
                    onClick = onOpen,
                    onLongClick = onOptions
                )
                .padding(8.dp)
        ) {
            PageThumbnail(
                page.imagePath,
                (if (sharedDocumentId != null) Modifier.fillMaxSize().sharedDocumentThumbnail(sharedDocumentId) else Modifier.fillMaxSize()).then(turning.modifier),
                THUMBNAIL_LARGE,
                version = page,
                shape = RoundedCornerShape(4.dp),
                background = Color.Transparent,
                contentDescription = description,
                onShown = turning.onShown
            )
        }
    }
}

/**
 * Every page as a small thumbnail: a tap makes it the large one, a long press opens its tools. Dragging a thumbnail
 * after a long press moves it, as in the scan review (a long press released without moving still opens the page's
 * tools); screen readers get "Move earlier" and "Move later" actions on each thumbnail instead.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PageStrip(
    pages: List<ScanPage>,
    currentIndex: Int,
    enabled: Boolean,
    onSelect: (ScanPage) -> Unit,
    onOptions: (ScanPage) -> Unit,
    /** Moves the page by [delta] places in one edit (undoable like the old arrows); null: no reordering. */
    onMove: ((page: ScanPage, delta: Int) -> Unit)?,
    modifier: Modifier = Modifier,
    /** The empty page after the last one (Add page); none when null. It is no page: it cannot be moved or counted. */
    addPage: (@Composable () -> Unit)? = null
) {
    val state = rememberLazyListState()
    // Keep the current page in view when it changes from somewhere else (moved, deleted, a new page added).
    LaunchedEffect(currentIndex) {
        if (state.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }) state.scrollToItem(currentIndex)
    }
    val optionsLabel = stringResource(R.string.doc_page_options)
    val earlierLabel = stringResource(R.string.doc_move_earlier)
    val laterLabel = stringResource(R.string.doc_move_later)
    val step = with(LocalDensity.current) { (56.dp + 8.dp).toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val latestMove by rememberUpdatedState(onMove)
    // The drag gesture outlives recomposition (a move keeps the ids and the size), so it reads the latest order here.
    val latestPages by rememberUpdatedState(pages)
    val latestStep by rememberUpdatedState(step)
    val latestRtl by rememberUpdatedState(rtl)
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    LazyRow(
        state = state,
        modifier = Modifier.weight(1f).testTag(DOC_PAGE_STRIP_TAG),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)
    ) {
        itemsIndexed(pages, key = { _, page -> page.id }, contentType = { _, _ -> "strip_page" }) { index, page ->
            val current = index == currentIndex
            val shape = RoundedCornerShape(8.dp)
            val description = stringResource(R.string.viewer_page_of, index + 1, pages.size)
            val dragging = draggingId == page.id
            Box(
                Modifier
                    .testTag(DOC_PAGE_CELL_TAG)
                    .then(if (dragging) Modifier.zIndex(1f) else Modifier)
                    // Outside the lift below, so the finger's movement is not scaled by it.
                    .pointerInput(enabled, page.id) {
                        if (!enabled) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = { draggingId = page.id; dragOffset = 0f },
                            onDrag = { change, amount -> change.consume(); dragOffset += amount.x },
                            onDragEnd = {
                                val now = latestPages
                                val from = now.indexOfFirst { it.id == page.id }
                                val to = dragTarget(from, if (latestRtl) -dragOffset else dragOffset, latestStep, now.size)
                                val moved = kotlin.math.abs(dragOffset) > 8f
                                draggingId = null; dragOffset = 0f
                                if (from >= 0 && to != from && latestMove != null) latestMove?.invoke(page, to - from) else if (!moved) onOptions(page)
                            },
                            onDragCancel = {
                                // A release in place ends here too in some gesture versions: still a long press.
                                val moved = kotlin.math.abs(dragOffset) > 8f
                                draggingId = null; dragOffset = 0f
                                if (!moved) onOptions(page)
                            }
                        )
                    }
                    .graphicsLayer { if (dragging) { translationX = dragOffset; scaleX = 1.08f; scaleY = 1.08f } }
                    .size(width = 56.dp, height = 80.dp)
                    .clip(shape)
                    .border(2.dp, if (current) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = description) { onSelect(page) }
                    .semantics {
                        selected = current
                        if (enabled) onLongClick(label = optionsLabel) { onOptions(page); true }
                        if (latestMove != null && enabled) customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction(earlierLabel) { latestMove?.invoke(page, -1); true })
                            if (index < pages.lastIndex) add(CustomAccessibilityAction(laterLabel) { latestMove?.invoke(page, 1); true })
                        }
                    }
                    .padding(3.dp)
            ) {
                PageThumbnail(
                    page.imagePath,
                    Modifier.fillMaxSize(),
                    stripThumbnailPx(LocalDensity.current.density),
                    version = page,
                    shape = RoundedCornerShape(4.dp),
                    background = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentDescription = description
                )
            }
        }
        if (addPage != null) item(key = "strip_add_page", contentType = "strip_add") { addPage() }
    }
    }
}
