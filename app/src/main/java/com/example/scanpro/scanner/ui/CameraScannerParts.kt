package com.example.scanpro.scanner.ui

import com.example.scanpro.core.designsystem.MotionTokens

import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.IdCardComposer
import com.example.scanpro.scanner.OverlayMapping
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.cachedThumbnail
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.safeDrawingPadding
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.camera.core.Camera
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.indication
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Scanner chrome colours: the dark theme's surfaces, used whatever the app theme. */
internal val CameraBackdrop = Color(0xFF0B0D14)
internal val CameraPanel = Color(0xFF14161F)
internal val CameraGlass = Color(0xFF0F1118).copy(alpha = 0.72f)
/** The design's accents: amber for the torch, the underline and Auto; green for "document found". */
internal val TorchOn = Color(0xFFFFD54A)
internal val HintFound = Color(0xFF14804F)

/**
 * The page outline is blue everywhere it is drawn (owner, 2026-11-18): over the live camera, in the review and in the
 * crop editor. The lighter blue is the outline while the page is still being found; the full blue once it is steady.
 */
internal val PageOutlineBlue = Color(0xFF2979FF)
internal val PageOutlineBlueSoft = Color(0xFF82B1FF)

/**
 * QR mode's viewfinder, like Google Lens: everything outside a centred square is dimmed, the square has rounded
 * corner brackets and a scan line sweeping down it, and a hint sits under it. Any code in view is read, inside the
 * square or not; the square only shows where to aim.
 */
@Composable
internal fun QrViewfinder(hint: String, motion: Boolean) {
    val transition = if (motion) androidx.compose.animation.core.rememberInfiniteTransition(label = "qr")
        else null
    // Read animation state only in the Canvas draw lambda: the camera preview stays out of per-frame recomposition.
    val sweep = transition?.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            tween(2_100, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "qrSweep"
    )
    val breathe = transition?.animateFloat(
        0.72f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            tween(1_250, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "qrBracketBreath"
    )
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val side = minOf(size.width * 0.68f, size.height * 0.42f)
            val left = (size.width - side) / 2f
            val top = (size.height - side) / 2f - 60.dp.toPx()
            val radius = 22.dp.toPx()
            val frame = androidx.compose.ui.geometry.RoundRect(left, top, left + side, top + side, radius, radius)
            val outside = Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                addRoundRect(frame)
            }
            drawPath(outside, Color.Black.copy(alpha = 0.58f))

            val phase = sweep?.value ?: 0.5f
            val pulse = breathe?.value ?: 1f
            // A restrained glass-like frame gives the viewfinder depth without obscuring the camera image.
            drawRoundRect(
                Color.White.copy(alpha = 0.035f),
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(side, side),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius)
            )
            drawRoundRect(
                Color.White.copy(alpha = 0.18f),
                topLeft = Offset(left + 1.dp.toPx(), top + 1.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(side - 2.dp.toPx(), side - 2.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                style = Stroke(1.dp.toPx())
            )

            val arm = side * 0.16f
            val w = 4.5.dp.toPx()
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                val path = Path().apply {
                    moveTo(x, y + dy * arm)
                    lineTo(x, y + dy * radius)
                    quadraticTo(x, y, x + dx * radius, y)
                    lineTo(x + dx * arm, y)
                }
                // Soft outer bloom plus the crisp bracket itself.
                drawPath(path, TorchOn.copy(alpha = 0.18f * pulse), style = Stroke(w * 3.2f, cap = StrokeCap.Round))
                drawPath(path, Color.White.copy(alpha = 0.78f + 0.22f * pulse), style = Stroke(w, cap = StrokeCap.Round))
            }
            corner(left, top, 1f, 1f)
            corner(left + side, top, -1f, 1f)
            corner(left, top + side, 1f, -1f)
            corner(left + side, top + side, -1f, -1f)

            val y = top + side * (0.1f + 0.8f * phase)
            val beamStart = left + radius
            val beamEnd = left + side - radius
            // Wide, low-alpha halo makes the scan beam feel luminous; the narrow core stays sharp.
            drawLine(TorchOn.copy(alpha = 0.16f), Offset(beamStart, y), Offset(beamEnd, y),
                strokeWidth = 15.dp.toPx(), cap = StrokeCap.Round)
            drawLine(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(Color.Transparent, TorchOn.copy(alpha = 0.72f), Color.White, TorchOn.copy(alpha = 0.72f), Color.Transparent),
                    startX = beamStart, endX = beamEnd
                ),
                Offset(beamStart, y), Offset(beamEnd, y),
                strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round
            )
            // A tiny travelling focus point anchors the sweep and makes its direction immediately readable.
            val focusX = beamStart + (beamEnd - beamStart) * (0.18f + 0.64f * phase)
            drawCircle(TorchOn.copy(alpha = 0.22f), radius = 8.dp.toPx(), center = Offset(focusX, y))
            drawCircle(Color.White.copy(alpha = 0.95f), radius = 2.2.dp.toPx(), center = Offset(focusX, y))
        }
        Text(
            hint,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp)
                .offset(y = 150.dp)
                .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(16.dp))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 9.dp)
        )
    }
}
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
    val label = stops.firstOrNull { kotlin.math.abs(ratio - it) < 0.01f }?.let { "${it.toInt()}x" }
        ?: String.format(java.util.Locale.ROOT, "%.1fx", ratio)
    val description = stringResource(R.string.scan_zoom_level, label)
    Surface(
        onClick = { onZoomChange(stops.firstOrNull { it > ratio + 0.01f } ?: stops.first()) },
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.45f),
        contentColor = Color.White,
        modifier = modifier.size(48.dp).semantics { contentDescription = description }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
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
        border = androidx.compose.foundation.BorderStroke(1.5.dp, Color.White.copy(alpha = if (color == Color.White.copy(alpha = 0.1f)) 0.5f else 0f)),
        modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).alpha(if (enabled) 1f else 0.5f)
    ) {
        Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { content() }
    }
}

