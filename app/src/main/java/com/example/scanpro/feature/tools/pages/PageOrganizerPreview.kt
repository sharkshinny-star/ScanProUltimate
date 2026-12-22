package com.example.scanpro.feature.tools.pages

import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.feature.tools.moreBelowFade
import androidx.compose.foundation.layout.displayCutoutPadding
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.ui.DarkDialogBars
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.designsystem.DarkChrome
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.designsystem.scenes.LoadingShimmer
import com.example.scanpro.imaging.PageSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The "check before you save" view shared by Organise, Rotate, Extract and Delete pages (and Add scan to PDF): the
// result's pages large, one per row, in the order and turn they will be saved. The state is the same list and undo stack
// as the grid, so nothing is lost by switching. The functions up here are pure so they can be tested without a PDF.

/** What the preview offers on each page in a tool: Organise all of it, Rotate only turning, Delete and Extract only taking a page out or back. */
internal data class PreviewCapabilities(val canMove: Boolean, val canRotate: Boolean, val canRemove: Boolean)

internal fun previewCapabilitiesFor(mode: String) = when (mode) {
    "organize" -> PreviewCapabilities(canMove = true, canRotate = true, canRemove = true)
    "rotate" -> PreviewCapabilities(canMove = false, canRotate = true, canRemove = false)
    else -> PreviewCapabilities(canMove = false, canRotate = false, canRemove = true) // delete, extract
}

/** The line over the preview: only what this tool can do there. */
internal fun previewHintRes(mode: String): Int = when (mode) {
    "delete" -> R.string.orgp_hint_delete
    "extract" -> R.string.orgp_hint_extract
    "rotate" -> R.string.orgp_hint_rotate
    else -> R.string.orgp_hint
}

/** Whether [page] is in the saved PDF: Rotate keeps every page, the other tools those that are kept (ticked). */
internal fun inResult(mode: String, page: ThumbnailPageModel) = mode == "rotate" || page.selected

/** The pages the saved PDF will have, in order. */
internal fun resultOf(mode: String, pages: List<ThumbnailPageModel>): List<ThumbnailPageModel> = pages.filter { inResult(mode, it) }

/** The pages left out (removed, or not ticked), in the order they are in now. */
internal fun removedOf(mode: String, pages: List<ThumbnailPageModel>): List<ThumbnailPageModel> = pages.filterNot { inResult(mode, it) }

/** What is written: exactly the preview's pages, in the preview's order and with its turns. */
internal fun pageSpecsOf(mode: String, pages: List<ThumbnailPageModel>): List<PageSpec> =
    resultOf(mode, pages).map { PageSpec(it.index, it.rotation) }

/**
 * Pages out of their original place: original page index to its original number (1-based), for each page of [result]
 * whose position among the kept pages is not where it was. Pages that only shifted because others were removed are
 * not "moved".
 */
internal fun movedFrom(result: List<ThumbnailPageModel>): Map<Int, Int> {
    val rank = result.map { it.index }.sorted().withIndex().associate { (position, original) -> original to position }
    return result.withIndex().filter { (position, page) -> rank[page.index] != position }.associate { (_, page) -> page.index to page.index + 1 }
}

/** [pages] with the page whose original index is [index] moved [delta] places among the pages of the result; unchanged at an end. */
internal fun movePageBy(mode: String, pages: List<ThumbnailPageModel>, index: Int, delta: Int): List<ThumbnailPageModel> {
    val slots = pages.indices.filter { inResult(mode, pages[it]) }
    val at = slots.indexOfFirst { pages[it].index == index }
    val to = at + delta
    if (at < 0 || to !in slots.indices) return pages
    return pages.toMutableList().also { list ->
        val a = slots[at]
        val b = slots[to]
        list[a] = pages[b]
        list[b] = pages[a]
    }
}

/** [pages] with the page [index] turned [quarterTurns] quarters clockwise (negative: anticlockwise). */
internal fun turnPageBy(pages: List<ThumbnailPageModel>, index: Int, quarterTurns: Int): List<ThumbnailPageModel> =
    pages.map { if (it.index == index) it.copy(rotation = Math.floorMod(it.rotation + 90 * quarterTurns, 360)) else it }

/** [pages] with the page [index] taken out of the result ([kept] false) or put back. */
internal fun keepPage(pages: List<ThumbnailPageModel>, index: Int, kept: Boolean): List<ThumbnailPageModel> =
    pages.map { if (it.index == index) it.copy(selected = kept) else it }

