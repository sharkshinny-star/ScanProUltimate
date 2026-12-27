package com.example.scanpro.feature.tools.redact

import com.example.scanpro.feature.tools.ToolBarTitle
import com.example.scanpro.core.designsystem.onPaperAccent
import androidx.compose.foundation.layout.displayCutoutPadding
import com.example.scanpro.core.ui.rememberPdfPageRender
import com.example.scanpro.core.ui.PreviewedBackHandler
import com.example.scanpro.feature.tools.PageSizeCards
import com.example.scanpro.feature.tools.PageSizeOption
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.target
import android.graphics.Bitmap
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.unit.Dp
import com.example.scanpro.feature.tools.pages.OrganizerPreviewPane
import com.example.scanpro.feature.tools.pages.PageEdits
import com.example.scanpro.feature.tools.pages.PageNotShown
import com.example.scanpro.feature.tools.pages.PreviewCapabilities
import com.example.scanpro.feature.tools.pages.ThumbnailPageModel
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.imaging.CropFraction
import com.example.scanpro.imaging.CropPlan
import com.example.scanpro.imaging.PdfCropTools
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import androidx.compose.ui.geometry.CornerRadius

/** Width the page being cropped is drawn at, and the strip's thumbnails. */
private const val EDITOR_PAGE_WIDTH = 1000
private const val STRIP_THUMB_WIDTH = 120

internal const val CROP_PAGE_AREA_TAG = "crop_page_area"
internal const val CROP_SCOPE_ROW_TAG = "crop_scope_row"

/** The gap between the page and the edge of the crop frame's box; the handles are drawn in it. */
internal val CROP_PAGE_INSET = 12.dp

/** The crop box's height for a page of [aspect] (width / height) in a box [width] wide: the page fills the width, within what the screen can hold. */
internal fun cropBoxHeight(width: Dp, aspect: Float): Dp =
    ((width - CROP_PAGE_INSET * 2) / aspect.coerceIn(0.2f, 5f) + CROP_PAGE_INSET * 2).coerceIn(220.dp, 560.dp)

