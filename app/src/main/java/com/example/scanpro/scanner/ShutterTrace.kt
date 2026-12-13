package com.example.scanpro.scanner

import android.os.Build
import android.os.Trace

/**
 * Trace sections for the `:macrobenchmark` module (T88): shutter press to the photo being added as a page, and shutter
 * press to the review screen being shown. They only mark a span in a system trace; they change no behaviour and cost
 * nothing measurable when no trace is recording. `Trace.beginAsyncSection` needs API 29; older phones record nothing.
 */
internal object ShutterTrace {
    const val TO_REVIEW = "ScanPro.shutterToReview"
    const val TO_PAGE = "ScanPro.shutterToPage"

    fun begin(name: String) {
        if (Build.VERSION.SDK_INT >= 29) Trace.beginAsyncSection(name, cookie(name))
    }

    fun end(name: String) {
        if (Build.VERSION.SDK_INT >= 29) Trace.endAsyncSection(name, cookie(name))
    }

    private fun cookie(name: String): Int = name.hashCode()
}
