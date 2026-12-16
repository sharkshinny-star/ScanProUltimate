package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.ReviewMode

/**
 * Fast save (R26): whether a scan can be saved from the camera's Done without the review screen, the way Genius Scan
 * saves with one tick and Google's scanner reviews only pages that need it.
 */
object FastSave {
    /**
     * A page needs a look when no outline was found in the photo (the crop is the whole frame, so the review's
     * handles are the only way to cut it out) or the quality check flagged it (blurred, glare, too dark).
     */
    fun needsReview(quad: CropQuad, issues: Set<PageIssue>, outlineGiven: Boolean = false): Boolean =
        (!outlineGiven && quad.isIdentity()) || issues.isNotEmpty()

    /**
     * Indices of the pages that need a look, in page order. [trusted] pages are skipped: a page the app composed
     * itself (both sides of an ID card, F67) fills its frame on purpose and is not a photo to judge.
     */
    fun pagesNeedingReview(
        quads: List<CropQuad>,
        issues: List<Set<PageIssue>>,
        trusted: Set<Int> = emptySet(),
        /**
         * Pages already cut out elsewhere (the Google AI Scanner's): their whole frame is the page, so only the quality
         * check can ask for a look.
         */
        outlineGiven: Set<Int> = emptySet()
    ): List<Int> =
        quads.indices.filter { it !in trusted && needsReview(quads[it], issues.getOrElse(it) { emptySet() }, it in outlineGiven) }

    /** Whether the review opens: always, never, or only when [needing] is not empty. */
    fun shouldReview(mode: ReviewMode, needing: List<Int>): Boolean = when (mode) {
        ReviewMode.ALWAYS -> true
        ReviewMode.NEVER -> false
        ReviewMode.WHEN_NEEDED -> needing.isNotEmpty()
    }

    /**
     * The camera's Done, before any page is looked at: the review opens without a check when the setting says
     * Always, when a saved page is being shot again ([retaking]: the review is where it is confirmed), or when the
     * user left the review to add a page ([returnToReview]: they expect to come back to it).
     */
    fun reviewWithoutChecking(mode: ReviewMode, retaking: Boolean, returnToReview: Boolean): Boolean =
        mode == ReviewMode.ALWAYS || retaking || returnToReview
}

/**
 * The name saved with a reviewed scan: what was [typed] on the review, else the automatic name its Name row showed
 * ([suggested]), so what was seen is what is saved. Null when there is neither: the scan is then named when it is saved.
 */
internal fun reviewedScanName(typed: String, suggested: String?): String? =
    typed.trim().ifBlank { suggested?.trim().orEmpty() }.ifBlank { null }

/**
 * Whether the Google AI Scanner's pages are between "copied in" and "shown in the review or handed on to be saved":
 * a progress screen shows then instead of the ScanAnyTime camera, which those pages never came from.
 */
internal fun googlePagesSettling(fromGoogle: Boolean, settling: Boolean, reviewing: Boolean): Boolean =
    fromGoogle && settling && !reviewing

/**
 * Whether Back on the review returns to the ScanAnyTime camera. It does not when there is no camera to go back to (no
 * permission) or when every page came from the Google AI Scanner and none was shot here: that camera was never open, so
 * landing in it read as a different scanner taking over. Back then asks whether to discard the pages instead.
 */
internal fun reviewBackOpensCamera(cameraAllowed: Boolean, fromGoogle: Boolean, onlyGooglePages: Boolean): Boolean =
    cameraAllowed && !(fromGoogle && onlyGooglePages)

/**
 * Whether Back is held while pages are being copied in. The Google AI Scanner's pages exist only in that scanner's
 * own files, which the app keeps no other reference to: leaving mid-copy dropped the scan without a word. Photos
 * another app shared are still in that app, so Back may leave as before.
 */
internal fun backWaitsForIncomingCopy(copying: Boolean, fromGoogle: Boolean): Boolean = copying && fromGoogle
