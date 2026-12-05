package com.example.scanpro.scanner.ui

import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.DocumentMlRuntime
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.QuadGeometry
import com.example.scanpro.scanner.REVIEW_SLIDER_MAX
import com.example.scanpro.scanner.REVIEW_SLIDER_MIN
import com.example.scanpro.scanner.cachedThumbnail
import com.example.scanpro.scanner.reviewAdjustments
import com.example.scanpro.scanner.reviewSliders
import com.example.scanpro.scanner.rotateQuad
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Folder
import com.example.scanpro.core.ui.FolderPickerDialog
import androidx.compose.material.icons.filled.Edit
import com.example.scanpro.core.designsystem.TextInputDialog
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.example.scanpro.core.designsystem.FileLoadingAnimation
import com.example.scanpro.core.designsystem.ProcessingDots
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.ui.FilterStrip
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Curve handles keep their warm colour so they stand apart from the corner handles. */
private val Amber = Color(0xFFFFB95C)

/** The "desk" the page lies on, in the light and dark themes. */
private val DeskLight = Color(0xFF8A7D6B)
private val DeskDark = Color(0xFF4A4338)

/** Rotation is a physical direction, so these icons must not flip in right-to-left layouts (the AutoMirrored ones would); the 90° icon never flips and isn't deprecated. */
private val RotateRightIcon: ImageVector = Icons.Filled.Rotate90DegreesCw

/** What a page's crop, filter and sliders were when the review opened for it; Undo returns to this. */
private data class ReviewSnapshot(val quad: CropQuad, val filter: PageFilter?, val adjustments: PageAdjustments?)

/**
 * What one of the review's previews was rendered from. The previews render only while their panel is up: a panel that
 * comes back with nothing changed keeps its render, and [note] tells inputs that changed while it was away (rendered
 * at once) from a drag or tap on it (rendered after a pause).
 */
private class PreviewInputs {
    /** The inputs of the render on screen. */
    var rendered: List<Any>? = null

    /** The inputs at the last change, whether the panel was up or not. */
    private var seen: List<Any>? = null

    /** Notes [inputs]: true when they changed since the last call (a drag, a tap), false when only the panel did. */
    fun note(inputs: List<Any>): Boolean = (inputs != seen).also { seen = inputs }
}

/**
 * "Adjust page": the post-capture review. The page lies on a desk with draggable corner handles; under it a
 * filter strip, brightness/contrast/saturation sliders (per page, in [adjustments]) and the Auto detect, Rotate
 * and Save page actions. Save page moves on to the next page, and finishes with [onDone] on the last one.
 * Rotation is written into the photo's EXIF orientation so crop and rotation never disagree.
 */
