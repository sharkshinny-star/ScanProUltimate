package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.CameraScannerScreen
import com.example.scanpro.model.CropQuad
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import android.media.MediaActionSound
import androidx.camera.core.CameraInfo
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.PreviewView
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.OpenCvRuntime
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * T71: what the camera does around the shutter to get a sharper, better-lit page. The decisions live here, away from
 * CameraX, so they can be tested; [CameraScannerScreen] carries them out. None of it was measured on a phone.
 */

/** Focus and metering on the page itself just before the shutter, instead of wherever continuous focus settled. */
internal object PreShutterFocus {
    /** The longest the shutter waits for focus to report; past it the photo is taken anyway. */
    const val TIMEOUT_MS = 700L

    /** A focus on about the same spot this recent is still good: auto-capture shots in a row do not wait each time. */
    const val REUSE_MS = 1_500L

    /** "About the same spot": the page centre moved less than this share of the frame. */
    const val SAME_SPOT = 0.08f

    /** How long the camera keeps the page's focus and exposure before it goes back to continuous focus. */
    const val HOLD_SECONDS = 3L

    /**
     * The page's centre in 0..1 frame coordinates: where its diagonals cross, which is the middle of the page itself
     * even when it is seen at an angle (the mean of the corners drifts towards the near edge). Falls back to that mean
     * for an outline whose diagonals do not cross inside it.
     */
    fun pageCentre(quad: CropQuad): Pair<Float, Float> {
        val (ax, ay) = quad.topLeft.x to quad.topLeft.y
        val (bx, by) = quad.bottomRight.x to quad.bottomRight.y
        val (cx, cy) = quad.topRight.x to quad.topRight.y
        val (dx, dy) = quad.bottomLeft.x to quad.bottomLeft.y
        val meanX = (ax + bx + cx + dx) / 4f
        val meanY = (ay + by + cy + dy) / 4f
        // Diagonals A→B and C→D: A + t(B − A) = C + u(D − C).
        val rx = bx - ax; val ry = by - ay
        val sx = dx - cx; val sy = dy - cy
        val cross = rx * sy - ry * sx
        if (abs(cross) < 1e-6f) return meanX.coerceIn(0f, 1f) to meanY.coerceIn(0f, 1f)
        val t = ((cx - ax) * sy - (cy - ay) * sx) / cross
        val u = ((cx - ax) * ry - (cy - ay) * rx) / cross
        if (t !in 0f..1f || u !in 0f..1f) return meanX.coerceIn(0f, 1f) to meanY.coerceIn(0f, 1f)
        return (ax + t * rx).coerceIn(0f, 1f) to (ay + t * ry).coerceIn(0f, 1f)
    }

    /**
     * [point] (0..1 of a [frameWidth] × [frameHeight] analysis frame) in the coordinates of a preview view of
     * [viewWidth] × [viewHeight] that shows the frame whole and centred (FIT_CENTER, as the outline overlay draws it),
     * or null for an empty view or frame.
     */
    fun toView(point: Pair<Float, Float>, frameWidth: Int, frameHeight: Int, viewWidth: Float, viewHeight: Float): Pair<Float, Float>? {
        if (frameWidth <= 0 || frameHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) return null
        val scale = minOf(viewWidth / frameWidth, viewHeight / frameHeight)
        val left = (viewWidth - frameWidth * scale) / 2f
        val top = (viewHeight - frameHeight * scale) / 2f
        return left + point.first * frameWidth * scale to top + point.second * frameHeight * scale
    }

    /** A focus that finished: where (0..1 of the frame), when, and whether the camera reported it sharp. */
    data class Done(val x: Float, val y: Float, val atMs: Long, val focused: Boolean)

    /** Whether to focus on [centre] before a shutter at [nowMs], given the [last] pre-shutter focus. */
    fun needed(last: Done?, centre: Pair<Float, Float>, nowMs: Long): Boolean {
        if (last == null || !last.focused) return true
        if (nowMs - last.atMs > REUSE_MS || nowMs < last.atMs) return true
        return hypot(centre.first - last.x, centre.second - last.y) >= SAME_SPOT
    }
}

