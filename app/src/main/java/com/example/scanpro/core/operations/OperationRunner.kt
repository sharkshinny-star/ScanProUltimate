package com.example.scanpro.core.operations

import com.example.scanpro.core.text.failureText
import com.example.scanpro.core.text.isAppMessage
import com.example.scanpro.core.text.outOfSpaceMessageRes
import android.content.Context
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.di.ApplicationScope
import com.example.scanpro.data.DocumentLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.example.scanpro.core.diagnostics.SafeLog
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

/** A snackbar message, optionally with one action such as Undo. */
data class UiMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    /** Runs when the message goes away without its action being taken, e.g. to purge what Undo would have restored. */
    val onDismiss: (() -> Unit)? = null,
    /** A failed operation: shown for longer, so the reason a save or share did not happen is not missed (e2e-ux-3). */
    val isError: Boolean = false,
    /** Shown for exactly this long (an Undo window), instead of the usual short or long time; null for the usual. */
    val durationMs: Long? = null
)

/**
 * A PDF tool the person sent to the background ("Keep using the app", U30): what it is doing, in the words of the task
 * banner, and the way to stop it. Every tab that has a banner slot shows it while it runs.
 */
data class BackgroundTool(val status: String, val stop: () -> Unit, val progress: Float? = null)

/** A scan that has just been saved as document [id]; [session] is the scanner session it came from, or null when not known. */
data class SavedScanAnnouncement(val id: String, val session: String? = null) {
    /** Whether this is the scan of [waitingFor], a screen's session. A session that is not known on either side counts as the same. */
    fun isFor(waitingFor: String?): Boolean = session.isNullOrBlank() || waitingFor.isNullOrBlank() || session == waitingFor
}

/** A file produced by an export that the UI should hand to the share sheet. */
data class ExportArtifact(
    val path: String,
    val mimeType: String,
    val title: String,
    /** Further files of the same type shared together with [path], such as the other pages of a PNG export. */
    val extraPaths: List<String> = emptyList()
)

/**
 * Runs long document operations one at a time on the application scope, so they finish even if
 * the screen that started them is closed, and publishes progress, messages and exports app-wide.
 */
