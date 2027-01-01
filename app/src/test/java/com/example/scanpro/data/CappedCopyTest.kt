package com.example.scanpro.data

import com.example.scanpro.core.text.UserFacingException
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CappedCopyTest {
    private fun target() = File(Files.createTempDirectory("capped").toFile(), "out.bin")

    @Test fun smallStreamIsCopied() {
        val out = target()
        val bytes = ByteArray(1000) { it.toByte() }
        copyStreamCapped(ByteArrayInputStream(bytes), out, maxBytes = 2000)
        assertArrayEquals(bytes, out.readBytes())
    }

    @Test fun overTheCapIsRefusedAndPartialFileRemoved() {
        val out = target()
        assertThrows(UserFacingException::class.java) {
            copyStreamCapped(ByteArrayInputStream(ByteArray(5000)), out, maxBytes = 2000)
        }
        assertFalse(out.exists())
    }

    @Test fun endlessStreamStopsAtTheCap() {
        val out = target()
        val endless = object : java.io.InputStream() { override fun read() = 7 }
        assertThrows(UserFacingException::class.java) { copyStreamCapped(endless, out, maxBytes = 100_000) }
        assertFalse(out.exists())
    }

    /** F886: closed by Android in the middle of a copy, the app found half a photo under the photo's name. */
    @Test fun untilTheCopyIsWholeItHasAnotherName() {
        val out = target()
        var seen: List<String>? = null
        val slow = object : java.io.InputStream() {
            private var left = 3
            override fun read(): Int = -1
            override fun read(into: ByteArray, from: Int, most: Int): Int {
                if (left-- == 0) return -1
                seen = out.parentFile!!.list()!!.toList()
                return minOf(most, 100)
            }
        }
        copyStreamCapped(slow, out, maxBytes = 2000)
        assertEquals(listOf("out.bin.part"), seen)
        assertEquals(listOf("out.bin"), out.parentFile!!.list()!!.toList())
        assertEquals(300, out.length())
    }

    @Test fun nullStreamIsAUserErrorAndLeavesNothing() {
        val out = target()
        assertThrows(UserFacingException::class.java) { copyStreamCapped(null, out, maxBytes = 2000) }
        assertFalse(out.exists())
        assertTrue(out.parentFile!!.exists())
    }
}
