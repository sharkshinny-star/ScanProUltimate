package com.example.scanpro.scanner

import android.content.IntentSender
import com.example.scanpro.R
import com.example.scanpro.model.ScannerEngine
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import kotlinx.coroutines.launch
import android.content.Context
import android.net.Uri
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull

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
    /** Play services is on the phone but turned off or out of date: the user can mend that, so it is not called missing. */
    fun playServicesFixable(): Boolean = false
    /** They are being updated at this moment: worth trying again shortly. */
    fun playServicesUpdating(): Boolean = false
    /** Shows Google's own way to mend that; false when there is none. */
    fun offerFix(): Boolean = false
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
 * The download that may be running, kept for the whole process rather than in an activity (T55-12): a rotation, a theme or
 * language change recreates the activity, and the new one must re-attach to the running download, not start another.
 * The [receiver] is the newest activity's flow; it speaks and opens the scanner when the news comes.
 */
internal class CompatScannerSession {
    @Volatile var downloading = false
    @Volatile var attempt = 0
    @Volatile var receiver: CompatScannerFlow? = null
    /** The screen the download was asked for on ([CompatScannerFlow.place]). */
    @Volatile var askedAt: Any? = null
    /** The notice the download started, so whichever activity is current can end it. */
    @Volatile var notice: DownloadNotice? = null

    /**
     * W6-C (C6): when Google's scanner last could not open on this phone (its start intent refused, as on many low-RAM
     * phones, or its launch failed), on the [CompatScannerFlow]'s monotonic clock; null when it has not failed. Kept
     * for the current run of the app only (R3-m7: not for a day), so every tap does not wait for the same failure
     * again, and the next start of the app tries Google again. The message's "Try Google again" ([forgetUnavailable])
     * tries it at once.
     */
    @Volatile var unavailableAtMs: Long? = null

    fun rememberedUnavailable(): Boolean = unavailableAtMs != null

    /** "Try Google again": the next tap asks Google's scanner again instead of going straight to the camera. */
    fun forgetUnavailable() { unavailableAtMs = null }

    /** News of download number [mine] from the install listener. */
    fun deliver(mine: Int, state: ModuleState) {
        if (attempt != mine) return
        val to = receiver
        if (to != null) { to.report(mine, state); return }
        // No activity is attached (the app is in the background): a finished download just ends; the next tap finds it installed.
        if (state != ModuleState.DOWNLOADING) finish()
    }

    /** The user stopped download [mine]: later news of it is ignored. */
    fun stopped(mine: Int) { if (attempt == mine) { attempt++; downloading = false; notice = null } }

    /** Download [mine] ran out of time: given up on, and the newest activity says to check the connection. */
    fun timedOut(mine: Int) {
        if (attempt != mine) return
        attempt++; downloading = false; notice = null
        receiver?.tellWaiting(R.string.main_compat_scanner_download_failed)
    }

    fun finish() {
        downloading = false
        notice?.end()
        notice = null
    }
}

/** The one session of the process; tests make their own. */
internal val compatScannerSession = CompatScannerSession()

/**
 * Starting Google ML Kit AI Scanner without ever crashing or leaving the user stuck: no Play services, a missing or
 * still-downloading scanner component and a failing launch each end in a plain message that names ScanPro Native Camera
 * as the other choice. The scanner is opened only once its component is really installed, a download in progress shows
 * a notice, and tapping again meanwhile (or in a recreated activity) does not start a second one.
 */
