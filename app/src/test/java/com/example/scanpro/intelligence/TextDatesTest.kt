package com.example.scanpro.intelligence

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextDatesTest {
    private fun dates(text: String) = TextDates.find(text).map { it.date }

    @Test
    fun `numeric dates are day first unless a part says otherwise`() {
        assertEquals(listOf(CalendarDate(2026, 12, 3)), dates("on 03/12/2026"))
        assertEquals(listOf(CalendarDate(2026, 12, 25)), dates("12/25/2026"))
        assertEquals(listOf(CalendarDate(2026, 12, 25)), dates("25-12-26"))
        assertEquals(listOf(CalendarDate(2026, 12, 25)), dates("25.12.2026"))
        assertEquals(listOf(CalendarDate(2026, 12, 25)), dates("2026-12-25"))
    }

    @Test
    fun `written dates in either order, with ordinals and full month names`() {
        assertEquals(listOf(CalendarDate(2026, 12, 12)), dates("12 Dec 2026"))
        assertEquals(listOf(CalendarDate(2026, 12, 12)), dates("12th December 2026"))
        assertEquals(listOf(CalendarDate(2026, 12, 12)), dates("Dec 12, 2026"))
        assertEquals(listOf(CalendarDate(2026, 9, 1)), dates("1 Sept 2026"))
    }

    @Test
    fun `things that look like dates but are not`() {
        assertEquals(emptyList<CalendarDate>(), dates("31/02/2026"))
        assertEquals(emptyList<CalendarDate>(), dates("price 1.2.3"))
        assertEquals(emptyList<CalendarDate>(), dates("amount 12.50.2026 total"))
        assertEquals(emptyList<CalendarDate>(), dates("5 may 2 times"))
    }

    @Test
    fun `Devanagari digits and several dates in order`() {
        assertEquals(listOf(CalendarDate(2026, 12, 12), CalendarDate(2027, 1, 5)), dates("१२/१२/२०२६ and 5 Jan 2027"))
    }

    @Test
    fun `calendar arithmetic`() {
        val d = CalendarDate(2026, 12, 31)
        assertEquals(CalendarDate(2027, 1, 1), d.plusDays(1))
        assertEquals(CalendarDate(2024, 2, 29), CalendarDate(2024, 3, 1).plusDays(-1))
        assertEquals(0L, CalendarDate(1970, 1, 1).epochDay)
        assertEquals(20_819L, CalendarDate(2027, 1, 1).epochDay)
        assertEquals("2026-12-31", d.toIso())
        assertEquals(d, CalendarDate.parseIso("2026-12-31"))
        assertNull(CalendarDate.parseIso("2026-13-01"))
        assertEquals("31 Dec 2026", d.format("d MMM yyyy", java.util.Locale.ENGLISH))
    }

    @Test
    fun `month first only when asked for and only when it can be`() {
        fun us(text: String) = TextDates.find(text, monthFirst = true).map { it.date }
        assertEquals(listOf(CalendarDate(2026, 4, 3)), dates("03/04/2026"))
        assertEquals(listOf(CalendarDate(2026, 3, 4)), us("03/04/2026"))
        assertEquals(listOf(CalendarDate(2026, 4, 15)), us("15/04/2026"))
        assertEquals(listOf(CalendarDate(2026, 4, 15)), us("04/15/2026"))
    }

    @Test
    fun `dollars alone do not make a document American`() {
        assertTrue(TextDates.monthFirst("Due Date: 02/05/2027\nAmount due \$120.00"))
        assertTrue(TextDates.monthFirst("Due 02/05/2027, was 04/25/2027. US\$120.00"))
        // Another country's dollars, or its business number.
        for (text in listOf("S\$120.00", "A\$120.00", "AU\$ 120.00", "NZ\$120.00", "HK\$120.00", "\$120.00 AUD", "SGD \$120.00", "CA\$120.00", "ABN 12 345 678 901\n\$120.00")) {
            assertFalse(text, TextDates.monthFirst("Due 02/05/2027\n$text"))
        }
        // A date that can only be day first settles the others.
        assertFalse(TextDates.monthFirst("Issued 25/04/2027\nDue 02/05/2027\n\$120.00"))
        assertFalse("no prices, no evidence", TextDates.monthFirst("Due 02/05/2027"))
        assertFalse(TextDates.monthFirst("Due 02/05/2027\n£120.00"))
    }
}