@Composable
fun ScanReviewScreen(
    pages: SnapshotStateList<Uri>,
    quads: SnapshotStateMap<String, CropQuad>,
    filters: SnapshotStateMap<String, PageFilter>,
    /** Brightness, contrast and saturation per page, keyed like [filters]; pages without an entry are untouched. */
    adjustments: MutableMap<String, PageAdjustments> = remember { mutableStateMapOf() },
    /**
     * What a page without an entry in [adjustments] is (T52): untouched sliders, with the enhance switch as Settings ›
     * Scanning has it for new pages.
     */
    newPageAdjustments: PageAdjustments = PageAdjustments.DEFAULT,
    /** What to point out per page (blurred, glare, too dark), keyed like [filters]; filled in as each check finishes. */
    quality: Map<String, Set<PageIssue>> = emptyMap(),
    defaultFilter: PageFilter,
    onDefaultFilterChange: (PageFilter) -> Unit,
    index: Int,
    processing: Boolean,
    onIndexChange: (Int) -> Unit,
    /** Returns to the camera for another page; offered in the overflow menu, the scanner's own counter is the main way. */
    onAdd: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
    /** Returns to the camera to shoot this page again; the next capture replaces it in place. */
    onRetake: (() -> Unit)? = null,
    /** T107: called with the page's key when the user sets its crop by hand (handles, Auto-detect, No crop, straighten), which settles a [PageIssue.CHECK_EDGES] note. */
    onCropEdited: ((String) -> Unit)? = null,
    /** The name typed for the new document; blank leaves it to the automatic title. */
    name: String = "",
    /** Shows the Name row when set; null where a name means nothing (a page shot again for a saved document). */
    onNameChange: ((String) -> Unit)? = null,
    /** The folder the new document goes into; blank for none. */
    folder: String = "",
    /** Existing folders to offer, locked ones left out. */
    folders: List<String> = emptyList(),
    /** Shows the Folder choice when set; null for a retake, like [onNameChange]. */
    onFolderChange: ((String) -> Unit)? = null,
    /**
     * The pages whose photos were just turned (their EXIF orientation rewritten): anything worked out from a photo
     * the old way up no longer fits it.
     */
    onRotated: (List<Uri>) -> Unit = {}
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val current = index.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
    val uri = pages[current]
    val key = uri.toString()
    var working by remember { mutableStateOf(false) }
    // Curve mode shows a handle in the middle of each edge that bends it, for book pages and curled paper.
    var curveMode by rememberSaveable { mutableStateOf(false) }
    // T78: a page that arrives curved (bent from its text lines at capture) opens with its curve handles showing, so the
    // proposed bend can be checked and adjusted; a flat page opens with them hidden.
    LaunchedEffect(key) { curveMode = quads[key]?.isCurved == true }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var choosingFolder by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableIntStateOf(PANEL_FILTERS) }
    // Bumped after a rotation so the page is decoded again from the same file.
    var rotationTick by remember { mutableIntStateOf(0) }
    val blocked = working || processing
    // Turned sideways there is not room for the page and every control in one column: the controls move beside it.
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val primary = MaterialTheme.colorScheme.primary
    val desk = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) DeskDark else DeskLight

    // While a rotation or the save is running, Back is swallowed: leaving then would strand a half-written file.
    BackHandler(enabled = blocked) { }
    BackHandler(enabled = !blocked) { onBack() }

    val bitmap by produceState<Bitmap?>(initialValue = null, key, rotationTick) {
        value = null
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 1800) }
    }

    val pageFilter = filters[key] ?: defaultFilter
    val pageAdjustments = adjustments[key] ?: newPageAdjustments
    val sliders = reviewSliders(pageAdjustments)
    fun updateAdjustments(
        bri: Int = sliders.first,
        con: Int = sliders.second,
        sat: Int = sliders.third,
        removeShadows: Boolean = pageAdjustments.removeShadows,
        removeFingers: Boolean = pageAdjustments.removeFingers,
        enhance: Boolean = pageAdjustments.enhance
    ) {
        val next = nextReviewAdjustments(bri, con, sat, removeShadows, removeFingers, enhance, newPageAdjustments)
        if (next == null) adjustments.remove(key) else adjustments[key] = next
    }

    // Each of the three previews below renders only while its panel shows it (the filter strip on Filters, the
    // filtered photo under the outline on Crop, the finished page on the others), one render at a time on the preview
    // thread. Every corner drag and slider step changes their inputs, and renders nobody saw (for the finished page, of
    // the full photo) used to start after each short pause.
    val showsFilters = panel == PANEL_FILTERS
    val showsCrop = panel == PANEL_CROP

    // Filter previews follow the outline and sliders, a moment after the last change so dragging stays smooth.
    // The previous previews stay up meanwhile.
    val previewQuad = quads[key]
    // T52: previews already made for this page as it is now come back at once (going back a page, or returning to it).
    fun previewKey(quad: CropQuad?, adjusted: PageAdjustments) = listOf(key, rotationTick, quad, adjusted)
    var previews by remember(key, rotationTick) {
        mutableStateOf(com.example.scanpro.core.ui.FilterPreviewMemory.get(previewKey(previewQuad, pageAdjustments)) ?: emptyMap())
    }
    val previewsFrom = remember(key, rotationTick) { PreviewInputs() }
    LaunchedEffect(bitmap, previewQuad, pageAdjustments, showsFilters) {
        val image = bitmap ?: return@LaunchedEffect
        val quad = previewQuad ?: return@LaunchedEffect
        val inputs = listOf(image, quad, pageAdjustments)
        val changed = previewsFrom.note(inputs)
        if (!showsFilters || inputs == previewsFrom.rendered) return@LaunchedEffect
        val memoryKey = previewKey(quad, pageAdjustments)
        com.example.scanpro.core.ui.FilterPreviewMemory.get(memoryKey)?.let { previews = it; previewsFrom.rendered = inputs; return@LaunchedEffect }
        // After a drag or a slider step, a pause so dragging stays smooth. On coming back to Filters with nothing
        // changed, a short one: the finished page, queued at once on the same thread, still goes first. A page left
        // meanwhile cancels this wait, so no work is spent on it.
        delay(if (changed) 350.milliseconds else 50.milliseconds)
        withContext(BackgroundWork.previews) { runCatching { ImageProcessor.filterPreviews(image, quad, adjustments = pageAdjustments) }.getOrNull() }
            ?.let { previews = it; previewsFrom.rendered = inputs; com.example.scanpro.core.ui.FilterPreviewMemory.put(memoryKey, it) }
    }
    // The large view shows the chosen filter and sliders too (on the whole photo, so the outline still lines up).
    // Until the first render is ready, and if it fails, the plain photo stays up; later renders replace the last one.
    var filteredView by remember(bitmap) { mutableStateOf<Bitmap?>(null) }
    val filteredFrom = remember(bitmap) { PreviewInputs() }
    LaunchedEffect(bitmap, pageFilter, pageAdjustments, showsCrop) {
        val image = bitmap ?: return@LaunchedEffect
        val inputs = listOf(image, pageFilter, pageAdjustments)
        val changed = filteredFrom.note(inputs)
        if (!showsCrop || inputs == filteredFrom.rendered) return@LaunchedEffect
        if (changed && pageAdjustments != newPageAdjustments) delay(150.milliseconds)
        withContext(BackgroundWork.previews) { runCatching { ImageProcessor.filterUncropped(image, pageFilter, pageAdjustments) }.getOrNull() }
            ?.let { filteredView = it; filteredFrom.rendered = inputs }
    }
    // The Result view: the page cut out along its outline, straightened and filtered, the way it will be saved
    // (Adobe Scan, Lens and Genius Scan show the result, not the raw photo). Rendered a moment after the last
    // change so corner drags and slider moves stay smooth; the previous render stays up meanwhile.
    // The page cut out and straightened but not filtered: what pressing "compare with Original" shows. Made once per
    // outline, only while the finished page is on screen. R102: also what the finished-page preview below filters, so a
    // slider step or filter change no longer decodes and cuts out the photo again.
    var warpedPreviewBase by remember(key, rotationTick) { mutableStateOf<Bitmap?>(null) }
    // The outline [warpedPreviewBase] was cut with: the finished-page preview reuses it only while that is still the outline.
    var warpedBaseQuad by remember(key, rotationTick) { mutableStateOf<CropQuad?>(null) }
    LaunchedEffect(bitmap, previewQuad, rotationTick, showsCrop) {
        val image = bitmap ?: return@LaunchedEffect
        val quad = previewQuad ?: return@LaunchedEffect
        if (showsCrop) return@LaunchedEffect
        if (warpedPreviewBase != null) delay(100.milliseconds)
        withContext(BackgroundWork.previews) {
            runCatching { ImageProcessor.prepareWarpedPreviewBase(image, quad, maxDimension = REVIEW_PREVIEW_MAX_SIDE) }.getOrNull()
        }?.let { warpedPreviewBase = it; warpedBaseQuad = quad }
    }

    var resultPreview by remember(key, rotationTick) { mutableStateOf<Bitmap?>(null) }
    val resultFrom = remember(key, rotationTick) { PreviewInputs() }
    LaunchedEffect(bitmap, previewQuad, pageFilter, pageAdjustments, rotationTick, showsCrop, warpedPreviewBase) {
        if (bitmap == null) return@LaunchedEffect
        val quad = previewQuad ?: return@LaunchedEffect
        val inputs = listOf(quad, pageFilter, pageAdjustments)
        val changed = resultFrom.note(inputs)
        if (showsCrop || inputs == resultFrom.rendered) return@LaunchedEffect
        if (changed) delay(150.milliseconds)
        val base = warpedPreviewBase?.takeIf { warpedBaseQuad == quad }
        withContext(BackgroundWork.previews) {
            runCatching {
                // With the cut-out page at hand only the look is applied; the full decode and cut-out is the fallback.
                if (base != null) ImageProcessor.renderLookPreview(base, pageFilter, pageAdjustments)
                else ImageProcessor.renderPreview(File(uri.path.orEmpty()), pageFilter, 0, quad, pageAdjustments, maxDimension = REVIEW_PREVIEW_MAX_SIDE)
            }.getOrNull()
        }?.let { resultPreview = it; resultFrom.rendered = inputs }
    }
    // Pages that have not been outlined yet (imports, or captures not seen before) are detected on first view.
    LaunchedEffect(bitmap) {
        val image = bitmap ?: return@LaunchedEffect
        if (quads[key] == null) {
            val detected = withContext(Dispatchers.Default) { detectQuad(image) }
            // Checked again after detecting: the capture's own detection, or a corner the user has already
            // dragged, must not be replaced.
            if (quads[key] == null) quads[key] = detected
        }
    }

    // Undo returns to the page as it was when it came up here (taken once its outline is known).
    var snapshot by remember(key) { mutableStateOf<ReviewSnapshot?>(null) }
    LaunchedEffect(key, previewQuad != null) {
        val quad = quads[key] ?: return@LaunchedEffect
        if (snapshot == null) snapshot = ReviewSnapshot(quad, filters[key], adjustments[key])
    }
    val canUndo = snapshot?.let { (it.quad != quads[key]) || (it.filter != filters[key]) || (it.adjustments != adjustments[key]) } == true
    fun undo() {
        val start = snapshot ?: return
        quads[key] = start.quad
        if (start.filter == null) filters.remove(key) else filters[key] = start.filter
        if (start.adjustments == null) adjustments.remove(key) else adjustments[key] = start.adjustments
        if (!start.quad.isCurved) curveMode = false
    }

    fun rotate(clockwise: Boolean) {
        if (blocked) return
        working = true
        scope.launch {
            // The turn is written into the photo's EXIF orientation: no pixels are re-encoded, nothing is
            // downscaled, and every later step reads the tag. The outline turns with it.
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val exif = ExifInterface(uri.path.orEmpty())
                    exif.rotate(if (clockwise) 90 else -90)
                    exif.saveAttributes()
                }
            }
            result.onSuccess {
                quads[key]?.let { quads[key] = rotateQuad(it, clockwise) }
                // The starting outline turns too, so Undo after a rotation still fits the page.
                snapshot = snapshot?.let { it.copy(quad = rotateQuad(it.quad, clockwise)) }
                // Previews made before the turn are of the photo as it was: a full-frame outline is the same after a
                // turn, so a review opened again would have shown them (T55-09).
                com.example.scanpro.core.ui.FilterPreviewMemory.clear()
                rotationTick++
                onRotated(listOf(uri))
            }.onFailure { message = resources.getString(R.string.scan_review_rotate_failed) }
            working = false
        }
    }

    /** Turns every page a quarter clockwise (CamScanner's batch rotate), the same way [rotate] turns one. */
    fun rotateAll() {
        if (blocked) return
        working = true
        scope.launch {
            val all = pages.toList()
            val turned = withContext(Dispatchers.IO) {
                all.filter { page ->
                    runCatching { ExifInterface(page.path.orEmpty()).apply { rotate(90) }.saveAttributes() }.isSuccess
                }
            }
            turned.forEach { page -> page.toString().let { k -> quads[k]?.let { quads[k] = rotateQuad(it, true) } } }
            // Pages with no outline yet (gallery picks not shown here) have none to turn: theirs is found later, and
            // must then be found on the turned photo.
            if (turned.isNotEmpty()) onRotated(turned)
            if (uri in turned) snapshot = snapshot?.let { it.copy(quad = rotateQuad(it.quad, true)) }
            if (turned.size < all.size) message = resources.getString(R.string.scan_review_rotate_failed)
            if (turned.isNotEmpty()) com.example.scanpro.core.ui.FilterPreviewMemory.clear()
            rotationTick++
            working = false
        }
    }

    // The page being adjusted stays selected while others are dragged around it.
    val selectedUri by rememberUpdatedState(uri)
    fun movePage(from: Int, to: Int) {
        if (blocked || from !in pages.indices || to !in pages.indices || from == to) return
        val keep = selectedUri
        pages.add(to, pages.removeAt(from))
        onIndexChange(pages.indexOf(keep).coerceAtLeast(0))
    }

    fun move(delta: Int) {
        // D05: like the drag in [movePage], not while a turn or the save is running.
        if (blocked) return
        val target = current + delta
        if (target !in pages.indices) return
        val moved = pages[current]
        pages[current] = pages[target]
        pages[target] = moved
        onIndexChange(target)
    }

    if (naming && onNameChange != null) {
        TextInputDialog(
            title = stringResource(R.string.scan_review_name_dialog_title),
            initial = name,
            label = stringResource(R.string.scan_review_name_label),
            confirmLabel = stringResource(R.string.common_done),
            // Clearing the name hands it back to the automatic title.
            allowBlank = true,
            onDismiss = { naming = false },
            onConfirm = { typed -> onNameChange(typed.trim()); naming = false }
        )
    }

    if (choosingFolder && onFolderChange != null) {
        FolderPickerDialog(
            title = stringResource(R.string.scan_review_folder_dialog_title),
            confirmLabel = stringResource(R.string.common_done),
            folders = folders,
            initial = folder,
            onDismiss = { choosingFolder = false },
            onConfirm = { chosen -> onFolderChange(chosen.trim()); choosingFolder = false }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.scan_review_delete_page)) },
            text = { Text(stringResource(R.string.scan_review_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    quads.remove(key)
                    filters.remove(key)
                    adjustments.remove(key)
                    Thread { File(uri.path.orEmpty()).delete() }.start()
                    pages.remove(uri)
                    if (pages.isEmpty()) onBack() else onIndexChange(current.coerceAtMost(pages.lastIndex))
                }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
        // Top bar: Back · title · Undo · overflow. Retake and Delete sit in the bottom row beside Rotate and Save (U6,
        // F396), within reach of a thumb; Save is the large button there.
        var menu by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = !blocked, onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.scan_review_back_to_camera))
            }
            // Seven controls share this bar, so a visible title only ever showed as "Adj". The strip below already marks
            // the page; the title stays for screen readers as a heading.
            val screenTitle = if (pages.size > 1) stringResource(R.string.scan_review_adjust_page, current + 1) else stringResource(R.string.scan_review_adjust_page_single)
            Box(Modifier.weight(1f).semantics { heading(); contentDescription = screenTitle })
            IconButton(enabled = !blocked && canUndo, onClick = ::undo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.scan_review_undo))
            }
            // No Save here: the large Save button at the bottom does the same, and two primary buttons for one action
            // made the screen read as if they did different things.
            Box {
                IconButton(enabled = !blocked, onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.scan_review_more))
                }
                // Declutter (2026-11-19): only actions on the scan as a whole live here. No crop and Curve are on the
                // Crop panel and "Use on all pages" on the Filters panel; listing them here too doubled every choice.
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (pages.size > 1) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.scan_review_move_earlier)) },
                            enabled = current > 0,
                            onClick = { menu = false; move(-1) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.scan_review_move_later)) },
                            enabled = current < pages.lastIndex,
                            onClick = { menu = false; move(1) }
                        )
                    }
                    if (pages.size > 1) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tools_organizer_rotate_all)) },
                            leadingIcon = { Icon(RotateRightIcon, contentDescription = null) },
                            enabled = !blocked,
                            onClick = { menu = false; rotateAll() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.scan_review_add_another_page)) },
                        leadingIcon = { Icon(Icons.Default.AddAPhoto, contentDescription = null) },
                        onClick = { menu = false; onAdd() }
                    )
                }
            }
        }

        // Stage: the page on its desk. Swiping sideways away from a corner changes page.
        var swipe by remember { mutableFloatStateOf(0f) }
        val swipeScope = rememberCoroutineScope()
        var swipeBack by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        var scale by remember(key, panel) { mutableFloatStateOf(1f) }
        var offset by remember(key, panel) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val isZoomed = scale > 1.05f
        // Pages follow the reading direction: swiping towards the end of the row (left in LTR, right in RTL) goes forward.
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val haptic = LocalHapticFeedback.current
        val stage: @Composable (Modifier) -> Unit = { stageModifier -> Column(stageModifier) {
        // A page that came out blurred, glary or dark says so, with a one-tap retake (Genius Scan, Scanbot). Above the
        // page rather than over it, so it never covers a corner handle.
        // The check finishes after the page is shown, so the notice slides open rather than pushing the page down in
        // one frame (R61). The last issues are kept while it closes, so it does not empty before it has gone.
        val issues = quality[key].orEmpty()
        var lastIssues by remember { mutableStateOf(issues) }
        LaunchedEffect(issues) { if (issues.isNotEmpty()) lastIssues = issues }
        // T107: a lone page whose edges the finder was unsure of opens straight in the crop editor (handles and loupe);
        // in a batch the page is only marked, with a one-tap Adjust crop, so reviewing is not interrupted.
        LaunchedEffect(key, PageIssue.CHECK_EDGES in issues) {
            if (PageIssue.CHECK_EDGES in issues && pages.size == 1 && !blocked) panel = PANEL_CROP
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = issues.isNotEmpty() && bitmap != null,
            enter = androidx.compose.animation.expandVertically(tween(180)) + androidx.compose.animation.fadeIn(tween(180)),
            exit = androidx.compose.animation.shrinkVertically(tween(150)) + androidx.compose.animation.fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            QualityNotice(
                issues = issues.ifEmpty { lastIssues },
                onRetake = onRetake?.takeIf { !blocked },
                onAdjustCrop = { panel = PANEL_CROP }.takeIf { !blocked && panel != PANEL_CROP },
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(desk)
                .then(
                    if (panel != PANEL_CROP && !isZoomed) {
                        Modifier.pointerInput(current, blocked, isRtl) {
                            // Only drags that start away from a corner reach here; corner drags are consumed by the outline.
                            detectHorizontalDragGestures(
                                onDragStart = { swipeBack?.cancel(); swipe = 0f },
                                onHorizontalDrag = { change, amount -> change.consume(); swipe += amount },
                                onDragEnd = {
                                    val turn = swipeTurn(if (isRtl) -swipe else swipe, current, pages.lastIndex, blocked)
                                    if (turn != 0) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onIndexChange(current + turn)
                                        swipe = 0f
                                    } else {
                                        // Too short to turn the page: it eases back instead of jumping (R61).
                                        swipeBack = swipeScope.launch {
                                            androidx.compose.animation.core.animate(swipe, 0f, animationSpec = spring(stiffness = 700f)) { value, _ -> swipe = value }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    swipeBack = swipeScope.launch {
                                        androidx.compose.animation.core.animate(swipe, 0f, animationSpec = spring(stiffness = 700f)) { value, _ -> swipe = value }
                                    }
                                }
                            )
                        }
                    } else Modifier
                )
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            val image = bitmap
            val quad = quads[key]
            if (image == null || quad == null) {
                FileLoadingAnimation()
            } else if (panel == PANEL_CROP) {
                CropCanvas(
                    image = image,
                    display = filteredView ?: image,
                    crop = quad,
                    curveMode = curveMode,
                    enabled = !blocked,
                    accent = primary,
                    onCropChange = { quads[key] = it; onCropEdited?.invoke(key) }
                )
            } else {
                // The finished page (R27); pinch to zoom, double tap to zoom, pan when zoomed, and press/tap to compare Original.
                val canCompare = (pageFilter != PageFilter.ORIGINAL || !pageAdjustments.isNeutral()) && warpedPreviewBase != null
                var holdingOriginal by remember(key, panel) { mutableStateOf(false) }
                var lockedOriginal by remember(key, panel) { mutableStateOf(false) }
                val comparing = canCompare && (holdingOriginal || lockedOriginal)
                val shownBitmap = if (comparing) warpedPreviewBase else (resultPreview ?: filteredView ?: image)
                if (shownBitmap != null) {
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .pointerInput(key, panel) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val newScale = (scale * zoom).coerceIn(1f, 5f)
                                        scale = newScale
                                        offset = if (newScale <= 1.05f) {
                                            androidx.compose.ui.geometry.Offset.Zero
                                        } else {
                                            val next = offset + pan
                                            val maxBoundX = 1400f * (newScale - 1f)
                                            val maxBoundY = 1800f * (newScale - 1f)
                                            androidx.compose.ui.geometry.Offset(
                                                next.x.coerceIn(-maxBoundX, maxBoundX),
                                                next.y.coerceIn(-maxBoundY, maxBoundY)
                                            )
                                        }
                                    }
                                }
                                .pointerInput(key, panel) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (scale > 1.05f) {
                                                scale = 1f
                                                offset = androidx.compose.ui.geometry.Offset.Zero
                                            } else {
                                                scale = 2.5f
                                                offset = androidx.compose.ui.geometry.Offset.Zero
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = shownBitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = if (isZoomed) offset.x else swipe
                                        translationY = if (isZoomed) offset.y else 0f
                                        if (!isZoomed) {
                                            alpha = (1f - (kotlin.math.abs(swipe) / 500f)).coerceIn(0.5f, 1f)
                                        }
                                    }
                            )
                        }
                        if (canCompare) {
                            val originalLabel = stringResource(R.string.img_tool_original)
                            val onText = stringResource(R.string.scan_review_state_on)
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (comparing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                contentColor = if (comparing) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                tonalElevation = 2.dp,
                                shadowElevation = 2.dp,
                                border = BorderStroke(1.dp, if (comparing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .pointerInput(key, panel) {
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
                                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(originalLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else {
                    FileLoadingAnimation()
                }
            }
        } } }

        // Thumbnails, filters and sliders; below the page, or beside it in landscape.
        // False with animations turned off in system settings.
        val panelMotion = com.example.scanpro.core.designsystem.rememberMotionEnabled()
        val lowerControls: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        // Every page as a thumbnail: tap one to adjust it, "+" takes another page.
        ReviewFilmstrip(
            pages = pages,
            quality = quality,
            current = current,
            refresh = rotationTick,
            enabled = !blocked,
            onSelect = onIndexChange,
            onAdd = onAdd,
            onMove = ::movePage
        )

        // Crop, Filters or Adjust, one panel at a time, as Adobe Scan, CamScanner, OKEN and Lens do: the sliders and
        // crop actions no longer take room from the page while nobody is using them. A dot on Adjust says this page's sliders have moved.
        // Equal-width tabs, icon above a one-line label. They were chips in a plain row: with more than one page the
        // fourth chip was left about 40 dp on a 360 dp phone, so its label broke into one letter per line and the row
        // grew tall enough to push the filters half-way down the screen.
        ReviewToolTabs(
            tools = buildList {
                add(ReviewTool(PANEL_CROP, Icons.Default.Crop, stringResource(R.string.doc_crop)))
                add(ReviewTool(PANEL_FILTERS, Icons.Default.ColorLens, stringResource(R.string.doc_filters)))
                add(ReviewTool(PANEL_ADJUST, Icons.Default.Tune, stringResource(R.string.scan_review_adjust), marked = adjustments[key] != null))
                if (pages.size > 1) add(ReviewTool(PANEL_REORDER, Icons.Default.SwapHoriz, stringResource(R.string.scan_review_reorder)))
            },
            selected = panel,
            onSelect = { panel = it },
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp)
        )
        // Each tool's controls have a different height (a row of buttons, the filter strip, four sliders). Swapped in
        // one frame, the page above jumped to its new size; the height now glides and the page follows it.
        Column(
            Modifier.fillMaxWidth().then(
                if (panelMotion) Modifier.animateContentSize(tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing)) else Modifier
            )
        ) {
        if (panel == PANEL_CROP) {
            // Dedicated Crop controls directly under the canvas (Adobe Scan style: Auto-detect, No crop, Curve/Straighten).
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    enabled = !blocked && bitmap != null,
                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    onClick = {
                        val image = bitmap ?: return@OutlinedButton
                        scope.launch {
                            val turned = rotationTick
                            val found = withContext(Dispatchers.Default) { detectQuad(image) }
                            // Found on the photo as it was: if it was turned meanwhile, the outline no longer fits it.
                            if (rotationTick == turned) { quads[key] = found; onCropEdited?.invoke(key) }
                        }
                    }
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.scan_review_auto_detect),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
                    )
                }
                OutlinedButton(
                    enabled = !blocked && bitmap != null,
                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    onClick = { quads[key] = CropQuad.DEFAULT; onCropEdited?.invoke(key) }
                ) {
                    Icon(Icons.Default.Fullscreen, contentDescription = null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.scan_review_no_crop),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
                    )
                }
                val curveOn = stringResource(R.string.scan_review_state_on)
                OutlinedButton(
                    enabled = !blocked && bitmap != null && quads[key] != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .semantics { if (curveMode) stateDescription = curveOn },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    colors = if (curveMode) ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) else ButtonDefaults.outlinedButtonColors(),
                    onClick = {
                        val image = bitmap ?: return@OutlinedButton
                        val start = quads[key] ?: return@OutlinedButton
                        if (curveMode) {
                            curveMode = false
                            quads[key] = start.straightened(); onCropEdited?.invoke(key)
                        } else {
                            curveMode = true
                            scope.launch {
                                val estimated = withContext(Dispatchers.Default) {
                                    runCatching { ImageProcessor.estimateCurves(image, start) }.getOrDefault(start)
                                }
                                if (curveMode && quads[key] == start) quads[key] = estimated
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.Gesture, contentDescription = null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.scan_review_curve) + if (curveMode) " ✓" else "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
                    )
                }
            }
        } else if (panel == PANEL_FILTERS) {
            FilterStrip(
                previews = previews,
                selected = pageFilter,
                enabled = !blocked,
                // One rule: a filter applies to this page only. "Use on all pages" below applies it to the whole scan.
                onSelect = { filter -> filters[key] = filter },
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp)
            )
            // T52: the page's own auto-enhance switch. The strip shows each filter on the enhanced page; Original stays
            // the photo as taken, which the line beside the switch says when that is the chosen filter.
            ReviewEnhanceRow(
                enhance = pageAdjustments.enhance,
                original = pageFilter == PageFilter.ORIGINAL,
                enabled = !blocked,
                onChange = { updateAdjustments(enhance = it) }
            )
            if (pages.size > 1 && pages.any { (filters[it.toString()] ?: defaultFilter) != pageFilter }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        enabled = !blocked,
                        onClick = {
                            pages.forEach { filters[it.toString()] = pageFilter }
                            onDefaultFilterChange(pageFilter)
                        },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Icon(Icons.Default.DoneAll, contentDescription = null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.scan_review_use_on_all, stringResource(pageFilter.labelRes)))
                    }
                }
            }
        } else if (panel == PANEL_ADJUST) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                ) {
                    FilterChip(
                        selected = pageAdjustments.removeShadows,
                        enabled = !blocked,
                        onClick = { updateAdjustments(removeShadows = !pageAdjustments.removeShadows) },
                        leadingIcon = if (pageAdjustments.removeShadows) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                        label = { Text(stringResource(R.string.doc_remove_shadows)) }
                    )
                    FilterChip(
                        selected = pageAdjustments.removeFingers,
                        enabled = !blocked,
                        onClick = { updateAdjustments(removeFingers = !pageAdjustments.removeFingers) },
                        leadingIcon = if (pageAdjustments.removeFingers) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                        label = { Text(stringResource(R.string.doc_remove_fingers)) }
                    )
                }
                AdjustmentRow(stringResource(R.string.doc_brightness), sliders.first, !blocked) { updateAdjustments(bri = it) }
                AdjustmentRow(stringResource(R.string.doc_contrast), sliders.second, !blocked) { updateAdjustments(con = it) }
                AdjustmentRow(stringResource(R.string.doc_saturation), sliders.third, !blocked) { updateAdjustments(sat = it) }
            }
            val slidersMoved = adjustments[key] != null
            val othersDiffer = pages.size > 1 && pages.any { adjustments[it.toString()] != adjustments[key] }
            if (slidersMoved || othersDiffer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    if (slidersMoved) {
                        TextButton(enabled = !blocked, onClick = { adjustments.remove(key) }) { Text(stringResource(R.string.common_reset)) }
                    }
                    if (othersDiffer) {
                        TextButton(
                            enabled = !blocked,
                            onClick = {
                                val chosen = adjustments[key]
                                pages.forEach { page -> if (chosen == null) adjustments.remove(page.toString()) else adjustments[page.toString()] = chosen }
                            }
                        ) { Text(stringResource(R.string.scan_review_adjust_use_on_all)) }
                    }
                }
            }
        } else if (panel == PANEL_REORDER) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(pages, key = { _, uri -> uri.toString() }, contentType = { _, _ -> "review_reorder_item" }) { index, uri ->
                    val isCurrent = index == current
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable(enabled = !blocked) { onIndexChange(index) }
                                .padding(start = 12.dp)
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(6.dp))
                            IconButton(
                                enabled = !blocked && index > 0,
                                onClick = { movePage(index, index - 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.scan_review_move_earlier), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                enabled = !blocked && index < pages.lastIndex,
                                onClick = { movePage(index, index + 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.scan_review_move_later), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
        }

        message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        }
    }

        // Name the document before saving, as Adobe Scan and CamScanner allow; left alone, it is named automatically. It sits
        // with the Save button: under the controls in portrait, pinned beside it in landscape.
        val nameRow: @Composable () -> Unit = {
            if (onNameChange != null || onFolderChange != null) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onNameChange != null) {
                        SaveOptionCell(
                            label = stringResource(R.string.scan_review_name_label),
                            value = name.ifBlank { stringResource(R.string.scan_review_name_auto) },
                            chosen = name.isNotBlank(),
                            icon = Icons.Default.Edit,
                            enabled = !blocked,
                            onClickLabel = stringResource(R.string.scan_review_name_dialog_title),
                            onClick = { naming = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // Where it is saved, as Genius Scan (scan into a folder), Adobe Scan and Lens (save location) allow.
                    if (onFolderChange != null) {
                        SaveOptionCell(
                            label = stringResource(R.string.scan_review_folder_label),
                            value = folder.ifBlank { stringResource(R.string.lib_no_folder) },
                            chosen = folder.isNotBlank(),
                            icon = Icons.Default.Folder,
                            enabled = !blocked,
                            onClickLabel = stringResource(R.string.scan_review_folder_dialog_title),
                            onClick = { choosingFolder = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Bottom buttons: Rotate · Save (saves every page). In Crop mode, Auto detect, No crop and Curve
        // are located directly in the dedicated crop tool panel above.
        val rotateButton: @Composable () -> Unit = {
            // Tap turns the page clockwise; a long press turns it the other way.
            val rotateEnabled = !blocked
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(50))
                    .border(BorderStroke(1.dp, if (rotateEnabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)), RoundedCornerShape(50))
                    .combinedClickable(
                        enabled = rotateEnabled,
                        role = Role.Button,
                        onLongClickLabel = stringResource(R.string.scan_review_rotate_left),
                        onLongClick = { rotate(clockwise = false) },
                        onClick = { rotate(clockwise = true) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    RotateRightIcon,
                    contentDescription = stringResource(R.string.scan_review_rotate),
                    tint = if (rotateEnabled) primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
            }
        }
        // Retake (a camera, not a circular arrow: the arrow read as Rotate) and Delete, round like Rotate.
        val retakeButton: @Composable () -> Unit = {
            if (onRetake != null) RoundOutlineButton(Icons.Default.CameraAlt, stringResource(R.string.scan_review_retake_page), !blocked, primary, onRetake)
        }
        val deleteButton: @Composable () -> Unit = {
            RoundOutlineButton(Icons.Default.Delete, stringResource(R.string.scan_review_delete_page), !blocked, MaterialTheme.colorScheme.error) { confirmDelete = true }
        }
        val saveButton: @Composable (Modifier) -> Unit = { buttonModifier ->
            Button(
                enabled = !blocked,
                modifier = buttonModifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                // Always saves the whole scan, from any page; the thumbnails and swiping move between pages.
                onClick = onDone
            ) {
                if (processing) {
                    ProcessingDots(MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (pages.size > 1) stringResource(R.string.scan_review_save_all, pages.size) else stringResource(R.string.scan_review_save_page),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize)
                    )
                }
            }
        }

        if (landscape) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                stage(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp))
                Column(Modifier.width(320.dp).fillMaxHeight()) {
                    // Rotate scrolls with the other controls here; only the name and Save stay fixed.
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        lowerControls()
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                        ) {
                            retakeButton()
                            deleteButton()
                            rotateButton()
                        }
                    }
                    nameRow()
                    saveButton(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
                }
            }
        } else {
            stage(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp))
            lowerControls()
            nameRow()
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                retakeButton()
                deleteButton()
                rotateButton()
                saveButton(Modifier.weight(1f))
            }
        }
    }
}