/** Where a page's controls act, and what they call. */
internal class PageEdits(
    val capabilities: PreviewCapabilities,
    val onMove: (index: Int, delta: Int) -> Unit,
    val onTurn: (index: Int, quarterTurns: Int) -> Unit,
    val onRemove: (index: Int) -> Unit,
    /** Puts the page removed last back, unless something else was done since. */
    val onUndoRemove: () -> Unit = {}
)

internal const val PREVIEW_LIST_TAG = "organizer_preview_list"
internal const val PREVIEW_SAVE_TAG = "organizer_preview_save"
internal const val PREVIEW_PAGE_BAR_TAG = "organizer_preview_page_bar"
internal const val PREVIEW_CONTROL_TAG = "organizer_preview_control"
internal const val PREVIEW_REMOVED_TAG = "organizer_preview_removed"
internal const val PAGE_NOT_SHOWN_TAG = "organizer_page_not_shown"
internal const val PAGE_LOADING_TAG = "organizer_page_loading"
internal const val VIEWER_DELETE_TAG = "organizer_viewer_delete"
internal const val VIEWER_CONTROL_TAG = "organizer_viewer_control"
internal const val VIEWER_UNDO_TAG = "organizer_viewer_undo"
private const val UNDO_SHOWN_MS = 8_000L
internal const val REVIEW_CHANGED_ONLY_TAG = "review_changed_only"

private const val PREVIEW_WIDTH = 720
private const val VIEWER_WIDTH = 1400
private const val DEFAULT_ASPECT = 0.707f

/**
 * The preview step: the result's pages large, a strip of removed pages with Restore, and the final Save underneath.
 * [render] gives a page's bitmap off the main thread; it caches (the PDF session's LRU cache owns and trims the bitmaps,
 * so none is recycled here), and a turn is drawn on the cached bitmap rather than re-rendering.
 */
@Composable
internal fun OrganizerPreviewPane(
    mode: String,
    pages: List<ThumbnailPageModel>,
    render: suspend (index: Int, width: Int) -> Bitmap?,
    edits: PageEdits,
    onRestore: (index: Int) -> Unit,
    onOpen: (index: Int) -> Unit,
    saveLabel: String,
    saveEnabled: Boolean,
    /** Why Save is off, shown calmly above it; null when Save is on. */
    saveReason: String?,
    reasonIsError: Boolean,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    isNew: (index: Int) -> Boolean = { false },
    /** The line over the pages: how to use this view. */
    hint: String = stringResource(R.string.orgp_hint),
    /** A note under a page's title (Crop pages: "kept whole"), or null. */
    noteFor: (index: Int) -> String? = { null },
    /** How tall the Save area at the foot is, in pixels, so the caller's messages can stay clear of it. */
    onSaveHeight: (Int) -> Unit = {}
) {
    val result = resultOf(mode, pages)
    val removed = removedOf(mode, pages)
    val moved = remember(mode, pages.toList()) { movedFrom(result) }
    val aspects = remember { mutableStateMapOf<Int, Float>() }
    var removedOpen by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        )
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().moreBelowFade(listState, MaterialTheme.colorScheme.background).testTag(PREVIEW_LIST_TAG),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (removed.isNotEmpty()) {
                item(key = "removed", contentType = "removed") {
                    RemovedStrip(removed, removedOpen, { removedOpen = !removedOpen }, render, aspects, onRestore)
                }
            }
            if (result.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    Text(
                        stringResource(R.string.orgp_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp)
                    )
                }
            }
            items(result, key = { it.index }, contentType = { "page" }) { page ->
                val position = result.indexOfFirst { it.index == page.index } + 1
                PreviewPageCard(
                    page = page,
                    position = position,
                    total = result.size,
                    movedFrom = moved[page.index],
                    isNew = isNew(page.index),
                    note = noteFor(page.index),
                    render = render,
                    aspects = aspects,
                    edits = edits,
                    onOpen = { onOpen(page.index) }
                )
            }
        }
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().onSizeChanged { onSaveHeight(it.height) }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (saveReason != null) {
                    Text(
                        saveReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (reasonIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onSave,
                    enabled = saveEnabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(PREVIEW_SAVE_TAG)
                ) { Text(saveLabel, textAlign = TextAlign.Center) }
            }
        }
    }
}

