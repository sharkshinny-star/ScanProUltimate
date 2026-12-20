package com.example.scanpro.data

import android.content.Context
import androidx.core.content.edit

/**
 * One-time introductions for people new to the app (F146): the illustrated dialog a PDF tool shows the first time it
 * is opened, and the short tour of Home, Files and Tools after the welcome. (The camera's mode explainers keep their
 * own "Don't remind me again" switches in the scanner's preferences.)
 *
 * Armed only when the welcome is finished, so someone updating from an older version, who already knows the app, is
 * not walked through it again. Settings > Show introductions again re-arms everything. Kept in SharedPreferences and
 * read synchronously, so whether a dialog shows is decided in the same frame as the screen and it never pops in late.
 */
object FirstRunHints {
    /** The tour of Home, Files and Tools, shown on Home after the welcome. */
    const val HOME_TOUR = "home_tour"

    /** Android 13+'s notification permission, asked once after the first scan is saved (U1, camera first). */
    const val NOTIFICATIONS_AFTER_FIRST_SAVE = "notify_after_first_save"

    /** Opening the scanner once, straight after the tour, so a new user's first act is to scan a page. */
    const val CAMERA_FIRST = "camera_first"

    /**
     * True once, for someone new who has just finished or skipped the tour: the scanner should open now. Needs the
     * hints to be armed (so an updated install with documents never sees it) and is spent on the first answer, so a
     * denied camera permission cannot bring it back round. [reset] spends it too: "Show introductions again" re-shows
     * the tour but never throws someone into the camera. The welcome's "Scan your first page" spends it as well.
     */
    fun takeCameraFirst(context: Context): Boolean {
        if (!isDue(context, CAMERA_FIRST)) return false
        markSeen(context, CAMERA_FIRST)
        return true
    }

    /** The one-line tip the Share sheet shows the first time it opens (H18). */
    const val SHARE_SHEET = "share_sheet"

    /** The line above the Files list, the first time it is shown as a list: rows can be swiped (read with [isUnseen]). */
    const val FILES_SWIPE = "files_swipe"

    /** The introduction a tool shows the first time it is opened. */
    fun toolKey(toolId: String) = "tool_$toolId"

    /** A tool's "How it works" card, which is open the first time the tool's page is shown and folded from then on. */
    fun demoKey(toolId: String) = "demo_$toolId"

    private const val PREFS = "first_run_hints"
    private const val KEY_ARMED = "armed"
    private const val SEEN_PREFIX = "seen_"

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Whether the hint [key] should show now: hints are armed and this one has not been seen. */
    fun isDue(context: Context, key: String): Boolean {
        val prefs = prefs(context)
        return prefs.getBoolean(KEY_ARMED, false) && !prefs.getBoolean(SEEN_PREFIX + key, false)
    }

    /** Edit PDF's note on the first tap on a scanned page (R7: once ever, not once per session). */
    const val DOC_SCAN_NOTE = "doc_scan_note"

    /** Whether [key] has not been seen yet, armed or not: for a note that explains a feature rather than introduces the app. */
    fun isUnseen(context: Context, key: String): Boolean = !prefs(context).getBoolean(SEEN_PREFIX + key, false)

    /** Called on every way out of a hint (its buttons, Back, a tap outside), so it never comes back by itself. */
    fun markSeen(context: Context, key: String) = prefs(context).edit { putBoolean(SEEN_PREFIX + key, true) }

    /** The welcome is finished: this is someone new, so the hints may show from now on. Hints already seen stay seen. */
    fun arm(context: Context) = prefs(context).edit { putBoolean(KEY_ARMED, true) }

    /** Settings > Show introductions again: every hint shows once more. */
    fun reset(context: Context) = prefs(context).edit {
        clear()
        putBoolean(KEY_ARMED, true)
        putBoolean(SEEN_PREFIX + CAMERA_FIRST, true)
    }
}
