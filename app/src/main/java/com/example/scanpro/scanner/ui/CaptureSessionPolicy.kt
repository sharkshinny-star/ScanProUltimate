package com.example.scanpro.scanner.ui

import androidx.camera.core.ImageCapture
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

/**
 * Whether the screen lets go of its hold on the session folder ([com.example.scanpro.scanner.ScanSessionClaims.SCREEN])
 * when it leaves composition. After Done the photos are handed to the saving work, which holds the folder itself
 * (hand-over claim taken when the work is queued, then the pending-import marker); the screen's hold used to stay until
 * the process died, so a scan whose save failed was missing from "Unsaved scans". Not on a screen turn (the next
 * incarnation claims again), and not for Add page, a retake or pages handed to a tool ([handedToImport] false): those
 * clean the folder up themselves and must not show up as a scan meanwhile.
 */
internal fun releaseClaimOnDispose(completed: Boolean, changingConfigurations: Boolean, handedToImport: Boolean): Boolean =
    completed && !changingConfigurations && handedToImport

/** Both sides of an ID card are shot and still two pages: Done must put them on one page before saving or reviewing. */
internal fun idCardNeedsComposing(isIdCard: Boolean, bothSides: Boolean, composed: Boolean, pageCount: Int, retaking: Boolean): Boolean =
    isIdCard && bothSides && !composed && pageCount == 2 && !retaking

/** How the quit dialog's "Save n pages" saves. */
internal enum class QuitSaveRoute {
    /** Save the pages as they are. */
    SAVE_NOW,

    /** Run Done's preparation first (compose the ID card, wait for the crops), then save. */
    FINISH_FIRST
}

/**
 * The quit dialog's Save used to skip what Done does for an ID card: both sides were saved as two pages, and a side shot
 * a moment ago went in before its crop was found.
 */
internal fun quitSaveRoute(needsComposing: Boolean, idCropsPending: Boolean): QuitSaveRoute =
    if (needsComposing || idCropsPending) QuitSaveRoute.FINISH_FIRST else QuitSaveRoute.SAVE_NOW

/**
 * Audit (2026-12-17): after a failed write ([ImageCapture.ERROR_FILE_IO], usually a full phone) the analyser was armed
 * again and, with the page steady in view, fired again and again. Any other failure is a one-off and re-arms as before.
 */
internal fun rearmAfterCaptureError(errorCode: Int): Boolean = errorCode != ImageCapture.ERROR_FILE_IO
