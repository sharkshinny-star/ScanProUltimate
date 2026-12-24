package com.example.scanpro.core.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.InkColourRow
import com.example.scanpro.data.signatureLibraryFor
import com.example.scanpro.imaging.InkSmoothing
import java.io.File
import com.example.scanpro.core.designsystem.MainButton

/** Ink name resource and colour. */
val InkColors = listOf(
    R.string.doc_ink_black to Color(0xFF111111),
    R.string.doc_ink_blue to Color(0xFF1A3FB8),
    R.string.tools_watermark_color_red to Color(0xFFD32F2F),
    R.string.tools_watermark_color_grey to Color(0xFF757575)
)

/** The three pen widths, in dp: thin, medium, thick. */
internal val PadPenWidthsDp = listOf(3f, 5f, 8f)

/**
 * Draw a signature (full screen, landscape too) or pick one from "My signatures". Strokes are smoothed with
 * [InkSmoothing]; new signatures are only kept for next time when the box is ticked (off by default).
 */
@Composable
fun SignaturePadDialog(
    saved: List<File> = emptyList(),
    onUseSaved: (File) -> Unit = {},
    onDeleteSaved: (File) -> Unit = {},
    onDismiss: () -> Unit,
    onConfirm: (signature: Bitmap, keep: Boolean) -> Unit
) {
    val library = signatureLibraryFor(androidx.compose.ui.platform.LocalContext.current)
    // Opens on the library when there is something to pick; "Draw new" goes to the pad, back returns here.
    var page by rememberSaveable { mutableIntStateOf(if (saved.isNotEmpty()) PAGE_LIBRARY else PAGE_PAD) }
    val defaultFile by library.defaultFile.collectAsState()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.systemBarsPadding().displayCutoutPadding()) {
                when {
                    page == PAGE_LIBRARY && saved.isNotEmpty() -> SignatureLibrarySheet(
                        saved = saved,
                        defaultFile = defaultFile,
                        isTyped = library::isTyped,
                        onUse = onUseSaved,
                        onDelete = onDeleteSaved,
                        onMakeDefault = { library.setDefault(if (defaultFile?.name == it.name) null else it) },
                        onDrawNew = { page = PAGE_PAD },
                        onImported = onConfirm,
                        onBack = onDismiss
                    )
                    else -> SignaturePadContent(
                        onBack = { if (saved.isNotEmpty()) page = PAGE_LIBRARY else onDismiss() },
                        onConfirm = onConfirm
                    )
                }
            }
        }
    }
}

private const val PAGE_LIBRARY = 0
private const val PAGE_PAD = 1

