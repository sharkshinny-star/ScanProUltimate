package com.example.scanpro.intelligence

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** How many translations have their language packs open: a pack in use is not to be deleted. */
object LanguagePackUse {
    private val open = MutableStateFlow(0)
    val inUse: StateFlow<Int> = open.asStateFlow()

    /** From here until the returned handle is closed (once; closing it again does nothing) packs are in use. */
    fun begin(): AutoCloseable {
        open.update { it + 1 }
        var ended = false
        return AutoCloseable { if (!ended) { ended = true; open.update { it - 1 } } }
    }
}

/**
 * Tells a slow pack download from one that gets nowhere. The phone's download service waits without end for a connection it
 * likes, and says nothing: a download was seen "running" for over twenty minutes, and every other tool waited for it.
 */
class PackDownloadWatch(private val startedAt: Long, private val stillMs: Long = STILL_MS, private val unseenMs: Long = UNSEEN_MS) {
    private var bytes: Long? = null
    private var movedAt = startedAt

    /** Whether to give up at [now], with [soFar] bytes there; null when the download cannot be seen (not listed, or being unpacked). */
    fun stuck(soFar: Long?, now: Long): Boolean {
        if (soFar != bytes) { bytes = soFar; movedAt = now }
        return now - movedAt >= if (soFar == null) unseenMs else stillMs
    }

    companion object {
        /** Not one more byte for this long: stuck. */
        const val STILL_MS = 90_000L

        /** Nothing known about the download for this long: longer, since unpacking a pack looks the same. */
        const val UNSEEN_MS = 5 * 60_000L
    }
}
