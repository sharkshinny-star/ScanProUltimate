package com.example.scanpro.core.diagnostics

import android.util.Log
import com.example.scanpro.BuildConfig

/**
 * Warnings and errors that survive into release builds (R8 strips only `Log.v`, `Log.d` and `Log.i`).
 * File exceptions carry the full path in their message (`FileNotFoundException: /data/.../page_001.jpg`), and paths
 * hold document names, so in a release build only the exception classes are logged, never a message or a path.
 * Debug builds keep the full exception with its stack trace. Callers must not put paths or names in [message].
 */
object SafeLog {
    fun w(tag: String, message: String, error: Throwable? = null) {
        if (error != null && BuildConfig.DEBUG) Log.w(tag, message, error) else Log.w(tag, withSummary(message, error))
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        if (error != null && BuildConfig.DEBUG) Log.e(tag, message, error) else Log.e(tag, withSummary(message, error))
    }

    internal fun withSummary(message: String, error: Throwable?): String =
        if (error == null) message else "$message (${summary(error)})"

    /** The exception's class and its causes' classes, e.g. "IOException <- FileNotFoundException"; no messages. */
    internal fun summary(error: Throwable): String {
        val names = mutableListOf<String>()
        var current: Throwable? = error
        while (current != null && names.size < 5) {
            names += current.javaClass.simpleName.ifEmpty { "Throwable" }
            current = current.cause.takeIf { it !== current }
        }
        return names.joinToString(" <- ")
    }
}