/** One of the mode pills above the shutter. */
/** One line on what a scan mode does, shown when it is chosen. */
@StringRes
internal fun modeHint(mode: ScanMode): Int = when (mode) {
    ScanMode.DOCUMENT -> R.string.scan_hint_document
    ScanMode.RECEIPT -> R.string.scan_hint_receipt
    ScanMode.WHITEBOARD -> R.string.scan_hint_whiteboard
    ScanMode.ID_CARD -> R.string.scan_hint_id_card
    ScanMode.BOOK -> R.string.scan_hint_book
    ScanMode.TEXT -> R.string.scan_hint_text
}

@Composable
internal fun ModeTab(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    // The chosen mode scrolls into view. Seven modes do not fit a phone's width, so a camera opened in a mode from
    // further along (QR code or Book from Home, ID card from the widget, a default mode from Settings) showed the
    // start of the strip with nothing underlined.
    val intoView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(selected) {
        if (selected) {
            // One frame first, so the strip has been laid out when this runs for a mode chosen before it opened.
            androidx.compose.runtime.withFrameNanos { }
            runCatching { intoView.bringIntoView() }
        }
    }
    Column(
        Modifier
            .bringIntoViewRequester(intoView)
            // As wide as the label: a fillMaxWidth underline in a plain Row otherwise made the first tab take the whole
            // row, and "Both sides" was pushed off screen (only "Front only" showed in ID card mode).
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

/** scanner_prefs key: the camera permission was refused at least once, so a missing rationale means "don't ask again". */
internal const val CAMERA_PERM_ASKED_KEY = "camera_perm_asked"

/** Stores the outcome of the camera permission dialog: a refusal is remembered, a grant clears an old refusal. */
internal fun recordCameraPermissionResult(prefs: android.content.SharedPreferences, granted: Boolean) {
    prefs.edit().apply { if (granted) remove(CAMERA_PERM_ASKED_KEY) else putBoolean(CAMERA_PERM_ASKED_KEY, true) }.apply()
}

/**
 * Whether the system permission dialog can still appear: never refused before, or Android still offers a rationale
 * (refused once). Refused before with no rationale means a permanent refusal, so the panel leads to Settings.
 */
internal fun cameraPermissionAskable(askedBefore: Boolean, rationale: Boolean): Boolean = !askedBefore || rationale

/** Camera permission missing: ask again, open Settings, or (with Google Play services, [onFallback] not null) the compatibility scanner. */
@Composable
internal fun PermissionPanel(askable: Boolean, onRequest: () -> Unit, onFallback: (() -> Unit)?, onClose: () -> Unit) {
    val context = LocalContext.current
    val openSettings = {
        // A locked-down phone (kiosk mode, some work profiles) can refuse this screen; that must not close the app.
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }
    // Scrolls, clear of the system bars (2026-11-18): in landscape or at a large font the last buttons were cut off.
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Card(Modifier.padding(24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(12.dp))
                // A heading, so TalkBack heading navigation finds this first-run screen.
                Text(stringResource(R.string.scan_permission_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(8.dp))
                Text(stringResource(if (askable) R.string.scan_permission_body else R.string.scan_permission_denied_body))
                Spacer(Modifier.height(16.dp))
                // After "Don't ask again" the system dialog no longer appears; settings is the only way back.
                if (askable) Button(onClick = onRequest, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_allow)) }
                else Button(onClick = openSettings, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_open_settings)) }
                if (askable) TextButton(onClick = openSettings, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_open_settings)) }
                // Still offered after a remembered refusal: the flag can be stale (permission reset to "Ask every time"
                // in Settings, or a one-time grant expired), and then this brings the system dialog back.
                else TextButton(onClick = onRequest, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_permission_allow)) }
                if (onFallback != null) OutlinedButton(onClick = onFallback, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(stringResource(R.string.scan_permission_use_compat)) }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }
}

/** Waits for, and forgets, the crop job of every page in [keys] that has one still registered in [jobs]. */
internal suspend fun awaitCropJobs(jobs: MutableMap<String, kotlinx.coroutines.Job>, keys: List<String>) {
    keys.forEach { jobs.remove(it)?.join() }
}

/** The ID card guide's rectangle in a camera area of [width] x [height] px: card-shaped, a little above centre. */
internal fun idCardFrame(width: Float, height: Float, density: Float, heightRatio: Float = IdCardKind.ID1_RATIO): FrameRect {
    // 88% of the width, but never taller than ID_GUIDE_MAX_HEIGHT of the area: in landscape a width-led guide was
    // taller than the camera area itself, so its top and bottom (and the Front/Back label) fell off screen (R61).
    val w = minOf(width * 0.88f, height * ID_GUIDE_MAX_HEIGHT / heightRatio)
    val h = w * heightRatio
    val left = (width - w) / 2f
    // The 40 dp lift above centre, as far as the area allows: the guide never starts above its top edge.
    val top = ((height - h) / 2f - 40f * density).coerceAtLeast(0f)
    return FrameRect(left, top, left + w, top + h)
}

/**
 * What ID card mode captures. Cards are ID-1 (85.6 x 54 mm); a passport photo page is ID-3 (125 x 88 mm), so its guide
 * is a little taller. Both sides put the front above the back on one page ([IdCardComposer]).
 */
internal enum class IdCardKind(@StringRes val labelRes: Int, val heightRatio: Float) {
    ONE_SIDE(R.string.scan_id_front_only, 0.63f),
    BOTH_SIDES(R.string.scan_id_both_sides, 0.63f),
    PASSPORT(R.string.scan_id_passport, 88f / 125f);

