package com.example.scanpro.data

import android.content.Context
import androidx.core.content.edit

/**
 * When the app may ask for a rating (Google Play's in-app review since U3, F391): after the
 * [FIRST_ASK_AFTER_USES]nd thing done with it, a saved scan or a finished tool (the owner's rule of 2026-12-22; it was
 * the third scan and never on the day of install), then at most once every [REPEAT_AFTER_MS], and never twice within
 * [MIN_GAP_MS]. Pure, so it is unit-tested; [FeedbackPrompts] keeps it in SharedPreferences.
 *
 * @param completedScans scans saved as documents, in any camera mode.
 * @param toolRuns tools that finished with a result.
 * @param promptsShown how many times the sheet has been shown (submitted or dismissed both count).
 * @param lastShownAt when it was last shown, in epoch milliseconds; 0 if never.
 */
data class FeedbackSchedule(val completedScans: Int = 0, val promptsShown: Int = 0, val lastShownAt: Long = 0L, val toolRuns: Int = 0) {

    /** Whether to ask now, right after a scan's "Scan saved" sheet or a tool's result was closed. */
    fun due(now: Long): Boolean {
        if (completedScans + toolRuns < FIRST_ASK_AFTER_USES) return false
        // A clock set backwards counts as "just shown", so the user is never asked twice in a row.
        if (lastShownAt != 0L && now - lastShownAt < MIN_GAP_MS) return false
        return promptsShown == 0 || now - lastShownAt >= REPEAT_AFTER_MS
    }

    fun withCompletedScan(): FeedbackSchedule = copy(completedScans = completedScans + 1)

    fun withToolRun(): FeedbackSchedule = copy(toolRuns = toolRuns + 1)

    fun withShown(now: Long): FeedbackSchedule = copy(promptsShown = promptsShown + 1, lastShownAt = now)

    companion object {
        /** The first ask comes after this many saved scans and finished tools together. */
        const val FIRST_ASK_AFTER_USES = 2
        const val MIN_GAP_MS = 24L * 60 * 60 * 1000
        const val REPEAT_AFTER_MS = 30L * MIN_GAP_MS
        /** The rating ask never comes within a minute of a "Scan saved" sheet closing (U3). */
        const val AFTER_SCAN_SAVED_MS = 60_000L
    }
}

/** [FeedbackSchedule] kept in SharedPreferences and read synchronously, like [FirstRunHints]. */
object FeedbackPrompts {
    private const val PREFS = "feedback_prompts"
    private const val KEY_SCANS = "completed_scans"
    private const val KEY_SHOWN = "prompts_shown"
    private const val KEY_LAST = "last_shown_at"
    private const val KEY_TOOLS = "tool_runs"
    private const val KEY_SCAN_ASKED = "scan_question_asked"

    /**
     * "How did your scan turn out?" was asked since the app was started: Google Play's card then waits for another visit, so
     * the two never look like one question deciding the other (Play's rule against asking only happy people).
     */
    @Volatile var askedAboutScanThisVisit = false
        private set

    /** Whether to ask how the scan turned out: once, with the first scan saved (ever, or since this question came). */
    fun scanQuestionDue(context: Context): Boolean = !prefs(context).getBoolean(KEY_SCAN_ASKED, false)

    /** The question is on screen: answered, skipped or left alone, it is not asked again. */
    fun markScanQuestionShown(context: Context) {
        askedAboutScanThisVisit = true
        prefs(context).edit { putBoolean(KEY_SCAN_ASKED, true) }
    }

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): FeedbackSchedule = prefs(context).let {
        FeedbackSchedule(it.getInt(KEY_SCANS, 0), it.getInt(KEY_SHOWN, 0), it.getLong(KEY_LAST, 0L), it.getInt(KEY_TOOLS, 0))
    }

    private fun save(context: Context, schedule: FeedbackSchedule) = prefs(context).edit {
        putInt(KEY_SCANS, schedule.completedScans)
        putInt(KEY_SHOWN, schedule.promptsShown)
        putLong(KEY_LAST, schedule.lastShownAt)
        putInt(KEY_TOOLS, schedule.toolRuns)
    }

    /** A scan was saved as a document (any camera mode, or a scan handed over by another scanner). */
    @Synchronized
    fun recordCompletedScan(context: Context) = save(context, load(context).withCompletedScan())

    /** A tool finished and its result was closed. */
    @Synchronized
    fun recordToolRun(context: Context) = save(context, load(context).withToolRun())

    fun isDue(context: Context, now: Long = System.currentTimeMillis()): Boolean = load(context).due(now)

    /** The sheet is on screen: whatever the user does with it now, it counts as shown. */
    @Synchronized
    fun markShown(context: Context, now: Long = System.currentTimeMillis()) = save(context, load(context).withShown(now))
}