/** A page's bitmap, drawn off the main thread when it scrolls into view; its shape is remembered so the row keeps its size. */
@Composable
private fun rememberPageBitmap(index: Int, width: Int, render: suspend (Int, Int) -> Bitmap?, aspects: MutableMap<Int, Float>): PageImage {
    val latestRender by rememberUpdatedState(render)
    var attempt by remember(index, width) { mutableIntStateOf(0) }
    val image by produceState(PageImage(), index, width, attempt) {
        value = PageImage()
        val drawn = withContext(BackgroundWork.thumbnails) { latestRender(index, width) }
        drawn?.let { aspects[index] = it.width.toFloat() / it.height }
        value = PageImage(drawn, failed = drawn == null, retry = { attempt++ })
    }
    return image
}

/** A page on its way ([bitmap] null, not [failed]), drawn, or one that could not be drawn; [retry] draws it again. */
private class PageImage(val bitmap: Bitmap? = null, val failed: Boolean = false, val retry: () -> Unit = {})

/** Said in place of a page that could not be drawn, instead of a loading animation that never ends. */
@Composable
internal fun PageNotShown(retry: () -> Unit, colour: androidx.compose.ui.graphics.Color, action: androidx.compose.ui.graphics.Color) {
    Column(Modifier.padding(16.dp).testTag(PAGE_NOT_SHOWN_TAG), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.orgp_page_not_shown), color = colour, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        TextButton(onClick = retry, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.tools_failure_try_again), color = action) }
    }
}

/** The page's box shape: the page's own, or turned on its side when [rotation] is a quarter turn. */
private fun turnedAspect(aspect: Float, rotation: Int): Float = if (rotation % 180 == 0) aspect else 1f / aspect

