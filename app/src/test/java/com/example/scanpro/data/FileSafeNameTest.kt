package com.example.scanpro.data

import org.junit.Assert.assertEquals
import com.example.scanpro.core.util.fileSafeName
import org.junit.Test

class FileSafeNameTest {
    @Test
    fun `keeps titles in any script`() {
        assertEquals("बिल मार्च", fileSafeName("बिल मार्च"))
        assertEquals("発票 2024", fileSafeName("発票 2024"))
    }

    @Test
    fun `replaces only file-system-unsafe characters`() {
        assertEquals("Invoice_ 12_03_2024", fileSafeName("Invoice: 12/03/2024"))
        assertEquals("Document", fileSafeName("   "))
    }

    @Test
    fun `a name cut to 80 characters does not end in a space or dot (F555)`() {
        val cut = fileSafeName("a".repeat(79) + " . tail")
        assertEquals("a".repeat(79), cut)
        assertEquals(80, fileSafeName("b".repeat(200)).length)
    }

    @Test
    fun `a name is never cut in the middle of an emoji`() {
        assertEquals("a".repeat(79), fileSafeName("a".repeat(79) + "\uD83D\uDE00tail"))
        // One that fits stays whole.
        assertEquals("a".repeat(78) + "\uD83D\uDE00", fileSafeName("a".repeat(78) + "\uD83D\uDE00tail"))
    }
}
