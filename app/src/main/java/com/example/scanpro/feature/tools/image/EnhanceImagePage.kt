package com.example.scanpro.feature.tools.image

import com.example.scanpro.core.ui.rememberLivePicture
import com.example.scanpro.core.concurrent.BackgroundWork
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import com.example.scanpro.core.ui.rememberChangedFromStart
import com.example.scanpro.core.designsystem.isLargeText
import com.example.scanpro.feature.tools.fitsWithin
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.material.icons.filled.Compare
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Flip
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.feature.tools.PREF_ENHANCE_IMG_LOOK
import com.example.scanpro.feature.tools.PREF_ENHANCE_IMG_SHADOWS
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.readToolInt
import com.example.scanpro.feature.tools.saveToolChoice
import com.example.scanpro.feature.tools.saveToolInt
import com.example.scanpro.imaging.Enlarger
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.ImageLook
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.scanpro.feature.tools.PickedFileRow

/** The label of each look: the scanner's own filter names, so a look reads the same here as after a scan. */
private val ImageLook.labelRes: Int
    get() = when (this) {
        ImageLook.ORIGINAL -> R.string.data_filter_original
        ImageLook.AUTO -> R.string.data_filter_auto
        ImageLook.COLOUR -> R.string.data_filter_color
        ImageLook.BW -> R.string.data_filter_bw
    }

/**
 * One look's thumbnail: the same pipeline as the saved picture ([ImageToolsEngine.applyEnhance]) on a small copy, with
 * the page's current shadow, brightness, contrast, turn and mirror, so a thumbnail shows what Save would write.
 */
internal fun enhanceLookThumbnail(
    small: Bitmap,
    config: ImageEnhanceConfig,
    look: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = ImageProcessor::filterPhoto,
): Bitmap = ImageToolsEngine.applyEnhance(small, config, look)

/** The size the saved picture has before it is made bigger: a look keeps to the scanner's limit, a turn swaps the sides. */
internal fun enhancedSize(width: Int, height: Int, config: ImageEnhanceConfig): Pair<Int, Int> {
    val side = max(width, height)
    val limit = if (config.changesLook) ImageProcessor.renderLimit(side) else side
    val scale = if (side > limit) limit.toFloat() / side else 1f
    val w = (width * scale).roundToInt().coerceAtLeast(1); val h = (height * scale).roundToInt().coerceAtLeast(1)
    return if (config.rotation % 180 == 0) w to h else h to w
}

private const val THUMB_SIDE = 160

/** The share of the screen height the preview takes. */
private const val PREVIEW_HEIGHT_SHARE = 0.36f

/** Below this height, or with larger text than this, the preview scrolls with the options: pinned, it would leave them no room. */
private const val PINNED_MIN_HEIGHT_DP = 560
private const val PINNED_MAX_FONT_SCALE = 1.3f

/** Set once the person has pinched the preview: the hint has done its work. */
private const val PREF_ENHANCE_ZOOM_USED = "enhance_img_zoom_used"

