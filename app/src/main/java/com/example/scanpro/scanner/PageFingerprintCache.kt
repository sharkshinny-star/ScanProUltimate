package com.example.scanpro.scanner

import android.net.Uri
import com.example.scanpro.imaging.PageFingerprint
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * R153: remembers the fingerprint of each page of the scan in progress, so a batch of 50 pages fingerprints each page once.
 * The key holds the file's size and modification time, so a page that was rotated or shot again is fingerprinted afresh.
 * A null fingerprint (unreadable file) is remembered too.
 */
class PageFingerprintCache(
    /**
     * Where pages are fingerprinted: the low-priority tools pool (audit P6), not `Dispatchers.Default`. Nobody waits on
     * the duplicate notice, and the review screen is animating while new pages arrive.
     */
    private val dispatcher: CoroutineDispatcher = BackgroundWork.tools,
) {
    private val cache = ConcurrentHashMap<String, Print>()

    private class Print(val print: PageFingerprint?)

    /** Fingerprints of [pages], in order, computed off the main thread; only pages not seen before are decoded. */
    suspend fun fingerprints(pages: List<Uri>): List<PageFingerprint?> = withContext(dispatcher) {
        pages.map { uri ->
            val path = uri.path.orEmpty()
            val file = File(path)
            val key = "$path|${file.length()}|${file.lastModified()}"
            cache.getOrPut(key) { Print(PageFingerprint.ofFile(path)) }.print
        }
    }
}
