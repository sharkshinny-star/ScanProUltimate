package com.example.scanpro.imaging

import org.junit.Assert.assertEquals
import org.junit.Test

class CountTextUnitsTest {
    @Test fun spaceSeparatedWordsAreCountedByTheirGaps() = assertEquals(4, countTextUnits("one  two\nthree\tfour"))

    @Test fun chineseAndJapaneseCountEachCharacter() {
        assertEquals(6, countTextUnits("你好世界朋友"))
        assertEquals(5, countTextUnits("こんにちは"))
    }

    @Test fun mixedTextCountsBoth() = assertEquals(4, countTextUnits("Scan 文書 now"))

    @Test fun blankTextIsZero() = assertEquals(0, countTextUnits(" \n "))
}
