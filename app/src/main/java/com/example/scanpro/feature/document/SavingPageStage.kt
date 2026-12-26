package com.example.scanpro.feature.document

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.isSessionId
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.work.ImportRequest
import com.example.scanpro.work.ImportScanWorker
import com.example.scanpro.work.SavingProgress
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal const val SAVING_STAGE_TAG = "savingStage"
internal const val SAVING_TICK_TAG = "savingTick"

/** How long the finished page stays with its tick before the document opens; not at all when animations are off. */
internal const val SAVED_MOMENT_MS = 650L

/** The first page of the scan being saved: as it was shot (cut out), and, once drawn, with its look. */
internal data class SavingPicture(val before: ImageBitmap, val after: ImageBitmap? = null)

/**
 * The first page of [session] as the saving screen shows it, drawn small from the photo in the scan's own folder:
 * first as shot, then with its look. Emits nothing when there is no such photo (already saved, or not one of the app's
 * own sessions); the screen then draws a plain sheet of paper. Only ever in memory.
 */
internal fun savingPicture(context: Context, session: String): Flow<SavingPicture> = flow {
    val root = scannerSessionRoot(context)
    if (session.isBlank() || !isSessionId(root, session)) return@flow
    val folder = File(root, session)
    // The hand-over writes the request a moment after the screen opens.
    var request: ImportRequest? = null
    repeat(20) {
        if (request == null) {
            request = runCatching { ImportRequest.readFile(File(folder, SESSION_IMPORT_REQUEST)) }.getOrNull()
            if (request == null) delay(100)
        }
    }
    val asked = request ?: return@flow
    val photo = asked.getStringArray(ImportScanWorker.KEY_URIS)?.firstOrNull()?.let { Uri.parse(it).path }?.let(::File)
        ?.takeIf { it.isFile && it.parentFile?.name == session } ?: return@flow
    val crop = ImportScanWorker.cropsOf(asked.getNullableStringArray(ImportScanWorker.KEY_CROPS), asked.getString(ImportScanWorker.KEY_DETECT_CROPS) == "1")
        .firstOrNull() ?: CropQuad.DEFAULT
    val filter = asked.getNullableStringArray(ImportScanWorker.KEY_FILTERS)?.firstOrNull()
        ?.let { name -> PageFilter.entries.firstOrNull { it.name == name } } ?: PageFilter.ORIGINAL
    val adjustments = asked.getNullableStringArray(ImportScanWorker.KEY_ADJUSTMENTS)?.firstOrNull()?.takeIf { it.isNotBlank() }
        ?.let { runCatching { JsonCodec.decodeAdjustments(it) }.getOrNull() } ?: PageAdjustments.DEFAULT
    // A photo the worker has just moved on from, or too little memory: the paper sheet stays. The save itself is elsewhere.
    val before = quietly { ImageProcessor.preparePreviewBase(photo, 0, crop, SAVING_PICTURE_SIDE) } ?: return@flow
    emit(SavingPicture(before.asImageBitmap()))
    val after = quietly { ImageProcessor.renderLookPreview(before, filter, adjustments) } ?: return@flow
    emit(SavingPicture(before.asImageBitmap(), after.asImageBitmap()))
}.flowOn(Dispatchers.IO)

private const val SAVING_PICTURE_SIDE = 720

private fun quietly(draw: () -> Bitmap): Bitmap? = try { draw() } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null } catch (_: LinkageError) { null }

/** The width and height the page is drawn at: the picture's own shape inside [most], never thinner than a third of it. */
internal fun stagePageSize(imageWidth: Int, imageHeight: Int, most: DpSize): DpSize {
    if (imageWidth <= 0 || imageHeight <= 0) return most
    val scale = minOf(most.width.value / imageWidth, most.height.value / imageHeight)
    return DpSize((imageWidth * scale).dp.coerceAtLeast(most.width / 3), (imageHeight * scale).dp.coerceAtLeast(most.height / 3))
}

/**
 * The scan itself while it is saved: its first page, cleaned from top to bottom by a line of light, the other pages
 * joining the pile behind it as the work reaches them, and a line round it that is the real [progress]. [saved] closes the
 * line and pops the tick. Every part has a fixed size ([height] for the page), and everything that moves only draws, so
 * nothing is laid out again. With animations off it is a still picture with the same progress line.
 */
