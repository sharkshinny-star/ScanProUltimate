package com.example.scanpro.core.designsystem

import android.content.Context
import androidx.core.content.edit

/** The colours the user made with the palette, newest first and a few per kind of ink, kept on the phone between visits. */
internal object OwnColours {
    const val PEN = "pen"
    const val HIGHLIGHTER = "highlighter"
    const val MAX = 5
    private const val FILE = "own_colours"

    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(context: Context, kind: String): List<Int> =
        prefs(context).getString(kind, "").orEmpty().split(',').mapNotNull { it.toIntOrNull(16)?.let { rgb -> rgb or 0xFF000000.toInt() } }.take(MAX)

    /** Puts [colour] first and returns the list; picked again it only moves to the front. */
    fun add(context: Context, kind: String, colour: Int): List<Int> {
        val opaque = colour or 0xFF000000.toInt()
        val next = (listOf(opaque) + (read(context, kind) - opaque)).take(MAX)
        prefs(context).edit { putString(kind, next.joinToString(",") { "%06x".format(it and 0xFFFFFF) }) }
        return next
    }
}
