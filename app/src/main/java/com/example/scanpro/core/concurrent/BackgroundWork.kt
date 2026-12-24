package com.example.scanpro.core.concurrent

import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import com.example.scanpro.core.util.DeviceMemory
import java.io.Closeable

/**
 * Where the app's heavy, non-urgent work runs. `Dispatchers.IO` hands out up to 64 threads at the same priority as the
 * thread that draws the screen, so a burst of thumbnails or a long merge competes with the frames for the processor.
 * These pools are small and run below the UI thread's priority (Linux nice 9): when the UI thread or the render thread
 * needs a core they step aside. Idle threads end after half a minute.
 *
 * Nice 9, not lower (F308): Android moves a thread with nice 10 or more (Java priorities 1 to 4) into its background
 * scheduling group, which phone makers tune for battery (little cores, capped clock speed, low disk priority). PDF tools
 * and thumbnails ran there and were slow while the person watched a progress card or a grid filling in. Nice 9 keeps
 * them in the app's foreground group at the lowest priority there; image loaders such as Glide use the same value.
 */
object BackgroundWork {
    /** Page and file thumbnails: two threads. A queued request whose screen has gone is dropped before it starts. */
    val thumbnails: CoroutineDispatcher by lazy { pool("scanpro-thumbs", threads = 2) }

    /**
     * PDF and image tool jobs: all but one core (two to four threads), so one tool never takes every core. Two on a
     * low-memory phone (OEM row 8), where four full-page images held at once could get the app killed.
     */
    val tools: CoroutineDispatcher by lazy { pool("scanpro-tools", threads = toolThreads()) }

    internal fun toolThreads(
        cores: Int = Runtime.getRuntime().availableProcessors(),
        lowMemory: Boolean = DeviceMemory.isLow
    ): Int = if (lowMemory) 2 else (cores - 1).coerceIn(2, 4)

    /**
     * Live edit previews (adjustment sliders, filter strips): one thread, so a slow slider drag queues its renders
     * instead of running several full page renders at once against the UI thread; a queued render whose request was
     * replaced is dropped before it starts.
     */
    val previews: CoroutineDispatcher by lazy { pool("scanpro-preview", threads = 1) }

    /**
     * The review's big preview of the page being edited: its own thread, so the filter strip's six renders (a second or
     * more after each slider stop) never hold a slider drag's next picture back, which looked like a slider that did nothing.
     */
    val livePreview: CoroutineDispatcher by lazy { pool("scanpro-live-preview", threads = 1) }

    /**
     * The pages of the PDF being read: their own thread, so the first page of a PDF just opened does not wait behind the
     * file thumbnails of the list it was tapped in, which cannot be stopped once begun. One is enough: a PDF draws one
     * page at a time.
     */
    val viewerPages: CoroutineDispatcher by lazy { pool("scanpro-viewer", threads = 1) }

    private val closer: ExecutorCoroutineDispatcher by lazy { pool("scanpro-close", threads = 1) }

    /**
     * Closes [closeable] on a background thread. Closing a PDF preview waits for a page being drawn, and a raw
     * `Thread {}` per close started a new thread each time; one queue serves them all and never blocks the caller.
     */
    fun closeInBackground(closeable: Closeable) {
        closer.executor.execute { runCatching { closeable.close() } }
    }

    /** Nice 9: below the UI thread (nice 0 or less), one step above Android's background group (nice 10). */
    internal const val WORKER_PRIORITY = Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE

    internal fun pool(name: String, threads: Int): ExecutorCoroutineDispatcher {
        val count = AtomicInteger()
        val executor = ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, LinkedBlockingQueue()) { task ->
            Thread({
                // Set from inside the thread: Process.setThreadPriority applies to the calling thread. A plain JVM (unit
                // tests) has no Android scheduler and refuses the call; the work runs all the same.
                runCatching { Process.setThreadPriority(WORKER_PRIORITY) }
                task.run()
            }, "$name-${count.incrementAndGet()}").apply { isDaemon = true }
        }
        executor.allowCoreThreadTimeOut(true)
        return executor.asCoroutineDispatcher()
    }
}
