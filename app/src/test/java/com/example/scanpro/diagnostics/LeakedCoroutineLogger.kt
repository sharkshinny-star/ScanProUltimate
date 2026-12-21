package com.example.scanpro.diagnostics

import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.File
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Test-only diagnostic for the "UncaughtExceptionsBeforeTest" flake (LicenceScreenTest failed once in about seven full runs on
 * 2026-12-20 because an EARLIER test in the same JVM leaked a coroutine exception; the leaker was never found, and eight
 * full runs with this logger did not reproduce it). kotlinx.coroutines calls every service-loaded handler for a coroutine
 * exception nobody handled, so this appends the leaker's stack to `app/build/leaked-coroutines.log` (nothing else changes).
 * If a full run ever fails with `UncaughtExceptionsBeforeTest`, read that file first: its top frames name the code.
 */
class LeakedCoroutineLogger : AbstractCoroutineContextElement(CoroutineExceptionHandler), CoroutineExceptionHandler {
    override fun handleException(context: CoroutineContext, exception: Throwable) {
        runCatching {
            val text = buildString {
                append(System.currentTimeMillis()).append(" thread=").append(Thread.currentThread().name).append('\n')
                append(exception.stackTraceToString().lines().take(40).joinToString("\n")).append("\n----\n")
            }
            File(System.getProperty("scanpro.leakLog") ?: "${System.getProperty("user.dir")}/build/leaked-coroutines.log").apply { parentFile?.mkdirs() }.appendText(text)
        }
    }
}