    companion object {
        /** Card height / width. 0.63 rather than 54 / 85.6 so the guide is unchanged from before. */
        const val ID1_RATIO = 0.63f
        const val ID3_RATIO = 88f / 125f
    }
}

internal data class FrameRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun width() = right - left
    fun height() = bottom - top
}

/**
 * Where the ID card guide lies in a photo of [imageWidth] x [imageHeight] (already upright) shown fitted and centred
 * in a [viewWidth] x [viewHeight] camera area, as the photo's crop: only the card inside the guide is kept.
 */
internal fun idCardCrop(
    viewWidth: Float,
    viewHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    density: Float,
    heightRatio: Float = IdCardKind.ID1_RATIO
): CropQuad? {
    if (viewWidth <= 0f || viewHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) return null
    val scale = minOf(viewWidth / imageWidth, viewHeight / imageHeight)
    val shownW = imageWidth * scale
    val shownH = imageHeight * scale
    val offX = (viewWidth - shownW) / 2f
    val offY = (viewHeight - shownH) / 2f
    val frame = idCardFrame(viewWidth, viewHeight, density, heightRatio)
    fun nx(x: Float) = ((x - offX) / shownW).coerceIn(0f, 1f)
    fun ny(y: Float) = ((y - offY) / shownH).coerceIn(0f, 1f)
    val l = nx(frame.left); val r = nx(frame.right); val t = ny(frame.top); val b = ny(frame.bottom)
    if (r - l < 0.05f || b - t < 0.05f) return null
    return CropQuad(
        topLeft = NormalizedPoint(l, t), topRight = NormalizedPoint(r, t),
        bottomRight = NormalizedPoint(r, b), bottomLeft = NormalizedPoint(l, b)
    )
}

/**
 * Credit-card shaped guide with corner brackets, plus a Front/Back label. Everything outside the guide is blacked
 * out, since only what is inside it is kept (see [idCardCrop]).
 */
@Composable
internal fun IdCardFrame(label: String, heightRatio: Float) {
    val motion = com.example.scanpro.core.designsystem.rememberMotionEnabled()
    // Switching Front only / Both sides / Passport morphs the guide between the two card shapes instead of
    // snapping, and the whole guide settles in with a soft spring when the mode opens.
    val shownRatio by androidx.compose.animation.core.animateFloatAsState(
        heightRatio,
        if (motion) spring(dampingRatio = 0.8f, stiffness = 380f) else androidx.compose.animation.core.snap(),
        label = "idRatio"
    )
    var entered by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { entered = true }
    val appear by androidx.compose.animation.core.animateFloatAsState(
        if (entered) 1f else 0f,
        if (motion) spring(dampingRatio = 0.85f, stiffness = 300f) else androidx.compose.animation.core.snap(),
        label = "idAppear"
    )
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = appear }) {
        Canvas(Modifier.fillMaxSize()) {
            val frame = idCardFrame(size.width, size.height, density, shownRatio)
            val left = frame.left; val top = frame.top; val width = frame.width(); val height = frame.height()
            val radius = 14.dp.toPx()
            val outside = Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, left + width, top + height, radius, radius))
            }
            drawPath(outside, Color.Black.copy(alpha = 0.88f))
            val arm = 28.dp.toPx()
            val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(Color.White, Offset(x, y), Offset(x + dx * arm, y), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(Color.White, Offset(x, y), Offset(x, y + dy * arm), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            corner(left, top, 1f, 1f)
            corner(left + width, top, -1f, 1f)
            corner(left, top + height, 1f, -1f)
            corner(left + width, top + height, -1f, -1f)
        }
        // The hint and the side label sit inside the guide (hint near its top edge, label in its middle), placed from the
        // same geometry as the brackets. They used fixed offsets from the screen and overlapped once the viewfinder got
        // smaller (F150) or on short screens.
        val local = androidx.compose.ui.platform.LocalDensity.current
        var areaSize by remember { mutableStateOf(IntSize.Zero) }
        Box(Modifier.fillMaxSize().onSizeChanged { areaSize = it })
        if (areaSize.width > 0) {
            val frame = idCardFrame(areaSize.width.toFloat(), areaSize.height.toFloat(), local.density, shownRatio)
            Box(
                Modifier
                    .offset { IntOffset(frame.left.toInt(), frame.top.toInt()) }
                    .size(with(local) { frame.width().toDp() }, with(local) { frame.height().toDp() })
            ) {
                Text(
                    stringResource(R.string.scan_id_fit_inside),
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp, start = 16.dp, end = 16.dp)
                )
                Surface(modifier = Modifier.align(Alignment.Center), shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.45f)) {
                    // "Front · 1 of 2" turns into "Back · 2 of 2" with a small rise, so the change of side is seen.
                    androidx.compose.animation.AnimatedContent(
                        targetState = label,
                        transitionSpec = {
                            (androidx.compose.animation.fadeIn(tween(MotionTokens.MEDIUM_MS)) + androidx.compose.animation.slideInVertically(tween(MotionTokens.MEDIUM_MS)) { it / 2 })
                                .togetherWith(androidx.compose.animation.fadeOut(tween(MotionTokens.SMALL_MS)))
                        },
                        label = "idSide"
                    ) { text ->
                        Text(text, color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
                    }
                }
            }
        }
    }
}