@Composable
internal fun SavingPageStage(
    pages: Int,
    progress: SavingProgress?,
    saved: Boolean,
    picture: SavingPicture?,
    modifier: Modifier = Modifier,
    height: Dp = 250.dp,
) {
    val motion = rememberMotionEnabled()
    val page = stagePageSize(picture?.before?.width ?: 0, picture?.before?.height ?: 0, DpSize(height * 0.75f, height))
    val line = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    val glow = MaterialTheme.colorScheme.primaryContainer
    val pile = if (saved) pages else progress?.page ?: 1

    val share by animateFloatAsState(
        if (saved) 1f else maxOf(progress?.share ?: 0f, 0.04f),
        if (motion) tween(if (saved) 260 else 700, easing = FastOutSlowInEasing) else snap(), label = "savingShare"
    )
    // The first pass of the light shows the cleaned page; later passes only move the light, so it never turns dirty again.
    val cleaned = remember { Animatable(if (motion) 0f else 1f) }
    val ready = picture == null || picture.after != null
    LaunchedEffect(ready, saved) {
        when {
            !motion -> cleaned.snapTo(1f)
            saved -> cleaned.animateTo(1f, tween(240))
            ready -> cleaned.animateTo(1f, tween(FIRST_PASS_MS, easing = FastOutSlowInEasing))
        }
    }
    val sweep = if (motion && !saved) {
        rememberInfiniteTransition(label = "savingSweep").animateFloat(
            0f, 1f, infiniteRepeatable(tween(FIRST_PASS_MS, 350, LinearEasing), RepeatMode.Restart), label = "savingSweep"
        )
    } else remember { mutableFloatStateOf(1f) }
    val beamAt by rememberUpdatedState { if (cleaned.value < 1f) cleaned.value else sweep.value }

    Box(
        modifier
            .requiredSize(page.width + STAGE_ROOM * 2, page.height + STAGE_ROOM * 2)
            .testTag(SAVING_STAGE_TAG)
            // The words under it say the same.
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Fades out before the scrolling body's edge, which would cut it in a line.
            val radius = size.maxDimension / 2 + 14.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), Color.Transparent), center, radius), radius, center)
        }
        PileSheet(shown = pile > 1 && pages > 1, turn = 6f, shift = 10.dp, page, motion)
        PileSheet(shown = pile > 2 && pages > 2, turn = -6f, shift = (-10).dp, page, motion)
        Canvas(
            Modifier
                .requiredSize(page)
                .shadow(8.dp, PageShape)
                .clip(PageShape)
                .background(PAPER)
        ) {
            val edge = size.height * cleaned.value
            if (picture == null) {
                drawPaper(dirty = false)
                if (edge < size.height) clipRect(top = edge) { drawPaper(dirty = true) }
            } else {
                drawPicture(picture.before)
                picture.after?.let { after -> if (edge > 0f) clipRect(bottom = edge) { drawPicture(after) } }
            }
        }
        // The light runs a little wider than the page.
        Canvas(Modifier.requiredSize(page.width + 24.dp, page.height)) {
            if (!motion || saved) return@Canvas
            val at = beamAt()
            if (at <= 0f || at >= 1f) return@Canvas
            val y = size.height * at
            val soft = 26.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, line.copy(alpha = 0.32f)), y - soft, y), Offset(12.dp.toPx(), (y - soft).coerceAtLeast(0f)), Size(size.width - 24.dp.toPx(), minOf(soft, y)))
            drawRoundRect(line, Offset(0f, y - 1.5.dp.toPx()), Size(size.width, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
        // The progress, drawn round the page from the middle of its top edge.
        Box(
            Modifier.requiredSize(page.width + RING_GAP * 2, page.height + RING_GAP * 2).drawWithCache {
                val width = 5.dp.toPx()
                val ring = ringPath(size, width / 2, 16.dp.toPx())
                val measure = PathMeasure().apply { setPath(ring, false) }
                val done = Path()
                val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    drawPath(ring, track, style = stroke)
                    done.reset()
                    measure.getSegment(0f, measure.length * share, done, true)
                    drawPath(done, line, style = stroke)
                }
            }
        )
        if (saved) SavedTick(motion, Modifier.align(Alignment.Center).offset(page.width / 2 + 4.dp, page.height / 2 + 4.dp))
    }
}

private const val FIRST_PASS_MS = 1_700

/** Room round the page for the progress line, the pile's corners and the tick. */
private val STAGE_ROOM = 34.dp
private val RING_GAP = 12.dp
private val PageShape = RoundedCornerShape(8.dp)
/** Paper is white in both themes. */
private val PAPER = Color.White

