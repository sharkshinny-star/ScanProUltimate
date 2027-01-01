package com.example.scanpro.core.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/**
 * Whether this phone has little memory (OEM row 8, F532): Android's own low-RAM flag, 3 GB of RAM or less, or, on
 * Android 7 (where pictures live in the app's Java heap rather than native memory), a heap class of 192 MB or less.
 * Classified once when the app starts; image work reads [isLow] to keep its largest copies smaller on such phones:
 * HD photos keep the standard page size ([com.example.scanpro.imaging.ImageProcessor.renderLimit]) and at most two
 * tool jobs run at once ([com.example.scanpro.core.concurrent.BackgroundWork.tools]). Standard scans on these phones
 * are unchanged, and nothing changes on phones with more memory.
 */
object DeviceMemory {
    /** A phone sold as "3 GB" reports about 2.7 to 2.9 GB in total; a "4 GB" one about 3.6 to 3.8 GB. */
    internal const val LOW_RAM_BYTES = 3_300_000_000L

    /** The largest Java heap class (MB) still treated as low on Android 7, where bitmaps count against it. */
    internal const val LOW_HEAP_CLASS_MB = 192

    @Volatile
    var isLow: Boolean = false
        private set

    /** Total RAM in MB as read at start, for the diagnostics report; 0 when unknown. */
    @Volatile
    var totalRamMb: Long = 0L
        private set

    fun init(context: Context) {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val info = ActivityManager.MemoryInfo()
        runCatching { manager.getMemoryInfo(info) }
        totalRamMb = info.totalMem / (1024 * 1024)
        isLow = classify(
            totalRamBytes = info.totalMem,
            lowRamDevice = runCatching { manager.isLowRamDevice }.getOrDefault(false),
            sdk = Build.VERSION.SDK_INT,
            heapClassMb = manager.memoryClass
        )
    }

    /**
     * W6-C (C7): HD capture's starting value for someone who has never switched it: off on a low-memory phone, on
     * otherwise. HD writes and decodes a 48-50 MP photo per page, which on a 2-3 GB phone risks running out of memory
     * or long pauses in a batch. The rule for "low" is [classify]'s: Android's low-RAM flag
     * (ActivityManager.isLowRamDevice), or 3.3 GB of RAM or less (ActivityManager.MemoryInfo.totalMem, so phones sold
     * as 3 GB or less), or on Android 7 a heap class (ActivityManager.memoryClass) of 192 MB or less. A choice the user
     * made wins, and the switch stays offered.
     */
    fun hdCaptureDefault(low: Boolean = isLow): Boolean = !low

    /** Memory that must be free, beyond what Android keeps back, before two pages are drawn at once: about 400 MB a page, with room to spare. */
    internal const val TWO_PAGES_BYTES = 1_500_000_000L
    /** The same when one of them is an HD photo, drawn with nearly twice the pixels. */
    internal const val TWO_HD_PAGES_BYTES = 2_800_000_000L

    /**
     * Whether two pages of a scan can be drawn at the same time now (F1031). Never on a low-memory phone, on Android 7 (pictures
     * count against the app's small heap there), or with fewer than four cores; otherwise it depends on the memory free at this moment.
     */
    fun roomForTwoPages(context: Context, hd: Boolean): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val info = ActivityManager.MemoryInfo()
        if (runCatching { manager.getMemoryInfo(info) }.isFailure) return false
        return roomForTwoPages(if (hd) TWO_HD_PAGES_BYTES else TWO_PAGES_BYTES, info.availMem, info.threshold, info.lowMemory, isLow, Build.VERSION.SDK_INT, Runtime.getRuntime().availableProcessors())
    }

    internal fun roomForTwoPages(neededBytes: Long, availableBytes: Long, keptBackBytes: Long, shortNow: Boolean, lowPhone: Boolean, sdk: Int, cores: Int): Boolean =
        !shortNow && !lowPhone && sdk >= Build.VERSION_CODES.O && cores >= 4 && availableBytes - keptBackBytes >= neededBytes

    internal fun classify(totalRamBytes: Long, lowRamDevice: Boolean, sdk: Int, heapClassMb: Int): Boolean =
        lowRamDevice ||
            totalRamBytes in 1..LOW_RAM_BYTES ||
            (sdk < Build.VERSION_CODES.O && heapClassMb in 1..LOW_HEAP_CLASS_MB)

    /** For tests: run code as on a low-memory phone (or not), then restore. */
    internal fun <T> withLowMemoryForTest(low: Boolean, block: () -> T): T {
        val before = isLow
        isLow = low
        return try { block() } finally { isLow = before }
    }
}