internal class CompatScannerFlow(
    private val backend: CompatScannerBackend,
    private val say: (Int) -> Unit,
    private val launch: (IntentSender) -> Unit,
    private val notice: DownloadNotice = object : DownloadNotice {
        override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) = Unit
        override fun end() = Unit
    },
    /** The process-wide [compatScannerSession] in the app; a fresh one by default, so tests do not share state. */
    private val session: CompatScannerSession = CompatScannerSession(),
    /**
     * Says that the scanner cannot open on this phone (too little memory, a launch that fails). The app shows it with an
     * action that opens ScanAnyTime Scanner instead, so the message is not a dead end; [say] by default.
     */
    private val unavailable: (Int) -> Unit = say,
    /**
     * W6-C: Google's scanner already failed to open in this run of the app, so a tap goes straight to
     * ScanAnyTime Scanner with the same message instead of waiting for the same failure. Null: [unavailable] is said at
     * once instead. Never changes the engine setting.
     */
    private val openCameraInstead: ((Int) -> Unit)? = null,
    /**
     * Says that the scanner is still being downloaded, or could not be: with the way to ScanAnyTime Scanner, so the first use on a
     * slow connection does not leave Scan without an answer for minutes; [say] by default.
     */
    private val waiting: (Int) -> Unit = say,
    /** The screen the user is on. A download that ends somewhere else is announced ([ready]) and does not open over it. */
    private val place: () -> Any? = { null },
    /** The scanner has arrived while the user was elsewhere: says so, with a button that calls the function it is given. */
    private val ready: (open: () -> Unit) -> Unit = { it() },
    /** A monotonic clock in milliseconds; a fake in tests. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    /** A flow made while a download runs takes over from the one of the activity that was recreated. */
    init { session.receiver = this }

    /** The activity is going away: it no longer receives the download's news. */
    fun detach() { if (session.receiver === this) session.receiver = null }

    internal fun tellWaiting(message: Int) = waiting(message)

    fun start() {
        if (session.downloading) { waiting(R.string.main_compat_scanner_download_pending); return }
        if (session.rememberedUnavailable()) {
            (openCameraInstead ?: unavailable)(R.string.main_compat_scanner_unavailable)
            return
        }
        val ready = runCatching { backend.playServicesAvailable() }.getOrDefault(false)
        if (!ready) {
            val fixable = runCatching { backend.playServicesFixable() }.getOrDefault(false)
            when {
                !fixable -> say(R.string.main_compat_scanner_no_play_services)
                runCatching { backend.playServicesUpdating() }.getOrDefault(false) -> waiting(R.string.main_compat_scanner_download_pending)
                // With the way to ScanAnyTime Scanner, so that Scan is never without an answer.
                else -> { runCatching { backend.offerFix() }; waiting(R.string.main_compat_scanner_play_services_off) }
            }
            return
        }
        val asked = runCatching {
            backend.checkModule { available ->
                if (available == false) download() else open() // null: could not tell, so try to open it
            }
        }
        if (asked.isFailure) cannotOpen()
    }

    /** Google's scanner cannot open here: said with the way to ScanAnyTime Scanner, and remembered (W6-C). */
    private fun cannotOpen() {
        session.unavailableAtMs = clock()
        unavailable(R.string.main_compat_scanner_unavailable)
    }

    private fun download() {
        if (session.downloading) { waiting(R.string.main_compat_scanner_download_pending); return }
        val mine = ++session.attempt
        session.downloading = true
        session.notice = notice
        session.askedAt = place()
        waiting(R.string.main_compat_scanner_downloading)
        notice.begin(onStopped = { session.stopped(mine) }, onTimeout = { session.timedOut(mine) })
        val asked = runCatching { backend.installModule { state -> session.deliver(mine, state) } }
        if (asked.isFailure && session.attempt == mine) { session.finish(); waiting(R.string.main_compat_scanner_download_failed) }
    }

    /** News of download [mine], delivered by the session to the newest activity's flow. */
    internal fun report(mine: Int, state: ModuleState) {
        if (session.attempt != mine) return
        when (state) {
            ModuleState.ALREADY_INSTALLED, ModuleState.COMPLETED -> { session.finish(); if (place() == session.askedAt) open() else ready(::open) }
            ModuleState.FAILED, ModuleState.CANCELED -> { session.finish(); waiting(R.string.main_compat_scanner_download_failed) }
            ModuleState.DOWNLOADING -> Unit
        }
    }

    private fun open() {
        val asked = runCatching {
            backend.startIntent { sender ->
                if (sender == null) { cannotOpen(); return@startIntent }
                // A launch can still fail (no activity for it, a stale intent): a message, not a crash.
                if (runCatching { launch(sender) }.isFailure) cannotOpen()
            }
        }
        if (asked.isFailure) cannotOpen()
    }
}

