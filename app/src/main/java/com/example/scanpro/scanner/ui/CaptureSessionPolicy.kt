package com.example.scanpro.scanner.ui

import android.app.Activity
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.example.scanpro.R
import com.example.scanpro.scanner.ShotTimedOut

/**
 * Whether the camera screen's session folder (the pages shot so far) is deleted when the screen leaves composition.
 * Audit A1: the screen also leaves composition when it is only covered (the app lock replacing the whole app after 30 s
 * in the background, a notification or widget destination on top), and its saved page list then pointed at deleted
 * files. Now the files go only when the user chose to leave ([discardRequested]) or its navigation entry is destroyed;
 * anything else is left for the one-day sweep of abandoned sessions ([CacheCleaner]).
 *
 * Review M1 (2026-12-19): the entry is also DESTROYED when Android destroys the activity without finishing it ("Don't
 * keep activities", or a background activity reclaimed while the process lives); the saved state then restores the page
 * list, so the files must stay. [activityRecreating] is true in that case ([activityDestroyedWithoutFinishing]).
 */
internal fun shouldDeleteCaptureSession(
    completed: Boolean,
    changingConfigurations: Boolean,
    discardRequested: Boolean,
    state: Lifecycle.State,
    activityRecreating: Boolean = false
): Boolean = !completed && !changingConfigurations &&
    (discardRequested || (state == Lifecycle.State.DESTROYED && !activityRecreating))

/**
 * Whether [activity] is being destroyed by the system rather than finished (its saved state will restore the screen).
 * A navigation entry popped while the activity lives gives false: that is a real leave.
 */
internal fun activityDestroyedWithoutFinishing(activity: Activity?): Boolean {
    if (activity == null || activity.isFinishing) return false
    return activity.isDestroyed || (activity as? LifecycleOwner)?.lifecycle?.currentState == Lifecycle.State.DESTROYED
}

/**
 * Review m3: whether a photo that finished after the screen left composition is kept and handed to the next incarnation
 * of the screen (pending late captures). Kept on a turn, and whenever the session folder itself stays (screen only
 * covered, or the activity recreated by the system); dropped once Done handed the pages over or the session is deleted.
 */
internal fun keepShotFinishedAfterDispose(rotating: Boolean, completed: Boolean, sessionDeleted: Boolean): Boolean =
    rotating || (!completed && !sessionDeleted)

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
 * must not show up as a scan meanwhile. They delete the folder themselves once the pages are in, or let go of it when
 * they are not ([com.example.scanpro.work.ImportScanWorker.keepUnsaved]).
 */
internal fun releaseClaimOnDispose(completed: Boolean, changingConfigurations: Boolean, handedToImport: Boolean): Boolean =
    completed && !changingConfigurations && handedToImport

/**
 * An ID card or passport is shot and not yet on its A4 page (both sides: two pages; one side: one page; passport: one to
 * four pages). Done lays it out first: both sides of a card after the copies question ([idCardAsksForCopies]), the
 * others through the preview; then it saves or reviews the page.
 */
internal fun idCardNeedsComposing(isIdCard: Boolean, kind: IdCardKind, composed: Boolean, pageCount: Int, retaking: Boolean): Boolean =
    isIdCard && !composed && !retaking && when (kind) {
        IdCardKind.BOTH_SIDES -> pageCount == 2
        IdCardKind.ONE_SIDE -> pageCount == 1
        IdCardKind.PASSPORT -> pageCount in 1..IdCardKind.PASSPORT_MAX_PAGES
    }

/**
 * Finishing a two-sided ID card asks first whether the pair goes on the page once or twice ([IdCopiesDialog]), then puts
 * the front and the back side by side on one page. Never for one side, a passport or any other mode.
 */
internal fun idCardAsksForCopies(isIdCard: Boolean, kind: IdCardKind, composed: Boolean, pageCount: Int, retaking: Boolean): Boolean =
    kind == IdCardKind.BOTH_SIDES && idCardNeedsComposing(isIdCard, kind, composed, pageCount, retaking)

/** What a finished two-sided ID card does once it is on its page. */
internal enum class IdFinish {
    /** Done: the review, or saving when "Check pages before saving" says so. */
    REVIEW,

    /** The quit dialog's Save: saved at once. */
    SAVE
}

/** How long "Both sides captured" shows before the ID card goes on to the review by itself. */
internal const val ID_AUTO_FINISH_DELAY_MS = 800L

/**
 * U2: whether the shot that was just taken finishes an ID card or passport scan by itself. True in ID mode once the
 * session holds all the pages it takes ([pageLimit]: both sides, the single side, or a passport's four pages), so
 * nobody has to find Done after the last side. A passport with fewer than four pages still waits for Done (it may have
 * just the data page). A retake finishes on its own already and is not asked here. A side whose outline is still being
 * found does not hold this back: finishing waits for it ([CameraScannerScreen]'s finishScan joins the crop jobs).
 */
internal fun idAutoFinish(isIdCard: Boolean, pageCount: Int, pageLimit: Int): Boolean =
    isIdCard && pageLimit > 0 && pageCount >= pageLimit

/** The confirmation under the viewfinder while an ID card or passport finishes by itself. */
internal fun idAutoFinishStatusRes(kind: IdCardKind): Int = when (kind) {
    IdCardKind.BOTH_SIDES -> R.string.ux3_scan_id_both_sides_captured
    IdCardKind.ONE_SIDE -> R.string.ux3_scan_id_captured
    IdCardKind.PASSPORT -> R.string.ux3_scan_passport_captured
}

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

/** What the camera screen does after a photo failed. */
internal data class FailedShotSteps(
    /** Auto-capture may try the page again; if not, it goes off for this scan (the saved setting stays). */
    val rearm: Boolean,
    /** Bind the camera again: CameraX takes one photo at a time, so the next one would queue behind the stuck one. */
    val rebind: Boolean = false,
    /** Flash off for this scan (the saved setting stays). */
    val flashOff: Boolean = false
)

/**
 * The steps after [error]. A photo the camera never answered ([ShotTimedOut]) hangs again with the same flash, so the
 * flash goes off if it could have fired; auto-capture tries once more, but not after a second one in the same scan
 * ([timeoutsBefore] counts the earlier ones).
 */
internal fun stepsAfterFailedShot(error: ImageCaptureException, timeoutsBefore: Int, flashMayFire: Boolean): FailedShotSteps =
    if (error is ShotTimedOut) FailedShotSteps(rearm = timeoutsBefore == 0, rebind = true, flashOff = flashMayFire)
    else FailedShotSteps(rearm = rearmAfterCaptureError(error.imageCaptureError))
