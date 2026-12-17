package com.example.scanpro.feature.document

/**
 * W2-I: Share as PDF right after a scan is saved. The text of a new scan is read in the background; the PDF made by
 * then has no text layer, and one made a few seconds later is searchable. So a Share tapped while the text is still
 * being read waits for it, up to [SHARE_TEXT_WAIT_MS], then shares the PDF as it is. These functions are the rules, apart
 * from any screen, so they can be tested.
 */
internal const val SHARE_TEXT_WAIT_MS = 10_000L

/** What a tap on Share as PDF does. */
internal enum class ShareMove {
    /** Share the PDF now: the text is done, or no text is coming. */
    SHARE,
    /** Show "Adding text…" and share when the text is ready (or after [SHARE_TEXT_WAIT_MS], or "Share now"). */
    WAIT
}

/** The first move: wait only when the text worker is running or still pending ([textUnfinished]); otherwise share at once. */
internal fun shareMoveOnTap(textUnfinished: Boolean): ShareMove = if (textUnfinished) ShareMove.WAIT else ShareMove.SHARE

/**
 * Whether the share that is waiting should go ahead now: the text is ready (the PDF then has it), [shareNowChosen], or
 * [waitedMs] reached [SHARE_TEXT_WAIT_MS] (the PDF as it is now).
 */
internal fun shareReady(textUnfinished: Boolean, waitedMs: Long, shareNowChosen: Boolean): Boolean =
    shareNowChosen || !textUnfinished || waitedMs >= SHARE_TEXT_WAIT_MS

/**
 * Whether a saved scan's text is still to come: the worker is [reading] it, or it is [pending] (saved, not read yet),
 * unless a run has ended without finishing ([runEnded]: pages it could not read are left for a retry that may be a long
 * way off, and nobody should wait for that).
 */
internal fun textUnfinished(reading: Boolean, pending: Boolean, runEnded: Boolean): Boolean = reading || (pending && !runEnded)
