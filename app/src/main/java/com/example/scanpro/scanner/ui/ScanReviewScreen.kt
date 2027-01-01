package com.example.scanpro.scanner.ui

import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.core.designsystem.scenes.PagePictureWait
import com.example.scanpro.core.ui.AddMoreThumb
import androidx.compose.foundation.layout.displayCutoutPadding
import com.example.scanpro.core.designsystem.MotionTokens

import com.example.scanpro.scanner.PageFingerprintCache
import com.example.scanpro.imaging.PageFingerprint
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.mutableStateListOf
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.reviewSliders
import com.example.scanpro.scanner.rotateQuad
import androidx.compose.material.icons.filled.Folder
import com.example.scanpro.core.ui.FolderPickerDialog
import com.example.scanpro.core.ui.SuggestedFolderChip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.graphics.Bitmap
import android.graphics.Matrix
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.designsystem.scenes.ProcessingDots
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.example.scanpro.core.designsystem.FilterChip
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
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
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
import com.example.scanpro.scanner.rotatePhotoAtomically
import com.example.scanpro.R
import com.example.scanpro.feature.tools.ChoiceCards
import com.example.scanpro.feature.tools.ChoiceOption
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.designsystem.scenes.LoadingKind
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
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.designsystem.sidePanelFits
import com.example.scanpro.core.ui.FilterPreviewMemory
import kotlin.math.abs
import kotlinx.coroutines.Job
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.conflate
import com.example.scanpro.core.designsystem.MainButton
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.boundsInRoot
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.ui.unit.IntOffset

