package com.example.scanpro.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The locked-folder set as last read from [source] (DataStore), readable without waiting (W6-B, replacing a runBlocking
 * read on every undo save).
 *
 * - The source is the only writer: nothing sets the value directly, so a slower, older emission can never undo a newer
 *   one (R3-m1; before, a direct write after locking a folder could be overwritten by an emission already in flight).
 *   A caller that changed the setting waits for the cache to catch up with [awaitContains].
 * - One collector, started on first use. If the source throws, the last value is kept (never reset to "unknown" or to
 *   an empty set) and the read is tried again after [retryDelayMs]; the first-read latch is released at the first
 *   error too, so waiters get a prompt "unknown" rather than a wait on every save.
 * - [value] is null until the first read has finished; callers treat that as "unknown" (UndoStore then skips its write).
 */
internal class LockedFoldersCache(
    private val source: Flow<Set<String>>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val retryDelayMs: Long = 1_000L
) {
    private val cache = MutableStateFlow<Set<String>?>(null)
    private val firstRead = CountDownLatch(1)
    private val started = AtomicBoolean(false)

    /** The set as last read, or null while still unknown. Starts the collector on first use. */
    val value: StateFlow<Set<String>?>
        get() {
            start()
            return cache.asStateFlow()
        }

    private fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            while (true) {
                try {
                    source.collect { cache.value = it; firstRead.countDown() }
                    return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the last value; a waiter is not held up for the retry.
                    firstRead.countDown()
                    delay(retryDelayMs)
                }
            }
        }
    }

    /** [value]'s content; off the main thread, waits up to [maxWaitMs] for the first read. Null when still unknown. */
    fun valueOrWait(maxWaitMs: Long, onMainThread: Boolean): Set<String>? {
        value.value?.let { return it }
        if (onMainThread) return null
        firstRead.await(maxWaitMs, TimeUnit.MILLISECONDS)
        return cache.value
    }

    /** Waits (at most [maxWaitMs]) until the cache has caught up with a change: [folderKey] is in the set, or is not. */
    suspend fun awaitContains(folderKey: String, present: Boolean, maxWaitMs: Long = 2_000L) {
        start()
        withTimeoutOrNull(maxWaitMs) { cache.first { it != null && it.contains(folderKey) == present } }
    }
}
