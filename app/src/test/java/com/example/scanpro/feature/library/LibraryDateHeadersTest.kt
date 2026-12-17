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

    // R3-m11: the boundaries are worked out once; the result must stay what the per-document calculation gave, also across
    // a clock change and for either first day of the week.
    @Test fun oneSetOfBoundariesGivesTheSameBucketsAsWorkingEachDocumentOut() {
        fun reference(time: Long, now: Long, zone: TimeZone, first: Int): DateBucket {
            fun Calendar.dayStart() = (clone() as Calendar).also { it.set(Calendar.HOUR_OF_DAY, 0); it.set(Calendar.MINUTE, 0); it.set(Calendar.SECOND, 0); it.set(Calendar.MILLISECOND, 0) }
            val today = Calendar.getInstance(zone).also { it.timeInMillis = now; it.firstDayOfWeek = first }.dayStart()
            val day = Calendar.getInstance(zone).also { it.timeInMillis = time; it.firstDayOfWeek = first }
            val dayStart = day.dayStart()
            val daysAgo = Math.round((today.timeInMillis - dayStart.timeInMillis) / 86_400_000.0).toInt()
            if (daysAgo <= 0) return DateBucket(DateBucket.Kind.TODAY)
            if (daysAgo == 1) return DateBucket(DateBucket.Kind.YESTERDAY)
            val weekStart = today.clone() as Calendar
            while (weekStart.get(Calendar.DAY_OF_WEEK) != first) weekStart.add(Calendar.DAY_OF_MONTH, -1)
            if (dayStart.timeInMillis >= weekStart.timeInMillis) return DateBucket(DateBucket.Kind.THIS_WEEK)
            if (day.get(Calendar.YEAR) == today.get(Calendar.YEAR) && day.get(Calendar.MONTH) == today.get(Calendar.MONTH)) return DateBucket(DateBucket.Kind.EARLIER_THIS_MONTH)
            return DateBucket(DateBucket.Kind.MONTH, day.get(Calendar.YEAR), day.get(Calendar.MONTH))
        }
        listOf("UTC", "Europe/London", "America/Los_Angeles").map { TimeZone.getTimeZone(it) }.forEach { zone ->
            listOf(Calendar.MONDAY, Calendar.SUNDAY).forEach { first ->
                fun zonedAt(y: Int, m: Int, d: Int, h: Int) = Calendar.getInstance(zone).also { it.clear(); it.set(y, m - 1, d, h, 30, 0) }.timeInMillis
                listOf(zonedAt(2026, 3, 29, 15), zonedAt(2026, 10, 25, 9), zonedAt(2026, 12, 17, 15), zonedAt(2026, 1, 1, 0)).forEach { nowMs ->
                    val times = (0 until 24 * 70).map { nowMs - it * 3_600_000L + 1_800_000L } + (nowMs + 86_400_000L)
                    val entries = datedEntries(times, withHeaders = true, now = nowMs, zone = zone, firstDayOfWeek = first)
                    val headerFor = HashMap<Int, DateBucket>()
                    var current: DateBucket? = null
                    entries.forEach { e -> if (e is DatedEntry.Header) current = e.bucket else if (e is DatedEntry.Item) headerFor[e.index] = current!! }
                    times.forEachIndexed { i, t -> assertEquals("$zone $first $nowMs $t", reference(t, nowMs, zone, first), headerFor[i]) }
                }
            }
        }
    }
}