@Composable
private fun PreviewPageCard(
    page: ThumbnailPageModel,
    position: Int,
    total: Int,
    movedFrom: Int?,
    isNew: Boolean,
    note: String?,
    render: suspend (Int, Int) -> Bitmap?,
    aspects: MutableMap<Int, Float>,
    edits: PageEdits,
    onOpen: () -> Unit
) {
    val image = rememberPageBitmap(page.index, PREVIEW_WIDTH, render, aspects)
    val aspect = turnedAspect(aspects[page.index] ?: DEFAULT_ASPECT, page.rotation)
    val pageOf = stringResource(R.string.orgp_page_of, position, total)
    val up = stringResource(R.string.orgp_move_up, position)
    val down = stringResource(R.string.orgp_move_down, position)
    val left = stringResource(R.string.orgp_rotate_left, position)
    val right = stringResource(R.string.orgp_rotate_right, position)
    val remove = stringResource(R.string.orgp_remove, position)
    val caps = edits.capabilities
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .semantics {
                    contentDescription = pageOf
                    // The same edits as the buttons, offered as TalkBack actions on the page itself.
                    customActions = buildList {
                        if (caps.canMove && position > 1) add(CustomAccessibilityAction(up) { edits.onMove(page.index, -1); true })
                        if (caps.canMove && position < total) add(CustomAccessibilityAction(down) { edits.onMove(page.index, 1); true })
                        if (caps.canRotate) {
                            add(CustomAccessibilityAction(left) { edits.onTurn(page.index, -1); true })
                            add(CustomAccessibilityAction(right) { edits.onTurn(page.index, 1); true })
                        }
                        if (caps.canRemove) add(CustomAccessibilityAction(remove) { edits.onRemove(page.index); true })
                    }
                }
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(onClickLabel = stringResource(R.string.tools_organizer_preview_page, position), onClick = onOpen),
                    contentAlignment = Alignment.Center
                ) {
                    val bitmap = image.bitmap
                    if (bitmap != null) {
                        TurnedPage(bitmap, page.rotation, stringResource(R.string.orgp_page_image, position), Modifier.fillMaxSize())
                    } else if (image.failed) {
                        PageNotShown(image.retry, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary)
                    } else {
                        // The shimmer alone looked like an empty page: the app's own loading picture goes in the middle.
                        LoadingShimmer(Modifier.matchParentSize())
                        FileLoadingAnimation(Modifier.testTag(PAGE_LOADING_TAG), size = 88.dp)
                    }
                }
                Column(Modifier.testTag(PREVIEW_PAGE_BAR_TAG), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(pageOf, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                        if (isNew) NewBadge()
                    }
                    if (movedFrom != null) {
                        Text(stringResource(R.string.orgp_was, movedFrom), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PageControls(position, total, page.index, edits, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** The coloured "New" marker on pages added from a scan. */
@Composable
internal fun NewBadge(modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, modifier = modifier) {
        Text(
            stringResource(R.string.orgp_new),
            style = MaterialTheme.typography.labelSmall.cappedFontScale(),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/** The cached bitmap turned by [rotation] without re-rendering, shrunk exactly enough to fit its box. */
@Composable
internal fun TurnedPage(bitmap: Bitmap, rotation: Int, description: String?, modifier: Modifier = Modifier, scale: Float = 1f, offset: Offset = Offset.Zero) {
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = modifier.graphicsLayer {
            rotationZ = rotation.toFloat()
            val fit = turnedFitScale(bitmap.width, bitmap.height, size.width, size.height, rotation)
            scaleX = fit * scale
            scaleY = fit * scale
            translationX = offset.x
            translationY = offset.y
        }
    )
}

/** Move up, Move down, Rotate left, Rotate right and Remove for one page: 48 dp targets, spread over the row. */
@Composable
internal fun PageControls(
    position: Int,
    total: Int,
    index: Int,
    edits: PageEdits,
    tint: androidx.compose.ui.graphics.Color,
    removeTint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val caps = edits.capabilities
    if (!caps.canMove && !caps.canRotate && !caps.canRemove) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        if (caps.canMove) {
            ControlButton(Icons.Default.KeyboardArrowUp, stringResource(R.string.orgp_move_up, position), position > 1, tint) { edits.onMove(index, -1) }
            ControlButton(Icons.Default.KeyboardArrowDown, stringResource(R.string.orgp_move_down, position), position < total, tint) { edits.onMove(index, 1) }
        }
        if (caps.canRotate) {
            ControlButton(Icons.AutoMirrored.Filled.RotateLeft, stringResource(R.string.orgp_rotate_left, position), true, tint) { edits.onTurn(index, -1) }
            ControlButton(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.orgp_rotate_right, position), true, tint) { edits.onTurn(index, 1) }
        }
        if (caps.canRemove) {
            ControlButton(Icons.Default.Delete, stringResource(R.string.orgp_remove, position), true, removeTint) { edits.onRemove(index) }
        }
    }
}

@Composable
private fun ControlButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.requiredSize(48.dp).testTag(PREVIEW_CONTROL_TAG)) {
        Icon(icon, contentDescription = label, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

/** The collapsed "Removed pages (n)" strip: each removed page with a Restore button. */
@Composable
private fun RemovedStrip(
    removed: List<ThumbnailPageModel>,
    open: Boolean,
    onToggle: () -> Unit,
    render: suspend (Int, Int) -> Bitmap?,
    aspects: MutableMap<Int, Float>,
    onRestore: (Int) -> Unit
) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth().testTag(PREVIEW_REMOVED_TAG)) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onToggle).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.orgp_removed_title, removed.size),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (open) {
                removed.forEach { page ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val bitmap = rememberPageBitmap(page.index, 240, render, aspects).bitmap
                        Box(Modifier.size(width = 40.dp, height = 52.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                            if (bitmap != null) TurnedPage(bitmap, page.rotation, null, Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.tools_page_number, page.index + 1), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onRestore(page.index) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.orgp_restore_short))
                        }
                    }
                }
            }
        }
    }
}

/**
 * A page opened full screen: swipe between the result's pages, pinch or double-tap to zoom, and the same controls as
 * in the list. The page being viewed is followed when it moves, and the viewer closes when no page is left.
 */
