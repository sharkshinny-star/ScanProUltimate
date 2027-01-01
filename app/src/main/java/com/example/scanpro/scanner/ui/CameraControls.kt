package com.example.scanpro.scanner.ui

import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.IconButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import com.example.scanpro.core.designsystem.FitText
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.foundation.layout.sizeIn
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.indication
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.model.ScanMode
import kotlin.math.roundToInt
import androidx.camera.core.ImageCapture
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.material3.ripple
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.font.FontFamily
import java.util.Locale
import kotlin.math.abs

/**
 * One small pill instead of a column of three buttons: the column sat over the middle of the page being
 * framed. It shows the current zoom and a tap moves to the next stop (1x, 2x, 5x); pinching still works.
 * Its own composable on purpose: a pinch changes the zoom every frame, and reading it at the call site
 * recomposed the whole camera screen for each step; here only this pill recomposes.
 */
@Composable
internal fun ZoomPill(zoomRatio: () -> Float, maxZoomRatio: Float, onZoomChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val ratio = zoomRatio()
    val stops = listOf(1f, 2f, 5f).filter { it <= maxZoomRatio + 0.01f || it == 1f }
    val label = stops.firstOrNull { abs(ratio - it) < 0.01f }?.let { "${it.toInt()}x" }
        ?: String.format(Locale.ROOT, "%.1fx", ratio)
    val description = stringResource(R.string.scan_zoom_level, label)
    Surface(
        onClick = { onZoomChange(stops.firstOrNull { it > ratio + 0.01f } ?: stops.first()) },
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.45f),
        contentColor = Color.White,
        modifier = modifier.size(48.dp).semantics { contentDescription = description }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
        }
    }
}

/**
 * The zoom row of the Zoom & exposure panel. Its own composable for the reason [ZoomPill] is: a pinch or a slider
 * move changes the zoom every frame, and reading it in the camera screen recomposed the whole screen for each step.
 */
@Composable
internal fun ZoomSliderRow(zoomRatio: () -> Float, maxZoomRatio: Float, onZoomChange: (Float) -> Unit) {
    val ratio = zoomRatio()
    val zoomLabel = "${(ratio * 10).roundToInt() / 10f}x"
    val zoomDescription = stringResource(R.string.scan_zoom_level, zoomLabel)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(zoomLabel, color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(36.dp))
        Slider(
            value = ratio.coerceIn(1f, maxZoomRatio),
            onValueChange = onZoomChange,
            valueRange = 1f..maxZoomRatio,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp).semantics { contentDescription = zoomDescription }
        )
    }
}

/**
 * The exposure row of the Zoom & exposure panel. Its own composable for the reason [ZoomSliderRow] is: every slider step
 * and every dark-room step changes the index, and reading it in the camera screen recomposed the whole screen.
 */
@Composable
internal fun ExposureSliderRow(index: () -> Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    val current = index()
    val description = stringResource(R.string.scan_exposure)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.scan_ev), color = Color.White, style = MaterialTheme.typography.labelSmall)
        Slider(
            value = current.toFloat(),
            // Slider ticks are not exact in float (2.9999998), so round rather than truncate.
            onValueChange = { onChange(it.roundToInt().coerceIn(min, max)) },
            valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min - 1).coerceAtLeast(0),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp).semantics { contentDescription = description }
        )
        Text(if (current > 0) "+$current" else current.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

/** The square pills either side of the shutter (gallery; Auto or the page count). */
@Composable
internal fun BottomPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Color.White.copy(alpha = 0.1f),
    contentColor: Color = Color.White,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = color,
        contentColor = contentColor,
        border = BorderStroke(1.5.dp, Color.White.copy(alpha = if (color == Color.White.copy(alpha = 0.1f)) 0.5f else 0f)),
        modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).alpha(if (enabled) 1f else 0.5f)
    ) {
        Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { content() }
    }
}

