package com.example.scanpro.core.ui

import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.core.designsystem.GestureHint
import androidx.compose.runtime.LaunchedEffect
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import com.example.scanpro.core.diagnostics.SafeLog
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.text.style.TextAlign
import java.io.File
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.core.designsystem.AccentButton
import com.example.scanpro.core.designsystem.DarkChrome
import com.example.scanpro.core.designsystem.DarkToolAction
import com.example.scanpro.core.designsystem.GlassIconButton
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.sideBarsPadding
import androidx.compose.ui.text.font.FontWeight
import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.DocumentMlRuntime
import com.example.scanpro.scanner.QuadGeometry
import com.example.scanpro.scanner.translateEdge
import com.example.scanpro.scanner.turnQuad
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.scanner.ui.PageOutlineBlue

/** Rotation is a physical direction, so these icons must not flip in right-to-left layouts (the AutoMirrored ones would); the 90° icons never flip and aren't deprecated. */
private val RotateLeftIcon: ImageVector = Icons.Filled.Rotate90DegreesCcw
private val RotateRightIcon: ImageVector = Icons.Filled.Rotate90DegreesCw

/** The photo turned for display: [turns] quarter turns clockwise of the photo at [path]. */
private class TurnedPicture(val bitmap: Bitmap?, val turns: Int, val path: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CropEditorDialog(
    sourcePath: String,
    initial: CropQuad,
    onDismiss: () -> Unit,
    onConfirm: (CropQuad) -> Unit,
    fallbackPath: String? = null,
    onRotateLeft: (() -> Unit)? = null,
    onRotateRight: (() -> Unit)? = null,
    onAddPage: (() -> Unit)? = null,
    pageIndex: Int = 0,
    pageCount: Int = 1,
    /** Moves to the page `delta` away, with the crop of the page being left; the editor stays open. */
    onPage: ((delta: Int, crop: CropQuad) -> Unit)? = null,
    /**
     * Quarter turns clockwise the page is shown with (its `rotationDegrees / 90`). The outline is stored on the
     * unturned photo; the editor shows the photo turned, the way the page looks, and works on a turned outline (R51).
     */
    turns: Int = 0
) {
    // The turn the picture on screen has. It follows [turns] once the turned picture is ready (see below), so for the
    // moment in between the outline, the picture and everything worked out from them still agree with each other.
    var shownTurns by rememberSaveable(initial, sourcePath) { mutableIntStateOf(turns) }
    val shownInitial = remember(initial, shownTurns) { turnQuad(initial, shownTurns) }
    // Held above the dialog and saved, so a rotation keeps the outline the user has drawn. In the turned photo's terms.
    var crop by rememberSaveable(initial, sourcePath, saver = CropStateSaver) { mutableStateOf(shownInitial) }
    // Back to the unturned photo. An untouched outline is handed back exactly as it came, so it is not taken for an edit.
    fun toSource(shown: CropQuad) = if (shown == shownInitial) initial else turnQuad(shown, -shownTurns)
    var panelHeightPx by remember { mutableIntStateOf(0) }
    // Back and the arrow ask first once the outline differs from where it started.
    var pictureReady by remember { mutableStateOf(false) }
    val guard = rememberLeaveGuard({ crop != shownInitial }, onDismiss, onSave = { onConfirm(toSource(crop)) }.takeIf { pictureReady })
    val close = guard::close
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = true
        )
    ) {
        DarkDialogBars()
        LeaveQuestion(guard)
        var loadFailed by rememberSaveable(sourcePath, fallbackPath) { mutableStateOf(false) }
        val unturned by produceState<Bitmap?>(initialValue = null, sourcePath, fallbackPath) {
            loadFailed = false
            value = withContext(Dispatchers.IO) {
                val candidates = buildList {
                    if (sourcePath.isNotBlank()) add(sourcePath)
                    if (sourcePath.isNotBlank() && !sourcePath.endsWith(".jpg", ignoreCase = true)) {
                        add("$sourcePath.jpg")
                    }
                    if (!fallbackPath.isNullOrBlank() && fallbackPath != sourcePath) {
                        add(fallbackPath)
                    }
                }.distinct()

                var result: Bitmap? = null
                for (path in candidates) {
                    val file = File(path)
                    if (!file.exists() || file.length() == 0L) continue
                    for (dim in listOf(2000, 1400, 1000)) {
                        try {
                            result = ImageProcessor.decodeOrientedScaled(path, dim)
                            if (result != null) break
                        } catch (t: Throwable) {
                            // A closed dialog must stop the loop, not go on decoding at smaller sizes.
                            if (t is kotlinx.coroutines.CancellationException) throw t
                            SafeLog.w("CropEditorDialog", "Failed decoding a page photo at $dim px", t)
                        }
                    }
                    if (result != null) break
                }
                if (result == null) {
                    SafeLog.e("CropEditorDialog", "Failed to load the page photo from ${candidates.size} candidate file(s)")
                    loadFailed = true
                }
                result
            }
        }
        // The picture is turned off the main thread (2026-11-19): turning a 2000 px photo during composition froze the
        // editor for a moment on every tap of Rotate. Until the turned picture is ready the old one stays up with its
        // outline; the outline then turns in the same frame the new picture is first shown.
        val turned by produceState<TurnedPicture?>(initialValue = null, unturned, turns, sourcePath) {
            val base = unturned
            val quarter = ((turns % 4) + 4) % 4
            val picture = if (base == null || quarter == 0) base else withContext(Dispatchers.Default) {
                runCatching {
                    // Quarter turns move whole pixels: no filtering needed, which is also faster.
                    Bitmap.createBitmap(base, 0, 0, base.width, base.height, android.graphics.Matrix().apply { postRotate(90f * quarter) }, false)
                }.getOrDefault(base)
            }
            value = TurnedPicture(picture, turns, sourcePath)
        }
        val bitmap = turned?.bitmap
        LaunchedEffect(bitmap != null) { pictureReady = bitmap != null }
        turned?.let { ready ->
            if (ready.path == sourcePath && ready.turns == turns && shownTurns != turns) {
                // Rotate was tapped and its picture has arrived: the outline being drawn turns with it.
                crop = turnQuad(crop, turns - shownTurns)
                shownTurns = turns
            }
        }
        val scope = rememberCoroutineScope()
        val latestCrop by rememberUpdatedState(crop)
        var activeCorner by remember { mutableIntStateOf(0) }
        var draggingCorner by remember { mutableStateOf(false) }
        // Curve mode: the middle handles bend their edges instead of moving them.
        var curveMode by rememberSaveable(initial) { mutableStateOf(initial.isCurved) }
        val latestCurveMode by rememberUpdatedState(curveMode)

        // The outline and its handles use the same mint as the live scanner, so "found page" looks the same everywhere.
        val handleColor = PageOutlineBlue
        val boundaryColor = PageOutlineBlue
        val pagePreview = stringResource(R.string.a11y_page_preview)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkChrome.backdrop)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            // Top bar: back on glass, with the title and a hint in the middle.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .sideBarsPadding()
                    .padding(top = 8.dp, start = 12.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back), onClick = close)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.doc_crop), color = DarkChrome.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(if (curveMode) R.string.doc_crop_hint_curve else R.string.doc_crop_hint_corners),
                        color = DarkChrome.mutedText,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1
                    )
                }
            }

            // Centre Viewport with Document Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .sideBarsPadding()
                    // No bottom inset here: the panel's measured height below already includes the navigation
                    // bar, so the bar was counted twice and the page drawn smaller and higher than it needed to be.
                    // The bottom panel's real height, not a guess: it grows at large font sizes and wraps in landscape.
                    .padding(top = 56.dp, bottom = if (panelHeightPx > 0) with(LocalDensity.current) { panelHeightPx.toDp() } + 8.dp else 180.dp, start = 16.dp, end = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                bitmap?.let { image ->
                    // Fit the page to both the width and the height, with a safe gutter round it, so a tall page or a
                    // short landscape window can't push a corner handle off-screen or under the edge of the canvas.
                    val handleInset = minOf(18.dp, maxWidth / 10f, maxHeight / 10f)
                    val insetPx = with(LocalDensity.current) { handleInset.toPx() }
                    // F971: the outlined page fills the view.
                    val place by rememberCropPlace(
                        crop, draggingCorner, Size(image.width.toFloat(), image.height.toFloat()), Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()),
                        insetPx, with(LocalDensity.current) { minOf(30.dp, maxWidth / 8f, maxHeight / 8f).toPx() }
                    )
                    // Keeps the corner handles out of Android's Back gesture; it must be in place before a finger lands,
                    // so it follows the outline all the time, not only while a handle is dragged.
                    CropCornerGestureExclusions(
                        corners = { listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft) },
                        place = { place },
                        modifier = Modifier.fillMaxSize()
                    )
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .semantics { contentDescription = pagePreview }
                            .pointerInput(Unit) {
                                var currentCrop = latestCrop
                                detectDragGestures(
                                    onDragStart = { start ->
                                        currentCrop = latestCrop
                                        val contentWidth = place.width
                                        val contentHeight = place.height
                                        val handles = handlesForCrop(currentCrop, contentWidth, contentHeight)
                                            .map { Offset(it.x + place.left, it.y + place.top) }
                                        val distance = { index: Int ->
                                            hypot((handles[index].x - start.x).toDouble(), (handles[index].y - start.y).toDouble())
                                        }
                                        val nearest = handles.indices.minByOrNull(distance)
                                        // A drag that starts far from every handle (a stray swipe across the page) moves nothing.
                                        activeCorner = nearest?.takeIf { distance(it) <= 48.dp.toPx() } ?: -1
                                        draggingCorner = activeCorner >= 0
                                    },
                                    onDragEnd = { draggingCorner = false },
                                    onDragCancel = { draggingCorner = false },
                                    onDrag = { change, dragAmount ->
                                        if (activeCorner < 0) return@detectDragGestures
                                        change.consume()
                                        val contentWidth = place.width
                                        val contentHeight = place.height
                                        val points = listOf(
                                            currentCrop.topLeft,
                                            currentCrop.topRight,
                                            currentCrop.bottomRight,
                                            currentCrop.bottomLeft
                                        ).toMutableList()

                                        if (latestCurveMode && activeCorner >= 4) {
                                            val dx = dragAmount.x / contentWidth
                                            val dy = dragAmount.y / contentHeight
                                            fun moved(bow: NormalizedPoint?) = NormalizedPoint(
                                                ((bow?.x ?: 0f) + dx).coerceIn(-0.3f, 0.3f),
                                                ((bow?.y ?: 0f) + dy).coerceIn(-0.3f, 0.3f)
                                            )
                                            currentCrop = when (activeCorner) {
                                                4 -> currentCrop.copy(topBow = moved(currentCrop.topBow))
                                                5 -> currentCrop.copy(rightBow = moved(currentCrop.rightBow))
                                                6 -> currentCrop.copy(bottomBow = moved(currentCrop.bottomBow))
                                                else -> currentCrop.copy(leftBow = moved(currentCrop.leftBow))
                                            }
                                            crop = currentCrop
                                            return@detectDragGestures
                                        }
                                        if (activeCorner < 4) {
                                            // Corner handle
                                            val current = points[activeCorner]
                                            val seen = place.inView(Size(size.width.toFloat(), size.height.toFloat()))
                                            points[activeCorner] = NormalizedPoint(
                                                x = (current.x + dragAmount.x / contentWidth).coerceIn(minOf(seen.left, current.x), maxOf(seen.right, current.x)),
                                                y = (current.y + dragAmount.y / contentHeight).coerceIn(minOf(seen.top, current.y), maxOf(seen.bottom, current.y))
                                            )
                                        } else {
                                            // Edge handle: the edge moves as one piece and stops at the image border.
                                            val first = activeCorner - 4
                                            val second = (first + 1) % 4
                                            val (a, b) = translateEdge(
                                                points[first], points[second],
                                                dragAmount.x / contentWidth, dragAmount.y / contentHeight
                                            )
                                            points[first] = a
                                            points[second] = b
                                        }
                                        // D01 / T43b: an outline never crosses itself or folds inward (a page saved from such an
                                        // outline came out as the whole photo): the move stops where it would.
                                        val settled = QuadGeometry.limitMoveKeepingConvex(
                                            listOf(currentCrop.topLeft, currentCrop.topRight, currentCrop.bottomRight, currentCrop.bottomLeft)
                                                .map { QuadGeometry.P(it.x.toDouble(), it.y.toDouble()) },
                                            points.map { QuadGeometry.P(it.x.toDouble(), it.y.toDouble()) }
                                        )
                                        settled.forEachIndexed { i, q -> points[i] = NormalizedPoint(q.x.toFloat(), q.y.toFloat()) }
                                        // copy() keeps any bend: it is stored relative to the corners, so it follows them.
                                        currentCrop = currentCrop.copy(topLeft = points[0], topRight = points[1], bottomRight = points[2], bottomLeft = points[3])
                                        crop = currentCrop
                                    }
                                )
                            }
                    ) {
                        val contentWidth = place.width
                        val contentHeight = place.height
                        drawImage(
                            image = image.asImageBitmap(),
                            dstOffset = IntOffset(place.left.toInt(), place.top.toInt()),
                            dstSize = IntSize(contentWidth.toInt(), contentHeight.toInt())
                        )
                        val handles = handlesForCrop(crop, contentWidth, contentHeight)
                            .map { Offset(it.x + place.left, it.y + place.top) }
                        val corners = handles.take(4)

                        // Every edge is drawn as the curve the page will be flattened along.
                        val topControl = curveControl(corners[0], corners[1], handles[4])
                        val rightControl = curveControl(corners[1], corners[2], handles[5])
                        val bottomControl = curveControl(corners[2], corners[3], handles[6])
                        val leftControl = curveControl(corners[3], corners[0], handles[7])
                        val path = Path().apply {
                            moveTo(corners[0].x, corners[0].y)
                            quadraticTo(topControl.x, topControl.y, corners[1].x, corners[1].y)
                            quadraticTo(rightControl.x, rightControl.y, corners[2].x, corners[2].y)
                            quadraticTo(bottomControl.x, bottomControl.y, corners[3].x, corners[3].y)
                            quadraticTo(leftControl.x, leftControl.y, corners[0].x, corners[0].y)
                            // Explicit receiver: a bare close() would call the dialog's own close lambda, which dismisses the editor on the first draw.
                            this.close()
                        }
                        // In dp (2026-11-18): raw pixels made the outline and handles about a third of the review screen's
                        // on a 3x phone, while their touch radius stayed 48dp.
                        drawPath(path, boundaryColor, style = Stroke(width = 2.dp.toPx()))

                        // Draw 8 Handles (4 Corners + 4 Midpoints)
                        handles.forEachIndexed { index, point ->
                            val radius = (if (index < 4) 12.dp else 9.dp).toPx()
                            val bendHandle = curveMode && index >= 4
                            drawCircle(if (bendHandle) DarkChrome.highlight else handleColor, radius = radius, center = point)
                            drawCircle(Color.White, radius = radius * 0.45f, center = point)
                        }

                        // Loupe magnifier on drag
                        if (draggingCorner && activeCorner in 0..3) {
                            val normalized = listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft)[activeCorner]
                            val sampleSize = 96
                            val sourceX = (normalized.x * image.width).toInt().coerceIn(0, image.width - 1)
                            val sourceY = (normalized.y * image.height).toInt().coerceIn(0, image.height - 1)
                            val left = (sourceX - sampleSize / 2).coerceIn(0, (image.width - sampleSize).coerceAtLeast(0))
                            val top = (sourceY - sampleSize / 2).coerceIn(0, (image.height - sampleSize).coerceAtLeast(0))
                            val actualWidth = sampleSize.coerceAtMost(image.width - left)
                            val actualHeight = sampleSize.coerceAtMost(image.height - top)
                            val loupe = 132.dp.toPx()
                            // On the side away from the dragged corner, so the loupe never covers the corner itself
                            // (a top corner of a narrow receipt sat right under a centred loupe).
                            val dstLeft = if (normalized.x < 0.5f) size.width - loupe - 12.dp.toPx() else 12.dp.toPx()
                            val dstTop = 12.dp.toPx()

                            drawRect(
                                color = Color.Black.copy(alpha = 0.85f),
                                topLeft = Offset(dstLeft - 4.dp.toPx(), dstTop - 4.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(loupe + 8.dp.toPx(), loupe + 8.dp.toPx())
                            )
                            drawImage(
                                image = image.asImageBitmap(),
                                srcOffset = IntOffset(left, top),
                                srcSize = IntSize(actualWidth, actualHeight),
                                dstOffset = IntOffset(dstLeft.toInt(), dstTop.toInt()),
                                dstSize = IntSize(loupe.toInt(), loupe.toInt())
                            )
                            val center = Offset(dstLeft + loupe / 2f, dstTop + loupe / 2f)
                            drawLine(Color.White, Offset(center.x - 16.dp.toPx(), center.y), Offset(center.x + 16.dp.toPx(), center.y), strokeWidth = 2f)
                            drawLine(Color.White, Offset(center.x, center.y - 16.dp.toPx()), Offset(center.x, center.y + 16.dp.toPx()), strokeWidth = 2f)
                        }
                    }
                    // Once, for someone new: the corners can be dragged (F962).
                    val hintContext = LocalContext.current
                    var cornerHint by rememberSaveable { mutableStateOf(FirstRunHints.isDue(hintContext, FirstRunHints.CROP_CORNER)) }
                    if (cornerHint) {
                        LaunchedEffect(Unit) { FirstRunHints.markSeen(hintContext, FirstRunHints.CROP_CORNER) }
                        GestureHint(
                            HandMove.DRAG_CORNER, stringResource(R.string.hand_crop), onEnd = { cornerHint = false },
                            modifier = Modifier.fillMaxSize(),
                            at = { place.at(crop.topLeft) }
                        )
                    }
                } ?: if (loadFailed) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = DarkChrome.mutedText,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.err_could_not_decode_page),
                            color = DarkChrome.text,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = close,
                        ) {
                            Text(stringResource(R.string.common_close))
                        }
                    }
                } else {
                    FileLoadingAnimation(onDark = true)
                }
            }

            // Bottom Floating Controls + Toolbar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { panelHeightPx = it.height }
                    .background(DarkChrome.panel, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .bottomBarPadding()
                    .padding(vertical = 12.dp)
            ) {
                // Page navigation and Add page; nothing to show for a single page with no Add page.
                if (pageCount > 1 || onAddPage != null) FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (pageCount > 1) Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.White.copy(alpha = 0.12f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            val hasPrevious = onPage != null && pageIndex > 0
                            val hasNext = onPage != null && pageIndex < pageCount - 1
                            Icon(
                                Icons.AutoMirrored.Filled.NavigateBefore,
                                contentDescription = stringResource(R.string.scan_review_previous_page),
                                tint = if (hasPrevious) DarkChrome.text else DarkChrome.disabledText,
                                modifier = Modifier.size(48.dp).clip(CircleShape).clickable(enabled = hasPrevious, role = Role.Button) { onPage?.invoke(-1, toSource(crop)) }.padding(12.dp)
                            )
                            Text(stringResource(R.string.doc_crop_page_x_of_y, pageIndex + 1, pageCount), color = DarkChrome.text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.NavigateNext,
                                contentDescription = stringResource(R.string.scan_review_next_page),
                                tint = if (hasNext) DarkChrome.text else DarkChrome.disabledText,
                                modifier = Modifier.size(48.dp).clip(CircleShape).clickable(enabled = hasNext, role = Role.Button) { onPage?.invoke(1, toSource(crop)) }.padding(12.dp)
                            )
                        }
                    }

                    if (onAddPage != null) {
                        Surface(
                            onClick = onAddPage,
                            shape = RoundedCornerShape(24.dp),
                            color = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.AddAPhoto, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.doc_add), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Bottom Tool Actions (Auto crop, No crop, Left, Right, Done)
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    DarkToolAction(
                        Icons.Default.Crop,
                        stringResource(R.string.doc_auto_crop),
                        enabled = bitmap != null,
                        onClick = {
                            val image = bitmap ?: return@DarkToolAction
                            // Outline the page with the ML + edge detector; keep the current corners if none is found.
                            scope.launch {
                                val detection = withContext(Dispatchers.Default) { runCatching { DocumentMlRuntime.detect(image) }.getOrNull() }
                                val quad = detection?.quad
                                if (detection != null && quad != null && detection.isUsableOutline(DocumentDetection.MIN_PAGE_AREA)) {
                                    crop = if (curveMode) withContext(Dispatchers.Default) {
                                        runCatching { ImageProcessor.estimateCurves(image, quad) }.getOrDefault(quad)
                                    } else quad
                                }
                            }
                        }
                    )

                    DarkToolAction(
                        Icons.Default.Gesture,
                        stringResource(R.string.doc_curve),
                        enabled = bitmap != null,
                        highlighted = curveMode,
                        onClick = {
                            val image = bitmap ?: return@DarkToolAction
                            if (curveMode) {
                                curveMode = false
                                crop = crop.straightened()
                            } else {
                                curveMode = true
                                // Start from the page's own edges; the orange handles then fine-tune the bend.
                                scope.launch {
                                    val start = crop
                                    val estimated = withContext(Dispatchers.Default) {
                                        runCatching { ImageProcessor.estimateCurves(image, start) }.getOrDefault(start)
                                    }
                                    if (curveMode && crop == start) crop = estimated
                                }
                            }
                        }
                    )

                    DarkToolAction(Icons.Default.Fullscreen, stringResource(R.string.doc_no_crop)) {
                        curveMode = false
                        crop = CropQuad(NormalizedPoint(0f, 0f), NormalizedPoint(1f, 0f), NormalizedPoint(1f, 1f), NormalizedPoint(0f, 1f))
                    }

                    if (onRotateLeft != null) DarkToolAction(RotateLeftIcon, stringResource(R.string.doc_rotate_left), onClick = onRotateLeft)
                    // "Right" only means something next to "Left"; alone, the button is "Rotate".
                    if (onRotateRight != null) DarkToolAction(RotateRightIcon, stringResource(if (onRotateLeft != null) R.string.doc_rotate_right else R.string.doc_rotate), onClick = onRotateRight)

                    AccentButton(stringResource(R.string.common_done), enabled = bitmap != null, onClick = { onConfirm(toSource(crop)) })
                }
            }
        }
    }
}