/**
 * Crop PDF pages chosen by hand (F241): the page large with a frame to drag (corners, sides, or inside to move it),
 * Previous and Next and a strip of every page to move between them, This page or All pages for what a drag changes,
 * Adjust or Preview to see the page as it will come out, and Reset. One crop can serve every page, and any page can
 * be given its own (or kept whole) while the rest share it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ManualCropSection(
    uri: Uri,
    pageCount: Int,
    plan: CropPlan,
    onPlanChange: (CropPlan) -> Unit,
    allPages: Boolean,
    onAllPagesChange: (Boolean) -> Unit,
    pageIndex: Int,
    onPageChange: (Int) -> Unit,
) {
    val context = LocalContext.current
    // One copy of the file for the editor and the strip, closed with them.
    // Try again opens the file afresh: [attempt] is the key of the session and of what is drawn from it.
    var attempt by remember(uri) { mutableIntStateOf(0) }
    var openFailed by remember(uri, attempt) { mutableStateOf(false) }
    val session by key(attempt) { rememberPdfPreviewSession(uri) { openFailed = true } }
    val index = pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    // Each picture and size is kept with the page it belongs to and used only while that page is shown: the previous
    // page's image under the new page's crop frame let a quick drag work from the wrong page's shape and size.
    val rendered by produceState<Pair<Int, Bitmap?>?>(null, session, index) {
        val open = session
        if (open == null) {
            value = null
            return@produceState
        }
        value = index to withContext(Dispatchers.IO) { open.render(index, EDITOR_PAGE_WIDTH) }
    }
    val page = rendered?.takeIf { it.first == index }?.second
    // The file did not open, or this page could not be drawn: say so instead of a loader that never ends.
    val pageFailed = openFailed || rendered?.let { it.first == index && it.second == null } == true
    val measured by produceState<Triple<Int, Int, Int>?>(null, session, index) {
        val open = session ?: return@produceState
        value = withContext(Dispatchers.IO) { open.pageSizePoints(index) }?.let { Triple(index, it.first, it.second) }
    }
    val pageSize = measured?.takeIf { it.first == index }?.let { it.second to it.third }
    var previewing by rememberSaveable { mutableStateOf(false) }
    // Back from "how it will look" goes to the frame, before it leaves the tool.
    PreviewedBackHandler(enabled = previewing) { previewing = false }

    // In All pages a drag changes the crop every page shares; in This page it gives this page a crop of its own.
    val shown = if (allPages) plan.all else plan.forPage(index)
    fun edit(crop: CropFraction) = onPlanChange(if (allPages) plan.withAll(crop) else plan.withPage(index, crop))
    val (widthPt, heightPt) = pageSize ?: (595 to 842)
    // Never smaller than the tool accepts (36 pt), nor than a twentieth of the page, so a handle stays grabbable.
    val minWidth = max(PdfCropTools.MIN_SIDE_PT / widthPt.coerceAtLeast(1), 0.05f).coerceAtMost(1f)
    val minHeight = max(PdfCropTools.MIN_SIDE_PT / heightPt.coerceAtLeast(1), 0.05f).coerceAtMost(1f)

    // R4-c: the page area comes first and is as high as the screen allows: the page row is one line, and the scope
    // (All pages / This page), the Adjust / Preview switch and the page-size cards, which most crops never touch, follow it.
    // F518: hold the frame to a page size (A4, Letter, Legal, upright or turned), as the owner's reference app does.
    var shape by rememberSaveable { mutableStateOf(CropShape.FREE) }
    var landscape by rememberSaveable { mutableStateOf(false) }
    val ratio = shape.fractionRatio(landscape, widthPt.toFloat(), heightPt.toFloat())

    // The page row stands close to its page: with the usual gap the page got less than 55 % of a small phone (F945).
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onPageChange(index - 1) }, enabled = index > 0) {
                Icon(Icons.AutoMirrored.Filled.NavigateBefore, stringResource(R.string.scan_review_previous_page))
            }
            Text(
                stringResource(R.string.viewer_page_of, index + 1, pageCount),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onPageChange(index + 1) }, enabled = index < pageCount - 1) {
                Icon(Icons.AutoMirrored.Filled.NavigateNext, stringResource(R.string.scan_review_next_page))
            }
        }
        // As tall as the page needs, so the page fills the width of the frame (it was drawn at about half in a fixed 380 dp box).
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            PageCropBox(
                bitmap = page,
                crop = shown,
                minWidth = minWidth,
                minHeight = minHeight,
                ratio = ratio,
                previewing = previewing,
                onChange = ::edit,
                failed = pageFailed,
                onRetry = { attempt++ },
                modifier = Modifier.fillMaxWidth().height(cropBoxHeight(maxWidth, widthPt.toFloat() / heightPt.coerceAtLeast(1))).testTag(CROP_PAGE_AREA_TAG)
            )
        }
    }
    SegmentedChoice(
        options = listOf(false to stringResource(R.string.edit_crop_adjust), true to stringResource(R.string.edit_crop_preview)),
        selected = previewing,
        onSelect = { previewing = it }
    )
    if (!previewing) ToolHint(stringResource(R.string.edit_crop_drag_hint))
    // What this page's crop is (shared, its own, whole), then the scope a drag changes.
    Text(
        stringResource(
            when {
                allPages && plan.hasOwn(index) -> R.string.edit_crop_status_keeps_own
                allPages -> R.string.edit_crop_status_shared_all
                plan.hasOwn(index) && plan.forPage(index).isWhole -> R.string.edit_crop_status_whole
                plan.hasOwn(index) -> R.string.edit_crop_status_own
                else -> R.string.edit_crop_status_shared_page
            }
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    SegmentedChoice(
        options = listOf(true to stringResource(R.string.edit_crop_scope_all), false to stringResource(R.string.edit_crop_scope_page)),
        selected = allPages,
        onSelect = onAllPagesChange,
        modifier = Modifier.testTag(CROP_SCOPE_ROW_TAG)
    )

    ToolSection(stringResource(R.string.edit_crop_shape)) {
        PageSizeCards(
            options = listOf(
                PageSizeOption(CropShape.FREE, stringResource(R.string.img_crop_free), note = stringResource(R.string.choice_page_any_shape)),
                PageSizeOption(CropShape.A4, stringResource(R.string.data_page_size_a4), 210, 297),
                PageSizeOption(CropShape.LETTER, stringResource(R.string.data_page_size_letter), 216, 279),
                PageSizeOption(CropShape.LEGAL, stringResource(R.string.data_page_size_legal), 216, 356)
            ),
            selected = shape,
            onSelect = { picked ->
                shape = picked
                picked.fractionRatio(landscape, widthPt.toFloat(), heightPt.toFloat())?.let { edit(fitCropRatio(shown, it)) }
            }
        )
        if (shape != CropShape.FREE) {
            SegmentedChoice(
                options = listOf(false to stringResource(R.string.cvt_portrait), true to stringResource(R.string.cvt_landscape)),
                selected = landscape,
                onSelect = { turned ->
                    landscape = turned
                    shape.fractionRatio(turned, widthPt.toFloat(), heightPt.toFloat())?.let { edit(fitCropRatio(shown, it)) }
                }
            )
        }
    }


    // Handed to the strip as something to read while it draws (see PageStrip).
    val latestPlan by rememberUpdatedState(plan)
    if (pageCount > 1) PageStrip(session, pageCount, index, { latestPlan }, onPageChange)

    if (pageSize != null) {
        Text(
            stringResource(
                R.string.edit_crop_page_size,
                index + 1,
                millimetres(widthPt.toFloat(), heightPt.toFloat()),
                millimetres(shown.width * widthPt, shown.height * heightPt)
            ),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (allPages) {
            OutlinedButton(onClick = { onPlanChange(plan.withAll(CropFraction.WHOLE)) }, enabled = !plan.all.isWhole) {
                Text(stringResource(R.string.edit_crop_reset_all_pages))
            }
        } else {
            OutlinedButton(onClick = { onPlanChange(plan.withPage(index, CropFraction.WHOLE)) }, enabled = !plan.forPage(index).isWhole) {
                Text(stringResource(R.string.edit_crop_reset_page))
            }
            if (plan.hasOwn(index)) {
                TextButton(onClick = { onPlanChange(plan.withoutPage(index)) }) { Text(stringResource(R.string.edit_crop_use_shared)) }
            }
        }
        if (!plan.isEmpty || plan.pages.isNotEmpty()) {
            TextButton(onClick = { onPlanChange(CropPlan()) }) { Text(stringResource(R.string.edit_crop_start_over)) }
        }
    }
    if (allPages && plan.pages.isNotEmpty()) {
        ToolHint(pluralStringResource(R.plurals.edit_crop_own_count, plan.pages.size, plan.pages.size))
        TextButton(onClick = { onPlanChange(plan.sameEverywhere()) }) { Text(stringResource(R.string.edit_crop_same_everywhere)) }
    }
    val cropped = plan.croppedCount(pageCount)
    Text(
        pluralStringResource(R.plurals.edit_crop_pages_cropped, pageCount, cropped, pageCount),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** "210 × 297 mm" for a size in points. */