@Composable
internal fun OrganizerPageViewer(
    result: List<ThumbnailPageModel>,
    startIndex: Int,
    render: suspend (index: Int, width: Int) -> Bitmap?,
    edits: PageEdits,
    onDismiss: () -> Unit
) {
    if (result.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val pagerState = rememberPagerState(initialPage = result.indexOfFirst { it.index == startIndex }.coerceAtLeast(0)) { result.size }
    val aspects = remember { mutableStateMapOf<Int, Float>() }
    val current = result.getOrNull(pagerState.currentPage) ?: result.last()
    // The screen's own "removed, Undo" message is behind this dialog, so the viewer shows one itself.
    var removedPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(removedPage) { if (removedPage != null) { delay(UNDO_SHOWN_MS); removedPage = null } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DarkDialogBars()
        Column(Modifier.fillMaxSize().background(DarkChrome.backdrop).statusBarsPadding().navigationBarsPadding().displayCutoutPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.orgp_page_of, pagerState.currentPage + 1, result.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = DarkChrome.text,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.requiredSize(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close), tint = DarkChrome.text)
                }
            }
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxWidth(), key = { result.getOrNull(it)?.index ?: -1 }) { slot ->
                val page = result.getOrNull(slot)
                if (page != null) {
                    val image = rememberPageBitmap(page.index, VIEWER_WIDTH, render, aspects)
                    if (image.failed) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PageNotShown(image.retry, DarkChrome.text, DarkChrome.highlight) }
                    } else ZoomablePage(image.bitmap, page.rotation, stringResource(R.string.orgp_page_image, slot + 1))
                }
            }
            removedPage?.let { number ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(DarkChrome.panel, RoundedCornerShape(12.dp))
                        .padding(start = 16.dp, end = 4.dp).testTag(VIEWER_UNDO_TAG),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.orgp_removed_snackbar, number), color = DarkChrome.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    TextButton(onClick = { removedPage = null; edits.onUndoRemove() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.common_undo), color = DarkChrome.highlight, fontWeight = FontWeight.Bold)
                    }
                }
            }
            ViewerControls(
                position = pagerState.currentPage + 1,
                total = result.size,
                index = current.index,
                // Any other edit makes the Undo stale, so its message goes.
                edits = PageEdits(
                    edits.capabilities,
                    onMove = { i, delta -> removedPage = null; edits.onMove(i, delta) },
                    onTurn = { i, quarters -> removedPage = null; edits.onTurn(i, quarters) },
                    onRemove = { i -> removedPage = pagerState.currentPage + 1; edits.onRemove(i) }
                )
            )
        }
    }
}

/** The dark viewer's controls, each an icon over its name, with "Delete page" as a red button of its own under them. */
@Composable
private fun ViewerControls(position: Int, total: Int, index: Int, edits: PageEdits) {
    val caps = edits.capabilities
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (caps.canMove || caps.canRotate) {
            Row(Modifier.fillMaxWidth()) {
                if (caps.canMove) {
                    ViewerControl(Icons.Default.KeyboardArrowUp, stringResource(R.string.a11y_move_up), position > 1) { edits.onMove(index, -1) }
                    ViewerControl(Icons.Default.KeyboardArrowDown, stringResource(R.string.a11y_move_down), position < total) { edits.onMove(index, 1) }
                }
                if (caps.canRotate) {
                    ViewerControl(Icons.AutoMirrored.Filled.RotateLeft, stringResource(R.string.prp_rotate_left)) { edits.onTurn(index, -1) }
                    ViewerControl(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.prp_rotate_right)) { edits.onTurn(index, 1) }
                }
            }
        }
        if (caps.canRemove) {
            Button(
                onClick = { edits.onRemove(index) },
                colors = ButtonDefaults.buttonColors(containerColor = DarkChrome.danger, contentColor = DarkChrome.text),
                modifier = Modifier.heightIn(min = 52.dp).testTag(VIEWER_DELETE_TAG)
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.doc_delete_page), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RowScope.ViewerControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val tint = if (enabled) DarkChrome.text else DarkChrome.disabledText
    Column(
        Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp).testTag(VIEWER_CONTROL_TAG),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

/** A page with pinch zoom, pan while zoomed and double-tap to zoom in or reset; one finger at normal size is left to the pager. */
@Composable
private fun ZoomablePage(bitmap: Bitmap?, rotation: Int, description: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1f) {
                            val next = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                            val limit = Offset(size.width * (next - 1f) / 2f, size.height * (next - 1f) / 2f)
                            val moved = offset + event.calculatePan()
                            offset = if (next <= 1f) Offset.Zero else Offset(moved.x.coerceIn(-limit.x, limit.x), moved.y.coerceIn(-limit.y, limit.y))
                            scale = next
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) TurnedPage(bitmap, rotation, description, Modifier.fillMaxSize().padding(8.dp), scale, offset)
        else FileLoadingAnimation(size = 96.dp, onDark = true)
    }
}

/** "Save PDF (n pages)", or the tool's own count for Extract and Delete pages. */
@Composable
internal fun savePdfLabel(mode: String, keptCount: Int, total: Int): String = when (mode) {
    "extract" -> stringResource(R.string.tools_organizer_extract_count, keptCount)
    "delete" -> pluralStringResource(R.plurals.orgp_save_pdf, keptCount, keptCount)
    "rotate" -> pluralStringResource(R.plurals.orgp_save_pdf, total, total)
    else -> pluralStringResource(R.plurals.orgp_save_pdf, keptCount, keptCount)
}