/** One of the mode pills above the shutter. */
/** One line on what a scan mode does, shown when it is chosen. */
@StringRes
internal fun modeHint(mode: ScanMode, idKind: IdCardKind = IdCardKind.BOTH_SIDES): Int = when (mode) {
    ScanMode.DOCUMENT -> R.string.scan_hint_document
    ScanMode.RECEIPT -> R.string.scan_hint_receipt
    ScanMode.WHITEBOARD -> R.string.scan_hint_whiteboard
    ScanMode.ID_CARD -> when (idKind) {
        IdCardKind.ONE_SIDE -> R.string.scan_hint_id_one_side
        IdCardKind.BOTH_SIDES -> R.string.scan_hint_id_card
        IdCardKind.PASSPORT -> R.string.scan_hint_id_passport
    }
    ScanMode.BOOK -> R.string.scan_hint_book
    ScanMode.TEXT -> R.string.scan_hint_text
}

@Composable
internal fun ModeTab(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    // The chosen mode scrolls into view. Seven modes do not fit a phone's width, so a camera opened in a mode from
    // further along (QR code or Book from Home, ID card from the widget, a default mode from Settings) showed the
    // start of the strip with nothing underlined.
    val intoView = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) {
        if (selected) {
            // One frame first, so the strip has been laid out when this runs for a mode chosen before it opened.
            withFrameNanos { }
            runCatching { intoView.bringIntoView() }
        }
    }
    Column(
        Modifier
            .bringIntoViewRequester(intoView)
            // As wide as the label: a fillMaxWidth underline in a plain Row otherwise made the first tab take the whole
            // row, and "Both sides" was pushed off screen (only "One side" showed in ID card mode).
            .width(IntrinsicSize.Max)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text,
            color = if (selected) Color.White else Color.White.copy(alpha = if (enabled) 0.6f else 0.3f),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
        Spacer(Modifier.height(3.dp))
        Box(Modifier.height(2.dp).fillMaxWidth().background(if (selected) TorchOn else Color.Transparent))
    }
}

/** Flash setting for the shutter; torch is the steady light the low-light hint offers. */
enum class FlashMode(@StringRes val labelRes: Int) {
    OFF(R.string.scan_flash_off), AUTO(R.string.scan_flash_auto), ON(R.string.scan_flash_on), TORCH(R.string.scan_flash_torch)
}

/**
 * flash-1: what the flash setting does on a camera with or without a flash unit. Front-only tablets and some phones have
 * none: there Torch gave no light, yet the screen treated the page as lit and stopped the dark-room exposure boost.
 * The saved choice is kept as it is, so it applies again on a camera that has a flash.
 */
internal object FlashSupport {
    /** The torch is really on only when the camera has a flash unit. */
    fun effectiveTorch(mode: FlashMode, hasFlash: Boolean): Boolean = hasFlash && mode == FlashMode.TORCH

    /** The ImageCapture flash mode for the shutter; always off without a flash unit. */
    fun captureFlashMode(mode: FlashMode, hasFlash: Boolean): Int = when {
        !hasFlash -> ImageCapture.FLASH_MODE_OFF
        mode == FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        mode == FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        else -> ImageCapture.FLASH_MODE_OFF
    }

    /**
     * The next setting of the flash button (Off, Auto, On, Torch); stays Off without a flash unit. flash-4: in QR mode no
     * photo is taken, so Auto and On give no light there; the button toggles between Off and Torch, and a tap from a
     * saved Auto or On goes straight to Torch (that tap replaces the saved choice).
     */
    fun next(mode: FlashMode, hasFlash: Boolean, qrOnly: Boolean = false): FlashMode = when {
        !hasFlash -> FlashMode.OFF
        qrOnly -> if (mode == FlashMode.TORCH) FlashMode.OFF else FlashMode.TORCH
        else -> FlashMode.entries[(mode.ordinal + 1) % FlashMode.entries.size]
    }

    /** flash-4: the setting the flash button shows; in QR mode a saved Auto or On gives no light, so it shows as Off. */
    fun shown(mode: FlashMode, qrOnly: Boolean): FlashMode =
        if (qrOnly && (mode == FlashMode.AUTO || mode == FlashMode.ON)) FlashMode.OFF else mode