/** A 48 dp round outlined icon button, the shape of Rotate, for the bottom row (U6). */
@Composable
private fun RoundOutlineButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, tint: Color, onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .requiredSize(48.dp)
            .clip(RoundedCornerShape(50))
            .border(BorderStroke(1.dp, if (enabled) outline else outline.copy(alpha = 0.38f)), RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
    }
}

/**
 * Thumbnails of every page: tap one to adjust it, long-press and drag one to put the pages in order, "+" at the end
 * takes another page. Screen readers get "Move earlier" and "Move later" actions on each thumbnail instead of the drag.
 */
@Composable
private fun ReviewFilmstrip(
    pages: List<Uri>,
    quality: Map<String, Set<PageIssue>>,
    current: Int,
    refresh: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onMove: (from: Int, to: Int) -> Unit
) {
    // Bounded (8 MB, about a hundred thumbnails): the strip lives as long as the review, and a plain map kept every
    // thumbnail of every earlier rotation and of every page since deleted.
    val cache = remember {
        com.example.scanpro.core.memory.MemoryTrim.track(object : android.util.LruCache<String, Bitmap>(THUMBNAIL_CACHE_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        })
    }
    // Entries of an older rotation, or of a page that is gone, can never be asked for again: let go of them now.
    LaunchedEffect(refresh, pages.size) {
        val live = pages.mapTo(HashSet()) { "$it#$refresh" }
        cache.snapshot().keys.forEach { if (it !in live) cache.remove(it) }
    }
    val listState = rememberLazyListState()
    // Not while dragging: scrolling to the selected page would pull the strip out from under the finger.
    var draggingKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(current, pages.size) {
        if (draggingKey == null && current in pages.indices) listState.animateScrollToItem(current)
    }
    val addLabel = stringResource(R.string.scan_review_add_another_page)
    val moveEarlierLabel = stringResource(R.string.scan_review_move_earlier)
    val moveLaterLabel = stringResource(R.string.scan_review_move_later)
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // One thumbnail plus the gap: dragging this far past a neighbour swaps the two.
    val step = with(LocalDensity.current) { (48.dp + 8.dp).toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val latestOnMove by rememberUpdatedState(onMove)
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
    ) {
        itemsIndexed(pages, key = { _, uri -> uri.toString() }, contentType = { _, _ -> "review_thumb" }) { index, uri ->
            // A turned page is decoded again: the refresh counter is part of the cache key.
            val cacheKey = "$uri#$refresh"
            val thumbnail by produceState<Bitmap?>(initialValue = cache.get(cacheKey), cacheKey) {
                // Looked up on every new key (a turned page), not only while empty: the old picture stays until the new is ready (R102).
                cachedThumbnail(cache, cacheKey) {
                    withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 160) }.getOrNull() }
                }?.let { value = it }
            }
            val isCurrent = index == current
            val key = uri.toString()
            val flagged = quality[key].orEmpty().isNotEmpty()
            val label = stringResource(if (flagged) R.string.scan_quality_page_flagged else R.string.scan_review_page_n, index + 1)
            val dragging = draggingKey == key
            Box(
                Modifier
                    .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                    // Outside the lift layer below: inside it, finger movement would be scaled down by the 1.08x lift.
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                draggingKey = key
                                dragOffset = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragOffset += amount.x
                                // Found by key at every step, so another change to the pages mid-drag can't move the wrong one.
                                val from = pages.indexOfFirst { it.toString() == key }
                                if (from < 0) return@detectDragGesturesAfterLongPress
                                // Towards the end of the row is right in left-to-right layouts and left in right-to-left ones.
                                val forward = if (isRtl) -dragOffset else dragOffset
                                val to = when {
                                    forward > step && from < pages.lastIndex -> from + 1
                                    forward < -step && from > 0 -> from - 1
                                    else -> return@detectDragGesturesAfterLongPress
                                }
                                // The strip keeps its scroll on the first visible item's key; when that item is the one
                                // moving, pin the position first, or the strip would jump along with it.
                                val first = listState.firstVisibleItemIndex
                                if (first == from || first == to) listState.requestScrollToItem(first, listState.firstVisibleItemScrollOffset)
                                latestOnMove(from, to)
                                dragOffset += if ((to > from) != isRtl) -step else step
                            },
                            onDragEnd = { draggingKey = null; dragOffset = 0f },
                            onDragCancel = { draggingKey = null; dragOffset = 0f }
                        )
                    }
                    .graphicsLayer {
                        if (dragging) {
                            translationX = dragOffset
                            scaleX = 1.08f
                            scaleY = 1.08f
                            shadowElevation = 8.dp.toPx()
                        }
                    }
                    .size(48.dp, 64.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        if (isCurrent) 2.dp else 1.dp,
                        if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(6.dp)
                    )
                    .clickable(enabled = enabled, role = Role.Tab, onClick = { onSelect(index) })
                    .semantics {
                        contentDescription = label
                        selected = isCurrent
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction(moveEarlierLabel) { latestOnMove(index, index - 1); true })
                            if (index < pages.lastIndex) add(CustomAccessibilityAction(moveLaterLabel) { latestOnMove(index, index + 1); true })
                        }
                    }
            ) {
                thumbnail?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                if (flagged) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = QualityAmber,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(3.dp)
                            .size(16.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .padding(2.dp)
                    )
                }
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(topStart = 6.dp))
                        .padding(horizontal = 4.dp)
                )
            }
        }
        item(key = "add-page") {
            Box(
                Modifier
                    .size(48.dp, 64.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onAdd)
                    .semantics { contentDescription = addLabel },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
        }
    }
}

