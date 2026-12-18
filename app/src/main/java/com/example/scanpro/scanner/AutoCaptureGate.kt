package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.ScanMode
import kotlin.math.hypot

/**
 * When the analyser may auto-capture (moved out of [OpenCvDocumentAnalyzer] so it can be tested frame by frame; M1 of
 * the F399 review). Pure: no Android or OpenCV types, the page signature is handed in.
 *
 * A capture disarms it. It re-arms when the page has left the frame for [LOST_FRAMES] frames, when the outline moved by
 * more than [MOVED] (a different page), or, in every mode, when [PageTurnDetector] sees the page's content change and
 * settle (a page swapped in place, or a book page turned). An armed, steady, ready frame is a candidate once the mode's
 * cooldown has passed; a candidate showing the page just captured ([PageSignature.isSamePage]) is not captured again.
 *
 * B7 (owner's decision, 2026-12-12): outside Book mode, a page that has been gone from the frame for [LOST_FRAMES]
 * frames also forgets the captured signature. A sheet lifted away and the next sheet of a stack of the same printed form
 * look alike, and the gate cannot tell a sheet put back from the next one, so the next sheet is now taken rather than
 * refused as "same page" for ever. A page that never left the frame and did not change is still never taken twice.
 * Book mode keeps the signature across a gap: book spreads always differ, and a hand resting over the book for a moment
 * must not lead to the same spread twice.
 */
internal class AutoCaptureGate(
    private val pageTurn: PageTurnDetector = PageTurnDetector(),
    /** The 3-2-1 before a shot; null (the default, and in most tests) takes the shot on the first candidate. */
    private val countdown: AutoCountdown? = null,
) {
    private var armed = true
    private var lostFrames = 0
    private var capturedQuad: CropQuad? = null
    private var capturedSignature: FloatArray? = null
    private var previousSignature: FloatArray? = null
    private var lastCaptureAt = Long.MIN_VALUE
    private var lastMode: ScanMode? = null
    private var adoptNextFrame = false

    /** What one frame decided. [duplicate]: a candidate that shows the page just captured (the guidance says so). */
    data class Decision(
        val candidate: Boolean,
        val duplicate: Boolean,
        val capture: Boolean,
        val countdown: AutoCountdown.State = AutoCountdown.IDLE,
    )

    /**
     * The user took the page with the shutter (F602). The gate used to hear only of its own captures, so after a manual
     * shot it stayed armed with an old cooldown and no memory of this page, and fired at the same page a moment later.
     * It is now disarmed as after an automatic capture; the page's outline and signature are taken from the next
     * frame that shows one.
     */
    fun noteManualCapture(now: Long) {
        countdown?.reset()
        armed = false
        capturedQuad = null
        capturedSignature = null
        previousSignature = null
        adoptNextFrame = true
        lastCaptureAt = now
        pageTurn.reset()
    }

    /** A shot failed or was retaken: the same page may trigger again, and no turn is being watched. */
    fun rearm() {
        countdown?.reset()
        adoptNextFrame = false
        armed = true
        capturedQuad = null
        capturedSignature = null
        previousSignature = null
        pageTurn.reset()
    }

    /**
     * One analysed frame. [signature] is computed at most once, and only when needed (while disarmed, or a
     * candidate). [sharpEnough] is asked only for a candidate that is not a duplicate. [fitsGuide] is false in ID card
     * mode while the card or page outline does not fit the guide (see [idGuideAllowsCapture]): no candidate then, however
     * steady the outline; every other mode passes true.
     */
    fun onFrame(
        now: Long,
        mode: ScanMode,
        quad: CropQuad?,
        isReady: Boolean,
        stable: Boolean,
        autoCaptureEnabled: Boolean,
        signature: () -> FloatArray?,
        sharpEnough: () -> Boolean,
        fitsGuide: Boolean = true,
    ): Decision {
        // M2: a mode change forgets the turn being watched; the old spread says nothing about the new mode.
        if (mode != lastMode) {
            if (lastMode != null) {
                pageTurn.reset()
                previousSignature = null
            }
            lastMode = mode
        }
        var sig: FloatArray? = null
        var sigDone = false
        fun sig(): FloatArray? {
            if (!sigDone) { sig = signature(); sigDone = true }
            return sig
        }

        lostFrames = if (quad != null) 0 else lostFrames + 1
        // A manual shot's page that left before a frame showed it: the next page in view is a new sheet, not that one.
        if (lostFrames >= LOST_FRAMES) adoptNextFrame = false
        if (adoptNextFrame && quad != null) {
            adoptNextFrame = false
            capturedQuad = quad
            capturedSignature = sig()
            previousSignature = capturedSignature
            pageTurn.onCaptured(now)
        }
        // B7: the page has gone; whatever comes next is a new sheet, even one that looks like the last.
        if (lostFrames >= LOST_FRAMES && !keepsSignatureAcrossGaps(mode)) capturedSignature = null
        if (!armed) {
            val captured = capturedQuad
            val differentPage = captured != null && quad != null && isReady && averageCornerMovement(captured, quad) > MOVED
            if (lostFrames >= LOST_FRAMES || differentPage) armed = true
            // Every mode (B7). Signature work while disarmed: one 32 x 32 resize of the page area per analysed frame,
            // which only Book mode paid before.
            val current = if (quad != null) sig() else null
            val last = capturedSignature
            val from = if (current != null && last != null) PageSignature.distance(current, last) else null
            val prev = previousSignature
            val since = if (current != null && prev != null) PageSignature.distance(current, prev) else null
            previousSignature = current
            if (!armed && pageTurn.update(now, from, since)) armed = true
        }
        val candidate = autoCaptureEnabled && armed && stable && isReady && fitsGuide && sinceLastCapture(now) > cooldownMs(mode)
        var duplicate = false
        if (candidate) {
            val current = if (quad != null) sig() else null
            val last = capturedSignature
            duplicate = current != null && last != null && PageSignature.isSamePage(current, last)
        }
        // With a countdown, a ready frame (a candidate that is not a duplicate) counts; any other frame cancels it. The
        // shot is taken when the count is complete and the frame is sharp (a blurred one waits at "1", as before).
        val count = countdown?.update(now, candidate && !duplicate)
        val capture = candidate && !duplicate && (count == null || count.complete) && sharpEnough()
        if (capture) {
            countdown?.reset()
            armed = false
            capturedQuad = quad
            capturedSignature = if (quad != null) sig() else null
            previousSignature = capturedSignature
            pageTurn.onCaptured(now)
            lastCaptureAt = now
        }
        return Decision(candidate, duplicate, capture, if (capture) AutoCountdown.IDLE else count ?: AutoCountdown.IDLE)
    }

    private fun sinceLastCapture(now: Long) = if (lastCaptureAt == Long.MIN_VALUE) Long.MAX_VALUE else now - lastCaptureAt

    companion object {
        const val LOST_FRAMES = 8
        const val MOVED = 0.12f

        /**
         * The least time between two automatic captures in [mode] (R174). Book mode, where pages follow each other
         * in a steady rhythm and a page turn already has its own settle time ([PageTurnDetector]), is quicker; every
         * other mode keeps the 2.2 s that stops a page being taken twice as it is lifted away.
         */
        fun cooldownMs(mode: ScanMode): Long = if (mode == ScanMode.BOOK) BOOK_COOLDOWN_MS else COOLDOWN_MS

        /**
         * Whether the captured signature outlives the page leaving the frame (B7). Only in Book mode, where a gap is
         * a hand over the book rather than a sheet taken off a stack.
         */
        fun keepsSignatureAcrossGaps(mode: ScanMode): Boolean = mode == ScanMode.BOOK

        const val COOLDOWN_MS = 2200L
        const val BOOK_COOLDOWN_MS = 1200L
    }
}