/** Where the Scan button goes (T54-02). */
internal enum class ScanDestination { NATIVE_CAMERA, ML_KIT }

/**
 * The chosen engine, unless it is ML Kit on a phone without Google Play services: then ScanPro Native Camera. Services that are
 * only out of date or turned off count as there: [CompatScannerFlow] then says so and offers both ways on (F1039).
 */
internal fun scanDestination(engine: ScannerEngine, playServicesAvailable: Boolean): ScanDestination =
    if (engine == ScannerEngine.GOOGLE_ML_KIT && playServicesAvailable) ScanDestination.ML_KIT else ScanDestination.NATIVE_CAMERA

/**
 * Where a scan request from outside the Scan button goes (launcher shortcut, widget, Quick Settings tile): a request
 * without a mode is a plain Scan and follows the chosen engine like the Scan button; one that names a mode (ID card,
 * Book, Text, QR) asks for a ScanAnyTime Scanner mode, which the Google AI Scanner does not have.
 */
internal fun scanRequestDestination(requestedMode: String, engine: ScannerEngine, playServicesAvailable: Boolean): ScanDestination =
    if (requestedMode.isNotBlank()) ScanDestination.NATIVE_CAMERA else scanDestination(engine, playServicesAvailable)

/**
 * Whether the camera offers its "Google AI" buttons. Only for a plain new scan with no pages shot yet: opened for Add page,
 * Retake, a tool or photos another app sent, the Google AI Scanner would save a separate new document instead (and drop
 * the shared photos), and leaving the camera discards the pages it has already shot.
 */
internal fun cameraOffersGoogleScanner(playServicesReady: Boolean, scanHasTarget: Boolean, pagesShot: Int): Boolean =
    playServicesReady && !scanHasTarget && pagesShot == 0

/** The one "ScanPro Native Camera is used" notice per run of the app, shared by every Scan button. */
internal val sharedNoPlayNotice = OnceNotice()

/** Says something once per run of the app. */
internal class OnceNotice {
    private val shown = AtomicBoolean(false)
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

/** The same limit as a camera session ([MAX_SCAN_SESSION_PAGES]), so the two never disagree about what fits. */
internal const val COMPAT_SCANNER_PAGE_LIMIT = com.example.scanpro.model.MAX_SCAN_SESSION_PAGES

/**
 * The pages as JPEG with gallery import, in Google's FULL mode (owner, 2026-12-17): the scanner's own on-device clean-up
 * (shadows, stains, fingers, wrinkles from folds) and its filters run before the pages come back, so they start as
 * Original with Enhance off in the app ([GOOGLE_PAGE_FILTER]) instead of being cleaned a second time. The PDF the
 * scanner can also make is not asked for: the app builds its own.
 *
 * Resolution (phone test, 2026-12-17: a page came back as a 0.92 MB JPEG, against 6.2 MB from the ScanAnyTime camera):
 * the scanner (play-services-mlkit-document-scanner 16.0.0) has no option for it. Its builder offers only gallery
 * import, the page limit, the result formats (JPEG, PDF) and the scanner mode; the PDF holds the same pictures. So the
 * engine's description in Settings says that its pages are saved at a lower resolution.
 */
internal fun compatScannerOptions(pageLimit: Int = COMPAT_SCANNER_PAGE_LIMIT): GmsDocumentScannerOptions = GmsDocumentScannerOptions.Builder()
    .setGalleryImportAllowed(true)
    .setPageLimit(pageLimit.coerceIn(1, COMPAT_SCANNER_PAGE_LIMIT))
    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
    .build()

/** The look Google AI Scanner pages start with: Google's FULL mode has already cleaned them (each page can still be changed). */
internal val GOOGLE_PAGE_FILTER = com.example.scanpro.model.PageFilter.ORIGINAL


/**
 * The scanner's pages go through the same queue as every other outside import (T55-08), so with the app lock on nothing is
 * added to the library until it is unlocked; [submit] runs the import now or after unlock. Nothing came back: [noPages].
 */
internal fun handleScannerResult(
    resultOk: Boolean,
    pages: List<Uri>,
    noPages: () -> Unit,
    submit: (() -> Unit) -> Unit,
    import: (List<Uri>) -> Unit
) {
    // Cancelled (Back) or closed by an error of its own: the result cannot tell which. Leaving the scanner on purpose is
    // the common case, so it says nothing (owner, 2026-12-18: the "no pages" message after simply backing out looked like
    // a fault). An OK result that brings no pages still says so, with Scan again.
    if (resultOk) importScannerResult(pages, noPages, submit, import)
}

internal fun importScannerResult(
    pages: List<Uri>,
    noPages: () -> Unit,
    submit: (() -> Unit) -> Unit,
    import: (List<Uri>) -> Unit
) {
    if (pages.isEmpty()) noPages() else submit { import(pages) }
}

/**
 * The "getting the scanner" notice with Stop (T54-05), kept alive by the foreground service but outside the operation
 * queue (T55-02): while it waits, edits, Undo, imports and saves go on. It ends when [begin]'s returned function is called,
 * when the user stops it, or after [timeoutMs].
 */
internal class DownloadNoticeRunner(
    private val scope: CoroutineScope,
    private val keepAlive: suspend (label: String, block: suspend () -> Unit) -> Unit,
    private val timeoutMs: Long = DOWNLOAD_TIME_LIMIT_MS
) {
    fun begin(label: String, onStopped: () -> Unit, onTimeout: () -> Unit): () -> Unit {
        val done = CompletableDeferred<Unit>()
        scope.launch {
            keepAlive(label) {
                try {
                    val finished = withTimeoutOrNull(timeoutMs) { done.await(); true }
                    if (finished == null) onTimeout()
                } catch (cancelled: CancellationException) {
                    onStopped()
                    throw cancelled
                }
            }
        }
        return { done.complete(Unit) }
    }
}


/**
 * Why Google's scanner is opened from the review of Google pages (owner's decision, 2026-12-17: Add page and Retake
 * reopen Google's scanner, not the ScanAnyTime camera).
 */
sealed class GoogleReviewRequest {
    /** The most pages Google's scanner may return for this request. */
    abstract val pageLimit: Int

