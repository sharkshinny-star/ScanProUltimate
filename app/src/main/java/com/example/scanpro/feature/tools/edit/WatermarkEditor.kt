package com.example.scanpro.feature.tools.edit

import com.example.scanpro.core.designsystem.barTonalElevation
import androidx.compose.foundation.layout.FlowRow
import com.example.scanpro.core.designsystem.centredWidth
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.feature.tools.moreBelowFade
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.StampMode
import com.example.scanpro.feature.tools.STAMP_MODE_SWITCH_TAG
import com.example.scanpro.feature.tools.choicesStack
import com.example.scanpro.feature.tools.pages.actions
import com.example.scanpro.feature.tools.rememberPdfFacts
import androidx.compose.runtime.LaunchedEffect
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import com.example.scanpro.imaging.PdfAddImageTools
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.gestures.detectTransformGestures
import com.example.scanpro.imaging.StampGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.example.scanpro.feature.tools.PREF_WM_TEXT
import com.example.scanpro.feature.tools.PREF_WM_COLOUR
import com.example.scanpro.feature.tools.PREF_WM_OPACITY
import com.example.scanpro.feature.tools.PREF_WM_SIZE
import com.example.scanpro.feature.tools.PREF_WM_ANGLE
import com.example.scanpro.feature.tools.PREF_WM_TILED
import com.example.scanpro.feature.tools.readToolInt
import com.example.scanpro.feature.tools.readToolBool
import com.example.scanpro.feature.tools.readToolFloat
import com.example.scanpro.feature.tools.saveToolInt
import com.example.scanpro.feature.tools.saveToolBool
import com.example.scanpro.feature.tools.saveToolFloat
import com.example.scanpro.data.prefs.ToolUiPrefs
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.heading
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.WatermarkConfig
import com.example.scanpro.imaging.WatermarkGeometry
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.imaging.PageRanges
import com.example.scanpro.imaging.PageTextSize
import com.example.scanpro.imaging.PdfStampTools
import com.example.scanpro.imaging.PdfTextImage
import kotlin.math.abs
import com.example.scanpro.feature.tools.PREF_WM_BEHIND
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.imaging.PageCover
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.example.scanpro.core.designsystem.MainButton

/** The first page as a picture, and its size in points, for the watermark to be drawn on. Null parts mean "could not read it". */
private class PagePreview(val bitmap: Bitmap?, val widthPt: Float, val heightPt: Float)

private val A4_WIDTH = 595f
private val A4_HEIGHT = 842f

private val ANGLES = listOf(45f, 0f, 90f, -45f)
private val SIZE_RANGE = 16f..120f

/** A picture mark's width as a share of the page's width, from the size slider: 16 pt is the smallest, 120 pt about 0.8. */
internal fun pictureShare(sizePt: Float): Float =
    (sizePt / SIZE_RANGE.endInclusive * 0.8f).coerceIn(PdfAddImageTools.MIN_WIDTH, PdfAddImageTools.MAX_WIDTH)

/** The ready-made layouts of "Every page": Diagonal (45 degrees), Centre, Tiled, Top and Bottom. */
internal enum class WatermarkPreset(val label: Int, val angle: Float, val x: Float, val y: Float, val tiled: Boolean) {
    DIAGONAL(R.string.stamp_preset_diagonal, 45f, 0.5f, 0.5f, false),
    CENTRE(R.string.stamp_preset_centre, 0f, 0.5f, 0.5f, false),
    TILED(R.string.stamp_preset_tiled, 45f, 0.5f, 0.5f, true),
    TOP(R.string.stamp_preset_top, 0f, 0.5f, 0.1f, false),
    BOTTOM(R.string.stamp_preset_bottom, 0f, 0.5f, 0.9f, false)
}

private val SWATCHES = listOf(
    R.string.tools_watermark_color_red to 0xD32F2F,
    R.string.tools_watermark_color_grey to 0x757575,
    R.string.tools_watermark_color_blue to 0x1976D2,
    R.string.tools_watermark_color_black to 0x000000
)

