package com.example.scanpro.feature.tools.image

import com.example.scanpro.core.designsystem.onPaperAccent
import com.example.scanpro.core.ui.rememberChangedFromStart
import androidx.compose.foundation.layout.Column
import com.example.scanpro.core.designsystem.isLargeText
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.rememberWithStandardFonts
import com.example.scanpro.feature.tools.loadPdfFacts
import android.content.Context
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.launchOrExplain
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import com.example.scanpro.core.ui.rememberAppHaptics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import com.example.scanpro.imaging.StampGesture
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilledTonalButton
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.imaging.PageRanges
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.PdfAddImageTools.Mark
import com.example.scanpro.imaging.PdfAddImageTools.Placement
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.PathEffect
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.StampMode
import com.example.scanpro.feature.tools.StampModeSwitch
import com.example.scanpro.feature.tools.edit.EditLead
import com.example.scanpro.feature.tools.edit.EditHostBar
import com.example.scanpro.feature.tools.edit.EditorUndo

/** The ready-made stamps, as string resources, offered as chips. */
private val STAMP_PRESETS = listOf(
    R.string.add_image_stamp_paid,
    R.string.add_image_stamp_approved,
    R.string.add_image_stamp_draft,
    R.string.add_image_stamp_copy,
    R.string.add_image_stamp_received
)

/** Stamp colours: red, blue, green, black. */
internal val STAMP_COLOURS = listOf(
    0xFFC62828.toInt() to R.string.annotate_colour_red,
    0xFF1565C0.toInt() to R.string.annotate_colour_blue,
    0xFF2E7D32.toInt() to R.string.annotate_colour_green,
    0xFF212121.toInt() to R.string.annotate_colour_black
)

/** A rubber stamp's slight upward turn, anticlockwise as seen. */
private const val STAMP_TILT = 12f

/** What Undo and Redo step between in Add image (H3): the mark's centre, width (as a share of the page) and turn. */
internal data class MarkPose(val centreX: Float, val centreY: Float, val width: Float, val rotation: Float)

/** How long after the last change a mark being set up is handed on to be kept. */
private const val MARK_KEEP_MS = 150L

internal const val ADD_IMAGE_PREVIEW_TAG = "add_image_preview"

/**
 * Add image or stamp (N4): what to add (a stamp or a picture), where (dragged and pinched on the first page), how see-
 * through, and on which pages. The preview shows the mark as it will be drawn: the stamp is laid out by the engine's
 * own [PdfAddImageTools.layoutStamp], so its shape on the page matches the result.
 */
@Composable
internal fun AddImagePage(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (PdfAddImageTools.Options) -> Unit,
    /** Set when shown inside the one Edit PDF screen (P2-1): the mark is added to its working copy at once. */
    host: EditHost? = null,
    /** Inside Edit PDF: the page the person was on (0-based). The preview and the placement use that page; null: page 1. */
    pageIndex: Int? = null,
    /** Switches to the "Every page" half of the merged tool; null hides the switch. */
    onSwitchMode: ((StampMode) -> Unit)? = null
) {
    val context = LocalContext.current
    val facts by produceState<PdfFacts?>(null, uri, pageIndex) {
        value = withContext(Dispatchers.IO) { loadPdfFactsFor(context, uri, pageIndex ?: 0) }
    }
    AddImagePageContent(uri, facts, onDismiss, onConfirm, host, pageIndex, onSwitchMode)
}

/**
 * [loadPdfFacts] for page [page] (0-based, held to the pages there are): its picture and size are the facts' "first
 * page". When the PDF cannot be opened for the preview the facts say so ([PdfFacts.pageCount] null) rather than fall back
 * to page 1's picture and size: placing on page N with page 1's shape in the preview put the mark in the wrong place when
 * the pages differ (m11), so the page shows no picture and the action stays off, with the "cannot be read" message.
 * [open] stands in for the renderer in a test.
 */
