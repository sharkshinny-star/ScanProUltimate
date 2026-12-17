package com.example.scanpro.scanner.ui

import com.example.scanpro.core.designsystem.MotionTokens

import com.example.scanpro.scanner.PageFingerprintCache
import com.example.scanpro.imaging.PageFingerprint
import androidx.compose.runtime.mutableStateListOf
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.reviewSliders
import com.example.scanpro.scanner.rotateQuad
import androidx.compose.material.icons.filled.Folder
import com.example.scanpro.core.ui.FolderPickerDialog
import androidx.compose.material.icons.filled.Edit
import com.example.scanpro.core.designsystem.TextInputDialog
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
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
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.designsystem.scenes.ProcessingDots
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.ui.FilterStrip
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.platform.LocalConfiguration
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.ui.FilterPreviewMemory
import kotlin.math.abs
import kotlinx.coroutines.Job

/** Curve handles keep their warm colour so they stand apart from the corner handles. */
internal val Amber = Color(0xFFFFB95C)

/** The "desk" the page lies on, in the light and dark themes. */
private val DeskLight = Color(0xFF8A7D6B)
private val DeskDark = Color(0xFF4A4338)

/** Rotation is a physical direction, so these icons must not flip in right-to-left layouts (the AutoMirrored ones would); the 90° icon never flips and isn't deprecated. */
private val RotateRightIcon: ImageVector = Icons.Filled.Rotate90DegreesCw

/** What a page's crop, filter and sliders were when the review opened for it; Undo returns to this. */
internal data class ReviewSnapshot(val quad: CropQuad, val filter: PageFilter?, val adjustments: PageAdjustments?)

/**
 * What one of the review's previews was rendered from. The previews render only while their panel is up: a panel that
 * comes back with nothing changed keeps its render, and [note] tells inputs that changed while it was away (rendered
 * at once) from a drag or tap on it (rendered after a pause).
 */
