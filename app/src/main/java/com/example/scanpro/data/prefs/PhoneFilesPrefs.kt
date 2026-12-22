package com.example.scanpro.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * How the lists of files are shown: grid or list for the phone files (same file and key as before the store existed), and
 * the sort chosen there and in Made with tools, so that opening Files afresh keeps them.
 */
class PhoneFilesPrefs(context: Context) {
    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var grid: Boolean
        get() = prefs.getBoolean(KEY_GRID, false)
        set(value) = prefs.edit { putBoolean(KEY_GRID, value) }

    /** The phone files' sort as the enum's name, with its direction; null: the default. */
    var sort: Pair<String, Boolean>?
        get() = prefs.getString(KEY_SORT, null)?.let { it to prefs.getBoolean(KEY_ASCENDING, false) }
        set(value) = prefs.edit { putString(KEY_SORT, value?.first); putBoolean(KEY_ASCENDING, value?.second ?: false) }

    /** Made with tools: grid or list, and its sort with its direction. */
    var madeGrid: Boolean
        get() = prefs.getBoolean(KEY_MADE_GRID, false)
        set(value) = prefs.edit { putBoolean(KEY_MADE_GRID, value) }
    var madeSort: Pair<String, Boolean>?
        get() = prefs.getString(KEY_MADE_SORT, null)?.let { it to prefs.getBoolean(KEY_MADE_ASCENDING, false) }
        set(value) = prefs.edit { putString(KEY_MADE_SORT, value?.first); putBoolean(KEY_MADE_ASCENDING, value?.second ?: false) }

    companion object {
        private const val KEY_SORT = "sort"
        private const val KEY_ASCENDING = "sort_ascending"
        private const val KEY_MADE_GRID = "made_grid"
        private const val KEY_MADE_SORT = "made_sort"
        private const val KEY_MADE_ASCENDING = "made_sort_ascending"
        const val FILE = "phone_files"
        const val KEY_GRID = "grid"
    }
}
