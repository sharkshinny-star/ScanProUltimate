package com.example.scanpro.imaging.doc

/**
 * What a table cell holds, for Excel: a number (with the currency or percent sign it was printed with), a date, or text.
 * Indian grouping (1,23,456.78), ₹ / Rs. / INR amounts, accounting negatives "(1,234.00)", trailing "Cr"/"Dr" and minus
 * signs are understood; codes with a leading zero, phone numbers and anything else stay text.
 */
internal sealed interface CellValue {
    data class Number(val value: Double, val format: NumberFormat) : CellValue
    /** A calendar day (java.time needs API 26; the app runs from 24). */
    data class Date(val year: Int, val month: Int, val day: Int) : CellValue {
        /** Excel's serial day number (1900 date system: day 1 is 1 Jan 1900, counting its leap day of 1900). */
        val serial: Long get() = civil(year, month, day) - civil(1899, 12, 30)
    }
    data class Text(val text: String) : CellValue

    enum class NumberFormat { GENERAL, GROUPED, RUPEE, DOLLAR, POUND, EURO, PERCENT }

    companion object {
        private val GROUPED = Regex("^(\\d{1,3}(,\\d{3})+|\\d{1,2}(,\\d{2})+,\\d{3}|\\d+)(\\.\\d+)?$")
        private val CURRENCY = listOf(
            Regex("^(₹|rs\\.?|inr)\\s*", RegexOption.IGNORE_CASE) to NumberFormat.RUPEE,
            Regex("^\\$\\s*") to NumberFormat.DOLLAR, Regex("^£\\s*") to NumberFormat.POUND, Regex("^€\\s*") to NumberFormat.EURO
        )
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private val NUMERIC_DATE = Regex("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2}|\\d{4})$")
        private val ISO_DATE = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$")
        private val NAMED_DATE = Regex("^(\\d{1,2})[ -]([A-Za-z]{3,9})[ -,]*(\\d{4})$")

        fun of(raw: String): CellValue {
            val text = raw.trim()
            if (text.isEmpty()) return Text("")
            dateOf(text)?.let { return it }
            numberOf(text)?.let { return it }
            return Text(text)
        }

        private fun numberOf(text: String): Number? {
            var t = text.replace('\u2212', '-').replace("\u00A0", " ").trim()
            var negative = false
            if (t.length > 2 && t.startsWith("(") && t.endsWith(")")) {
                val inner = t.substring(1, t.length - 1)
                // "(1)" and "(2023)" are markers and years, not negative amounts.
                if (',' !in inner && '.' !in inner) return null
                negative = true; t = inner.trim()
            }
            when {
                t.endsWith(" Dr", true) -> { negative = !negative; t = t.dropLast(3).trim() }
                t.endsWith(" Cr", true) -> t = t.dropLast(3).trim()
            }
            if (t.startsWith("-")) { negative = !negative; t = t.substring(1).trim() }
            var format = NumberFormat.GENERAL
            for ((regex, f) in CURRENCY) regex.find(t)?.let { m -> format = f; t = t.substring(m.value.length).trim() }
            if (format != NumberFormat.GENERAL && t.startsWith("-")) { negative = !negative; t = t.substring(1).trim() }
            if (format == NumberFormat.GENERAL && t.endsWith("/-")) { format = NumberFormat.RUPEE; t = t.dropLast(2).trim() }
            val percent = t.endsWith("%")
            if (percent) t = t.dropLast(1).trim()
            if (!GROUPED.matches(t)) return null
            val digits = t.replace(",", "")
            if (format == NumberFormat.GENERAL && !percent && digits.length > 1 && digits.startsWith("0") && !digits.startsWith("0.")) return null
            if (digits.count { it.isDigit() } > 15) return null
            val value = digits.toDoubleOrNull() ?: return null
            val signed = if (negative) -value else value
            return when {
                percent -> Number(signed / 100.0, NumberFormat.PERCENT)
                format != NumberFormat.GENERAL -> Number(signed, format)
                ',' in t -> Number(signed, NumberFormat.GROUPED)
                else -> Number(signed, NumberFormat.GENERAL)
            }
        }

        /** Day first (as printed in India and Britain) unless the first part cannot be a day's month and the second can't be. */
        private fun dateOf(text: String): Date? = run {
            NUMERIC_DATE.matchEntire(text)?.let { m ->
                val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
                var y = m.groupValues[3].toInt(); if (y < 100) y += if (y < 70) 2000 else 1900
                return if (b > 12 && a <= 12) date(y, a, b) else date(y, b, a)
            }
            ISO_DATE.matchEntire(text)?.let { m -> return date(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
            NAMED_DATE.matchEntire(text)?.let { m ->
                val month = MONTHS.indexOf(m.groupValues[2].take(3).lowercase())
                if (month < 0) return null
                return date(m.groupValues[3].toInt(), month + 1, m.groupValues[1].toInt())
            }
            null
        }

        private fun date(y: Int, m: Int, d: Int): Date? {
            if (y !in 1900..2200 || m !in 1..12 || d < 1) return null
            val leap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
            val days = intArrayOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)[m - 1]
            return if (d > days) null else Date(y, m, d)
        }

        /** Days since 1 Jan 1970 of a proleptic Gregorian date (H. Hinnant's days_from_civil). */
        internal fun civil(year: Int, month: Int, day: Int): Long {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = Math.floorDiv(y, 400L)
            val yoe = y - era * 400
            val mp = (month + 9) % 12
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146097 + doe - 719468
        }
    }
}