/**
 * Best of a short burst for hand shake: when the first photo came out blurred, up to [MAX_EXTRA] more are taken while
 * the phone is still held, within [BUDGET_MS] of the first, and the sharpest is kept (variance of the Laplacian on the
 * page, [PageQuality.sharpness]). A sharp first photo costs nothing extra.
 */
internal object SharpestOfBurst {
    const val MAX_EXTRA = 2

    /** From the first photo being saved to the last extra one starting. */
    const val BUDGET_MS = 1_500L

    /**
     * Whether to take one more photo: the first was [firstBlurry], [extrasTaken] were already taken, [elapsedMs] have
     * passed since the first was saved, and the last photo took [lastShotMs] (so one more still fits the budget). With
     * a flash that may fire ([flashMayFire]) no burst is taken: several flashes in a row would startle and be no sharper.
     * Nor where the law asks for a shutter sound on every photo ([soundRequired], e.g. Japan and Korea): one page must
     * make one sound (T54-16), so the page keeps its single photo there.
     */
    fun takeAnother(firstBlurry: Boolean, extrasTaken: Int, elapsedMs: Long, lastShotMs: Long, flashMayFire: Boolean, soundRequired: Boolean = false): Boolean =
        firstBlurry && !flashMayFire && !soundRequired && extrasTaken < MAX_EXTRA && elapsedMs + lastShotMs <= BUDGET_MS

    /** Index of the sharpest of [scores]; the earliest wins a tie, and the first photo is kept when none could be scored. */
    /**
     * Whether the first photo calls for a sharper one: it is blurred, or it could not be read at all (R177: an
     * unreadable photo is not a sharp one, so the burst gets another chance at a good page).
     */
    fun needsSharper(score: Double?): Boolean = score == null || score < PageQuality.BLUR_LIMIT

    fun sharpest(scores: List<Double?>): Int {
        var best = 0
        var bestScore = scores.firstOrNull() ?: Double.NEGATIVE_INFINITY
        for (i in 1 until scores.size) {
            val score = scores[i] ?: continue
            if (score > bestScore) { best = i; bestScore = score }
        }
        return best
    }
}

/**
 * Exposure for dark rooms: while the page stays too dark, the exposure compensation goes up one EV at a time, at most
 * [MAX_EV], and comes back down once the scene is bright again. It leaves the exposure alone once the user moved the
 * slider, while the torch is on, and on cameras without compensation. The torch hint ("Too dark · tap for flash") stays
 * as it is; this only helps before the user reaches for it.
 */
