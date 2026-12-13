package com.example.scanpro.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Whether the phone-files storage permission has been asked for before, so a refusal with "Don't ask again" can lead to
 * Settings. Same file and key as before the store existed.
 */
class PhoneFilesAccessPrefs(context: Context) {
    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var askedExternalStorage: Boolean
        get() = prefs.getBoolean(KEY_ASKED, false)
        set(value) = prefs.edit { putBoolean(KEY_ASKED, value) }

    companion object {
        const val FILE = "phone_files_access"
        const val KEY_ASKED = "asked_external_storage"
    }
}
