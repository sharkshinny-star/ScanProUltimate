package com.example.scanpro.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The date headers of Files > Scans (U27): Today, Yesterday, This week, Earlier this month, then month names. */
class LibraryDateHeadersTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance(utc).also { it.clear(); it.set(y, m - 1, d, h, 0, 0) }.timeInMillis

    // Thursday 17 December 2026; weeks start on Monday here.
    private val now = at(2026, 12, 17, 15)
    private fun bucket(time: Long) = dateBucket(time, now, utc, Calendar.MONDAY)

    @Test fun todayYesterdayAndThisWeek() {
        assertEquals(DateBucket.Kind.TODAY, bucket(at(2026, 12, 17, 0)).kind)
        assertEquals(DateBucket.Kind.TODAY, bucket(at(2026, 12, 17, 23)).kind)
        assertEquals(DateBucket.Kind.YESTERDAY, bucket(at(2026, 12, 16, 23)).kind)
        assertEquals(DateBucket.Kind.YESTERDAY, bucket(at(2026, 12, 16, 0)).kind)
        // Monday the 14th is in this week; Sunday the 13th is not.
        assertEquals(DateBucket.Kind.THIS_WEEK, bucket(at(2026, 12, 14)).kind)
        assertEquals(DateBucket.Kind.EARLIER_THIS_MONTH, bucket(at(2026, 12, 13)).kind)
        assertEquals(DateBucket.Kind.EARLIER_THIS_MONTH, bucket(at(2026, 12, 1, 0)).kind)
    }

    @Test fun monthsBeforeThisOneAreNamedWithTheirYear() {
        assertEquals(DateBucket(DateBucket.Kind.MONTH, 2026, 10), bucket(at(2026, 11, 30, 23)))
        assertEquals(DateBucket(DateBucket.Kind.MONTH, 2026, 0), bucket(at(2026, 1, 1, 0)))
        assertEquals(DateBucket(DateBucket.Kind.MONTH, 2025, 11), bucket(at(2025, 12, 31)))
    }

    @Test fun aWeekThatCrossesTheMonthStaysThisWeek() {
        // Friday 4 December 2026: Monday 30 November is still this week, though it is in November.
        val early = at(2026, 12, 4, 10)
        assertEquals(DateBucket.Kind.THIS_WEEK, dateBucket(at(2026, 11, 30), early, utc, Calendar.MONDAY).kind)
        assertEquals(DateBucket.Kind.MONTH, dateBucket(at(2026, 11, 29), early, utc, Calendar.MONDAY).kind)
    }

    @Test fun theFutureCountsAsToday() {
        assertEquals(DateBucket.Kind.TODAY, bucket(at(2027, 3, 1)).kind)
    }

    @Test fun sundayFirstLocalesStartTheWeekOnSunday() {
        assertEquals(DateBucket.Kind.THIS_WEEK, dateBucket(at(2026, 12, 13), now, utc, Calendar.SUNDAY).kind)
    }

    @Test fun headersGoBeforeTheFirstItemOfEachRun() {
        val times = listOf(at(2026, 12, 17, 9), at(2026, 12, 17, 8), at(2026, 12, 16, 8), at(2026, 11, 20), at(2026, 11, 2))
        val entries = datedEntries(times, withHeaders = true, now = now, zone = utc, firstDayOfWeek = Calendar.MONDAY)
        val kinds = entries.map { if (it is DatedEntry.Header) it.bucket.kind.name else "item" }
        assertEquals(listOf("TODAY", "item", "item", "YESTERDAY", "item", "MONTH", "item", "item"), kinds)
        // The items keep their list positions.
        assertEquals(listOf(0, 1, 2, 3, 4), entries.filterIsInstance<DatedEntry.Item>().map { it.index })
    }

    @Test fun noHeadersWhenTheListIsNotOrderedByDate() {
        val entries = datedEntries(listOf(1L, 2L, 3L), withHeaders = false, now = now, zone = utc)
        assertEquals(3, entries.size)
        assertTrue(entries.all { it is DatedEntry.Item })
    }

    @Test fun headerKeysAreUnique() {
        val keys = listOf(DateBucket(DateBucket.Kind.TODAY), DateBucket(DateBucket.Kind.MONTH, 2026, 10), DateBucket(DateBucket.Kind.MONTH, 2025, 10)).map { it.key }
        assertEquals(3, keys.toSet().size)
    }
}