    /** The low-light hint offers the flash only when there is one. */
    @StringRes
    fun guidanceRes(@StringRes labelRes: Int, hasFlash: Boolean): Int =
        if (!hasFlash && labelRes == R.string.scan_guidance_more_light) R.string.scan_guidance_more_light_no_flash else labelRes

    /** flash-3: a tap on the dark-room hint turns the torch on, so it only helps on a camera with a flash and the torch off. */
    fun darkHint(torchOn: Boolean, hasFlash: Boolean): Boolean = hasFlash && !torchOn

    /**
     * flash-3: the hint text as shown. "Too dark · tap for flash" becomes "Too dark · add more light" when the tap cannot
     * help (the torch is already on, or there is no flash unit); any other hint is shown as it is.
     */
    fun shownGuidance(live: String, moreLight: String, addLight: String, torchOn: Boolean, hasFlash: Boolean): String =
        if (live == moreLight && !darkHint(torchOn, hasFlash)) addLight else live
}

/**
 * One flash button cycling Off, Auto, On, Torch (R31), or Off and Torch in QR mode (flash-4); amber while any light is chosen. Not drawn at all on a camera
 * with no flash unit (flash-1); the 48 dp box around the circle takes the tap.
 */
@Composable
internal fun FlashCycleButton(savedMode: FlashMode, hasFlash: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, qrOnly: Boolean = false) {
    if (!hasFlash) return
    val mode = FlashSupport.shown(savedMode, qrOnly)
    // flash-6: TalkBack reads "Flash", the mode as its state and "Change flash" as the action, so a tap announces the new mode.
    val flashLabel = stringResource(R.string.scan_flash)
    val flashState = stringResource(mode.labelRes)
    val flashChange = stringResource(R.string.scan_flash_change)
    val flashActive = mode != FlashMode.OFF
    CameraGlassTarget(
        onClick = onClick, modifier = modifier, description = flashLabel, state = flashState, clickLabel = flashChange, shape = CircleShape,
        on = flashActive, onColor = TorchOn,
    ) {
        // A 48 dp circle, the size of the buttons beside it.
        Icon(
            when (mode) {
                FlashMode.AUTO -> Icons.Default.FlashAuto
                FlashMode.ON -> Icons.Default.FlashOn
                // flash-6: a torch, not the bolt the low-light hint shows, so the two are not confused.
                FlashMode.TORCH -> Icons.Default.FlashlightOn
                else -> Icons.Default.FlashOff
            },
            contentDescription = null,
            modifier = Modifier.padding(12.dp).size(24.dp)
        )
    }
}

/**
 * A small glass control (book order pill, grid toggle) whose whole 48 dp area takes the tap (camera-scan-1).
 * The visible shape keeps its own size; the clickable node and its semantics sit on the 48 dp box around it,
 * so a tap just beside the shape is not lost to the preview and TalkBack reads one node.
 */
@Composable
private fun CameraGlassTarget(
    onClick: () -> Unit,
    description: String,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    onColor: Color = Color.White,
    enabled: Boolean = true,
    state: String? = null,
    clickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = clickLabel,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                if (state != null) stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = shape,
            color = if (on) onColor else CameraButtonOff,
            contentColor = if (on) Color(0xFF222222) else Color.White,
            border = cameraButtonBorder(on),
            modifier = Modifier.clip(shape).indication(interaction, ripple()),
            content = content,
        )
    }
}

/** Book mode A | B or B | A pill: which half is saved first. */
@Composable
internal fun BookOrderSwapButton(
    letters: String,
    orderText: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CameraGlassTarget(
        onClick = onClick, description = orderText, shape = RoundedCornerShape(50),
        modifier = modifier, enabled = enabled,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(letters, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.padding(start = 6.dp).size(18.dp))
        }
    }
}

/** Grid overlay on/off toggle; TalkBack reads the label and the on/off state. */
@Composable
internal fun CameraGridToggle(
    showGrid: Boolean,
    gridLabel: String,
    onLabel: String,
    offLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CameraGlassTarget(
        onClick = onClick, description = gridLabel, shape = CircleShape,
        on = showGrid, modifier = modifier, state = if (showGrid) onLabel else offLabel,
    ) {
        Icon(if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff, contentDescription = null, modifier = Modifier.padding(6.dp).size(20.dp))
    }
}

