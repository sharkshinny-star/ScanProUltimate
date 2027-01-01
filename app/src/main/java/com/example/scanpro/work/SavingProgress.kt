package com.example.scanpro.work

/** Which page of [of] a scan's save is on, as [ImportScanWorker] reports it; one past the last page is the PDF being made. */
internal data class SavingProgress(val page: Int, val of: Int, /** A scan for its words. */ val text: Boolean = false) {
    /** The share of the work done: each page is one step and making the PDF is the last one. */
    val share: Float get() = if (of <= 0) 0f else ((page - 0.5f) / (of + 1)).coerceIn(0f, 1f)
}
