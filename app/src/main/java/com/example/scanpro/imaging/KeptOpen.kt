package com.example.scanpro.imaging

import java.io.Closeable

/**
 * Files kept open while their pages are being shown, so a page costs one drawing. Opened again for every page, a PDF was
 * asked for from its provider and read from its page list on each time: once for every picture of a strip.
 *
 * At most [limit] stay open; the one used longest ago is closed for the next. One caller at a time, so a file is never
 * closed under a page being drawn; the phone's PDF renderer draws one page at a time anyway. Called off the main thread.
 */
internal class KeptOpen<K : Any, T : Closeable>(private val limit: Int, private val open: (K) -> T?) : Closeable {
    private val files = LinkedHashMap<K, T>(4, 0.75f, true)
    private var closed = false

    /** What [block] makes of [key]'s file; null when the file cannot be opened, or once this is closed. */
    @Synchronized
    fun <R : Any> use(key: K, block: (T) -> R?): R? {
        if (closed) return null
        val file = files[key] ?: (open(key) ?: return null).also { opened ->
            while (files.size >= limit) files.remove(files.keys.first())?.close()
            files[key] = opened
        }
        return block(file)
    }

    @Synchronized
    override fun close() {
        closed = true
        files.values.forEach { runCatching { it.close() } }
        files.clear()
    }
}
