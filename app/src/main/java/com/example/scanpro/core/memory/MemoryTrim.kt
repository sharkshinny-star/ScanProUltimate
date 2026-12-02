package com.example.scanpro.core.memory

import android.content.ComponentCallbacks2
import android.util.LruCache
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Gives memory back when Android asks for it (F308). Decoded pictures are ScanPro's largest use of memory: the thumbnail
 * caches hold up to an eighth of the app's memory limit, a tool's page previews 30 MB and the PDF viewer's pages up to
 * 96 MB. Android, and the phone makers' own task killers on Xiaomi, OPPO, vivo, OnePlus and Samsung phones, close the
 * largest background apps first, so ScanPro left in the background with full caches was closed sooner, and opened again
 * from the start instead of where the person left it. Low-memory phones also need the room for the camera.
 *
 * Every bitmap cache is [track]ed; [ScanProApplication][com.example.scanpro.ScanProApplication] passes each
 * `onTrimMemory` level to [trimAll]. A picture still on screen is held by the screen itself, so trimming never blanks
 * what is shown: only pictures scrolled away are decoded again when they come back.
 */
object MemoryTrim {

    /** Weak, so a screen's cache is forgotten once the screen has gone; process-wide caches stay for good. */
    private val caches = CopyOnWriteArrayList<WeakReference<LruCache<*, *>>>()

    /** Puts [cache] under [trimAll]. Returns it, so it can wrap the cache where it is created. */
    fun <T : LruCache<*, *>> track(cache: T): T {
        caches += WeakReference(cache)
        return cache
    }

    /** Trims every tracked cache for an `onTrimMemory` [level]. */
    fun trimAll(level: Int) {
        val share = keptShare(level)
        if (share >= 1f) return
        caches.forEach { reference ->
            val cache = reference.get()
            if (cache == null) caches.remove(reference) else trim(cache, share)
        }
    }

    /**
     * How much of a cache to keep at an `onTrimMemory` [level]. Half when the app has just gone out of sight (coming
     * straight back keeps the most recent pictures) or memory is getting low while it runs; nothing once the app waits
     * in the background, where it is next in line to be closed, or memory is critically low.
     */
    @Suppress("DEPRECATION") // The running levels are only sent before Android 14, where they still apply.
    fun keptShare(level: Int): Float = when {
        level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> 0f
        level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> 0.5f
        level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> 0f
        level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> 0.5f
        else -> 1f
    }

    private fun trim(cache: LruCache<*, *>, share: Float) {
        if (share <= 0f) cache.evictAll() else cache.trimToSize((cache.maxSize() * share).toInt())
    }
}