/** Amber for "worth a look": readable on the dark thumbnail badge and as the notice's icon in both themes. */
internal val QualityAmber = Color(0xFFFFB13D)

/**
 * Over the top of the page: what looks wrong with it (all issues, most serious first) and, where the page can be shot
 * again, a Retake button. Polite live region, so TalkBack reads it when it appears for the page on screen.
 */
@Composable
internal fun QualityNotice(issues: Set<PageIssue>, onRetake: (() -> Unit)?, modifier: Modifier = Modifier, onAdjustCrop: (() -> Unit)? = null) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 4.dp,
        modifier = modifier.widthIn(max = 420.dp).semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = QualityAmber, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                PageIssue.entries.filter { it in issues }.map { stringResource(it.messageRes) }.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f, fill = false).padding(vertical = 6.dp)
            )
            if (onAdjustCrop != null && PageIssue.CHECK_EDGES in issues) {
                TextButton(
                    onClick = onAdjustCrop,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary)
                ) { Text(stringResource(R.string.scan_quality_adjust_crop)) }
            }
            if (onRetake != null) {
                TextButton(
                    onClick = onRetake,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary)
                ) { Text(stringResource(R.string.scan_quality_retake)) }
            } else {
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

/** A labelled, tappable value above the Save button: the new document's name or folder. */
@Composable
private fun SaveOptionCell(
    label: String,
    value: String,
    chosen: Boolean,
    icon: ImageVector,
    enabled: Boolean,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClickLabel = onClickLabel, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** One of the review's tools: which panel it opens, and whether it carries a dot (this page's sliders have moved). */
private class ReviewTool(val panel: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val marked: Boolean = false)

/**
 * The review's tools as one segmented control: every tool gets the same share of the width, so three or four fit on
 * any phone, in any language and at any font size (the label shrinks before it is cut, and never wraps).
 */
@Composable
private fun ReviewToolTabs(tools: List<ReviewTool>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceContainerHigh)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        tools.forEach { tool ->
            val isSelected = tool.panel == selected
            val container by androidx.compose.animation.animateColorAsState(
                if (isSelected) scheme.secondaryContainer else Color.Transparent, tween(160), label = "toolTab"
            )
            val content by androidx.compose.animation.animateColorAsState(
                if (isSelected) scheme.onSecondaryContainer else scheme.onSurfaceVariant, tween(160), label = "toolTabContent"
            )
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(container)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tool.panel) })
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box {
                    Icon(tool.icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                    if (tool.marked) {
                        Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp).size(6.dp).background(scheme.primary, CircleShape))
                    }
                }
                Spacer(Modifier.height(1.dp))
                com.example.scanpro.core.designsystem.FitText(
                    tool.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = content
                )
            }
        }
    }
}