/** Side of the square kept out of the Back gesture around a corner handle: the 48 dp touch radius either way. */
internal val CropCornerExclusionSize = 96.dp

/**
 * U3: an invisible layer the size of the page canvas holding one gesture-exclusion square per corner handle, so a drag
 * on a handle near the screen edge is not taken for Android's Back gesture. Two squares per edge are 192 dp, inside the
 * 200 dp the system honours. It takes no touches itself, and the squares follow [corners] in the layout phase, so a drag
 * does not recompose anything.
 */
@Composable
internal fun CropCornerGestureExclusions(corners: () -> List<NormalizedPoint>, place: () -> Rect, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val sizePx = with(LocalDensity.current) { CropCornerExclusionSize.roundToPx() }
        for (index in 0 until 4) {
            Box(
                Modifier
                    .offset {
                        val spot = place().at(corners()[index])
                        IntOffset(spot.x.roundToInt() - sizePx / 2, spot.y.roundToInt() - sizePx / 2)
                    }
                    .requiredSize(CropCornerExclusionSize)
                    .systemGestureExclusion()
            )
        }
    }
}

/** Keeps the outline through a recreation, in the form crops are stored in. */
private val CropStateSaver = Saver<MutableState<CropQuad>, String>(
    save = { JsonCodec.encodeCrop(it.value) },
    restore = { raw -> mutableStateOf(JsonCodec.decodeCrop(raw)) }
)