/** File deletes happen off the main thread; the UI never waits on the disk. */
internal fun deleteInBackground(file: File) {
    Thread { file.delete() }.start()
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
        !hasFlash -> androidx.camera.core.ImageCapture.FLASH_MODE_OFF
        mode == FlashMode.AUTO -> androidx.camera.core.ImageCapture.FLASH_MODE_AUTO
        mode == FlashMode.ON -> androidx.camera.core.ImageCapture.FLASH_MODE_ON
        else -> androidx.camera.core.ImageCapture.FLASH_MODE_OFF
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
 * The camera's live hint pill. In a dark room with the torch off it is also a button that turns the torch on
 * ([tapTurnsOnTorch]); only then does it carry the "Turn on the torch" click label (flash-3).
 */
@Composable
internal fun CameraHintPill(
    tapTurnsOnTorch: Boolean,
    found: Boolean,
    onTurnOnTorch: () -> Unit,
    content: @Composable () -> Unit,
) {
    val clickLabel = stringResource(R.string.scan_hint_turn_on_torch)
    Surface(
        onClick = onTurnOnTorch,
        enabled = tapTurnsOnTorch,
        modifier = if (tapTurnsOnTorch) Modifier.semantics { onClick(label = clickLabel) { onTurnOnTorch(); true } } else Modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (found) HintFound else Color.Black.copy(alpha = 0.6f),
        content = content,
    )
}

/**
 * One flash button cycling Off, Auto, On, Torch (R31), or Off and Torch in QR mode (flash-4); amber while any light is chosen. Not drawn at all on a camera
 * with no flash unit (flash-1); the 48 dp box around the circle takes the tap.
 */
@Composable
internal fun FlashCycleButton(savedMode: FlashMode, hasFlash: Boolean, onClick: () -> Unit, qrOnly: Boolean = false) {
    if (!hasFlash) return
    val mode = FlashSupport.shown(savedMode, qrOnly)
    // flash-6: TalkBack reads "Flash", the mode as its state and "Change flash" as the action, so a tap announces the new mode.
    val flashLabel = stringResource(R.string.scan_flash)
    val flashState = stringResource(mode.labelRes)
    val flashChange = stringResource(R.string.scan_flash_change)
    val flashActive = mode != FlashMode.OFF
    CameraGlassTarget(
        onClick = onClick, description = flashLabel, state = flashState, clickLabel = flashChange, shape = CircleShape,
        color = if (flashActive) TorchOn else CameraGlass,
        contentColor = if (flashActive) Color(0xFF222222) else Color.White,
    ) {
        // The same 40 dp circle as before; the clickable node around it is 48 dp.
        Icon(
            when (mode) {
                FlashMode.AUTO -> Icons.Default.FlashAuto
                FlashMode.ON -> Icons.Default.FlashOn
                // flash-6: a torch, not the bolt the low-light hint shows, so the two are not confused.
                FlashMode.TORCH -> Icons.Default.FlashlightOn
                else -> Icons.Default.FlashOff
            },
            contentDescription = null,
            modifier = Modifier.padding(8.dp).size(24.dp)
        )
    }
}

/**
 * The icon and the hint text inside the live hint pill. The text takes the width left after the icon and wraps instead of
 * being cut off, and the change animation does not clip it (R190: in landscape the hint was cut off, "…the image is blu").
 */
@Composable
internal fun GuidancePillRow(icon: androidx.compose.ui.graphics.vector.ImageVector, guidance: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        androidx.compose.animation.AnimatedContent(
            targetState = guidance,
            modifier = Modifier.weight(1f, fill = false),
            transitionSpec = {
                (androidx.compose.animation.fadeIn(tween(MotionTokens.SMALL_MS)) + androidx.compose.animation.slideInVertically(tween(MotionTokens.SMALL_MS)) { it / 3 })
                    .togetherWith(androidx.compose.animation.fadeOut(tween(120)))
                    .using(androidx.compose.animation.SizeTransform(clip = false))
            },
            label = "guidance"
        ) { text ->
            // Read out as it changes, so TalkBack users hear "page found" and the other hints (Lens and
            // Genius Scan speak their framing guidance too).
            Text(
                text,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/**
 * The live hint pill ([pill]) with the "Retaking page N" label under it, top centre over the camera. One column, so the
 * label always sits below the pill however tall the pill grows (quality dots, two-line hints, large fonts); it used to
 * sit at a fixed 108 dp and overlapped a taller pill. With the spirit level on, the column keeps clear of the 44 dp level
 * bubble at the top end. The pill fades in and out when a short status message takes its place, rather than swapping in
 * a single frame (R61). Wraps its content: it is laid over the camera Box, never stretched.
 */
@Composable
internal fun CameraHintStack(
    showPill: Boolean,
    levelShowing: Boolean,
    panelClearance: androidx.compose.ui.unit.Dp,
    retakeLabel: String?,
    modifier: Modifier = Modifier,
    pill: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .padding(top = 62.dp, end = panelClearance)
            .padding(horizontal = if (levelShowing) LEVEL_BUBBLE_CLEARANCE else 16.dp)
            .widthIn(max = 480.dp)
            .wrapContentSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = showPill,
            enter = androidx.compose.animation.fadeIn(tween(MotionTokens.SMALL_MS)),
            exit = androidx.compose.animation.fadeOut(tween(120))
        ) { pill() }
        if (retakeLabel != null) {
            Surface(shape = RoundedCornerShape(50), color = CameraGlass) {
                Text(retakeLabel, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

/**
 * Spirit level: the bubble drifts with the phone's lean and the ring turns mint when the phone is flat
 * over the page (within a few degrees), so a skewed shot is noticed before it is taken.
 */
@Composable
internal fun LevelBubble(tilt: () -> Offset, accent: Color, modifier: Modifier = Modifier) {
    // [tilt] is read only inside the draw block: a new reading (dozens a second) redraws this one
    // bubble and recomposes nothing. The mint blend is smoothed in the same place for the same reason.
    val blend = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { tilt().let { kotlin.math.abs(it.x) < 6f && kotlin.math.abs(it.y) < 6f } }
            .collectLatest { level -> blend.animateTo(if (level) 1f else 0f, tween(MotionTokens.SMALL_MS)) }
    }
    Canvas(modifier.size(44.dp)) {
        val lean = tilt()
        val ring = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.7f), accent, blend.value)
        val radius = size.minDimension / 2f
        drawCircle(Color.Black.copy(alpha = 0.35f), radius)
        drawCircle(ring, radius - 1.5.dp.toPx(), style = Stroke(2.dp.toPx()))
        drawCircle(ring.copy(alpha = 0.5f), 5.dp.toPx(), style = Stroke(1.dp.toPx()))
        // Up to 25 degrees of lean moves the bubble to the rim.
        val reach = radius - 7.dp.toPx()
        val dx = (lean.x / 25f).coerceIn(-1f, 1f) * reach
        val dy = (-lean.y / 25f).coerceIn(-1f, 1f) * reach
        drawCircle(ring, 5.dp.toPx(), center = center + Offset(dx, dy))
    }
}

/** Last in, first out: the removals still waiting for Undo, so a second removal does not make the first final (D04). */
internal class RemovalStack<T> {
    private val items = ArrayList<T>()
    val size: Int get() = items.size
    fun push(item: T) { items += item }
    fun pop(): T? = if (items.isEmpty()) null else items.removeAt(items.lastIndex)
    /** Every item, oldest first, and the stack is empty after. */
    fun drain(): List<T> = items.toList().also { items.clear() }
}

/** A page removed from the strip, held until Undo or the timeout (R30). */
internal class PendingDelete(val uri: Uri, val index: Int, val quad: CropQuad?, val filter: PageFilter?, val adjustments: PageAdjustments?, val wasComposite: Boolean)

/** Memory the camera's page strip may spend on thumbnails: 8 MB, about a hundred, like the review's filmstrip. */
private const val STRIP_THUMBNAIL_CACHE_BYTES = 8 * 1024 * 1024

/**
 * The page strip's thumbnails, bounded by size: a camera session can run to a hundred pages, and every new outline or
 * filter adds an entry. A thumbnail let go is not recycled, as the strip may still be drawing it.
 */
internal fun capturedStripCache(): android.util.LruCache<String, Bitmap> =
    // Tracked, so it is emptied when the system runs short of memory, like the review screen's cache (R109).
    com.example.scanpro.core.memory.MemoryTrim.track(object : android.util.LruCache<String, Bitmap>(STRIP_THUMBNAIL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    })

/**
 * The pages so far (R30, after Adobe Scan and Genius Scan): each drawn cut out and filtered the way it will be saved,
 * redrawn when its outline arrives from the background, with an amber mark on a page that needs a look (no outline
 * found, blurred, glare or too dark). Tap opens the review on it; a long press removes it, with Undo.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CapturedStrip(
    pages: List<Uri>,
    quads: Map<String, CropQuad>,
    filters: Map<String, PageFilter>,
    adjustments: Map<String, PageAdjustments> = emptyMap(),
    newPageAdjustments: PageAdjustments = PageAdjustments.DEFAULT,
    quality: Map<String, Set<PageIssue>>,
    sessionFilter: PageFilter?,
    onOpen: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    /** Rendered thumbnails; the camera screen passes one that outlives the strip (see [capturedStripCache]). */
    cache: android.util.LruCache<String, Bitmap> = remember { capturedStripCache() }
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val deleteHint = stringResource(R.string.scan_strip_delete_hint)
    LaunchedEffect(pages.size) { if (pages.isNotEmpty()) listState.animateScrollToItem(pages.lastIndex) }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(2.dp)
    ) {
        itemsIndexed(pages, key = { _, uri -> uri.toString() }, contentType = { _, _ -> "captured_thumb" }) { index, uri ->
            val key = uri.toString()
            val quad = quads[key]
            val filter = filters[key] ?: sessionFilter ?: PageFilter.AUTO
            val pageAdjustments = adjustments[key] ?: newPageAdjustments
            val issues = quality[key].orEmpty()
            val flagged = (quad != null && quad.isIdentity()) || issues.isNotEmpty()
            val pageLabel = if (flagged) {
                stringResource(R.string.scan_quality_page_flagged, index + 1)
            } else {
                stringResource(R.string.scan_review_page_n, index + 1)
            }
            // Keyed on the whole outline (bends too), filter and adjustments, so the thumbnail is redrawn when any changes:
            // the cache outlives the strip, and an edge bent or enhancement toggled in review must show when returning.
            val cacheKey = "$key#$quad#$filter#$pageAdjustments"
            val bitmap by produceState<Bitmap?>(initialValue = cache.get(cacheKey), cacheKey) {
                // The previous picture stays until the one for the new outline or filter is ready (R102).
                cachedThumbnail(cache, cacheKey) {
                    withContext(Dispatchers.IO) {
                        val file = File(uri.path.orEmpty())
                        if (!file.exists()) return@withContext null
                        runCatching {
                            ImageProcessor.renderPreview(
                                source = file,
                                filter = filter,
                                manualRotationDegrees = 0,
                                crop = quad ?: CropQuad.DEFAULT,
                                adjustments = pageAdjustments,
                                maxDimension = 160
                            )
                        }.getOrNull() ?: runCatching {
                            ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 160)
                        }.getOrNull()
                    }
                }?.let { value = it }
            }
            Box(
                Modifier
                    // A new page fades in at the end and a removed one fades out while its neighbours close the gap (F146).
                    .animateItem()
                    .size(48.dp, 62.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(1.5.dp, if (flagged) QualityAmber else Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .combinedClickable(
                        onClick = { onOpen(index) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDelete(index)
                        }
                    )
                    .semantics {
                        contentDescription = "$pageLabel. $deleteHint"
                        customActions = listOf(
                            CustomAccessibilityAction(deleteHint) {
                                onDelete(index)
                                true
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                if (flagged) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = QualityAmber,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                            .size(14.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .padding(1.5.dp)
                    )
                }
                Text(
                    "${index + 1}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(topStart = 6.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

/**
 * Rule-of-thirds lines that help keep the document square to the camera. They are laid on the camera image itself (a 4:3
 * picture fitted and centred on the screen), not on the whole screen, so the thirds line up with what is saved. Each
 * line is a light stroke over a dark one: a single faint white line vanished on a white page.
 */
@Composable
internal fun ThirdsGrid() {
    Canvas(Modifier.fillMaxSize()) {
        val aspect = if (size.height >= size.width) 3f / 4f else 4f / 3f
        val width = minOf(size.width, size.height * aspect)
        val height = width / aspect
        val left = (size.width - width) / 2f
        val top = (size.height - height) / 2f
        val shadow = Color.Black.copy(alpha = 0.45f)
        val light = Color.White.copy(alpha = 0.9f)
        val thin = 1.dp.toPx()
        val wide = 3.dp.toPx()
        for (i in 1..2) {
            val x = left + width * i / 3f
            val y = top + height * i / 3f
            drawLine(shadow, Offset(x, top), Offset(x, top + height), strokeWidth = wide)
            drawLine(light, Offset(x, top), Offset(x, top + height), strokeWidth = thin)
            drawLine(shadow, Offset(left, y), Offset(left + width, y), strokeWidth = wide)
            drawLine(light, Offset(left, y), Offset(left + width, y), strokeWidth = thin)
        }
    }
}

/** Preference key that silences a mode's first-use explainer; null for modes without one. Book keeps its original key. */
internal fun ScanMode.introPrefKey(): String? = when (this) {
    // F512: new keys for Book and ID card, so the explainers (now with a Passport one) show once more after this update.
    ScanMode.BOOK -> "book_intro_v2_off"
    ScanMode.ID_CARD -> "idcard_intro_v2_off"
    ScanMode.DOCUMENT -> "document_intro_off"
    else -> null
}

/** F512: Passport (ID card mode) has its own first-use explainer: the photo page, not a card's two sides. */
internal const val PASSPORT_INTRO_KEY = "passport_intro_off"
/** The intro shown for Passport, stored where a [ScanMode] name would be. */
internal const val PASSPORT_INTRO = "PASSPORT"

/** Settings > Show introductions again (F146): the mode explainers show again even where "Don't remind me again" was ticked. */
internal fun resetScanIntros(context: android.content.Context) {
    val keys = ScanMode.entries.mapNotNull { it.introPrefKey() } + PASSPORT_INTRO_KEY
    context.getSharedPreferences("scanner_prefs", android.content.Context.MODE_PRIVATE).edit { keys.forEach { remove(it) } }
}

/**
 * What a scan mode does, for someone using it for the first time (F146, rebuilt 2026-11-16 with clear pictures). Document
 * mode is "How to scan": the built-in sample page on a desk, with Skip and Try now ([onTry] runs the sample through the
 * normal review); without [onTry] the main button is Start now. ID card shows a card's front and back; Book an open
 * book with the A / B halves the viewfinder shows. Each shows once (remembered the moment it appears), with no tick box.
 */
@Composable
internal fun ScanIntroDialog(mode: ScanMode, onTry: (() -> Unit)? = null, passport: Boolean = false, onStart: () -> Unit) {
    val sample = mode != ScanMode.BOOK && mode != ScanMode.ID_CARD
    val (title, body) = when {
        passport -> R.string.scan_passport_intro_title to R.string.intro_passport_body
        else -> when (mode) {
        ScanMode.BOOK -> R.string.scan_book_intro_title to R.string.intro_book_body
        ScanMode.ID_CARD -> R.string.scan_idcard_intro_title to R.string.intro_idcard_body
        else -> R.string.intro_doc_title to R.string.intro_doc_body
        }
    }
    val frontLabel = stringResource(R.string.scan_id_side_front)
    val backLabel = stringResource(R.string.scan_id_side_back)
    com.example.scanpro.core.designsystem.IllustratedDialog(
        title = stringResource(title),
        body = stringResource(body),
        pictureHeight = 236.dp,
        illustration = {
            val art = Modifier.fillMaxSize()
            when {
                passport -> com.example.scanpro.core.designsystem.PassportArt(art)
                else -> when (mode) {
                ScanMode.BOOK -> com.example.scanpro.core.designsystem.OpenBookArt(art)
                ScanMode.ID_CARD -> com.example.scanpro.core.designsystem.IdCardArt(frontLabel, backLabel, art)
                else -> com.example.scanpro.core.designsystem.SampleDocumentArt(art)
                }
            }
        },
        confirmText = stringResource(if (sample && onTry != null) R.string.intro_doc_try else R.string.scan_book_intro_start),
        onConfirm = { if (sample && onTry != null) onTry() else onStart() },
        dismissText = if (sample && onTry != null) stringResource(R.string.hint_skip) else null,
        buttonsInRow = sample && onTry != null,
        onDismiss = onStart
    )
}

/**
 * The page outline over the preview: a faint fill, an edge line and bracket corners. White while the page
 * is being tracked; mint, thicker and filled a touch more once it is steady. [quad] is the smoothed outline, read
 * while drawing so a new one each camera frame redraws only this outline;
 * [detection] supplies the frame size the outline is expressed in; it is a lambda read while drawing too, so a new
 * detection result redraws this overlay without recomposing the camera screen that holds it (PLAN-perf-2).
 */
@Composable
internal fun DocumentBoundaryOverlay(detection: () -> DocumentDetection?, quad: () -> CropQuad?, stable: Boolean, mirrored: Boolean = false) {
    val lineColor by androidx.compose.animation.animateColorAsState(if (stable) PageOutlineBlue else PageOutlineBlueSoft, tween(MotionTokens.MEDIUM_MS), label = "outline")
    val fillAlpha by androidx.compose.animation.core.animateFloatAsState(if (stable) 0.16f else 0.07f, tween(MotionTokens.MEDIUM_MS), label = "fill")
    // Stroke widths in dp (2026-11-18): they were raw pixels, under 1dp on a 3x phone, beside 4-5dp QR and ID marks.
    val weight by androidx.compose.animation.core.animateFloatAsState(if (stable) 3f else 2f, tween(MotionTokens.MEDIUM_MS), label = "weight")
    Canvas(Modifier.fillMaxSize()) {
        val result = detection() ?: return@Canvas
        val outline = quad() ?: return@Canvas
        // Fitted and centred like the preview, and mirrored with it on a front camera (R176).
        val fit = OverlayMapping.fit(size.width, size.height, result.frameWidth.toFloat(), result.frameHeight.toFloat())
        fun point(x: Float, y: Float): Offset = OverlayMapping.toView(x, y, fit, mirrored).let { (vx, vy) -> Offset(vx, vy) }
        val points = outline.asList().map { point(it.x, it.y) }
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            lineTo(points[1].x, points[1].y)
            lineTo(points[2].x, points[2].y)
            lineTo(points[3].x, points[3].y)
            close()
        }
        drawPath(path, color = lineColor.copy(alpha = fillAlpha))
        drawPath(path, color = lineColor.copy(alpha = 0.9f), style = Stroke(width = weight.dp.toPx(), cap = StrokeCap.Round))

        // Bracket corners: a short run along each edge away from the corner, plus anchor dot on lock.
        val armLength = (size.minDimension * 0.052f).coerceIn(16.dp.toPx(), 32.dp.toPx())
        for (i in points.indices) {
            val corner = points[i]
            val next = points[(i + 1) % 4]
            val previous = points[(i + 3) % 4]
            fun arm(toward: Offset) {
                val dx = toward.x - corner.x
                val dy = toward.y - corner.y
                val length = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
                val end = Offset(corner.x + dx / length * armLength, corner.y + dy / length * armLength)
                drawLine(lineColor, corner, end, strokeWidth = (weight + 1.5f).dp.toPx(), cap = StrokeCap.Round)
            }
            arm(next)
            arm(previous)
            if (stable) {
                drawCircle(Color.White, radius = 4.dp.toPx(), center = corner)
                drawCircle(lineColor, radius = 2.5.dp.toPx(), center = corner)
            }
        }
    }
}

private fun CropQuad.asList() = listOf(topLeft, topRight, bottomRight, bottomLeft)

/** What became of one photo picked from the gallery. */
internal sealed interface PickResult {
    data class Copied(val uri: Uri) : PickResult
    /** HEIC on Android 8 or older, which can't decode it. */
    data object Heic : PickResult
    /** Missing, unreadable or not an image. */
    data object Unreadable : PickResult
}

/**
 * Copies a pick into the session folder: the picker's read grant ends with the process, so pages restored after
 * process death would otherwise be unreadable. A photo that can't be decoded is removed again and reported.
 */
internal fun copyPick(context: android.content.Context, uri: Uri, sessionDir: File): PickResult {
    val target = File(sessionDir, "pick_${UUID.randomUUID()}.jpg")
    val opened = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
    }.getOrNull()
    if (opened == null) {
        target.delete()
        return PickResult.Unreadable
    }
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(target.absolutePath, bounds)
    if (bounds.outWidth > 0) {
        // A mirrored photo (a selfie, some gallery apps) is stood upright here, once, before any page is made from it.
        ImageProcessor.bakeMirroredOrientation(target)
        return PickResult.Copied(Uri.fromFile(target))
    }
    target.delete()
    // Picker URIs carry no extension and old decoders leave outMimeType null, so ask the provider for the type too.
    val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    val heic = listOfNotNull(bounds.outMimeType, type, uri.toString()).any { it.contains("hei", ignoreCase = true) }
    return if (heic) PickResult.Heic else PickResult.Unreadable
}

/** One line on the photos that were left out of a gallery pick, or null when every photo was added. */
internal fun skippedPicksMessage(resources: android.content.res.Resources, heic: Int, unreadable: Int, overLimit: Int, limit: Int): String? {
    val parts = buildList {
        if (heic > 0) add(resources.getQuantityString(R.plurals.scan_pick_skipped_heic, heic, heic))
        if (unreadable > 0) add(resources.getQuantityString(R.plurals.scan_pick_skipped_unreadable, unreadable, unreadable))
        if (overLimit > 0) add(resources.getQuantityString(R.plurals.scan_pick_skipped_limit, overLimit, overLimit, limit))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
}

/** Sub-folder holding one folder per scanner session; cleaned after import or when abandoned. */
/** How long a changed live hint must hold before it replaces the one on screen. */
internal const val GUIDANCE_HOLD_MS = 400L
internal const val STABLE_RELEASE_MS = 300L
/** Room the hint pill leaves at each side for the 44 dp spirit-level bubble and its 16 dp margin. */
private val LEVEL_BUBBLE_CLEARANCE = 68.dp
/** The ID card guide takes at most this share of the camera area's height, leaving room for its label. */
private const val ID_GUIDE_MAX_HEIGHT = 0.72f

/** About the length of the camera's slide-up (see the navigation host): the first bind starts after it. */
private const val CAMERA_BIND_DELAY_MS = 240L

internal const val SESSION_ROOT = "pro_scanner_session"

/** Marker in a session folder whose photos are queued for import: cleanup must leave the folder alone. */
internal const val SESSION_PENDING_IMPORT = ".pending_import"
/** The import request as WorkManager data, so a kept scan can be saved again with the user's edits. */
internal const val SESSION_IMPORT_REQUEST = ".import_request"
/** Written when every automatic import attempt failed; holds the last error message. */
internal const val SESSION_IMPORT_FAILED = ".import_failed"

/**
 * Where scanner sessions live: in the app's files, not its cache. Android may clear the cache whenever storage
 * runs low, and a finished scan waiting for its import exists nowhere else.
 */
internal fun scannerSessionRoot(context: android.content.Context) = File(context.filesDir, SESSION_ROOT)

/** Raw photos whose shutter finished during a rotation, by scanner session id; the recreated screen adopts them. */
internal val lateCaptures = kotlinx.coroutines.flow.MutableStateFlow<Map<String, List<String>>>(emptyMap())

/**
 * Holds the single observer of a camera's state. Each bind of the camera used to add another observer to its own
 * LiveData and none was ever removed, so stale observers of earlier bindings kept writing the screen's error text.
 */
/**
 * flash-2: tells when a bound camera has just opened again. CameraX turns the torch off whenever the camera closes
 * (screen off, Home, another app or the flashlight tile taking it) and reopens the same camera on return, so nothing
 * re-keyed the flash effect and the button stayed amber with no light. Counts each change into OPEN once only, so a
 * repeated OPEN (LiveData re-delivers the last state when the screen starts again) cannot re-apply it in a loop.
 */
internal class CameraOpenTracker {
    private var open = false

    /** True only when the camera moves into OPEN from any other state. */
    fun onState(isOpen: Boolean): Boolean {
        val opened = isOpen && !open
        open = isOpen
        return opened
    }
}

internal class CameraStateWatch {
    private var data: androidx.lifecycle.LiveData<androidx.camera.core.CameraState>? = null
    private var observer: androidx.lifecycle.Observer<androidx.camera.core.CameraState>? = null

    fun watch(
        source: androidx.lifecycle.LiveData<androidx.camera.core.CameraState>,
        owner: androidx.lifecycle.LifecycleOwner,
        onState: (androidx.camera.core.CameraState) -> Unit
    ) {
        stop()
        val next = androidx.lifecycle.Observer<androidx.camera.core.CameraState> { onState(it) }
        data = source
        observer = next
        source.observe(owner, next)
    }

    fun stop() {
        val old = observer
        if (old != null) data?.removeObserver(old)
        data = null
        observer = null
    }
}

/**
 * One page's review adjustments as a saved-state string (T52): "v2|b|c|s|shadows|fingers|enhance|key". The key (the
 * page's address) goes last and may hold "|" itself. Strings from before the enhance switch ("b|c|s|shadows|fingers|key")
 * are still read, enhance on, as such pages were then.
 */
internal fun encodeReviewAdjustments(key: String, v: PageAdjustments): String =
    "v2|${v.brightness}|${v.contrast}|${v.saturation}|${v.removeShadows}|${v.removeFingers}|${v.enhance}|$key"

internal fun decodeReviewAdjustments(entry: String): Pair<String, PageAdjustments>? {
    val v2 = entry.startsWith("v2|")
    val p = (if (v2) entry.removePrefix("v2|") else entry).split('|', limit = if (v2) 7 else 6)
    if (p.size != (if (v2) 7 else 6)) return null
    val b = p[0].toFloatOrNull() ?: return null
    val c = p[1].toFloatOrNull() ?: return null
    val s = p[2].toFloatOrNull() ?: return null
    val enhance = if (v2) p[5].toBoolean() else true
    return p.last() to PageAdjustments(b, c, s, p[3].toBoolean(), p[4].toBoolean(), enhance = enhance).normalized()
}

/** Whether Google Play services can run here: the same check the compatibility scanner makes before it starts. */
internal fun playServicesReady(context: android.content.Context): Boolean = runCatching {
    com.google.android.gms.common.GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(context) == com.google.android.gms.common.ConnectionResult.SUCCESS
}.getOrDefault(false)

/**
 * A camera error message as the phone can act on it (T54-08): these point to the ML Kit scanner, which needs Google
 * Play services; without them the variant suggests trying again or importing photos instead.
 */
@androidx.annotation.StringRes
internal fun cameraErrorText(@androidx.annotation.StringRes withScanner: Int, scannerAvailable: Boolean): Int = when {
    scannerAvailable -> withScanner
    withScanner == R.string.scan_error_camera_open -> R.string.scan_error_camera_open_no_play
    withScanner == R.string.scan_error_camera_stopped -> R.string.scan_error_camera_stopped_no_play
    withScanner == R.string.scan_error_detector_unavailable -> R.string.scan_error_detector_unavailable_no_play
    else -> withScanner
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
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    state: String? = null,
    clickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = clickLabel,
                role = androidx.compose.ui.semantics.Role.Button,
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
            color = color,
            contentColor = contentColor,
            modifier = Modifier.clip(shape).indication(interaction, androidx.compose.material3.ripple()),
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
        color = CameraGlass, contentColor = Color.White, modifier = modifier, enabled = enabled,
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
        color = if (showGrid) Color.White else CameraGlass,
        contentColor = if (showGrid) Color(0xFF222222) else Color.White,
        modifier = modifier, state = if (showGrid) onLabel else offLabel,
    ) {
        Icon(if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff, contentDescription = null, modifier = Modifier.padding(6.dp).size(20.dp))
    }
}
