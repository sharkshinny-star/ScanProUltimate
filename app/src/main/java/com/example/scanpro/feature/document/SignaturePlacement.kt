package com.example.scanpro.feature.document

import com.example.scanpro.core.designsystem.scenes.PagePictureWait
import com.example.scanpro.core.ui.DarkDialogBars
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.model.SignaturePlacement
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.imaging.MarkupGeometry
import com.example.scanpro.imaging.StampGesture
import androidx.compose.ui.graphics.drawscope.rotate
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import com.example.scanpro.core.ui.detectEditorGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val MIN_WIDTH = 0.08f
private const val MAX_WIDTH = 0.95f

/**
 * Full-screen step after drawing or choosing a signature: the page is shown with the signature on it, the user
 * drags it into place and resizes it (pinch, or the corner handle), then taps Save. Nothing is written until Save.
 */
@Composable
fun SignaturePlacementDialog(
    loadPage: suspend () -> File,
    loadSignature: suspend () -> Bitmap?,
    onDismiss: () -> Unit,
    onSave: (SignaturePlacement) -> Unit
) {
    var pageFailed by remember { mutableStateOf(false) }
    var signatureFailed by remember { mutableStateOf(false) }
    val page by produceState<Bitmap?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeScaled(loadPage().absolutePath, 1600) }.getOrNull() }
        pageFailed = value == null
    }
    val signature by produceState<Bitmap?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { loadSignature() }.getOrNull() }
        signatureFailed = value == null
    }

    // Centre and width as fractions of the page; the height follows from the signature's proportions.
    var centerX by rememberSaveable { mutableFloatStateOf(SIGNATURE_START_X) }
    var centerY by rememberSaveable { mutableFloatStateOf(SIGNATURE_START_Y) }
    var width by rememberSaveable { mutableFloatStateOf(SIGNATURE_START_WIDTH) }
    // Turn in degrees clockwise (S4): two fingers twist it, clinging to straight and quarter turns like stamps do.
    var turnDegrees by rememberSaveable { mutableFloatStateOf(0f) }
    var rawTurn by remember { mutableFloatStateOf(0f) }
    // Back and Close ask before throwing away a signature that was moved or resized, like the Pen and the other
    // editors (R61); an untouched placement closes at once.
    val save = {
        val s = signature
        val p = page
        if (s != null && p != null) onSave(signaturePlacementFor(centerX, centerY, width, turnDegrees, s.width, s.height, p.width, p.height))
    }
    val guard = rememberLeaveGuard(
        { placementChanged(centerX, centerY, width, turnDegrees) }, onDismiss, onSave = save.takeIf { page != null && signature != null }
    )
    val close = guard::close

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DarkDialogBars()
        LeaveQuestion(guard)
        Column(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0D14))
                .safeDrawingPadding()
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) { Icon(Icons.Default.Close, stringResource(R.string.common_cancel), tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.doc_place_signature), color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.r5a_signature_hint), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                val pageImage = page
                val sig = signature
                if (pageImage == null || sig == null) {
                    PagePictureWait(pageFailed || signatureFailed, onDark = true, words = if (pageFailed) R.string.err_could_not_decode_page else R.string.sign_err_image)
                    return@BoxWithConstraints
                }
                val density = LocalDensity.current
                val boxW = constraints.maxWidth.toFloat()
                val boxH = constraints.maxHeight.toFloat()
                val scale = minOf(boxW / pageImage.width, boxH / pageImage.height)
                val shownW = pageImage.width * scale
                val shownH = pageImage.height * scale
                // Height of the signature box as a fraction of the page, for a given width fraction.
                val heightFor = { w: Float -> w * (sig.height.toFloat() / sig.width) * (pageImage.width.toFloat() / pageImage.height) }
                fun clampAll() {
                    width = width.coerceIn(MIN_WIDTH, minOf(MAX_WIDTH, MAX_WIDTH / heightFor(1f).coerceAtLeast(0.01f)))
                    val h = heightFor(width)
                    centerX = centerX.coerceIn(width / 2f, 1f - width / 2f)
                    centerY = centerY.coerceIn(h / 2f, 1f - h / 2f)
                }

                Box(
                    Modifier
                        .size(with(density) { shownW.toDp() }, with(density) { shownH.toDp() })
                        .testTag(SIGNATURE_PAGE_TAG)
                        .pointerInput(shownW, shownH) {
                            // Drag anywhere to move; pinch to resize; twist to turn.
                            // The shared editor detector: a twist counts from the moment two fingers are down, as in the mark-up editor.
                            detectEditorGestures { _, pan, zoom, rotation, _ ->
                                val step = StampGesture.step(
                                    StampGesture.Pose(centerX, centerY, width, turnDegrees), rawTurn,
                                    pan.x / shownW, pan.y / shownH, zoom, rotation, MIN_WIDTH, MAX_WIDTH
                                )
                                rawTurn = step.raw
                                width = step.pose.width
                                centerX = step.pose.centreX
                                centerY = step.pose.centreY
                                turnDegrees = step.pose.rotation
                                clampAll()
                            }
                        }
                ) {
                    val sigH = heightFor(width)
                    Canvas(Modifier.fillMaxSize()) {
                        drawImage(pageImage.asImageBitmap(), dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                        val left = (centerX - width / 2f) * size.width
                        val top = (centerY - sigH / 2f) * size.height
                        val w = width * size.width
                        val h = sigH * size.height
                        rotate(turnDegrees, pivot = Offset(centerX * size.width, centerY * size.height)) {
                            drawImage(sig.asImageBitmap(), dstOffset = IntOffset(left.roundToInt(), top.roundToInt()), dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)))
                            drawRect(
                                Color(0xFF2FD6A6),
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                            )
                        }
                    }
                    // Corner handle: one-finger resize, keeping the top-left corner where it is. A 28 dp dot in a 48 dp touch area (F943).
                    val handle = 48.dp
                    val handlePx = with(density) { handle.toPx() }
                    // The lower right corner of the signature, turned with it.
                    val cornerTurn = Math.toRadians(turnDegrees.toDouble())
                    val halfW = width / 2f * shownW
                    val halfH = sigH / 2f * shownH
                    val rightPx = centerX * shownW + (halfW * kotlin.math.cos(cornerTurn) - halfH * kotlin.math.sin(cornerTurn)).toFloat()
                    val bottomPx = centerY * shownH + (halfW * kotlin.math.sin(cornerTurn) + halfH * kotlin.math.cos(cornerTurn)).toFloat()
                    val resizeLabel = stringResource(R.string.doc_signature_resize)
                    Box(
                        Modifier
                            .offset { IntOffset((rightPx - handlePx / 2f).roundToInt(), (bottomPx - handlePx / 2f).roundToInt()) }
                            .size(handle)
                            .testTag(SIGNATURE_HANDLE_TAG)
                            .semantics { contentDescription = resizeLabel }
                            .pointerInput(shownW, shownH) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    // The drag along the signature's own width (it may be turned); the opposite corner stays put.
                                    val r = Math.toRadians(turnDegrees.toDouble())
                                    val c = kotlin.math.cos(r).toFloat()
                                    val sn = kotlin.math.sin(r).toFloat()
                                    val along = drag.x * c + drag.y * sn
                                    val newWidth = (width + along / shownW).coerceIn(MIN_WIDTH, MAX_WIDTH)
                                    val dw = (newWidth - width) * shownW / 2f
                                    val dh = (heightFor(newWidth) - heightFor(width)) * shownH / 2f
                                    width = newWidth
                                    centerX += (dw * c - dh * sn) / shownW
                                    centerY += (dw * sn + dh * c) / shownH
                                    clampAll()
                                }
                            }
                            .padding(10.dp)
                            .background(Color(0xFF2FD6A6), CircleShape)
                    )
                }
            }

            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
                Button(
                    enabled = page != null && signature != null,
                    onClick = save
                ) { Text(stringResource(R.string.common_save)) }
            }
        }
    }
}

