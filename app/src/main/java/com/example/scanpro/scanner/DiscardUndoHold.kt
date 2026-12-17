package com.example.scanpro.scanner

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the pages of a discarded scan for the whole Undo time, whatever happens to the message that offers Undo (S36).
 * The message used to delete the pages when it went away, so any newer message (a background save finishing, the Google
 * scanner's cancel notice) cut the eight seconds short. Here the deletion is a timer of its own: the pages are held
 * (a claim, so they are neither swept nor listed under "Unsaved scans") until [windowMs] has passed, then deleted.
 * If the app is closed meanwhile the timer stops and the claim goes with it, so the pages come back under "Unsaved scans"
 * as "Not finished" rather than being lost.
 */
internal class DiscardUndoHold(
    private val scope: CoroutineScope,
    private val windowMs: Long,
    /** Deletes the session's folder; runs once the window is over. */
    private val deleteSession: suspend (sessionId: String) -> Unit,
) {
    private val timers = ConcurrentHashMap<String, Job>()

    /** Holds [sessionId] for the window, then deletes it unless [undo] was called. */
    fun hold(sessionId: String) {
        ScanSessionClaims.claim(sessionId, ScanSessionClaims.UNDO)
        timers.remove(sessionId)?.cancel()
        // Undispatched, so the timer is already counting (and its clean-up already armed) when this returns.
        val timer = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                delay(windowMs)
                deleteSession(sessionId)
            } finally {
                // Only this timer's own entry and claim: a newer hold of the same scan keeps both (review batch 3, m4).
                val self = coroutineContext[Job]
                if (self != null && timers.remove(sessionId, self)) ScanSessionClaims.release(sessionId, ScanSessionClaims.UNDO)
            }
        }
        if (timer.isActive) timers[sessionId] = timer
    }

    /** The user took the pages back: nothing is deleted. The caller opens them again. */
    fun undo(sessionId: String) {
        timers.remove(sessionId)?.cancel()
        ScanSessionClaims.release(sessionId, ScanSessionClaims.UNDO)
    }

    /** True while [sessionId] waits out its Undo time. */
    fun isHolding(sessionId: String): Boolean = timers[sessionId]?.isActive == true
}
