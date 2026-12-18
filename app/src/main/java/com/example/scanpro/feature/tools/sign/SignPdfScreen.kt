package com.example.scanpro.feature.tools.sign

import com.example.scanpro.feature.tools.edit.ToolDemoHelpButton
import com.example.scanpro.feature.tools.image.ImageToolNotice
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import com.example.scanpro.imaging.StampGesture
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.graphics.Typeface
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.ui.SignaturePadDialog
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.SignPlacement
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.example.scanpro.core.designsystem.InkColourRow
import com.example.scanpro.core.ui.InkColors

/** Pages are drawn at this width in pixels: sharp on a phone, light on memory (one page at a time). */
private const val PAGE_RENDER_WIDTH = 1080

/**
 * Sign PDF: pick a page, add a drawn or saved signature or a typed stamp such as a date, drag it into place and
 * size or turn it, then save a new PDF. [onSign] starts the save; [busy] is true while the Tools screen is running
 * it (its progress and result dialogs sit on top of this screen).
 */
@Composable
fun SignPdfScreen(
    viewModel: SignPdfViewModel,
    busy: Boolean,
    onSign: (source: File, placements: List<SignPlacement>, name: String) -> Unit,
    onClosed: () -> Unit = {},
    // The page picture; a test passes a stand-in because the platform PdfRenderer does not render under Robolectric.
    pageImage: suspend (File, Int, Int) -> Bitmap? = viewModel::renderPage,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saved by viewModel.savedSignatures.collectAsStateWithLifecycle()
    if (!state.visible) return

    var confirmClose by rememberSaveable { mutableStateOf(false) }
    var padOpen by rememberSaveable { mutableStateOf(false) }
    var textOpen by rememberSaveable { mutableStateOf(false) }

    fun closeAll() {
        viewModel.close()
        onClosed()
    }

    fun requestClose() {
        if (state.placements.isEmpty()) closeAll() else confirmClose = true
    }
    BackHandler(enabled = !busy) { requestClose() }

    val file = state.file
    // Undo for Remove and for "On every page", said in a snackbar like the rest of the app (R200/F433).
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val res = LocalContext.current.resources
    val undoLabel = stringResource(R.string.common_undo)
    fun offerUndo(message: String, undo: (() -> Unit)?) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, actionLabel = undo?.let { undoLabel }, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { requestClose() }, enabled = !busy) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                }
                Text(
                    stringResource(R.string.tools_card_sign),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                ToolDemoHelpButton("sign")
                Button(
                    enabled = (file != null) && state.placements.isNotEmpty() && !busy,
                    onClick = { if (file != null) onSign(file, state.placements, state.sourceName) },
                    modifier = Modifier.padding(end = 8.dp)
                ) { Text(stringResource(R.string.common_save)) }
            }

            when {
                state.loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    FileLoadingState(stringResource(R.string.tools_organizer_opening))
                }
                state.failed -> Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(if (state.noSpace) R.string.err_no_space else R.string.sign_open_failed), style = MaterialTheme.typography.bodyLarge)
                }
                file != null -> {
                    if (state.wasProtected) {
                        Text(
                            stringResource(R.string.sign_unprotected_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    if (state.pageCount > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { viewModel.showPage(state.page - 1) }, enabled = state.page > 0) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.sign_previous_page))
                            }
                            val signedHere = state.placements.any { it.pageIndex == state.page }
                            Text(
                                if (signedHere) stringResource(R.string.sign_page_of_signed, state.page + 1, state.pageCount)
                                else stringResource(R.string.sign_page_of, state.page + 1, state.pageCount),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center
                            )
                            IconButton(onClick = { viewModel.showPage(state.page + 1) }, enabled = state.page < state.pageCount - 1) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.sign_next_page))
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        SignPagePreview(viewModel, state, file, pageImage)
                    }
                    val selected = state.selected
                    val placement = state.placements.getOrNull(selected)
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        // Said before anything is placed, and kept in view: the saved copy loses the file's digital signature.
                        if (state.digitallySigned) {
                            Box(Modifier.padding(bottom = 4.dp)) { ImageToolNotice(stringResource(R.string.sign_existing_digital_signature)) }
                        }
                        if (placement == null && state.placements.isNotEmpty()) {
                            // What Save will write: so many stamps on so many pages, not only the page on screen.
                            val onPages = state.placements.map { it.pageIndex }.distinct().size
                            Text(
                                stringResource(
                                    R.string.edit_sign_summary,
                                    pluralStringResource(R.plurals.edit_sign_stamps, state.placements.size, state.placements.size),
                                    pluralStringResource(R.plurals.pdf_outcome_pages, onPages, onPages)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (placement == null) {
                            Text(
                                stringResource(R.string.sign_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val sizeName = stringResource(R.string.sign_size)
                                Text(sizeName, modifier = Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
                                Slider(
                                    value = placement.widthFraction,
                                    onValueChange = { viewModel.resize(selected, it) },
                                    valueRange = SignPdfViewModel.MIN_WIDTH..SignPdfViewModel.MAX_WIDTH,
                                    modifier = Modifier.weight(1f).semantics { contentDescription = sizeName }
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val rotateName = stringResource(R.string.sign_rotate)
                                Text(rotateName, modifier = Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
                                Slider(
                                    value = placement.rotationDegrees.coerceIn(-180f, 180f),
                                    onValueChange = { viewModel.rotate(selected, it) },
                                    valueRange = -180f..180f,
                                    modifier = Modifier.weight(1f).semantics { contentDescription = rotateName }
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = {
                                        val removed = viewModel.remove(selected)
                                        if (removed != null) {
                                            offerUndo(res.getString(R.string.sign_removed)) { viewModel.restoreRemoved(removed) }
                                        }
                                    },
                                    modifier = Modifier.wrapContentWidth().heightIn(min = 48.dp)
                                ) { Text(stringResource(R.string.sign_remove)) }
                                if (state.pageCount > 1) {
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                val copied = viewModel.copyToAllPages(selected) ?: return@launch
                                                val count = copied.pages.size
                                                if (count == 0) offerUndo(res.getString(R.string.sign_already_every_page), null)
                                                else offerUndo(res.getQuantityString(R.plurals.sign_copied_pages, count, count)) { viewModel.undoCopy(copied) }
                                            }
                                        },
                                        modifier = Modifier.wrapContentWidth().heightIn(min = 48.dp)
                                    ) { Text(stringResource(R.string.sign_every_page)) }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { padOpen = true }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.sign_add_signature))
                        }
                        OutlinedButton(onClick = { textOpen = true }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.sign_add_text))
                        }
                    }
                }
            }
        }
    }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    val passwordUri = state.passwordFor
    if (passwordUri != null) {
        SignPasswordDialog(
            wrong = state.wrongPassword,
            onDismiss = { closeAll() },
            onConfirm = { password -> viewModel.open(passwordUri, password) }
        )
    }
    if (padOpen) {
        SignaturePadDialog(
            saved = saved,
            onUseSaved = { chosen ->
                viewModel.addSavedSignature(chosen)
                padOpen = false
            },
            onDeleteSaved = { viewModel.deleteSavedSignature(it) },
            onDismiss = { padOpen = false }
        ) { bitmap, keep ->
            viewModel.addDrawnSignature(bitmap, keep)
            padOpen = false
        }
    }
    if (textOpen) {
        SignTextDialog(
            onDismiss = { textOpen = false },
            offerMatch = true,
            matchLook = { viewModel.matchedLook().first },
            onConfirm = { text, color, tf, match ->
                viewModel.addText(text, color, tf, match)
                textOpen = false
            }
        )
    }
    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text(stringResource(R.string.sign_discard_title)) },
            text = { Text(stringResource(R.string.sign_discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = false
                    closeAll()
                }) { Text(stringResource(R.string.sign_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.sign_keep_editing)) }
            }
        )
    }
    // A signature or text that could not be added (a full phone, say): said here, where the app used to close.
    state.stampError?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissStampError,
            text = { Text(stringResource(error)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissStampError) { Text(stringResource(R.string.common_close)) }
            }
        )
    }
}