/** The mean distance the four corners moved, in the 0..1 frame space. */
internal fun averageCornerMovement(a: CropQuad, b: CropQuad): Float {
    val pairs = listOf(
        a.topLeft to b.topLeft,
        a.topRight to b.topRight,
        a.bottomRight to b.bottomRight,
        a.bottomLeft to b.bottomLeft,
    )
    return (pairs.sumOf { (p1, p2) -> hypot((p1.x - p2.x).toDouble(), (p1.y - p2.y).toDouble()) } / pairs.size)
        .toFloat()
}

/**
 * Where the ID card guide lies in the camera view: what [idCardCrop] needs besides the analysed frame's size. The camera
 * screen hands it to the analyser, which cannot see the view.
 */
internal data class IdGuideSpec(
    val viewWidth: Float,
    val viewHeight: Float,
    val density: Float,
    val heightRatio: Float,
    val aboveShare: Float
)

/**
 * ID card mode's part of the auto-capture rule: the card or page outline [quad] (0..1 of the analysed frame) must fit
 * the guide ([IdCardOutline.fits]: inside it or within a small margin, covering most of it). The steadiness gate then
 * decides whether it holds still, as in Document mode. Other modes need no guide and always pass; without a measured
 * view, an outline or a guide in ID card mode nothing fits, so nothing is taken.
 */
internal fun idGuideAllowsCapture(
    mode: ScanMode,
    spec: IdGuideSpec?,
    frameWidth: Int,
    frameHeight: Int,
    quad: CropQuad?
): Boolean {
    if (mode != ScanMode.ID_CARD) return true
    if (spec == null || quad == null) return false
    val guide = com.example.scanpro.scanner.ui.idCardCrop(
        spec.viewWidth, spec.viewHeight, frameWidth, frameHeight, spec.density, spec.heightRatio, spec.aboveShare
    ) ?: return false
    return IdCardOutline.fits(guide, quad)
}