/** Curve handles keep their warm colour so they stand apart from the corner handles. */
internal val Amber = Color(0xFFFFB95C)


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
     * R3: keys of pages the app is about to change by itself (an automatic Whiteboard look, a curved outline for a book half)
     * while the review is open: the review takes the key out and moves on without raising the Undo chip for it. Add the key
     * just before the write, and only for a write that really changes the page.
     */
    autoChanged: MutableSet<String> = remember { mutableSetOf() },
    /**
     * What a page without an entry in [adjustments] is: untouched sliders.
     */
    newPageAdjustments: PageAdjustments = PageAdjustments.DEFAULT,
    /** A scan for its words: the main button says so, as the text is what comes next (F1020). */
    forText: Boolean = false,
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
    /**
     * W2-A: set only while the page shown is a composed both-sides ID card whose two side photos are still on file: Retake
     * then offers "Retake front", "Retake back" and "Retake both sides" ([onRetake]); this is called with true for the front.
     */
    onRetakeIdSide: ((front: Boolean) -> Unit)? = null,
    /** Set only while a composed two-sided ID card is shown: "Card layout" opens its layout choices again. */
    onCardLayout: (() -> Unit)? = null,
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
    /** The Save step's format choice, PDF or Images (JPG); shown when [onSaveAsImagesChange] is set (a new scan, not a retake). */
    saveAsImages: Boolean = false,
    onSaveAsImagesChange: ((Boolean) -> Unit)? = null,
    /**
     * W5-B: an existing folder ([folders]) the scan probably belongs in, offered as "Save to X?" while no folder is
     * chosen; null for none. Applying it is one tap, and a folder is never created.
     */
    suggestedFolder: String? = null,
    /**
     * The pages whose photos were just turned (their EXIF orientation rewritten): anything worked out from a photo
     * the old way up no longer fits it.
     */
    onRotated: (List<Uri>) -> Unit = {},
    /**
     * The review opened because a page was flagged ("If needed"): the main button reads "Save anyway (n)", with Retake
     * beside it, so saving a flagged page is a choice and not a default.
     */
    saveAnyway: Boolean = false,
    /** Something to tell the user on the review itself (a save that failed, no folder chosen); null for nothing. */
    notice: String? = null,
    /** Called once [notice] is up, so the caller clears it and the same text can be told again. */
    onNoticeShown: () -> Unit = {}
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
    // How far the page's lower edge is above the window's: the messages sit there, over the page and never over the tools.
    val pageLift = remember { mutableIntStateOf(0) }
    val undoLabel = stringResource(R.string.common_undo)
    // A save takes the pages and looks as they are when it starts, so an Undo after that would show in the review and
    // still be missing from the document: the message goes when a save starts, and an Undo that arrives later does nothing.
    val saving by rememberUpdatedState(processing)
    LaunchedEffect(processing) { if (processing) reviewSnackbar.currentSnackbarData?.dismiss() }
    // Only once the save has stopped: the line above takes down whatever is up while one runs.
    LaunchedEffect(notice, processing) {
        if (notice == null || processing) return@LaunchedEffect
        reviewSnackbar.currentSnackbarData?.dismiss()
        // In the review's own scope: clearing the notice restarts this effect, which would take the message down.
        scope.launch { reviewSnackbar.showSnackbar(notice, duration = SnackbarDuration.Long) }
        onNoticeShown()
    }
    fun removePage(at: Int = current) {
        if (pages.size <= 1) { confirmDelete = true; return }
        if (at !in pages.indices) return
        val gone = pages[at]
        val goneKey = gone.toString()
        val quad = quads.remove(goneKey)
        val filter = filters.remove(goneKey)
        val adjusted = adjustments.remove(goneKey)
        pages.remove(gone)
        // A page swiped off the strip need not be the one shown: the shown page stays the shown page.
        onIndexChange((if (at < current) current - 1 else current).coerceIn(0, pages.lastIndex))
        // One pending removal at a time: a second Delete settles the first (its file goes) before offering its own Undo.
        reviewSnackbar.currentSnackbarData?.dismiss()
        scope.launch {
            var restored = false
            try {
                val answer = reviewSnackbar.showSnackbar(
                    resources.getString(R.string.scan_status_page_removed, at + 1), actionLabel = undoLabel, duration = SnackbarDuration.Long
                )
                if (answer == SnackbarResult.ActionPerformed && !saving) {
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
    var choosingFolder by rememberSaveable { mutableStateOf(false) }
    // Once the folder choice has been opened the person is deciding for themselves: the suggestion stops being offered.
    var folderChoiceSeen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(choosingFolder) { if (choosingFolder) folderChoiceSeen = true }
    // The review's step (main, Filters editor or Save) and, within the main step, the open panel (none, Crop, Reorder).
    // Both are saved, so a turned screen or a restored process comes back to the same step.
    var step by rememberSaveable { mutableIntStateOf(STEP_MAIN) }
    var panel by rememberSaveable { mutableIntStateOf(PANEL_MAIN) }
    // Original was used in the filters editor: its tip has nothing left to say (F1010).
    var originalSeen by rememberSaveable { mutableStateOf(false) }
    // The Reorder panel opens from the overflow menu; with one page left there is nothing to reorder.
    LaunchedEffect(pages.size) { if (pages.size <= 1 && panel == PANEL_REORDER) panel = PANEL_MAIN }
    val inEditor = step == STEP_EDITOR
    // Crop is its own full screen too: no strip, no actions, no Next, only the outline, its controls and Done.
    val inCrop = step == STEP_MAIN && panel == PANEL_CROP
    // Bumped after a rotation so the page is decoded again from the same file.
    var rotationTick by remember { mutableIntStateOf(0) }
    // Keeps the already-cropped preview turned immediately after Rotate, so the stage neither flashes blank while
    // re-decoding nor flashes the uncropped raw photo while the new cropped preview renders.
    var rotatedPlaceholder by remember(key) { mutableStateOf<Bitmap?>(null) }
    val blocked = working || processing
    // Turned sideways there is not room for the page and every control in one column: the controls move beside it.
    val landscape = sidePanelFits()
    val primary = MaterialTheme.colorScheme.primary
    // Quiet, so that only the page is looked at: a brown desk read as a border of the scan itself (F1018).
    val desk = MaterialTheme.colorScheme.surfaceContainerHigh

    // While a rotation or the save is running, Back is swallowed: leaving then would strand a half-written file.
    BackHandler(enabled = blocked) { }
    // Back steps out of the editor (its edits stay: Cancel is the button that takes them back), the Save step, or an open panel.
    BackHandler(enabled = !blocked && (step != STEP_MAIN || panel != PANEL_MAIN)) {
        when {
            step != STEP_MAIN -> { step = STEP_MAIN; panel = PANEL_MAIN }
            else -> panel = PANEL_MAIN
        }
    }
    BackHandler(enabled = !blocked && step == STEP_MAIN && panel == PANEL_MAIN) { onBack() }

    var decodeFailed by remember(key, rotationTick) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(initialValue = null, key, rotationTick) {
        value = null
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 1800) }
        decodeFailed = value == null
        if (value == null) rotatedPlaceholder = null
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
    // Read at the moment of the call, not from the last composition: the edge sliders send a step on every drag event,
    // and two of them can be held at once.
    fun updateAdjustments(
        bri: Int? = null,
        con: Int? = null,
        sat: Int? = null,
        removeShadows: Boolean? = null,
        removeFingers: Boolean? = null
    ) {
        val now = adjustments[key] ?: newPageAdjustments
        val s = reviewSliders(now)
        val next = nextReviewAdjustments(
            bri ?: s.first, con ?: s.second, sat ?: s.third,
            removeShadows ?: now.removeShadows, removeFingers ?: now.removeFingers, now, newPageAdjustments
        )
        if (next == null) adjustments.remove(key) else adjustments[key] = next
    }

    // Each of the three previews below renders only while its panel shows it (the filter strip on Filters, the
    // filtered photo under the outline on Crop, the finished page on the others), one render at a time on the preview
    // thread. Every corner drag and slider step changes their inputs, and renders nobody saw (for the finished page, of
    // the full photo) used to start after each short pause.
    val showsFilters = inEditor && panel == PANEL_FILTERS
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
        // Each tile shows as soon as it is made: all six used to shimmer until the last was done, a second or more. A run that
        // is no longer wanted (another page, another slider step) stops at its next tile and shows none of them.
        val run = currentCoroutineContext()[Job]
        // Handed over to this (the main) thread: state the screen reads is written here only, never from the preview thread.
        val tiles = Channel<Pair<PageFilter, Bitmap>>(Channel.UNLIMITED)
        val showing = launch { for (tile in tiles) previews = previews + tile }
        try {
            withContext(BackgroundWork.previews) {
                runCatching {
                    ImageProcessor.filterPreviews(image, quad, adjustments = pageAdjustments) { filter, tile -> run?.ensureActive(); tiles.trySend(filter to tile) }
                }.getOrNull()
            }?.let { showing.cancel(); previews = it; previewsFrom.rendered = inputs; FilterPreviewMemory.put(memoryKey, it) }
        } finally {
            showing.cancel(); tiles.close()
        }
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
    // The outline whose cut-out could not be made: only then does the preview below fall back to the photo's file.
    var warpedBaseFailed by remember(key, rotationTick) { mutableStateOf<CropQuad?>(null) }
    LaunchedEffect(bitmap, previewQuad, rotationTick, showsCrop) {
        val image = bitmap ?: return@LaunchedEffect
        val quad = previewQuad ?: return@LaunchedEffect
        if (showsCrop) return@LaunchedEffect
        if (warpedPreviewBase != null) delay(100.milliseconds)
        val made = withContext(BackgroundWork.livePreview) {
            runCatching { ImageProcessor.prepareWarpedPreviewBase(image, quad, maxDimension = REVIEW_PREVIEW_MAX_SIDE) }.getOrNull()
        }
        if (made != null) { warpedPreviewBase = made; warpedBaseQuad = quad } else warpedBaseFailed = quad
    }

    // Set by a tap on Remove fingers until the page has been looked at: with no finger on it the chip says so and goes back
    // off, instead of staying on over a page it did nothing to (with All pages chosen it stays on for the others).
    var checkFingers by remember(key, rotationTick) { mutableStateOf(false) }

    var resultPreview by remember(key, rotationTick) { mutableStateOf<Bitmap?>(null) }
    // The adjustments [resultPreview] was rendered with: a slider drag shows its brightness and contrast on the picture at
    // once ([reviewLiveTone]) while the render for the new value, which takes a moment, is made.
    var resultAdjustments by remember(key, rotationTick) { mutableStateOf<PageAdjustments?>(null) }
    // True while a new look renders: the old picture stays up, so without a sign a tap on a filter or Enhance looked ignored.
    var resultRendering by remember(key, rotationTick) { mutableStateOf(false) }
    val resultFrom = remember(key, rotationTick) { PreviewInputs() }
    // The look the page has now (filter and sliders). The preview follows it live: a drag on an edge slider changes it
    // dozens of times a second, so instead of waiting for a pause (which showed nothing until the finger stopped) the
    // newest look is rendered as soon as the preview thread is free, the ones in between are skipped (conflate), and a
    // short rest after each render keeps the thread, and the phone, from running flat out. Nothing here runs on the
    // main thread but the state writes.
    val currentLook by rememberUpdatedState(pageFilter to pageAdjustments)
    LaunchedEffect(bitmap, previewQuad, rotationTick, showsCrop, warpedPreviewBase, warpedBaseFailed) {
        if (bitmap == null) return@LaunchedEffect
        val quad = previewQuad ?: return@LaunchedEffect
        if (showsCrop) return@LaunchedEffect
        snapshotFlow { currentLook }.conflate().collect { (filter, adjusted) ->
            val inputs = listOf(quad, filter, adjusted)
            if (inputs == resultFrom.rendered) return@collect
            val base = warpedPreviewBase?.takeIf { warpedBaseQuad == quad }
            // The cut-out page is on its way (the effect above), and this one starts again when it is there. The fallback
            // used to start meanwhile on the same thread: the photo was decoded and cut a second time, could not be stopped,
            // and the look that was wanted waited behind it (speed review 2026-12-24).
            if (base == null && warpedBaseFailed != quad) return@collect
            resultRendering = true
            try { withContext(BackgroundWork.livePreview) {
                runCatching {
                    // With the cut-out page at hand only the look is applied; the full decode and cut-out is the fallback.
                    if (base != null) ImageProcessor.renderLookPreview(base, filter, adjusted)
                    else ImageProcessor.renderPreview(File(uri.path.orEmpty()), filter, 0, quad, adjusted, maxDimension = REVIEW_PREVIEW_MAX_SIDE)
                }.getOrNull()
            }?.let { resultPreview = it; resultAdjustments = adjusted; resultFrom.rendered = inputs; rotatedPlaceholder = null } } finally { resultRendering = false }
            delay(PREVIEW_REST)
        }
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

    // Undo and Redo (top bar, in the Filters editor and while cropping) step through the page's changes. [settled] is the
    // page as last seen; a change moves it on. A burst (a drag, a run of slider steps) is a run of changes each less than
    // [REVIEW_UNDO_BURST_MS] after the one before: its first change puts where it began on the undo stack, so one Undo
    // takes back all of that burst and no more (R4). A new change empties Redo. The stacks belong to the page on screen.
    var settled by remember(key) { mutableStateOf<ReviewSnapshot?>(null) }
    val undoStack = remember(key) { mutableStateListOf<ReviewSnapshot>() }
    val redoStack = remember(key) { mutableStateListOf<ReviewSnapshot>() }
    var burstOpen by remember(key) { mutableStateOf(false) }
    // Bumped when a change lands: the top-bar Undo pulses once, so it is seen without a pill over the page.
    var undoPulse by remember { mutableIntStateOf(0) }
    val liveLook = quads[key]?.let { ReviewSnapshot(it, filters[key], adjustments[key]) }
    LaunchedEffect(key, liveLook) {
        val now = liveLook ?: return@LaunchedEffect
        val before = settled
        if (before == null) { settled = now; return@LaunchedEffect }
        if (before != now) {
            settled = now
            // R3: a change the app made by itself (an automatic look, a curved outline) is not offered for undo.
            if (!autoChanged.remove(key)) {
                if (!burstOpen) {
                    undoStack.add(before)
                    if (undoStack.size > REVIEW_UNDO_DEPTH) undoStack.removeAt(0)
                    undoPulse++
                }
                redoStack.clear()
                burstOpen = true
            }
        }
        if (burstOpen) {
            delay(REVIEW_UNDO_BURST_MS)
            burstOpen = false
        }
    }
    val canUndo = undoStack.isNotEmpty()
    val canRedo = redoStack.isNotEmpty()
    /** The outlines Undo and Redo hold turn with the photo (a turn is in the photo and is not offered for undo). */
    fun turnChipOutlines(clockwise: Boolean) {
        settled = settled?.let { it.copy(quad = rotateQuad(it.quad, clockwise)) }
        undoStack.indices.forEach { i -> undoStack[i] = undoStack[i].copy(quad = rotateQuad(undoStack[i].quad, clockwise)) }
        redoStack.indices.forEach { i -> redoStack[i] = redoStack[i].copy(quad = rotateQuad(redoStack[i].quad, clockwise)) }
    }
    fun restore(start: ReviewSnapshot) {
        // Moved on first, so the change below is not mistaken for a new one that deserves its own Undo step.
        settled = start
        burstOpen = false
        quads[key] = start.quad
        if (start.filter == null) filters.remove(key) else filters[key] = start.filter
        if (start.adjustments == null) adjustments.remove(key) else adjustments[key] = start.adjustments
        if (!start.quad.isCurved) curveMode = false
    }
    fun undo() {
        val here = liveLook ?: return
        val to = undoStack.removeLastOrNull() ?: return
        redoStack.add(here)
        restore(to)
    }
    fun redo() {
        val here = liveLook ?: return
        val to = redoStack.removeLastOrNull() ?: return
        undoStack.add(here)
        restore(to)
    }

    fun rotate(clockwise: Boolean) {
        if (blocked) return
        working = true
        scope.launch {
            // The turn is written into the photo's EXIF orientation: no pixels are re-encoded, nothing is
            // downscaled, and every later step reads the tag. The outline turns with it.
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    rotatePhotoAtomically(File(uri.path.orEmpty()), if (clockwise) 90 else -90)
                }
            }
            result.onSuccess {
                val turnedPreview = (resultPreview ?: rotatedPlaceholder)?.let { shown ->
                    withContext(Dispatchers.Default) { rotatePreviewBitmap(shown, clockwise) }
                }
                quads[key]?.let { quads[key] = rotateQuad(it, clockwise) }
                // A turn is in the photo itself and cannot be undone by the chip: it turns the chip's outlines with it
                // and offers nothing for the turn.
                turnChipOutlines(clockwise)
                // Previews made before the turn are of the photo as it was: a full-frame outline is the same after a
                // turn, so a review opened again would have shown them (T55-09).
                FilterPreviewMemory.clear()
                rotatedPlaceholder = turnedPreview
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
                    runCatching { rotatePhotoAtomically(File(page.path.orEmpty()), 90) }.isSuccess
                }
            }
            turned.forEach { page -> page.toString().let { k -> quads[k]?.let { quads[k] = rotateQuad(it, true) } } }
            // Pages with no outline yet (gallery picks not shown here) have none to turn: theirs is found later, and
            // must then be found on the turned photo.
            if (turned.isNotEmpty()) onRotated(turned)
            if (uri in turned) {
                val turnedPreview = (resultPreview ?: rotatedPlaceholder)?.let { shown ->
                    withContext(Dispatchers.Default) { rotatePreviewBitmap(shown, true) }
                }
                // R1: the chip's outlines turn with the photo, as in rotate(); otherwise Undo wrote an unturned outline back.
                turnChipOutlines(true)
                rotatedPlaceholder = turnedPreview
            }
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

    // The Filters editor changes this page's look (and, with Apply to all pages, the others'): what every page had when it
    // opened is kept, so Cancel can put it all back. Back and Done keep the edits.
    var editorStart by remember { mutableStateOf<ReviewEditorStart?>(null) }
    fun openEditor() {
        if (blocked) return
        editorStart = ReviewEditorStart(
            filters = pages.associate { it.toString() to filters[it.toString()] },
            adjustments = pages.associate { it.toString() to adjustments[it.toString()] },
            defaultFilter = defaultFilter
        )
        curveMode = false
        panel = PANEL_FILTERS
        step = STEP_EDITOR
    }
    fun closeEditor() { step = STEP_MAIN; panel = PANEL_MAIN; editorStart = null }
    /** Every page's look as it is now, to put back later. */
    fun looksNow() = ReviewEditorStart(
        filters = pages.associate { it.toString() to filters[it.toString()] },
        adjustments = pages.associate { it.toString() to adjustments[it.toString()] },
        defaultFilter = defaultFilter
    )
    fun putBack(start: ReviewEditorStart) {
        val here = pages.map { it.toString() }.toSet()
        start.filters.forEach { (k, f) -> if (k in here) { if (f == null) filters.remove(k) else filters[k] = f } }
        start.adjustments.forEach { (k, a) -> if (k in here) { if (a == null) adjustments.remove(k) else adjustments[k] = a } }
        if (defaultFilter != start.defaultFilter) onDefaultFilterChange(start.defaultFilter)
    }
    val discardedLabel = stringResource(R.string.scan_review_changes_discarded)
    fun cancelEditor() {
        val start = editorStart
        val edited = looksNow()
        if (start != null) putBack(start)
        closeEditor()
        // Cancel is not a dialog and not final: what was thrown away can be brought back for a few seconds (P2, P5).
        if (start != null && (start.filters != edited.filters || start.adjustments != edited.adjustments)) {
            reviewSnackbar.currentSnackbarData?.dismiss()
            scope.launch {
                val answer = reviewSnackbar.showSnackbar(discardedLabel, actionLabel = undoLabel, duration = SnackbarDuration.Short)
                if (answer == SnackbarResult.ActionPerformed && !saving) putBack(edited)
            }
        }
    }
    // "This page | All pages" in the Filters editor: with All pages chosen, a look picked on one page goes to every page.
    // Remembered for the scan (saved with the screen); a new scan starts on This page.
    var applyAll by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(checkFingers, warpedPreviewBase) {
        val cut = warpedPreviewBase
        if (!checkFingers || cut == null) return@LaunchedEffect
        val found = withContext(BackgroundWork.previews) { ImageProcessor.hasFingers(cut) }
        checkFingers = false
        if (found) return@LaunchedEffect
        if (!applyAll) updateAdjustments(removeFingers = false)
        reviewSnackbar.currentSnackbarData?.dismiss()
        scope.launch { reviewSnackbar.showSnackbar(resources.getString(R.string.doc_no_fingers_found), duration = SnackbarDuration.Short) }
    }
    fun applyLookToAll() {
        val chosen = adjustments[key]
        val look = filters[key] ?: defaultFilter
        pages.forEach { page ->
            val p = page.toString()
            if (p != key && filters[p] != look) filters[p] = look
            if (chosen == null) adjustments.remove(p) else if (adjustments[p] != chosen) adjustments[p] = chosen
        }
        if (defaultFilter != look) onDefaultFilterChange(look)
    }
    fun chooseScope(all: Boolean) {
        if (blocked || all == applyAll) return
        applyAll = all
        if (!all) return
        val before = looksNow()
        applyLookToAll()
        val after = looksNow()
        if (before.filters == after.filters && before.adjustments == after.adjustments) return
        reviewSnackbar.currentSnackbarData?.dismiss()
        scope.launch {
            val answer = reviewSnackbar.showSnackbar(
                resources.getString(R.string.scan_review_applied_all, pages.size), actionLabel = undoLabel, duration = SnackbarDuration.Short
            )
            if (answer == SnackbarResult.ActionPerformed && !saving) { applyAll = false; putBack(before) }
        }
    }
    // While All pages is chosen, each later change to the page on screen (a filter, a slider, Undo) goes to the others too.
    // The look the page has when this starts is not pushed: only what changes after it.
    LaunchedEffect(step == STEP_EDITOR, applyAll, key) {
        if (step != STEP_EDITOR || !applyAll) return@LaunchedEffect
        var first = true
        snapshotFlow { filters[key] to adjustments[key] }.collect {
            if (first) first = false else applyLookToAll()
        }
    }

    if (choosingFolder && onFolderChange != null) {
        FolderPickerDialog(
            title = stringResource(R.string.scan_review_folder_dialog_title),
            confirmLabel = stringResource(R.string.common_done),
            folders = folders,
            initial = folder,
            suggested = suggestedFolder,
            onDismiss = { choosingFolder = false },
            onConfirm = { chosen -> onFolderChange(chosen.trim()); choosingFolder = false }
        )
    }

    // Only the last page still asks: removing it closes the review, so there would be no screen left to offer Undo on.
    if (confirmDelete) {
        DecisionSheet(
            title = stringResource(R.string.scan_review_delete_page),
            body = stringResource(R.string.scan_review_delete_confirm),
            actions = listOf(
                DecisionAction(stringResource(R.string.common_delete), DecisionStyle.DESTRUCTIVE_FILLED, "review_delete_last") {
                    confirmDelete = false
                    quads.remove(key)
                    filters.remove(key)
                    adjustments.remove(key)
                    Thread { File(uri.path.orEmpty()).delete() }.start()
                    pages.remove(uri)
                    if (pages.isEmpty()) onBack() else onIndexChange(current.coerceAtMost(pages.lastIndex))
                },
                DecisionAction(stringResource(R.string.scan_review_keep_page), DecisionStyle.SECONDARY, "review_delete_keep") { confirmDelete = false }
            ),
            onDismiss = { confirmDelete = false }
        )
    }

    // What needs a look on this page: its quality notes and a repeat of an earlier page. They show as one small chip in
    // the top bar (not a box above the page, which took 54 to 80 dp of the page's height); tapping it opens the details
    // and the actions. Keep hides the chip for this page, for as long as the screen lives.
    val issues = quality[key].orEmpty()
    val keptNotes = remember { mutableStateListOf<String>() }
    val shownIssues = if (key in keptNotes) emptySet() else issues
    val earlierNumber = duplicateEarlier?.let { pages.indexOf(it) + 1 } ?: 0
    val noteVisible = bitmap != null && (shownIssues.isNotEmpty() || earlierNumber > 0)
    var noteSheet by rememberSaveable { mutableStateOf(false) }
    // T107: a lone page whose edges the finder was unsure of opens straight in the crop editor (handles and loupe);
    // in a batch the page is only marked, with a one-tap Adjust crop, so reviewing is not interrupted.
    LaunchedEffect(key, PageIssue.CHECK_EDGES in issues) {
        if (PageIssue.CHECK_EDGES in issues && pages.size == 1 && !blocked) { step = STEP_MAIN; panel = PANEL_CROP }
    }
    if (noteSheet && noteVisible) {
        ReviewPageNoteSheet(
            page = current + 1,
            issues = shownIssues,
            duplicateOf = earlierNumber,
            onAdjustCrop = { noteSheet = false; step = STEP_MAIN; panel = PANEL_CROP }.takeIf { !blocked && panel != PANEL_CROP },
            onRetake = onRetake?.takeIf { !blocked }?.let { retake -> { noteSheet = false; retake() } },
            onKeep = { noteSheet = false; keptNotes += key; keptDuplicates += key },
            onRemove = { noteSheet = false; removePage() }.takeIf { !blocked },
            onDismiss = { noteSheet = false }
        )
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().displayCutoutPadding()) {
        // Top bar: Back · page note chip · Undo · overflow. Retake and Delete sit in the bottom row beside Rotate and Save (U6,
        // F396), within reach of a thumb; Save is the large button there.
        var menu by remember { mutableStateOf(false) }
        // Fades in once the checks finish (they run after the page is shown), so the bar does not jump. A value, not
        // written inside the Row, so AnimatedVisibility resolves against this Column and not the Row's scope.
        val noteChip: @Composable () -> Unit = {
            AnimatedVisibility(visible = noteVisible, enter = fadeIn(tween(MotionTokens.SMALL_MS)), exit = fadeOut(tween(120))) {
                val lines = buildList {
                    qualityMessages(shownIssues).forEach { add(stringResource(it)) }
                    if (earlierNumber > 0) add(stringResource(R.string.scan_duplicate_notice, current + 1, earlierNumber))
                }
                ReviewPageNoteChip(
                    label = stringResource(reviewNoteChipLabelRes(shownIssues, earlierNumber > 0)),
                    description = lines.joinToString(". ") + ". " + stringResource(R.string.scan_quality_chip_hint),
                    onClick = { noteSheet = true }
                )
            }
        }
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            when (step) {
                // Back keeps the edits, like Done at the foot; Cancel (also at the foot) is the one that takes them back.
                STEP_EDITOR -> IconButton(enabled = !blocked, onClick = ::closeEditor) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                STEP_SAVE -> IconButton(enabled = !blocked, onClick = { step = STEP_MAIN }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                else -> IconButton(enabled = !blocked, onClick = { if (panel != PANEL_MAIN) panel = PANEL_MAIN else onBack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(if (panel != PANEL_MAIN) R.string.common_back else if (backToCamera) R.string.scan_review_back_to_camera else R.string.common_back))
                }
            }
            // The title: the editor and the Save step name themselves; the plain review says which page is on screen.
            val screenTitle = when (step) {
                STEP_EDITOR -> stringResource(R.string.doc_filters)
                STEP_SAVE -> stringResource(R.string.scan_review_save_title)
                else -> if (pages.size > 1) stringResource(R.string.scan_review_adjust_page, current + 1) else stringResource(R.string.scan_review_adjust_page_single)
            }
            val barTitleStyle = MaterialTheme.typography.titleMedium.cappedFontScale()
            if (step == STEP_MAIN) {
                Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                    noteChip()
                    if (pages.size > 1) {
                        // "Page 2 of 12", centred; beside the note chip there is only room for "2/12" (the chip wins).
                        Text(
                            if (noteVisible) "${current + 1}/${pages.size}" else stringResource(R.string.viewer_page_of, current + 1, pages.size),
                            style = barTitleStyle,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = barTitleStyle.fontSize),
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag(REVIEW_PAGE_TITLE_TAG)
                                .semantics { heading(); contentDescription = screenTitle }
                        )
                    } else {
                        Box(Modifier.weight(1f).fillMaxHeight().semantics { heading(); contentDescription = screenTitle })
                    }
                }
            } else if (step == STEP_EDITOR && pages.size > 1) {
                // The editor's pager: "‹ Page 2 of 10 ›". Each page can be given its own look without leaving the editor;
                // swiping the page turns it too.
                Row(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = screenTitle }, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        enabled = !blocked && current > 0, onClick = { onIndexChange(current - 1) },
                        modifier = Modifier.requiredSize(48.dp).testTag(REVIEW_EDITOR_PREVIOUS_TAG)
                    ) { Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.scan_review_previous_page)) }
                    Text(
                        stringResource(R.string.viewer_page_of, current + 1, pages.size),
                        style = barTitleStyle,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = barTitleStyle.fontSize),
                        modifier = Modifier.weight(1f).testTag(REVIEW_PAGE_TITLE_TAG).semantics { heading() }
                    )
                    IconButton(
                        enabled = !blocked && current < pages.lastIndex, onClick = { onIndexChange(current + 1) },
                        modifier = Modifier.requiredSize(48.dp).testTag(REVIEW_EDITOR_NEXT_PAGE_TAG)
                    ) { Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.scan_review_next_page)) }
                }
            } else {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    Text(
                        screenTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp).semantics { heading() }
                    )
                }
            }
            // Undo and Redo belong to editing: in the Filters editor and while cropping. Undo pulses once when a change lands.
            if (step == STEP_EDITOR || (step == STEP_MAIN && panel == PANEL_CROP)) {
                val pulseMotion = rememberMotionEnabled()
                val pulse = remember { androidx.compose.animation.core.Animatable(1f) }
                LaunchedEffect(undoPulse) {
                    if (undoPulse > 0 && pulseMotion) {
                        pulse.animateTo(1.15f, tween(100))
                        pulse.animateTo(1f, tween(100))
                    }
                }
                IconButton(
                    enabled = !blocked && canUndo, onClick = ::undo,
                    modifier = Modifier.requiredSize(48.dp).graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }.testTag(REVIEW_UNDO_TAG)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.scan_review_undo))
                }
                IconButton(enabled = !blocked && canRedo, onClick = ::redo, modifier = Modifier.requiredSize(48.dp).testTag(REVIEW_REDO_TAG)) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo))
                }
            }
            // No Save here: the large Next / Save button at the bottom does the same, and two primary buttons for one action
            // made the screen read as if they did different things.
            if (step == STEP_MAIN) Box {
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
                    if (pages.size > 1) {
                        // W2-A: the strip reorders by dragging; this opens the buttons panel for long scans and TalkBack.
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ux3_review_reorder_pages)) },
                            leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
                            enabled = !blocked,
                            modifier = Modifier.testTag(REVIEW_MENU_REORDER_TAG),
                            onClick = { menu = false; panel = PANEL_REORDER }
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
        // Zoom belongs to the page shown: another page, or another panel, starts at fit again.
        val zoom = remember(key, panel) { ReviewZoomState() }
        val isZoomed = zoom.zoomed
        // Pages follow the reading direction: swiping towards the end of the row (left in LTR, right in RTL) goes forward.
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val haptic = LocalHapticFeedback.current
        val stage: @Composable (Modifier) -> Unit = { stageModifier -> Box(stageModifier.padding(bottom = 4.dp)) {
        // The edge sliders (brightness left, contrast right) belong to the looks, so only the Filters editor has them.
        val sideSliders = inEditor && bitmap != null && quads[key] != null
        Box(
            Modifier
                .fillMaxSize()
                .testTag(REVIEW_PAGE_AREA_TAG)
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
                .padding(if (panel == PANEL_CROP) 0.dp else 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val image = bitmap
            val quad = quads[key]
            val keepRotated = panel != PANEL_CROP && !decodeFailed && rotatedPlaceholder != null && quad != null
            if ((image == null && !keepRotated) || quad == null) {
                PagePictureWait(decodeFailed)
            } else if (panel == PANEL_CROP && image != null) {
                CropCanvas(
                    image = image,
                    display = filteredView ?: image,
                    crop = quad,
                    curveMode = curveMode,
                    enabled = !blocked,
                    accent = primary,
                    onCropChange = { quads[key] = it; rotatedPlaceholder = null; onCropEdited?.invoke(key) }
                )
            } else {
                // The finished page (R27); pinch to zoom, double tap to zoom, pan when zoomed, and press/tap to compare Original.
                val canCompare = inEditor && (pageFilter != PageFilter.ORIGINAL || !pageAdjustments.isNeutral()) && warpedPreviewBase != null
                var holdingOriginal by remember(key, panel) { mutableStateOf(false) }
                var lockedOriginal by remember(key, panel) { mutableStateOf(false) }
                val comparing = canCompare && (holdingOriginal || lockedOriginal)
                val shownBitmap = reviewShownBitmap(comparing, warpedPreviewBase, resultPreview, rotatedPlaceholder, filteredView, image)
                if (shownBitmap != null) {
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .testTag(REVIEW_ZOOM_TAG)
                                // Leaves a one-finger drag at fit to the page swipe above; zoomed, it pans.
                                .reviewZoom(zoom, key to panel),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = shownBitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                // A slider drag shows on the picture at once; the render for it replaces this a moment later.
                                colorFilter = if (comparing || shownBitmap !== resultPreview) null else reviewLiveTone(resultAdjustments, pageAdjustments),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoom.scale
                                        scaleY = zoom.scale
                                        translationX = if (zoom.zoomed) zoom.offset.x else swipe
                                        translationY = if (zoom.zoomed) zoom.offset.y else 0f
                                        if (!zoom.zoomed) {
                                            alpha = (1f - (abs(swipe) / 500f)).coerceIn(0.5f, 1f)
                                        }
                                    }
                            )
                        }
                        ScanProLoading(
                            loading = resultRendering && !comparing && resultPreview != null,
                            kind = LoadingKind.Inline,
                            size = 22.dp,
                            modifier = Modifier.align(Alignment.TopEnd).padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = if (sideSliders) 52.dp else 12.dp)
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
                                    // Alone at the foot of the page, centred, clear of both edge sliders.
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = if (sideSliders) 52.dp else 8.dp, vertical = 8.dp)
                                    .heightIn(min = 48.dp)
                                    .testTag(REVIEW_ORIGINAL_TAG)
                                    .clip(RoundedCornerShape(50))
                                    .pointerInput(key, panel) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val startedAt = down.uptimeMillis
                                            holdingOriginal = true
                                            originalSeen = true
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
                                            originalSeen = true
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
        }
        // Thin sliders on the very edges of the page area, over the desk and the page's margins: brightness on the
        // left, contrast on the right. The values are the Adjust tab's own (same state, same range, per page).
        if (sideSliders) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val sliderHeight = (maxHeight * 0.66f).coerceIn(112.dp, 300.dp).coerceAtMost(maxHeight)
                ReviewSideSlider(
                    label = stringResource(R.string.scan_review_side_brightness),
                    icon = Icons.Default.WbSunny,
                    value = sliders.first,
                    enabled = !blocked,
                    atStart = true,
                    onValueChange = { updateAdjustments(bri = it) },
                    onReset = { updateAdjustments(bri = 0) },
                    modifier = Modifier.align(Alignment.CenterStart).requiredHeight(sliderHeight).testTag(REVIEW_SIDE_BRIGHTNESS_TAG)
                )
                ReviewSideSlider(
                    label = stringResource(R.string.scan_review_side_contrast),
                    icon = Icons.Default.Contrast,
                    value = sliders.second,
                    enabled = !blocked,
                    atStart = false,
                    onValueChange = { updateAdjustments(con = it) },
                    onReset = { updateAdjustments(con = 0) },
                    modifier = Modifier.align(Alignment.CenterEnd).requiredHeight(sliderHeight).testTag(REVIEW_SIDE_CONTRAST_TAG)
                )
            }
        }
        // First-time tips (P7), each once ever, at the top of the page area and never over its centre.
        val tipContext = LocalContext.current
        var tipsClosed by rememberSaveable { mutableStateOf(emptyList<String>()) }
        val stripTips = step == STEP_MAIN && panel == PANEL_MAIN && pages.size > 1 && bitmap != null
        val reorderTipDue = stripTips && rememberScanTipDue(tipContext, SCAN_TIP_REORDER)
        LaunchedEffect(zoom.zoomed) { if (zoom.zoomed && SCAN_TIP_ZOOM !in tipsClosed) tipsClosed = tipsClosed + SCAN_TIP_ZOOM }
        val tipKey = when {
            // F1010: first that the page can be zoomed, then that Original compares; each goes once it is done, or after a few seconds.
            inEditor && SCAN_TIP_ZOOM !in tipsClosed && rememberScanTipDue(tipContext, SCAN_TIP_ZOOM) -> SCAN_TIP_ZOOM
            inEditor && originalSeen -> null
            inEditor -> SCAN_TIP_EDITOR
            // The strip's two gestures, one tip at a time: drag to reorder first, then (after its "Got it", or on a later
            // scan) swipe up to remove.
            stripTips && reorderTipDue && SCAN_TIP_REORDER !in tipsClosed -> SCAN_TIP_REORDER
            stripTips -> SCAN_TIP_SWIPE_REMOVE
            else -> null
        }
        if (tipKey != null && bitmap != null && tipKey !in tipsClosed && (tipKey == SCAN_TIP_REORDER || tipKey == SCAN_TIP_ZOOM || rememberScanTipDue(tipContext, tipKey))) {
            ScanTip(
                text = stringResource(
                    when (tipKey) {
                        SCAN_TIP_ZOOM -> R.string.hand_zoom
                        SCAN_TIP_EDITOR -> R.string.scan_tip_editor
                        SCAN_TIP_SWIPE_REMOVE -> R.string.scan_tip_review_swipe_remove
                        else -> R.string.scan_tip_review_reorder
                    }
                ),
                move = when (tipKey) {
                    SCAN_TIP_ZOOM -> HandMove.PINCH
                    SCAN_TIP_EDITOR -> HandMove.HOLD
                    SCAN_TIP_SWIPE_REMOVE -> HandMove.SWIPE_UP
                    else -> HandMove.HOLD_AND_DRAG
                },
                onDismiss = { tipsClosed = tipsClosed + tipKey },
                // In the editor just above the Original button it talks about, and off the top of the page.
                modifier = if (inEditor) Modifier.align(Alignment.BottomCenter).padding(start = 52.dp, end = 52.dp, bottom = 64.dp)
                    else Modifier.align(Alignment.TopCenter).padding(horizontal = if (sideSliders) 52.dp else 10.dp, vertical = 8.dp)
            )
        }
        } }

        // Thumbnails, filters and sliders; below the page, or beside it in landscape.
        // False with animations turned off in system settings.
        val panelMotion = rememberMotionEnabled()


        // Name the document before saving, as Adobe Scan and CamScanner allow; left alone, it is named automatically. It sits
        // with the Save button: under the controls in portrait, pinned beside it in landscape.
        val nameRow: @Composable () -> Unit = {
            if (onNameChange != null || onFolderChange != null) {
                // The name over the folder, each the full width, so neither is cut (P4). The name is typed in place.
                Column(Modifier.fillMaxWidth()) {
                    if (onNameChange != null) {
                        ReviewNameField(
                            name = name,
                            suggestedName = suggestedName,
                            enabled = !blocked,
                            onNameChange = onNameChange,
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp)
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
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp).testTag(REVIEW_FOLDER_CELL_TAG)
                        )
                    }
                    // W5-B: an existing folder the scan probably belongs in; one tap applies it, nothing is created. Gone
                    // once a folder is chosen or the folder choice has been opened.
                    if (onFolderChange != null && showFolderSuggestion(suggestedFolder, folders, folder, folderChoiceSeen)) {
                        SuggestedFolderChip(
                            folder = suggestedFolder.orEmpty(),
                            onApply = { onFolderChange(suggestedFolder.orEmpty()) },
                            enabled = !blocked,
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp)
                        )
                    }
                }
            }
        }

        val lowerControls: @Composable ColumnScope.() -> Unit = {
        if (step == STEP_MAIN && !inCrop && panel != PANEL_REORDER) {
            // Every page as a thumbnail: tap one to look at it, "+" takes another page.
            ReviewFilmstrip(
                pages = pages,
                quality = quality,
                duplicates = duplicateOf.keys.filter { it !in keptDuplicates }.toSet(),
                current = current,
                refresh = rotationTick,
                enabled = !blocked,
                onSelect = onIndexChange,
                onAdd = onAdd,
                onMove = ::movePage,
                // Swiped up off the strip: the same removal as Delete, with its "Page n removed · Undo".
                onRemove = { at -> if (!blocked) removePage(at) }
            )
        }
        if (onCardLayout != null && step == STEP_MAIN && panel == PANEL_MAIN) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                OutlinedButton(
                    onClick = onCardLayout, enabled = !blocked,
                    modifier = Modifier.heightIn(min = 48.dp).testTag(REVIEW_CARD_LAYOUT_TAG)
                ) {
                    Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.scan_review_card_layout), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
        // The main review has one row of large actions (Retake, Crop, Filters, Rotate, Delete) and nothing else: the filters,
        // sliders and clean-ups are in the Filters editor, the name and folder in the Save step.
        if (step == STEP_MAIN && panel == PANEL_MAIN) {
            val actionScale = remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).testTag(REVIEW_ACTION_ROW_TAG),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Retake first and Delete last, at the edge and a little apart: the destructive action is not a finger-width
                // from Rotate (as Lens and Adobe Scan order them).
                if (onRetake != null) {
                    Box(Modifier.weight(1f)) {
                        var sideMenu by remember { mutableStateOf(false) }
                        ReviewActionButton(
                            Icons.Default.CameraAlt, stringResource(R.string.scan_review_action_retake), !blocked, primary,
                            // A composed ID card: either side can be shot again alone (W2-A), or both.
                            onClick = { if (onRetakeIdSide != null) sideMenu = true else onRetake() },
                            modifier = Modifier.fillMaxWidth().testTag(REVIEW_ACTION_RETAKE_TAG), sharedScale = actionScale
                        )
                        if (onRetakeIdSide != null) {
                            DropdownMenu(expanded = sideMenu, onDismissRequest = { sideMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ux3_review_retake_front)) },
                                    modifier = Modifier.testTag(REVIEW_RETAKE_FRONT_TAG),
                                    onClick = { sideMenu = false; onRetakeIdSide(true) }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ux3_review_retake_back)) },
                                    modifier = Modifier.testTag(REVIEW_RETAKE_BACK_TAG),
                                    onClick = { sideMenu = false; onRetakeIdSide(false) }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ux3_review_retake_both)) },
                                    modifier = Modifier.testTag(REVIEW_RETAKE_BOTH_TAG),
                                    onClick = { sideMenu = false; onRetake() }
                                )
                            }
                        }
                    }
                }
                ReviewActionButton(
                    Icons.Default.Crop, stringResource(R.string.doc_crop), !blocked, primary,
                    // A page an ID card was put on: its sides are cropped, not the white sheet round them (F1008).
                    onClick = { if (onCardLayout != null) onCardLayout() else panel = PANEL_CROP }, modifier = Modifier.weight(1f).testTag(REVIEW_ACTION_CROP_TAG), sharedScale = actionScale
                )
                ReviewActionButton(
                    Icons.Default.ColorLens, stringResource(R.string.doc_filters), !blocked, primary,
                    onClick = ::openEditor, modifier = Modifier.weight(1f).testTag(REVIEW_ACTION_FILTERS_TAG), sharedScale = actionScale
                )
                // Tap turns the page clockwise; a long press turns it the other way.
                ReviewActionButton(
                    RotateRightIcon, stringResource(R.string.scan_review_rotate), !blocked, primary,
                    onClick = { rotate(clockwise = true) }, modifier = Modifier.weight(1f).testTag(REVIEW_ACTION_ROTATE_TAG),
                    onLongClick = { rotate(clockwise = false) }, onLongClickLabel = stringResource(R.string.scan_review_rotate_left), sharedScale = actionScale
                )
                Spacer(Modifier.width(10.dp))
                ReviewActionButton(
                    Icons.Default.Delete, stringResource(R.string.scan_review_action_delete), !blocked, MaterialTheme.colorScheme.error,
                    onClick = { removePage() }, modifier = Modifier.weight(1f).testTag(REVIEW_ACTION_DELETE_TAG), sharedScale = actionScale
                )
            }
        }
        // Each panel's controls have a different height (the crop buttons, the filter strip and clean-ups). Swapped in
        // one frame, the page above jumped to its new size; the height now glides and the page follows it.
        Column(
            Modifier.fillMaxWidth().then(
                if (panelMotion) Modifier.animateContentSize(tween(MotionTokens.MEDIUM_MS, easing = FastOutSlowInEasing)) else Modifier
            )
        ) {
        if (step == STEP_MAIN && panel == PANEL_CROP) {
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
                    Icon(Icons.Default.Gesture, contentDescription = null, Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.scan_review_curve),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
                    )
                }
            }
            ReviewPanelDone(enabled = !blocked) { panel = PANEL_MAIN }
        } else if (step == STEP_EDITOR) {
            // This page or All pages: always there (it used to be a button that came and went), above the filters.
            if (pages.size > 1) {
                ReviewScopeToggle(
                    allPages = applyAll, enabled = !blocked, onChange = ::chooseScope,
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp)
                )
            }
            // The filters along the foot of the page; the clean-ups and saturation (the old Adjust tab) under them.
            FilterStrip(
                previews = previews,
                selected = pageFilter,
                enabled = !blocked,
                // A filter applies to this page; with All pages chosen above it goes to every page.
                onSelect = { filter -> filters[key] = filter },
                compact = true,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp)
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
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
                        label = { Text(stringResource(R.string.doc_remove_shadows)) }
                    )
                    FilterChip(
                        selected = pageAdjustments.removeFingers,
                        enabled = !blocked,
                        onClick = {
                            checkFingers = !pageAdjustments.removeFingers
                            updateAdjustments(removeFingers = !pageAdjustments.removeFingers)
                        },
                        label = { Text(stringResource(R.string.doc_remove_fingers)) }
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        AdjustmentRow(stringResource(R.string.doc_saturation), sliders.third, !blocked) { updateAdjustments(sat = it) }
                    }
                    // Always there, off until something was changed: as a row of its own that came and went it made the
                    // picture above jump smaller at the first tap. An icon, so it takes no line from the picture.
                    IconButton(
                        enabled = !blocked && adjustments[key] != null,
                        onClick = { adjustments.remove(key) },
                        modifier = Modifier.requiredSize(48.dp).testTag("review_adjust_reset")
                    ) { Icon(Icons.Default.RestartAlt, contentDescription = stringResource(R.string.common_reset)) }
                }
            }
        } else if (step == STEP_MAIN && panel == PANEL_REORDER) {
            // One row: each page's picture with its ‹ › under it (it used to be number-only boxes under the thumbnail strip).
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.fillMaxWidth().testTag(REVIEW_REORDER_ROW_TAG)
            ) {
                itemsIndexed(pages, key = { _, uri -> uri.toString() }, contentType = { _, _ -> "review_reorder_item" }) { index, uri ->
                    ReviewReorderTile(
                        uri = uri, refresh = rotationTick, number = index + 1, current = index == current, enabled = !blocked,
                        canMoveEarlier = index > 0, canMoveLater = index < pages.lastIndex,
                        onSelect = { onIndexChange(index) },
                        onMoveEarlier = { movePage(index, index - 1) },
                        onMoveLater = { movePage(index, index + 1) },
                        modifier = Modifier.animateItem()
                    )
                }
                // The empty page after the last one: the same "Add another page" as in the strip and the menu.
                item(key = "add-page") {
                    AddMoreThumb(stringResource(R.string.scan_review_add_another_page), enabled = !blocked, onClick = onAdd, width = 72.dp, height = 96.dp)
                }
            }
            ReviewPanelDone(enabled = !blocked) { panel = PANEL_MAIN }
        }
        }

        message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        }
    }

        val saveButton: @Composable (Modifier) -> Unit = { buttonModifier ->
            MainButton(
                enabled = !blocked,
                modifier = buttonModifier.testTag(REVIEW_SAVE_BUTTON_TAG),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                // Always saves the whole scan, from any page; the thumbnails and swiping move between pages.
                onClick = onDone
            ) {
                if (processing) {
                    ProcessingDots(MaterialTheme.colorScheme.onPrimary)
                } else {
                    SaveLabel(
                        when {
                            saveAnyway -> stringResource(R.string.scan_review_save_anyway, pages.size)
                            forText -> stringResource(R.string.text_mode_get_text)
                            pages.size > 1 -> stringResource(R.string.scan_review_save_all, pages.size)
                            else -> stringResource(R.string.scan_review_save_page)
                        }
                    )
                }
            }
        }

        // The main step's foot: what will be saved (name · folder · format) on one line, then Save, which saves straight
        // away with exactly that (owner, 2026-12-19: four taps from the shutter to a saved file). The line opens the Save
        // step, where the three can be changed; the choices stay for the scan and the next one.
        val hasSaveStep = onNameChange != null || onFolderChange != null
        val mainFoot: @Composable ColumnScope.() -> Unit = {
            if (hasSaveStep) {
                ReviewSaveSummaryLine(
                    parts = buildList {
                        if (onNameChange != null) add(reviewNameShown(name, suggestedName, stringResource(R.string.scan_review_name_auto)))
                        if (onFolderChange != null) add(folder.ifBlank { stringResource(R.string.lib_no_folder) })
                        if (onSaveAsImagesChange != null) add(stringResource(if (saveAsImages) R.string.scan_save_format_jpg else R.string.scan_save_format_pdf))
                    },
                    enabled = !blocked,
                    onClick = { step = STEP_SAVE },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
            }
            saveButton(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp))
        }
        // The Filters editor's foot: Cancel and Done where Save sits in the main step, so the main action is always in one place.
        val editorFoot: @Composable ColumnScope.() -> Unit = {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    enabled = !blocked, onClick = ::cancelEditor,
                    modifier = Modifier.heightIn(min = 48.dp).testTag(REVIEW_EDITOR_CANCEL_TAG)
                ) { Text(stringResource(R.string.common_cancel), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1) }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = !blocked, onClick = ::closeEditor,
                    modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 132.dp).testTag(REVIEW_EDITOR_DONE_TAG),
                    colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) { Text(stringResource(R.string.common_done), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1) }
            }
        }

        if (step == STEP_SAVE) {
            // The Save step: a look at the result, as large as the options leave room for, then the name, the folder, the
            // format and Save. When they do not all fit (200 % text) the preview keeps its least height and this scrolls.
            Column(Modifier.weight(1f).fillMaxWidth().testTag(REVIEW_SAVE_STEP_TAG)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val region = constraints.maxHeight
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        ReviewPageAndTools(
                            regionHeight = region,
                            minPage = REVIEW_SAVE_PREVIEW_MIN_HEIGHT,
                            page = { ReviewSavePager(pages, quads, filters, adjustments, defaultFilter, newPageAdjustments, index, Modifier.fillMaxSize()) },
                            tools = {
                                nameRow()
                                if (onSaveAsImagesChange != null) {
                                    Text(
                                        stringResource(R.string.scan_save_format_label), style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
                                    )
                                    ChoiceCards(
                                        listOf(
                                            ChoiceOption(false, stringResource(R.string.scan_save_format_pdf), stringResource(R.string.scan_save_format_pdf_example), enabled = !blocked),
                                            ChoiceOption(true, stringResource(R.string.scan_save_format_jpg), stringResource(R.string.scan_save_format_jpg_example), enabled = !blocked),
                                        ),
                                        saveAsImages, onSaveAsImagesChange,
                                        Modifier.padding(horizontal = 16.dp).testTag(REVIEW_SAVE_FORMAT_TAG),
                                        showExamples = true
                                    )
                                }
                                message?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                        )
                    }
                }
                SaveArea {
                    saveButton(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp))
                }
            }
        } else if (landscape) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                stage(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp))
                // A wide window (a tablet, a large phone on its side) gives the tools a little more room.
                Column(Modifier.width(if (LocalConfiguration.current.screenWidthDp >= 800) 360.dp else 320.dp).fillMaxHeight()) {
                    // The tools scroll as one; only the foot stays fixed.
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag(REVIEW_LANDSCAPE_TOOLS_TAG)) {
                        lowerControls()
                        Spacer(Modifier.height(4.dp))
                    }
                    if (inEditor) SaveArea(editorFoot)
                    else if (!inCrop && panel != PANEL_REORDER) SaveArea(mainFoot)
                }
            }
        } else {
            // The page and the tools share the height left between the top bar and the foot: the tools take what they
            // need, the page the rest, never less than its minimum; if both do not fit (200 % text) this scrolls.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val region = constraints.maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag(REVIEW_TOOLS_SCROLL_TAG)) {
                    ReviewPageAndTools(
                        regionHeight = region,
                        minPage = REVIEW_PAGE_MIN_HEIGHT,
                        page = {
                            stage(
                                Modifier.fillMaxSize()
                                    .onGloballyPositioned { pageLift.intValue = it.findRootCoordinates().size.height - it.boundsInRoot().bottom.roundToInt() }
                                    .padding(horizontal = 12.dp)
                            )
                        },
                        tools = { lowerControls() }
                    )
                }
            }
            // Crop and Reorder have their own Done; Save comes back when they close.
            if (inEditor) SaveArea(editorFoot)
            else if (!inCrop && panel != PANEL_REORDER) SaveArea(mainFoot)
        }
    }
    // Over the page's lower edge, clear of the tools and Save: at a fixed height it covered Crop, Filters and Rotate, which
    // then did nothing while "Changes discarded" was up (F788). Without a page above the tools it sits over the save area.
    val overPage = step != STEP_SAVE && !landscape
    val bars = WindowInsets.systemBars
    SnackbarHost(
        reviewSnackbar,
        Modifier.align(Alignment.BottomCenter)
            .windowInsetsPadding(bars.only(WindowInsetsSides.Horizontal))
            .offset { IntOffset(0, -maxOf(if (overPage) pageLift.intValue else 0, 132.dp.roundToPx() + bars.getBottom(this))) }
            .testTag(REVIEW_MESSAGE_TAG)
    )
    }
}