/** The pad screen itself (a full-screen sheet; side-by-side in landscape), apart from its window so tests can render it. */
@Composable
internal fun SignaturePadContent(onBack: () -> Unit, onConfirm: (Bitmap, Boolean) -> Unit) {
    // Saved: turning the phone used to wipe a signature being drawn (F293).
    var strokes by rememberSaveable(stateSaver = StrokesSaver) { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var pens by rememberSaveable(stateSaver = listSaver<List<Int>, Int>(save = { it }, restore = { it })) { mutableStateOf<List<Int>>(emptyList()) }
    var pen by rememberSaveable { mutableIntStateOf(1) }
    var inkArgb by rememberSaveable { mutableIntStateOf(InkColors.first().second.toArgb()) }
    var keep by rememberSaveable { mutableStateOf(false) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    // Back asks before a drawn signature is lost, and with nothing drawn goes where the arrow goes: the pad's own handler
    // comes before the dialog's.
    val guard = rememberLeaveGuard({ strokes.isNotEmpty() }, onLeave = onBack, onSave = null)
    BackHandler(onBack = guard::close)
    val ink = Color(inkArgb)
    val density = LocalDensity.current
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    val padDescription = stringResource(R.string.a11y_signature_pad)
    val smoothed = remember(strokes, padSize, density) { smoothPadStrokes(strokes, padSize, density.density) }
    val widthsPx = pens.map { with(density) { PadPenWidthsDp[it].dp.toPx() } }

    val padBox: @Composable (Modifier) -> Unit = { modifier ->
        val baseline = MaterialTheme.colorScheme.outlineVariant
        Canvas(
            modifier = modifier
                .background(Color.White, RoundedCornerShape(16.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .semantics { contentDescription = padDescription }
                .onSizeChanged { padSize = it }
                // A stroke begun at the pad's side is ink, not Android's Back gesture (Android honours 200 dp per edge).
                .systemGestureExclusion()
                // A tap is a dot (the dot on an i, a full stop): shorter than the touch slop, it used to vanish.
                .pointerInput(Unit) {
                    detectTapGestures { point ->
                        strokes = strokes + listOf(listOf(point, point)); pens = pens + pen
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start -> strokes = strokes + listOf(listOf(start)); pens = pens + pen },
                        onDrag = { change, _ ->
                            if (strokes.isNotEmpty()) {
                                val updated = strokes.toMutableList()
                                // Android hands over several touch samples in one event: without the ones in between, a
                                // quick signature is a few points far apart and looks cornered.
                                updated[updated.lastIndex] = updated.last() + change.historical.map { it.position } + change.position
                                strokes = updated
                            }
                        }
                    )
                }
        ) {
            // A faint baseline to sign along.
            val y = size.height * BASELINE_SHARE
            drawLine(baseline.copy(alpha = 0.7f), Offset(size.width * 0.06f, y), Offset(size.width * 0.94f, y), strokeWidth = 1.dp.toPx())
            smoothed.forEachIndexed { index, stroke ->
                val w = widthsPx.getOrElse(index) { 4.dp.toPx() }
                for (i in 1 until stroke.size) {
                    drawLine(ink, stroke[i - 1], stroke[i], strokeWidth = w, cap = StrokeCap.Round)
                }
            }
        }
    }
    val tools: @Composable () -> Unit = {
        // Pen widths: three dots, each a 48 dp touch target.
        val penNames = listOf(R.string.sign_pad_pen_thin, R.string.sign_pad_pen_medium, R.string.sign_pad_pen_thick).map { stringResource(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PadPenWidthsDp.forEachIndexed { i, dp ->
                Box(
                    Modifier
                        .requiredSize(48.dp)
                        .clip(CircleShape)
                        .selectable(selected = pen == i, role = Role.RadioButton, onClick = { pen = i })
                        .semantics { contentDescription = penNames[i] },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .requiredSize((dp * 2 + 8).dp)
                            .border(if (pen == i) 2.dp else 1.dp, if (pen == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Box(Modifier.requiredSize(dp.dp).background(ink, CircleShape)) }
                }
            }
        }
        InkColourRow(presets = InkColors, selected = ink, onSelect = { inkArgb = it.toArgb() })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                enabled = strokes.isNotEmpty(),
                onClick = { strokes = strokes.dropLast(1); pens = pens.dropLast(1) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.sign_pad_undo), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            OutlinedButton(
                enabled = strokes.isNotEmpty(),
                onClick = { strokes = emptyList(); pens = emptyList() },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.doc_clear), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .toggleable(value = keep, role = Role.Checkbox, onValueChange = { keep = it })
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = keep, onCheckedChange = null, modifier = Modifier.padding(end = 4.dp))
            Column {
                Text(stringResource(R.string.doc_save_for_next_time), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.sign_lib_local), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val strokePxForOutput = widthsPx
    val done: @Composable (Modifier) -> Unit = { modifier ->
        MainButton(
            enabled = smoothed.any { it.size > 1 } && padSize.width > 0,
            // The same widths as drawn on the pad, so the placed signature is as thick as it looked.
            onClick = { onConfirm(signatureBitmap(smoothed, padSize, inkArgb, strokePxForOutput), keep) },
            modifier = modifier
        ) { Text(stringResource(R.string.common_done), style = MaterialTheme.typography.titleMedium) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = guard::close, modifier = Modifier.requiredSize(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
            Text(
                stringResource(R.string.doc_add_signature),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
        }
        if (landscape) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                padBox(Modifier.weight(1f).fillMaxSize().padding(bottom = 8.dp))
                Column(
                    Modifier.width(240.dp).fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tools()
                    done(Modifier.fillMaxWidth())
                }
            }
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val padHeight = (maxHeight * 0.5f).coerceAtLeast(200.dp)
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    padBox(Modifier.fillMaxWidth().height(padHeight))
                    tools()
                }
            }
            done(Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }
    }
    // The signature is what would be lost, not the file under the pad: the question does not name it.
    CompositionLocalProvider(LocalEditedFile provides null) { LeaveQuestion(guard) }
}

private const val BASELINE_SHARE = 0.7f

/** How far the drawn signature may stray from its curve: well under a pixel, as it is looked at closely and enlarged. */
private const val PAD_TOLERANCE_DP = 0.12f

/** Samples up to this far apart are joined by a curve: a fast flourish at 60 samples a second. */
private const val PAD_CURVE_GAP_DP = 96f

/**
 * The strokes as they are saved and drawn: each one (three or more touch samples) run through [InkSmoothing] (a
 * Catmull-Rom curve through the samples with the jitter dropped), so a shaky finger line becomes a smooth one. Points
 * are turned into shares of the pad for it and back, so the tolerance is the same distance on both axes. The pad is
 * measured in dp ([density] pixels each), not in pixels: on a sharp screen the samples of a quick signature are more
 * than [InkSmoothing.MAX_CURVE_GAP_PT] pixels apart, and every such gap used to be joined by a straight line.
 */
internal fun smoothPadStrokes(strokes: List<List<Offset>>, size: IntSize, density: Float = 1f): List<List<Offset>> {
    if (size.width <= 0 || size.height <= 0) return strokes
    val perDp = density.coerceAtLeast(0.5f)
    val w = size.width.toFloat()
    val h = size.height.toFloat()
    return strokes.map { stroke ->
        if (stroke.size < 3) return@map stroke
        val shares = ArrayList<Float>(stroke.size * 2)
        stroke.forEach { shares += (it.x / w).coerceIn(0f, 1f); shares += (it.y / h).coerceIn(0f, 1f) }
        val out = InkSmoothing.smooth(shares, w / perDp, h / perDp, tolerancePt = PAD_TOLERANCE_DP, curveGapPt = PAD_CURVE_GAP_DP)
        List(out.size / 2) { Offset(out[it * 2] * w, out[it * 2 + 1] * h) }
    }
}

/** The signature picture: [strokes] (already smoothed) drawn at [widthsPx] (one per stroke), cropped to the ink. */
internal fun signatureBitmap(strokes: List<List<Offset>>, size: IntSize, inkColor: Int, widthsPx: List<Float>): Bitmap {
    val width = size.width.coerceAtLeast(1)
    val height = size.height.coerceAtLeast(1)
    val bitmap = createBitmap(width, height)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(AndroidColor.TRANSPARENT)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    strokes.forEachIndexed { index, stroke ->
        paint.strokeWidth = widthsPx.getOrElse(index) { 4f }
        for (i in 1 until stroke.size) {
            canvas.drawLine(stroke[i - 1].x, stroke[i - 1].y, stroke[i].x, stroke[i].y, paint)
        }
    }
    // Crop to the ink plus a margin, so blank pad space doesn't shrink the signature on the page.
    val points = strokes.flatten()
    if (points.isEmpty()) return bitmap
    val margin = (widthsPx.maxOrNull() ?: 4f) * 2
    val left = (points.minOf { it.x } - margin).toInt().coerceIn(0, width - 1)
    val top = (points.minOf { it.y } - margin).toInt().coerceIn(0, height - 1)
    val right = (points.maxOf { it.x } + margin).toInt().coerceIn(left + 1, width)
    val bottom = (points.maxOf { it.y } + margin).toInt().coerceIn(top + 1, height)
    val cropped = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    if (cropped !== bitmap) bitmap.recycle()
    return cropped
}

/** Strokes as one array: each stroke's point count, then its points' x and y. */
private val StrokesSaver = Saver<List<List<Offset>>, FloatArray>(
    save = { strokes ->
        val out = ArrayList<Float>()
        strokes.forEach { stroke ->
            out += stroke.size.toFloat()
            stroke.forEach { out += it.x; out += it.y }
        }
        out.toFloatArray()
    },
    restore = { a ->
        val strokes = ArrayList<List<Offset>>()
        var i = 0
        while (i < a.size) {
            val n = a[i].toInt(); i++
            if (n < 0 || i + n * 2 > a.size) break
            strokes += List(n) { k -> Offset(a[i + k * 2], a[i + k * 2 + 1]) }
            i += n * 2
        }
        strokes
    }
)
