package com.example.scanpro.scanner

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R102: a strip thumbnail is drawn again when its key changes (an outline arrived), and not drawn twice for one key. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThumbnailLookupTest {
    private fun bitmap() = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    @Test
    fun aNewKeyIsDrawnAgainAndARepeatedKeyIsNot() = runBlocking {
        val cache = LruCache<String, Bitmap>(1 shl 20)
        var draws = 0
        val whole = cachedThumbnail(cache, "page#default") { draws++; bitmap() }
        val cut = cachedThumbnail(cache, "page#outline") { draws++; bitmap() }
        assertEquals(2, draws)
        assertEquals(false, whole === cut)
        assertSame(cut, cachedThumbnail(cache, "page#outline") { draws++; bitmap() })
        assertEquals(2, draws)
    }

    @Test
    fun aFailedDrawGivesNullAndCachesNothing() = runBlocking {
        val cache = LruCache<String, Bitmap>(1 shl 20)
        assertNull(cachedThumbnail(cache, "page") { null })
        assertEquals(0, cache.size())
    }
}
