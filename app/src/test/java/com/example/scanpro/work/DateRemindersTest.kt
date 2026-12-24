package com.example.scanpro.work

import com.example.scanpro.intelligence.CalendarDate
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W8-D: finding due, expiry and renewal dates in text, and queueing and cancelling the reminder for one. */
class DateRemindersTest {
    private val today = CalendarDate(2026, 12, 17)
    private fun found(text: String) = ReminderDates.find(text, today).map { it.date }

    @Test
    fun `Indian dd-mm-yyyy due date`() {
        assertEquals(listOf(CalendarDate(2027, 1, 5)), found("Invoice Date: 01/12/2026\nDue Date: 05/01/2027\nTotal Rs. 2,360.00"))
    }

    @Test
    fun `UK and written dates after due by, expires on, valid until`() {
        assertEquals(listOf(CalendarDate(2027, 1, 5)), found("Payment due by 5 January 2027"))
        assertEquals(listOf(CalendarDate(2027, 3, 14)), found("Your policy expires on 14th March 2027."))
        assertEquals(listOf(CalendarDate(2027, 6, 30)), found("Valid till: 30-06-2027"))
        assertEquals(listOf(CalendarDate(2026, 12, 24)), found("Please pay before Dec 24, 2026"))
        assertEquals(listOf(CalendarDate(2027, 2, 12)), found("Due by 12 Feb 2027"))
    }

    @Test
    fun `a keyword alone on the line above labels the date below`() {
        assertEquals(listOf(CalendarDate(2027, 2, 15)), found("Policy 4411\nRenewal date\n15 Feb 2027"))
    }

    @Test
    fun `an issue date beside an expiry date is told apart`() {
        assertEquals(listOf(CalendarDate(2030, 1, 1)), found("Date of Issue 01/01/2020   Date of Expiry 01/01/2030"))
        assertEquals(listOf(CalendarDate(2027, 1, 5)), found("Invoice date 20/12/2026 Due by 05/01/2027"))
    }

    @Test
    fun `dates in the past, today, far away or without a keyword are ignored`() {
        assertEquals(emptyList<CalendarDate>(), found("Due 12 Dec 2026"))
        assertEquals(emptyList<CalendarDate>(), found("Due 17/12/2026"))
        assertEquals(emptyList<CalendarDate>(), found("Expires 01/01/2099"))
        assertEquals(emptyList<CalendarDate>(), found("Meeting on 20/12/2026 at the office"))
        assertEquals(emptyList<CalendarDate>(), found("overdue notice 20/12/2026"))
        assertNull(ReminderDates.soonest("", today))
    }

    @Test
    fun `several dates come back soonest first, each once, and the soonest is offered`() {
        val text = "Renewal 20/03/2027\nDue by 05/01/2027\nDue 05/01/2027"
        assertEquals(listOf(CalendarDate(2027, 1, 5), CalendarDate(2027, 3, 20)), found(text))
        assertEquals(CalendarDate(2027, 1, 5), ReminderDates.soonest(text, today)?.date)
    }

    // ---- scheduling ----------------------------------------------------------------------------------------------------

    private class FakeQueue : ReminderQueue {
        data class Entry(val delayMs: Long, val documentId: String, val due: CalendarDate, val lead: Int)
        val queued = linkedMapOf<String, Entry>()
        override fun enqueue(uniqueName: String, delayMs: Long, documentId: String, due: CalendarDate, lead: Int) {
            queued[uniqueName] = Entry(delayMs, documentId, due, lead)
        }
        override fun cancel(uniqueName: String) { queued.remove(uniqueName) }
        override suspend fun isQueued(uniqueName: String) = uniqueName in queued
    }

    private val utc = TimeZone.getTimeZone("UTC")
    private val now = CalendarDate(2026, 12, 17).atHourMillis(10, utc)
    private val queue = FakeQueue()
    private val reminders = DateReminders(queue, { now }, { utc })
    private val hour = 3_600_000L

