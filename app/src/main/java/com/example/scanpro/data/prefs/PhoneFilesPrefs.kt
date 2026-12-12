package com.example.scanpro.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** The phone-files list's own option: grid or list layout. Same file and key as before the store existed. */
class PhoneFilesPrefs(context: Context) {
    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var grid: Boolean
        get() = prefs.getBoolean(KEY_GRID, false)
        set(value) = prefs.edit { putBoolean(KEY_GRID, value) }

    companion object {
        const val FILE = "phone_files"
        const val KEY_GRID = "grid"
    }
}