/** How far (px) a sideways swipe on the review stage must travel to turn the page; shorter swipes ease back. */
private const val SWIPE_TURN_PX = 120f

/**
 * Which way a sideways swipe of [travel] px (negative towards the end of the row) turns the review stage from page
 * [current] of 0..[lastIndex]: +1 forward, -1 back, 0 for none (too short, at either end, or while [blocked]); a 0
 * swipe eases back to rest.
 */
internal fun swipeTurn(travel: Float, current: Int, lastIndex: Int, blocked: Boolean): Int = when {
    blocked -> 0
    travel < -SWIPE_TURN_PX && current < lastIndex -> 1
    travel > SWIPE_TURN_PX && current > 0 -> -1
    else -> 0
}
private const val PANEL_FILTERS = 0
private const val PANEL_ADJUST = 1
private const val PANEL_CROP = 2
private const val PANEL_REORDER = 3

/** One slider row: label · slider · value, with the value as a whole number from −50 to 50. */
@Composable
private fun AdjustmentRow(label: String, value: Int, enabled: Boolean, onValueChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.width(88.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(REVIEW_SLIDER_MIN, REVIEW_SLIDER_MAX)) },
            valueRange = REVIEW_SLIDER_MIN.toFloat()..REVIEW_SLIDER_MAX.toFloat(),
            enabled = enabled,
            modifier = Modifier.weight(1f).semantics { contentDescription = label }
        )
        Text(
            value.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(36.dp)
        )
    }
}