/** Pages (the grid, to arrange) or Preview (the result, to check): two chips whose selection is the fill alone, with a fixed icon each. */
@Composable
internal fun OrganizerViewSwitch(view: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple("grid", R.string.orgp_view_pages, Icons.Default.GridView),
            Triple("preview", R.string.orgp_view_preview, Icons.Default.Visibility)
        ).forEach { (id, label, icon) ->
            FilterChip(
                selected = view == id,
                onClick = { onChange(id) },
                label = { Text(stringResource(label), maxLines = 1) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }
    }
}

/**
 * The shared "check before you save" screen for tools that change how pages look: every page of the result large, one per
 * row, "Page n of N" (an optional [noteFor] line under it), a tap opening the page full screen with zoom, Back to edit,
 * and a confirm button the caller words ("Add page numbers", "Save PDF (N pages)"). [render] gives page n of the result,
 * drawn on the fly or read from a temporary PDF; it is called off the main thread.
 */
@Composable
internal fun ResultPreviewScreen(
    title: String,
    pageCount: Int,
    render: suspend (index: Int, width: Int) -> Bitmap?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    hint: String = stringResource(R.string.orgp_result_hint),
    noteFor: (index: Int) -> String? = { null },
    /** The unchanged pages: when given, a Result / Original switch sits under the title (T2). */
    originalRender: (suspend (index: Int, width: Int) -> Bitmap?)? = null,
    /**
     * Editor mode (Review and save): the pages that differ from the open file. Given, a "Changed pages only" filter sits
     * under the title, and each page says "Page n of N" with its real number.
     */
    changedPages: Set<Int>? = null,
    /** Editor mode: a tap on a page returns to that page in the editor instead of opening it full screen. */
    onOpenPage: ((index: Int) -> Unit)? = null
) {
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    var changedOnly by rememberSaveable { mutableStateOf(false) }
    val shownRender = if (showOriginal && originalRender != null) originalRender else render
    val pages = remember(pageCount, changedPages, changedOnly) {
        (0 until pageCount).filter { !changedOnly || changedPages == null || it in changedPages }.map { ThumbnailPageModel(it) }
    }
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val pageNote: (Int) -> String? = if (changedPages != null) {
        { index -> noteFor(index) ?: resources.getString(R.string.viewer_page_of, index + 1, pageCount) }
    } else noteFor
    val none = remember { PageEdits(PreviewCapabilities(canMove = false, canRotate = false, canRemove = false), { _, _ -> }, { _, _ -> }, {}) }
    var viewerId by remember { mutableStateOf<Int?>(null) }
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.orgp_back_to_edit))
                    }
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 3, modifier = Modifier.weight(1f))
                    // Where its words are long (large text, some languages) the arrow, which does the same, stands alone: the
                    // title needs the room.
                    val back = stringResource(R.string.orgp_back_to_edit)
                    val backWidth = rememberTextMeasurer().measure(back, MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false).size.width
                    if (with(LocalDensity.current) { backWidth.toDp() } <= 112.dp) TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text(back, maxLines = 1) }
                }
                if (originalRender != null) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        SegmentedChoice(
                            options = listOf(false to stringResource(R.string.img_tool_result), true to stringResource(R.string.img_tool_original)),
                            selected = showOriginal,
                            onSelect = { showOriginal = it }
                        )
                    }
                }
                if (changedPages != null) {
                    FilterChip(
                        selected = changedOnly,
                        onClick = { changedOnly = !changedOnly },
                        label = { Text(stringResource(R.string.review_changed_only), maxLines = 1) },
                        modifier = Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag(REVIEW_CHANGED_ONLY_TAG)
                    )
                }
                // Keyed on the switch so the pages are drawn again from the other source.
                key(showOriginal) {
                    OrganizerPreviewPane(
                        mode = "result", pages = pages, render = shownRender, edits = none, onRestore = {}, onOpen = { if (onOpenPage != null) onOpenPage(it) else viewerId = it },
                        saveLabel = confirmLabel, saveEnabled = pageCount > 0, saveReason = null, reasonIsError = false, onSave = onConfirm,
                        modifier = Modifier.weight(1f), hint = hint, noteFor = pageNote
                    )
                }
            }
        }
    }
    viewerId?.let { id -> OrganizerPageViewer(pages, id, shownRender, none) { viewerId = null } }
}