/**
 * Enhance photo (P3-1, H4): a preview that stays in place while the options scroll, with pinch zoom, Hold to compare
 * below it (never over the picture) and a word while a change is worked out; a strip of look thumbnails rendered from
 * this picture, brightness and contrast, shadow removal, Rotate, Mirror and Reset. Save writes a new picture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EnhanceImagePage(
    context: Context,
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (ImageEnhanceConfig) -> Unit,
    lookFn: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = ImageProcessor::filterPhoto,
) {
    val load by rememberImageLoad(context, uri)
    val image = (load as? ImageLoad.Ready)?.image
    val unreadable = load is ImageLoad.Failed
    var look by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_ENHANCE_IMG_LOOK, ImageLook.AUTO)) }
    var shadows by rememberSaveable { mutableStateOf(readToolInt(context, PREF_ENHANCE_IMG_SHADOWS, listOf(0, 1), 0) == 1) }
    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var flip by rememberSaveable { mutableStateOf(false) }
    var brightness by rememberSaveable { mutableFloatStateOf(0f) }
    var contrast by rememberSaveable { mutableFloatStateOf(1f) }
    var comparing by remember { mutableStateOf(false) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var bigger by rememberSaveable { mutableIntStateOf(1) }
    val config = ImageEnhanceConfig(look, shadows, rotation, flip, brightness, contrast)

    // Worked out off the main thread on the preview-sized copy; the original is shown if the filters cannot run. The
    // choice it was made for is kept with it, so the page can say when the picture does not show the choice yet.
    val made by rememberLivePicture(image, config) { wanted ->
        image?.preview?.let { source ->
            wanted to withContext(BackgroundWork.livePreview) {
                runCatching { ImageToolsEngine.applyEnhance(source, wanted, lookFn) }.getOrDefault(source)
            }
        }
    }
    val preview = made?.second
    var working by remember { mutableStateOf(false) }
    LaunchedEffect(made?.first == config, image) {
        // Said only when it takes a moment: a word that flashes is worse than none.
        if (image == null || made?.first == config) working = false else { delay(250); working = true }
    }
    var zoomUsed by remember { mutableStateOf(readToolInt(context, PREF_ENHANCE_ZOOM_USED, listOf(0, 1), 0) == 1) }
    val thumbs by rememberLookThumbs(image, config, lookFn)
    val original = image?.preview
    // Not part of what the preview shows: the bigger size only matters in the saved file.
    val chosen = config.copy(enlarge = bigger)
    val screen = LocalConfiguration.current
    val pinned = screen.screenHeightDp >= PINNED_MIN_HEIGHT_DP && screen.fontScale <= PINNED_MAX_FONT_SCALE

    val previewBlock: @Composable () -> Unit = {
        EnhancePreview(
            shown = if (comparing) original ?: preview else preview,
            shape = preview ?: original,
            seeThrough = image?.transparent == true,
            unreadable = unreadable,
            zoom = zoom,
            pan = pan,
            onZoom = { nextZoom, nextPan ->
                zoom = nextZoom
                pan = nextPan
                if (!zoomUsed) { zoomUsed = true; saveToolInt(context, PREF_ENHANCE_ZOOM_USED, 1) }
            },
            note = when {
                comparing -> stringResource(R.string.data_filter_original)
                working -> stringResource(R.string.tools_enhance_img_working)
                !zoomUsed -> stringResource(R.string.tools_enhance_img_zoom_hint)
                else -> null
            },
            comparing = comparing,
            onCompare = { comparing = it },
        )
    }

    val changed = rememberChangedFromStart(look, shadows, rotation, flip, brightness, contrast)
    ToolPage(
        title = stringResource(R.string.tools_card_enhance_img),
        demoToolId = "enhance_img",
        onClose = onDismiss,
        unsaved = changed,
        actionLabel = stringResource(R.string.tools_enhance_img_action),
        onAction = {
            saveToolChoice(context, PREF_ENHANCE_IMG_LOOK, look)
            saveToolInt(context, PREF_ENHANCE_IMG_SHADOWS, if (shadows) 1 else 0)
            onConfirm(chosen)
        },
        actionEnabled = image != null && chosen.changesAnything,
        actionSupportIsHint = !unreadable,
        actionSupport = when {
            unreadable -> stringResource(R.string.img_tool_unreadable_short)
            !chosen.changesAnything -> stringResource(R.string.tools_enhance_img_unchanged)
            else -> null
        },
        header = if (pinned) { { Box(Modifier.padding(horizontal = 16.dp)) { previewBlock() } } } else null,
    ) {
        PickedFileRow(uri)
        // The page opens with last time's look already on, so "nothing touched yet" is what it opened with.
        val opened = remember { chosen }
        ToolTour("enhance_img", ready = preview != null && chosen == opened)
        if (!pinned) previewBlock()
        ToolSection(stringResource(R.string.tools_enhance_img_section_look)) {
            LookStrip(look, thumbs, image?.transparent == true) { look = it }
            EnhanceSlider(stringResource(R.string.doc_brightness), "${(brightness * 100).roundToInt()}", brightness, -1f..1f, "enhance-brightness") { brightness = it }
            EnhanceSlider(stringResource(R.string.doc_contrast), stringResource(R.string.doc_percent_value, (contrast * 100).roundToInt()), contrast, 0.6f..1.6f, "enhance-contrast") { contrast = it }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(value = shadows, role = Role.Switch, onValueChange = { shadows = it })
                    .testTag("enhance-shadows"),
            ) {
                Text(
                    stringResource(R.string.tools_enhance_img_shadows),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                Switch(checked = shadows, onCheckedChange = null)
            }
        }

        if (image != null) {
            ToolSection(stringResource(R.string.tools_enhance_img_section_size)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (scale in listOf(1, 2, 4)) {
                        // A look works at the scanner's own size, so that is the size that is made bigger.
                        val (w, h) = enhancedSize(image.width, image.height, config)
                        FilterChip(
                            selected = bigger == scale,
                            onClick = { bigger = scale },
                            enabled = scale == 1 || Enlarger.fits(w, h, scale),
                            label = {
                                Text(
                                    if (scale == 1) stringResource(R.string.tools_enhance_img_same_size)
                                    else stringResource(R.string.tools_enhance_img_bigger, scale, w * scale, h * scale)
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-size-$scale"),
                        )
                    }
                }
                Text(
                    stringResource(R.string.tools_enhance_img_size_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        ToolSection(stringResource(R.string.tools_enhance_img_section_turn)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { rotation = (rotation + 90) % 360 },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-rotate"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.img_crop_rotate), modifier = Modifier.padding(start = 8.dp))
                }
                FilterChip(
                    selected = flip,
                    onClick = { flip = !flip },
                    leadingIcon = { Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.img_crop_flip)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-mirror"),
                )
                TextButton(
                    onClick = {
                        look = ImageLook.AUTO; shadows = false; rotation = 0; flip = false; bigger = 1
                        brightness = 0f; contrast = 1f; zoom = 1f; pan = Offset.Zero
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-reset"),
                ) { Text(stringResource(R.string.common_reset)) }
            }
        }
    }
}

/** Each look on a 160 px copy through the same pipeline as the saved picture, redone when the sliders or the turn change. */
@Composable
internal fun rememberLookThumbs(image: LoadedImage?, config: ImageEnhanceConfig, lookFn: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap): State<Map<ImageLook, Bitmap>> {
    val small = remember(image) {
        image?.preview?.let { p ->
            val scale = THUMB_SIDE.toFloat() / max(p.width, p.height)
            if (scale >= 1f) p else Bitmap.createScaledBitmap(p, (p.width * scale).roundToInt().coerceAtLeast(1), (p.height * scale).roundToInt().coerceAtLeast(1), true)
        }
    }
    return produceState(emptyMap(), small, config.copy(look = ImageLook.ORIGINAL)) {
        val source = small ?: return@produceState
        // Seven small pictures: once the slider rests, so they never compete with the large one that follows it.
        if (value.isNotEmpty()) delay(200)
        value = withContext(Dispatchers.Default) {
            ImageLook.entries.associateWith { option ->
                runCatching { enhanceLookThumbnail(source, config.copy(look = option), lookFn) }.getOrDefault(source)
            }
        }
    }
}

