package com.example.scanpro.scanner

import android.content.IntentSender
import com.example.scanpro.R
import com.example.scanpro.data.ScannerEngine
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import kotlinx.coroutines.launch

/** Where the scanner component's download stands (T54-03). */
internal enum class ModuleState {
    /** It was on the phone already: open the scanner now. */
    ALREADY_INSTALLED,
    /** Pending, downloading, paused or installing: not usable yet. */
    DOWNLOADING,
    /** Installed. Only now may the scanner be opened. */
    COMPLETED,
    FAILED,
    CANCELED
}

/** What Google ML Kit AI Scanner needs from the phone; a fake in tests. */
internal interface CompatScannerBackend {
    /** Google Play services is installed, enabled and recent enough. False on Huawei, many China ROMs and some old phones. */
    fun playServicesAvailable(): Boolean
    /** True when the scanner component is on the phone, false when it must be downloaded, null when that could not be found out. */
    fun checkModule(onResult: (Boolean?) -> Unit)
    /**
     * Asks for the component and reports its progress to [onState], possibly many times and later than this call returns.
     * An accepted request is not an installed component: only [ModuleState.ALREADY_INSTALLED] and [ModuleState.COMPLETED]
     * mean it can be opened.
     */
    fun installModule(onState: (ModuleState) -> Unit)
    /** The system scanner's start intent, or null when it cannot be had. */
    fun startIntent(onResult: (IntentSender?) -> Unit)
}

/** The persistent "getting the scanner" notice with its Stop button (T54-05); [end] may be called any number of times. */
internal interface DownloadNotice {
    /** Shows the notice; [onStopped] runs if the user stops it, [onTimeout] if it has gone on for [DOWNLOAD_TIME_LIMIT_MS]. */
    fun begin(onStopped: () -> Unit, onTimeout: () -> Unit)
    fun end()
}

/** A download that has not finished in two minutes (offline, or a network Play services waits for) is given up on (T55-02). */
internal const val DOWNLOAD_TIME_LIMIT_MS = 120_000L

/**
 * Starting Google ML Kit AI Scanner without ever crashing or leaving the user stuck: no Play services, a missing or
 * still-downloading scanner component and a failing launch each end in a plain message that names ScanPro Native Camera
 * as the other choice. The scanner is opened only once its component is really installed, a download in progress shows
 * a notice, and tapping again meanwhile does not start a second one.
 */
internal class CompatScannerFlow(
    private val backend: CompatScannerBackend,
    private val say: (Int) -> Unit,
    private val launch: (IntentSender) -> Unit,
    private val notice: DownloadNotice = object : DownloadNotice {
        override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) = Unit
        override fun end() = Unit
    }
) {
    @Volatile private var downloading = false
    @Volatile private var attempt = 0

    fun start() {
        if (downloading) { say(R.string.main_compat_scanner_download_pending); return }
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
        if (downloading) { say(R.string.main_compat_scanner_download_pending); return }
        val mine = ++attempt
        downloading = true
        say(R.string.main_compat_scanner_downloading)
        notice.begin(
            // The user stopped it: later reports of this download are ignored.
            onStopped = { if (attempt == mine) { attempt++; downloading = false } },
            // Gave up waiting: the same, and the user is told to check the connection.
            onTimeout = { if (attempt == mine) { attempt++; downloading = false; say(R.string.main_compat_scanner_download_failed) } }
        )
        val asked = runCatching {
            backend.installModule { state ->
                if (attempt != mine) return@installModule
                when (state) {
                    ModuleState.ALREADY_INSTALLED, ModuleState.COMPLETED -> { finishDownload(); open() }
                    ModuleState.FAILED, ModuleState.CANCELED -> { finishDownload(); say(R.string.main_compat_scanner_download_failed) }
                    ModuleState.DOWNLOADING -> Unit
                }
            }
        }
        if (asked.isFailure && attempt == mine) { finishDownload(); say(R.string.main_compat_scanner_download_failed) }
    }

    private fun finishDownload() {
        downloading = false
        notice.end()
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

/** Where the Scan button goes (T54-02). */
internal enum class ScanDestination { NATIVE_CAMERA, ML_KIT }

/** The chosen engine, unless it is ML Kit on a phone without Google Play services: then ScanPro Native Camera. */
internal fun scanDestination(engine: ScannerEngine, playServicesAvailable: Boolean): ScanDestination =
    if (engine == ScannerEngine.GOOGLE_ML_KIT && playServicesAvailable) ScanDestination.ML_KIT else ScanDestination.NATIVE_CAMERA

/** The one "ScanPro Native Camera is used" notice per run of the app, shared by every Scan button. */
internal val sharedNoPlayNotice = OnceNotice()

/** Says something once per run of the app. */
internal class OnceNotice {
    private val shown = java.util.concurrent.atomic.AtomicBoolean(false)
    fun once(show: () -> Unit) { if (shown.compareAndSet(false, true)) show() }
}

/**
 * The Scan button (T54-02): the camera when the chosen engine is ScanPro Native Camera, or when it is ML Kit but this phone
 * has no Google Play services (said once, so Scan never dead-ends); ML Kit otherwise.
 */
internal fun startScan(
    engine: ScannerEngine,
    playServicesAvailable: Boolean,
    notice: OnceNotice,
    explainNativeUsed: () -> Unit,
    openCamera: () -> Unit,
    openMlKit: () -> Unit
) {
    when (scanDestination(engine, playServicesAvailable)) {
        ScanDestination.ML_KIT -> openMlKit()
        ScanDestination.NATIVE_CAMERA -> {
            if (engine == ScannerEngine.GOOGLE_ML_KIT) notice.once(explainNativeUsed)
            openCamera()
        }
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

/** True when Google Play services is installed, enabled and recent enough for the scanner (false on Huawei and many China ROMs). */
internal fun googlePlayServicesAvailable(context: android.content.Context): Boolean = runCatching {
    com.google.android.gms.common.GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(context) == com.google.android.gms.common.ConnectionResult.SUCCESS
}.getOrDefault(false)

/**
 * The scanner's pages go through the same queue as every other outside import (T55-08), so with the app lock on nothing is
 * added to the library until it is unlocked; [submit] runs the import now or after unlock. Nothing came back: [noPages].
 */
internal fun importScannerResult(
    pdf: android.net.Uri?,
    pages: List<android.net.Uri>,
    noPages: () -> Unit,
    submit: (() -> Unit) -> Unit,
    import: (android.net.Uri?, List<android.net.Uri>) -> Unit
) {
    if (pdf == null && pages.isEmpty()) noPages() else submit { import(pdf, pages) }
}

/**
 * The "getting the scanner" notice with Stop (T54-05), kept alive by the foreground service but outside the operation
 * queue (T55-02): while it waits, edits, Undo, imports and saves go on. It ends when [begin]'s returned function is called,
 * when the user stops it, or after [timeoutMs].
 */
internal class DownloadNoticeRunner(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val keepAlive: suspend (label: String, block: suspend () -> Unit) -> Unit,
    private val timeoutMs: Long = DOWNLOAD_TIME_LIMIT_MS
) {
    fun begin(label: String, onStopped: () -> Unit, onTimeout: () -> Unit): () -> Unit {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        scope.launch {
            keepAlive(label) {
                try {
                    val finished = kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { done.await(); true }
                    if (finished == null) onTimeout()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    onStopped()
                    throw cancelled
                }
            }
        }
        return { done.complete(Unit) }
    }
}
