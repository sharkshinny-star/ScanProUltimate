package com.example.scanpro.feature.document

import com.example.scanpro.core.designsystem.scenes.PagePictureWait
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import com.example.scanpro.core.ui.DarkDialogBars
import com.example.scanpro.core.ui.PageThumbStrip
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.AccentButton
import com.example.scanpro.core.designsystem.DarkChrome
import com.example.scanpro.core.designsystem.GlassIconButton
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.sideBarsPadding
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanPage
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The finished page, full screen: what is saved and exported, with the crop, filter and edits applied. A tap on a page
 * in the document used to open the crop editor, which shows the original photo with the outline on it, so a cropped
 * page looked uncropped when opened. Here the result is shown, pinch zooms, and Crop opens the editor on purpose.
 */
@Composable
internal fun PagePreviewDialog(
    pages: List<ScanPage>,
    index: Int,
    onDismiss: () -> Unit,
    onCrop: () -> Unit,
    /** Called with the page's index when the reader swipes or taps another page in the strip; null: a single page, no strip. */
    onPage: ((index: Int) -> Unit)?
) {
    val count = pages.size
    val pagerState = rememberPagerState(initialPage = index.coerceIn(0, (count - 1).coerceAtLeast(0))) { count }
    // The document's selected page and the pager follow each other.
    LaunchedEffect(index, count) { if (index in 0 until count && pagerState.currentPage != index) pagerState.scrollToPage(index) }
    val latestOnPage by rememberUpdatedState(onPage)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { settled -> if (settled != index && settled in 0 until count) latestOnPage?.invoke(settled) }
    }
    val page = pages.getOrNull(pagerState.currentPage) ?: pages.first()
    val shownIndex = pagerState.currentPage
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Keyed by the page object, so a re-rendered page (new crop, filter) is decoded again.
        var decodeFailed by remember(page) { mutableStateOf(false) }
        val bitmap by produceState<Bitmap?>(initialValue = null, page) {
            value = withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeOrientedScaled(page.imagePath, 2400) }.getOrNull() }
            decodeFailed = value == null
        }
        var viewport by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
        val canCompare = page.filter != PageFilter.ORIGINAL || !page.adjustments.isNeutral()
        var holdingOriginal by remember(page.id) { mutableStateOf(false) }
        var lockedOriginal by remember(page.id) { mutableStateOf(false) }
        var compareEverRequested by remember(page.id, page.sourcePath, page.rotationDegrees, page.crop) { mutableStateOf(false) }
        val comparing = canCompare && (holdingOriginal || lockedOriginal)
        if (comparing && !compareEverRequested) compareEverRequested = true
        val originalBitmap by produceState<Bitmap?>(
            initialValue = null,
            page.id,
            page.sourcePath,
            page.rotationDegrees,
            page.crop,
            compareEverRequested
        ) {
            if (!compareEverRequested) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    ImageProcessor.preparePreviewBase(File(page.sourcePath), page.rotationDegrees, page.crop, maxDimension = 1800)
                }.getOrNull()
            }
        }
        var scale by remember(page.id) { mutableFloatStateOf(1f) }
        var offset by remember(page.id) { mutableStateOf(Offset.Zero) }
        val pagePreview = stringResource(R.string.a11y_page_preview)

        DarkDialogBars()
        Column(Modifier.fillMaxSize().background(DarkChrome.backdrop)) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().sideBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back), onClick = onDismiss)
                Text(
                    stringResource(R.string.viewer_page_of, shownIndex + 1, count),
                    color = DarkChrome.text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 12.dp).weight(1f)
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .onSizeChanged { viewport = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
                    .pointerInput(page.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            // Kept so the page cannot be dragged off the screen and lost.
                            offset = if (scale == 1f) Offset.Zero else clampPan(offset + pan, scale, viewport)
                        }
                    }
                    .pointerInput(page.id) {
                        // Double tap toggles between fitted and 2.5x.
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1f) { scale = 1f; offset = Offset.Zero } else { scale = 2.5f; offset = clampPan(offset, scale, viewport) }
                        })
                    },
                contentAlignment = Alignment.Center
            ) {
                HorizontalPager(
                    state = pagerState,
                    // Pinched in, a drag pans the page; the pager takes over again at fit size.
                    userScrollEnabled = scale <= 1.01f,
                    beyondViewportPageCount = 0,
                    key = { pages[it].id },
                    modifier = Modifier.fillMaxSize()
                ) { slot ->
                    val isShown = slot == pagerState.currentPage
                    val slotPage = pages[slot]
                    val slotBitmap = if (isShown) bitmap else null
                    val other by produceState<Bitmap?>(initialValue = null, slotPage, isShown) {
                        value = if (isShown) null else withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeOrientedScaled(slotPage.imagePath, 1200) }.getOrNull() }
                    }
                    val shownBitmap = if (isShown) (if (comparing) (originalBitmap ?: slotBitmap) else slotBitmap) else other
                    shownBitmap?.let { image ->
                        Image(
                            bitmap = image.asImageBitmap(),
                            contentDescription = pagePreview,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                if (isShown) {
                                    scaleX = scale; scaleY = scale
                                    translationX = offset.x; translationY = offset.y
                                }
                            }
                        )
                    } ?: PagePictureWait(isShown && decodeFailed, onDark = true)
                }
            }
            if (onPage != null && count > 1) {
                PageThumbStrip(
                    pageCount = count,
                    currentPage = shownIndex,
                    onJump = { target -> latestOnPage?.invoke(target) },
                    cacheKey = pages,
                    thumbnail = { i -> ImageProcessor.decodeOrientedScaled(pages[i].imagePath, 96) },
                    // Pictures in files of their own: two can be read side by side.
                    drawsAtOnce = 2,
                    floating = false,
                    modifier = Modifier.fillMaxWidth().background(DarkChrome.panel).sideBarsPadding().testTag(PAGE_PREVIEW_STRIP_TAG)
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(DarkChrome.panel)
                    .bottomBarPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Spacer(Modifier.weight(1f))
                if (canCompare) {
                    val originalLabel = stringResource(R.string.img_tool_original)
                    val onText = stringResource(R.string.scan_review_state_on)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (comparing) MaterialTheme.colorScheme.primary else DarkChrome.panel,
                        contentColor = if (comparing) MaterialTheme.colorScheme.onPrimary else DarkChrome.text,
                        border = BorderStroke(1.dp, if (comparing) MaterialTheme.colorScheme.primary else DarkChrome.text.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(50))
                            .pointerInput(page.id) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val startedAt = down.uptimeMillis
                                    holdingOriginal = true
                                    val up = waitForUpOrCancellation()
                                    holdingOriginal = false
                                    if (up != null) {
                                        lockedOriginal = if (up.uptimeMillis - startedAt < 220L) !lockedOriginal else false
                                    }
                                }
                            }
                            .semantics(mergeDescendants = true) {
                                contentDescription = originalLabel
                                if (comparing) stateDescription = onText
                                onClick(label = originalLabel) {
                                    lockedOriginal = !lockedOriginal
                                    true
                                }
                            }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Compare, contentDescription = null)
                            Text(originalLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                AccentButton(stringResource(R.string.doc_crop), onClick = onCrop)
            }
        }
    }
}

/** The test tag of the filmstrip under the full-screen page. */
internal const val PAGE_PREVIEW_STRIP_TAG = "pagePreviewStrip"

/**
 * [pan] limited so a page shown at [scale] in a [viewport] keeps overlapping it: it can be dragged only as far as its
 * zoomed edge reaches the viewport's edge, so it cannot be lost off the screen.
 */
internal fun clampPan(pan: Offset, scale: Float, viewport: androidx.compose.ui.geometry.Size): Offset {
    val maxX = viewport.width * (scale - 1f).coerceAtLeast(0f) / 2f
    val maxY = viewport.height * (scale - 1f).coerceAtLeast(0f) / 2f
    return Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
}
