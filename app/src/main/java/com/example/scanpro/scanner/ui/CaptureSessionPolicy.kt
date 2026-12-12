package com.example.scanpro.scanner.ui

import androidx.lifecycle.Lifecycle

/**
 * Whether the camera screen's session folder (the pages shot so far) is deleted when the screen leaves composition.
 * Audit A1: the screen also leaves composition when it is only covered (the app lock replacing the whole app after 30 s
 * in the background, a notification or widget destination on top), and its saved page list then pointed at deleted
 * files. Now the files go only when the user chose to leave ([discardRequested]) or its navigation entry is destroyed;
 * anything else is left for the one-day sweep of abandoned sessions ([CacheCleaner]).
 */
internal fun shouldDeleteCaptureSession(
    completed: Boolean,
    changingConfigurations: Boolean,
    discardRequested: Boolean,
    state: Lifecycle.State
): Boolean = !completed && !changingConfigurations && (discardRequested || state == Lifecycle.State.DESTROYED)

/** Audit A2: opening the review unbinds the camera, which fails a shot that is still being taken and loses that page. */
internal fun canOpenReview(capturing: Boolean): Boolean = !capturing

/**
 * Audit F3: after "Scan again" the reader resumes at once, and a code still in view opened its sheet again. The code
 * just closed is ignored for [QR_REPEAT_PAUSE_MS]; a different code, or the same one after the pause, opens as usual.
 */
internal const val QR_REPEAT_PAUSE_MS = 2_000L

internal fun shouldIgnoreRepeatedCode(raw: String, lastRaw: String?, lastClosedAt: Long, now: Long): Boolean =
    lastRaw != null && raw == lastRaw && now - lastClosedAt < QR_REPEAT_PAUSE_MS
