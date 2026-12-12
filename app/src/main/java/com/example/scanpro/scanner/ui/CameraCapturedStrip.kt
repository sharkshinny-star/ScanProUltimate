package com.example.scanpro.scanner.ui

import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.cachedThumbnail
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.LruCache
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.ContentScale
import com.example.scanpro.core.memory.MemoryTrim

/** Last in, first out: the removals still waiting for Undo, so a second removal does not make the first final (D04). */
internal class RemovalStack<T> {
    private val items = ArrayList<T>()
    val size: Int get() = items.size
    fun push(item: T) { items += item }
    fun pop(): T? = if (items.isEmpty()) null else items.removeAt(items.lastIndex)
    /** Every item, oldest first, and the stack is empty after. */
    fun drain(): List<T> = items.toList().also { items.clear() }
}

/** A page removed from the strip, held until Undo or the timeout (R30). */
internal class PendingDelete(val uri: Uri, val index: Int, val quad: CropQuad?, val filter: PageFilter?, val adjustments: PageAdjustments?, val wasComposite: Boolean)

/** Memory the camera's page strip may spend on thumbnails: 8 MB, about a hundred, like the review's filmstrip. */
private const val STRIP_THUMBNAIL_CACHE_BYTES = 8 * 1024 * 1024

/**
 * The page strip's thumbnails, bounded by size: a camera session can run to a hundred pages, and every new outline or
 * filter adds an entry. A thumbnail let go is not recycled, as the strip may still be drawing it.
 */
internal fun capturedStripCache(): LruCache<String, Bitmap> =
    // Tracked, so it is emptied when the system runs short of memory, like the review screen's cache (R109).
    MemoryTrim.track(object : LruCache<String, Bitmap>(STRIP_THUMBNAIL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    })

/**
 * The pages so far (R30, after Adobe Scan and Genius Scan): each drawn cut out and filtered the way it will be saved,
 * redrawn when its outline arrives from the background, with an amber mark on a page that needs a look (no outline
 * found, blurred, glare or too dark). Tap opens the review on it; a long press removes it, with Undo.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CapturedStrip(
    pages: List<Uri>,
    quads: Map<String, CropQuad>,
    filters: Map<String, PageFilter>,
    adjustments: Map<String, PageAdjustments> = emptyMap(),
    newPageAdjustments: PageAdjustments = PageAdjustments.DEFAULT,
    quality: Map<String, Set<PageIssue>>,
    sessionFilter: PageFilter?,
    onOpen: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    /** Rendered thumbnails; the camera screen passes one that outlives the strip (see [capturedStripCache]). */
    cache: LruCache<String, Bitmap> = remember { capturedStripCache() }
) {
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val deleteHint = stringResource(R.string.scan_strip_delete_hint)
    LaunchedEffect(pages.size) { if (pages.isNotEmpty()) listState.animateScrollToItem(pages.lastIndex) }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(2.dp)
    ) {
        itemsIndexed(pages, key = { _, uri -> uri.toString() }, contentType = { _, _ -> "captured_thumb" }) { index, uri ->
            val key = uri.toString()
            val quad = quads[key]
            val filter = filters[key] ?: sessionFilter ?: PageFilter.AUTO
            val pageAdjustments = adjustments[key] ?: newPageAdjustments
            val issues = quality[key].orEmpty()
            val flagged = (quad != null && quad.isIdentity()) || issues.isNotEmpty()
            val pageLabel = if (flagged) {
                stringResource(R.string.scan_quality_page_flagged, index + 1)
            } else {
                stringResource(R.string.scan_review_page_n, index + 1)
            }
            // Keyed on the whole outline (bends too), filter and adjustments, so the thumbnail is redrawn when any changes:
            // the cache outlives the strip, and an edge bent or enhancement toggled in review must show when returning.
            val cacheKey = "$key#$quad#$filter#$pageAdjustments"
            val bitmap by produceState<Bitmap?>(initialValue = cache.get(cacheKey), cacheKey) {
                // The previous picture stays until the one for the new outline or filter is ready (R102).
                cachedThumbnail(cache, cacheKey) {
                    withContext(Dispatchers.IO) {
                        val file = File(uri.path.orEmpty())
                        if (!file.exists()) return@withContext null
                        runCatching {
                            ImageProcessor.renderPreview(
                                source = file,
                                filter = filter,
                                manualRotationDegrees = 0,
                                crop = quad ?: CropQuad.DEFAULT,
                                adjustments = pageAdjustments,
                                maxDimension = 160
                            )
                        }.getOrNull() ?: runCatching {
                            ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 160)
                        }.getOrNull()
                    }
                }?.let { value = it }
            }
            Box(
                Modifier
                    // A new page fades in at the end and a removed one fades out while its neighbours close the gap (F146).
                    .animateItem()
                    .size(48.dp, 62.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(1.5.dp, if (flagged) QualityAmber else Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .combinedClickable(
                        onClick = { onOpen(index) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDelete(index)
                        }
                    )
                    .semantics {
                        contentDescription = "$pageLabel. $deleteHint"
                        customActions = listOf(
                            CustomAccessibilityAction(deleteHint) {
                                onDelete(index)
                                true
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                if (flagged) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = QualityAmber,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                            .size(14.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .padding(1.5.dp)
                    )
                }
                Text(
                    "${index + 1}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(topStart = 6.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}