    @Test
    fun `the day and the day before come at 09-00 local time`() {
        val slots = reminders.slots(CalendarDate(2026, 12, 19))
        assertEquals(listOf(0, 1), slots.map { it.lead })
        assertEquals(CalendarDate(2026, 12, 19), slots[0].day)
        assertEquals(CalendarDate(2026, 12, 18), slots[1].day)
        assertEquals(CalendarDate(2026, 12, 19).atHourMillis(9, utc), slots[0].atMs)
    }

    @Test
    fun `scheduling queues one delayed job per kind and never earlier than its time`() {
        assertTrue(reminders.schedule("doc1", CalendarDate(2026, 12, 19), 0))
        assertTrue(reminders.schedule("doc1", CalendarDate(2026, 12, 19), 1))
        val day = queue.queued.getValue(DateReminders.uniqueName("doc1", 0))
        val before = queue.queued.getValue(DateReminders.uniqueName("doc1", 1))
        assertEquals(47 * hour, day.delayMs)
        assertEquals(23 * hour, before.delayMs)
        assertEquals("doc1", day.documentId)
        assertEquals(CalendarDate(2026, 12, 19), day.due)
        assertEquals(1, before.lead)
    }

    @Test
    fun `a reminder whose time has passed is not queued`() {
        // Due tomorrow: the day before is today at 09:00, and it is 10:00 now.
        assertEquals(listOf(0), reminders.slots(CalendarDate(2026, 12, 18)).map { it.lead })
        assertFalse(reminders.schedule("doc1", CalendarDate(2026, 12, 18), 1))
        assertTrue(queue.queued.isEmpty())
        assertEquals(emptyList<DateReminders.Slot>(), reminders.slots(CalendarDate(2026, 12, 17)))
    }

    @Test
    fun `asking again for the same document and kind replaces the first, other documents are separate`() {
        reminders.schedule("doc1", CalendarDate(2026, 12, 19), 0)
        reminders.schedule("doc1", CalendarDate(2026, 12, 25), 0)
        reminders.schedule("doc2", CalendarDate(2026, 12, 19), 0)
        assertEquals(2, queue.queued.size)
        assertEquals(CalendarDate(2026, 12, 25), queue.queued.getValue(DateReminders.uniqueName("doc1", 0)).due)
    }

    @Test
    fun `cancel removes one kind, cancelAll both, and neither touches another document`() = runBlocking {
        reminders.schedule("doc1", CalendarDate(2026, 12, 25), 0)
        reminders.schedule("doc1", CalendarDate(2026, 12, 25), 1)
        reminders.schedule("doc2", CalendarDate(2026, 12, 25), 0)
        assertTrue(reminders.hasReminder("doc1"))
        reminders.cancel("doc1", 1)
        assertTrue(reminders.isScheduled("doc1", 0))
        assertFalse(reminders.isScheduled("doc1", 1))
        reminders.cancelAll("doc1")
        assertFalse(reminders.hasReminder("doc1"))
        assertTrue(reminders.hasReminder("doc2"))
        reminders.cancelAll("never-had-one")
        assertEquals(1, queue.queued.size)
    }

    @Test
    fun `cancelling for a list of deleted documents removes all their reminders and no other (m8)`() = runBlocking {
        reminders.schedule("doc1", CalendarDate(2026, 12, 25), 0)
        reminders.schedule("doc1", CalendarDate(2026, 12, 25), 1)
        reminders.schedule("doc2", CalendarDate(2026, 12, 25), 0)
        reminders.schedule("doc3", CalendarDate(2026, 12, 25), 0)
        reminders.cancelAll(listOf("doc1", "doc2"))
        assertFalse(reminders.hasReminder("doc1"))
        assertFalse(reminders.hasReminder("doc2"))
        assertTrue(reminders.hasReminder("doc3"))
    }

