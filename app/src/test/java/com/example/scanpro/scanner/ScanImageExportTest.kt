package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanImageExportTest {
    @Test
    fun oneNamedPageKeepsItsName() = assertEquals("Invoice.jpg", scanImageFileName("Invoice", 0, 1))

    @Test
    fun severalPagesAreNumberedInPageOrderWithLeadingZeros() {
        assertEquals("Trip_1.jpg", scanImageFileName("Trip", 0, 3))
        assertEquals("Trip_03.jpg", scanImageFileName("Trip", 2, 12))
        assertEquals("Trip_12.jpg", scanImageFileName("Trip", 11, 12))
    }

    @Test
    fun unsafeCharactersAreReplaced() = assertEquals("a_b.jpg", scanImageFileName("a/b", 0, 1))
}
