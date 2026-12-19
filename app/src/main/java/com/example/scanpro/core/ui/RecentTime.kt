package com.example.scanpro.core.ui

/**
 * "2 min. ago", "3 hours ago", "Yesterday" or a short date ("9 Oct", "Oct 9"; "Oct 2025" for an earlier year): when,
 * the way the phone says it in its own language. Short because a full date ("October 9, 2026") was always cut on the
 * narrow cards.
 */
fun recentTime(time: Long, now: Long, justNow: String? = null): String {
    // Under a minute the phone's own wording is "0 min. ago"; a caller with a translated "Just now" passes it (UX audit 2026-12-19, item 12).
    if (justNow != null && now - time in 0 until android.text.format.DateUtils.MINUTE_IN_MILLIS) return justNow
    val year = java.util.Calendar.getInstance()
    year.timeInMillis = time
    val then = year.get(java.util.Calendar.YEAR)
    year.timeInMillis = now
    if (now - time >= android.text.format.DateUtils.WEEK_IN_MILLIS && then != year.get(java.util.Calendar.YEAR)) {
        // The context is only read for times of day, which this does not show.
        return android.text.format.DateUtils.formatDateTime(
            null,
            time,
            android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_NO_MONTH_DAY or android.text.format.DateUtils.FORMAT_ABBREV_MONTH or android.text.format.DateUtils.FORMAT_SHOW_YEAR
        )
    }
    return android.text.format.DateUtils.getRelativeTimeSpanString(
        time,
        now,
        android.text.format.DateUtils.MINUTE_IN_MILLIS,
        android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH
    ).toString()
}