internal suspend fun loadPdfFactsFor(
    context: Context,
    uri: Uri,
    page: Int,
    open: suspend (Context, Uri) -> PdfPreviewSession? = { c, u -> runCatching { PdfPreviewSession.open(c, u) }.getOrNull() }
): PdfFacts {
    if (page <= 0) return loadPdfFacts(context, uri)
    val session = open(context, uri) ?: return PdfFacts(null, 0L, null, 0, 0)
    return session.use {
        val shown = page.coerceIn(0, maxOf(0, it.pageCount - 1))
        val (w, h) = it.pageSizePoints(shown) ?: (595 to 842)
        PdfFacts(it.pageCount, 0L, it.render(shown, 900), w, h)
    }
}

/** What the page puts on a PDF page. */
internal enum class MarkKind { STAMP, PICTURE, BORDER }

private val BorderSaver = androidx.compose.runtime.saveable.listSaver<Mark.Border, Any>(
    save = { listOf(it.colour, it.thicknessPt, it.insetPt, it.double) },
    restore = { Mark.Border(it[0] as Int, it[1] as Float, it[2] as Float, it[3] as Boolean) }
)

/** [AddImagePage] with the PDF's [facts] already read (null while reading), so a test can hand them in. */
@Composable
internal fun AddImagePageContent(
    uri: Uri,
    facts: PdfFacts?,
    onDismiss: () -> Unit,
    onConfirm: (PdfAddImageTools.Options) -> Unit,
    host: EditHost? = null,
    /** The page the facts' picture and size are of, when it is not page 1 (Edit PDF's current page, 0-based). */
    pageIndex: Int? = null,
    onSwitchMode: ((StampMode) -> Unit)? = null
) {
    val context = LocalContext.current
    // Kept from before the app closed: the mark as it was set up, which is still to be added to this PDF.
    val kept = remember { host?.markSetup?.let(MarkSetup::decode) }
    var keptFor by rememberSaveable { mutableStateOf(uri.toString().takeIf { kept != null }) }
    // Once it was added the page shows another PDF: Undo back to this one must not make the mark wait again.
    LaunchedEffect(uri) { if (keptFor != uri.toString()) keptFor = null }
    var kind by rememberSaveable { mutableStateOf(kept?.kind ?: MarkKind.STAMP) }
    val picture = kind == MarkKind.PICTURE
    val border = kind == MarkKind.BORDER
    var frame by rememberSaveable(stateSaver = BorderSaver) { mutableStateOf(kept?.border ?: Mark.Border()) }
    var preset by rememberSaveable { mutableIntStateOf(kept?.preset ?: 0) } // index in STAMP_PRESETS, or -1 for the person's own text
    var custom by rememberSaveable { mutableStateOf(kept?.custom.orEmpty()) }
    var withDate by rememberSaveable { mutableStateOf(kept?.withDate ?: false) }
    var colour by rememberSaveable { mutableIntStateOf(kept?.colour ?: STAMP_COLOURS[0].first) }
    var outline by rememberSaveable { mutableStateOf(kept?.outline ?: true) }
    var tilt by rememberSaveable { mutableStateOf(kept?.tilt ?: true) }
    var pictureUri by rememberSaveable { mutableStateOf(kept?.pictureUri) }
    var opacity by rememberSaveable { mutableFloatStateOf(kept?.opacity ?: 1f) }
    // "this": the page shown (Edit PDF); "first": page 1 (the tool on its own).
    var pagesMode by rememberSaveable { mutableStateOf(kept?.pagesMode ?: if (pageIndex != null) "this" else "all") }
    var range by rememberSaveable { mutableStateOf(kept?.range.orEmpty()) }
    var centreX by rememberSaveable { mutableFloatStateOf(kept?.pose?.centreX ?: 0.72f) }
    var centreY by rememberSaveable { mutableFloatStateOf(kept?.pose?.centreY ?: 0.16f) }
    var width by rememberSaveable { mutableFloatStateOf(kept?.pose?.width ?: PdfAddImageTools.DEFAULT_WIDTH) }
    // Degrees clockwise as seen; [rawTurn] is the twist before it clings to a quarter turn, so a snap can be left again.
    var rotation by rememberSaveable { mutableFloatStateOf(kept?.pose?.rotation ?: 0f) }
    var rawTurn by remember { mutableFloatStateOf(kept?.pose?.rotation ?: 0f) }
    val haptic = rememberAppHaptics()
    // H3: Undo and Redo over where the mark is, how big and how turned.
    val history = rememberSnapshotHistory(
        current = { MarkPose(centreX, centreY, width, rotation) },
        restore = { p -> centreX = p.centreX; centreY = p.centreY; width = p.width; rotation = p.rotation; rawTurn = p.rotation }
    )

    val presetText = if (preset in STAMP_PRESETS.indices) stringResource(STAMP_PRESETS[preset]) else null
    val stampText = (presetText ?: custom).trim()
    val today = remember { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()) }
    val dateLine = if (withDate) today else null

    val f = facts
    val pageCount = f?.pageCount
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked ->
        val folder = host?.markFolder()
        if (picked != null && folder == null) pictureUri = picked
        // Copied into the work's own folder, so that it can still be read after the app was closed.
        else if (picked != null && folder != null) scope.launch { pictureUri = withContext(Dispatchers.IO) { MarkSetup.copyInto(folder, picked, context) } }
    }
    val pictureLoad by produceState<Pair<Uri?, Bitmap?>>(null to null, pictureUri) {
        val source = pictureUri ?: run { value = null to null; return@produceState }
        value = source to withContext(Dispatchers.IO) { runCatching { PdfAddImageTools.loadPicture(context, source, 900) }.getOrNull() }
    }
    val previewPicture = pictureLoad.second?.takeIf { pictureLoad.first == pictureUri }
    val pictureFailed = pictureUri != null && pictureLoad.first == pictureUri && pictureLoad.second == null

    // Laid out with Helvetica Bold's widths; until PDFBox's fonts have loaded (see rememberWithStandardFonts) no stamp
    // is drawn.
    val layout = rememberWithStandardFonts<PdfAddImageTools.StampLayout?>(stampText to dateLine, fallback = null) {
        stampText.takeIf { it.isNotEmpty() }?.let { runCatching { PdfAddImageTools.layoutStamp(it, dateLine) }.getOrNull() }
    }
    val aspect = when {
        picture -> previewPicture?.let { it.height.toFloat() / it.width } ?: 0f
        else -> layout?.aspect ?: 0f
    }
    val pageAspect = f?.firstPage?.let { it.height.toFloat() / it.width } ?: f?.let { if (it.pageWidthPt > 0) it.pageHeightPt.toFloat() / it.pageWidthPt else null } ?: 1.414f
    val markAspect = aspect.takeIf { it > 0f } ?: 0.3f
    // Read where it is used (as the preview draws, as a move is applied, when the action runs), not here: a drag changes
    // it on every touch event, and reading it here composed the whole page again for each one.
    val placement = { PdfAddImageTools.clamp(Placement(centreX, centreY, width, rotation), markAspect, pageAspect) }
    // The size slider follows a pinch; a drag leaves the width as it is, so the slider is not composed again for it.
    val markWidth by remember(markAspect, pageAspect) { derivedStateOf { placement().width } }

    val chosenPages: Result<Set<Int>?> = when {
        pageCount == null -> Result.success(null)
        pagesMode == "first" -> Result.success(setOf(0))
        pagesMode == "this" -> Result.success(setOf((pageIndex ?: 0).coerceIn(0, pageCount - 1)))
        pagesMode == "choose" -> PageRanges.parse(range, pageCount).map { ranges -> ranges.flatMap { r -> r.map { it - 1 } }.toSet() }
        else -> Result.success(null)
    }
    val mark: Mark? = when {
        border -> frame
        picture -> pictureUri?.takeIf { previewPicture != null }?.let { Mark.Picture(it) }
        stampText.isEmpty() -> null
        else -> Mark.Stamp(stampText, dateLine, colour, outline, if (tilt) STAMP_TILT else 0f)
    }
    val problem = when {
        f != null && pageCount == null -> stringResource(R.string.edit_err_cannot_read)
        picture && pictureFailed -> stringResource(R.string.add_image_err_picture)
        picture && pictureUri == null -> stringResource(R.string.add_image_need_picture)
        kind == MarkKind.STAMP && stampText.isEmpty() -> stringResource(R.string.add_image_err_no_text)
        chosenPages.isFailure -> chosenPages.exceptionOrNull()?.message
        else -> null
    }
    val ready = mark != null && problem == null && pageCount != null
    val add = {
        if (mark != null) onConfirm(PdfAddImageTools.Options(mark, placement(), chosenPages.getOrNull(), opacity))
    }
    // Set up but not on the page yet; once added the page works on the new copy ([uri]) and starts afresh.
    val changed = rememberChangedFromStart(
        kind, frame, preset, custom, withDate, colour, outline, tilt, pictureUri, opacity, pagesMode, range, centreX, centreY, width, rotation, key = uri
    ) || keptFor == uri.toString()
    if (host != null) {
        val addNow by rememberUpdatedState(add)
        DisposableEffect(changed && ready) {
            host.onUnapplied(if (changed && ready) ({ addNow() }) else null)
            onDispose { host.onUnapplied(null) }
        }
        // Kept with the unfinished work as it is set up, a moment after the last change: a drag changes it at every touch.
        LaunchedEffect(changed, uri) {
            if (!changed) { host.onMarkSetup(null); return@LaunchedEffect }
            snapshotFlow {
                MarkSetup(kind, preset, custom, withDate, colour, outline, tilt, pictureUri, opacity, pagesMode, range, MarkPose(centreX, centreY, width, rotation), frame)
            }.collectLatest { setup -> delay(MARK_KEEP_MS); host.onMarkSetup(setup.encode()) }
        }
        DisposableEffect(Unit) { onDispose { host.onMarkSetup(null) } }
    }

    // What was set up and not added yet is asked about once: by the Edit PDF screen (onUnapplied), or by this page on its own.
    val close = host?.onClose ?: onDismiss
    ToolPage(
        title = stringResource(R.string.tools_card_stamp_watermark),
        onClose = close,
        actionLabel = stringResource(R.string.add_image_action),
        actionIcon = Icons.Default.AddPhotoAlternate,
        unsaved = host == null && changed,
        onAction = add,
        actionEnabled = ready,
        actionSupport = problem,
        // Waiting for its picture, its words or its pages.
        actionSupportIsHint = (f == null || pageCount != null) &&
            if (picture) !pictureFailed && (pictureUri == null || range.isBlank()) else (kind == MarkKind.STAMP && stampText.isEmpty()) || range.isBlank(),
        demoToolId = "add_image",
        about = stringResource(R.string.hint_tool_stamp_watermark),
        topBarActions = { if (host == null) HistoryButtons(history, tagPrefix = "add_image") },
        // Inside the Edit PDF screen: the same bars as every other mode, instead of a title of its own.
        barInstead = host?.let { h ->
            {
                EditHostBar(
                    h,
                    EditorUndo(
                        history.canUndo, history.canRedo, history.undo, history.redo,
                        lead = EditLead(onBack = close, page = pageIndex ?: 0, pageCount = pageCount ?: 0, onPage = h.onPage)
                    )
                )
            }
        }
    ) {
        // Inside Edit PDF the page is a working copy: its name would mean nothing to the person.
        if (host == null) PickedFileRow(uri)
        if (onSwitchMode != null) StampModeSwitch(StampMode.ON_PAGE, onSwitchMode)
        SegmentedChoice(
            options = listOf(
                MarkKind.STAMP to stringResource(R.string.add_image_kind_stamp), MarkKind.PICTURE to stringResource(R.string.add_image_kind_picture),
                MarkKind.BORDER to stringResource(R.string.border_kind)
            ),
            selected = kind,
            onSelect = { kind = it }
        )
        PlacementPreview(
            page = f?.firstPage,
            loading = f == null,
            placement = placement,
            aspect = aspect,
            opacity = opacity,
            pageWidthPt = f?.pageWidthPt ?: 0,
            border = frame.takeIf { border },
            stamp = if (kind != MarkKind.STAMP) null else (mark as? Mark.Stamp)?.let { it to layout },
            picture = if (picture) previewPicture else null,
            onMove = { dx, dy, zoom, twist ->
                val now = placement()
                val step = StampGesture.step(
                    StampGesture.Pose(now.centreX, now.centreY, now.width, now.rotationDegrees), rawTurn,
                    dx, dy, zoom, twist, PdfAddImageTools.MIN_WIDTH, PdfAddImageTools.MAX_WIDTH
                )
                val moved = PdfAddImageTools.clamp(Placement(step.pose.centreX, step.pose.centreY, step.pose.width, step.pose.rotation), markAspect, pageAspect)
                centreX = moved.centreX; centreY = moved.centreY; width = moved.width
                rotation = moved.rotationDegrees
                rawTurn = step.raw
                if (step.ticked) haptic.select()
            },
            // The same changes for TalkBack and other switch users, as custom actions on the preview.
            onNudge = { turn, scale ->
                rawTurn = StampGesture.normalise(rawTurn + turn)
                rotation = StampGesture.snap(rawTurn)
                width = (width * scale).coerceIn(PdfAddImageTools.MIN_WIDTH, PdfAddImageTools.MAX_WIDTH)
            }
        )
        if (!border) ToolHint(stringResource(R.string.add_image_drag_hint))
        if (!border) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.add_image_size), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
            val sizeName = stringResource(R.string.add_image_size)
            Slider(
                value = markWidth,
                onValueChange = { width = it },
                valueRange = PdfAddImageTools.MIN_WIDTH..PdfAddImageTools.MAX_WIDTH,
                modifier = Modifier.weight(1f).semantics { contentDescription = sizeName }
            )
        }

        if (!border) Row(verticalAlignment = Alignment.CenterVertically) {
            val turnName = stringResource(R.string.stamp_rotate)
            Text(turnName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
            Slider(
                value = rotation.coerceIn(-180f, 180f),
                onValueChange = { rawTurn = it; rotation = StampGesture.snap(it) },
                valueRange = -180f..180f,
                modifier = Modifier.weight(1f).semantics { contentDescription = turnName }
            )
        }

        if (border) {
            ToolSection(stringResource(R.string.border_line)) {
                SegmentedChoice(
                    listOf(1f to stringResource(R.string.border_thin), 2.5f to stringResource(R.string.border_medium), 5f to stringResource(R.string.border_thick)),
                    frame.thicknessPt, { frame = frame.copy(thicknessPt = it) }
                )
                ColourDots(BORDER_COLOURS, frame.colour) { frame = frame.copy(colour = it) }
                SwitchRow(stringResource(R.string.border_double), frame.double) { frame = frame.copy(double = it) }
            }
            EnhanceSlider(
                stringResource(R.string.border_distance), stringResource(R.string.border_mm, (frame.insetPt * 25.4f / 72f).roundToInt()),
                frame.insetPt, 0f..PdfAddImageTools.MAX_BORDER_INSET, "border-distance"
            ) { frame = frame.copy(insetPt = it) }
        } else if (picture) {
            ToolSection(stringResource(R.string.add_image_section_picture)) {
                FilledTonalButton(onClick = { picker.launchOrExplain(context, "image/*") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (pictureUri == null) R.string.add_image_choose_picture else R.string.add_image_change_picture))
                }
            }
        } else {
            ToolSection(stringResource(R.string.add_image_section_stamp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    STAMP_PRESETS.forEachIndexed { index, res ->
                        FilterChip(selected = preset == index, onClick = { preset = index }, label = { Text(stringResource(res), maxLines = 1) })
                    }
                    FilterChip(selected = preset == -1, onClick = { preset = -1 }, label = { Text(stringResource(R.string.add_image_stamp_custom), maxLines = 1) })
                }
                if (preset == -1) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { custom = it.replace('\n', ' ').take(40) },
                        label = { Text(stringResource(R.string.add_image_custom_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                SwitchRow(stringResource(R.string.add_image_date), withDate) { withDate = it }
            }
            ToolSection(stringResource(R.string.add_image_section_look)) {
                ColourDots(STAMP_COLOURS, colour) { colour = it }
                SwitchRow(stringResource(R.string.add_image_outline), outline) { outline = it }
                SwitchRow(stringResource(R.string.add_image_tilt), tilt) { tilt = it }
            }
        }

        val opacityName = stringResource(R.string.add_image_opacity, (opacity * 100).roundToInt())
        val opacitySlider = @Composable { place: Modifier ->
            Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f, modifier = place.semantics { contentDescription = opacityName })
        }
        if (isLargeText()) Column {
            Text(opacityName, style = MaterialTheme.typography.bodyMedium)
            opacitySlider(Modifier.fillMaxWidth())
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(opacityName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(132.dp))
            opacitySlider(Modifier.weight(1f))
        }

        ToolSection(stringResource(R.string.add_image_section_pages)) {
            SegmentedChoice(
                options = listOf(
                    "all" to stringResource(R.string.add_image_pages_all),
                    if (pageIndex != null) "this" to stringResource(R.string.ep1_pages_this) else "first" to stringResource(R.string.add_image_pages_first),
                    "choose" to stringResource(R.string.add_image_pages_choose)
                ),
                selected = pagesMode,
                onSelect = { pagesMode = it }
            )
            if (pagesMode == "choose") {
                OutlinedTextField(
                    value = range,
                    onValueChange = { range = it },
                    label = { Text(stringResource(R.string.tools_pdf2img_pages_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Round 48 dp colours side by side (on the next row where they do not fit), the chosen one ticked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColourDots(colours: List<Pair<Int, Int>>, chosen: Int, onPick: (Int) -> Unit) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        colours.forEach { (argb, name) ->
            val selected = chosen == argb
            val label = stringResource(name)
            Box(
                Modifier
                    .requiredSize(48.dp)
                    .selectable(selected = selected, role = Role.RadioButton) { onPick(argb) }
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .semantics { contentDescription = label }
                    .testTag("colour-dot-${Integer.toHexString(argb)}"),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = if (Color(argb).luminance() > 0.5f) Color.Black else Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** The colours of a page border and of the frame round a passport photo; black first, as most forms have it. */
internal val BORDER_COLOURS = listOf(
    0xFF000000.toInt() to R.string.border_black, 0xFF757575.toInt() to R.string.border_grey,
    0xFF1565C0.toInt() to R.string.border_blue, 0xFFC62828.toInt() to R.string.border_red, 0xFFFFFFFF.toInt() to R.string.border_white
)

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * The first page with the mark on it, in a box of fixed height: one finger drags the mark, two pinch it larger or
 * smaller. Moves are reported as shares of the page ([onMove] dx, dy, and the zoom factor). [placement] is read while
 * the page draws, so a drag only draws it again.
 */
@Composable
private fun PlacementPreview(
    page: Bitmap?,
    loading: Boolean,
    placement: () -> Placement,
    aspect: Float,
    opacity: Float,
    /** The page's width in points, for the border's real thickness. */
    pageWidthPt: Int,
    border: Mark.Border?,
    stamp: Pair<Mark.Stamp, PdfAddImageTools.StampLayout?>?,
    picture: Bitmap?,
    onMove: (dx: Float, dy: Float, zoom: Float, twist: Float) -> Unit,
    onNudge: (turnDegrees: Float, scale: Float) -> Unit
) {
    val description = stringResource(R.string.add_image_preview_label)
    val pageImage = remember(page) { page?.asImageBitmap() }
    val pictureImage = remember(picture) { picture?.asImageBitmap() }
    val outlineColour = MaterialTheme.colorScheme.outlineVariant
    val handle = onPaperAccent()
    val move by rememberUpdatedState(onMove)
    val nudge by rememberUpdatedState(onNudge)
    val turnLeft = stringResource(R.string.stamp_rotate_left)
    val turnRight = stringResource(R.string.stamp_rotate_right)
    val bigger = stringResource(R.string.stamp_bigger)
    val smaller = stringResource(R.string.stamp_smaller)
    var pageRect by remember { mutableStateOf(Rect.Zero) }
    val ink = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) } }
    val line = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
    Box(
        Modifier
            .fillMaxWidth()
            .height(320.dp)
            .testTag(ADD_IMAGE_PREVIEW_TAG)
            .clip(RoundedCornerShape(20.dp))
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (pageImage == null) {
            if (loading) FileLoadingAnimation(size = 72.dp)
            return@Box
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = description
                    customActions = listOf(
                        CustomAccessibilityAction(turnLeft) { nudge(-15f, 1f); true },
                        CustomAccessibilityAction(turnRight) { nudge(15f, 1f); true },
                        CustomAccessibilityAction(bigger) { nudge(0f, 1.1f); true },
                        CustomAccessibilityAction(smaller) { nudge(0f, 1f / 1.1f); true }
                    )
                }
                .pointerInput(Unit) {
                    // One finger drags; two pinch (zoom) and twist (rotation) together. The changes are consumed here,
                    // so the page behind does not scroll under the fingers.
                    detectTransformGestures { _, pan, zoom, twist ->
                        val r = pageRect
                        if (r.width > 0f && r.height > 0f) move(pan.x / r.width, pan.y / r.height, zoom, twist)
                    }
                }
        ) {
            val scale = minOf(size.width / pageImage.width, size.height / pageImage.height)
            val w = pageImage.width * scale
            val h = pageImage.height * scale
            val rect = Rect(Offset((size.width - w) / 2f, (size.height - h) / 2f), Size(w, h))
            pageRect = rect
            drawImage(pageImage, dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
            drawRect(outlineColour, rect.topLeft, rect.size, style = Stroke(1f))
            if (border != null && pageWidthPt > 0) {
                val perPt = rect.width / pageWidthPt
                PdfAddImageTools.borderLines(border, rect.width / perPt, rect.height / perPt).forEach { l ->
                    drawRect(
                        Color(border.colour).copy(alpha = opacity), Offset(rect.left + l.inset * perPt, rect.top + l.inset * perPt),
                        Size((rect.width - 2 * l.inset * perPt).coerceAtLeast(0f), (rect.height - 2 * l.inset * perPt).coerceAtLeast(0f)), style = Stroke(l.width * perPt)
                    )
                }
                return@Canvas
            }
            if (aspect <= 0f) return@Canvas
            val spot = placement()
            val boxW = spot.width * rect.width
            val boxH = boxW * aspect
            val centre = Offset(rect.left + spot.centreX * rect.width, rect.top + spot.centreY * rect.height)
            val box = Rect(centre.x - boxW / 2f, centre.y - boxH / 2f, centre.x + boxW / 2f, centre.y + boxH / 2f)
            val alpha = (opacity * 255).roundToInt().coerceIn(0, 255)
            rotate(spot.rotationDegrees, centre) {
            if (pictureImage != null) {
                drawImage(
                    pictureImage,
                    dstOffset = IntOffset(box.left.roundToInt(), box.top.roundToInt()),
                    dstSize = IntSize(boxW.roundToInt().coerceAtLeast(1), boxH.roundToInt().coerceAtLeast(1)),
                    alpha = opacity
                )
            } else if (stamp != null) {
                val (mark, layout) = stamp
                if (layout != null) {
                    val s = boxW / layout.width
                    rotate(mark.tiltDegrees.unaryMinus(), centre) {
                        drawIntoNative { canvas ->
                            val argb = (mark.colour and 0x00FFFFFF) or (alpha shl 24)
                            if (mark.outline) {
                                line.color = argb
                                line.strokeWidth = 8f * s
                                val inset = 6f * s
                                canvas.drawRoundRect(RectF(box.left + inset, box.top + inset, box.right - inset, box.bottom - inset), 16f * s, 16f * s, line)
                            }
                            ink.color = argb
                            ink.textAlign = Paint.Align.CENTER
                            fun text(t: String, size: Float, textWidth: Float, baseline: Float) {
                                ink.textScaleX = 1f
                                ink.textSize = size * s
                                val measured = ink.measureText(t)
                                if (measured > 0f) ink.textScaleX = (textWidth * s / measured).coerceIn(0.6f, 1.6f)
                                canvas.drawText(t, centre.x, box.top + baseline * s, ink)
                            }
                            text(mark.text, layout.textSize, layout.textWidth, layout.textBaseline)
                            mark.dateLine?.takeIf { it.isNotBlank() }?.let { text(it, layout.dateSize, layout.dateWidth, layout.dateBaseline) }
                        }
                    }
                }
            }
            // The handles: a dashed frame showing what can be dragged.
            drawRect(handle.copy(alpha = 0.8f), box.topLeft, box.size, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
            listOf(box.topLeft, Offset(box.right, box.top), Offset(box.left, box.bottom), box.bottomRight).forEach {
                drawCircle(handle, radius = 5.dp.toPx(), center = it)
            }
            }
        }
    }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.drawIntoNative(block: (android.graphics.Canvas) -> Unit) {
    drawContext.canvas.nativeCanvas.let(block)
}
