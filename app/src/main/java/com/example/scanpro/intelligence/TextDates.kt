package com.example.scanpro.intelligence

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * A calendar day with no time or zone, so "due 12 Dec 2026" means the same wherever the phone is. java.time needs API 26
 * and the minimum here is 24, so this small type does the day arithmetic itself.
 */
data class CalendarDate(val year: Int, val month: Int, val day: Int) : Comparable<CalendarDate> {
    /** Days since 1970-01-01 (negative before it). */
    val epochDay: Long
        get() {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = Math.floorDiv(y, 400L)
            val yoe = y - era * 400
            val doy = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146_097 + doe - 719_468
        }

    fun plusDays(days: Int): CalendarDate = fromEpochDay(epochDay + days)

    override fun compareTo(other: CalendarDate): Int = epochDay.compareTo(other.epochDay)

    /** 2026-12-12. */
    fun toIso(): String = "%04d-%02d-%02d".format(Locale.ROOT, year, month, day)

    /** For people: "12 Dec 2026" in the phone's language, or the given [pattern]. */
    fun format(pattern: String = "d MMM yyyy", locale: Locale = Locale.getDefault()): String {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), locale).apply {
            clear(); set(year, month - 1, day)
        }
        return SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(calendar.time)
    }

    /** Epoch milliseconds of [hour]:00 on this day in [zone]. */
    fun atHourMillis(hour: Int, zone: TimeZone = TimeZone.getDefault()): Long =
        Calendar.getInstance(zone).apply { clear(); set(year, month - 1, day, hour, 0, 0) }.timeInMillis

    companion object {
        /** The date, or null when it does not exist (31 Feb, month 13). */
        fun of(year: Int, month: Int, day: Int): CalendarDate? {
            if (year !in 1900..2200 || month !in 1..12 || day < 1) return null
            if (day > daysIn(year, month)) return null
            return CalendarDate(year, month, day)
        }

        fun parseIso(iso: String): CalendarDate? {
            val parts = iso.split('-')
            if (parts.size != 3) return null
            return of(parts[0].toIntOrNull() ?: return null, parts[1].toIntOrNull() ?: return null, parts[2].toIntOrNull() ?: return null)
        }

        fun today(nowMs: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): CalendarDate {
            val c = Calendar.getInstance(zone).apply { timeInMillis = nowMs }
            return CalendarDate(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        }

        fun fromEpochDay(epochDay: Long): CalendarDate {
            val z = epochDay + 719_468
            val era = Math.floorDiv(z, 146_097L)
            val doe = z - era * 146_097
            val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
            val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
            val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
            return CalendarDate(y, m, d)
        }

        private fun daysIn(year: Int, month: Int): Int = when (month) {
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
    }
}

/**
 * Dates written in scanned text: 12/12/2026, 12-12-26, 12.12.2026, 2026-12-12, "12 Dec 2026", "12th December 2026",
 * "Dec 12, 2026". A numeric date with both parts up to 12 is read day first (India and the UK write it that way) unless the caller says otherwise; one
 * with a part above 12 is read as it must be, so "12/25/2026" is 25 December. Devanagari and other digits are read too.
 * Pure text in, no clock: callers decide what counts as past or future.
 */
object TextDates {
    data class Found(val date: CalendarDate, val start: Int, val end: Int)

    private const val MONTH = "Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?"
    private val numeric = Regex("(?<![\\d.])(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{4}|\\d{2})(?!\\d|[.,]\\d)")
    private val iso = Regex("(?<![\\d.])(\\d{4})-(\\d{1,2})-(\\d{1,2})(?!\\d)")
    private val dayMonthName = Regex(
        "(?<![\\p{L}\\d])(\\d{1,2})(?:st|nd|rd|th)?[ \\t.\\-/]*($MONTH)\\.?(?![\\p{L}])[ \\t.,\\-/]*(?:of[ \\t]+)?(\\d{4}|\\d{2})(?!\\d)",
        RegexOption.IGNORE_CASE
    )
    private val monthNameDay = Regex(
        "(?<![\\p{L}\\d])($MONTH)\\.?(?![\\p{L}])[ \\t.]*(\\d{1,2})(?:st|nd|rd|th)?[ \\t]*,?[ \\t]*(\\d{4})(?!\\d)",
        RegexOption.IGNORE_CASE
    )

    /** Dollars that are not the United States' ("S$", "HK$ 40", "AUD"), or a business number only such a country prints. */
    private val otherDollar = Regex(
        "(?<!\\p{L})(?:AU?|SG?|NZ|HK|CA?|CAD|NT|TT|FJ)\\$|\\b(?:AUD|NZD|SGD|HKD|TWD|ABN|ACN|NZBN|UEN)\\b|\\bCAD\\s?\\d|\\d\\s?CAD\\b"
    )

    /**
     * Whether the numeric dates of a document with this whole [text] are written month first. Only when it prices things in
     * US dollars (the phone's own language is no evidence) and nothing in it says otherwise: another country's dollars, or
     * a date such as 25/04/2027 that can only be day first. Every reader of a document's dates asks here, so they agree.
     */
    fun monthFirst(text: String): Boolean {
        if (ReceiptParser.currencyOf(text) != "USD" || otherDollar.containsMatchIn(text)) return false
        return numeric.findAll(asciiDigits(text)).none { it.groupValues[1].toInt() in 13..31 && it.groupValues[2].toInt() in 1..12 }
    }

    /**
     * Every date in [text], in order of appearance, none overlapping another. [monthFirst]: a numeric date that could be
     * read either way has its month first (see the function of that name, which is given the whole document).
     */
    fun find(text: String, monthFirst: Boolean = false): List<Found> {
        val t = asciiDigits(text)
        val hits = ArrayList<Found>()
        numeric.findAll(t).forEach { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            val year = year(m.groupValues[3])
            val date = if (a > 12 && b <= 12) CalendarDate.of(year, b, a)
            else if ((b > 12 || monthFirst) && a <= 12) CalendarDate.of(year, a, b)
            else CalendarDate.of(year, b, a)
            date?.let { hits += Found(it, m.range.first, m.range.last + 1) }
        }
        iso.findAll(t).forEach { m ->
            CalendarDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
                ?.let { hits += Found(it, m.range.first, m.range.last + 1) }
        }
        dayMonthName.findAll(t).forEach { m ->
            val month = monthNumber(m.groupValues[2]) ?: return@forEach
            CalendarDate.of(year(m.groupValues[3]), month, m.groupValues[1].toInt())
                ?.let { hits += Found(it, m.range.first, m.range.last + 1) }
        }
        monthNameDay.findAll(t).forEach { m ->
            val month = monthNumber(m.groupValues[1]) ?: return@forEach
            CalendarDate.of(year(m.groupValues[3]), month, m.groupValues[2].toInt())
                ?.let { hits += Found(it, m.range.first, m.range.last + 1) }
        }
        val out = ArrayList<Found>()
        for (hit in hits.sortedWith(compareBy({ it.start }, { -(it.end - it.start) }))) {
            if (out.isEmpty() || hit.start >= out.last().end) out += hit
        }
        return out
    }

    /** [text] with every Unicode decimal digit (Devanagari, Tamil, Arabic-Indic, ...) as 0-9; same length, so positions still match. */
    fun asciiDigits(text: String): String {
        if (text.all { it.code < 0x80 || !Character.isDigit(it) }) return text
        val sb = StringBuilder(text.length)
        for (c in text) sb.append(if (c.code >= 0x80 && Character.isDigit(c)) ('0' + Character.digit(c, 10)) else c)
        return sb.toString()
    }

    private fun year(raw: String): Int = raw.toInt().let { if (raw.length == 2) 2000 + it else it }

    private fun monthNumber(word: String): Int? =
        listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
            .indexOf(word.take(3).lowercase(Locale.ROOT)).takeIf { it >= 0 }?.plus(1)
}