private fun handlesForCrop(crop: CropQuad, width: Float, height: Float): List<Offset> {
    val tl = Offset(crop.topLeft.x * width, crop.topLeft.y * height)
    val tr = Offset(crop.topRight.x * width, crop.topRight.y * height)
    val br = Offset(crop.bottomRight.x * width, crop.bottomRight.y * height)
    val bl = Offset(crop.bottomLeft.x * width, crop.bottomLeft.y * height)

    // Midpoints, sitting on the bent edge when the page is curved.
    val tm = Offset((tl.x + tr.x) / 2f + (crop.topBow?.x ?: 0f) * width, (tl.y + tr.y) / 2f + (crop.topBow?.y ?: 0f) * height)
    val rm = Offset((tr.x + br.x) / 2f + (crop.rightBow?.x ?: 0f) * width, (tr.y + br.y) / 2f + (crop.rightBow?.y ?: 0f) * height)
    val bm = Offset((br.x + bl.x) / 2f + (crop.bottomBow?.x ?: 0f) * width, (br.y + bl.y) / 2f + (crop.bottomBow?.y ?: 0f) * height)
    val lm = Offset((bl.x + tl.x) / 2f + (crop.leftBow?.x ?: 0f) * width, (bl.y + tl.y) / 2f + (crop.leftBow?.y ?: 0f) * height)

    return listOf(tl, tr, br, bl, tm, rm, bm, lm)
}

/** Control point of the quadratic curve from [a] to [b] that passes through [mid]. */
private fun curveControl(a: Offset, b: Offset, mid: Offset) = Offset(2f * mid.x - (a.x + b.x) / 2f, 2f * mid.y - (a.y + b.y) / 2f)
