package com.example.scanpro.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * The camera screen's small remembered choices (flash, detect mode, grid, introductions seen, camera permission asked).
 * Same file and keys as before the store existed, so nothing is migrated. Reads are synchronous; the file is warmed
 * at start-up in `ScanProApplication`.
 */
class ScannerPrefs(context: Context) {
    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    fun getString(key: String, default: String?): String? = prefs.getString(key, default)

    fun contains(key: String): Boolean = prefs.contains(key)

    fun edit(block: SharedPreferences.Editor.() -> Unit) = prefs.edit(action = block)

    /** Forgets [keys] (Settings > Show introductions again). */
    fun remove(keys: Collection<String>) = prefs.edit { keys.forEach { remove(it) } }

    /** The underlying file, for helpers that take [SharedPreferences] directly. */
    fun raw(): SharedPreferences = prefs

    companion object {
        const val FILE = "scanner_prefs"
    }
}
