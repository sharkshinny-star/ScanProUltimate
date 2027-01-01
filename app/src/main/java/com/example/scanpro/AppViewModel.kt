package com.example.scanpro

import kotlinx.coroutines.async
import com.example.scanpro.scanner.SessionPageReview
import com.example.scanpro.scanner.SessionReviewState
import com.example.scanpro.scanner.sessionPhotos
import com.example.scanpro.scanner.writeSessionPageOrder
import com.example.scanpro.scanner.writeSessionReviewState
import com.example.scanpro.core.diagnostics.SafeLog
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.core.util.queryDisplayName
import com.example.scanpro.core.launchPreferenceWrite
import com.example.scanpro.model.defaultFilter
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.core.operations.ExportArtifact
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.SavedScanAnnouncement
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.core.operations.operationFailureText
import com.example.scanpro.model.CropQuad
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.data.PdfPasswordRequiredException
import com.example.scanpro.model.ScanMode
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.data.WHATS_NEW_VERSION
import com.example.scanpro.navigation.RetakeTarget
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.feature.document.scanSessionKey
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.isSessionId
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.core.ui.PromptQueue
import com.example.scanpro.work.ImportScanWorker
import com.example.scanpro.scanner.DiscardUndoHold
import com.example.scanpro.work.GoogleScanStaging
import com.example.scanpro.work.ImportRequest
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.core.text.isAppMessage
import com.example.scanpro.core.text.outOfSpaceMessageRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.feature.library.saveFolderChoices
import com.example.scanpro.data.FeedbackPrompts
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.model.DEFAULT_REVIEW_MODE
import com.example.scanpro.scanner.GoogleReviewRequest
import com.example.scanpro.scanner.GoogleReviewResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.MAX_IMPORT_IMAGES
import com.example.scanpro.model.ScannerEngine
import com.example.scanpro.scanner.DownloadNoticeRunner
import kotlinx.coroutines.Dispatchers

