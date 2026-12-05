package com.example.scanpro.core.memory

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.LruCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F308: bitmap caches give memory back when Android asks, more the further the app is from the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MemoryTrimTest {

    private fun fullCache(): LruCache<Int, ByteArray> =
        object : LruCache<Int, ByteArray>(100) {
            override fun sizeOf(key: Int, value: ByteArray) = value.size
        }.also { cache -> repeat(10) { cache.put(it, ByteArray(10)) } }

    @Test
    fun `out of sight keeps the most recent half`() {
        val cache = MemoryTrim.track(fullCache())
        cache.get(0) // The first entry is now the most recently used: it must survive the trim.
        MemoryTrim.trimAll(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertTrue("size ${cache.size()}", cache.size() <= 50)
        assertTrue(cache.get(0) != null)
        assertEquals(100, cache.maxSize())
    }

    @Test
    fun `waiting in the background empties the caches`() {
        val cache = MemoryTrim.track(fullCache())
        MemoryTrim.trimAll(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(0, cache.size())
        // The cache still works afterwards.
        cache.put(1, ByteArray(10))
        assertEquals(10, cache.size())
    }

    @Suppress("DEPRECATION")
    @Test
    fun `levels while running trim only when memory is low`() {
        assertEquals(1f, MemoryTrim.keptShare(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
        assertEquals(0.5f, MemoryTrim.keptShare(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertEquals(0f, MemoryTrim.keptShare(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertEquals(0f, MemoryTrim.keptShare(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
        val cache = MemoryTrim.track(fullCache())
        MemoryTrim.trimAll(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        assertEquals(100, cache.size())
    }
}