@Singleton
class OperationRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: DocumentLibrary,
    @ApplicationScope private val scope: CoroutineScope,
    private val notifications: AppNotifications
) {
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _busyLabel = MutableStateFlow<String?>(null)
    val busyLabel: StateFlow<String?> = _busyLabel.asStateFlow()

    /**
     * True while the running work can be stopped (a queued operation). Saving a scan ([perform], from a worker) cannot:
     * Stop showed for it and did nothing, so screens hide Stop while this is false.
     */
    private val _stoppable = MutableStateFlow(true)
    val stoppable: StateFlow<Boolean> = _stoppable.asStateFlow()

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    private val _exportArtifact = MutableStateFlow<ExportArtifact?>(null)
    val exportArtifact: StateFlow<ExportArtifact?> = _exportArtifact.asStateFlow()

    private val _openDocumentRequest = MutableStateFlow<String?>(null)
    /** Id of a document the person asked to see (an Open button, a notification): the UI opens it over any screen, once it is in the library. */
    val openDocumentRequest: StateFlow<String?> = _openDocumentRequest.asStateFlow()

    private val _openWhenIdleRequest = MutableStateFlow<SavedScanAnnouncement?>(null)
    /** A just-saved scan. The UI opens it only from a tab or its own saving screen; anywhere else it announces the scan instead. */
    val openWhenIdleRequest: StateFlow<SavedScanAnnouncement?> = _openWhenIdleRequest.asStateFlow()

    private val _openImportedRequest = MutableStateFlow<String?>(null)
    /** A PDF that has just been imported. The UI opens it only from a tab; anywhere else it says so, with an Open button. */
    val openImportedRequest: StateFlow<String?> = _openImportedRequest.asStateFlow()

    private val _scanSaved = MutableStateFlow<String?>(null)
    /** Id of a just-scanned document whose screen should offer the "Scan saved" share and save sheet. */
    val scanSaved: StateFlow<String?> = _scanSaved.asStateFlow()

    private val _backgroundTool = MutableStateFlow<BackgroundTool?>(null)
    /** The PDF tool running in the background, or null; the tabs show it in their task banner (see PdfToolsViewModel). */
    val backgroundTool: StateFlow<BackgroundTool?> = _backgroundTool.asStateFlow()
    fun setBackgroundTool(tool: BackgroundTool?) { _backgroundTool.value = tool }

    private val _openToolsRequest = MutableStateFlow(false)
    /** Set by the "… ready · Open" message of a background tool: the shell switches to the Tools tab, where its result waits. */
    val openToolsRequest: StateFlow<Boolean> = _openToolsRequest.asStateFlow()
    fun requestOpenTools() { _openToolsRequest.value = true }
    fun clearOpenToolsRequest() { _openToolsRequest.value = false }

    fun showMessage(value: String) { _message.value = UiMessage(value) }
    fun showMessage(value: UiMessage) { _message.value = value }
    /** Clears [shown] only if it is still the current message, so a newer one isn't lost unseen. */
    fun clearMessage(shown: UiMessage) { _message.compareAndSet(shown, null) }
    fun publishExport(artifact: ExportArtifact) { _exportArtifact.value = artifact }
    fun clearExportArtifact() { _exportArtifact.value = null }
    fun requestOpenDocument(id: String) { _openDocumentRequest.value = id }
    fun clearOpenDocumentRequest() { _openDocumentRequest.value = null }
    fun requestOpenWhenIdle(id: String, session: String? = null) { _openWhenIdleRequest.value = SavedScanAnnouncement(id, session) }
    fun clearOpenWhenIdleRequest() { _openWhenIdleRequest.value = null }
    fun requestOpenImported(id: String) { _openImportedRequest.value = id }
    /** Only while it is still [id]: another PDF may have finished meanwhile, and waits its turn. */
    fun clearOpenImportedRequest(id: String) { _openImportedRequest.compareAndSet(id, null) }
    /**
     * [imagesFolder]: the scan was also written as pictures (the Save step's "Images (JPG)") into the device folder of
     * that name (blank when the folder has no name of its own); null for a scan saved as a PDF only.
     */
    fun offerScanSaved(id: String, imagesFolder: String? = null) {
        _scanSavedImages.value = imagesFolder?.let { id to it }
        _scanSaved.value = id
    }

    private val _scanSavedImages = MutableStateFlow<Pair<String, String>?>(null)
    /** The just-scanned document ([scanSaved]) that was saved as pictures too, with the device folder they went to. */
    val scanSavedImages: StateFlow<Pair<String, String>?> = _scanSavedImages.asStateFlow()

    private val _textReading = MutableStateFlow<Set<String>>(emptySet())
    /** Ids of saved scans whose text is still being read in the background; their screens show a quiet "Reading text…". */
    val textReading: StateFlow<Set<String>> = _textReading.asStateFlow()
    fun setTextReading(id: String, reading: Boolean) {
        _textReading.update { if (reading) it + id else it - id }
    }

    /** Reloads the library after a background step (reading a saved scan's text) changed a document. */
    suspend fun libraryChanged() {
        runCatching { withContext(kotlinx.coroutines.NonCancellable) { library.refresh() } }
    }
    fun clearScanSaved(id: String) {
        _scanSaved.compareAndSet(id, null)
        _scanSavedImages.update { if (it?.first == id) null else it }
    }

    private val _feedbackPrompt = MutableStateFlow(false)
    /** True when "Rate your experience" should show: set as a "Scan saved" sheet closes and the schedule is due. */
    val feedbackPrompt: StateFlow<Boolean> = _feedbackPrompt.asStateFlow()
    fun requestFeedbackPrompt() { _feedbackPrompt.value = true }
    fun clearFeedbackPrompt() { _feedbackPrompt.value = false }

    private val mutex = Mutex()
    @Volatile private var current: Job? = null

    /**
     * Says where the running work has got to ("Saving page 3 of 12…") in place of the label it started with, so a long
     * save does not look stuck. Ignored when nothing is running: a late call must not leave a label behind.
     */
    fun updateBusyLabel(label: String) {
        synchronized(stateLock) { if (pending > 0) _busyLabel.value = label }
    }

    /**
     * Stops the operation that is running now. Operations that loop over pages check for cancellation
     * between pages; the document is left as it was before the operation.
     */
    fun cancelCurrent() {
        current?.cancel()
    }

    // The PDF tools' jobs while they are kept alive, so the notification's Cancel button can stop them too.
    private val keptJobs = CopyOnWriteArraySet<Job>()

    /** The notification's Cancel button (F215): stops the queued operation and every kept-alive tool job. */
    fun cancelAll() {
        current?.cancel()
        keptJobs.forEach { it.cancel() }
    }

    init {
        OperationForegroundService.cancelHandler = ::cancelAll
    }
    // Guards the pending count together with the busy flags: start() runs on Main and the finish runs
    // on a background thread, and without one lock a finishing job could clear busy just after a
    // new job set it.
    private val stateLock = Any()
    private var pending = 0
    // Jobs outside the queue (the PDF tools) that also need the process kept alive while they run.
    private var keptAlive = 0
    /** What the work in [keepAlive] is called, oldest first: the notification names the newest that still runs. */
    private val keptLabels = ArrayList<String?>()

    /**
     * Runs an edit the user triggered from a screen, then reloads the library. Requests made while
     * another operation is running are queued, never dropped: each action reads the document afresh
     * when its turn comes, so running after the earlier edit is the same as the user tapping later.
     */
    fun run(label: String?, successMessage: String?, action: suspend () -> Unit) {
        start(label, successMessage, ownNotice = false, action)
    }

    /**
     * Queues an operation that must not be lost, such as an import or an Undo; it runs as soon as the
     * current one finishes. Operations still run one at a time. With [ownNotice] the [action] itself says with
     * [notifyEnded] how it ended to someone who left the app; a failure or a Stop is still handled here.
     */
    fun enqueue(label: String?, successMessage: String?, ownNotice: Boolean = false, action: suspend () -> Unit) =
        start(label, successMessage, ownNotice, action)

    /** The "Done" or "Couldn't finish" notice of an operation queued with `ownNotice`. [detail] must not name a document. */
    suspend fun notifyEnded(detail: String?, failed: Boolean = false) {
        runCatching { if (failed) notifications.taskFailed(detail) else notifications.taskFinished(detail) }
    }

    /**
     * Runs a quick edit in its turn without the busy state (F1016): no progress bar, and the screen's buttons stay usable. The screen
     * shows the result by itself at once. A failure is still said, after [onFailed].
     */
    fun runQuick(onFailed: () -> Unit, action: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            mutex.withLock { withContext(Dispatchers.Default) {
                try {
                    action()
                } catch (skipped: OperationSkipped) {
                    onFailed()
                    skipped.message?.let { _message.value = UiMessage(it) }
                } catch (cancelled: CancellationException) {
                    onFailed()
                    throw cancelled
                } catch (error: Throwable) {
                    onFailed()
                    _message.value = UiMessage(operationFailureText(context, error), isError = true)
                }
                libraryChanged()
            } }
        }
    }

    /**
     * Background housekeeping that must not overlap an edit (it waits its turn like any operation) but shows no
     * progress, message or library refresh. Failures are ignored.
     */
    fun enqueueQuiet(action: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            mutex.withLock { withContext(Dispatchers.Default) { runCatching { action() } } }
        }
    }

    /** Work under way in [inGap]: stopped as soon as an operation is asked for. */
    private val inGaps = CopyOnWriteArraySet<Job>()

    /**
     * Runs [block] while nothing else is being done, showing nothing. It never overlaps an operation, and nobody waits for
     * it: it is stopped as soon as one is asked for. Null when that happened, or when one is running already; the caller
     * tries again later.
     */
    suspend fun <T : Any> inGap(block: suspend () -> T): T? = coroutineScope {
        val work = async(start = CoroutineStart.LAZY) { mutex.withLock { block() } }
        val free = synchronized(stateLock) { (pending == 0).also { if (it) inGaps += work } }
        try {
            if (free) work.await() else null
        } catch (stopped: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        } finally {
            work.cancel()
            inGaps -= work
        }
    }

    /**
     * Runs [action] in the caller's coroutine (a WorkManager worker, for instance) while holding the same
     * lock and busy state as the queued operations, so it never overlaps an edit and the screens show its
     * label. The caller handles failures.
     */
    suspend fun <T> perform(label: String?, action: suspend () -> T): T {
        synchronized(stateLock) {
            pending++
            _busy.value = true
            inGaps.forEach { it.cancel() }
        }
        try {
            return mutex.withLock {
                synchronized(stateLock) { _busyLabel.value = label }
                // Only while this runs: a queued operation sets it back when its turn comes, so Stop does not flicker
                // between two operations that can both be stopped.
                _stoppable.value = false
                try {
                    action()
                } finally {
                    _stoppable.value = true
                    runCatching { withContext(kotlinx.coroutines.NonCancellable) { library.refresh() } } // a Stop must still reload what was committed
                }
            }
        } finally {
            synchronized(stateLock) {
                pending--
                if (pending == 0) {
                    _busyLabel.value = null
                    _busy.value = false
                    // A queued job started the service while this one waited; whichever finishes last stops it.
                    if (keptAlive == 0) OperationForegroundService.stop(context) else OperationForegroundService.show(context, keptLabels.lastOrNull())
                }
            }
        }
    }

    /**
     * Keeps the process alive (the foreground service) while [block] runs, without queueing it behind document
     * edits: the PDF tools work on their own files and show their own progress, but would otherwise be lost if the
     * user switched apps during a long compression or merge.
     */
    suspend fun <T> keepAlive(label: String?, block: suspend () -> T): T {
        synchronized(stateLock) {
            keptAlive++
            keptLabels += label
            noticeSteps.reset()
            OperationForegroundService.show(context, label ?: _busyLabel.value)
        }
        val job = kotlin.coroutines.coroutineContext[Job]
        if (job != null) keptJobs += job
        try {
            return block()
        } finally {
            if (job != null) keptJobs -= job
            synchronized(stateLock) {
                keptAlive--
                keptLabels -= label
                if (keptAlive == 0 && pending == 0) OperationForegroundService.stop(context)
                // Something else goes on (a translation that waits for its language pack): the notification is about that again.
                else OperationForegroundService.show(context, keptLabels.lastOrNull() ?: _busyLabel.value)
            }
        }
    }

    private val noticeSteps = NoticeSteps()

    /**
     * How far the work in [keepAlive] is, [fraction] of 1, for the bar in its notification (F1046). Only while the service is
     * already up, and about once a second: Android drops more than a few updates a second.
     */
    fun noticeProgress(fraction: Float, nowMs: Long = android.os.SystemClock.uptimeMillis()) {
        synchronized(stateLock) {
            if (keptAlive == 0 || !OperationForegroundService.inForeground) return
            val percent = noticeSteps.next(fraction, nowMs) ?: return
            OperationForegroundService.show(context, keptLabels.lastOrNull() ?: _busyLabel.value, percent)
        }
    }

    private fun start(label: String?, successMessage: String?, ownNotice: Boolean, action: suspend () -> Unit) {
        synchronized(stateLock) {
            pending++
            _busy.value = true
            inGaps.forEach { it.cancel() }
            // Keeps the process alive if the user leaves the app before the work is done. Start and stop
            // requests are sent under the same lock that counts running jobs, so they reach the service in
            // the order of the count: a job finishing as another starts can't switch the service off after
            // the new job asked for it.
            OperationForegroundService.show(context, label ?: _busyLabel.value)
        }
        // Undispatched, so the job joins the lock's first-come-first-served queue on the caller's thread before
        // run() returns: two quick requests always run in the order they were made. The work itself then moves
        // to a background thread.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                mutex.withLock { withContext(Dispatchers.Default) {
                    synchronized(stateLock) {
                        _busyLabel.value = label
                        OperationForegroundService.show(context, label)
                    }
                    current = coroutineContext[Job]
                    _stoppable.value = true
                    val messageBefore = _message.value
                    try {
                        action()
                        if (successMessage != null) _message.value = UiMessage(successMessage)
                        // Only jobs long enough to show progress are worth a notice if the user left meanwhile.
                        if (label != null && !ownNotice) notifications.taskFinished(_message.value.takeIf { it !== messageBefore }?.text)
                    } catch (skipped: OperationSkipped) {
                        skipped.message?.let { _message.value = UiMessage(it) }
                    } catch (cancelled: CancellationException) {
                        _message.value = (cancelled as? OperationStopped)?.shown ?: UiMessage(context.getString(R.string.common_stopped))
                    } catch (error: Throwable) {
                        val text = operationFailureText(context, error)
                        _message.value = UiMessage(text, isError = true)
                        if (label != null) runCatching { notifications.taskFailed(text) }
                    } finally {
                        current = null
                    }
                    runCatching { withContext(kotlinx.coroutines.NonCancellable) { library.refresh() } } // a Stop must still reload what was committed
                } }
            } finally {
                synchronized(stateLock) {
                    pending--
                    if (pending == 0) {
                        _busyLabel.value = null
                        _busy.value = false
                        if (keptAlive == 0) OperationForegroundService.stop(context) else OperationForegroundService.show(context, keptLabels.lastOrNull())
                    }
                }
            }
        }
    }
}