internal const val SIGNATURE_PAGE_TAG = "signature_page"
internal const val SIGNATURE_HANDLE_TAG = "signature_handle"

/** Where a new signature starts: centre and width as fractions of the page. */
internal const val SIGNATURE_START_X = 0.73f
internal const val SIGNATURE_START_Y = 0.84f
internal const val SIGNATURE_START_WIDTH = 0.34f

/** Whether the signature was moved or resized from where it started (beyond rounding), so closing would lose work. */
internal fun placementChanged(centerX: Float, centerY: Float, width: Float, turnDegrees: Float = 0f): Boolean =
    abs(centerX - SIGNATURE_START_X) > 0.002f ||
        abs(centerY - SIGNATURE_START_Y) > 0.002f ||
        abs(width - SIGNATURE_START_WIDTH) > 0.002f ||
        abs(StampGesture.normalise(turnDegrees)) > 0.5f

/**
 * The saved placement for a signature shown centred at ([centerX], [centerY]), [width] of the page wide and turned
 * [turnDegrees]: the box the renderer turns it in, so the stamped page matches what was shown.
 */
internal fun signaturePlacementFor(
    centerX: Float, centerY: Float, width: Float, turnDegrees: Float,
    signatureW: Int, signatureH: Int, pageW: Int, pageH: Int
): SignaturePlacement {
    val contentW = width * pageW
    val contentH = contentW * signatureH.toFloat() / signatureW.coerceAtLeast(1)
    val box = MarkupGeometry.place(
        PageAnnotation(type = AnnotationType.SIGNATURE, x = 0f, y = 0f, width = 0f, height = 0f),
        centerX, centerY, contentW, contentH, turnDegrees, pageW.toFloat(), pageH.toFloat(), 0.01f
    )
    return SignaturePlacement(box.x, box.y, box.width, box.height, box.rotationDegrees)
}
