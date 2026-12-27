package com.example.scanpro.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Which translation languages the user has agreed to download a language pack for (asked once for each language, F215).
 * One boolean per language tag. Same file and keys as before the store existed.
 */
class TranslationDownloadPrefs(context: Context) {
    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isApproved(languageTag: String): Boolean = prefs.getBoolean(languageTag, false)

    fun approve(languageTag: String) = prefs.edit { putBoolean(languageTag, true) }

    /** Its pack was deleted: the next translation into it asks again before it downloads anything. */
    fun forget(languageTag: String) = prefs.edit { remove(languageTag) }

    companion object {
        const val FILE = "translation_downloads"
    }
}
