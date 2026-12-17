package com.example.scanpro.core.text

import com.example.scanpro.R

/**
 * True when [error], or anything it was caused by, is the file system reporting that the device is full. The system's
 * text is the only portable signal: Android words it "write failed: ENOSPC (No space left on device)". A message the app
 * wrote itself ([UserFacingException]) is never the file system's, and reading it needs the app's strings.
 */
fun isOutOfSpace(error: Throwable): Boolean = generateSequence(error) { it.cause }.any {
    it !is UserFacingException && it.message.orEmpty().let { text ->
        text.contains("ENOSPC") || text.contains("No space left on device", ignoreCase = true) ||
            // SQLite's own "disk is full" (the database write at the last step of a save): SQLITE_FULL, code 13.
            text.contains("SQLITE_FULL") || text.contains("database or disk is full", ignoreCase = true)
    } || it is android.database.sqlite.SQLiteFullException
}

/** True when [error], or anything it was caused by, is the app running out of memory (a huge page image, a large PDF). */
fun isOutOfMemory(error: Throwable): Boolean = generateSequence(error) { it.cause }.any { it is OutOfMemoryError }

/**
 * The plain message for [error] when the phone is full or the app ran out of memory, else null. Tools and background
 * jobs show an error's own text, which for a full phone is the system's English line and for a lack of memory the
 * runtime's "Failed to allocate a … byte allocation" (T3), neither something a person can act on.
 */
fun outOfSpaceMessageRes(error: Throwable): Int? = when {
    isOutOfSpace(error) -> R.string.err_no_space
    isOutOfMemory(error) -> R.string.msg_tools_out_of_memory
    else -> null
}
