package com.example.scanpro.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.intelligence.TextDates
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Due, expiry and renewal dates found in a document's text (W8-D). The reading is pure text in, dates out: it never
 * schedules anything. A date counts only when a word such as "due", "expires", "valid until" or "renewal" comes before it on
 * its line (or alone on the line above it), with no other date in between, so an "invoice date" next to a "due date" is
 * told apart. Numeric dates are read day first, or month first in a document from the United States (see [TextDates.monthFirst]).
 */
object ReminderDates {
    data class Candidate(val date: CalendarDate, val line: String)

    private val keyword = Regex(
        "(?i)(?<![\\p{L}])(?:due|expiry|expires|expiring|expire|expired?\\s+on|expiration|valid\\s+(?:until|till|upto|up\\s+to|thru|through)|" +
            "renewal|renews|renew|last\\s+date|deadline|pay(?:able)?\\s+(?:by|before)|submit\\s+by|apply\\s+by|return\\s+by|use\\s+by|best\\s+before)(?![\\p{L}])"
    )

    /** How far back from a date a keyword may sit, in characters. */
    private const val WINDOW = 40

    /** A date this far ahead is more likely a misread year than a deadline. */
    private const val MAX_DAYS_AHEAD = 3660

    /** Future dates (after [today]) that follow such a word, soonest first, each date once. */
    fun find(text: String, today: CalendarDate): List<Candidate> {
        val lines = TextDates.asciiDigits(text.take(MAX_TEXT_CHARS)).lines()
        val limit = today.plusDays(MAX_DAYS_AHEAD)
        val monthFirst = TextDates.monthFirst(text.take(MAX_TEXT_CHARS))
        val out = ArrayList<Candidate>()
        lines.forEachIndexed { index, line ->
            var previousEnd = 0
            for (found in TextDates.find(line, monthFirst)) {
                val before = line.substring(previousEnd, found.start).takeLast(WINDOW)
                val labelAbove = before.isBlank() && previousEnd == 0 &&
                    lines.getOrNull(index - 1)?.trim()?.let { it.length <= 32 && keyword.containsMatchIn(it) && TextDates.find(it).isEmpty() } == true
                if ((keyword.containsMatchIn(before) || labelAbove) && found.date > today && found.date <= limit) {
                    out += Candidate(found.date, line.trim())
                }
                previousEnd = found.end
            }
        }
        return out.sortedBy { it.date }.distinctBy { it.date }
    }

    /** The soonest such date, or null. */
    fun soonest(text: String, today: CalendarDate): Candidate? = find(text, today).firstOrNull()

    private const val MAX_TEXT_CHARS = 30_000
}

/** Where a reminder is queued: WorkManager in the app, a plain recorder in tests. */
interface ReminderQueue {
    fun enqueue(uniqueName: String, delayMs: Long, documentId: String, due: CalendarDate, lead: Int)
    fun cancel(uniqueName: String)
    suspend fun isQueued(uniqueName: String): Boolean
}

internal class WorkReminderQueue(context: Context) : ReminderQueue {
    // Looked up on first use, so a screen that only might show "Cancel reminder" doesn't need WorkManager to exist yet.
    private val appContext = context.applicationContext
    private val work by lazy { WorkManager.getInstance(appContext) }