/**
 * The page with a draggable four-corner outline. Dragging moves whichever corner is nearest the touch; in
 * [curveMode] the handle in the middle of each edge bends that edge.
 */
@Composable
internal fun CropCanvas(
    image: Bitmap,
    display: Bitmap = image,
    crop: CropQuad,
    curveMode: Boolean,
    enabled: Boolean,
    /** The theme's primary colour: the outline fill and the handle rings. */
    accent: Color,
    onCropChange: (CropQuad) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var active by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(crop)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestCurveMode by rememberUpdatedState(curveMode)
    val pagePreview = stringResource(R.string.a11y_page_preview)
    // The page is fitted to both the width and the height with a safe gutter round it, so a handle on the page's
    // edge is drawn whole and can be grabbed from every side, not just from its inner half.
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val imageRatio = image.width.toFloat() / image.height.toFloat()
        val handleInset = minOf(18.dp, maxWidth / 10f, maxHeight / 10f)
        val contentWidthDp = minOf((maxWidth - handleInset * 2).coerceAtLeast(1.dp), (maxHeight - handleInset * 2).coerceAtLeast(1.dp) * imageRatio)
        val contentHeightDp = contentWidthDp / imageRatio
        val insetPx = with(LocalDensity.current) { handleInset.toPx() }
        Canvas(
            Modifier
                .width(contentWidthDp + handleInset * 2)
                .height(contentHeightDp + handleInset * 2)
                .semantics { contentDescription = pagePreview }
                .pointerInput(image, insetPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val contentWidth = (size.width - insetPx * 2f).coerceAtLeast(1f)
                        val contentHeight = (size.height - insetPx * 2f).coerceAtLeast(1f)
                        val points = handles(latest, latestCurveMode).map { Offset(insetPx + it.x * contentWidth, insetPx + it.y * contentHeight) }
                        val nearest = points.indices.minByOrNull { hypot(points[it].x - down.position.x, points[it].y - down.position.y) } ?: 0
                        val reach = 48.dp.toPx()
                        val distance = hypot(points[nearest].x - down.position.x, points[nearest].y - down.position.y)
                        // Away from every corner the touch is left alone, so the page can be swiped.
                        if (distance > reach || !latestEnabled) return@awaitEachGesture
                        active = nearest
                        dragging = true
                        var buzzed = false
                        drag(down.id) { change ->
                            change.consume()
                            val delta = change.position - change.previousPosition
                            if (active >= 4) {
                                onCropChange(bend(latest, active - 4, delta.x / contentWidth, delta.y / contentHeight))
                                return@drag
                            }
                            val list = corners(latest).toMutableList()
                            val p = list[active]
                            val wanted = NormalizedPoint(
                                (p.x + delta.x / contentWidth).coerceIn(0f, 1f),
                                (p.y + delta.y / contentHeight).coerceIn(0f, 1f)
                            )
                            // D01: a corner never crosses the outline's other sides or folds it inward; it stays at its
                            // last valid place (a page saved from a crossing outline used to come out as the whole photo).
                            val allowed = QuadGeometry.cornerKeepingConvex(
                                list.map { QuadGeometry.P(it.x.toDouble(), it.y.toDouble()) }, active,
                                QuadGeometry.P(wanted.x.toDouble(), wanted.y.toDouble())
                            )
                            val moved = NormalizedPoint(allowed.x.toFloat(), allowed.y.toFloat())
                            if (moved != wanted && !buzzed) { buzzed = true; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            list[active] = moved
                            // copy() keeps any bends: they are stored relative to the corners, so they follow them.
                            onCropChange(latest.copy(topLeft = list[0], topRight = list[1], bottomRight = list[2], bottomLeft = list[3]))
                        }
                        dragging = false
                    }
                }
        ) {
            // The filtered view under the outline; the corner loupe below keeps the full-detail photo.
            val contentWidth = (size.width - insetPx * 2f).coerceAtLeast(1f)
            val contentHeight = (size.height - insetPx * 2f).coerceAtLeast(1f)
            drawImage(
                display.asImageBitmap(),
                dstOffset = IntOffset(insetPx.toInt(), insetPx.toInt()),
                dstSize = IntSize(contentWidth.toInt(), contentHeight.toInt())
            )
            val all = handles(crop, curveMode = true).map { Offset(insetPx + it.x * contentWidth, insetPx + it.y * contentHeight) }
            val points = all.take(4)
            // Each edge as the curve it will be flattened along (a straight edge's midpoint gives a straight line).
            fun control(a: Offset, b: Offset, mid: Offset) = Offset(2f * mid.x - (a.x + b.x) / 2f, 2f * mid.y - (a.y + b.y) / 2f)
            val path = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (edge in 0 until 4) {
                    val a = points[edge]
                    val b = points[(edge + 1) % 4]
                    val c = control(a, b, all[4 + edge])
                    quadraticTo(c.x, c.y, b.x, b.y)
                }
                close()
            }
            drawPath(path, PageOutlineBlue.copy(alpha = 0.14f))
            // 3x3 interior alignment grid (matching professional scanner crop tools)
            for (i in 1..2) {
                val t = i / 3f
                val topP = Offset(points[0].x + (points[1].x - points[0].x) * t, points[0].y + (points[1].y - points[0].y) * t)
                val botP = Offset(points[3].x + (points[2].x - points[3].x) * t, points[3].y + (points[2].y - points[3].y) * t)
                drawLine(Color.White.copy(alpha = 0.35f), topP, botP, strokeWidth = 1.dp.toPx())
                drawLine(PageOutlineBlue.copy(alpha = 0.55f), topP, botP, strokeWidth = 1.dp.toPx())

                val leftP = Offset(points[0].x + (points[3].x - points[0].x) * t, points[0].y + (points[3].y - points[0].y) * t)
                val rightP = Offset(points[1].x + (points[2].x - points[1].x) * t, points[1].y + (points[2].y - points[1].y) * t)
                drawLine(Color.White.copy(alpha = 0.35f), leftP, rightP, strokeWidth = 1.dp.toPx())
                drawLine(PageOutlineBlue.copy(alpha = 0.55f), leftP, rightP, strokeWidth = 1.dp.toPx())
            }
            drawPath(path, PageOutlineBlue, style = Stroke(width = 2.dp.toPx()))
            // Corner handles: 30 dp circles with a translucent primary fill, a white ring and a thin primary outer ring.
            points.forEach { centre ->
                drawCircle(PageOutlineBlue.copy(alpha = 0.25f), radius = 12.dp.toPx(), center = centre)
                drawCircle(Color.White, radius = 13.dp.toPx(), center = centre, style = Stroke(width = 2.5.dp.toPx()))
                drawCircle(PageOutlineBlue, radius = 15.dp.toPx(), center = centre, style = Stroke(width = 1.5.dp.toPx()))
            }
            if (curveMode) all.drop(4).forEach { drawCircle(Amber, radius = 9.dp.toPx(), center = it) }
            if (dragging && active < 4) {
                val corner = corners(crop)[active]
                val sample = 96
                val sx = (corner.x * image.width).toInt().coerceIn(0, image.width - 1)
                val sy = (corner.y * image.height).toInt().coerceIn(0, image.height - 1)
                val left = (sx - sample / 2).coerceIn(0, (image.width - sample).coerceAtLeast(0))
                val top = (sy - sample / 2).coerceIn(0, (image.height - sample).coerceAtLeast(0))
                val loupe = 120.dp.toPx()
                val dstLeft = if (corner.x < 0.5f) size.width - loupe - 8.dp.toPx() else 8.dp.toPx()
                val dstTop = 8.dp.toPx()
                drawRect(Color.Black.copy(alpha = 0.8f), Offset(dstLeft - 4.dp.toPx(), dstTop - 4.dp.toPx()), Size(loupe + 8.dp.toPx(), loupe + 8.dp.toPx()))
                drawImage(
                    image.asImageBitmap(),
                    srcOffset = IntOffset(left, top),
                    srcSize = IntSize(sample.coerceAtMost(image.width - left), sample.coerceAtMost(image.height - top)),
                    dstOffset = IntOffset(dstLeft.toInt(), dstTop.toInt()),
                    dstSize = IntSize(loupe.toInt(), loupe.toInt())
                )
                val c = Offset(dstLeft + loupe / 2f, dstTop + loupe / 2f)
                drawLine(Color.White, Offset(c.x - 14.dp.toPx(), c.y), Offset(c.x + 14.dp.toPx(), c.y), strokeWidth = 2f)
                drawLine(Color.White, Offset(c.x, c.y - 14.dp.toPx()), Offset(c.x, c.y + 14.dp.toPx()), strokeWidth = 2f)
            }
        }
    }
}