internal class DarkRoomExposure(
    /** Index steps per EV (1 / the camera's compensation step); at least 1. */
    stepsPerEv: Int,
    private val min: Int,
    private val max: Int,
) {
    private val evStep = stepsPerEv.coerceAtLeast(1)
    private val ceiling = minOf(max, (MAX_EV * evStep).roundToInt())
    private var darkSinceMs: Long? = null
    private var brightSinceMs: Long? = null
    private var lastChangeMs = Long.MIN_VALUE / 2

    /** The compensation this class set (0 = none): what it may take back. */
    var raised: Int = 0
        private set

    /**
     * The new compensation index for a frame of page [brightness] at [nowMs], or null to leave [current] as it is.
     * [userSet]: the user chose an exposure by hand; [torchOn]: the torch already lights the page.
     */
    fun update(brightness: Double, nowMs: Long, current: Int, userSet: Boolean, torchOn: Boolean): Int? {
        if (userSet || min >= max) { darkSinceMs = null; brightSinceMs = null; return null }
        val dark = brightness < PageQuality.DARK_LIMIT && !torchOn
        val bright = brightness > BRIGHT_AGAIN || (torchOn && raised > 0)
        darkSinceMs = if (dark) darkSinceMs ?: nowMs else null
        brightSinceMs = if (bright) brightSinceMs ?: nowMs else null
        if (nowMs - lastChangeMs < SETTLE_MS) return null
        val darkFor = darkSinceMs?.let { nowMs - it } ?: -1
        val brightFor = brightSinceMs?.let { nowMs - it } ?: -1
        return when {
            darkFor >= HOLD_MS && current < ceiling -> step(current, (current + evStep).coerceAtMost(ceiling), nowMs)
            brightFor >= HOLD_MS && raised > 0 -> step(current, (current - minOf(evStep, raised)).coerceAtLeast(min), nowMs)
            else -> null
        }
    }

    /** The camera was bound again: its exposure was reset, so nothing this class set is left to take back. */
    fun reset() {
        raised = 0; darkSinceMs = null; brightSinceMs = null; lastChangeMs = Long.MIN_VALUE / 2
    }

    private fun step(current: Int, next: Int, nowMs: Long): Int? {
        if (next == current) return null
        raised = (raised + next - current).coerceAtLeast(0)
        lastChangeMs = nowMs
        darkSinceMs = null
        brightSinceMs = null
        return next
    }

    companion object {
        /** The most it raises the exposure: more makes the sensor's noise the problem instead. */
        const val MAX_EV = 2.0
        /** The page must stay dark (or bright) this long before a step: one dark frame (a hand passing) is not a room. */
        const val HOLD_MS = 600L
        /** After a step, frames this soon still show the old exposure while the camera settles. */
        const val SETTLE_MS = 700L
        /** Mean grey level of the page above which a raised exposure is taken back, a step at a time. */
        const val BRIGHT_AGAIN = 150.0

        /** Index steps per EV for a compensation step of [numerator]/[denominator] EV (CameraX's Rational). */
        fun stepsPerEv(numerator: Int, denominator: Int): Int =
            if (numerator <= 0 || denominator <= 0) 1 else (denominator.toDouble() / numerator).roundToInt().coerceAtLeast(1)
    }
}

/**
 * The longest a photo may take. CameraX's own limits add up to about 7 s, plus a slow HD photo; but where it uses the
 * torch as the flash, 1.7.0 waits without end for a camera that never confirms the torch, and the scanner froze.
 */
internal const val SHOT_TIMEOUT_MS = 20_000L

/** The camera neither saved the photo nor reported an error within [SHOT_TIMEOUT_MS]. */
internal class ShotTimedOut : ImageCaptureException(androidx.camera.core.ImageCapture.ERROR_CAPTURE_FAILED, "No answer from the camera", null)

/**
 * Waits for the photo that [shoot] starts: null once it is saved into [file], the error it reports, or [ShotTimedOut]
 * after [SHOT_TIMEOUT_MS] (also inside NonCancellable). An answer that comes later is ignored and its file deleted: the
 * page was already reported as not captured.
 */
internal suspend fun awaitShot(
    file: java.io.File,
    shoot: (answer: (ImageCaptureException?) -> Unit) -> Unit,
): ImageCaptureException? {
    var error: ImageCaptureException? = null
    val answered = withTimeoutOrNull(SHOT_TIMEOUT_MS) {
        suspendCancellableCoroutine { done ->
            shoot { result ->
                if (done.isActive) {
                    error = result
                    done.resumeWith(Result.success(true))
                } else if (done.isCancelled) {
                    file.delete()
                }
            }
        }
    }
    return if (answered == null) ShotTimedOut() else error
}

// ------------------------------------------------------------------ CameraX side (not unit-tested; see PHONE_PASS)

