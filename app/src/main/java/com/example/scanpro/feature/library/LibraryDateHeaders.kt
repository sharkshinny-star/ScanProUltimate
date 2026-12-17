package com.example.scanpro.feature.library

import java.util.Calendar
import java.util.TimeZone

/*
 * Date headers for Files > Scans when the list is ordered by date (UX round 3, W3-A, U27): Today, Yesterday, This week,
 * Earlier this month, then one header per month ("November", "October 2025"). Pure code, so the rules are unit-tested;
 * the words and the month names are put on screen by the caller.
 */

/** Which header a document falls under. [year] and [month] (0 to 11) are set only for [Kind.MONTH]. */
internal data class DateBucket(val kind: Kind, val year: Int = 0, val month: Int = 0) {
    enum class Kind { TODAY, YESTERDAY, THIS_WEEK, EARLIER_THIS_MONTH, MONTH }

    /** A stable list key. */
    val key: String get() = if (kind == Kind.MONTH) "month_${year}_$month" else kind.name
}

private fun Calendar.startOfDay(): Calendar = (clone() as Calendar).also {
    it.set(Calendar.HOUR_OF_DAY, 0); it.set(Calendar.MINUTE, 0); it.set(Calendar.SECOND, 0); it.set(Calendar.MILLISECOND, 0)
}

/**
 * The header for a document last changed at [time] when it is [now]. "This week" is the calendar week (as the phone's
 * locale starts it) up to the day before yesterday; a week that crosses a month boundary stays "This week". Times in
 * the future (a clock set back) count as today. Months before the current one show their name, with the year when it
 * is not the current year.
 */
internal fun dateBucket(time: Long, now: Long, zone: TimeZone = TimeZone.getDefault(), firstDayOfWeek: Int = Calendar.getInstance(zone).firstDayOfWeek): DateBucket {
    val today = Calendar.getInstance(zone).also { it.timeInMillis = now; it.firstDayOfWeek = firstDayOfWeek }.startOfDay()
    val day = Calendar.getInstance(zone).also { it.timeInMillis = time; it.firstDayOfWeek = firstDayOfWeek }
    val dayStart = day.startOfDay()
    val daysAgo = Math.round((today.timeInMillis - dayStart.timeInMillis) / 86_400_000.0).toInt()
    if (daysAgo <= 0) return DateBucket(DateBucket.Kind.TODAY)
    if (daysAgo == 1) return DateBucket(DateBucket.Kind.YESTERDAY)
    // Start of this week: step back to the first day of the week.
    val weekStart = today.clone() as Calendar
    while (weekStart.get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) weekStart.add(Calendar.DAY_OF_MONTH, -1)
    if (dayStart.timeInMillis >= weekStart.timeInMillis) return DateBucket(DateBucket.Kind.THIS_WEEK)
    if (day.get(Calendar.YEAR) == today.get(Calendar.YEAR) && day.get(Calendar.MONTH) == today.get(Calendar.MONTH)) {
        return DateBucket(DateBucket.Kind.EARLIER_THIS_MONTH)
    }
    return DateBucket(DateBucket.Kind.MONTH, day.get(Calendar.YEAR), day.get(Calendar.MONTH))
}

/** One line of a date-grouped list: a header, or the document at [index] of the loaded list. */
internal sealed interface DatedEntry {
    data class Header(val bucket: DateBucket) : DatedEntry
    data class Item(val index: Int) : DatedEntry
}

/**
 * [times] in list order, with a header before the first item of each run of the same bucket. Without [withHeaders]
 * every item stands alone (the list is not ordered by date, so a header would be wrong).
 */
internal fun datedEntries(times: List<Long>, withHeaders: Boolean, now: Long, zone: TimeZone = TimeZone.getDefault(), firstDayOfWeek: Int = Calendar.getInstance(zone).firstDayOfWeek): List<DatedEntry> {
    if (!withHeaders) return List(times.size) { DatedEntry.Item(it) }
    val out = ArrayList<DatedEntry>(times.size + 8)
    var last: DateBucket? = null
    times.forEachIndexed { index, time ->
        val bucket = dateBucket(time, now, zone, firstDayOfWeek)
        if (bucket != last) { out += DatedEntry.Header(bucket); last = bucket }
        out += DatedEntry.Item(index)
    }
    return out
}
