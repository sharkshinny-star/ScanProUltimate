package com.example.scanpro.scanner

import android.content.IntentSender
import com.example.scanpro.R
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions

/** What the compatibility scanner (Google's ML Kit document scanner) needs from the phone; a fake in tests. */
internal interface CompatScannerBackend {
    /** Google Play services is installed, enabled and recent enough. False on Huawei, many China ROMs and some old phones. */
    fun playServicesAvailable(): Boolean
    /** True when the scanner component is on the phone, false when it must be downloaded, null when that could not be found out. */
    fun checkModule(onResult: (Boolean?) -> Unit)
    /** Downloads the scanner component; [onResult] gets whether it is there afterwards. */
    fun installModule(onResult: (Boolean) -> Unit)
    /** The system scanner's start intent, or null when it cannot be had. */
    fun startIntent(onResult: (IntentSender?) -> Unit)
}

/**
 * Starting the compatibility scanner without ever crashing or leaving the user stuck (T51): no Play services, a missing
 * or still-downloading scanner component and a failing launch each end in a plain message that points back to the
 * built-in scanner, which is where this scanner is offered from.
 */
internal class CompatScannerFlow(
    private val backend: CompatScannerBackend,
    private val say: (Int) -> Unit,
    private val launch: (IntentSender) -> Unit
) {
    fun start() {
        val ready = runCatching { backend.playServicesAvailable() }.getOrDefault(false)
        if (!ready) { say(R.string.main_compat_scanner_no_play_services); return }
        val asked = runCatching {
            backend.checkModule { available ->
                if (available == false) download() else open() // null: could not tell, so try to open it
            }
        }
        if (asked.isFailure) say(R.string.main_compat_scanner_unavailable)
    }

    private fun download() {
        say(R.string.main_compat_scanner_downloading)
        val asked = runCatching { backend.installModule { done -> if (done) open() else say(R.string.main_compat_scanner_download_failed) } }
        if (asked.isFailure) say(R.string.main_compat_scanner_download_failed)
    }

    private fun open() {
        val asked = runCatching {
            backend.startIntent { sender ->
                if (sender == null) { say(R.string.main_compat_scanner_unavailable); return@startIntent }
                // A launch can still fail (no activity for it, a stale intent): a message, not a crash.
                if (runCatching { launch(sender) }.isFailure) say(R.string.main_compat_scanner_unavailable)
            }
        }
        if (asked.isFailure) say(R.string.main_compat_scanner_unavailable)
    }
}

/** The camera scanner takes 100 pages too, so the two never disagree about what fits. */
internal const val COMPAT_SCANNER_PAGE_LIMIT = 100

/**
 * Only what the app uses (T51): the pages as JPEG, with the crop, rotate and reorder tools and gallery import but no
 * scanner filters of its own (BASE), so the pages come back unfiltered and go through the same default filter and
 * clean-up as camera pages. The PDF the scanner can also make was never used when pages came back, and costs time.
 */
internal fun compatScannerOptions(): GmsDocumentScannerOptions = GmsDocumentScannerOptions.Builder()
    .setGalleryImportAllowed(true)
    .setPageLimit(COMPAT_SCANNER_PAGE_LIMIT)
    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
    .build()