internal class PreviewInputs {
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
    /** False when [onBack] does not return to the camera (it asks whether to discard the pages): the arrow then reads "Back". */
    backToCamera: Boolean = true,
    onDone: () -> Unit,
    /** Returns to the camera to shoot this page again; the next capture replaces it in place. */
    onRetake: (() -> Unit)? = null,
    /** T107: called with the page's key when the user sets its crop by hand (handles, Auto-detect, No crop, straighten), which settles a [PageIssue.CHECK_EDGES] note. */
    onCropEdited: ((String) -> Unit)? = null,
    /** The name typed for the new document; blank leaves it to the automatic title. */
    name: String = "",
    /**
     * The automatic name the document gets if none is typed, once it has been worked out (null until then, and the row
     * says "Automatic"): shown in the Name row and offered in its dialog, so it can be seen and changed before saving.
     */
    suggestedName: String? = null,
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
    onRotated: (List<Uri>) -> Unit = {},
    /**
     * The review opened because a page was flagged ("If needed"): the main button reads "Save anyway (n)", with Retake
     * beside it, so saving a flagged page is a choice and not a default.
     */
    saveAnyway: Boolean = false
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
    // Undo instead of a confirmation (UI standards pass 2026-12-11, Material's undo pattern): with other pages left, Delete
    // removes the page at once and offers Undo; the photo file is deleted only when the message goes without Undo, or
    // when the review closes. The last page still asks first, because removing it closes the review.
    val reviewSnackbar = remember { SnackbarHostState() }
    val removedLabel = stringResource(R.string.msg_page_removed)
    val undoLabel = stringResource(R.string.common_undo)
    fun removePage() {
        if (pages.size <= 1) { confirmDelete = true; return }
        val at = current
        val gone = uri
        val goneKey = key
        val quad = quads.remove(goneKey)
        val filter = filters.remove(goneKey)
        val adjusted = adjustments.remove(goneKey)
        pages.remove(gone)
        onIndexChange(at.coerceAtMost(pages.lastIndex))
        // One pending removal at a time: a second Delete settles the first (its file goes) before offering its own Undo.
        reviewSnackbar.currentSnackbarData?.dismiss()
        scope.launch {
            var restored = false
            try {
                val answer = reviewSnackbar.showSnackbar(removedLabel, actionLabel = undoLabel, duration = SnackbarDuration.Long)
                if (answer == SnackbarResult.ActionPerformed) {
                    val to = at.coerceAtMost(pages.size)
                    pages.add(to, gone)
                    quad?.let { quads[goneKey] = it }
                    filter?.let { filters[goneKey] = it }
                    adjusted?.let { adjustments[goneKey] = it }
                    restored = true
                    onIndexChange(to)
                }
            } finally {
                if (!restored) Thread { File(gone.path.orEmpty()).delete() }.start()
            }
        }
    }
    var naming by rememberSaveable { mutableStateOf(false) }
    var choosingFolder by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableIntStateOf(PANEL_FILTERS) }
    // Bumped after a rotation so the page is decoded again from the same file.
    var rotationTick by remember { mutableIntStateOf(0) }
    val blocked = working || processing
    // Turned sideways there is not room for the page and every control in one column: the controls move beside it.
    val landscape = LocalConfiguration.current.orientation ==
        Configuration.ORIENTATION_LANDSCAPE
    val primary = MaterialTheme.colorScheme.primary
    val desk = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) DeskDark else DeskLight

    // While a rotation or the save is running, Back is swallowed: leaving then would strand a half-written file.
    BackHandler(enabled = blocked) { }
    BackHandler(enabled = !blocked) { onBack() }

    val bitmap by produceState<Bitmap?>(initialValue = null, key, rotationTick) {
        value = null
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 1800) }
    }

    // R153: pages are fingerprinted in the background (each once, see PageFingerprintCache); a page that looks like an earlier one gets
    // a notice with Keep and Remove. Keep is remembered for the screen's life; Remove asks first (the delete dialog).
    val fingerprintCache = remember { PageFingerprintCache() }
    val keptDuplicates = remember { mutableStateListOf<String>() }
    val pageKeys = pages.toList()
    val duplicateOf by produceState<Map<String, Uri>>(emptyMap(), pageKeys, rotationTick) {
        val prints = fingerprintCache.fingerprints(pageKeys)
        value = buildMap { pageKeys.indices.forEach { i -> PageFingerprint.earlierMatch(prints, i)?.let { put(pageKeys[i].toString(), pageKeys[it]) } } }
    }
    val duplicateEarlier = duplicateOf[key]?.takeIf { key !in keptDuplicates }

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
        mutableStateOf(FilterPreviewMemory.get(previewKey(previewQuad, pageAdjustments)) ?: emptyMap())
    }
    val previewsFrom = remember(key, rotationTick) { PreviewInputs() }
    LaunchedEffect(bitmap, previewQuad, pageAdjustments, showsFilters) {
        val image = bitmap ?: return@LaunchedEffect
        val quad = previewQuad ?: return@LaunchedEffect
        val inputs = listOf(image, quad, pageAdjustments)
        val changed = previewsFrom.note(inputs)
        if (!showsFilters || inputs == previewsFrom.rendered) return@LaunchedEffect
        val memoryKey = previewKey(quad, pageAdjustments)
        FilterPreviewMemory.get(memoryKey)?.let { previews = it; previewsFrom.rendered = inputs; return@LaunchedEffect }
        // After a drag or a slider step, a pause so dragging stays smooth. On coming back to Filters with nothing
        // changed, a short one: the finished page, queued at once on the same thread, still goes first. A page left
        // meanwhile cancels this wait, so no work is spent on it.
        delay(if (changed) 350.milliseconds else 50.milliseconds)
        withContext(BackgroundWork.previews) { runCatching { ImageProcessor.filterPreviews(image, quad, adjustments = pageAdjustments) }.getOrNull() }
            ?.let { previews = it; previewsFrom.rendered = inputs; FilterPreviewMemory.put(memoryKey, it) }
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
    // True while a new look renders: the old picture stays up, so without a sign a tap on a filter or Enhance looked ignored.
    var resultRendering by remember(key, rotationTick) { mutableStateOf(false) }
    val resultFrom = remember(key, rotationTick) { PreviewInputs() }
    LaunchedEffect(bitmap, previewQuad, pageFilter, pageAdjustments, rotationTick, showsCrop, warpedPreviewBase) {
        if (bitmap == null) return@LaunchedEffect
        val quad = previewQuad ?: return@LaunchedEffect
        val inputs = listOf(quad, pageFilter, pageAdjustments)
        val changed = resultFrom.note(inputs)
        if (showsCrop || inputs == resultFrom.rendered) return@LaunchedEffect
        if (changed) delay(150.milliseconds)
        val base = warpedPreviewBase?.takeIf { warpedBaseQuad == quad }
        resultRendering = true
        try { withContext(BackgroundWork.previews) {
            runCatching {
                // With the cut-out page at hand only the look is applied; the full decode and cut-out is the fallback.
                if (base != null) ImageProcessor.renderLookPreview(base, pageFilter, pageAdjustments)
                else ImageProcessor.renderPreview(File(uri.path.orEmpty()), pageFilter, 0, quad, pageAdjustments, maxDimension = REVIEW_PREVIEW_MAX_SIDE)
            }.getOrNull()
        }?.let { resultPreview = it; resultFrom.rendered = inputs } } finally { resultRendering = false }
    }
    // Pages that have not been outlined yet (imports, or captures not seen before) are detected on first view.
    LaunchedEffect(bitmap) {
        val image = bitmap ?: return@LaunchedEffect
        if (quads[key] == null) {
            // P6: on the review's low-priority preview thread, not Dispatchers.Default: this runs as the page comes up (the
            // screen's entry or a page turn still animating), nobody tapped for it, and the previews it feeds queue behind
            // it on the same thread anyway. The Auto-detect button below stays at full priority: the user is waiting on it.
            val detected = withContext(BackgroundWork.previews) { detectQuad(image) }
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
                FilterPreviewMemory.clear()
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
            if (turned.isNotEmpty()) FilterPreviewMemory.clear()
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
            // The automatic name is there to edit, not only to replace.
            initial = name.ifBlank { suggestedName.orEmpty() },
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

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
        // Top bar: Back · title · Undo · overflow. Retake and Delete sit in the bottom row beside Rotate and Save (U6,
        // F396), within reach of a thumb; Save is the large button there.
        var menu by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = !blocked, onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(if (backToCamera) R.string.scan_review_back_to_camera else R.string.common_back))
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
        var swipeBack by remember { mutableStateOf<Job?>(null) }
        var scale by remember(key, panel) { mutableFloatStateOf(1f) }
        var offset by remember(key, panel) { mutableStateOf(Offset.Zero) }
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
        AnimatedVisibility(
            visible = issues.isNotEmpty() && bitmap != null,
            enter = expandVertically(tween(MotionTokens.SMALL_MS)) + fadeIn(tween(MotionTokens.SMALL_MS)),
            exit = shrinkVertically(tween(MotionTokens.SMALL_MS)) + fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            QualityNotice(
                issues = issues.ifEmpty { lastIssues },
                onRetake = onRetake?.takeIf { !blocked },
                onAdjustCrop = { panel = PANEL_CROP }.takeIf { !blocked && panel != PANEL_CROP },
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        val earlierNumber = duplicateEarlier?.let { pages.indexOf(it) + 1 } ?: 0
        AnimatedVisibility(
            visible = earlierNumber > 0 && bitmap != null,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            DuplicatePageNotice(
                page = current + 1,
                earlier = earlierNumber,
                onKeep = { keptDuplicates += key },
                onRemove = { removePage() }.takeIf { !blocked },
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(desk)
                // TalkBack: "Page 2 of 3, needs a look: blurred", read again when the shown page or its notes change.
                .semantics {
                    contentDescription = reviewPageDescription(resources, current, pages.size, issues)
                    liveRegion = LiveRegionMode.Polite
                }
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
                                            animate(swipe, 0f, animationSpec = spring(stiffness = 700f)) { value, _ -> swipe = value }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    swipeBack = swipeScope.launch {
                                        animate(swipe, 0f, animationSpec = spring(stiffness = 700f)) { value, _ -> swipe = value }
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
                                            Offset.Zero
                                        } else {
                                            val next = offset + pan
                                            val maxBoundX = 1400f * (newScale - 1f)
                                            val maxBoundY = 1800f * (newScale - 1f)
                                            Offset(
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
                                                offset = Offset.Zero
                                            } else {
                                                scale = 2.5f
                                                offset = Offset.Zero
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
                                            alpha = (1f - (abs(swipe) / 500f)).coerceIn(0.5f, 1f)
                                        }
                                    }
                            )
                        }
                        ScanProLoading(
                            loading = resultRendering && !comparing && resultPreview != null,
                            kind = LoadingKind.Inline,
                            size = 22.dp,
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                        )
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
        val panelMotion = rememberMotionEnabled()
        val lowerControls: @Composable ColumnScope.() -> Unit = {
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
                if (panelMotion) Modifier.animateContentSize(tween(MotionTokens.MEDIUM_MS, easing = FastOutSlowInEasing)) else Modifier
            )
        ) {
        if (panel == PANEL_CROP) {
            // Dedicated Crop controls directly under the canvas (Adobe Scan style: Auto-detect, No crop, Curve/Straighten),
            // each at least 48 dp tall so it is easy to hit with a thumb.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    enabled = !blocked && bitmap != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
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
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
                    )
                }
                OutlinedButton(
                    enabled = !blocked && bitmap != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    onClick = { quads[key] = CropQuad.DEFAULT; onCropEdited?.invoke(key) }
                ) {
                    Icon(Icons.Default.Fullscreen, contentDescription = null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.scan_review_no_crop),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
                    )
                }
                val curveOn = stringResource(R.string.scan_review_state_on)
                OutlinedButton(
                    enabled = !blocked && bitmap != null && quads[key] != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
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
                    // The on state shows as a Check icon and the stateDescription, not a glyph in the label that
                    // TalkBack would read aloud (review-after-scan-2).
                    Icon(if (curveMode) Icons.Default.Check else Icons.Default.Gesture, contentDescription = null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.scan_review_curve),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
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
            val enhanceOf = { p: String -> (adjustments[p] ?: newPageAdjustments).enhance }
            if (pages.size > 1 && pages.any { (filters[it.toString()] ?: defaultFilter) != pageFilter || enhanceOf(it.toString()) != pageAdjustments.enhance }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        enabled = !blocked,
                        onClick = {
                            pages.forEach { page ->
                                val p = page.toString()
                                filters[p] = pageFilter
                                // The Enhance switch goes with the look, so every page matches what is on screen.
                                val next = (adjustments[p] ?: newPageAdjustments).copy(enhance = pageAdjustments.enhance)
                                if (next == newPageAdjustments) adjustments.remove(p) else adjustments[p] = next
                            }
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
                    FilterChip(
                        selected = pageAdjustments.enhance && pageFilter != PageFilter.ORIGINAL,
                        enabled = !blocked && pageFilter != PageFilter.ORIGINAL,
                        onClick = { updateAdjustments(enhance = !pageAdjustments.enhance) },
                        leadingIcon = if (pageAdjustments.enhance && pageFilter != PageFilter.ORIGINAL) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                        label = { Text(stringResource(R.string.scan_review_enhance)) }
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
                            value = reviewNameShown(name, suggestedName, stringResource(R.string.scan_review_name_auto)),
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
            RoundOutlineButton(Icons.Default.Delete, stringResource(R.string.scan_review_delete_page), !blocked, MaterialTheme.colorScheme.error) { removePage() }
        }
        val saveButton: @Composable (Modifier) -> Unit = { buttonModifier ->
            Button(
                enabled = !blocked,
                modifier = buttonModifier.heightIn(min = 48.dp).testTag(REVIEW_SAVE_BUTTON_TAG),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                // Always saves the whole scan, from any page; the thumbnails and swiping move between pages.
                onClick = onDone
            ) {
                if (processing) {
                    ProcessingDots(MaterialTheme.colorScheme.onPrimary)
                } else {
                    SaveLabel(
                        when {
                            saveAnyway -> stringResource(R.string.scan_review_save_anyway, pages.size)
                            pages.size > 1 -> stringResource(R.string.scan_review_save_all, pages.size)
                            else -> stringResource(R.string.scan_review_save_page)
                        }
                    )
                }
            }
        }

        if (landscape) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                stage(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp))
                Column(Modifier.width(320.dp).fillMaxHeight()) {
                    // The column scrolls as one, Name and Folder included; only Save stays fixed. With Name and
                    // Folder pinned too, a 360 dp high phone had about 50 dp left for the tools, and the save panel
                    // cut the filter tiles in half (design review 2026-12-16).
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag(REVIEW_LANDSCAPE_TOOLS_TAG)) {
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
                        Spacer(Modifier.height(6.dp))
                        nameRow()
                        Spacer(Modifier.height(4.dp))
                    }
                    SaveArea {
                        saveButton(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp))
                    }
                }
            }
        } else {
            stage(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp))
            lowerControls()
            SaveArea {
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
    // Above the save area, clear of Save, so Undo is in reach of the same thumb.
    SnackbarHost(
        reviewSnackbar,
        Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(bottom = 132.dp)
    )
    }
}