/**
 * The watermark screen: the real first page with the watermark drawn on it as you change it, instead of a form that is
 * judged only after the tool has run. Drag the text (or tap) to place it; the rest sits in a panel below the page.
 * The preview is drawn from the same geometry the PDF writer uses, so what is seen here is what is saved.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun WatermarkEditor(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (WatermarkConfig) -> Unit,
    /** Remove mode (F295): take out the watermark the PDF already has. */
    onRemove: () -> Unit = {},
    /** Switches to the "On a page" half of the merged tool; null hides the switch. */
    onSwitchMode: ((StampMode) -> Unit)? = null,
    /** A picture as the mark (a logo, a photo): the same engine as "On a page", with the page range as the pages. */
    onConfirmPicture: (PdfAddImageTools.Options) -> Unit = {}
) {
    val context = LocalContext.current
    var picture by rememberSaveable { mutableStateOf(false) }
    var pictureUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked -> if (picked != null) pictureUri = picked }
    val pictureLoad by produceState<Pair<Uri?, Bitmap?>>(null to null, pictureUri) {
        val source = pictureUri ?: run { value = null to null; return@produceState }
        value = source to withContext(Dispatchers.IO) { runCatching { PdfAddImageTools.loadPicture(context, source, 900) }.getOrNull() }
    }
    val previewPicture = pictureLoad.second?.takeIf { pictureLoad.first == pictureUri }
    var removing by rememberSaveable { mutableStateOf(false) }
    // Looked for once when the PDF opens: whether there is a watermark, on how many pages, its words. Remove mode shows
    // it, and Add mode offers to replace a labelled one instead of stacking a second mark on it.
    var searched by remember(uri) { mutableStateOf(false) }
    var finding by remember(uri) { mutableStateOf<PdfStampTools.WatermarkFinding?>(null) }
    var replaceExisting by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(uri) {
        if (!searched) {
            finding = runCatching { PdfStampTools.inspectWatermark(context, uri) }.getOrNull()
            searched = true
        }
    }
    // The options of the last run come back (Watermark remembers them); closing without touching them just closes.
    val startText = remember { ToolUiPrefs(context).getString(PREF_WM_TEXT, null)?.takeIf { it.isNotBlank() } ?: "CONFIDENTIAL" }
    val startColour = remember { readToolInt(context, PREF_WM_COLOUR, SWATCHES.indices.toList(), 1) }
    val startOpacity = remember { readToolFloat(context, PREF_WM_OPACITY, 30f).coerceIn(10f, 90f) }
    val startSize = remember { readToolFloat(context, PREF_WM_SIZE, 54f).coerceIn(16f, 120f) }
    val startAngle = remember { readToolFloat(context, PREF_WM_ANGLE, 45f).coerceIn(-180f, 180f) }
    val startTiled = remember { readToolBool(context, PREF_WM_TILED, false) }
    val startBehind = remember { readToolBool(context, PREF_WM_BEHIND, false) }
    var text by rememberSaveable { mutableStateOf(startText) }
    var colourIndex by rememberSaveable { mutableIntStateOf(startColour) }
    var opacity by rememberSaveable { mutableFloatStateOf(startOpacity) }
    var sizePt by rememberSaveable { mutableFloatStateOf(startSize) }
    var angle by rememberSaveable { mutableFloatStateOf(startAngle) }
    var tiled by rememberSaveable { mutableStateOf(startTiled) }
    var behind by rememberSaveable { mutableStateOf(startBehind) }
    // The twist before it clings to a straight or quarter turn (clockwise as seen), so a snap can be left again.
    var rawTurn by remember { mutableFloatStateOf(-startAngle) }
    var cx by rememberSaveable { mutableFloatStateOf(0.5f) }
    var cy by rememberSaveable { mutableFloatStateOf(0.5f) }
    var allPages by rememberSaveable { mutableStateOf(true) }
    var range by rememberSaveable { mutableStateOf("") }
    // Back or Close after choosing a text, colour, size or place asks first (E07); untouched choices just close.
    val changed = !removing && (text != startText || colourIndex != startColour || opacity != startOpacity || sizePt != startSize ||
        picture || angle != startAngle || tiled != startTiled || behind != startBehind || cx != 0.5f || cy != 0.5f || !allPages || range.isNotEmpty())

    // The picked file once (pages, size, first page): the preview, the page check and the size all come from it.
    val facts by rememberPdfFacts(uri)
    val pageCount = facts?.pageCount
    // Any script works: text Helvetica cannot write (Hindi, Tamil, emoji) is stamped as a picture (PdfTextImage, F139).
    // A range must also name pages that exist ("7-9" on a 5-page PDF is refused here, not after the run).
    val parsedRanges = if (allPages) null else PageRanges.parse(range, pageCount ?: Int.MAX_VALUE).getOrNull()
    val chosenPages: Int? = when {
        pageCount == null -> null
        allPages -> pageCount
        parsedRanges == null -> null
        else -> parsedRanges.flatMap { it.toList() }.toSet().size
    }
    // Pages a scan (or a painted background) covers: a mark behind them would not be seen. Looked for only when it matters.
    val coveredPages by produceState<Set<Int>>(emptySet(), uri, behind) {
        if (behind) value = try {
            PageCover.coveredPages(context, uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptySet()
        }
    }
    val hiddenOn = if (!behind) 0 else coveredPages.count { page -> allPages || parsedRanges?.any { page in it } == true }
    val rangeOk = allPages || parsedRanges != null
    val valid = (if (picture) previewPicture != null else text.isNotBlank()) && rangeOk

    val page = remember(facts) {
        facts?.let { f ->
            // A protected or unreadable PDF has no preview: a blank sheet still shows where the text will go.
            PagePreview(
                f.firstPage,
                if (f.pageWidthPt > 0) f.pageWidthPt.toFloat() else A4_WIDTH,
                if (f.pageHeightPt > 0) f.pageHeightPt.toFloat() else A4_HEIGHT
            )
        }
    }
    // Measured once per text, not on every frame of a size or opacity drag (F290); widths scale with the size.
    // Until PDFBox's fonts have loaded (see rememberWithStandardFonts) the phone's bold font stands in for the width.
    val measured = rememberWithStandardFonts<Pair<Boolean, Float>?>(text, fallback = null) {
        val latin = PdfTextImage.canEncode(PDType1Font.HELVETICA_BOLD, text)
        val width = if (latin) PDType1Font.HELVETICA_BOLD.getStringWidth(text) / 1000f
            else PdfTextImage.widthPt(text, 100f) / 100f
        latin to width
    }
    val latinText = measured?.first ?: true
    val widthPerPt = measured?.second ?: (PdfTextImage.widthPt(text, 100f) / 100f)
    val summary: String? = facts?.let { f ->
        val total = f.pageCount ?: return@let null
        val on = chosenPages ?: return@let null
        // Text adds a few hundred bytes per page; a picture of the words (other scripts) is stored once and reused.
        val pictureText = !latinText
        val bytes = f.sizeBytes + on * (if (tiled) 2_000L else 250L) + if (pictureText) 25_000L else 0L
        pluralStringResource(R.plurals.edit_wm_pages, total, on, total) + " · " +
            stringResource(R.string.img_tool_about, formatBytes(context, bytes))
    }

    // Helvetica Bold, as the writer uses it, so the preview text is the width the saved text will be.
    // The width the PDF writer will use: Helvetica's for Latin text, the picture's for any other script.
    val helveticaWidth = widthPerPt * sizePt

    val canReplace = !removing && (finding?.labelledPages ?: 0) > 0
    val save: () -> Unit = save@{
        if (picture) {
            val source = pictureUri ?: return@save
            val pages = parsedRanges?.flatMap { r -> r.map { it - 1 } }?.toSet()
            saveToolFloat(context, PREF_WM_OPACITY, opacity)
            saveToolBool(context, PREF_WM_BEHIND, behind)
            onConfirmPicture(
                PdfAddImageTools.Options(
                    PdfAddImageTools.Mark.Picture(source),
                    PdfAddImageTools.Placement(cx, cy, pictureShare(sizePt), -angle),
                    pages,
                    opacity / 100f,
                    behind,
                    watermark = true,
                    replaceExisting = canReplace && replaceExisting
                )
            )
            return@save
        }
        ToolUiPrefs(context).putString(PREF_WM_TEXT, text.trim())
        saveToolInt(context, PREF_WM_COLOUR, colourIndex)
        saveToolFloat(context, PREF_WM_OPACITY, opacity)
        saveToolFloat(context, PREF_WM_SIZE, sizePt)
        saveToolFloat(context, PREF_WM_ANGLE, angle)
        saveToolBool(context, PREF_WM_TILED, tiled)
        saveToolBool(context, PREF_WM_BEHIND, behind)
        onConfirm(
            WatermarkConfig(
                text = text.trim(),
                colorRgb = SWATCHES[colourIndex].second,
                opacityPercent = opacity.toInt(),
                fontSizePt = sizePt,
                pageRange = if (allPages) "" else range.trim(),
                angleDegrees = angle,
                centerX = cx,
                centerY = cy,
                tiled = tiled,
                replaceExisting = canReplace && replaceExisting,
                behind = behind
            )
        )
    }
    val guard = rememberLeaveGuard({ changed }, onDismiss, onSave = save.takeIf { valid && !removing })
    val requestClose = guard::close

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // Composed inside the editor's window, so it opens on top of it.
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    // No line about what the tool does here: the page below needs the room, and the play button shows it (F900).
                    Column {
                        TopAppBar(
                            title = { Text(stringResource(R.string.tools_tile_stamp_watermark), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
                            navigationIcon = { IconButton(onClick = requestClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } },
                            actions = { ToolDemoHelpButton("watermark") }
                        )
                    }
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                      Column(Modifier.fillMaxWidth().bottomBarPadding()) {
                        val showRangeError = !removing && !rangeOk && range.isNotBlank()
                        val support = if (removing) null else if (showRangeError) stringResource(R.string.tools_watermark_pages_invalid) else summary
                        if (support != null) {
                            Text(
                                support,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (showRangeError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp)
                            )
                        }
                        if (canReplace) {
                            // A bounded 48 dp row in the bottom bar: the whole row toggles, the switch only shows it.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .toggleable(value = replaceExisting, role = Role.Switch, onValueChange = { replaceExisting = it })
                                    .padding(horizontal = 16.dp)
                                    .testTag("wm_replace_row")
                            ) {
                                Text(
                                    stringResource(R.string.wm_replace_existing),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                                )
                                Switch(checked = replaceExisting, onCheckedChange = null)
                            }
                        }
                        if (removing) MainButton(
                            onClick = onRemove,
                            enabled = finding != null,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth()
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.wm_remove_action))
                        } else MainButton(
                            onClick = save,
                            enabled = valid,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth()
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.tools_watermark_action))
                        }
                      }
                    }
                }
            ) { padding ->
                BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    // A phone on its side, or large text on a small one, has no room for the page above its options:
                    // the two then scroll as one page instead of leaving the options a strip a finger high.
                    val modes = listOfNotNull(
                        (WM_ON_PAGE to stringResource(R.string.stamp_mode_on_page)).takeIf { onSwitchMode != null },
                        WM_ADD to stringResource(if (onSwitchMode != null) R.string.stamp_mode_every_page else R.string.wm_mode_add),
                        WM_REMOVE to stringResource(R.string.wm_mode_remove)
                    )
                    // Long labels (Tamil) put the three under each other, which leaves no room either.
                    val tight = maxHeight < 400.dp * LocalDensity.current.fontScale.coerceAtLeast(1f) || choicesStack(modes.map { it.second }, maxWidth - 32.dp)
                    val whole = rememberScrollState()
                    Column(Modifier.fillMaxSize().then(if (tight) Modifier.moreBelowFade(whole, MaterialTheme.colorScheme.background).verticalScroll(whole) else Modifier)) {
                        // One row: a stamp on a page, a watermark on every page, or take out the one the PDF has (F295). Two rows
                        // of two left the page itself a finger high (F900).
                        SegmentedChoice(
                            options = modes,
                            selected = if (removing) WM_REMOVE else WM_ADD,
                            onSelect = { if (it == WM_ON_PAGE) onSwitchMode?.invoke(StampMode.ON_PAGE) else removing = it == WM_REMOVE },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).coachTarget("watermark-remove").testTag(STAMP_MODE_SWITCH_TAG)
                        )
                        ToolTour("stamp_watermark", ready = page != null && !removing)
                        // The page, as large as the space above the controls allows.
                        Box((if (tight) Modifier.height(280.dp) else Modifier.weight(1f)).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).testTag("wm_page_area"), contentAlignment = Alignment.Center) {
                            val loaded = page
                            if (loaded == null) {
                                PageOutlineArea()
                            } else {
                                WatermarkPreviewPage(
                                    page = loaded,
                                    // Remove mode shows the page as it is, without a new stamp on it.
                                    text = if (removing || picture) "" else text,
                                    picture = if (removing || !picture) null else previewPicture,
                                    sizePt = sizePt,
                                    angle = angle,
                                    opacity = opacity,
                                    colour = SWATCHES[colourIndex].second,
                                    tiled = tiled,
                                    behind = behind && !removing,
                                    covered = 1 in coveredPages,
                                    centerX = { cx },
                                    centerY = { cy },
                                    textWidthPt = helveticaWidth,
                                    onPlace = { x, y -> cx = x.coerceIn(0f, 1f); cy = y.coerceIn(0f, 1f) },
                                    onTransform = { dx, dy, zoom, twist ->
                                        // The same finger gestures as the stamp: drag, pinch for the size, twist for the angle.
                                        val step = StampGesture.step(
                                            StampGesture.Pose(cx, cy, sizePt, -angle), rawTurn, dx, dy, zoom, twist, SIZE_RANGE.start, SIZE_RANGE.endInclusive
                                        )
                                        cx = step.pose.centreX; cy = step.pose.centreY; sizePt = step.pose.width
                                        angle = -step.pose.rotation; rawTurn = step.raw
                                    }
                                )
                            }
                        }
                        if (removing) {
                            Surface(
                                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val found = finding
                                    Text(
                                        when {
                                            !searched -> stringResource(R.string.wm_remove_searching)
                                            found == null -> stringResource(R.string.wm_remove_none)
                                            found.sample.isNullOrBlank() -> pluralStringResource(R.plurals.wm_remove_found_unnamed, found.pages, found.pages)
                                            else -> pluralStringResource(R.plurals.wm_remove_found, found.pages, found.pages, found.sample)
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (found != null) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(stringResource(R.string.wm_remove_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            return@Column
                        }
                        Text(
                            stringResource(R.string.tools_watermark_drag_hint),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp)
                        )
                        // A share of what is left between the bars, not of the screen: the page keeps the larger part.
                        val maxPanel = this@BoxWithConstraints.maxHeight * 0.38f
                        Surface(
                            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().then(if (tight) Modifier else Modifier.heightIn(max = maxPanel))
                        ) {
                            val scroll = rememberScrollState()
                            Column(
                                (if (tight) Modifier else Modifier.moreBelowFade(scroll, MaterialTheme.colorScheme.surfaceContainerLow).verticalScroll(scroll)).padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SegmentedChoice(
                                    options = listOf(false to stringResource(R.string.stamp_kind_text), true to stringResource(R.string.add_image_kind_picture)),
                                    selected = picture,
                                    onSelect = { picture = it; if (it) tiled = false }
                                )
                                if (picture) OutlinedButton(onClick = { picker.launchOrExplain(context, "image/*") }, modifier = Modifier.fillMaxWidth().testTag("wm_choose_picture")) {
                                    Text(stringResource(if (pictureUri == null) R.string.add_image_choose_picture else R.string.add_image_change_picture))
                                }
                                if (!picture) OutlinedTextField(
                                    value = text,
                                    onValueChange = { text = it },
                                    label = { Text(stringResource(R.string.tools_watermark_text_label)) },
                                    placeholder = { Text(stringResource(R.string.tools_watermark_text_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (!picture) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        R.string.tools_watermark_quick_confidential,
                                        R.string.tools_watermark_quick_draft,
                                        R.string.tools_watermark_quick_copy,
                                        R.string.tools_watermark_quick_approved
                                    ).forEach { quick ->
                                        val word = stringResource(quick)
                                        FilterChip(selected = text == word, onClick = { text = word }, label = { Text(word) })
                                    }
                                }

                                // Layout presets: set the angle, the place and tiling in one tap; the finger gestures then fine-tune.
                                Row(Modifier.coachTarget("watermark-presets").horizontalScroll(rememberScrollState()).testTag("wm_presets"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    WatermarkPreset.entries.filter { !(picture && it.tiled) }.forEach { p ->
                                        val on = tiled == p.tiled && angle == p.angle && cx == p.x && cy == p.y
                                        FilterChip(
                                            selected = on,
                                            onClick = { angle = p.angle; rawTurn = -p.angle; cx = p.x; cy = p.y; tiled = p.tiled },
                                            label = { Text(stringResource(p.label), maxLines = 1) }
                                        )
                                    }
                                }
                                if (!picture) LabelledRow(stringResource(R.string.tools_watermark_color_label)) {
                                    // A radio group: 48 dp touch targets round the 36 dp circles, and TalkBack reads which colour is chosen.
                                    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        SWATCHES.forEachIndexed { index, (label, rgb) ->
                                            val name = stringResource(label)
                                            Box(
                                                Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF000000 or rgb.toLong()))
                                                    .then(if (index == colourIndex) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                                    .selectable(selected = index == colourIndex, role = Role.RadioButton) { colourIndex = index }
                                                    .semantics { contentDescription = name }
                                            )
                                        }
                                    }
                                }

                                // One formatted string per language, so the colon, the order and the unit are translated too.
                                val sizeText = stringResource(R.string.tools_watermark_size_value, sizePt.toInt())
                                Text(sizeText, style = MaterialTheme.typography.bodyMedium)
                                Slider(value = sizePt, onValueChange = { sizePt = it }, valueRange = SIZE_RANGE, modifier = Modifier.fillMaxWidth().semantics { contentDescription = sizeText })
                                Text(stringResource(R.string.tools_watermark_opacity_label, opacity.toInt()), style = MaterialTheme.typography.bodyMedium)
                                val opacityName = stringResource(R.string.tools_watermark_opacity_label, opacity.toInt())
                                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 10f..90f, modifier = Modifier.fillMaxWidth().semantics { contentDescription = opacityName })

                                LabelledRow(stringResource(R.string.tools_watermark_angle)) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ANGLES.forEach { a ->
                                            FilterChip(selected = angle == a, onClick = { angle = a; rawTurn = -a }, label = { Text("${a.toInt()}°") })
                                        }
                                    }
                                }

                                LabelledRow(stringResource(R.string.tools_watermark_position)) {
                                    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PositionGrid(cx, cy, enabled = !tiled) { x, y -> cx = x; cy = y }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Switch(checked = tiled, onCheckedChange = { tiled = it })
                                            Spacer(Modifier.width(10.dp))
                                            Text(stringResource(R.string.tools_watermark_tile), style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }

                                LabelledRow(stringResource(R.string.wm_layer)) {
                                    SegmentedChoice(
                                        options = listOf(false to stringResource(R.string.wm_layer_front), true to stringResource(R.string.wm_layer_behind)),
                                        selected = behind,
                                        onSelect = { behind = it },
                                        modifier = Modifier.testTag("wm_layer")
                                    )
                                    if (hiddenOn > 0) ToolHint(
                                        pluralStringResource(R.plurals.wm_layer_hidden, hiddenOn, hiddenOn),
                                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("wm_layer_hidden")
                                    )
                                }

                                LabelledRow(stringResource(R.string.tools_watermark_pages)) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = allPages, onClick = { allPages = true }, label = { Text(stringResource(R.string.tools_watermark_pages_all)) })
                                        FilterChip(selected = !allPages, onClick = { allPages = false }, label = { Text(stringResource(R.string.tools_watermark_pages_custom)) })
                                    }
                                }
                                if (!allPages) {
                                    val showRangeError = range.isNotBlank() && !rangeOk
                                    OutlinedTextField(
                                        value = range,
                                        onValueChange = { range = it },
                                        placeholder = { Text(stringResource(R.string.tools_watermark_pages_hint)) },
                                        singleLine = true,
                                        isError = showRangeError,
                                        supportingText = if (showRangeError) ({ Text(stringResource(R.string.tools_watermark_pages_invalid)) }) else null,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabelledRow(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** Nine spots on the page: one tap puts the text in a corner, an edge or the middle. */
@Composable
private fun PositionGrid(cx: Float, cy: Float, enabled: Boolean, onPick: (Float, Float) -> Unit) {
    val spots = listOf(0.2f, 0.5f, 0.8f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(0.12f, 0.5f, 0.88f).forEach { y ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                spots.forEach { x ->
                    val here = enabled && abs(cx - x) < 0.06f && abs(cy - y) < 0.06f
                    Box(
                        Modifier
                            .size(width = 44.dp, height = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .then(if (enabled) Modifier.clickable(role = Role.Button) { onPick(x, y) } else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (here) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 1f else 0.4f)))
                    }
                }
            }
        }
    }
}

/**
 * The page picture with the watermark painted over it, or under it when [behind]; drag or tap anywhere on it to place the text. [centerX] and
 * [centerY] are read while the page draws: a drag moves them on every touch event, and passing them in composed the
 * editor again for each one, where now only the page is drawn again. [covered]: nothing under the page's picture shows.
 */
@Composable
private fun WatermarkPreviewPage(
    page: PagePreview,
    text: String,
    sizePt: Float,
    angle: Float,
    opacity: Float,
    colour: Int,
    tiled: Boolean,
    behind: Boolean,
    covered: Boolean,
    picture: Bitmap? = null,
    centerX: () -> Float,
    centerY: () -> Float,
    textWidthPt: Float,
    onPlace: (Float, Float) -> Unit,
    onTransform: (dx: Float, dy: Float, zoom: Float, twist: Float) -> Unit
) {
    val aspect = page.widthPt / page.heightPt
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val fitWidth = if (maxWidth / maxHeight > aspect) maxHeight * aspect else maxWidth
        val pageWidth = fitWidth
        val pageHeight = fitWidth / aspect
        val density = LocalDensity.current
        val widthPx = with(density) { pageWidth.toPx() }
        val scale = widthPx / page.widthPt
        val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) } }
        Surface(
            shadowElevation = 4.dp,
            color = Color.White,
            modifier = Modifier
                .size(pageWidth, pageHeight)
                .pointerInput(Unit) { detectTapGestures { onPlace(it.x / size.width, it.y / size.height) } }
                .pointerInput(Unit) {
                    // One finger drags; two pinch (size) and twist (angle) together.
                    detectTransformGestures { _, pan, zoom, twist -> onTransform(pan.x / size.width, pan.y / size.height, zoom, twist) }
                }
        ) {
            val bitmap = page.bitmap
            if (bitmap != null && !behind) Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                if (picture != null) {
                    // A picture's width follows the size slider and pinch; a picture is placed once, never tiled.
                    val share = pictureShare(sizePt)
                    val wPt = share * page.widthPt
                    val hPt = wPt * picture.height / picture.width
                    val pos = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (opacity / 100f * 255).toInt().coerceIn(0, 255) }
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        native.save()
                        native.translate(centerX() * page.widthPt * scale, centerY() * page.heightPt * scale)
                        native.rotate(-angle)
                        native.drawBitmap(
                            picture, null,
                            android.graphics.RectF(-wPt * scale / 2f, -hPt * scale / 2f, wPt * scale / 2f, hPt * scale / 2f), pos
                        )
                        native.restore()
                    }
                    return@Canvas
                }
                if (text.isBlank()) return@Canvas
                // The size the PDF gets on this page: grown with the page, and a single mark kept on it (B08).
                val grown = PageTextSize.scaled(sizePt, page.widthPt, page.heightPt)
                val perPoint = if (sizePt > 0f) textWidthPt / sizePt else 0f
                val shownPt = if (tiled) grown else PageTextSize.fitted(grown, perPoint, angle, page.widthPt, page.heightPt)
                val shownWidthPt = perPoint * shownPt
                val textSizePx = shownPt * scale
                paint.textSize = textSizePx
                paint.color = android.graphics.Color.rgb(android.graphics.Color.red(colour), android.graphics.Color.green(colour), android.graphics.Color.blue(colour))
                paint.alpha = (opacity / 100f * 255).toInt().coerceIn(0, 255)
                val wantedWidth = shownWidthPt * scale
                val measured = paint.measureText(text).takeIf { it > 0f } ?: wantedWidth
                paint.textScaleX = (wantedWidth / measured).coerceIn(0.6f, 1.6f)
                // The same stamps the PDF writer places: page coordinates run upwards, the screen's run downwards.
                val config = WatermarkConfig(text = text, angleDegrees = angle, centerX = centerX(), centerY = centerY(), tiled = tiled)
                val stamps = WatermarkGeometry.stamps(config, shownWidthPt, shownPt, page.widthPt, page.heightPt, 0)
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    stamps.forEach { stamp ->
                        native.save()
                        native.translate(stamp.x * scale, (page.heightPt - stamp.y) * scale)
                        native.rotate(-Math.toDegrees(stamp.angleRad).toFloat())
                        native.drawText(text, -wantedWidth / 2f, shownPt * 0.36f * scale, paint)
                        native.restore()
                    }
                }
            }
            // The mark is under the page: the white paper of the page's picture lets it through and the ink stays on top.
            if (bitmap != null && behind) {
                val pageImage = remember(bitmap) { bitmap.asImageBitmap() }
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(
                        pageImage,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        blendMode = if (covered) BlendMode.SrcOver else BlendMode.Multiply
                    )
                }
            }
        }
    }
}