/** The format last chosen in the review's Save step (true for Images), offered again on the next scan. */
internal const val LAST_SAVE_AS_IMAGES_KEY = "last_save_as_images"

/** The folder last chosen in the review's Save step; used for the next scan only while it still exists. */
internal const val LAST_SAVE_FOLDER_KEY = "last_save_folder"

internal const val CAMERA_DONE_TAG = "camera_done"
internal const val CAMERA_DETECT_MODE_TAG = "camera_detect_mode"

/**
 * The camera's way to finish: the word "Done" and the number of pages on a badge (it was a tick and a bare number, with
 * "Done" only for screen readers). 48 dp tall at least and never wider than its 104 dp slot: a long word shrinks.
 */
@Composable
internal fun CameraDonePill(count: Int, onClick: () -> Unit, enabled: Boolean, color: Color, modifier: Modifier = Modifier) {
    val done = stringResource(R.string.common_done)
    val pages = pluralStringResource(R.plurals.pdf_outcome_pages, count, count)
    BottomPill(
        onClick = onClick,
        enabled = enabled,
        color = color,
        contentColor = Color(0xFF04281E),
        modifier = modifier.widthIn(max = 104.dp).testTag(CAMERA_DONE_TAG).semantics { contentDescription = "$done, $pages" }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FitText(
                done,
                style = MaterialTheme.typography.labelLarge.cappedFontScale(),
                fontWeight = FontWeight.Bold,
                minScale = 0.5f,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "$count",
                style = MaterialTheme.typography.labelLarge.cappedFontScale(),
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.background(Color(0xFF04281E), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
}

/** The edge of a camera button: drawn while it is off, where the fill alone is close to the bar's own colour. */
internal fun cameraButtonBorder(on: Boolean): BorderStroke? = if (on) null else BorderStroke(1.dp, CameraButtonEdge)

/**
 * A round 48 dp button of the camera's top bar (Close, HD, More and the others): the same visible fill and edge on every
 * one that is off, [onColor] while [on].
 */
@Composable
internal fun CameraBarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    onColor: Color = TorchOn,
    onContentColor: Color = Color(0xFF222222),
    content: @Composable () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (on) onColor else CameraButtonOff,
        contentColor = if (on) onContentColor else Color.White,
        border = cameraButtonBorder(on),
    ) {
        IconButton(onClick = onClick, modifier = modifier.requiredSize(48.dp), content = content)
    }
}

// ---- Held sideways: the navigation buttons and the camera cut-out are at the sides (R61) ----

/** What can cover a side edge: the navigation buttons and the camera cut-out. */
@Composable
private fun cameraSideInsets(): WindowInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)

/** The space between the side panel and the picture beside it. */
internal val CAMERA_PANEL_GAP = 12.dp
private val CAMERA_BAR_MARGIN = 12.dp
private val CAMERA_PANEL_PADDING = 32.dp // 16 dp at both sides, set where the panel is drawn
private val CAMERA_PANEL_CONTENT = 152.dp..200.dp

/** Close, the Auto / Manual switch at 48 dp with its 6 dp margins, and four buttons with 6 dp between them. */
private val CAMERA_BAR_MIN = 318.dp

/**
 * The side panel's width: 200 dp for its controls and their padding, and whatever covers the [end] edge. On a short
 * screen the controls give up to 48 dp of that, so that the top bar beside the panel keeps its buttons whole.
 */
internal fun cameraSidePanelWidth(window: Dp, start: Dp, end: Dp): Dp {
    val room = window - start - CAMERA_BAR_MARGIN * 2 - CAMERA_BAR_MIN - CAMERA_PANEL_GAP - CAMERA_PANEL_PADDING - end
    return end + CAMERA_PANEL_PADDING + room.coerceIn(CAMERA_PANEL_CONTENT)
}

@Composable
internal fun cameraSidePanelWidth(): Dp {
    val direction = LocalLayoutDirection.current
    val sides = cameraSideInsets().asPaddingValues()
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return cameraSidePanelWidth(window, sides.calculateStartPadding(direction), sides.calculateEndPadding(direction))
}

