package com.example.scanpro.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The language pack that was "downloading" for over twenty minutes (owner's phone, 2026-12-27), and packs in use. */
class LanguagePacksTest {
    @Test fun aSlowDownloadIsLeftAlone() {
        val watch = PackDownloadWatch(0)
        // 5 kB a second for 100 minutes: slow, but it gets there.
        for (second in 1..6_000L) assertFalse("second $second", watch.stuck(second * 5_000, second * 1_000))
    }

    @Test fun aDownloadThatStopsGivesUpAfterNinetySeconds() {
        val watch = PackDownloadWatch(0)
        for (s in 1..30L) assertFalse(watch.stuck(s * 1_000, s * 1_000))
        for (s in 31..119L) assertFalse("second $s", watch.stuck(30_000, s * 1_000))
        assertTrue(watch.stuck(30_000, 120_000))
    }

    @Test fun oneThatNeverStartsGivesUpToo() {
        val watch = PackDownloadWatch(0)
        assertFalse(watch.stuck(0, 1_000))
        assertFalse(watch.stuck(0, 90_000))
        assertTrue(watch.stuck(0, 91_000))
    }

    @Test fun aLateStartSetsTheClockBack() {
        val watch = PackDownloadWatch(0)
        assertFalse(watch.stuck(0, 1_000))
        assertFalse(watch.stuck(0, 85_000))
        assertFalse(watch.stuck(10, 86_000))
        assertFalse(watch.stuck(10, 170_000))
        assertTrue(watch.stuck(10, 176_000))
    }

    @Test fun whatCannotBeSeenGetsLongerSinceUnpackingLooksTheSame() {
        val watch = PackDownloadWatch(0)
        assertFalse(watch.stuck(null, 299_000))
        assertTrue(watch.stuck(null, 300_000))
        val unpacking = PackDownloadWatch(0)
        assertFalse(unpacking.stuck(30_000_000, 80_000))
        assertFalse(unpacking.stuck(null, 81_000))
        assertFalse(unpacking.stuck(null, 380_000))
        assertTrue(unpacking.stuck(null, 381_000))
    }

    @Test fun packsAreInUseUntilEveryTranslationHasClosed() {
        val before = LanguagePackUse.inUse.value
        val one = LanguagePackUse.begin()
        val two = LanguagePackUse.begin()
        assertEquals(before + 2, LanguagePackUse.inUse.value)
        one.close()
        one.close() // Closed twice counts once.
        assertEquals(before + 1, LanguagePackUse.inUse.value)
        two.close()
        assertEquals(before, LanguagePackUse.inUse.value)
    }
}