    @Test
    fun `every reminder notification has its own tag, so two documents never share one (m10)`() {
        val tags = (1..5000).flatMap { n ->
            listOf(true, false).map { com.example.scanpro.core.notifications.AppNotifications.documentReminderTag("doc-$n", it) }
        }
        assertEquals(tags.size, tags.toSet().size)
    }

    @Test
    fun `a reminder that wakes after its day is over is out of date`() {
        val due = CalendarDate(2026, 12, 19)
        assertTrue(DateReminders.stillUseful(due, due.atHourMillis(9, utc), utc))
        assertTrue(DateReminders.stillUseful(due, due.atHourMillis(23, utc), utc))
        assertFalse(DateReminders.stillUseful(due, due.plusDays(1).atHourMillis(0, utc), utc))
    }

    @Test
    fun `a due date on a bill in dollars has its month first`() {
        assertEquals(listOf(CalendarDate(2027, 2, 5)), found("Due Date: 02/05/2027\nAmount due \$120.00"))
        assertEquals(listOf(CalendarDate(2027, 5, 2)), found("Due Date: 02/05/2027\nAmount due Rs. 120.00"))
    }

    @Test
    fun `a due date on an Australian bill has its day first`() {
        assertEquals(listOf(CalendarDate(2027, 5, 2)), found("ABN 12 345 678 901\nDue Date: 02/05/2027\nAmount due \$120.00"))
        assertEquals(listOf(CalendarDate(2027, 5, 2)), found("Issued 25/04/2026\nDue Date: 02/05/2027\nAmount due \$120.00"))
    }

    @Test
    fun `a day-before reminder that runs late on the due day says today, or nothing when the day's own is queued`() {
        val due = CalendarDate(2027, 1, 12)
        val late = due.atHourMillis(8, utc)
        assertEquals(DateReminders.Notice.TODAY, DateReminders.noticeFor(due, 1, late, utc, dayReminderQueued = false))
        assertNull(DateReminders.noticeFor(due, 1, late, utc, dayReminderQueued = true))
        assertEquals(
            DateReminders.Notice.TOMORROW,
            DateReminders.noticeFor(due, 1, due.plusDays(-1).atHourMillis(9, utc), utc, dayReminderQueued = true)
        )
        assertEquals(DateReminders.Notice.TODAY, DateReminders.noticeFor(due, 0, due.atHourMillis(9, utc), utc, dayReminderQueued = false))
    }

    @Test
    fun `a reminder that runs after its day says the date has passed, for 30 days, once per date`() {
        val due = CalendarDate(2027, 1, 12)
        fun notice(lead: Int, daysLate: Int, hour: Int, queued: Boolean = false) =
            DateReminders.noticeFor(due, lead, due.plusDays(daysLate).atHourMillis(hour, utc), utc, dayReminderQueued = queued)
        for (lead in DateReminders.LEADS) {
            assertEquals(DateReminders.Notice.PASSED, notice(lead, 1, 0))
            assertEquals(DateReminders.Notice.PASSED, notice(lead, 30, 23))
            assertNull(notice(lead, 31, 0))
        }
        assertNull("the day's own reminder will say it", notice(1, 1, 9, queued = true))
        assertEquals(DateReminders.Notice.PASSED, notice(0, 1, 9, queued = true))
    }

    @Test
    fun `only a reminder over 36 hours late on a phone that was on counts as held back`() {
        val hour = 60L * 60 * 1000
        assertFalse(DateReminders.heldBack(35 * hour, 100 * hour))
        assertTrue(DateReminders.heldBack(36 * hour, 36 * hour))
        assertFalse("the phone was off for part of the wait", DateReminders.heldBack(36 * hour, 35 * hour))
        // Each kind is measured from its own 09:00.
        val due = CalendarDate(2027, 1, 12)
        val now = due.plusDays(1).atHourMillis(21, utc)
        assertEquals(36 * hour, DateReminders.lateMs(due, 0, now, utc))
        assertEquals(60 * hour, DateReminders.lateMs(due, 1, now, utc))
    }
}