/** The pause after each live preview render of the finished page: bounds the rate while an edge slider is dragged. */
private val PREVIEW_REST = 40.milliseconds

internal const val REVIEW_MESSAGE_TAG = "review_message"
internal const val REVIEW_SAVE_BUTTON_TAG = "review_save_button"
internal const val REVIEW_SAVE_FORMAT_TAG = "review_save_format"
internal const val REVIEW_MENU_REORDER_TAG = "review_menu_reorder"
internal const val REVIEW_RETAKE_FRONT_TAG = "review_retake_front"
internal const val REVIEW_RETAKE_BACK_TAG = "review_retake_back"
internal const val REVIEW_RETAKE_BOTH_TAG = "review_retake_both"
internal const val REVIEW_CARD_LAYOUT_TAG = "review_card_layout"
internal const val REVIEW_LANDSCAPE_TOOLS_TAG = "review_landscape_tools"
internal const val REVIEW_TOOLS_SCROLL_TAG = "review_tools_scroll"

/** The least height the Save step's look at the result keeps (its page count and size lines included). */
internal val REVIEW_SAVE_PREVIEW_MIN_HEIGHT = 270.dp

/** How many steps Undo keeps for a page. */
private const val REVIEW_UNDO_DEPTH = 30

internal const val REVIEW_UNDO_TAG = "review_undo"
internal const val REVIEW_REDO_TAG = "review_redo"
internal const val REVIEW_ORIGINAL_TAG = "review_original"
internal const val REVIEW_PAGE_TITLE_TAG = "review_page_title"
internal const val REVIEW_EDITOR_PREVIOUS_TAG = "review_editor_previous"
internal const val REVIEW_EDITOR_NEXT_PAGE_TAG = "review_editor_next_page"
internal const val REVIEW_REORDER_ROW_TAG = "review_reorder_row"
internal const val REVIEW_FOLDER_CELL_TAG = "review_folder_cell"