/**
 * What a failed queued operation shows in the snackbar and the task-failed notice: the out-of-space line, the app's
 * own (translated) message, or the generic "Something went wrong". Library and platform text is logged, not shown.
 */
internal fun operationFailureText(context: Context, error: Throwable): String {
    val outOfSpace = outOfSpaceMessageRes(error)?.let { context.getString(it) }
    if (outOfSpace == null && !isAppMessage(error)) SafeLog.w("ScanProOps", "Operation failed", error)
    return failureText(error, context.getString(R.string.common_something_went_wrong), outOfSpace)
}

/**
 * Thrown by an action that was stopped after part of its work was saved: the runner shows [shown], which can offer Undo
 * for that part, instead of the plain "Stopped".
 */
class OperationStopped(val shown: UiMessage) : CancellationException(shown.text)

/** Thrown by an action that found nothing to do: the runner shows [message] (if any) instead of the success message. */
class OperationSkipped(message: String?) : Exception(message)

/** Which steps of a job are worth a new notification: a percent not shown yet, at most one a second. */
internal class NoticeSteps {
    private var shown = -1
    private var at = 0L

    fun reset() { shown = -1; at = 0L }

    fun next(fraction: Float, nowMs: Long): Int? {
        val percent = (fraction.coerceIn(0f, 1f) * 100).toInt()
        if (percent == shown || (shown >= 0 && nowMs - at < 1_000L)) return null
        shown = percent; at = nowMs
        return percent
    }
}
