package com.example.scanpro

import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Review 2026-12-19 #9: a shared file's type is asked of the sender's provider off the calling (main) thread. */
@RunWith(RobolectricTestRunner::class)
class ExternalTypesOffMainTest {
    @Test fun typesAreResolvedOnAnotherThreadAndHandedBack() = runBlocking {
        val caller = Thread.currentThread()
        val asked = mutableListOf<Thread>()
        val pdf = Uri.parse("content://other.app/1")
        val image = Uri.parse("content://other.app/2")
        var seen: Map<Uri, String> = emptyMap()
        var handedBackOn: Thread? = null
        resolveTypesThen(listOf(pdf, image, pdf), typeOf = { uri ->
            synchronized(asked) { asked += Thread.currentThread() }
            if (uri == pdf) "application/pdf" else error("provider failed")
        }) { types ->
            handedBackOn = Thread.currentThread()
            seen = mapOf(pdf to types(pdf), image to types(image))
        }.join()
        assertEquals("each file asked once", 2, asked.size)
        asked.forEach { assertNotSame(caller, it) }
        assertEquals(caller, handedBackOn)
        assertEquals(mapOf(pdf to "application/pdf", image to ""), seen)
    }
}