/**
 * The pages being signed as a horizontal pager: a swipe on the empty page changes the page, a drag on a stamp moves the
 * stamp and does not. Only the visible page and its neighbours are drawn (a small cache); their pictures are recycled
 * when a page leaves the composition.
 */
@Composable
private fun SignPagePreview(
    viewModel: SignPdfViewModel,
    state: SignUiState,
    file: File,
    pageImage: suspend (File, Int, Int) -> Bitmap?,
) {
    val pagerState = rememberPagerState(initialPage = state.page.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))) { state.pageCount }
    var stampDragging by remember { mutableStateOf(false) }
    // Arrows and restored state move the pager; a swipe moves the state. Each follows the other once it has settled.
    LaunchedEffect(state.page) {
        if (pagerState.currentPage != state.page && state.page in 0 until pagerState.pageCount) pagerState.animateScrollToPage(state.page)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { settled -> if (settled != viewModel.state.value.page) viewModel.showPage(settled) }
    }
    val haptic = LocalHapticFeedback.current
    val announce = stringResource(R.string.sign_page_of, state.page + 1, state.pageCount)
    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        userScrollEnabled = !stampDragging,
        key = { it },
        modifier = Modifier.fillMaxSize().semantics { contentDescription = announce }
    ) { page ->
        val rendered by produceState<Bitmap?>(null, file, page) {
            value = pageImage(file, page, PAGE_RENDER_WIDTH)
        }
        val image = rendered
        DisposableEffect(image) { onDispose { image?.takeIf { !it.isRecycled }?.recycle() } }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (image == null || image.isRecycled) {
                FileLoadingAnimation()
            } else {
                SignPageSurface(
                    image = image,
                    page = page,
                    placements = state.placements,
                    selected = state.selected,
                    onBackground = { _, _ -> viewModel.select(-1) },
                    onSelect = viewModel::select,
                    onMove = viewModel::move,
                    onDragStart = { stampDragging = true },
                    onDragEnd = { stampDragging = false },
                    onPinch = { index, zoom, twist, raw ->
                        val tick = viewModel.pinch(index, zoom, twist, raw)
                        if (tick) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                )
            }
        }
    }
}

