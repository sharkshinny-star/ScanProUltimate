package com.example.scanpro.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * What the PDF and image tools remember between runs (last script, level, format, sizes). Same file and keys as
 * before the store existed, so nothing is migrated. Keys live next to the tools that use them.
 */
class ToolUiPrefs(context: Context) {
    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getString(key: String, default: String?): String? = prefs.getString(key, default)

    fun putString(key: String, value: String) = prefs.edit { putString(key, value) }

    fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)

    fun putInt(key: String, value: Int) = prefs.edit { putInt(key, value) }

    fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    fun putBoolean(key: String, value: Boolean) = prefs.edit { putBoolean(key, value) }

    fun contains(key: String): Boolean = prefs.contains(key)

    /** Several values written together, in one asynchronous commit (the Tools page saves its lists this way). */
    fun edit(block: SharedPreferences.Editor.() -> Unit) = prefs.edit(action = block)

    companion object {
        const val FILE = "tools_ui"
    }
}
