package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.ScanMode

/**
 * When the analyser may auto-capture (moved out of [OpenCvDocumentAnalyzer] so it can be tested frame by frame; M1 of
 * the F399 review). Pure: no Android or OpenCV types, the page signature is handed in.
 *
 * A capture disarms it. It re-arms when the page has left the frame for [LOST_FRAMES] frames, when the outline moved by
 * more than [MOVED] (a different page), or, in Book mode, when [PageTurnDetector] sees a page turned and settled. An
 * armed, steady, ready frame is a candidate once the mode's cooldown has passed; a candidate showing the page just
 * captured ([PageSignature.isSamePage]) is not captured again.
 */
internal class AutoCaptureGate(private val pageTurn: PageTurnDetector = PageTurnDetector()) {
    private var armed = true
    private var lostFrames = 0
    private var capturedQuad: CropQuad? = null
    private var capturedSignature: FloatArray? = null
    private var previousSignature: FloatArray? = null
    private var lastCaptureAt = Long.MIN_VALUE
    private var lastMode: ScanMode? = null
    private var adoptNextFrame = false

    /** What one frame decided. [duplicate]: a candidate that shows the page just captured (the guidance says so). */
    data class Decision(val candidate: Boolean, val duplicate: Boolean, val capture: Boolean)

    /**
     * The user took the page with the shutter (F600). The gate used to hear only of its own captures, so after a manual
     * shot it stayed armed with an old cooldown and no memory of this page, and fired at the same page a moment later.
     * It is now disarmed as after an automatic capture; the page's outline and signature are taken from the next
     * frame that shows one.
     */
    fun noteManualCapture(now: Long) {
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
        adoptNextFrame = false
        armed = true
        capturedQuad = null
        capturedSignature = null
        previousSignature = null
        pageTurn.reset()
    }

    /**
     * One analysed frame. [signature] is computed at most once, and only when needed (Book mode while disarmed, or a
     * candidate). [sharpEnough] is asked only for a candidate that is not a duplicate.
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
        if (adoptNextFrame && quad != null) {
            adoptNextFrame = false
            capturedQuad = quad
            capturedSignature = sig()
            previousSignature = capturedSignature
            if (PageTurnDetector.watchesMode(mode)) pageTurn.onCaptured(now)
        }
        if (!armed) {
            val captured = capturedQuad
            val differentPage = captured != null && quad != null && isReady && averageCornerMovement(captured, quad) > MOVED
            if (lostFrames >= LOST_FRAMES || differentPage) armed = true
            if (PageTurnDetector.watchesMode(mode)) {
                val current = if (quad != null) sig() else null
                val last = capturedSignature
                val from = if (current != null && last != null) PageSignature.distance(current, last) else null
                val prev = previousSignature
                val since = if (current != null && prev != null) PageSignature.distance(current, prev) else null
                previousSignature = current
                if (!armed && pageTurn.update(now, from, since)) armed = true
            }
        }
        val candidate = autoCaptureEnabled && armed && stable && isReady && sinceLastCapture(now) > cooldownMs(mode)
        var duplicate = false
        if (candidate) {
            val current = if (quad != null) sig() else null
            val last = capturedSignature
            duplicate = current != null && last != null && PageSignature.isSamePage(current, last)
        }
        val capture = candidate && !duplicate && sharpEnough()
        if (capture) {
            armed = false
            capturedQuad = quad
            capturedSignature = if (quad != null) sig() else null
            previousSignature = capturedSignature
            if (PageTurnDetector.watchesMode(mode)) pageTurn.onCaptured(now) else pageTurn.reset()
            lastCaptureAt = now
        }
        return Decision(candidate, duplicate, capture)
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
    return (pairs.sumOf { (p1, p2) -> kotlin.math.hypot((p1.x - p2.x).toDouble(), (p1.y - p2.y).toDouble()) } / pairs.size)
        .toFloat()
}