    override fun enqueue(uniqueName: String, delayMs: Long, documentId: String, due: CalendarDate, lead: Int) {
        // Plain delayed work: no exact-alarm permission, and WorkManager keeps it across restarts. A reminder may come a
        // few minutes late, never early.
        val request = OneTimeWorkRequestBuilder<DateReminderWorker>()
            .setInitialDelay(delayMs.coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(DateReminderWorker.KEY_DOCUMENT to documentId, DateReminderWorker.KEY_DUE to due.toIso(), DateReminderWorker.KEY_LEAD to lead))
            .build()
        work.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancel(uniqueName: String) {
        work.cancelUniqueWork(uniqueName)
    }

    override suspend fun isQueued(uniqueName: String): Boolean =
        work.getWorkInfosForUniqueWorkFlow(uniqueName).first().any { !it.state.isFinished }
}

/**
 * "Remind me on 12 Jan" and "the day before". Nothing is scheduled except by a tap: [schedule] is called from the chip.
 * The notice comes at 09:00 local time on the day (or the day before), shows no document name, and opens the document.
 * Each document has at most one reminder per kind (the day, the day before); asking again replaces it.
 *
 * Where it is used: the chips in the "scan saved" sheet; [cancelAll] is called from the document's menu and from the recycle
 * bin when a document is deleted for good (a purge by age leaves its reminder to the worker, which shows nothing for a missing document), and [hasReminder] decides whether the menu shows "Cancel reminder".
 */
class DateReminders internal constructor(
    private val queue: ReminderQueue,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> TimeZone = { TimeZone.getDefault() }
) {
    constructor(context: Context) : this(WorkReminderQueue(context))

    /** One moment a reminder can be set for: [lead] 0 is the day itself, 1 the day before; [atMs] is 09:00 local. */
    data class Slot(val lead: Int, val day: CalendarDate, val atMs: Long)

    /** The reminders still possible for [due]: those whose time has not passed. Today's date offers none for the day before. */
    fun slots(due: CalendarDate): List<Slot> = slots(due, clock(), zone())

    /** Queues the reminder; false (nothing queued) when its time has already passed. */
    fun schedule(documentId: String, due: CalendarDate, lead: Int): Boolean {
        val now = clock()
        val slot = slots(due, now, zone()).firstOrNull { it.lead == lead } ?: return false
        queue.enqueue(uniqueName(documentId, lead), slot.atMs - now, documentId, due, lead)
        return true
    }

    fun cancel(documentId: String, lead: Int) = queue.cancel(uniqueName(documentId, lead))

    /** Cancels every reminder of the document (both kinds). Safe when there are none. */
    fun cancelAll(documentId: String) = LEADS.forEach { cancel(documentId, it) }

    /** [cancelAll] for several documents: for "Delete for ever" and "Empty recycle bin". */
    fun cancelAll(documentIds: Collection<String>) = documentIds.forEach(::cancelAll)

    suspend fun isScheduled(documentId: String, lead: Int): Boolean = queue.isQueued(uniqueName(documentId, lead))

    /** True when the document has a reminder waiting: for its menu's "Cancel reminder". */
    suspend fun hasReminder(documentId: String): Boolean = LEADS.any { isScheduled(documentId, it) }

    /** The wording of a reminder notice: the date is today, tomorrow, or already past (the phone ran the reminder late). */
    enum class Notice { TODAY, TOMORROW, PASSED }

    companion object {
        val LEADS = listOf(0, 1)
        const val HOUR_OF_DAY = 9

        /** A reminder that wakes this many days after its due day still says so; later than that it stays silent. */
        internal const val PASSED_MAX_DAYS = 30

        /** Standard Android may hold a job of a rarely used app for about a day, so only a longer wait counts. */
        internal const val HELD_BACK_AFTER_MS = 36L * 60 * 60 * 1000

        fun uniqueName(documentId: String, lead: Int) = "scanpro-date-reminder-$documentId-$lead"

        internal fun slots(due: CalendarDate, nowMs: Long, zone: TimeZone): List<Slot> = LEADS.mapNotNull { lead ->
            val day = due.plusDays(-lead)
            val at = day.atHourMillis(HOUR_OF_DAY, zone)
            Slot(lead, day, at).takeIf { at > nowMs }
        }

        /** False once the due day is over: the reminder can then only say that the date has passed. */
        internal fun stillUseful(due: CalendarDate, nowMs: Long, zone: TimeZone): Boolean =
            nowMs < due.plusDays(1).atHourMillis(0, zone)

        /**
         * What a reminder that wakes at [nowMs] should say, or null to show nothing. WorkManager can run the day-before
         * reminder late (Doze, a phone switched off overnight, battery restrictions), even on the due day itself: then it
         * says "today", or nothing at all when the day's own reminder is still queued ([dayReminderQueued]), so the user
         * never gets "tomorrow" on the day, or two notices for one date. A rarely used app's work can be held for days: once
         * the due day is over the notice says that the date has passed, for up to [PASSED_MAX_DAYS] days.
         */
        internal fun noticeFor(
            due: CalendarDate,
            lead: Int,
            nowMs: Long,
            zone: TimeZone,
            dayReminderQueued: Boolean
        ): Notice? {
            val daysLate = CalendarDate.today(nowMs, zone).epochDay - due.epochDay
            if (lead != 0 && daysLate >= 0 && dayReminderQueued) return null
            if (!stillUseful(due, nowMs, zone)) return if (daysLate <= PASSED_MAX_DAYS) Notice.PASSED else null
            return if (lead == 0 || daysLate >= 0) Notice.TODAY else Notice.TOMORROW
        }

        /** How long after its own 09:00 slot a reminder runs at [nowMs]. */
        internal fun lateMs(due: CalendarDate, lead: Int, nowMs: Long, zone: TimeZone): Long =
            nowMs - due.plusDays(-lead).atHourMillis(HOUR_OF_DAY, zone)

        /**
         * Whether the phone held the reminder back: it is [HELD_BACK_AFTER_MS] or more late, and the phone has been on for
         * all that time ([uptimeMs] since it started), so a phone that was switched off is not blamed.
         */
        internal fun heldBack(lateMs: Long, uptimeMs: Long): Boolean = lateMs >= HELD_BACK_AFTER_MS && uptimeMs >= lateMs
    }
}

/**
 * Posts one date reminder when its time comes. It shows nothing if the document has gone or is in the bin (so a binned
 * document stops reminding; one restored from the bin before the day does not), if the notification permission or switch is
 * off ([AppNotifications] checks), or if the day passed more than [DateReminders.PASSED_MAX_DAYS] days ago. A reminder the
 * phone held back for long also gives the one-time notice about battery settings ([BackgroundStopNotice]).
 */
@HiltWorker
class DateReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: DocumentRepository,
    private val notifications: AppNotifications
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_DOCUMENT) ?: return Result.success()
        val due = inputData.getString(KEY_DUE)?.let(CalendarDate::parseIso) ?: return Result.success()
        val lead = inputData.getInt(KEY_LEAD, 0)
        val now = System.currentTimeMillis()
        val zone = TimeZone.getDefault()
        // Only a day-before reminder that runs late, on the due day or after it, needs to know whether the day's own one is queued.
        val lateDayBefore = lead == 1 && CalendarDate.today(now, zone) >= due
        val dayReminderQueued = lateDayBefore &&
            WorkReminderQueue(applicationContext).isQueued(DateReminders.uniqueName(id, 0))
        val notice = DateReminders.noticeFor(due, lead, now, zone, dayReminderQueued) ?: return Result.success()
        val document = try {
            repository.loadDocument(id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result.retry()
        }
        if (document == null || document.isTrashed) return Result.success()
        notifications.documentDateReminder(
            id,
            due.format(),
            dayBefore = notice == DateReminders.Notice.TOMORROW,
            passed = notice == DateReminders.Notice.PASSED
        )
        if (DateReminders.heldBack(DateReminders.lateMs(due, lead, now, zone), BackgroundStopNotice.elapsedNow())) {
            runCatching {
                BackgroundStopNotice.note(applicationContext, BackgroundStopNotice.Cause.REMINDER_LATE)
                BackgroundStopNotice.deliver(applicationContext, null, notifications)
            }
        }
        return Result.success()
    }

    companion object {
        const val KEY_DOCUMENT = "documentId"
        const val KEY_DUE = "due"
        const val KEY_LEAD = "lead"
    }
}