internal const val REVIEW_SAVE_BUTTON_TAG = "review_save_button"
internal const val REVIEW_LANDSCAPE_TOOLS_TAG = "review_landscape_tools"

/**
 * Save's label, always whole (design review 2026-12-16: "Save all (…" on a 320 dp phone and in Tamil). The check
 * mark shows only when the label fits beside it at full size; without room it goes, and a label that still does not
 * fit on one line (even 15 % smaller) takes two centred lines instead of an ellipsis. Grows to 130 % at most: at a
 * 200 % font size "Save all (3)" lost its page count.
 */
@Composable
private fun SaveLabel(label: String) {
    val style = MaterialTheme.typography.labelLarge.cappedFontScale()
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val room = constraints.maxWidth
        val width = remember(label, style, density) {
            measurer.measure(label, style, maxLines = 1, softWrap = false, density = density).size.width
        }
        val iconRoom = with(density) { (24.dp + 8.dp).roundToPx() }
        val withIcon = width + iconRoom <= room
        val oneLine = width * 0.85f <= room
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (withIcon) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                label,
                style = style,
                textAlign = TextAlign.Center,
                maxLines = if (oneLine) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = style.fontSize * (if (oneLine) 0.85f else 0.7f),
                    maxFontSize = style.fontSize
                )
            )
        }
    }
}

/**
 * The save area at the foot of the review (UI standards pass 2026-12-11): name, folder, the page buttons and Save on
 * their own tinted panel, so the screen reads as two steps, edit the page above and save below, instead of one stack
 * of rows. Layout only; nothing in it changed place or behaviour.
 */
@Composable
private fun SaveArea(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("review_save_area")
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), content = content)
    }
}

/**
 * What TalkBack reads for the page shown in the review: its place, and what needs a look when something does
 * ("Page 2 of 3, needs a look: blurred").
 */
internal fun reviewPageDescription(resources: android.content.res.Resources, position: Int, total: Int, issues: Set<PageIssue>): String {
    val named = issues.sortedBy { it.ordinal }.map { resources.getString(it.spokenRes) }
    return if (named.isEmpty()) resources.getString(R.string.scan_a11y_page_of, position + 1, total)
    else resources.getString(R.string.scan_a11y_page_needs_look, position + 1, total, named.joinToString(", "))
}

/** What the review's Name row reads: the typed name, else the automatic name once it is known, else "Automatic". */
internal fun reviewNameShown(typed: String, suggested: String?, automatic: String): String =
    typed.ifBlank { suggested?.takeIf { it.isNotBlank() } ?: automatic }