@Composable
private fun millimetres(widthPt: Float, heightPt: Float): String =
    stringResource(R.string.edit_size_mm, (widthPt / PdfCropTools.PT_PER_MM).roundToInt(), (heightPt / PdfCropTools.PT_PER_MM).roundToInt())

/** Where a page of [bw] × [bh] pixels sits when fitted into [area], [inset] pixels in from every side. */
internal fun fitPage(area: IntSize, bw: Int, bh: Int, inset: Float): Rect? {
    val aw = area.width - 2 * inset
    val ah = area.height - 2 * inset
    if (aw <= 0f || ah <= 0f || bw <= 0 || bh <= 0) return null
    val scale = min(aw / bw, ah / bh)
    val w = bw * scale
    val h = bh * scale
    return Rect(Offset((area.width - w) / 2f, (area.height - h) / 2f), Size(w, h))
}

/** [crop] as a rectangle on the page drawn at [page]. */
private fun cropRect(page: Rect, crop: CropFraction) = Rect(
    page.left + crop.left * page.width,
    page.top + crop.top * page.height,
    page.left + crop.right * page.width,
    page.top + crop.bottom * page.height
)

/**
 * The page with its crop frame. A touch on the frame drags it; anywhere else it is left to the screen, so the page can
 * still be scrolled past. In Preview only what is kept is shown, as large as it fits.
 */
