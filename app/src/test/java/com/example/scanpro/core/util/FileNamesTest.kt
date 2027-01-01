package com.example.scanpro.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F884: a file system counts a name in bytes (255 at most), and a Hindi or Tamil letter takes three. */
class FileNamesTest {
    private fun bytes(name: String) = name.toByteArray().size

    @Test fun aLongIndianNameLeavesRoomForWhatIsPutBehindIt() {
        val name = fileSafeName("वार्षिक लेखा परीक्षा प्रतिवेदन ".repeat(6))
        assertTrue("${bytes(name)} bytes", bytes(name) in 150..180)
        // The longest that is put behind a base name: a tool's word, the ending, and a temporary file's mark.
        assertTrue(bytes("$name no blank pages.pdf.tmp_00000000-0000-0000-0000-000000000000") <= 255)
        assertEquals("an English name keeps its 80 letters", 80, fileSafeName("Report ".repeat(20)).length)
    }

    @Test fun aCutNeverSplitsACharacter() {
        assertEquals("ab", "abक".takeBytes(4))
        assertEquals("abक", "abक".takeBytes(5))
        assertEquals("a", "a\uD83D\uDE00".takeBytes(4))
        assertEquals("", "क".takeBytes(2))
        assertEquals("é", "éé".takeBytes(3))
    }

    @Test fun onlyANameThatIsTooLongLosesPartOfItsBase() {
        assertEquals("Report part 1.pdf", fittingName("Report") { "$it part 1.pdf" })
        val title = "अध्याय".repeat(6)
        val name = fittingName("प्रतिवेदन".repeat(6)) { "$it 01 $title.pdf" }
        assertTrue("${bytes(name)} bytes", bytes(name) <= MAX_NAME_BYTES)
        assertTrue(name, name.startsWith("प्रतिवेदन") && name.endsWith(" 01 $title.pdf"))
    }
}
