package com.example.scanpro.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Launches a preference write. A failed write (storage full, rename refused) keeps the old value and is logged
 * instead of reaching the uncaught-exception handler and closing the app. Only [IOException] is caught, so
 * cancellation still propagates.
 */
fun CoroutineScope.launchPreferenceWrite(block: suspend () -> Unit): Job = launch {
    try {
        block()
    } catch (failed: IOException) {
        com.example.scanpro.core.diagnostics.SafeLog.w("ScanPro", "Preference not saved", failed)
    }
}