    /** Add page: what comes back joins the scan after its last page; [pageLimit] is the room left. */
    data class Append(override val pageLimit: Int) : GoogleReviewRequest()

    /** Retake: the first page that comes back replaces the page at [position] (a one-page scan). */
    data class Retake(val position: Int) : GoogleReviewRequest() {
        override val pageLimit: Int get() = 1
    }

    /** A short text for the activity's saved state. */
    fun encode(): String = when (this) {
        is Append -> "append:$pageLimit"
        is Retake -> "retake:$position"
    }

    companion object {
        fun decode(value: String?): GoogleReviewRequest? {
            val (kind, number) = value?.split(':', limit = 2)?.takeIf { it.size == 2 } ?: return null
            val n = number.toIntOrNull() ?: return null
            return when (kind) {
                "append" -> Append(n)
                "retake" -> Retake(n).takeIf { n >= 0 }
                else -> null
            }
        }
    }
}

/** What Google's scanner returned for a [GoogleReviewRequest], waiting for the review to take it. */
data class GoogleReviewResult(val request: GoogleReviewRequest, val pages: List<Uri>)

/**
 * The review's page list after Google's scanner returned [returned] for [request]: Add page appends them in the order
 * they came, as many as [limit] allows; Retake replaces the page at the requested position with the first one that came.
 * Nothing returned, or a position that is no longer there, changes nothing.
 */
fun <T> applyGoogleReviewResult(pages: List<T>, request: GoogleReviewRequest, returned: List<T>, limit: Int): List<T> = when {
    returned.isEmpty() -> pages
    request is GoogleReviewRequest.Append -> pages + returned.take((limit - pages.size).coerceAtLeast(0))
    request is GoogleReviewRequest.Retake && request.position in pages.indices ->
        pages.toMutableList().also { it[request.position] = returned.first() }
    else -> pages
}

/** Whether the review's Add page and Retake open Google's scanner: every page came from it and the screen can ask for it. */
fun reviewReopensGoogleScanner(allPagesFromGoogle: Boolean, canAskGoogle: Boolean): Boolean = allPagesFromGoogle && canAskGoogle