/** One photo into [file]: null when it was saved, [ShotTimedOut] when the camera never answered, else the capture error. */
internal suspend fun androidx.camera.core.ImageCapture.shootInto(
    file: java.io.File,
    executor: Executor,
    /** The camera is taking the photo now, which can be a second after the shutter was pressed (F1013). */
    onTaking: () -> Unit = {},
): ImageCaptureException? = awaitShot(file) { answer ->
    takePicture(
        androidx.camera.core.ImageCapture.OutputFileOptions.Builder(file).build(),
        executor,
        object : androidx.camera.core.ImageCapture.OnImageSavedCallback {
            override fun onCaptureStarted() = onTaking()

            override fun onImageSaved(outputFileResults: androidx.camera.core.ImageCapture.OutputFileResults) = answer(null)

            override fun onError(exception: ImageCaptureException) = answer(exception)
        }
    )
}

/** Focus and metering on [viewX], [viewY] of [view]; whether focus succeeded, or null when it did not report within [PreShutterFocus.TIMEOUT_MS]. */
internal suspend fun androidx.camera.core.CameraControl.focusBeforeShutter(
    view: PreviewView,
    viewX: Float,
    viewY: Float,
    executor: Executor,
): Boolean? {
    val point = view.meteringPointFactory.createPoint(viewX, viewY)
    val action = FocusMeteringAction.Builder(
        point,
        FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
    ).setAutoCancelDuration(PreShutterFocus.HOLD_SECONDS, TimeUnit.SECONDS).build()
    val future = runCatching { startFocusAndMetering(action) }.getOrNull() ?: return null
    return withTimeoutOrNull(PreShutterFocus.TIMEOUT_MS) {
        suspendCancellableCoroutine { done ->
            future.addListener({
                // A focus cancelled by a newer one (or a closed camera) fails the future: treat it as not focused.
                if (done.isActive) done.resumeWith(Result.success(runCatching { future.get().isFocusSuccessful }.getOrDefault(false)))
            }, executor)
        }
    }
}

/**
 * [PageQuality.capturedSharpness] of the photo in [file] on [page] (the Laplacian, with a page of crisp strokes counted
 * as sharp enough), or null when it cannot be read.
 */
internal suspend fun photoSharpness(file: java.io.File, page: CropQuad?): Double? =
    withContext(Dispatchers.Default) {
        runCatching {
            check(OpenCvRuntime.ensureLoaded())
            val bitmap = ImageProcessor.decodeOrientedScaled(file.absolutePath, 1800) ?: return@runCatching null
            val rgba = Mat()
            val gray = Mat()
            try {
                Utils.bitmapToMat(bitmap, rgba)
                Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                PageQuality.capturedSharpness(gray, page)
            } finally {
                rgba.release(); gray.release(); bitmap.recycle()
            }
        }.getOrNull()
    }

/**
 * The shutter sound where the law asks for one (CameraX's [androidx.camera.core.CameraInfo.mustPlayShutterSound]: Japan,
 * Korea and a few others). ScanPro is silent everywhere else, as before; there, one click per page (T54-16), and the
 * burst is off ([SharpestOfBurst.takeAnother]), so every photo taken has made its sound.
 */
internal class RegionalShutterSound {
    val required: Boolean = runCatching { CameraInfo.mustPlayShutterSound() }.getOrDefault(false)
    private val sound: MediaActionSound? = if (!required) null else runCatching {
        MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }
    }.getOrNull()

    /** One click, only where it is required. */
    fun play() {
        runCatching { sound?.play(MediaActionSound.SHUTTER_CLICK) }
    }

    fun release() {
        runCatching { sound?.release() }
    }
}

/**
 * T78: [quad] with its top and bottom edges bent as the text lines of the photo in [file] show, when the page is
 * clearly curved (a book page, a bent receipt); otherwise [quad] unchanged. Read on a copy of at most 1,600 px.
 */
internal suspend fun proposedCurve(file: java.io.File, quad: CropQuad): CropQuad =
    withContext(Dispatchers.Default) {
        runCatching {
            check(OpenCvRuntime.ensureLoaded())
            val bitmap = ImageProcessor.decodeOrientedScaled(file.absolutePath, 1600) ?: return@runCatching quad
            try {
                ImageProcessor.proposeCurve(bitmap, quad)
            } finally {
                bitmap.recycle()
            }
        }.getOrDefault(quad)
    }