/** The least height the page keeps in portrait; at 200 % text the tools scroll rather than squeeze it further. */
internal val REVIEW_PAGE_MIN_HEIGHT = 200.dp

/**
 * Save's label, always whole (design review 2026-12-16: "Save all (…" on a 320 dp phone and in Tamil). No tick beside it
 * (owner's rule: selection and action are shown without ticks). A label that does not fit on one line (even 15 %
 * smaller) takes two centred lines instead of an ellipsis. Grows to 130 % at most: at a 200 % font size "Save all (3)"
 * lost its page count.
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
        val oneLine = width * 0.85f <= room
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

/**
 * The save area at the foot of the review (UI standards pass 2026-12-11): name, folder, the page buttons and Save on
 * their own tinted panel, so the screen reads as two steps, edit the page above and save below, instead of one stack
 * of rows. Layout only; nothing in it changed place or behaviour.
 */
@Composable
internal fun SaveArea(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp).testTag("review_save_area")
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), content = content)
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

/**
 * W5-B: whether "Save to [suggested]?" is offered: there is a suggestion, it is one of the [folders] a scan can be
 * saved into (so never a new or a locked one), no folder is chosen yet, and the folder choice has not been opened.
 */
internal fun showFolderSuggestion(suggested: String?, folders: List<String>, chosen: String, choiceSeen: Boolean): Boolean =
    !suggested.isNullOrBlank() && chosen.isBlank() && !choiceSeen && folders.contains(suggested)

/**
 * Chooses the bitmap shown on the review stage outside Crop. After a rotation, [rotatedPlaceholder] holds the
 * already-cropped preview turned immediately so the stage neither flashes blank while re-decoding nor flashes
 * [rawImage] (uncropped) while the fresh [resultPreview] renders.
 */
internal fun reviewShownBitmap(
    comparing: Boolean,
    warpedPreviewBase: Bitmap?,
    resultPreview: Bitmap?,
    rotatedPlaceholder: Bitmap?,
    filteredView: Bitmap?,
    rawImage: Bitmap?
): Bitmap? = if (comparing) {
    warpedPreviewBase
} else {
    resultPreview ?: rotatedPlaceholder ?: filteredView ?: rawImage
}

/** Turns a preview bitmap by a quarter turn so its dimensions swap and ContentScale.Fit matches the final render. */
internal fun rotatePreviewBitmap(source: Bitmap, clockwise: Boolean): Bitmap? = runCatching {
    val matrix = Matrix().apply { postRotate(if (clockwise) 90f else -90f) }
    Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}.getOrNull()
