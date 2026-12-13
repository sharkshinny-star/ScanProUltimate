package com.example.scanpro

/** How long a request to open a document waits for the library to list it before the app says it is gone (G3). */
const val OPEN_REQUEST_GRACE_MS = 5_000L

enum class OpenRequestAction { OPEN, WAIT, GIVE_UP }

/**
 * A finished scan asks to open its document before the library has listed it, so a missing document is waited for.
 * A notification for a document that was deleted never turns up, so after the grace period the request is dropped
 * with a message instead of doing nothing.
 */
fun openRequestAction(exists: Boolean, waitedMs: Long): OpenRequestAction = when {
    exists -> OpenRequestAction.OPEN
    waitedMs < OPEN_REQUEST_GRACE_MS -> OpenRequestAction.WAIT
    else -> OpenRequestAction.GIVE_UP
}