private fun corners(crop: CropQuad) = listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft)

/** The corners, then (in curve mode) the middle of the top, right, bottom and left edges, bends included. */
private fun handles(crop: CropQuad, curveMode: Boolean): List<NormalizedPoint> {
    val c = corners(crop)
    if (!curveMode) return c
    fun mid(a: NormalizedPoint, b: NormalizedPoint, bow: NormalizedPoint?) =
        NormalizedPoint((a.x + b.x) / 2f + (bow?.x ?: 0f), (a.y + b.y) / 2f + (bow?.y ?: 0f))
    return c + listOf(
        mid(c[0], c[1], crop.topBow), mid(c[1], c[2], crop.rightBow),
        mid(c[2], c[3], crop.bottomBow), mid(c[3], c[0], crop.leftBow)
    )
}

/** Bends edge [edge] (0 top, 1 right, 2 bottom, 3 left) by a drag of (dx, dy), within sensible limits. */
private fun bend(crop: CropQuad, edge: Int, dx: Float, dy: Float): CropQuad {
    fun moved(bow: NormalizedPoint?) = NormalizedPoint(((bow?.x ?: 0f) + dx).coerceIn(-0.3f, 0.3f), ((bow?.y ?: 0f) + dy).coerceIn(-0.3f, 0.3f))
    return when (edge) {
        0 -> crop.copy(topBow = moved(crop.topBow))
        1 -> crop.copy(rightBow = moved(crop.rightBow))
        2 -> crop.copy(bottomBow = moved(crop.bottomBow))
        else -> crop.copy(leftBow = moved(crop.leftBow))
    }
}

