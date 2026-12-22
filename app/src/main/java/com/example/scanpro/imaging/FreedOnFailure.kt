package com.example.scanpro.imaging

/** Runs [step] on this picture; when it throws, [free] releases the picture first, so a retry does not start with it still held. */
internal inline fun <T, R> T.freedOnFailure(free: (T) -> Unit, step: (T) -> R): R = try {
    step(this)
} catch (error: Throwable) {
    free(this)
    throw error
}