/**
 * PDFBox's 14 standard fonts (Helvetica and the rest). The first use of any of them builds all 14 (their metrics files)
 * and PDFBox's font mapper (its bundled Liberation Sans): about 180 ms on a desktop, likely 150 to 400 ms on a phone,
 * once per process. The app loads them on a low-priority thread soon after it starts (ScanProApplication); screens that
 * measure text with them while composing go through [rememberWithStandardFonts], so the main thread never waits for them.
 */
internal object PdfStandardFonts {
    /** True once the fonts are loaded; measuring text with them is then a lookup. */
    @Volatile
    var ready = false
        private set

    /** Loads the fonts on this thread unless they are loaded already; never call it on the main thread. */
    fun load() {
        if (ready) return
        // Any one of them runs PDType1Font's static initialiser, which builds all 14. A failure is left for the tool that
        // uses them to report: loading them early must never stop the app.
        runCatching { PDType1Font.HELVETICA.name }.onSuccess { ready = true }
    }
}

/**
 * [compute] for [key], a value measured with PDFBox's standard fonts, worked out again when [key] changes. Once the
 * fonts are loaded it runs while composing, as with remember. Before that it runs on a background thread, which loads
 * them, and [fallback] stands in until it is done: loading them while composing held the first frame of Watermark and
 * Add image, and the first keystroke in Header and footer, for a few hundred milliseconds.
 */
@Composable
internal fun <T> rememberWithStandardFonts(key: Any?, fallback: T, compute: () -> T): T {
    if (PdfStandardFonts.ready) return remember(key) { compute() }
    val loaded by produceState<Pair<Any?, T>?>(null, key) {
        value = key to withContext(BackgroundWork.previews) {
            PdfStandardFonts.load()
            compute()
        }
    }
    val done = loaded
    return if (done != null && done.first == key) done.second else fallback
}

/** The choices of the row at the top. */
private const val WM_ON_PAGE = "page"
private const val WM_ADD = "add"
private const val WM_REMOVE = "remove"
