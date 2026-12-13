package com.example.scanpro

import android.os.Build
import android.os.StrictMode
import java.util.concurrent.Executor

/**
 * The StrictMode policies of debug builds (R137). Disk and network work on the main thread, and leaked files, cursors
 * and activities, go to logcat under the "StrictMode" tag; nothing is thrown, so a violation never stops a session.
 * [onViolation] is the test hook: a test or a debug tool passes a listener (Android 9 and later) and is told of each
 * violation as it happens, so a run can fail on one. There is deliberately no penaltyDeath, and release builds never
 * install this.
 */
internal object DebugStrictMode {
    fun install(onViolation: ((Throwable) -> Unit)? = null, executor: Executor = Executor { it.run() }) {
        val thread = StrictMode.ThreadPolicy.Builder()
            .detectDiskReads()
            .detectDiskWrites()
            .detectNetwork()
            .detectCustomSlowCalls()
            .penaltyLog()
        val vm = StrictMode.VmPolicy.Builder()
            .detectLeakedSqlLiteObjects()
            .detectLeakedClosableObjects()
            .detectActivityLeaks()
            .penaltyLog()
        if (onViolation != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            thread.penaltyListener(executor) { onViolation(it) }
            vm.penaltyListener(executor) { onViolation(it) }
        }
        StrictMode.setThreadPolicy(thread.build())
        StrictMode.setVmPolicy(vm.build())
    }
}