@Composable
internal fun PageCropBox(
    bitmap: Bitmap?,
    crop: CropFraction,
    minWidth: Float,
    minHeight: Float,
    ratio: Float?,
    previewing: Boolean,
    onChange: (CropFraction) -> Unit,
    modifier: Modifier,
    /** The page cannot be shown; [onRetry] opens the file again. */
    failed: Boolean = false,
    onRetry: () -> Unit = {},
) {
    val density = LocalDensity.current
    val inset = with(density) { CROP_PAGE_INSET.toPx() }
    val reach = with(density) { 28.dp.toPx() }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val pageRect = remember(area, bitmap) { bitmap?.let { fitPage(area, it.width, it.height, inset) } }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    // The gesture outlives recompositions; it reads the newest values through these.
    val latestCrop by rememberUpdatedState(crop)
    val latestRect by rememberUpdatedState(pageRect)
    val latestChange by rememberUpdatedState(onChange)
    val latestMinWidth by rememberUpdatedState(minWidth)
    val latestMinHeight by rememberUpdatedState(minHeight)
    val latestRatio by rememberUpdatedState(ratio)
    var dragging by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    // The frame and its knobs are drawn on the page, which is white in the dark theme too.
    val onPaper = onPaperAccent()
    val outline = MaterialTheme.colorScheme.outlineVariant
    val description = stringResource(if (previewing) R.string.edit_crop_preview else R.string.edit_crop_frame_description)

    Box(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .onSizeChanged { area = it }
            .semantics { contentDescription = description }
            .pointerInput(previewing) {
                if (previewing) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val rect = latestRect ?: return@awaitEachGesture
                    val handle = hitCropHandle(
                        latestCrop,
                        (down.position.x - rect.left) / rect.width,
                        (down.position.y - rect.top) / rect.height,
                        reach / rect.width,
                        reach / rect.height
                    ) ?: return@awaitEachGesture
                    down.consume()
                    var working = latestCrop
                    dragging = true
                    try {
                        drag(down.id) { change ->
                            val moved = change.positionChange()
                            val dx = moved.x / rect.width
                            val dy = moved.y / rect.height
                            working = latestRatio?.let { dragCropLocked(working, handle, dx, dy, it, latestMinWidth, latestMinHeight) }
                                ?: dragCrop(working, handle, dx, dy, latestMinWidth, latestMinHeight)
                            latestChange(working)
                            change.consume()
                        }
                    } finally {
                        dragging = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val rect = pageRect
        if (failed) {
            PageNotShown(onRetry, MaterialTheme.colorScheme.onSurfaceVariant, primary)
        } else if (image == null || rect == null) {
            PageOutlineArea(Modifier.padding(8.dp))
        } else {
            Canvas(Modifier.fillMaxSize()) {
                if (previewing) drawKeptPart(image, crop, inset, outline)
                else drawCropEditor(image, rect, crop, dragging, onPaper, outline)
            }
        }
    }
}

private fun DrawScope.drawCropEditor(image: ImageBitmap, page: Rect, crop: CropFraction, dragging: Boolean, primary: Color, outline: Color) {
    drawImage(
        image,
        dstOffset = IntOffset(page.left.roundToInt(), page.top.roundToInt()),
        dstSize = IntSize(page.width.roundToInt(), page.height.roundToInt())
    )
    drawRect(outline, page.topLeft, page.size, style = Stroke(1f))
    val kept = cropRect(page, crop)
    // What is cut away, darkened.
    val shade = Color.Black.copy(alpha = 0.5f)
    drawRect(shade, page.topLeft, Size(page.width, kept.top - page.top))
    drawRect(shade, Offset(page.left, kept.bottom), Size(page.width, page.bottom - kept.bottom))
    drawRect(shade, Offset(page.left, kept.top), Size(kept.left - page.left, kept.height))
    drawRect(shade, Offset(kept.right, kept.top), Size(page.right - kept.right, kept.height))
    val line = 2.dp.toPx()
    drawRect(primary, kept.topLeft, kept.size, style = Stroke(line))
    // Thirds while dragging, to line things up.
    if (dragging) {
        val guide = Color.White.copy(alpha = 0.7f)
        for (k in 1..2) {
            val x = kept.left + kept.width * k / 3f
            val y = kept.top + kept.height * k / 3f
            drawLine(guide, Offset(x, kept.top), Offset(x, kept.bottom), strokeWidth = 1.dp.toPx())
            drawLine(guide, Offset(kept.left, y), Offset(kept.right, y), strokeWidth = 1.dp.toPx())
        }
    }
    // Round handles on the corners, bars in the middle of the sides.
    val knob = 9.dp.toPx()
    listOf(kept.topLeft, kept.topRight, kept.bottomLeft, kept.bottomRight).forEach { centre ->
        drawCircle(Color.White, knob, centre)
        drawCircle(primary, knob, centre, style = Stroke(3.dp.toPx()))
    }
    val bar = 22.dp.toPx()
    val thick = 6.dp.toPx()
    val corner = CornerRadius(thick / 2f)
    fun bar(centre: Offset, horizontal: Boolean) {
        val size = if (horizontal) Size(bar, thick) else Size(thick, bar)
        val topLeft = Offset(centre.x - size.width / 2f, centre.y - size.height / 2f)
        drawRoundRect(Color.White, topLeft, size, corner)
        drawRoundRect(primary, topLeft, size, corner, style = Stroke(2.dp.toPx()))
    }
    bar(Offset(kept.center.x, kept.top), true)
    bar(Offset(kept.center.x, kept.bottom), true)
    bar(Offset(kept.left, kept.center.y), false)
    bar(Offset(kept.right, kept.center.y), false)
}

/** Only the part that is kept, fitted into the space: the page as it will come out. */
private fun DrawScope.drawKeptPart(image: ImageBitmap, crop: CropFraction, inset: Float, outline: Color) {
    val srcLeft = (crop.left * image.width).roundToInt().coerceIn(0, image.width - 1)
    val srcTop = (crop.top * image.height).roundToInt().coerceIn(0, image.height - 1)
    val srcWidth = (crop.width * image.width).roundToInt().coerceIn(1, image.width - srcLeft)
    val srcHeight = (crop.height * image.height).roundToInt().coerceIn(1, image.height - srcTop)
    val target = fitPage(IntSize(size.width.roundToInt(), size.height.roundToInt()), srcWidth, srcHeight, inset) ?: return
    drawRoundRect(Color.Black.copy(alpha = 0.12f), target.topLeft + Offset(0f, 6f), target.size, CornerRadius(6f))
    drawImage(
        image,
        srcOffset = IntOffset(srcLeft, srcTop),
        srcSize = IntSize(srcWidth, srcHeight),
        dstOffset = IntOffset(target.left.roundToInt(), target.top.roundToInt()),
        dstSize = IntSize(target.width.roundToInt(), target.height.roundToInt())
    )
    drawRect(outline, target.topLeft, target.size, style = Stroke(1f))
}

/**
 * Every page small, with its crop outlined; the page being cropped is ringed, and a tap goes to a page. [plan] is read
 * while the thumbnails draw: a frame drag changes it on every move, which used to compose every thumbnail again each
 * time; now they are only drawn again.
 */
@Composable
private fun PageStrip(session: PdfPreviewSession?, pageCount: Int, current: Int, plan: () -> CropPlan, onPick: (Int) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(current) { listState.animateScrollToItem((current - 2).coerceAtLeast(0)) }
    val primary = MaterialTheme.colorScheme.primary
    val onPaper = onPaperAccent()
    val outline = MaterialTheme.colorScheme.outlineVariant
    val shape = RoundedCornerShape(8.dp)
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(pageCount, key = { it }) { i ->
            // On the two low-priority thumbnail threads, as in Organise pages. On Dispatchers.IO a fling through a long
            // PDF started a render for every page passed, each waiting for the session's lock where it could not be
            // cancelled, and the page being cropped waited behind them; a thumbnail scrolled away before its turn is
            // now dropped unrendered.
            val thumb by produceState<Bitmap?>(null, session, i) {
                val open = session ?: return@produceState
                value = withContext(BackgroundWork.thumbnails) {
                    ensureActive()
                    open.render(i, STRIP_THUMB_WIDTH)
                }
            }
            val image = remember(thumb) { thumb?.asImageBitmap() }
            val label = stringResource(R.string.viewer_page_of, i + 1, pageCount)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(width = 52.dp, height = 70.dp)
                        .clip(shape)
                        .border(if (i == current) 2.dp else 1.dp, if (i == current) primary else outline, shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onPick(i) }
                        .semantics { contentDescription = label }
                ) {
                    if (image != null) {
                        Canvas(Modifier.fillMaxSize()) {
                            val page = fitPage(IntSize(size.width.roundToInt(), size.height.roundToInt()), image.width, image.height, 2.dp.toPx())
                                ?: return@Canvas
                            drawImage(
                                image,
                                dstOffset = IntOffset(page.left.roundToInt(), page.top.roundToInt()),
                                dstSize = IntSize(page.width.roundToInt(), page.height.roundToInt())
                            )
                            val crop = plan().forPage(i)
                            if (!crop.isWhole) {
                                val kept = cropRect(page, crop)
                                drawRect(Color.Black.copy(alpha = 0.35f), page.topLeft, Size(page.width, kept.top - page.top))
                                drawRect(Color.Black.copy(alpha = 0.35f), Offset(page.left, kept.bottom), Size(page.width, page.bottom - kept.bottom))
                                drawRect(onPaper, kept.topLeft, kept.size, style = Stroke(1.5.dp.toPx()))
                            }
                        }
                    }
                }
                Text(
                    "${i + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == current) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}


/** The part of a page bitmap that a crop keeps, in pixels: left, top, width, height (at least 1 pixel each). */
internal fun cropPixels(bitmapWidth: Int, bitmapHeight: Int, crop: CropFraction): IntArray {
    val left = (crop.left.coerceIn(0f, 1f) * bitmapWidth).roundToInt().coerceIn(0, bitmapWidth - 1)
    val top = (crop.top.coerceIn(0f, 1f) * bitmapHeight).roundToInt().coerceIn(0, bitmapHeight - 1)
    val right = (crop.right.coerceIn(0f, 1f) * bitmapWidth).roundToInt().coerceIn(left + 1, bitmapWidth)
    val bottom = (crop.bottom.coerceIn(0f, 1f) * bitmapHeight).roundToInt().coerceIn(top + 1, bitmapHeight)
    return intArrayOf(left, top, right - left, bottom - top)
}

/**
 * Crop PDF pages, before saving: every page as it will come out (the part the crop keeps), large, "Page n of N" with a
 * "kept whole" note where nothing is cropped, in the shared preview. Tapping a page goes back to adjust it; the final
 * "Crop pages" is in this view.
 */
@Composable
internal fun CropReviewDialog(
    uri: Uri,
    pageCount: Int,
    plan: CropPlan,
    onAdjust: (page: Int) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val drawPage = rememberPdfPageRender(uri)
    val pages = remember(pageCount) { (0 until pageCount).map { ThumbnailPageModel(it) } }
    val keptWhole = stringResource(R.string.orgp_crop_kept_whole)
    val render: suspend (Int, Int) -> Bitmap? = { index, width ->
        drawPage(index, width)?.let { full ->
            val crop = plan.forPage(index)
            if (crop.isWhole) full else cropPixels(full.width, full.height, crop).let { Bitmap.createBitmap(full, it[0], it[1], it[2], it[3]) }
        }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_close)) }
                    ToolBarTitle(stringResource(R.string.tools_card_crop_pdf))
                }
                OrganizerPreviewPane(
                    mode = "crop", pages = pages, render = render,
                    edits = PageEdits(PreviewCapabilities(canMove = false, canRotate = false, canRemove = false), { _, _ -> }, { _, _ -> }, {}),
                    onRestore = {}, onOpen = onAdjust,
                    saveLabel = stringResource(R.string.tools_crop_pdf_action),
                    saveEnabled = plan.croppedCount(pageCount) > 0, saveReason = null, reasonIsError = false, onSave = onSave,
                    modifier = Modifier.weight(1f),
                    hint = stringResource(R.string.orgp_crop_hint),
                    noteFor = { if (plan.forPage(it).isWhole) keptWhole else null }
                )
            }
        }
    }
}