/** Detected page outline, or the whole frame when nothing convincing is found. */
private fun detectQuad(image: Bitmap): CropQuad {
    val detection = runCatching { DocumentMlRuntime.detect(image) }.getOrNull()
    val quad = detection?.quad
    return if (detection != null && quad != null && detection.isUsableOutline(DocumentDetection.MIN_PAGE_AREA)) quad else CropQuad.DEFAULT
}

/** Memory the review filmstrip may spend on page thumbnails. */
private const val THUMBNAIL_CACHE_BYTES = 8 * 1024 * 1024

/** The review's per-page "Enhance" switch (T52), one row under the filter strip, at least 48 dp high. */
@Composable
internal fun ReviewEnhanceRow(enhance: Boolean, original: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            // At least one touch-target high, and taller when large text wraps the hint (T54-06).
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp)
            // Enhance does nothing to Original (the photo as taken): the switch is shown greyed there, its setting
            // kept for the other filters (T54-07).
            .toggleable(value = enhance, enabled = enabled && !original, role = Role.Switch, onValueChange = onChange)
            .testTag("review_enhance"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.scan_review_enhance), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        if (original) {
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.scan_review_enhance_original),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        Switch(checked = enhance, onCheckedChange = null, enabled = enabled && !original)
    }
}

/** Longest side of the review's finished-page preview (T52: previews are made from a copy of at most 1,280 px). */
internal const val REVIEW_PREVIEW_MAX_SIDE = 1280

/**
 * A page's adjustments after a review slider, clean-up chip or the Enhance switch (T52), or null when they equal
 * [newPage] (the page then keeps no entry). The enhance switch is carried through: a slider step used to turn it on.
 */
internal fun nextReviewAdjustments(
    bri: Int, con: Int, sat: Int, removeShadows: Boolean, removeFingers: Boolean, enhance: Boolean, newPage: PageAdjustments
): PageAdjustments? {
    val next = reviewAdjustments(bri, con, sat, removeShadows = removeShadows, removeFingers = removeFingers).copy(enhance = enhance)
    return next.takeIf { it != newPage }
}