/** The looks as small pictures of this photo, in a row that scrolls sideways. */
@Composable
internal fun LookStrip(chosen: ImageLook, thumbs: Map<ImageLook, Bitmap>, transparent: Boolean, onPick: (ImageLook) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // As wide as the longest word under a picture needs, so no name is broken in the middle.
        val measurer = rememberTextMeasurer()
        val names = ImageLook.entries.associateWith { stringResource(it.labelRes) }
        val words = names.values.flatMap { it.split(' ') }
        val tile = with(LocalDensity.current) { words.maxOf { measurer.measure(it, MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false).size.width }.toDp() + 10.dp }.coerceAtLeast(96.dp)
        ImageLook.entries.forEach { option ->
            val selected = chosen == option
            val label = names.getValue(option)
            Column(
                Modifier
                    .width(tile)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onPick(option) })
                    .padding(4.dp)
                    .testTag("enhance-look-${option.name}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier
                        .requiredSize(76.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(if (transparent) Modifier.chequerboard() else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
                        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val thumb = thumbs[option]
                    if (thumb != null) Image(thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().padding(if (selected) 3.dp else 1.dp).clip(RoundedCornerShape(8.dp)))
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

/** The picture on a plain ground (a chequerboard only behind see-through ones), with a note and Hold to compare under it. */
@Composable
private fun EnhancePreview(
    shown: Bitmap?,
    /** The picture whose shape the frame takes: the result's also while the original is compared, so nothing jumps. */
    shape: Bitmap?,
    seeThrough: Boolean,
    unreadable: Boolean,
    zoom: Float,
    pan: Offset,
    onZoom: (Float, Offset) -> Unit,
    note: String?,
    comparing: Boolean,
    onCompare: (Boolean) -> Unit,
) {
    val nowZoom by rememberUpdatedState(zoom)
    val nowPan by rememberUpdatedState(pan)
    val report by rememberUpdatedState(onZoom)
    // Never higher than this; in the picture's own shape below it.
    val previewHeight = (LocalConfiguration.current.screenHeightDp * PREVIEW_HEIGHT_SHARE).dp
    Column(Modifier.fillMaxWidth()) {
        PictureFrame(shape, previewHeight, seeThrough, Modifier.testTag("enhance-preview")) {
            when {
                shown != null -> Image(
                    shown.asImageBitmap(),
                    contentDescription = stringResource(R.string.img_tool_result),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            // Two fingers pinch and drag; one finger drags only while zoomed in, so the page still scrolls.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val several = event.changes.count { it.pressed } >= 2
                                    if (several || nowZoom > 1.01f) {
                                        val next = (nowZoom * event.calculateZoom()).coerceIn(1f, 5f)
                                        val limitX = size.width * (next - 1f) / 2f
                                        val limitY = size.height * (next - 1f) / 2f
                                        val moved = nowPan + event.calculatePan()
                                        report(next, Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY)))
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y },
                )
                unreadable -> Text(
                    stringResource(R.string.img_tool_unreadable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
                else -> FileLoadingAnimation(size = 88.dp)
            }
        }
        if (shown != null) {
            val originalLabel = stringResource(R.string.img_tool_original)
            val onText = stringResource(R.string.scan_review_state_on)
            val compare = @Composable {
                Row(
                    Modifier
                        .coachTarget("enhance-compare")
                        .heightIn(min = 48.dp)
                        .widthIn(max = if (isLargeText()) 320.dp else 220.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .pointerInput(Unit) { detectTapGestures(onPress = { onCompare(true); tryAwaitRelease(); onCompare(false) }) }
                        // A screen reader cannot hold: its double tap switches the original on and off (F942).
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            if (comparing) stateDescription = onText
                            onClick(label = originalLabel) { onCompare(!comparing); true }
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("enhance-compare"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Compare, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(R.string.doc_hold_compare),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                    )
                }
            }
            val hint = stringResource(R.string.tools_enhance_img_zoom_hint)
            val measurer = rememberTextMeasurer()
            val small = MaterialTheme.typography.bodySmall
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Side by side when the longest note fits in half the row; under each other when it does not. Its room is
                // kept when there is no note, so the page does not jump while the picture is pinched.
                val beside = measurer.fitsWithin(hint, small, constraints.maxWidth / 2 - with(LocalDensity.current) { 8.dp.roundToPx() }, maxLines = 2)
                val line = @Composable { place: Modifier ->
                    Text(
                        note.orEmpty(), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = if (beside) 1 else 2, maxLines = if (beside) 2 else 4,
                        modifier = place.testTag("enhance-note").semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (beside) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    line(Modifier.weight(1f).padding(end = 8.dp))
                    compare()
                } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                    line(Modifier.fillMaxWidth())
                    compare()
                }
            }
        }
    }
}

@Composable
internal fun EnhanceSlider(label: String, shown: String, value: Float, range: ClosedFloatingPointRange<Float>, tag: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.heightIn(min = 48.dp).testTag(tag).semantics { contentDescription = label })
    }
}