/** One more page of the scan, sliding out behind the first. */
@Composable
private fun PileSheet(shown: Boolean, turn: Float, shift: Dp, page: DpSize, motion: Boolean) {
    val out by animateFloatAsState(if (shown) 1f else 0f, if (motion) spring(dampingRatio = 0.6f, stiffness = 320f) else snap(), label = "savingPile")
    Box(
        Modifier
            .requiredSize(page)
            .graphicsLayer {
                rotationZ = turn * out
                translationX = shift.toPx() * out
                alpha = out.coerceIn(0f, 1f)
                shadowElevation = 4.dp.toPx() * out.coerceIn(0f, 1f)
                shape = PageShape
                clip = true
            }
            .background(PILE_PAPER)
    )
}

private val PILE_PAPER = Color(0xFFDFE7E6)

@Composable
private fun SavedTick(motion: Boolean, modifier: Modifier) {
    val pop = remember { Animatable(tickStartScale(motion)) }
    val stroke = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { if (motion) pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 520f)) }
    LaunchedEffect(Unit) { if (motion) stroke.animateTo(1f, tween(260, 90)) }
    val fill = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val rim = MaterialTheme.colorScheme.background
    Canvas(modifier.requiredSize(52.dp).testTag(SAVING_TICK_TAG).graphicsLayer { scaleX = pop.value; scaleY = pop.value }) {
        drawCircle(rim)
        drawCircle(fill, size.minDimension / 2 - 4.dp.toPx())
        val s = size.width
        val a = Offset(s * 0.33f, s * 0.52f); val b = Offset(s * 0.45f, s * 0.64f); val c = Offset(s * 0.68f, s * 0.39f)
        val first = (stroke.value / 0.4f).coerceIn(0f, 1f)
        val second = ((stroke.value - 0.4f) / 0.6f).coerceIn(0f, 1f)
        if (first > 0f) drawLine(ink, a, a + (b - a) * first, 4.dp.toPx(), StrokeCap.Round)
        if (second > 0f) drawLine(ink, b, b + (c - b) * second, 4.dp.toPx(), StrokeCap.Round)
    }
}

private fun DrawScope.drawPicture(image: ImageBitmap) =
    drawImage(image, dstSize = IntSize(size.width.toInt() + 1, size.height.toInt() + 1))

/** A plain letter, for a scan whose first page cannot be shown: [dirty] is how it looks before the light has passed. */
private fun DrawScope.drawPaper(dirty: Boolean) {
    if (dirty) drawRect(Brush.linearGradient(listOf(Color(0xFFB9AD97), Color(0xFFE3DCCD), Color(0xFFA2967F)))) else drawRect(PAPER)
    val ink = if (dirty) Color(0xFF857B69) else Color(0xFFC4CAD4)
    val left = size.width * 0.1f
    val bar = size.height * 0.022f
    fun row(at: Float, width: Float, tall: Float = bar, colour: Color = ink) =
        drawRoundRect(colour, Offset(left, size.height * at), Size(size.width * width, tall), CornerRadius(tall / 2))
    row(0.1f, 0.5f, bar * 2, if (dirty) Color(0xFF6B6253) else Color(0xFF8C95A5))
    listOf(0.24f to 0.8f, 0.31f to 0.74f, 0.38f to 0.78f, 0.45f to 0.5f, 0.58f to 0.8f, 0.65f to 0.7f, 0.72f to 0.77f, 0.79f to 0.36f)
        .forEach { (at, width) -> row(at, width) }
}

/** A rounded rectangle that starts in the middle of its top edge and runs clockwise. */
private fun ringPath(size: Size, inset: Float, radius: Float) = Path().apply {
    val l = inset; val t = inset; val r = size.width - inset; val b = size.height - inset
    val d = radius * 2
    moveTo((l + r) / 2, t)
    lineTo(r - radius, t); arcTo(Rect(r - d, t, r, t + d), -90f, 90f, false)
    lineTo(r, b - radius); arcTo(Rect(r - d, b - d, r, b), 0f, 90f, false)
    lineTo(l + radius, b); arcTo(Rect(l, b - d, l + d, b), 90f, 90f, false)
    lineTo(l, t + radius); arcTo(Rect(l, t, l + d, t + d), 180f, 90f, false)
    lineTo((l + r) / 2, t)
}
