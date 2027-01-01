package com.example.scanpro.data

import android.content.Context
import android.os.Build
import androidx.core.content.edit

/**
 * Whether new scans and the tools' files are also put in Download/ScanAnyTime on the phone (F1021). Off until the person says so:
 * such a copy can be seen by other apps. Asked once on Home, after a couple of scans, and changeable in Settings > Scanning.
 */
object PhoneCopySetting {
    private const val PREFS = "phone_copies"
    private const val KEY_ON = "on"
    private const val KEY_ASKED = "asked"
    private const val KEY_WAITING = "waiting"

    /** Asked from this many saved scans on. */
    const val ASK_AFTER_SCANS = 2

    /** Older Android would need a storage permission for this, which the app does not ask for. */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(context: Context): Boolean = isSupported && prefs(context).getBoolean(KEY_ON, false)

    /** Chosen on Home or in Settings: either way the question has its answer. */
    fun set(context: Context, on: Boolean) = prefs(context).edit { putBoolean(KEY_ON, on); putBoolean(KEY_ASKED, true); if (!on) remove(KEY_WAITING) }

    fun isQuestionDue(context: Context, completedScans: Int): Boolean =
        isSupported && completedScans >= ASK_AFTER_SCANS && !prefs(context).getBoolean(KEY_ASKED, false)

    /** Scans whose copy is made once their text is read, so the copy can be searched too. */
    @Synchronized
    fun waitFor(context: Context, documentId: String) =
        prefs(context).edit { putStringSet(KEY_WAITING, waiting(context) + documentId) }

    /** True once for a scan that was waiting. */
    @Synchronized
    fun takeWaiting(context: Context, documentId: String): Boolean {
        val now = waiting(context)
        if (documentId !in now) return false
        prefs(context).edit { putStringSet(KEY_WAITING, now - documentId) }
        return true
    }

    private fun waiting(context: Context): Set<String> = prefs(context).getStringSet(KEY_WAITING, null).orEmpty().toSet()
}