/**
 * A page picture with the stamps [placements] that are on [page], each draggable (also used inside Edit PDF's Sign
 * mode). [onMove] gets the stamp's index and the drag as a fraction of the page's width and height. [onBackground] is
 * a tap on the page itself, with the tap's place as fractions of the page; [onDragStart] and [onDragEnd] bracket a drag.
 */
@Composable
internal fun SignPageSurface(
    image: Bitmap,
    page: Int,
    placements: List<SignPlacement>,
    selected: Int,
    onBackground: (x: Float, y: Float) -> Unit,
    onSelect: (Int) -> Unit,
    onMove: (index: Int, dx: Float, dy: Float) -> Unit,
    modifier: Modifier = Modifier,
    onDragStart: (Int) -> Unit = {},
    onDragEnd: () -> Unit = {},
    // Two fingers on a stamp: pinch (zoom factor) and twist (degrees clockwise) at once, cling to quarter turns. Null: drag only.
    onPinch: ((index: Int, zoom: Float, twist: Float, rawTurn: Float) -> Unit)? = null
) {
    // Wrapped once per page picture: this recomposes on every frame of a stamp drag, and a new wrapper each time gave
    // the page's Image a new painter and redrew it.
    val pageBitmap = remember(image) { image.asImageBitmap() }
    val density = LocalDensity.current
    val background by rememberUpdatedState(onBackground)
    BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val aspect = image.width.toFloat() / image.height.toFloat()
        val pageWidth = if (maxWidth / maxHeight > aspect) maxHeight * aspect else maxWidth
        val pageHeight = pageWidth / aspect
        val pageWidthPx = with(density) { pageWidth.toPx() }
        val pageHeightPx = with(density) { pageHeight.toPx() }
        Box(
            modifier = Modifier
                .size(pageWidth, pageHeight)
                .pointerInput(Unit) { detectTapGestures { at -> background(at.x / size.width, at.y / size.height) } }
        ) {
            Image(
                bitmap = pageBitmap,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            val description = stringResource(R.string.sign_stamp_description, page + 1)
            placements.forEachIndexed { index, placement ->
                if (placement.pageIndex == page) {
                    SignStamp(
                        placement = placement,
                        selected = index == selected,
                        pageWidthPx = pageWidthPx,
                        pageHeightPx = pageHeightPx,
                        description = description,
                        onSelect = { onSelect(index) },
                        onDragStart = { onDragStart(index) },
                        onDragEnd = onDragEnd,
                        onMove = { dx, dy -> onMove(index, dx / pageWidthPx, dy / pageHeightPx) },
                        onPinch = onPinch?.let { pinch -> { zoom, twist, raw -> pinch(index, zoom, twist, raw) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun SignStamp(
    placement: SignPlacement,
    selected: Boolean,
    pageWidthPx: Float,
    pageHeightPx: Float,
    description: String,
    onSelect: () -> Unit,
    onMove: (dx: Float, dy: Float) -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    onPinch: ((zoom: Float, twist: Float, rawTurn: Float) -> Unit)? = null
) {
    val picture by produceState<Bitmap?>(null, placement.imageFile) {
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeScaled(placement.imageFile.absolutePath, 600) }
    }
    val bitmap = picture ?: return
    // As for the page: the stamp being dragged recomposes on every frame, so its picture is wrapped once.
    val stampImage = remember(bitmap) { bitmap.asImageBitmap() }
    val density = LocalDensity.current
    // The gesture blocks below outlive a recomposition; they must call the latest callbacks, not the first ones.
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnPinch by rememberUpdatedState(onPinch)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // The twist before it clings to a quarter turn, so the stamp can be turned out of a snap again.
    var rawTurn by remember { androidx.compose.runtime.mutableFloatStateOf(placement.rotationDegrees) }
    val currentTurn by rememberUpdatedState(placement.rotationDegrees)
    val widthPx = placement.widthFraction * pageWidthPx
    val heightPx = widthPx * bitmap.height.toFloat() / bitmap.width.toFloat()
    val left = placement.centerX * pageWidthPx - widthPx / 2f
    val top = placement.centerY * pageHeightPx - heightPx / 2f
    val outline = MaterialTheme.colorScheme.primary
    val turnLeft = stringResource(R.string.stamp_rotate_left)
    val turnRight = stringResource(R.string.stamp_rotate_right)
    val bigger = stringResource(R.string.stamp_bigger)
    val smaller = stringResource(R.string.stamp_smaller)
    Box(
        modifier = Modifier
            .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .size(with(density) { widthPx.toDp() }, with(density) { heightPx.toDp() })
            .semantics { contentDescription = description }
            .semantics {
                if (onPinch != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(turnLeft) { currentOnPinch?.invoke(1f, -15f, currentTurn); true },
                        CustomAccessibilityAction(turnRight) { currentOnPinch?.invoke(1f, 15f, currentTurn); true },
                        CustomAccessibilityAction(bigger) { currentOnPinch?.invoke(1.1f, 0f, currentTurn); true },
                        CustomAccessibilityAction(smaller) { currentOnPinch?.invoke(1f / 1.1f, 0f, currentTurn); true }
                    )
                }
            }
            .pointerInput(Unit) { detectTapGestures { currentOnSelect() } }
            // Watches the fingers without taking the gesture: the page's pager is held still from the first touch on the
            // stamp until the last finger lifts, and the running angle starts from the stamp's own.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    rawTurn = currentTurn
                    currentOnSelect()
                    currentOnDragStart()
                    do {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                    } while (event.changes.any { it.pressed })
                    currentOnDragEnd()
                }
            }
            .pointerInput(pageWidthPx, pageHeightPx) {
                // One finger drags; with [onPinch] two fingers also resize and turn it. Consumed here: the page does not swipe.
                detectTransformGestures { _, pan, zoom, twist ->
                    currentOnMove(pan.x, pan.y)
                    val pinch = currentOnPinch
                    if (pinch != null && (zoom != 1f || twist != 0f)) {
                        pinch(zoom, twist, rawTurn)
                        rawTurn = StampGesture.normalise(rawTurn + twist)
                    }
                }
            }
    ) {
        Image(
            bitmap = stampImage,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = placement.rotationDegrees }
                .then(if (selected) Modifier.border(1.5.dp, outline) else Modifier)
        )
    }
}

@Composable
private fun SignPasswordDialog(wrong: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sign_password_title)) },
        text = {
            Column {
                Text(stringResource(R.string.sign_password_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sign_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    isError = wrong,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                if (wrong) {
                    Text(
                        stringResource(R.string.sign_password_wrong),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = password.isNotEmpty(), onClick = { onConfirm(password) }) {
                Text(stringResource(R.string.sign_password_open))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

@Composable
internal fun SignTextDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Color, Typeface?, Boolean) -> Unit,
    // Starts as today's date, the usual thing to put beside a signature (Edit PDF's Sign mode starts empty: a typed name).
    initial: String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()),
    // Sign PDF only: offers "Match PDF" (first, chosen at the start); [matchLook] is the PDF's own look as a screen font.
    offerMatch: Boolean = false,
    matchLook: suspend () -> Typeface = { Typeface.DEFAULT }
) {
    var text by remember { mutableStateOf(initial) }
    var color by remember { mutableStateOf(InkColors.first().second) }
    var typeface by remember { mutableStateOf<Typeface?>(Typeface.DEFAULT) }
    var match by rememberSaveable { mutableStateOf(offerMatch) }
    val matched by produceState<Typeface?>(null, offerMatch) { if (offerMatch) value = matchLook() }
    val shown = if (match) (matched ?: Typeface.DEFAULT) else typeface
    val fonts = listOf(
        stringResource(R.string.tools_edit_font_sans) to Typeface.DEFAULT,
        stringResource(R.string.tools_edit_font_serif) to Typeface.SERIF,
        stringResource(R.string.tools_edit_font_mono) to Typeface.MONOSPACE,
        stringResource(R.string.tools_edit_bold) to Typeface.DEFAULT_BOLD
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sign_text_title)) },
        text = {
            SignTextFields(
                text, { text = it }, color, { color = it }, typeface, { typeface = it }, match, { match = it }, offerMatch, shown,
                fonts = fonts
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text, color, typeface, match) }) {
                Text(stringResource(R.string.sign_text_add))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** The body of [SignTextDialog] (its text, preview, colours and font chips), apart from the dialog window so a test can render it. */
@Composable
internal fun SignTextFields(
    text: String,
    onText: (String) -> Unit,
    color: Color,
    onColor: (Color) -> Unit,
    typeface: Typeface?,
    onTypeface: (Typeface?) -> Unit,
    match: Boolean,
    onMatch: (Boolean) -> Unit,
    offerMatch: Boolean,
    shown: Typeface?,
    fonts: List<Pair<String, Typeface>>
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
        OutlinedTextField(
            value = text,
            onValueChange = { onText(it.take(80)) },
            singleLine = true,
            label = { Text(stringResource(R.string.sign_text_label)) },
            modifier = Modifier.fillMaxWidth()
        )
        if (text.isNotBlank()) {
            // What the words will roughly look like: the chosen font, or the PDF's own family for Match PDF.
            Text(
                text,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = shown?.let { FontFamily(it) }),
                color = color,
                maxLines = 2
            )
        }
        InkColourRow(presets = InkColors, selected = color, onSelect = onColor)
        // Wraps onto further rows, so no chip is cut off at the right on a narrow screen or a large font.
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (offerMatch) {
                FilterChip(selected = match, onClick = { onMatch(true) }, label = { Text(stringResource(R.string.sign_font_match)) })
            }
            fonts.forEach { (name, tf) ->
                FilterChip(
                    selected = !match && typeface == tf,
                    onClick = { onMatch(false); onTypeface(tf) },
                    label = { Text(name) }
                )
            }
        }
    }
}