/** The panel at the end edge, [width] wide: its colour reaches the edge, its controls stay clear of what covers it. */
@Composable
internal fun Modifier.cameraSidePanel(width: Dp): Modifier = fillMaxHeight().width(width)
    .background(CameraPanel, RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
    .statusBarsPadding()
    .windowInsetsPadding(cameraSideInsets().only(WindowInsetsSides.End))
    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))

/** Keeps [CameraTopBar] below the status bar, clear of what covers the start edge and of the panel ([panelClearance]). */
@Composable
internal fun Modifier.cameraTopBarPadding(panelClearance: Dp): Modifier = statusBarsPadding()
    .windowInsetsPadding(cameraSideInsets().only(WindowInsetsSides.Start))
    .padding(top = 8.dp, start = CAMERA_BAR_MARGIN, end = CAMERA_BAR_MARGIN + panelClearance)

/**
 * The camera's top bar: Close, then the Auto / Manual switch in the room that is left, then the other buttons. 48 dp
 * tall whatever the font size; it only lays them out.
 */
@Composable
internal fun CameraTopBar(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    detectSwitch: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CameraBarButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) }
        Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) { detectSwitch?.invoke() }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * Auto or Manual capture, in the camera's top bar: always in the same place, before and after the first page. One switch
 * with two faces: an icon over the word, the same size in both (as wide as its slot, at most [DETECT_MODE_MAX_WIDTH]), lit
 * while Auto and with the other buttons' fill and edge while Manual. 48 dp tall.
 */
@Composable
internal fun DetectModeChip(auto: Boolean, onLabel: String, offLabel: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.scan_detection_mode)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (auto) TorchOn else CameraButtonOff,
        contentColor = if (auto) Color(0xFF222222) else Color.White,
        border = cameraButtonBorder(auto),
        modifier = modifier
            .requiredHeight(48.dp)
            .widthIn(max = DETECT_MODE_MAX_WIDTH)
            .fillMaxWidth()
            .testTag(CAMERA_DETECT_MODE_TAG)
            .semantics { contentDescription = description; stateDescription = if (auto) onLabel else offLabel; role = Role.Switch }
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(if (auto) Icons.Default.AutoMode else Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
            FitText(
                stringResource(if (auto) R.string.scan_detect_auto else R.string.scan_detect_manual),
                style = MaterialTheme.typography.labelMedium.cappedFontScale(),
                fontWeight = FontWeight.Bold,
                minScale = 0.5f
            )
        }
    }
}

private val DETECT_MODE_MAX_WIDTH = 96.dp

/**
 * The camera's modes in one strip that scrolls sideways. The chosen one is brought to the middle, or as near to it as the
 * ends of the strip allow, so it is always whole; where more modes lie beyond an edge the labels fade out there instead of
 * being cut through a letter ("Extract tex").
 */
@Composable
internal fun CameraModeStrip(modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState(), tabs: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides CentreInView) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                // Its own layer, so the fade below rubs out the labels and not the panel behind them.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val edge = MODE_FADE.toPx()
                    val left = (scroll.value / edge).coerceIn(0f, 1f)
                    val right = ((scroll.maxValue - scroll.value) / edge).coerceIn(0f, 1f)
                    if (left > 0f) drawRect(
                        Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - left), Color.Black), startX = 0f, endX = edge),
                        size = Size(edge, size.height), blendMode = BlendMode.DstIn
                    )
                    if (right > 0f) drawRect(
                        Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - right)), startX = size.width - edge, endX = size.width),
                        topLeft = Offset(size.width - edge, 0f), size = Size(edge, size.height), blendMode = BlendMode.DstIn
                    )
                }
                .horizontalScroll(scroll)
                .selectableGroup()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) { tabs() }
    }
}

/** How much of the strip's edge the labels fade over. */
internal val MODE_FADE = 36.dp

/** Brings the chosen mode's middle to the middle of the strip; the scroll itself stops at the strip's ends. */
private object CentreInView : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - (containerSize - size) / 2f
}
