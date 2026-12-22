package com.example.scanpro.feature.tools.image

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.FilterChip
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
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.ImageLook
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    look: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = ImageProcessor::filterUncropped,
): Bitmap = ImageToolsEngine.applyEnhance(small, config, look)

private const val THUMB_SIDE = 160

/** The share of the screen height the preview takes (H4). */
private const val PREVIEW_HEIGHT_SHARE = 0.4f

/**
 * Enhance photo (P3-1, H4): a strip of look thumbnails rendered from this picture, a preview of about 40 % of the
 * screen with pinch zoom and hold-to-compare, brightness and contrast, shadow removal, Rotate, Mirror and Reset.
 * Save writes a new picture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EnhanceImagePage(
    context: Context,
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (ImageEnhanceConfig) -> Unit,
    lookFn: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = ImageProcessor::filterUncropped,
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
    val config = ImageEnhanceConfig(look, shadows, rotation, flip, brightness, contrast)

    // Worked out off the main thread on the preview-sized copy; the original is shown if the filters cannot run.
    val preview by produceState<Bitmap?>(null, image, config) {
        val source = image?.preview ?: return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching { ImageToolsEngine.applyEnhance(source, config, lookFn) }.getOrDefault(source)
        }
    }
    // The strip: each look on a 160 px copy through the same pipeline, redone when the sliders or the turn change.
    val small = remember(image) {
        image?.preview?.let { p ->
            val scale = THUMB_SIDE.toFloat() / max(p.width, p.height)
            if (scale >= 1f) p else Bitmap.createScaledBitmap(p, (p.width * scale).roundToInt().coerceAtLeast(1), (p.height * scale).roundToInt().coerceAtLeast(1), true)
        }
    }
    val thumbs by produceState<Map<ImageLook, Bitmap>>(emptyMap(), small, shadows, rotation, flip, brightness, contrast) {
        val source = small ?: return@produceState
        value = withContext(Dispatchers.Default) {
            ImageLook.entries.associateWith { option ->
                runCatching { enhanceLookThumbnail(source, config.copy(look = option), lookFn) }.getOrDefault(source)
            }
        }
    }
    val original = image?.preview

    ToolPage(
        title = stringResource(R.string.tools_card_enhance_img),
        demoToolId = "enhance_img",
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_enhance_img_action),
        onAction = {
            saveToolChoice(context, PREF_ENHANCE_IMG_LOOK, look)
            saveToolInt(context, PREF_ENHANCE_IMG_SHADOWS, if (shadows) 1 else 0)
            onConfirm(config)
        },
        actionEnabled = image != null && config.changesAnything,
        actionSupport = when {
            unreadable -> stringResource(R.string.img_tool_unreadable_short)
            !config.changesAnything -> stringResource(R.string.tools_enhance_img_unchanged)
            else -> null
        },
    ) {
        ToolTour("enhance_img", ready = preview != null && !config.changesAnything)
        // A fixed height, about 40 % of the screen: the picture inside fits it, whatever its shape (CLAUDE.md layout rule).
        val previewHeight = (LocalConfiguration.current.screenHeightDp * PREVIEW_HEIGHT_SHARE).dp
        Box(
            Modifier
                .fillMaxWidth()
                .requiredHeight(previewHeight)
                .clip(RoundedCornerShape(20.dp))
                .chequerboard()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .testTag("enhance-preview"),
            contentAlignment = Alignment.Center,
        ) {
            val shown = if (comparing) original ?: preview else preview
            when {
                shown != null -> Image(
                    shown.asImageBitmap(),
                    contentDescription = stringResource(R.string.img_tool_result),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .pointerInput(Unit) {
                            // Two fingers pinch and drag; one finger drags only while zoomed in, so the page still scrolls.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val several = event.changes.count { it.pressed } >= 2
                                    if (several || zoom > 1.01f) {
                                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                                        val limitX = size.width * (zoom - 1f) / 2f
                                        val limitY = size.height * (zoom - 1f) / 2f
                                        val moved = pan + event.calculatePan()
                                        pan = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x * 1f; translationY = pan.y * 1f },
                )
                unreadable -> Text(
                    stringResource(R.string.img_tool_unreadable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
                else -> FileLoadingAnimation(size = 88.dp)
            }
            if (shown != null) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .requiredHeight(48.dp)
                        .coachTarget("enhance-compare")
                        .testTag("enhance-compare"),
                ) {
                    Box(
                        Modifier
                            .requiredHeight(48.dp)
                            .pointerInput(Unit) { detectTapGestures(onPress = { comparing = true; tryAwaitRelease(); comparing = false }) }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.doc_hold_compare), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
        Text(
            stringResource(R.string.tools_enhance_img_zoom_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ToolSection(stringResource(R.string.tools_enhance_img_section_look)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ImageLook.entries.forEach { option ->
                    val selected = look == option
                    val label = stringResource(option.labelRes)
                    Column(
                        Modifier
                            .width(84.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { look = option })
                            .padding(4.dp)
                            .testTag("enhance-look-${option.name}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier
                                .requiredSize(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .chequerboard()
                                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val thumb = thumbs[option]
                            if (thumb != null) Image(thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(2.dp))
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
                        look = ImageLook.AUTO; shadows = false; rotation = 0; flip = false
                        brightness = 0f; contrast = 1f; zoom = 1f; pan = Offset.Zero
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-reset"),
                ) { Text(stringResource(R.string.common_reset)) }
            }
        }
    }
}

@Composable
private fun EnhanceSlider(label: String, shown: String, value: Float, range: ClosedFloatingPointRange<Float>, tag: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.heightIn(min = 48.dp).testTag(tag).semantics { contentDescription = label })
    }
}
