package com.example.scanpro.data

import com.example.scanpro.core.text.UserFacingException
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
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

    @Test fun nullStreamIsAUserErrorAndLeavesNothing() {
        val out = target()
        assertThrows(UserFacingException::class.java) { copyStreamCapped(null, out, maxBytes = 2000) }
        assertFalse(out.exists())
        assertTrue(out.parentFile!!.exists())
    }
}