/**
 * Activity-level state: theme, app lock, app-wide messages and exports, and the import entry
 * points used by share intents, the photo picker and the scanners.
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val folderLock: FolderLock,
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val settings: SettingsStore,
    private val operations: OperationRunner,
    private val library: DocumentLibrary
) : ViewModel() {
    /** Null until the saved theme has loaded; the launch screen stays up until then, so it never flashes. */
    val themeMode: StateFlow<ThemeMode?> = settings.themeMode
        .map<ThemeMode, ThemeMode?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** "Rate your experience" is waiting for a calm moment (see [com.example.scanpro.data.FeedbackSchedule]). */
    val feedbackPrompt: StateFlow<Boolean> get() = operations.feedbackPrompt
    /** A "Scan saved" sheet is waiting or open; the rating sheet never shows over it. */
    val scanSavedPending: StateFlow<String?> get() = operations.scanSaved

    /** The rating sheet is on screen: it counts as shown whatever the user does with it. */
    fun onFeedbackPromptShown() {
        FeedbackPrompts.markShown(context)
        operations.clearFeedbackPrompt()
    }

    /** Wallpaper-derived colours (Android 12+); applied as soon as it is known, false until then. */
    /** Camera defaults from Settings: the mode it opens in and the filter new scans start with. */
    val defaultScanMode: StateFlow<String> = settings.defaultScanMode.stateIn(viewModelScope, SharingStarted.Eagerly, ScanMode.DOCUMENT.name)
    val defaultFilter: StateFlow<PageFilter?> = settings.defaultFilter.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val reviewMode: StateFlow<ReviewMode> = settings.reviewMode.stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_REVIEW_MODE)
    val scannerEngine: StateFlow<ScannerEngine> = settings.scannerEngine.stateIn(viewModelScope, SharingStarted.Eagerly, ScannerEngine.SCANPRO_NATIVE)
    /** The stored engine, waiting for Settings to load: a shortcut on a cold start must not act on the placeholder above. */
    suspend fun currentScannerEngine(): ScannerEngine = settings.scannerEngine.first()

    val dynamicColor: StateFlow<Boolean> = settings.dynamicColor
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    /** Null until the setting has loaded, so the library is never shown before the lock decision. */
    val appLockEnabled: StateFlow<Boolean?> = settings.appLock
        .map<Boolean, Boolean?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** How long the app may be away before it locks again (U21); 30 s until the setting has loaded. */
    val appLockAfter: StateFlow<LockAfter> = settings.appLockAfter
        .stateIn(viewModelScope, SharingStarted.Eagerly, LockAfter.DEFAULT)

    /** Folders a new scan can be saved into: every folder except locked ones not opened this session. */
    val saveFolders: StateFlow<List<String>> = combine(library.overview, settings.listedFolders, folderLock.hidden) { overview, listed, hidden ->
        saveFolderChoices(overview.folders, listed.toList(), hidden)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Null until known; false shows the first-run welcome once. */
    val welcomeSeen: StateFlow<Boolean?> = settings.welcomeSeen
        .map<Boolean, Boolean?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * True once everything the first frame depends on has loaded: the theme and colour theme, the lock decision and whether the
     * welcome is due (otherwise a first launch could flash the library before the welcome covers it).
     */
    val launchStateReady: Boolean
        get() = themeMode.value != null && accentPalette.value != null && appLockEnabled.value != null

    /**
     * Closing the welcome also counts as having seen the current "What's new": it covers the same ground. It also arms
     * the first-time introductions (F146), before the welcome is marked seen, so the Home tour finds them armed.
     */
    /** Called when the intro pages are shown: the flow always ends with the "Scan your first page" welcome. */
    fun replayWelcome() {
        viewModelScope.launch { settings.setWelcomeUnseen() }
    }

    fun markWelcomeSeen() {
        FirstRunHints.arm(context)
        viewModelScope.launch {
            settings.setWhatsNewSeen(WHATS_NEW_VERSION)
            settings.setWelcomeSeen()
        }
    }

    /** Null until the saved colour theme has loaded; like [themeMode], it holds the launch screen until then. */
    val accentPalette: StateFlow<AccentPalette?> = settings.accentPalette
        .map<AccentPalette, AccentPalette?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * True once for people updating from a release before [WHATS_NEW_VERSION], after the welcome is
     * known to have been seen (so a new install never gets both).
     */
    val whatsNewDue: StateFlow<Boolean> = combine(settings.welcomeSeen, settings.whatsNewSeen) { welcome, seen ->
        welcome && seen < WHATS_NEW_VERSION
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun markWhatsNewSeen() { viewModelScope.launchPreferenceWrite { settings.setWhatsNewSeen(WHATS_NEW_VERSION) } }

    // Lives in the ViewModel so rotating the screen doesn't lock the app again.
    private val _sessionUnlocked = MutableStateFlow(false)
    val sessionUnlocked: StateFlow<Boolean> = _sessionUnlocked.asStateFlow()
    private val relockClock = RelockClock()

    // Imports that arrive from other apps while the library is locked wait here until it is unlocked.
    private val pendingExternalImports = mutableListOf<PendingImport>()

    /** A waiting import, with the files another app shared for it (none for ScanPro's own pickers). */
    private class PendingImport(val pdfs: List<Uri> = emptyList(), val photos: List<Uri> = emptyList(), val run: () -> Unit)

    private val _scanRequested = MutableStateFlow(false)
    /** Set by the "Scan" launcher shortcut; the shell opens the camera once the app is unlocked. */
    val scanRequested: StateFlow<Boolean> = _scanRequested.asStateFlow()
    /** Changes after every library refresh; the shell re-checks pending "open this document" requests on it. */
    val libraryRevision: StateFlow<Long> = library.overview
        .map { it.revision }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    suspend fun documentExists(id: String): Boolean = library.exists(id)
    val message: StateFlow<UiMessage?> = operations.message
    val exportArtifact: StateFlow<ExportArtifact?> = operations.exportArtifact
    val openDocumentRequest: StateFlow<String?> = operations.openDocumentRequest
    val openWhenIdleRequest: StateFlow<SavedScanAnnouncement?> = operations.openWhenIdleRequest
    val openImportedRequest: StateFlow<String?> = operations.openImportedRequest
    fun clearOpenImportedRequest(id: String) = operations.clearOpenImportedRequest(id)

    /** The shell is opening the imported document [id] now: its screen offers the "Scan saved" sheet, as after a scan. */
    fun onImportedPdfOpening(id: String) {
        operations.showMessage(context.getString(R.string.msg_pdf_imported))
        operations.offerScanSaved(id)
    }

    /** The import ended while the person was in the middle of something: it is only announced, and Open shows it. */
    fun announceImportedPdf(id: String) {
        operations.showMessage(
            UiMessage(
                context.getString(R.string.msg_pdf_imported),
                actionLabel = context.getString(R.string.msg_open),
                onAction = { operations.requestOpenDocument(id) }
            )
        )
    }
    /** A PDF tool sent to the background: the tabs' task banners show it (see [com.example.scanpro.core.operations.BackgroundTool]). */
    val backgroundTool: StateFlow<com.example.scanpro.core.operations.BackgroundTool?> = operations.backgroundTool
    /** The "… ready · Open" message of a background tool asks for the Tools tab. */
    val openToolsRequest: StateFlow<Boolean> = operations.openToolsRequest
    fun clearOpenToolsRequest() = operations.clearOpenToolsRequest()

    private val _unlockProblem = MutableStateFlow<String?>(null)
    /** Why the app could not be unlocked, for the lock screen itself: ordinary messages can name documents and wait behind it. */
    val unlockProblem: StateFlow<String?> = _unlockProblem.asStateFlow()
    fun showUnlockProblem(text: String) { _unlockProblem.value = text }
    fun clearUnlockProblem() { _unlockProblem.value = null }

    fun showMessage(value: String) = operations.showMessage(value)
    fun showMessage(value: UiMessage) = operations.showMessage(value)
    fun clearMessage(shown: UiMessage) = operations.clearMessage(shown)
    fun clearExportArtifact() = operations.clearExportArtifact()
    fun clearOpenDocumentRequest() = operations.clearOpenDocumentRequest()
    fun clearOpenWhenIdleRequest() = operations.clearOpenWhenIdleRequest()

    /**
     * A scan finished while the user was busy elsewhere: say so, with the one thing most people do next (Share as PDF),
     * instead of pulling them away. A message holds one action, so Open is not on it: the scan is the first card under
     * Recent on Home and the "Scan saved" notification opens it. [earlier]: the person is waiting for a later scan, so the
     * message says that it is the earlier one that is saved (and that Share would send).
     */
    fun announceScanSaved(id: String, earlier: Boolean = false) {
        val text = if (earlier) R.string.doc_earlier_scan_saved else R.string.doc_scan_saved
        operations.showMessage(
            UiMessage(context.getString(text), context.getString(R.string.doc_share_as_pdf), onAction = { shareSavedScan(id) })
        )
    }

    /** Hands the saved scan's PDF (rebuilt first if it is out of date) to the share sheet, named after the document. */
    internal fun shareSavedScan(id: String) {
        operations.enqueue(context.getString(R.string.msg_preparing_pdf), null) {
            val document = repository.ensurePdf(id)
            operations.publishExport(ExportArtifact(document.pdfPath, com.example.scanpro.core.util.MimeTypes.PDF, document.title))
        }
    }

    /**
     * "Discard" in the quit dialog of the camera or review: the pages stay on disk, held, while an Undo message shows for
     * [DISCARD_UNDO_MS]. Undo opens the scan again where it was; when that time is over, whatever happened to the message, the
     * pages are deleted ([DiscardUndoHold]). If the app is closed meanwhile the pages are still there, listed under "Unsaved scans".
     */
    fun discardScanWithUndo(sessionId: String, pages: Int) {
        val root = scannerSessionRoot(context)
        if (!isSessionId(root, sessionId)) return
        // The pages are kept by a timer of their own (S36), not by the message: a newer message replacing this one no
        // longer deletes them early (it only takes the Undo button away).
        discardHold.hold(sessionId)
        operations.showMessage(
            UiMessage(
                context.resources.getQuantityString(R.plurals.scan_discarded_pages, pages, pages),
                actionLabel = context.getString(R.string.common_undo),
                onAction = {
                    // The timer runs a second past the message, but check anyway: never reopen a scan already deleted.
                    if (discardHold.isHolding(sessionId)) {
                        discardHold.undo(sessionId)
                        requestDestination(ScanProDestinations.cameraResume(sessionId))
                    }
                },
                durationMs = DISCARD_UNDO_MS
            )
        )
    }

    private val discardHold = DiscardUndoHold(viewModelScope, DISCARD_UNDO_MS + DISCARD_HOLD_GRACE_MS) { sessionId ->
        withContext(Dispatchers.IO) { File(scannerSessionRoot(context), sessionId).deleteRecursively() }
    }

    fun setAppLock(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setAppLock(value) } }

    init {
        viewModelScope.launch {
            repository.takeLibraryRecoveryMessageRes()?.let { operations.showMessage(context.getString(it)) }
        }
        viewModelScope.launch {
            combine(appLockEnabled, _sessionUnlocked) { lock, unlocked -> lock == false || unlocked }
                .collect { open -> if (open) flushExternalImports() }
        }
    }

    private fun isLibraryOpen() = appLockEnabled.value == false || _sessionUnlocked.value

    // An old problem is not for the next time the app locks.
    fun markUnlocked() { _sessionUnlocked.value = true; relockClock.unlocked(); clearUnlockProblem() }

    /** The app was left; [ownLaunch] when for an activity it had just started itself (picker, share, settings: L1). */
    fun onAppStopped(nowMs: Long, ownLaunch: Boolean = false) {
        lastStopMs = nowMs
        relockClock.stopped(nowMs, ownLaunch)
    }

    /** When the app was last left, for locked folders, which never take the own-trip exemption (review round 6, finding 2). */
    private var lastStopMs = -1L

    /** L1: the activity stops only to be recreated for a configuration change; that is not a leave. */
    fun onStoppedForConfigurationChange() = relockClock.stoppedForConfiguration()

    /** L1: the screen went off while the app was away on an activity it started; that trip counts as a leave. */
    fun onScreenOff() = relockClock.screenOff()

    /** Re-locks after a real absence, but not for quick trips to the photo picker, camera or share sheet. */
    fun onAppStarted(nowMs: Long, timeoutMs: Long = appLockAfter.value.ms) {
        if (relockClock.started(nowMs, relockTimeoutMs(appLockEnabled.value, timeoutMs))) {
            _sessionUnlocked.value = false
            folderLock.relockAll()
        } else if (lastStopMs >= 0 && nowMs - lastStopMs > relockTimeoutMs(appLockEnabled.value, timeoutMs)) {
            // Away longer than the folder timeout (an own trip that the app lock let pass): folders still lock.
            folderLock.relockAll()
        }
    }

    /** The camera mode a scan request asked for (a ScanMode name), blank for the default (R33). */
    private val _scanRequestMode = MutableStateFlow("")
    val scanRequestMode: StateFlow<String> = _scanRequestMode.asStateFlow()
    /**
     * Only a real scan mode (or "QR") is passed on: the value comes from an intent any app can send, and went into the
     * camera route as it was, so "x&append=<id>" opened the camera adding pages to someone's document (F293).
     */
    fun requestScan(mode: String = "") {
        showWholeApp()
        val known = mode == ScanProDestinations.CAMERA_QR || ScanMode.entries.any { it.name == mode }
        _scanRequestMode.value = if (known) mode else ""
        _scanRequested.value = true
    }
    fun clearScanRequest() { _scanRequested.value = false }

    /** The route on screen, told by the shell: a scanner that finishes downloading does not open over another screen. */
    @Volatile var shownRoute: String? = null

    private val _destinationRequest = MutableStateFlow<String?>(null)
    /** A screen a notification asked to open; shown once the library is unlocked. */
    val destinationRequest: StateFlow<String?> = _destinationRequest.asStateFlow()
    fun requestDestination(route: String) { showWholeApp(); _destinationRequest.value = route }
    fun clearDestinationRequest() { _destinationRequest.value = null }
    /** A notification asked to open this document; it opens below the lock gate like a finished scan does. */
    fun requestOpenDocument(id: String) { showWholeApp(); operations.requestOpenDocument(id) }

    /** The viewer-only screen ([standalonePdf]) gives way: the newest thing the person asked for is what they want to see. */
    private fun showWholeApp() { if (_standalonePdf.value != null) leaveStandalonePdf() }

    /** An external PDF (ACTION_VIEW) to show in the viewer: its address and display name, if the sender gave one. */
    data class ExternalPdfViewRequest(val uri: Uri, val title: String)
    private val externalPdfViewQueue = IncomingQueue<ExternalPdfViewRequest>()
    val externalPdfViewRequest: StateFlow<ExternalPdfViewRequest?> = externalPdfViewQueue.flow

    /** Opens a PDF from another app in the viewer, without copying it into the library. */
    fun requestExternalPdfView(uri: Uri) {
        viewModelScope.launch {
            // An empty title lets the viewer use its own default.
            externalPdfViewQueue.add(ExternalPdfViewRequest(uri, displayName(uri).orEmpty()))
        }
    }

    /** The sender's name for [uri], read off the main thread: a provider can be slow. */
    private suspend fun displayName(uri: Uri): String? = withContext(Dispatchers.IO) { queryDisplayName(context, uri) }

    /**
     * A PDF that started the app by itself (another app's "Open with" or share, F481): only the viewer is shown, as in
     * other PDF apps, and Home is never built behind it; Back closes ScanPro and returns to that app. Behind the lock
     * screen like everything else. Null when the app is shown normally.
     */
    private val _standalonePdf = MutableStateFlow<ExternalPdfViewRequest?>(null)
    val standalonePdf: StateFlow<ExternalPdfViewRequest?> = _standalonePdf.asStateFlow()

    /** Photos another app sent, waiting for the camera's review to take them (F482); null when there are none. */
    private val _photosToReview = MutableStateFlow<List<Uri>?>(null)
    val photosToReview: StateFlow<List<Uri>?> = _photosToReview.asStateFlow()

    /**
     * Photos from another app (share, "Open with"). They open in the scan review first, as in other scanner apps, to be
     * cropped, filtered, put in order and named before they are saved; with "Review after scan" set to Never they are
     * saved straight away, as scans are. Call through [submitSharedPhotos], so nothing shows before unlock.
     */
    fun reviewExternalPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (reviewMode.value == ReviewMode.NEVER) {
            importImages(uris)
            return
        }
        showWholeApp()
        // Photos that arrived before the review took the earlier batch are joined to it, not dropped (audit R287).
        _photosToReview.value = mergePhotoBatches(_photosToReview.value?.map { it.toString() }, uris.map { it.toString() }).map { Uri.parse(it) }
    }

    /** Hands the photos to the camera's review once; later calls get nothing. */
    fun takePhotosToReview(): List<Uri> = _photosToReview.value.orEmpty().also { _photosToReview.value = null }

    /** Leaves the viewer-only screen for the full app (after "Add to library"). */
    fun leaveStandalonePdf() {
        _standalonePdf.value = null
        pendingExternalPdfView = null
    }
    fun clearExternalPdfViewRequest() { externalPdfViewQueue.pop() }

    /**
     * An external PDF waiting for the library to be unlocked. MainActivity saves it with its state, so it still opens
     * after Android closes the app in the background before the unlock (the queue itself lives only in memory).
     */
    @Volatile var pendingExternalPdfView: Uri? = null
        private set
    fun queueExternalPdfView(uri: Uri, closeAppOnBack: Boolean = false) {
        pendingExternalPdfView = uri
        // A second PDF sent while the viewer-only screen is up replaces the one shown, in the same screen.
        if (closeAppOnBack || _standalonePdf.value != null) {
            // Set at once (MainActivity calls this before its first frame), so the first frame is already the viewer.
            _standalonePdf.value = ExternalPdfViewRequest(uri, "")
            viewModelScope.launch {
                val name = displayName(uri) ?: return@launch
                if (_standalonePdf.value?.uri == uri) _standalonePdf.value = ExternalPdfViewRequest(uri, name)
            }
            return
        }
        submitExternalImport { pendingExternalPdfView = null; requestExternalPdfView(uri) }
    }

    /** Runs an import that came from another app now, or after unlock if the library is locked. */
    fun submitExternalImport(import: () -> Unit) = submit(PendingImport(run = import))

    /** PDFs another app shared, one document each; [leftOut] other files of the same share could not be used. */
    fun submitSharedPdfs(uris: List<Uri>, leftOut: Int = 0) =
        submit(PendingImport(pdfs = uris) { importPdfs(uris, leftOut) })

    /** Photos another app shared: they open in the scan review. */
    fun submitSharedPhotos(uris: List<Uri>) = submit(PendingImport(photos = uris) { reviewExternalPhotos(uris) })

    private fun submit(import: PendingImport) {
        if (isLibraryOpen()) import.run() else synchronized(pendingExternalImports) { pendingExternalImports += import }
    }

    /**
     * Shared PDFs and photos nothing has taken yet: behind the lock, or (photos) before the review opened. MainActivity
     * saves them with its state, as it does [pendingExternalPdfView], so they outlive the app being closed meanwhile.
     */
    val waitingSharedPdfs: List<Uri>
        get() = synchronized(pendingExternalImports) { pendingExternalImports.flatMap { it.pdfs } }
    val waitingSharedPhotos: List<Uri>
        get() = _photosToReview.value.orEmpty() + synchronized(pendingExternalImports) { pendingExternalImports.flatMap { it.photos } }

    private fun flushExternalImports() {
        val ready = synchronized(pendingExternalImports) {
            pendingExternalImports.toList().also { pendingExternalImports.clear() }
        }
        ready.forEach { it.run() }
    }

    /**
     * A persistent progress notice with a Stop button (the foreground service's notification) that lasts until the returned
     * function is called, the user stops it ([onStopped]) or two minutes pass ([onTimeout]). It does not hold the operation
     * queue, so edits, Undo, imports and saves go on meanwhile (T54-05, T55-02).
     */
    fun beginProgressNotice(label: String, onStopped: () -> Unit, onTimeout: () -> Unit): () -> Unit =
        DownloadNoticeRunner(viewModelScope, { text, block -> operations.keepAlive(text, block) })
            .begin(label, onStopped, onTimeout)

    /** A scan just handed to [ImportScanWorker]: how many pages, and the scanner session folder's name that tags the work. */
    data class ScanSaveStart(val pages: Int, val session: String)

    private val _scanSaveStarted = MutableStateFlow<ScanSaveStart?>(null)
    /**
     * Set when a new scan (camera or Google AI Scanner) has just been handed to the saving work. The shell takes it once
     * and, from a tab, opens "Saving your scan" (U29), so the wait is visible and the document follows it without a stop
     * at Home. The camera's own Save goes there itself, so the shell finds it already on screen.
     */
    val scanSaveStarted: StateFlow<ScanSaveStart?> = _scanSaveStarted.asStateFlow()
    fun clearScanSaveStarted() { _scanSaveStarted.value = null }

    /** Pages the Google AI Scanner returned, waiting for the camera's review to take them, and the folder they go into. */
    data class GooglePagesReview(val pages: List<Uri>, val folder: String?)
    private val _googlePagesToReview = MutableStateFlow<GooglePagesReview?>(null)
    val googlePagesToReview: StateFlow<GooglePagesReview?> = _googlePagesToReview.asStateFlow()

    private val _googleReviewScanRequests = MutableSharedFlow<GoogleReviewRequest>(extraBufferCapacity = 1)
    /** The review of Google pages asked for Google's scanner again (Add page, Retake); the activity opens it. */
    val googleReviewScanRequests: SharedFlow<GoogleReviewRequest> = _googleReviewScanRequests.asSharedFlow()
    fun requestGoogleScanForReview(request: GoogleReviewRequest) { _googleReviewScanRequests.tryEmit(request) }

    private val _googleReviewResult = MutableStateFlow<GoogleReviewResult?>(null)
    /** What Google's scanner returned for the review; kept until the review takes it, so a screen turn loses nothing. */
    val googleReviewResult: StateFlow<GoogleReviewResult?> = _googleReviewResult.asStateFlow()
    fun deliverGoogleReviewResult(result: GoogleReviewResult) { _googleReviewResult.value = result }
    fun googleReviewResultTaken(result: GoogleReviewResult) { _googleReviewResult.compareAndSet(result, null) }

    /** Hands the Google AI Scanner's pages to the camera's review once; later calls get nothing. */
    fun takeGooglePagesToReview(): List<Uri> = _googlePagesToReview.value?.pages.orEmpty().also { _googlePagesToReview.value = null }

    /**
     * The Google AI Scanner returned [pages]: received now, or once the app is unlocked. Behind the lock they are copied at
     * once into a scanner session of the app's own (R392): Google's own files and this queue do not outlive the process, so
     * before that a scan was lost if Android closed the app before the unlock. Left like that, the copy is listed under
     * "Unsaved scans" (itself behind the lock) with Continue; after an unlock it is deleted, as the scan goes on.
     */
    fun submitGoogleScan(pages: List<Uri>, folder: String?) {
        keptUntilUnlocked({ keepBehindTheLock(pages, folder, google = true) }) { receiveGoogleScan(pages, folder) }
    }

    /**
     * Photos picked with the app's own photo picker, saved now or after the unlock. Kept on disk meanwhile as Google's pages
     * are (F909): the picker's read grants end with the app, so the choice was lost if Android closed it before the unlock.
     */
    fun submitPickedPhotos(photos: List<Uri>) {
        // Too many is only said, in importImages: nothing to keep.
        if (photos.size > MAX_IMPORT_IMAGES) return submitExternalImport { importImages(photos) }
        keptUntilUnlocked({ keepBehindTheLock(photos, null, google = false) }) { importImages(photos) }
    }

    /** Runs [goOn] now, or behind the lock [keep]s a copy at once and runs [goOn] after the unlock, which lets go of the copy. */
    private fun keptUntilUnlocked(keep: suspend () -> File?, goOn: () -> Unit) {
        if (isLibraryOpen()) return goOn()
        val copy = viewModelScope.async(Dispatchers.IO) { keep() }
        submitExternalImport {
            goOn()
            viewModelScope.launch(Dispatchers.IO) {
                val session = copy.await() ?: return@launch
                session.deleteRecursively()
                ScanSessionClaims.release(session.name, ScanSessionClaims.STAGING)
                lockedScans -= session.name
            }
        }
    }

    /** The sessions [keptUntilUnlocked] holds; let go of when this goes away, so "Unsaved scans" lists them. */
    private val lockedScans: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    private suspend fun keepBehindTheLock(pages: List<Uri>, folder: String?, google: Boolean): File? = try {
        // Google's pages are cleaned already; picked photos start with the look camera pages get (see importImages).
        val filter = if (google) com.example.scanpro.scanner.GOOGLE_PAGE_FILTER else settings.newPageFilter()
        val look = settings.newPageAdjustments().let { if (google) it.copy(enhance = false) else it }
        val staged = GoogleScanStaging.stage(
            scannerSessionRoot(context), pages, filter, look, folder,
            if (google) GoogleScanStaging.GOOGLE_PREFIX else GoogleScanStaging.GALLERY_PREFIX, skipUnreadable = !google
        ) { uri, file -> GoogleScanStaging.copyWithRoomCheck(context.contentResolver.openInputStream(uri), file) }
        if (staged.copied == 0) null else staged.sessionDir.also { session ->
            val names = sessionPhotos(session).map { it.name }.sorted()
            writeSessionPageOrder(session, names)
            // Continue then opens them as Google's pages: whole, already cleaned, with Add page and Retake going back there.
            // Picked photos need no such note: the review looks for the page in each, as in any photo.
            if (google) writeSessionReviewState(
                session,
                SessionReviewState(
                    pages = names.associateWith { SessionPageReview(CropQuad.DEFAULT, filter, look) },
                    folder = folder, googlePages = names
                )
            )
            lockedScans += session.name
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        SafeLog.w("ScanProGoogle", "Could not keep a scan behind the lock", error)
        null
    }

    override fun onCleared() {
        synchronized(lockedScans) { lockedScans.toList() }.forEach { ScanSessionClaims.release(it, ScanSessionClaims.STAGING) }
    }

    /**
     * The Google AI Scanner returned [pages] (owner's decision, 2026-12-16): they follow "Check pages before saving" like
     * camera pages. Always and When needed open them in the camera's review (which checks them and saves at once when
     * nothing needs a look); Never saves them straight away. Call through [submitGoogleScan].
     */
    fun receiveGoogleScan(pages: List<Uri>, folder: String?) {
        if (pages.isEmpty()) return
        viewModelScope.launch {
            if (googleScanOpensReview(settings.reviewMode.first())) {
                // Pages from an earlier scan still waiting are joined, not dropped.
                val waiting = _googlePagesToReview.value
                _googlePagesToReview.value = GooglePagesReview(waiting?.pages.orEmpty() + pages, waiting?.folder ?: folder)
            } else {
                importScan(pages, folder)
            }
        }
    }

    /**
     * The Google AI Scanner's pages, saved into [folder] (the Files folder the scan was started from; null for none).
     * They are copied into a scanner session of the app's own first and saved by [ImportScanWorker], as camera scans
     * are, so a failed save keeps them under "Unsaved scans" with Retry: the scanner's own files may not last.
     */
    fun importScan(imageUris: List<Uri>, folder: String? = null) {
        if (imageUris.isEmpty()) return
        // Google's FULL mode has already cleaned the pages (shadows, stains, folds, its own filters), so they start as
        // Original with Enhance off rather than being cleaned twice (owner, 2026-12-17); each page can still be changed
        // in the review.
        stageAndSave(
            imageUris, { com.example.scanpro.scanner.GOOGLE_PAGE_FILTER }, { settings.newPageAdjustments().copy(enhance = false) },
            folder, GoogleScanStaging.GOOGLE_PREFIX,
            // "Check pages before saving" = Never: the copy shows its progress too, as it does for the other settings (problem 12).
            context.getString(R.string.scan_importing_photos)
        )
    }

    /** Where [stageAndSave] hands the staged request on; the tests replace it, as WorkManager is not running there. */
    internal var scanHandOff: (ImportRequest) -> Unit = { request -> ImportScanWorker.enqueue(context, request) }

    /**
     * Copies [imageUris] into a scanner session of the app's own (off the main thread, with a free-space check after each
     * photo) and hands them to [ImportScanWorker] with [look] and the adjustments from [start], as camera scans are. The
     * picker's and the sender's read grants end with the process, so before this a kill part-way through a large import
     * lost everything; now the copies are in the session and a failed save keeps them under "Unsaved scans" with Retry.
     */
    private fun stageAndSave(
        imageUris: List<Uri>,
        look: suspend () -> PageFilter,
        start: suspend () -> PageAdjustments,
        folder: String?,
        prefix: String,
        progressLabel: String
    ) {
        // In the operations queue (the application scope, as the gallery import was before R332), not in the activity's
        // viewModelScope: a destroyed activity would otherwise cancel the copy part-way with no message.
        operations.enqueue(progressLabel, null) {
            val filter = look()
            val adjustments = start()
            val gallery = prefix == GoogleScanStaging.GALLERY_PREFIX
            val job = currentCoroutineContext().job
            // Not cancellable as a whole: Stop used to throw the finished copies' folder away unseen, still held, so the
            // scan was neither saved nor listed until the app was started again (F886). It is asked for between photos.
            val staged = withContext(Dispatchers.IO + NonCancellable) {
                GoogleScanStaging.stage(
                    scannerSessionRoot(context), imageUris, filter, adjustments, folder, prefix,
                    // Gallery photos: one that cannot be read is left out and counted, as the old import did.
                    skipUnreadable = gallery,
                    // The gallery still has its photos; the Google scanner's pages are only here.
                    checkStopped = job::ensureActive, keepWhenStopped = !gallery
                ) { uri, file ->
                    GoogleScanStaging.copyWithRoomCheck(context.contentResolver.openInputStream(uri), file)
                }
            }
            val kept = GoogleScanStaging.handOn(staged, scanHandOff)
            val failure = staged.failure
            if (failure == null) {
                if (kept) _scanSaveStarted.value = ScanSaveStart(staged.copied, staged.sessionDir.name)
                if (staged.skipped > 0) operations.showMessage(ImportScanWorker.skippedPhotosMessage(context, staged.skipped))
                return@enqueue
            }
            val reason = outOfSpaceMessageRes(failure)?.let { context.getString(it) }
                ?: failure.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.msg_unknown_error)
            val text = context.getString(R.string.msg_could_not_save_scan, reason)
            operations.showMessage(
                // The pages that came through wait under "Unsaved scans" (with Retry there); one tap opens it.
                if (kept) UiMessage(text, actionLabel = context.getString(R.string.kept_title), onAction = { requestDestination(ScanProDestinations.KEPT_SCANS) }, isError = true)
                else UiMessage(text, isError = true)
            )
        }
    }

    /**
     * Photos picked from the gallery (or sent by another app and saved without the review), saved into [folder] (null for
     * none). They are staged and saved by [ImportScanWorker] like camera scans (see [stageAndSave]); they start with the
     * default filter and the Enhance setting camera pages get, not Original (owner's decision, 2026-12-16).
     */
    fun importImages(imageUris: List<Uri>, folder: String? = null) {
        if (imageUris.isEmpty()) return
        if (imageUris.size > MAX_IMPORT_IMAGES) {
            operations.showMessage(context.resources.getQuantityString(R.plurals.msg_import_images_limit, MAX_IMPORT_IMAGES, MAX_IMPORT_IMAGES))
            return
        }
        // The look and Enhance camera pages start with (the default filter, else Document's own), not Original;
        // each page can still be changed afterwards.
        stageAndSave(
            imageUris, { settings.newPageFilter() }, { settings.newPageAdjustments() },
            folder, GoogleScanStaging.GALLERY_PREFIX,
            context.getString(R.string.msg_import_images_progress)
        )
    }

    /** A protected PDF waiting for its password ([permissions]: the one that lifts its limits); the shell shows a prompt for it. */
    data class PdfPasswordRequest(val uri: Uri, val wrongPassword: Boolean, val permissions: Boolean = false)

    // A queue, not one slot: several protected PDFs shared at once each get their own prompt, one after another.
    private val pdfPasswordRequests = PromptQueue<PdfPasswordRequest> { a, b -> a.uri == b.uri }
    val pdfPasswordRequest: StateFlow<PdfPasswordRequest?> = pdfPasswordRequests.head
    fun cancelPdfPassword() = pdfPasswordRequests.dropHead()

    fun importPdf(uri: Uri, password: String? = null) {
        val asked = pdfPasswordRequest.value?.takeIf { it.uri == uri && password != null }
        pdfPasswordRequests.remove { it.uri == uri }
        operations.enqueue(context.getString(R.string.msg_import_pdf_progress), null, ownNotice = true) {
            // The shell says "PDF imported", and opens it only if that interrupts nothing (ImportedPdfHost). It does so
            // only once the app is looked at, so the notice for someone who left is told here.
            val id = importPdfOrAskPassword(uri, password, permissionsAsked = asked?.permissions == true)
            id?.let(operations::requestOpenImported)
            operations.notifyEnded(context.getString(if (id != null) R.string.msg_pdf_imported else R.string.notify_open_to_see))
        }
    }

    /**
     * The new document's id, or null when the PDF is protected and now waits for its password. [permissionsAsked]: [password]
     * was typed as the permissions password, so one that only opens the PDF is a wrong one.
     */
    private suspend fun importPdfOrAskPassword(uri: Uri, password: String?, permissionsAsked: Boolean = false): String? = try {
        repository.importPdf(uri, settings.pdfQuality.first(), settings.autoTitle.first(), password).id
    } catch (needsPassword: PdfPasswordRequiredException) {
        pdfPasswordRequests.offer(
            PdfPasswordRequest(uri, needsPassword.wrongPassword || permissionsAsked, needsPassword.permissions || permissionsAsked)
        )
        null
    }

    private fun sharedFilesLeftOut(count: Int): String =
        context.resources.getQuantityString(R.plurals.err_share_files_left_out, count, count)

    /** Another app shared [count] files that are neither PDFs nor photos; [before] is said first (too many were shared). */
    fun showSharedFilesLeftOut(count: Int, before: String? = null) =
        operations.showMessage(UiMessage(listOfNotNull(before, sharedFilesLeftOut(count)).joinToString("\n"), isError = true))

    /**
     * PDFs picked or shared together, one document each. Every file is its own operation, so an edit still gets its turn
     * in between; a file that fails does not stop the rest, and the last one says which did not come in ([PdfBatchTally]).
     * Someone who left the app gets one notice for the whole batch: "Couldn't finish" when a file failed.
     * [leftOut]: files shared with them that are neither PDFs nor photos; the last message counts them. One PDF is then
     * not opened by itself either: its document and "Scan saved" sheet would cover that message.
     */
    fun importPdfs(uris: List<Uri>, leftOut: Int = 0) {
        if (uris.isEmpty() || (uris.size == 1 && leftOut == 0)) return uris.forEach { importPdf(it) }
        pdfPasswordRequests.remove { it.uri in uris }
        val tally = PdfBatchTally(if (leftOut > 0) sharedFilesLeftOut(leftOut) else null)
        suspend fun sayHowItEnded() {
            tally.message(context)?.let(operations::showMessage)
            tally.notice(context).let { operations.notifyEnded(it.detail, it.failed) }
        }
        uris.forEachIndexed { index, uri ->
            val last = index == uris.lastIndex
            operations.enqueue(context.getString(R.string.msg_import_pdf_progress), null, ownNotice = true) {
                try {
                    if (importPdfOrAskPassword(uri, null) != null) tally.imported()
                } catch (stopped: CancellationException) {
                    // The runner now says "Stopped"; what else there is to say (failed or left-out files) follows it.
                    if (last && tally.hasProblems) operations.enqueue(null, null) { sayHowItEnded() }
                    throw stopped
                } catch (error: Throwable) {
                    val reason = operationFailureText(context, error)
                    tally.failed(
                        // A nameless file is told by its place among the picked ones.
                        displayName(uri) ?: "PDF ${index + 1}",
                        reason.takeIf { isAppMessage(error) || outOfSpaceMessageRes(error) != null }
                    )
                }
                if (last) sayHowItEnded()
            }
        }
    }

    /**
     * The name a scan in the review would get if it were saved now (the automatic naming rule, read from its first page),
     * for the review's Name row; null when it cannot be worked out, and the row then says Automatic as before.
     */
    suspend fun suggestScanName(firstPage: Uri, crop: CropQuad, mode: ScanMode): String? = try {
        repository.suggestScanTitle(firstPage.path?.let(::File), crop, mode, settings.autoTitle.first()).takeIf { it.isNotBlank() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }

    fun importCameraSession(
        imageUris: List<Uri>,
        mode: ScanMode,
        crops: List<CropQuad> = emptyList(),
        filters: List<PageFilter> = emptyList(),
        adjustments: List<PageAdjustments?> = emptyList(),
        /** Typed on the review screen; null names the document automatically. */
        title: String? = null,
        /** Chosen on the review screen; null saves the document outside any folder. */
        folder: String? = null,
        /** The device folder the pages were also written to as pictures (blank: it has no name); null for a PDF-only save. */
        imagesFolder: String? = null
    ) {
        if (imageUris.isEmpty()) return
        // As WorkManager work, so the scan is finished even if the app is swiped away meanwhile.
        ImportScanWorker.enqueue(context, ImportScanWorker.inputFor(imageUris, mode, crops, filters, adjustments, title, folder, imagesFolder))
        _scanSaveStarted.value = ScanSaveStart(imageUris.size, scanSessionKey(imageUris))
    }

    /** Pages shot from a document's Add page, added at its end with the review screen's outlines, filters and sliders. */
    fun appendPagesFromCamera(
        documentId: String,
        imageUris: List<Uri>,
        crops: List<CropQuad>,
        filters: List<PageFilter>,
        adjustments: List<PageAdjustments?>
    ) {
        if (imageUris.isEmpty()) return
        operations.enqueue(context.getString(R.string.msg_adding_pages), context.getString(R.string.msg_pages_added)) {
            try {
                repository.appendImages(documentId, imageUris, crops, filters, adjustments)
            } catch (error: Throwable) {
                // The photos exist nowhere else: keep them under "Unsaved scans" rather than deleting them.
                ImportScanWorker.keepUnsaved(
                    ImportScanWorker.inputFor(imageUris, ScanMode.DOCUMENT, crops, filters, adjustments),
                    error.takeUnless { it is CancellationException },
                    letGo = true
                )
                throw error
            }
            deleteCameraSession(imageUris.first())
        }
    }

    /** A page shot again from the editor: the new photo takes the old page's place, then the session is cleaned up. */
    fun replacePageFromCamera(
        target: RetakeTarget,
        imageUri: Uri,
        crop: CropQuad,
        filter: PageFilter,
        adjustments: PageAdjustments? = null
    ) {
        val number = target.position + 1
        operations.enqueue(context.getString(R.string.msg_replacing_page, number), context.getString(R.string.msg_page_retaken, number)) {
            try {
                repository.replacePage(target.documentId, target.pageId, imageUri, crop, filter, adjustments)
            } catch (error: Throwable) {
                ImportScanWorker.keepUnsaved(
                    ImportScanWorker.inputFor(listOf(imageUri), ScanMode.DOCUMENT, listOf(crop), listOf(filter), listOf(adjustments)),
                    error.takeUnless { it is CancellationException },
                    letGo = true
                )
                throw error
            }
            deleteCameraSession(imageUri)
        }
    }

    /** Drops a scanner session folder once its photos have been copied into a document. */
    private fun deleteCameraSession(photo: Uri) {
        if (photo.scheme == "file") photo.path?.let { File(it).parentFile }
            ?.takeIf { it.parentFile?.name == SESSION_ROOT }?.deleteRecursively()
    }

}

/** How long the Undo message after "Discard" stays up (about 8 s). */
internal const val DISCARD_UNDO_MS = 8_000L

/** The pages are kept this much longer than the Undo message shows, so a last-moment Undo never finds them gone. */
internal const val DISCARD_HOLD_GRACE_MS = 1_000L

/** Whether the Google AI Scanner's pages go to the camera's review (Always, When needed) or are saved at once (Never). */
internal fun googleScanOpensReview(mode: ReviewMode): Boolean = mode != ReviewMode.NEVER

/**
 * How pages just back from the Google AI Scanner are checked: Google's own preview was the first look, so "Always" counts
 * as "If needed" for them and the review opens only for a flagged page (owner, 2026-12-17 and 2026-12-26, F907).
 */
internal fun googlePagesReviewMode(mode: ReviewMode): ReviewMode = if (mode == ReviewMode.ALWAYS) ReviewMode.WHEN_NEEDED else mode
