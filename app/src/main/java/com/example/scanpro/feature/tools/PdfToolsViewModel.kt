package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.kept.KeptWorkStore
import com.example.scanpro.intelligence.TranslationSession
import com.example.scanpro.intelligence.Translator
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import com.example.scanpro.intelligence.TranslationFeature
import com.example.scanpro.intelligence.TranslationEngine
import com.example.scanpro.imaging.TranslationOutput
import com.example.scanpro.imaging.PdfTranslateTool
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.data.FeedbackPrompts
import com.example.scanpro.data.PhoneCopySetting
import com.example.scanpro.work.PhoneCopies
import com.example.scanpro.feature.tools.edit.PasswordPurpose
import com.example.scanpro.feature.tools.edit.SourcePasswordRequest
import com.example.scanpro.feature.tools.edit.kind
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.image.ImageCropEditor
import com.example.scanpro.feature.viewer.PdfRight
import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.withContext
import com.example.scanpro.core.text.userError
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.HtmlToPdf
import com.example.scanpro.imaging.OfficeConversionException
import com.example.scanpro.imaging.OfficeToHtml
import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import com.example.scanpro.core.ui.PickedSave
import com.example.scanpro.core.ui.copyFileToPickedUri
import com.example.scanpro.core.ui.failureMessage
import com.example.scanpro.core.ui.copyFilesToTree
import com.example.scanpro.R
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.imaging.CompressPdfEngine
import com.example.scanpro.imaging.CompressionPreset
import com.example.scanpro.imaging.FormField
import com.example.scanpro.imaging.FormFieldRules
import com.example.scanpro.imaging.ImageCompressConfig
import com.example.scanpro.imaging.ImageExportFormat
import com.example.scanpro.imaging.ImageMetadata
import com.example.scanpro.imaging.ImageResizeConfig
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.imaging.MergePasswordNeededException
import com.example.scanpro.imaging.InsertPagesEngine
import com.example.scanpro.imaging.PageInsertion
import com.example.scanpro.imaging.PdfPasswordNeededException
import com.example.scanpro.imaging.PdfToTextEngine
import com.example.scanpro.imaging.TextExportFormat
import com.example.scanpro.imaging.OcrEngine
import com.example.scanpro.imaging.PdfFormEngine
import com.example.scanpro.imaging.PdfOcrEngine
import com.example.scanpro.model.CropQuad
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.WatermarkConfig
import com.example.scanpro.model.OcrScript
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfToolResult
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.imaging.SplitOutput
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.data.RecentPdfStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.example.scanpro.work.ImportScanWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.annotation.PluralsRes
import com.example.scanpro.core.operations.BackgroundTool
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.core.notifications.AppNotifications
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import android.os.SystemClock
import android.provider.OpenableColumns
import com.example.scanpro.core.designsystem.readMotionEnabled
import android.text.format.Formatter
import com.example.scanpro.core.diagnostics.SafeLog
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.data.isOnlyInCache
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.feature.tools.edit.PendingEdits
import com.example.scanpro.imaging.AddScanEngine
import com.example.scanpro.imaging.BatchOutcome
import com.example.scanpro.imaging.BatchSkip
import com.example.scanpro.imaging.BatchStep
import com.example.scanpro.imaging.BatchTools
import com.example.scanpro.imaging.CropPlan
import com.example.scanpro.imaging.ImageCropSpec
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.PassportSheet
import com.example.scanpro.imaging.PassportSheetConfig
import com.example.scanpro.imaging.ImageMargin
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.MergeOptions
import com.example.scanpro.imaging.OriginalPdfReplace
import com.example.scanpro.imaging.PdfAExportTools
import com.example.scanpro.imaging.PdfBookmarkTools
import com.example.scanpro.imaging.PdfCleanupTools
import com.example.scanpro.imaging.PdfCompareTools
import com.example.scanpro.imaging.PdfCropTools
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfHeaderFooterTools
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PermissionsPasswordNeededException
import com.example.scanpro.imaging.PdfNupTools
import com.example.scanpro.imaging.PdfRedactTools
import com.example.scanpro.imaging.PdfRepairEngine
import com.example.scanpro.imaging.PdfSanitiseTools
import com.example.scanpro.imaging.PdfSignatureCheck
import com.example.scanpro.imaging.PdfStampTools
import com.example.scanpro.imaging.PdfStraightenTools
import com.example.scanpro.imaging.canWriteOriginal
import com.example.scanpro.imaging.deleteIfFails
import com.example.scanpro.imaging.isEncryptedOrUnreadable
import com.example.scanpro.imaging.isExactCopy
import com.example.scanpro.imaging.isKnownSigned
import com.example.scanpro.imaging.metadata.FileFamily
import com.example.scanpro.imaging.metadata.FileMetadataEngine
import com.example.scanpro.imaging.metadata.MetadataEdit
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.work.CacheCleaner
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay

private const val REPORT_INTERVAL_MS = 66L

/**
 * Runs the PDF tools outside the screen, so rotating the device, resizing a split-screen window or unfolding a
 * foldable never kills a running job or loses its result, and Cancel really stops the work.
 */
@HiltViewModel
class PdfToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recents: RecentPdfStore,
    private val results: ToolResultsStore,
    private val ocr: OcrEngine,
    private val operations: OperationRunner,
    private val notifications: AppNotifications,
    /** Where the version before a save over the original goes (plan A3); a test may leave it out. */
    private val recycleBin: FileRecycleBin = FileRecycleBin(context),
    /** Holds an open form's file and answers (m1), so they come back after the system ended the app in the background. */
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    /** Locks a finished PDF (from, to, password) again. Replaceable in tests, to stand in for a phone out of memory. */
    internal var lockPdf: (File, File, String) -> Unit = { from, to, password -> PdfSecurity.protect(from, to, password, enforceMinimum = false) }

    /**
     * The files a tool's pick step offers before the system picker: PDFs the tools made and PDFs opened recently, merged
     * (see [mergePickFiles]). The full lists are on Home and in Files > Processed. Empty means the picker opens at once.
     */
    internal val pickFiles: StateFlow<List<PickFile>> = combine(recents.items, results.items) { opened, made -> mergePickFiles(opened, made) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // A recent file may have been deleted, or its access revoked, since it was opened.
        viewModelScope.launch(Dispatchers.IO) { recents.prune() }
        // An unlocked working copy left behind when the app was closed while a tool was open.
        viewModelScope.launch(Dispatchers.IO) { File(context.cacheDir, WORKING_COPY_DIR).deleteRecursively() }
    }

    fun rememberPdfs(uris: List<Uri>) {
        viewModelScope.launch(Dispatchers.IO) { uris.asReversed().forEach { recents.add(it) } }
    }

    /**
     * True if the Recents row for [uri] can still be read. If not, the row is dropped and the reason shown: the file was
     * moved or deleted, or the provider took its access back (a blank viewer told the user nothing).
     */
    suspend fun checkRecent(uri: Uri): Boolean {
        val readable = withContext(Dispatchers.IO) { recents.canRead(uri) }
        if (!readable) {
            forgetPdf(uri)
            _message.value = context.getString(R.string.tools_recent_unavailable)
        }
        return readable
    }

    fun forgetPdf(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) { recents.remove(uri) }
    }

    fun clearRecentPdfs() {
        viewModelScope.launch(Dispatchers.IO) { recents.clear() }
    }

    private val _progress = MutableStateFlow<ToolProgress?>(null)
    val progress: StateFlow<ToolProgress?> = _progress.asStateFlow()
    /** Only whether a tool is running: changes on start and stop, not on every progress tick. */
    val toolRunning: StateFlow<Boolean> = _progress
        .map { it != null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _currentJob = MutableStateFlow<Job?>(null)
    /**
     * The job at work, from its very start: [toolRunning] follows the progress card, which a quick check of a file never
     * shows. The Tools screen keeps its list away while a file is being opened, card or no card.
     */
    val currentJob: StateFlow<Job?> = _currentJob.asStateFlow()

    /** Publishes [started] as [currentJob] until it ends. */
    private fun watched(started: Job): Job {
        _currentJob.value = started
        started.invokeOnCompletion {
            _currentJob.compareAndSet(started, null)
            _stillWorking.update { said -> said?.takeIf { it.job !== started } }
        }
        return started
    }

    private val _stillWorking = MutableStateFlow<StillWorking?>(null)
    /** Set when a tool did not start because another one runs; it goes when that one ends. */
    val stillWorking: StateFlow<StillWorking?> = _stillWorking.asStateFlow()
    fun clearStillWorking() { _stillWorking.value = null }

    fun sayStillWorking() {
        val running = job?.takeIf { it.isActive } ?: return
        // It may give its turn away while the question is up: the job named there is the one to stop.
        _stillWorking.value = StillWorking(_progress.value?.title, running) { if (job === running) cancel() else running.cancel() }
    }

    /** Whether another job still runs, so a Save cannot start: says which one. The page it was tapped on stays as it is. */
    fun refusedWhileBusy(): Boolean {
        if (job?.isActive != true) return false
        sayStillWorking()
        return true
    }

    private val _waiting = MutableStateFlow<WaitingTool?>(null)
    /** The translation in the background whose language pack is still being downloaded: other tools can be used meanwhile. */
    val waiting: StateFlow<WaitingTool?> = _waiting.asStateFlow()

    private val tabFilled = MutableStateFlow(false)
    /** Set by the Tools screen: a page, editor or question fills it, so a [waiting] run does not take its turn yet. */
    fun toolsTabFilled(filled: Boolean) { tabFilled.value = filled }

    /**
     * Runs [download], which only waits for the phone's download service, without keeping other tools from running: as soon as the
     * person has chosen "Keep using the app", this [run] gives its turn away, and before this returns it takes one again, in the
     * background. Not for a PDF that was opened with a password: the password is held for the tool at work only, and the
     * result must be locked with it again, so such a run keeps its turn.
     */
    private suspend fun <T> lettingOthersRun(run: ToolRun, title: String, download: suspend (say: (String) -> Unit) -> T): T {
        val downloading = MutableStateFlow(false)
        val done = coroutineScope {
            val leaving = launch(Dispatchers.Main) {
                combine(downloading, _minimised) { busy, away -> busy && away }.first { it }
                val own = job
                if (own == null || run.unlocked != null || run.permissions != null) return@launch
                run.waiting = true
                atWork = null
                _waiting.value = WaitingTool(title, _progress.value?.subtitle ?: title, own)
                job = null
                _currentJob.value = null
                _progress.value = null
                _minimised.value = false
                publishBackgroundTool()
            }
            try {
                download { text ->
                    downloading.value = true
                    if (run.waiting) sayWaiting(text) else { _progress.update { it?.copy(subtitle = text) }; publishBackgroundTool() }
                }
            } finally {
                withContext(NonCancellable) { leaving.cancelAndJoin() }
            }
        }
        if (run.waiting) takeTurn(run, title)
        return done
    }

    private fun sayWaiting(text: String) {
        _waiting.update { it?.copy(status = text) }
        publishBackgroundTool()
    }

    /** Waits until no tool runs, none has something to show and nothing is open in the Tools tab, then goes on in the background. */
    private suspend fun takeTurn(run: ToolRun, title: String) = withContext(Dispatchers.Main) {
        val others = listOf<StateFlow<Any?>>(_currentJob, _progress, _result, _failure, _toolReady, _form, _mergePassword, _sourcePassword, _passwordNeeded)
        fun free() = !tabFilled.value && others.all { it.value == null }
        if (!free()) sayWaiting(context.getString(R.string.tools_translate_waits))
        while (!free()) combine(others + tabFilled) { free() }.first { it }
        // On the main thread without a pause from here on, so no other tool can start in between.
        job = _waiting.value?.job
        _currentJob.value = job
        atWork = run
        run.waiting = false
        repeat = null
        _repeatTool.value = null
        endedWithQuestion = false
        timeLeft.reset()
        _minimised.value = true
        _progress.value = ToolProgress(title = title)
        _waiting.value = null
        publishBackgroundTool()
    }

    /** What a run that gave its turn away has to say goes where the person is: the Tools screen's failure page is about the tool opened last. */
    private fun tellAboutWaited(text: String, isError: Boolean) {
        if (screenShown) _message.value = text else operations.showMessage(UiMessage(text, isError = isError))
    }

    private val _minimised = MutableStateFlow(false)
    /**
     * True once the person chose "Keep using the app" on the running job's progress card (U30): the card gives way to
     * the task banner and the app can be used meanwhile. The job itself is the same one, still the only one.
     */
    val minimised: StateFlow<Boolean> = _minimised.asStateFlow()

    @Volatile private var screenShown = false
    /** Set by the Tools screen while it is on screen: a finished background job then shows its result there, and needs no message. */
    fun toolsScreenShown(shown: Boolean) { screenShown = shown }

    /** The job's progress card becomes a task banner in every tab; ignored when nothing runs or the job is already finishing. */
    fun keepUsingTheApp() {
        val running = _progress.value ?: return
        if (running.finishMillis > 0 || job?.isActive != true) return
        _minimised.value = true
        publishBackgroundTool()
    }

    private fun publishBackgroundTool() {
        val running = _progress.value?.takeIf { _minimised.value }
        val waits = _waiting.value
        operations.setBackgroundTool(
            when {
                running != null -> BackgroundTool(running.subtitle?.takeIf { it.isNotBlank() } ?: running.title, ::cancel, running.fraction)
                waits != null -> BackgroundTool(waits.status, waits.job::cancel)
                else -> null
            }
        )
    }

    /**
     * A job that was kept running in the background has ended while the Tools screen is not on screen: say so where the
     * person is, with a button that brings the Tools tab (and its result or its reason) up.
     */
    private fun announceAway(text: String, actionLabel: Int, isError: Boolean = false) {
        if (!_minimised.value || screenShown) return
        operations.showMessage(
            UiMessage(text, actionLabel = context.getString(actionLabel), onAction = operations::requestOpenTools, isError = isError)
        )
    }

    private fun endBackgroundRun() {
        _minimised.value = false
        publishBackgroundTool()
    }

    private val _result = MutableStateFlow<PdfToolResult?>(null)
    val result: StateFlow<PdfToolResult?> = _result.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val runMarker = ToolRunMarker(context)

    // After _message, which it sets: a tool that was running when the whole app was ended says so once, here.
    init {
        viewModelScope.launch(Dispatchers.IO) {
            val label = runMarker.recover() ?: return@launch
            _message.value = context.getString(R.string.r3_tool_ended_with_app, label.trimEnd('…', '.', ' '))
        }
    }

    /** Set by the Tools screen: the tool open there and its file, asked for as a run starts. */
    internal var openedTool: () -> OpenedTool? = { null }
    private val _ranTool = MutableStateFlow<OpenedTool?>(null)
    /** What [failure] or [result] is about: with a run in the background another tool can be opened before it ends. */
    val ranTool: StateFlow<OpenedTool?> = _ranTool.asStateFlow()

    /** Before the outcome of [run] is shown. A copy let go of meanwhile is no file to try again on: the PDF it is from is. */
    private fun tellWhatRan(run: ToolRun) {
        val copy = run.unlocked
        _ranTool.value = run.opened?.let { if (copy != null && copy !== unlocked && it.uri == copy.uri) it.copy(uri = copy.origin) else it }
    }

    /** Why the last tool run could not finish. Held until the user answers it (try again, another file, close). */
    private val _failure = MutableStateFlow<String?>(null)
    val failure: StateFlow<String?> = _failure.asStateFlow()
    fun clearFailure() { _failure.value = null }

    /** Set when Unlock PDF is given a file with no open password: there is nothing to unlock. */
    private val _unlockNotice = MutableStateFlow<Pair<Uri, PdfProtection>?>(null)
    val unlockNotice: StateFlow<Pair<Uri, PdfProtection>?> = _unlockNotice.asStateFlow()

    /** Set when Unlock PDF is given a file that needs its password; the screen asks for it. */
    private val _passwordNeeded = MutableStateFlow<Uri?>(null)
    val passwordNeeded: StateFlow<Uri?> = _passwordNeeded.asStateFlow()

    /** True when the last unlock attempt used the wrong password; the reopened dialog says so. */
    private val _wrongPassword = MutableStateFlow(false)
    val wrongPassword: StateFlow<Boolean> = _wrongPassword.asStateFlow()
    fun clearWrongPassword() { _wrongPassword.value = false }

    /** The PDF whose limits Unlock can only take off with its permissions password; the reopened dialog asks for that one. */
    private val _permissionsNeeded = MutableStateFlow<Uri?>(null)
    val permissionsNeeded: StateFlow<Uri?> = _permissionsNeeded.asStateFlow()

    private var job: Job? = null

    /** Set by a job that ends by asking the user something (and says so itself): it is then not announced as "Done". */
    private var endedWithQuestion = false

    fun clearResult() {
        if (_result.value != null) {
            // A finished tool counts towards the rating ask like a saved scan; it comes later, away from the tools.
            FeedbackPrompts.recordToolRun(context)
            if (FeedbackPrompts.isDue(context)) operations.requestFeedbackPrompt()
        }
        _result.value = null
    }
    fun clearMessage() { _message.value = null }

    /** Shows [text] the way the tools' own messages are shown. */
    fun showMessage(text: String) { _message.value = text }
    fun clearUnlockNotice() { _unlockNotice.value = null }
    fun clearPasswordNeeded() { _passwordNeeded.value = null }

    @Volatile private var batchRunning = false
    @Volatile private var batchStopRequested = false

    fun cancel() {
        // Once the work is done and the card is playing its finish, there is nothing left to stop.
        if (_progress.value?.let { it.finishMillis > 0 } == true) return
        // A batch run stops after the step it is on and keeps the files it finished (C07); every other tool is cancelled.
        if (batchRunning) { batchStopRequested = true; return }
        job?.cancel()
    }

    /**
     * Copies a result to the location the user picked. Runs here rather than in the screen, so turning the
     * phone mid-copy can't cancel it; the outcome arrives as a message either way.
     */
    fun saveTo(file: File, destination: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            // A failed copy deletes a file the picker created rather than leave it empty; one being replaced is put back as it was.
            val saved = copyFileToPickedUri(context, file.absolutePath, destination, results::keep)
            val ok = saved == PickedSave.Saved
            // Names the copy (E08): "Saved to requested location" left people asking which location.
            val name = if (!ok) null else runCatching {
                context.contentResolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull()
            _message.value = if (ok) savedCopyMessage(name, { context.getString(R.string.msg_copy_saved_as, it) }, context.getString(R.string.tools_saved_to_location))
            else saved.failureMessage(context, R.string.tools_could_not_save_file)
        }
    }


    /** Goes on by itself: a copy on the phone holds up neither the result nor the next tool. */
    private fun copyToPhone(result: PdfToolResult) {
        val files = result.parts.ifEmpty { listOf(result.outputFile) }
        viewModelScope.launch {
            if (runCatching { PhoneCopies.of(context).toolFinished(files) }.getOrDefault(0) == files.size) {
                _message.value = context.getString(R.string.phone_copy_done)
            }
        }
    }

    /**
     * What a failed tool says (E01): the out-of-space message, the app's own message when the engine stopped with one,
     * or else the tool's [fallback]. A library's own text (PdfBox's "Missing root object specification in trailer.")
     * is English, means nothing to the user and is only logged.
     */
    private fun failureText(error: Throwable, fallback: String): String {
        val outOfSpace = outOfSpaceMessageRes(error)?.let { context.getString(it) }
        if (outOfSpace == null && !isAppMessage(error)) SafeLog.w("ScanProTools", "Tool failed", error)
        return toolFailureText(error, fallback, outOfSpace)
    }

    private var lastReportAt = 0L
    private val timeLeft = TimeLeft()

    /**
     * A tool reports every page (some, every few kilobytes). The overlay cannot show more than about fifteen changes a
     * second, so in between the report is dropped; the last one (current reaches total) always goes through.
     */
    private fun report(current: Int, total: Int, subtitle: String) {
        val now = SystemClock.uptimeMillis()
        val left = timeLeft.secondsLeft(now, current, total)
        if (current < total && now - lastReportAt < REPORT_INTERVAL_MS) return
        lastReportAt = now
        _progress.update { it?.copy(subtitle = subtitle, current = current, total = total, secondsLeft = left) }
        publishBackgroundTool()
        if (total > 0) operations.noticeProgress(current.toFloat() / total)
    }

    /**
     * A run that "Same settings on another PDF" can repeat (E11): the tool's id and the same call with another file.
     * Held in memory only, like the merge passwords: never saved, gone with this view model.
     */
    private class Repeat(val tool: String, val run: (Uri) -> Unit)

    private var repeat: Repeat? = null
    private val _repeatTool = MutableStateFlow<String?>(null)

    /** The tool whose last run [repeatOn] can repeat with the same choices, or null. */
    val repeatTool: StateFlow<String?> = _repeatTool.asStateFlow()

    /** Runs the last repeatable tool again on [uri], with the same choices; false when there is nothing to repeat. */
    fun repeatOn(uri: Uri): Boolean {
        val last = repeat ?: return false
        last.run(uri)
        return true
    }

    /** One job at a time; a second request while one runs is refused with a message rather than queued silently. */
    private fun launchTool(
        @StringRes label: Int, @StringRes failure: Int, repeatWith: Repeat? = null,
        afterProtection: (suspend (PdfToolResult) -> PdfToolResult)? = null,
        onNotKept: (() -> Unit)? = null, limitsOf: Uri? = null,
        limits: (() -> PdfLimits)? = limitsOf?.let { { PdfSecurity.limits(context, it) } }, lockedWith: String? = null,
        signedSources: Map<Uri, String?> = limitsOf?.let { mapOf(it to null) }.orEmpty(),
        onKept: ((PdfToolResult) -> Unit)? = null, run: ToolRun = ToolRun(), readsOpened: Boolean = true, lockAgain: Boolean = true,
        work: suspend () -> PdfToolResult?
    ) = launchTool(
        context.getString(label), context.getString(failure), repeatWith, afterProtection, onNotKept, limits = limits, lockedWith = lockedWith,
        signedSources = signedSources, onKept = onKept, run = run, readsOpened = readsOpened, lockAgain = lockAgain, work = work
    )

    /**
     * [afterProtection] runs on the finished result once it is locked again (if it had to be), before it is kept.
     * [onNotKept] belongs to this run only: it runs once if the run ends without a kept result (it failed at any step,
     * locking again and keeping included, was cancelled, or had no output), and never after a result was kept.
     * [onKept] gets the result as soon as it is kept, off the main thread and even if the run is cancelled just then: the
     * place to remove what the result was made from, never [work], after which locking or keeping can still fail (keep-1).
     * [limits] reads the limits on printing, copying and editing of every PDF the result is made from, before [work] starts
     * (the source can be gone by the end of a long run); the strictest combination is put on the result
     * ([restoreProtection]). A tool with one source just names it as limitsOf. Unlock, Protect and PDF/A leave it out.
     * [lockedWith] is the password [work] itself locks the result with (Compare).
     * [signedSources] are the PDFs (each with its password, if typed) whose digital signature the result cannot keep: it
     * says so ([noteLostSignature]). The limitsOf source unless named; none for a tool that warns before it saves.
     * [run] is for work that may give its turn away ([lettingOthersRun]).
     * [readsOpened] is false for a tool that never reads the PDF opened for a tool (pictures, Office files, Batch, Compare):
     * that PDF's password must not lock its result. [lockAgain] is false for PDF/A, which forbids a password.
     */
    private fun launchTool(
        label: String, failure: String, repeatWith: Repeat? = null,
        afterProtection: (suspend (PdfToolResult) -> PdfToolResult)? = null,
        onNotKept: (() -> Unit)? = null, limits: (() -> PdfLimits)? = null, lockedWith: String? = null,
        signedSources: Map<Uri, String?> = emptyMap(),
        onKept: ((PdfToolResult) -> Unit)? = null, run: ToolRun = ToolRun(), readsOpened: Boolean = true, lockAgain: Boolean = true,
        work: suspend () -> PdfToolResult?
    ) {
        if (job?.isActive == true) {
            sayStillWorking()
            return
        }
        if (!readsOpened) releaseWorkingCopy()
        run.unlocked = unlocked
        run.permissions = permissionsPassword
        run.opened = run.opened ?: openedTool()
        atWork = run
        // Opened with a password, or the password taken off: its result is never copied out of the app (F1021).
        val secret = { run.unlocked != null || unlocked != null || run.permissions != null || lockedWith != null || afterProtection != null || signedSources.values.any { it != null } }
        val secretAtStart = secret()
        // The run that started last is the one offered again (a tool that cannot be repeated clears it).
        repeat = repeatWith
        _repeatTool.value = repeatWith?.tool
        _result.value = null
        _failure.value = null
        _minimised.value = false
        _progress.value = ToolProgress(title = label)
        timeLeft.reset()
        val shownAt = SystemClock.uptimeMillis()
        endedWithQuestion = false
        job = watched(viewModelScope.launch {
            var kept = false
            // Set once an [afterProtection] step (Edit PDF's Save to the original) has finished and its result is kept.
            var committed: PdfToolResult? = null
            try {
                // Held alive by the foreground service: a long merge or compression must survive the user switching apps.
                // Off the main thread: tools resolve file names and touch disk before their engines switch dispatchers.
                // The result moves out of the one-day cache into Made with tools inside keepAlive: a large output is still
                // being copied after the progress reaches 100%, and that copy must survive the user switching apps too.
                // Cancel ends the copying in of a file too, whichever tool does it ([FileLimits.stoppable]).
                val result = operations.keepAlive(label) { FileLimits.stoppable {
                    withContext(BackgroundWork.tools) {
                        // Left behind only when the process ends before the result is kept.
                        val marked = runMarker.begin(label)
                        try {
                            val sourceLimits = limits?.invoke() ?: PdfLimits.NONE
                            val signed = signedSources.filter { (uri, password) -> isKnownSigned(context, uri, password) }.keys
                            val done = work()?.let { noteLostSignature(if (lockAgain) restoreProtection(it, sourceLimits, lockedWith, run) else it, signed) }
                                ?: return@withContext null
                            val after = afterProtection
                                ?: return@withContext keepAll(done).also { result -> onKept?.let { withContext(NonCancellable + Dispatchers.IO) { it(result) } } }
                            // R236: once this step starts it may overwrite the original file, so a Cancel must not stop it
                            // half-way or report a cancel over a file that was already replaced.
                            commitUncancellable(done, onCommitted = { committed = it }) { finished ->
                                after(finished).let { it.copy(outputFile = results.keep(it.outputFile)) }
                                    .also { result -> onKept?.let { withContext(Dispatchers.IO) { it(result) } } }
                            }
                        } finally {
                            runMarker.end(marked)
                        }
                    }
                } }
                kept = result != null
                if (result != null && !run.waited) chosenOutputName = null
                // The result is already kept; the card now plays its finish before the result screen takes over.
                if (result != null) playFinish(shownAt)
                tellWhatRan(run)
                _result.value = result
                if (result != null && !secretAtStart && !secret() && PhoneCopySetting.isOn(context)) copyToPhone(result)
                if (result != null) announceAway(
                    context.getString(R.string.ux3_keepusing_ready, result.outputFile.nameWithoutExtension), R.string.ux3_keepusing_open
                ) else if (endedWithQuestion) announceAway(context.getString(R.string.ux3_keepusing_question), R.string.ux3_keepusing_open)
                // The unlocked copy a tool read from has served its purpose once the result is kept.
                if (result != null && !run.waited) releaseWorkingCopy()
                if (!endedWithQuestion) notifications.taskFinished(result?.let(::finishedText))
            } catch (cancelled: CancellationException) {
                val done = committed
                if (done != null) {
                    // Cancelled after the uncancellable step finished: its file and note are real, so report them.
                    kept = true
                    chosenOutputName = null
                    tellWhatRan(run)
                    _result.value = done
                    releaseWorkingCopy()
                    if (!endedWithQuestion) notifications.taskFinished(finishedText(done))
                } else if (run.waiting && viewModelScope.isActive) {
                    tellAboutWaited(context.getString(R.string.msg_tools_operation_cancelled), isError = false)
                } else {
                    sayCancelled()
                }
                throw cancelled
            } catch (error: Exception) {
                // The engines stop with an InterruptedException when cancelled mid-way; report that as a cancel.
                val cancelledMidWay = error is InterruptedException
                val text = if (cancelledMidWay) context.getString(R.string.msg_tools_operation_cancelled) else failureText(error, failure)
                if (cancelledMidWay) sayCancelled()
                else if (run.waited) {
                    tellAboutWaited(text, isError = true)
                    notifications.taskFailed(text)
                } else {
                    tellWhatRan(run)
                    _failure.value = text
                    notifications.taskFailed(text)
                    announceAway(text, R.string.ux3_keepusing_view, isError = true)
                }
            } catch (_: OutOfMemoryError) {
                // A huge page image is a failed tool run, not a reason to lose the app.
                val text = context.getString(R.string.msg_tools_out_of_memory)
                if (run.waited) tellAboutWaited(text, isError = true) else { tellWhatRan(run); _failure.value = text }
                notifications.taskFailed(text)
                if (!run.waited) announceAway(text, R.string.ux3_keepusing_view, isError = true)
            } finally {
                if (!kept) onNotKept?.invoke()
                if (atWork === run) atWork = null
                // Its unlocked copy was let go of while it still read it ([releaseWorkingCopy]).
                run.unlocked?.takeIf { it !== unlocked }?.let(::deleteCopy)
                // While it waited, the card and "in the background" were another tool's.
                if (run.waiting) { _waiting.value = null; publishBackgroundTool() }
                else { _progress.value = null; endBackgroundRun() }
            }
        })
    }

    /** Keeps the progress card on screen for [ToolFinish.holdMillis], telling it to play its finish meanwhile. */
    private suspend fun playFinish(shownAt: Long) {
        // Nobody is watching the card: it is a banner now, so the result is not held back for its finish.
        if (_minimised.value) return
        val hold = ToolFinish.holdMillis(SystemClock.uptimeMillis() - shownAt, readMotionEnabled(context))
        if (hold <= 0L) return
        _progress.update { it?.copy(finishMillis = hold.toInt()) }
        delay(hold)
    }

    private fun bundled(files: List<File>, prefix: String, @PluralsRes message: Int): suspend () -> PdfToolResult? = {
        if (files.isEmpty()) null
        else PdfToolResult(
            outputFile = PdfToolsEngine.bundleOutputs(context, files, "$prefix ${nameStamp()}"),
            pageCount = files.size,
            originalSizeBytes = 0,
            outputSizeBytes = files.sumOf { it.length() },
            message = context.resources.getQuantityString(message, files.size, files.size),
        )
    }

    /** [done] moved into Made with tools; every part of a separate-files result is kept, the first one being the output. */
    private fun keepAll(done: PdfToolResult): PdfToolResult {
        if (done.parts.isEmpty()) return done.copy(outputFile = results.keep(done.outputFile))
        val kept = results.keepAll(done.parts)
        return done.copy(outputFile = kept.first(), parts = kept)
    }

    /** The notification's text: the result's own, and that it has to be saved now when it could not be kept in the app. */
    private fun finishedText(result: PdfToolResult): String =
        if ((result.parts + result.outputFile).none { it.isOnlyInCache(context) }) result.message
        else listOf(result.message, context.getString(R.string.keep14_result_not_kept)).filter { it.isNotBlank() }.joinToString(" ")

    /**
     * Copies [files] into the folder the person picked ([tree], from the system folder picker). A name already in the folder is
     * numbered by the provider, never replaced. Says how many were saved.
     */
    fun saveAllTo(files: List<File>, tree: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = copyFilesToTree(context, files, tree)
            _message.value = if (saved == files.size && saved > 0)
                context.resources.getQuantityString(R.plurals.tools_saved_all_to_folder, saved, saved)
            else context.resources.getQuantityString(R.plurals.tools_saved_some_to_folder, saved, saved, files.size)
        }
    }

    /** A readable, file-safe time for output names (the zip title used to show a raw millisecond count). */
    private fun nameStamp(): String = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(java.util.Date())

    /** A name the person typed on a tool page ("Will be saved as"), for the next result of that tool on that file. */
    private data class ChosenOutputName(val uri: Uri, val suffix: String, val name: String)
    @Volatile private var chosenOutputName: ChosenOutputName? = null

    /**
     * The result's name (T22): the source's name with this tool's word in place of any word an earlier tool added
     * ([OutputName]), or the name chosen on the tool page; a name already in Made with tools gets " (2)" when kept.
     */
    private fun named(uri: Uri, suffix: String, extension: String = "pdf"): File {
        // Kept until a result is kept (m3): "Try again" after a failure or Cancel uses the typed name again.
        val chosen = chosenOutputName?.takeIf { it.uri == uri && it.suffix == suffix && extension == "pdf" }
        val name = chosen?.let { fileSafeName(it.name) + ".$extension" }
            ?: OutputName.of(PdfToolsEngine.sourceBaseName(context, uri), suffix, extension)
        return PdfToolsEngine.outputLocation(context, name)
    }

    /** What [toolId]'s result from [uri] will be called once kept ("Invoice compressed.pdf"), or null for a tool with no single PDF result. */
    internal fun plannedOutputName(uri: Uri, toolId: String): String? {
        val suffix = ToolOutputNames.forTool[toolId] ?: return null
        val dir = results.dir()
        val chosen = chosenOutputName?.takeIf { it.uri == uri && it.suffix == suffix }?.let { fileSafeName(it.name) + ".pdf" }
        val name = chosen ?: OutputName.of(PdfToolsEngine.sourceBaseName(context, uri, context.getString(R.string.tools_file_fallback_name)), suffix)
        return OutputName.unique(name) { File(dir, it).exists() }
    }

    /** The name typed on [toolId]'s page for its next result from [uri] (without ".pdf"); blank goes back to the rule. */
    internal fun chooseOutputName(uri: Uri, toolId: String, name: String) {
        val suffix = ToolOutputNames.forTool[toolId] ?: return
        chosenOutputName = name.trim().takeIf { it.isNotEmpty() }?.let { ChosenOutputName(uri, suffix, it) }
    }

    /** Runs [work] in a fresh folder that is always removed afterwards (once outputs have been moved or zipped). */
    private suspend fun <T> inScratchDir(name: String, work: suspend (File) -> T): T {
        val dir = PdfToolsEngine.outputLocation(context, name).apply { mkdirs() }
        return try {
            work(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    fun compress(uri: Uri, preset: CompressionPreset, customTargetBytes: Long? = null): Unit = launchTool(R.string.msg_tools_compressing, R.string.msg_tools_compression_failed, Repeat("compress") { compress(it, preset, customTargetBytes) }, limitsOf = uri) {
        val res = CompressPdfEngine.compressPdf(context, uri, preset, named(uri, "compressed"), ::report, customTargetBytes)
        PdfToolResult(
            outputFile = res.outputFile,
            pageCount = res.pageCount,
            originalSizeBytes = res.originalSizeBytes,
            outputSizeBytes = res.compressedSizeBytes,
            message = (if (res.compressedSizeBytes >= res.originalSizeBytes) context.getString(R.string.msg_tools_compress_no_gain, formatBytes(context, res.originalSizeBytes))
                else context.getString(R.string.msg_tools_compressed_by, res.savingsPercentage, formatBytes(context, res.originalSizeBytes), formatBytes(context, res.compressedSizeBytes))) +
                (if (res.isSearchablePreserved) "" else context.getString(R.string.msg_tools_compressed_not_searchable)) +
                if (res.missedTarget && customTargetBytes != null) context.getString(R.string.msg_tools_compress_missed_target, formatBytes(context, customTargetBytes)) else "",
            comparesSize = true
        )
    }

    fun pdfToImages(uri: Uri, format: ImageExportFormat, pages: List<Int>? = null, scale: Float = 2.5f): Unit =
        launchTool(R.string.msg_tools_exporting_pages, R.string.msg_tools_export_failed, Repeat("pdf2img") { pdfToImages(it, format, null, scale) }.takeIf { pages == null }) {
            val base = PdfToolsEngine.sourceBaseName(context, uri)
            inScratchDir("$base pages") { dir ->
                val files = PdfToolsEngine.pdfToImages(context, uri, format, dir, ::report, pages, scale)
                bundled(files, "$base pages", R.plurals.msg_tools_exported_page_images)()?.let { result ->
                    // Pictures cannot carry a password: say that they open without one, as PDF to text does (F601).
                    withoutPassword(uri, result)
                }
            }
    }

    fun split(uri: Uri, mode: SplitMode, ranges: String, everyN: Int, maxPartBytes: Long = 0L, output: SplitOutput = SplitOutput.ZIP): Unit = launchTool(R.string.msg_tools_splitting, R.string.msg_tools_split_failed, Repeat("split") { split(it, mode, ranges, everyN, maxPartBytes, output) }.takeIf { mode != SplitMode.PAGE_RANGES }, signedSources = mapOf(uri to null)) {
        val base = PdfToolsEngine.sourceBaseName(context, uri)
        inScratchDir("$base split") { dir ->
            // Read before the work: the source can be gone by the time a long split ends.
            val limits = PdfSecurity.limits(context, uri)
            val files = PdfToolsEngine.splitPdf(context, uri, mode, ranges, everyN, dir, ::report, maxPartBytes)
            // A single page larger than the limit cannot be cut further; say so rather than let it pass unnoticed.
            val oversize = if (mode == SplitMode.BY_SIZE) files.count { it.length() > maxPartBytes } else 0
            // Parts of a protected PDF are locked again one by one (F601): two or more parts leave as a zip, which the
            // lock-again step after a tool skips, so they used to come out open with no word about it.
            val relocked = protectParts(files)
            // The same for a PDF that opens freely but limits printing, copying or editing: every part keeps its limits.
            val limitsLost = !relocked && (limits.unknown ||
                (limits.flags != null && files.map { PdfSecurity.restrictInPlace(it, limits.flags, permissionsPassword = atWork?.permissions) }.contains(false)))
            val separate = output == SplitOutput.SEPARATE && files.size > 1
            val made = if (separate) {
                val moved = PdfToolsEngine.moveOutputs(context, files) { dir, name -> ToolResultsStore.freeName(dir, name) }
                PdfToolResult(
                    outputFile = moved.first(),
                    pageCount = moved.size,
                    originalSizeBytes = 0,
                    outputSizeBytes = moved.sumOf { it.length() },
                    message = context.resources.getQuantityString(R.plurals.msg_tools_split_into_separate, moved.size, moved.size),
                    parts = moved,
                )
            } else bundled(files, "$base split", R.plurals.msg_tools_split_into_files)()
            made?.let { result ->
                val notes = listOfNotNull(
                    result.message,
                    context.getString(R.string.msg_tools_reprotected).takeIf { relocked },
                    context.getString(R.string.tools_limits_not_kept).takeIf { limitsLost },
                    context.resources.getQuantityString(
                        R.plurals.tools_split_size_oversize, oversize, oversize, Formatter.formatShortFileSize(context, maxPartBytes)
                    ).takeIf { oversize > 0 }
                )
                result.copy(message = notes.joinToString(" "))
            }
        }
    }

    fun protect(uri: Uri, password: String) = protect(uri, com.example.scanpro.imaging.ProtectRequest(openPassword = password))

    /** T8: a password to open, restrictions on printing, copying and editing, or both. */
    fun protect(uri: Uri, request: com.example.scanpro.imaging.ProtectRequest) = launchTool(R.string.msg_encrypting_pdf, R.string.msg_tools_protect_failed, signedSources = mapOf(uri to null)) {
        PdfToolsEngine.protectPdf(context, uri, request, named(uri, "protected"))
    }

    /**
     * What is repaired can be the unlocked copy of a protected PDF, offered after another tool failed on it: the copy and its
     * password are kept for it then (F959); both used to go before it was read. The run says itself that it is Repair: a page or
     * editor whose Save failed stays the tool that is open.
     */
    fun repair(uri: Uri) = launchTool(
        R.string.msg_tools_repairing, R.string.msg_tools_repair_failed, limitsOf = uri,
        run = ToolRun().apply { opened = OpenedTool("repair", uri) }, readsOpened = isUnlockedCopy(uri)
    ) {
        PdfRepairEngine.repairPdf(context, uri, named(uri, "repaired"), ::report)
    }

    fun unlock(uri: Uri, password: String) = launchTool(R.string.msg_tools_unlocking, R.string.msg_tools_unlock_failed, signedSources = mapOf(uri to password), readsOpened = false) {
        try {
            PdfToolsEngine.unlockPdf(context, uri, password, named(uri, "unlocked"))
        } catch (_: InvalidPasswordException) {
            // Ask again for the same file, with the error in the dialog (a snackbar would sit behind it).
            _wrongPassword.value = true
            _passwordNeeded.value = uri
            endedWithQuestion = true
            notifications.taskFailed(context.getString(R.string.tools_wrong_password_try_again))
            null
        } catch (_: PermissionsPasswordNeededException) {
            // Empty: nothing was typed yet. Else the password opens the PDF, which is not enough to take its limits off.
            _wrongPassword.value = password.isNotEmpty()
            _permissionsNeeded.value = uri
            _passwordNeeded.value = uri
            endedWithQuestion = true
            notifications.taskFailed(context.getString(R.string.tools_unlock_limits_prompt))
            null
        }
    }

    /** Checks how a PDF is protected before asking for a password it may not have. */
    fun inspectForUnlock(uri: Uri) = launchTool(R.string.msg_tools_checking_protection, R.string.msg_tools_read_failed) {
        when (val protection = PdfToolsEngine.inspectProtection(context, uri)) {
            PdfProtection.PASSWORD_REQUIRED -> {
                _passwordNeeded.value = uri
                endedWithQuestion = true
                notifications.taskFailed(context.getString(R.string.tools_password_unlock_prompt))
            }
            else -> {
                _unlockNotice.value = uri to protection
                endedWithQuestion = true
            }
        }
        null
    }

    fun organize(tool: String, uri: Uri, specs: List<PageSpec>, extracted: List<Int>, rotations: Map<Int, Int>) =
        launchTool(R.string.msg_tools_saving_pages, R.string.msg_tools_page_operation_failed, limitsOf = uri) {
            val out = named(uri, when (tool) { "extract" -> "extracted"; "rotate" -> "rotated"; "delete" -> "pages deleted"; else -> "organised" })
            when (tool) {
                "extract" -> PdfToolsEngine.extractPages(context, uri, extracted, out, ::report, rotations)
                "rotate" -> PdfToolsEngine.rotatePages(context, uri, rotations, out, ::report)
                else -> PdfToolsEngine.organizePages(context, uri, specs, out, ::report)
            }
        }

    private val _mergePassword = MutableStateFlow<MergePasswordRequest?>(null)
    val mergePassword: StateFlow<MergePasswordRequest?> = _mergePassword.asStateFlow()

    /**
     * Passwords typed for the files of the merge being set up. Held in memory only (never in saved state, so never
     * written to disk) and forgotten as soon as that merge ends, fails, is cancelled or another one starts.
     */
    private var mergePasswords: Map<Uri, String> = emptyMap()
    private var mergeQuestions = 0

    fun merge(uris: List<Uri>, options: MergeOptions = MergeOptions()) {
        if (job?.isActive == true) {
            sayStillWorking()
            return
        }
        mergePasswords = emptyMap()
        _mergePassword.value = null
        releaseWorkingCopy() // Never reads the unlocked copy of another tool: its password must not lock this result (review of F298).
        runMerge(uris, options)
    }

    private fun runMerge(uris: List<Uri>, options: MergeOptions) {
        if (job?.isActive == true) {
            mergePasswords = emptyMap()
            sayStillWorking()
            return
        }
        val passwords = mergePasswords
        launchTool(
            context.resources.getQuantityString(R.plurals.msg_tools_merging, uris.size, uris.size), context.getString(R.string.msg_tools_merge_failed),
            limits = { strictestLimits(uris.distinct().map { it to passwords[it] }) },
            signedSources = uris.associateWith { passwords[it] }
        ) {
            var asking = false
            try {
                PdfToolsEngine.mergePdfs(context, uris, named(uris.first(), if (options.interleave) "interleaved" else "merged"), ::report, passwords, options)
            } catch (locked: MergePasswordNeededException) {
                val name = withContext(Dispatchers.IO) { displayName(locked.uri) }
                _mergePassword.value = MergePasswordRequest(uris, locked.index, name, locked.wrongPassword, ++mergeQuestions, options)
                asking = true
                endedWithQuestion = true
                // Instead of "Done", for a user who switched to another app while the files were read. F934: without the
                // file's name, as a notice never names a document.
                notifications.taskFailed(context.getString(R.string.notify_password_needed))
                null
            } finally {
                if (!asking) mergePasswords = emptyMap()
            }
        }
    }

    /** The password for the file [mergePassword] asked about: the merge starts again, with it. */
    fun submitMergePassword(password: String) {
        val request = _mergePassword.value ?: return
        _mergePassword.value = null
        mergePasswords += (request.uris[request.index] to password)
        // The run that asked ends right after asking; let it finish before the next one starts.
        val previous = job
        viewModelScope.launch {
            previous?.join()
            runMerge(request.uris, request.options)
        }
    }

    /** The password question was dismissed: the merge is dropped, and so are the passwords typed for it. */
    fun cancelMergePassword() {
        _mergePassword.value = null
        mergePasswords = emptyMap()
    }

    private val _form = MutableStateFlow<FormSession?>(null)
    val form: StateFlow<FormSession?> = _form.asStateFlow()

    /** [answers] are typed values to put back (a form restored after the app was ended, m1); the rest come from the PDF. */
    fun openForm(uri: Uri, answers: Map<String, String> = emptyMap()) = launchTool(R.string.msg_tools_reading_form_fields, R.string.msg_tools_read_form_failed) {
        val fields = PdfFormEngine.readFields(context, uri)
        if (fields.isEmpty()) {
            // Not a dead end: the screen offers to type on the same PDF with Sign (F146).
            _formWithoutFields.value = uri
        } else {
            _form.value = FormSession(uri, fields, fields.associateBy({ it.name }) { answers[it.name] ?: it.value })
        }
        null
    }

    /**
     * m1: the open form (its file and the answers changed so far) is kept in the saved state, and reopened with them
     * when this view model is made again after the system ended the app. Not for the unlocked copy of a protected PDF:
     * that copy is deleted at the start and its password was kept in memory only.
     */
    private fun restoreForm() {
        val uri = savedState.get<String>(KEY_FORM_URI)?.let(Uri::parse)
        val flat = savedState.get<ArrayList<String>>(KEY_FORM_ANSWERS).orEmpty()
        viewModelScope.launch {
            // The first value is the empty start, not a closed form: skipping it keeps the saved form until it is reopened.
            _form.drop(1).collect { session ->
                if (session == null || isUnlockedCopy(session.uri)) {
                    savedState.remove<String>(KEY_FORM_URI)
                    savedState.remove<ArrayList<String>>(KEY_FORM_ANSWERS)
                } else {
                    savedState[KEY_FORM_URI] = session.uri.toString()
                    savedState[KEY_FORM_ANSWERS] = ArrayList(session.changes.flatMap { (name, value) -> listOf(name, value) })
                }
            }
        }
        if (uri != null) openForm(uri, flat.chunked(2).filter { it.size == 2 }.associate { (name, value) -> name to value })
    }

    fun updateFormValue(name: String, value: String) {
        _form.update { session -> session?.copy(values = session.values + (name to value)) }
    }

    fun closeForm() {
        _form.value = null
        releaseWorkingCopy()
    }

    private val _formWithoutFields = MutableStateFlow<Uri?>(null)
    /** A PDF picked for Fill that has no form fields; the screen offers to type on it instead. */
    val formWithoutFields: StateFlow<Uri?> = _formWithoutFields.asStateFlow()

    fun dismissFormWithoutFields(keepWorkingCopy: Boolean = false) {
        _formWithoutFields.value = null
        if (!keepWorkingCopy) releaseWorkingCopy()
    }

    /** The form's PDF that "Replace the original" may overwrite, or null (call off the main thread). */
    internal fun formOriginalToOverwrite(source: Uri): Uri? = originalToOverwrite(source, isUnlockedCopy(source))

    /** Saves the form: [flatten] is "Lock the answers into the page"; [name] and [overwrite] come from the Save sheet. */
    fun saveForm(flatten: Boolean, name: String? = null, overwrite: Uri? = null) {
        val session = _form.value ?: return
        if (job?.isActive == true) {
            sayStillWorking()
            return
        }
        if (session.changes.isEmpty() && !flatten) {
            _message.value = context.getString(R.string.msg_tools_form_nothing_changed)
            return
        }
        // The form window would hide the progress, Cancel and any error, so it closes first. Any run that ends
        // without a kept result brings it back with the entries intact: a failed or cancelled fill, running out of
        // memory (F601), and also locking the result again or keeping it failing after the fill itself worked (B5).
        // The hook belongs to this run only, so a later tool can never bring back an old form.
        _form.value = null
        launchTool(
            R.string.msg_tools_filling_form, R.string.msg_tools_save_form_failed,
            afterProtection = overwrite?.let { original -> { result -> saveOverOriginal(original, result, isUnlockedCopy(session.uri)) } },
            onNotKept = { if (_form.value == null) _form.value = session }, limitsOf = session.uri,
            signedSources = emptyMap() // The form asks about a signature before it saves.
        ) {
            PdfFormEngine.fill(context, session.uri, session.changes, flatten, chosenOutput(name, session.uri, "filled"))
        }
    }

    /** [pages] (0-based) limits the reading to those pages; null is every page. */
    fun makeSearchable(uri: Uri, script: OcrScript, pages: Set<Int>? = null): Unit = launchTool(R.string.msg_tools_making_searchable, R.string.msg_tools_make_searchable_failed, Repeat("ocr") { makeSearchable(it, script, pages) }.takeIf { pages == null }, limitsOf = uri) {
        val outcome = PdfOcrEngine.makeSearchable(
            context, uri, script, ocr,
            named(uri, "searchable"), ::report, pages
        )
        val output = outcome.outputFile
        if (output == null) {
            val text = if (outcome.alreadyHadText == outcome.pageCount) {
                context.getString(R.string.msg_tools_already_searchable)
            } else {
                context.getString(R.string.msg_tools_no_readable_text)
            }
            _message.value = text
            // Say what happened, not a bare "Done", to someone who switched apps during a long OCR run.
            endedWithQuestion = true
            notifications.taskFinished(text)
            null
        } else {
            val made = context.resources.getQuantityString(R.plurals.msg_tools_made_pages_searchable, outcome.madeSearchable, outcome.madeSearchable)
            val extras = listOfNotNull(
                outcome.alreadyHadText.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.msg_tools_already_had_text, it, it) },
                outcome.noTextFound.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.msg_tools_had_no_readable_text, it, it) },
                outcome.notRead.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.msg_tools_pages_not_read, it, it) }
            )
            PdfToolResult(
                outputFile = output,
                pageCount = outcome.pageCount,
                originalSizeBytes = outcome.originalSizeBytes,
                outputSizeBytes = output.length(),
                message = if (extras.isEmpty()) made else context.getString(R.string.msg_tools_with_extras, made, extras.joinToString(", "))
            )
        }
    }

    /** A protected PDF that a tool or Insert pages reached; the screen asks for its password and carries on. */
    private val _sourcePassword = MutableStateFlow<SourcePasswordRequest?>(null)
    val sourcePassword: StateFlow<SourcePasswordRequest?> = _sourcePassword.asStateFlow()
    private var sourcePasswordRetry: ((String) -> Unit)? = null
    private var sourcePasswordQuestions = 0

    private suspend fun askSourcePassword(locked: PdfPasswordNeededException, purpose: PasswordPurpose, retry: (String) -> Unit) {
        val name = withContext(Dispatchers.IO) { displayName(locked.uri) }
        sourcePasswordRetry = retry
        _sourcePassword.value = SourcePasswordRequest(name, locked.wrongPassword, ++sourcePasswordQuestions, purpose)
        endedWithQuestion = true
        // Instead of "Done", for a user who switched to another app while the file was read (F934: never its name).
        notifications.taskFailed(context.getString(R.string.notify_password_needed))
    }

    /** The password for the file [sourcePassword] asked about: the tool runs again with it. It is kept in memory only. */
    fun submitSourcePassword(password: String) {
        val retry = sourcePasswordRetry
        _sourcePassword.value = null
        sourcePasswordRetry = null
        if (retry == null) return
        // The run that asked ends right after asking; let it finish before the next one starts.
        val previous = job
        viewModelScope.launch {
            previous?.join()
            retry(password)
        }
    }

    /** The question was dismissed. The PDF that pages were to be put into stays open: only the one asked about is given up. */
    fun cancelSourcePassword() {
        val inserting = _sourcePassword.value?.purpose == PasswordPurpose.INSERT
        _sourcePassword.value = null
        sourcePasswordRetry = null
        if (!inserting) releaseWorkingCopy()
    }

    private val _toolReady = MutableStateFlow<ToolTarget?>(null)
    /** Set when a single-file tool may open its options: on the picked file, or on an unlocked copy of it. */
    val toolReady: StateFlow<ToolTarget?> = _toolReady.asStateFlow()
    fun clearToolReady() { _toolReady.value = null }

    /**
     * The protected PDF the current tool was opened on, with its decrypted copy in the app's private cache. The copy is deleted
     * when the tool's result is kept, when another file is picked, when the form is closed, when the Tools screen goes
     * away, and at the next start if the app was closed in between; its password is kept in memory only, as long as the copy.
     */
    @Volatile private var unlocked: UnlockedSource? = null

    /** The job at work, with what it was started on; null while none runs, and while the only one waits for its turn. */
    @Volatile private var atWork: ToolRun? = null

    private fun workingCopyDir() = File(context.cacheDir, WORKING_COPY_DIR)

    /**
     * The PDF (or unlocked copy) the current tool was opened on, with what it still forbids: [PdfLimits.NONE] once
     * [permissionsPassword] was typed for it. That password is kept in memory only, as long as the tool is open on it (Try
     * again does not ask twice), and lifts the limits of a result too, or its own maker could never change it again.
     */
    private var toolSource: Pair<Uri, PdfLimits>? = null
    @Volatile private var permissionsPassword: String? = null

    /** What the PDF at [uri], which the current tool was opened on, still forbids; null when it was not opened here. */
    internal fun forbiddenOn(uri: Uri): PdfLimits? = toolSource?.takeIf { it.first == uri }?.second

    private fun releaseWorkingCopy() {
        toolSource = null
        permissionsPassword = null
        // A job in the background may still read the copy: it deletes it at its end.
        unlocked?.takeIf { it !== atWork?.unlocked }?.let(::deleteCopy)
        unlocked = null
    }

    private fun deleteCopy(of: UnlockedSource) {
        of.copy.delete()
        CacheCleaner.release(of.copy)
    }

    /**
     * The PDF an Edit PDF session on [source] may save over, or null when only Save a copy is offered: the opened file
     * itself, or for the unlocked copy of a protected PDF ([locked]) the protected file it came from, and only when
     * ScanPro may write to it ([canWriteOriginal]) and it forbids nothing (its own permissions password cannot be put back). Never an open file that carries an owner password. Queries the provider: call it off the main thread.
     */
    internal fun originalToOverwrite(source: Uri, locked: Boolean): Uri? {
        // Kept work whose PDF is gone goes on from a private copy, which nobody would find again: only Save a copy then.
        if (source.scheme == "file" && source.path.orEmpty().startsWith(File(context.filesDir, KeptWorkStore.KEPT_DIR).path + File.separator)) return null
        // An unlocked source with only an owner password (restrictions, no open password) would lose its restrictions:
        // the edit is saved without encryption and nothing can lock it again, so only Save a copy is offered for it.
        val original = if (!locked) source.takeUnless { isEncryptedOrUnreadable(context, it) }
        else unlockedSource(source)?.takeIf { it.limits == PdfLimits.NONE }?.origin
        return original?.takeIf { canWriteOriginal(context, it) }
    }

    /** Forgets the unlocked copy when a tool that does not use it starts, so its password is never applied to other files. */
    fun forgetUnlockedSource() = releaseWorkingCopy()

    /** The protected PDF whose unlocked copy is at [uri], for the open tool or for the job at work. */
    private fun unlockedSource(uri: Uri): UnlockedSource? = listOfNotNull(unlocked, atWork?.unlocked).firstOrNull { it.uri == uri }

    /** True when [uri] is the unlocked copy of a protected PDF whose password is held here, so a result made from it is locked again. */
    fun isUnlockedCopy(uri: Uri): Boolean = unlockedSource(uri) != null

    /** The PDF [uri] was unlocked from, with the password that opens it, or [uri] itself when it is not an unlocked copy. */
    internal fun protectedSource(uri: Uri): Pair<Uri, String?> = unlockedSource(uri)?.let { it.origin to it.password } ?: (uri to null)

    /** [result], text or pictures taken out of the PDF at [uri], with a note that it opens without the PDF's password if that has one. */
    private fun withoutPassword(uri: Uri, result: PdfToolResult): PdfToolResult =
        if (!isUnlockedCopy(uri)) result else result.copy(message = "${result.message} ${context.getString(R.string.msg_pdf_text_unprotected)}")

    /**
     * Whether a copy saved from an Edit PDF session may be written. A session on the unlocked copy of a protected PDF
     * ([locked]) needs that copy's password still held here: without it (the app was ended and restarted, or the copy was
     * released) the result could not be locked again and would be an open copy of a protected file, so it is refused.
     */
    internal fun canLockAgain(locked: Boolean): Boolean = !locked || (atWork?.unlocked ?: unlocked) != null

    /**
     * A PDF made from an unlocked working copy is locked again with the password the user typed, so a protected file does
     * not quietly turn into an open one. If that fails the result is discarded rather than saved without protection.
     * A PDF that opens freely but limits printing, copying or editing has no typed password: a result made from it gets
     * the same [limits], and says so if they could not be kept. What it was unlocked with is the [run]'s own (F883).
     */
    private fun restoreProtection(result: PdfToolResult, limits: PdfLimits, lockedWith: String?, run: ToolRun): PdfToolResult {
        val source = run.unlocked ?: return keepLimits(result, limits, lockedWith, run.permissions)
        // The parts of a separate-files result were each locked already (protectParts).
        if (result.parts.isNotEmpty()) return result
        // The unlocked copy itself has no limits, but the file it came from, or a second PDF put into it (Insert pages), can.
        return keepLimits(protectResult(result, source.password), limits + source.limits, source.password, run.permissions)
    }

    /**
     * [result] with [limits], or with a note when they could not be kept or are not known; as it is when there are none.
     * [openPassword] is the one [result] is already locked with, if any, [permissions] the one that lifts them.
     */
    private fun keepLimits(result: PdfToolResult, limits: PdfLimits, openPassword: String?, permissions: String?): PdfToolResult {
        val file = result.outputFile
        if (limits == PdfLimits.NONE || result.parts.isNotEmpty() || !file.name.endsWith(".pdf", ignoreCase = true)) return result
        val kept = limits.flags != null && file.deleteIfFails { PdfSecurity.restrictInPlace(file, limits.flags, openPassword, permissions) }
        val note = context.getString(R.string.tools_limits_not_kept).takeIf { !kept || limits.unknown }
        return result.copy(
            outputSizeBytes = file.length(),
            message = listOfNotNull(result.message, note).filter { it.isNotBlank() }.joinToString(" ")
        )
    }

    /**
     * [result] with a note that the digital signature of the [signed] PDFs it was made from is not valid in it (the original
     * keeps its own). Text and pictures carry none, and an exact copy (Compress with nothing to gain) is still signed.
     */
    private fun noteLostSignature(result: PdfToolResult, signed: Set<Uri>): PdfToolResult {
        val file = result.outputFile
        if (signed.isEmpty() || file.extension.lowercase() !in setOf("pdf", "zip") || signed.any { isExactCopy(context, it, file) }) return result
        return result.copy(
            message = listOf(result.message, context.getString(R.string.viewer_mk_note_signed)).filter { it.isNotBlank() }.joinToString(" ")
        )
    }

    /** The limits a result made from all of [sources] (each with the password typed for it) must carry. */
    private fun strictestLimits(sources: List<Pair<Uri, String?>>): PdfLimits =
        sources.fold(PdfLimits.NONE) { sofar, (uri, password) -> sofar + PdfSecurity.limits(context, uri, password) }

    /**
     * Locks each of [files] with the password of the protected PDF they were made from; false when the source was not
     * a protected one. If one cannot be locked, all are deleted and the tool fails: none is ever saved open.
     */
    private fun protectParts(files: List<File>): Boolean {
        val run = atWork ?: return false
        val source = run.unlocked ?: return false
        try {
            files.filter { it.name.endsWith(".pdf", ignoreCase = true) }.forEach { file ->
                val staged = File(file.parentFile, file.name + ".protecting")
                try {
                    lockPdf(file, staged, source.password)
                    if (!staged.renameTo(file)) staged.copyTo(file, overwrite = true)
                } finally {
                    staged.delete()
                }
                source.limits.flags?.let { check(PdfSecurity.restrictInPlace(file, it, source.password, run.permissions)) { "The limits could not be kept" } }
            }
        } catch (error: Throwable) {
            // Out of memory too, which is no Exception: launchTool reports it, but nothing may stay behind open.
            files.forEach { it.delete() }
            if (error is CancellationException || error !is Exception) throw error
            userError(R.string.msg_tools_reprotect_failed, cause = error)
        }
        return true
    }

    /** [result] locked with [password]; discarded, with a message, if that fails, never saved open. */
    private fun protectResult(result: PdfToolResult, password: String): PdfToolResult {
        val file = result.outputFile
        if (!file.name.endsWith(".pdf", ignoreCase = true)) return result
        val staged = File(file.parentFile, file.name + ".protecting")
        return try {
            lockPdf(file, staged, password)
            // A rename in the same folder replaces the output without writing the whole file a second time; a copy
            // only where the rename is refused. The finally below removes the staged file either way.
            if (!staged.renameTo(file)) staged.copyTo(file, overwrite = true)
            result.copy(
                outputSizeBytes = file.length(),
                message = listOf(result.message, context.getString(R.string.msg_tools_reprotected)).filter { it.isNotBlank() }.joinToString(" ")
            )
        } catch (error: Throwable) {
            // Out of memory too, which is no Exception: launchTool reports it, but no open copy may stay in the cache.
            file.delete()
            if (error is CancellationException || error !is Exception) throw error
            userError(R.string.msg_tools_reprotect_failed, cause = error)
        } finally {
            staged.delete()
        }
    }

    @Volatile private var stoppedInBackgroundAnnounced = false

    /** A cancelled job, on this screen and, when the person is elsewhere in the app, in the message there. */
    private fun sayCancelled() {
        val text = context.getString(R.string.msg_tools_operation_cancelled)
        _message.value = text
        // The screen's own scope is gone (the Tools entry was popped, or the app closed): that is a stop the person did
        // not ask for, and it says so (R3-M1); a Stop or Cancel they chose says "cancelled".
        if (!viewModelScope.isActive) announceStoppedInBackground()
        else if (_minimised.value && !screenShown) operations.showMessage(text)
    }

    /**
     * A job that was kept running in the background is being stopped because this view model is gone (Back popped the Tools
     * entry, or the app closed): the person is told, once, by message and notification, instead of the banner just
     * disappearing (R3-M1).
     */
    private fun announceStoppedInBackground() {
        if ((!_minimised.value && _waiting.value == null) || stoppedInBackgroundAnnounced) return
        stoppedInBackgroundAnnounced = true
        val text = context.getString(R.string.r3_tool_stopped_in_background)
        operations.showMessage(text)
        // Fire and forget: this view model's own scope is already cancelled.
        CoroutineScope(Dispatchers.Default).launch { runCatching { notifications.taskFailed(text) } }
    }

    override fun onCleared() {
        // The job is cancelled with the view model's scope: say so while the banner flag is still set.
        if (_progress.value != null || _waiting.value != null) announceStoppedInBackground()
        _waiting.value = null
        endBackgroundRun()
        releaseWorkingCopy()
    }

    /**
     * First step of every tool that reads one PDF's pages. A file that opens freely goes straight to its options; one
     * that needs a password is asked about once, here, so Compress, Split, Organise, Fill form, Watermark and the rest
     * work on protected files instead of each failing with "unlock it first". One that opens but forbids what the tool does
     * is asked about too: its permissions password (protect-2; copying for the tools that take its text or pictures out).
     */
    fun prepareTool(tool: String, uri: Uri) {
        if (job?.isActive == true) {
            sayStillWorking()
            return
        }
        // "Try again" after a failure runs the tool on the working copy itself: keep it then.
        if (unlocked?.uri != uri && toolSource?.first != uri) releaseWorkingCopy()
        // Only the password prompt is cleared here (F601): cancelSourcePassword() also deleted the working copy and forgot
        // its password, which undid the line above, so Try again on a protected PDF ran on a file that was gone.
        _sourcePassword.value = null
        sourcePasswordRetry = null
        _failure.value = null
        _ranTool.value = OpenedTool(tool, uri)
        val label = context.getString(R.string.msg_tools_checking_protection)
        job = watched(viewModelScope.launch {
            // Most files are answered in milliseconds: the progress card only appears for a slow one.
            val reveal = launch { delay(400); _progress.value = ToolProgress(title = label) }
            try {
                // Before the options, not after them: a file no tool can take is said straight away.
                withContext(Dispatchers.IO) { FileLimits.check(context, uri, PdfToolsEngine.MAX_TOOL_INPUT_BYTES) }
                // Protect itself says what to do with a file that needs a password to open.
                if (tool != PROTECT_ID && PdfToolsEngine.needsOpenPassword(context, uri)) askToolPassword(tool, uri, wrongPassword = false)
                else openIfAllowed(tool, uri, uri, when {
                    permissionsPassword != null && toolSource?.first == uri -> PdfLimits.NONE
                    unlocked?.uri == uri -> unlocked?.limits ?: PdfLimits.NONE
                    changeRightOf(tool) == null -> PdfLimits.NONE
                    else -> withContext(Dispatchers.IO) { PdfSecurity.limits(context, uri) }
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _failure.value = failureText(error, context.getString(R.string.msg_tools_read_failed))
            } catch (_: OutOfMemoryError) {
                _failure.value = context.getString(R.string.msg_tools_out_of_memory)
            } finally {
                reveal.cancel()
                _progress.value = null
                // "Keep using the app" may have been tapped on a slow check: its banner goes with it.
                endBackgroundRun()
            }
        })
    }

    /** Opens [tool] on [target] ([original], or its unlocked copy) when [limits] allow what it does, else asks for the permissions password. */
    private suspend fun openIfAllowed(tool: String, target: Uri, original: Uri, limits: PdfLimits) {
        if (changeRightOf(tool)?.givenBy(limits) == false) askPermissionsPassword(tool, target, original, wrongPassword = false)
        else {
            toolSource = target to limits
            _toolReady.value = ToolTarget(tool, target)
        }
    }

    private suspend fun askPermissionsPassword(tool: String, target: Uri, original: Uri, wrongPassword: Boolean) =
        askSourcePassword(
            PdfPasswordNeededException(original, wrongPassword),
            if (changeRightOf(tool) == PdfRight.COPY) PasswordPurpose.COPY else PasswordPurpose.PERMISSIONS
        ) { typed ->
            checkPermissions(tool, target, original, typed)
        }

    /** Opens [tool] on [target] when [password] is the permissions password of [original]; asks again when it is not. */
    private fun checkPermissions(tool: String, target: Uri, original: Uri, password: String) {
        if (job?.isActive == true) {
            sayStillWorking()
            return
        }
        _progress.value = ToolProgress(title = context.getString(R.string.msg_tools_checking_protection))
        job = watched(viewModelScope.launch {
            try {
                if (withContext(Dispatchers.IO) { PdfSecurity.isPermissionsPassword(context, original, password) }) {
                    permissionsPassword = password
                    openIfAllowed(tool, target, original, PdfLimits.NONE)
                } else askPermissionsPassword(tool, target, original, wrongPassword = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _failure.value = failureText(error, context.getString(R.string.msg_tools_read_failed))
            } catch (_: OutOfMemoryError) {
                _failure.value = context.getString(R.string.msg_tools_out_of_memory)
            } finally {
                _progress.value = null
                endBackgroundRun()
            }
        })
    }

    private suspend fun askToolPassword(tool: String, uri: Uri, wrongPassword: Boolean) =
        askSourcePassword(
            PdfPasswordNeededException(uri, wrongPassword), if (tool in PDF_TO_TEXT_IDS) PasswordPurpose.TEXT else PasswordPurpose.OPEN
        ) { typed -> unlockForTool(tool, uri, typed) }

    /** Writes an unlocked working copy of [uri] with [password] and opens [tool] on it; a wrong password asks again. */
    private fun unlockForTool(tool: String, uri: Uri, password: String) {
        if (job?.isActive == true) {
            sayStillWorking()
            return
        }
        _progress.value = ToolProgress(title = context.getString(R.string.msg_tools_unlocking))
        job = watched(viewModelScope.launch {
            var copy: File? = null
            try {
                val dest = withContext(Dispatchers.IO) {
                    val dir = workingCopyDir().apply { mkdirs() }
                    // Named after the original, so the tool's results are too ("Invoice compressed.pdf").
                    PdfToolsEngine.uniqueFile(dir, PdfToolsEngine.sourceBaseName(context, uri) + ".pdf")
                }
                copy = dest
                if (FileLimits.stoppable { PdfToolsEngine.decryptCopy(context, uri, password, dest) }) {
                    val forbidden = withContext(Dispatchers.IO) { PdfSecurity.limits(context, uri, password) }
                    unlocked = UnlockedSource(dest, uri, password, forbidden)
                    CacheCleaner.hold(dest)
                    openIfAllowed(tool, Uri.fromFile(dest), uri, forbidden)
                } else {
                    dest.delete()
                    askToolPassword(tool, uri, wrongPassword = true)
                }
            } catch (cancelled: CancellationException) {
                copy?.delete()
                throw cancelled
            } catch (error: Exception) {
                copy?.delete()
                _failure.value = failureText(error, context.getString(R.string.msg_tools_unlock_failed))
            } catch (_: OutOfMemoryError) {
                copy?.delete()
                _failure.value = context.getString(R.string.msg_tools_out_of_memory)
            } finally {
                _progress.value = null
                endBackgroundRun()
            }
        })
    }

    fun pdfToText(uri: Uri, format: TextExportFormat, script: OcrScript, oneSheet: Boolean = false, tablesOnly: Boolean = false) {
        launchTool(R.string.msg_pdf_text_reading, R.string.msg_pdf_text_failed, Repeat("pdf2text") { pdfToText(it, format, script, oneSheet = oneSheet, tablesOnly = tablesOnly) }) {
            val base = PdfToolsEngine.sourceBaseName(context, uri)
            val outcome = PdfToTextEngine.convert(
                context, uri, format, script, ocr, base,
                PdfToolsEngine.outputLocation(context, "$base.${format.extension}"), null, ::report, oneSheet, tablesOnly
            )
            val res = context.resources
            val parts = listOfNotNull(
                // "3 pages · 2 tables · 14 paragraphs · 1 image": what the file holds.
                outcome.summary?.let { sum ->
                    listOf(
                        res.getQuantityString(R.plurals.cvt_sum_pages, sum.pages, sum.pages),
                        res.getQuantityString(R.plurals.cvt_sum_tables, sum.tables, sum.tables),
                        res.getQuantityString(R.plurals.cvt_sum_paragraphs, sum.paragraphs, sum.paragraphs),
                        res.getQuantityString(R.plurals.cvt_sum_images, sum.images, sum.images)
                    ).joinToString(" · ") + "."
                },
                context.getString(R.string.msg_pdf_text_done, outcome.pageCount - outcome.emptyPages.size, outcome.pageCount),
                outcome.ocrPages.takeIf { it.isNotEmpty() }
                    ?.let { context.getString(R.string.msg_pdf_text_ocr_pages, PdfToTextEngine.pageList(it)) },
                outcome.emptyPages.takeIf { it.isNotEmpty() }
                    ?.let { context.getString(R.string.msg_pdf_text_empty_pages, PdfToTextEngine.pageList(it)) },
                outcome.ocrProblem,
                // A protected PDF gives up its protection here: say so, the way Merge does.
                context.getString(R.string.msg_pdf_text_unprotected).takeIf { isUnlockedCopy(uri) }
            )
            PdfToolResult(
                outputFile = outcome.outputFile,
                pageCount = outcome.pageCount,
                // Zero: the result is not a smaller copy of the PDF, so no "saved" badge.
                originalSizeBytes = 0,
                outputSizeBytes = outcome.outputFile.length(),
                message = parts.joinToString(" ")
            )
        }
    }

    /** Gets the translator; tests put a stand-in here. */
    internal var translatorSource: suspend (Context, (TranslationFeature.Progress) -> Unit) -> Translator = TranslationFeature::translator

    /**
     * Translate PDF: every step (reading, the language pack, each page) shows on the progress card, it can be left
     * running in the background, and the result is a file like any other tool's. In the background other tools can be used
     * while the language pack is being downloaded ([lettingOthersRun]).
     */
    fun translatePdf(uri: Uri, targetTag: String, output: TranslationOutput, script: OcrScript) {
        // One translation at a time, also while the first one waits for its language pack.
        _waiting.value?.let { first -> _stillWorking.value = StillWorking(first.title, first.job, first.job::cancel); return }
        val run = ToolRun()
        launchTool(R.string.tools_translate_progress, R.string.doc_translation_failed, limitsOf = uri, run = run) {
            val base = PdfToolsEngine.sourceBaseName(context, uri)
            var session: TranslationSession? = null
            try {
                val done = PdfTranslateTool.translate(
                    context, uri, output, script, ocr, base, PdfToolsEngine.outputLocation(context, "${base}_$targetTag.${output.extension}"), ::report
                ) { sample ->
                    val opened = lettingOthersRun(run, context.getString(R.string.tools_translate_progress)) { say ->
                        val translator = withContext(Dispatchers.Main) {
                            translatorSource(context) { step ->
                                say(
                                    when (step) {
                                        is TranslationFeature.Progress.Preparing -> context.getString(R.string.doc_preparing_translation)
                                        is TranslationFeature.Progress.Downloading -> context.getString(R.string.doc_downloading_translation, step.percent)
                                        is TranslationFeature.Progress.Installing -> context.getString(R.string.doc_installing_translation)
                                    }
                                )
                            }
                        }
                        translator.open(sample, targetTag) { percent ->
                            say(
                                if (percent == null) context.getString(R.string.tools_translate_downloading_pack)
                                else context.getString(R.string.doc_downloading_translation, percent)
                            )
                        }.also { session = it } // At once: a run stopped while it waits for its turn closes it too.
                    }
                    if (opened.sourceTag == targetTag) {
                        userError(R.string.tools_translate_same_language, TranslationEngine.labelFor(targetTag, context.resources.configuration.locales[0]))
                    }
                    opened::paragraph
                }
                val left = session?.leftInOtherLanguages ?: 0
                val notes = done.notes + listOfNotNull(
                    context.resources.getQuantityString(R.plurals.tools_translate_left_as_is, left, left).takeIf { left > 0 }
                )
                val result = PdfToolResult(
                    outputFile = done.file, pageCount = done.pages, originalSizeBytes = 0, outputSizeBytes = done.file.length(),
                    message = (listOf(context.getString(R.string.tools_translate_done)) + notes).joinToString(" "),
                    warnings = notes.joinToString(" "), copyableText = done.text
                )
                // The PDF is locked again; a Word or text file cannot be.
                if (output == TranslationOutput.PDF) result else withoutPassword(uri, result)
            } finally {
                session?.close()
            }
        }
    }

    /** Organise's "insert pages from another PDF": [specs] are the pages as arranged in the sheet. */
    fun insertPages(baseUri: Uri, specs: List<PageSpec>, insertion: PageInsertion, password: String? = null) {
        launchTool(
            R.string.msg_tools_inserting_pages, R.string.msg_tools_insert_failed,
            limits = {
                val inserted = PdfSecurity.limits(context, insertion.uri, password)
                // The limits of the other PDF are not for this one's permissions password to lift. Not known yet (it needs a
                // password to open) is not a limit: this runs again once that password is typed.
                if (inserted.flags != null) atWork?.permissions = null
                PdfSecurity.limits(context, baseUri) + inserted
            },
            signedSources = mapOf(baseUri to null, insertion.uri to password)
        ) {
            try {
                InsertPagesEngine.insertPages(context, baseUri, specs, insertion, named(baseUri, "inserted"), password, ::report)
            } catch (locked: PdfPasswordNeededException) {
                askSourcePassword(locked, PasswordPurpose.INSERT) { typed -> insertPages(baseUri, specs, insertion, typed) }
                null
            }
        }
    }

    /**
     * Add scan to PDF: the pages scanned for this tool are drawn with the outline, filter and sliders chosen on the
     * camera's review screen, as a scan saved to the library is, then added after the last page of [baseUri]. The photos
     * exist nowhere else, so the session is marked as an unsaved scan before the run starts (the saved-state copy is
     * gone by then, and a killed process never reaches the catch below); only once the finished PDF is kept is it removed.
     */
    fun addScanToPdf(baseUri: Uri, scan: ToolScanPages, order: List<PageSpec>? = null) {
        if (refusedWhileBusy()) {
            keepScanUnsaved(scan)
            return
        }
        launchTool(
            R.string.msg_tools_adding_scan, R.string.msg_tools_add_scan_failed,
            // Failed at any step or cancelled: only now are the photos free to be listed under "Unsaved scans".
            onNotKept = { ImportScanWorker.letGoOfSession(scan.toImportRequest()) }, limitsOf = baseUri,
            onKept = { settleScan(scan, it) }
        ) {
            withContext(NonCancellable + Dispatchers.IO) { ImportScanWorker.keepUnsaved(scan.toImportRequest(), null) }
            val dir = File(context.cacheDir, "add_scan_pages_${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val pages = drawScanPages(scan, dir, withProgress = true)
                AddScanEngine.appendImages(context, baseUri, pages, named(baseUri, "with scan"), ::report, order)
            } catch (error: Throwable) {
                withContext(NonCancellable + Dispatchers.IO) {
                    ImportScanWorker.keepUnsaved(scan.toImportRequest(), error.takeUnless { it is CancellationException || it is InterruptedException })
                }
                throw error
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { dir.deleteRecursively() }
            }
        }
    }

    /** The scanned pages drawn with the crop, filter and sliders chosen for each, as files in [dir] (for the placement preview and the save). */
    private suspend fun drawScanPages(scan: ToolScanPages, dir: File, withProgress: Boolean = false): List<Uri> =
        scan.uris.mapIndexed { index, uri ->
            currentCoroutineContext().ensureActive()
            if (withProgress) report(index + 1, scan.uris.size, context.getString(R.string.msg_tools_adding_scan))
            val source = uri.takeIf { it.scheme == "file" }?.path?.let(::File)?.takeIf { it.isFile }
                ?: PdfToolsEngine.copyUriToTemp(context, uri, "add_scan_page_${UUID.randomUUID()}.jpg").let { temp -> File(dir, temp.name).takeIf { temp.renameTo(it) } ?: temp }
            val drawn = File(dir, "scan_${index.toString().padStart(3, '0')}.jpg")
            ImageProcessor.renderPage(
                source, drawn,
                scan.filters.getOrNull(index) ?: PageFilter.ORIGINAL,
                0,
                scan.crops.getOrNull(index) ?: CropQuad.DEFAULT,
                scan.adjustments.getOrNull(index)?.normalized() ?: PageAdjustments.DEFAULT
            )
            Uri.fromFile(drawn)
        }

    /**
     * Add scan to PDF, before the placement screen: keeps the photos as an unsaved scan (so closing the app now loses
     * nothing) and draws them into a cache folder for the preview. Returns the folder and the pictures; the caller deletes the folder.
     */
    suspend fun prepareScanPlacement(scan: ToolScanPages): Pair<File, List<Uri>> = withContext(Dispatchers.IO) {
        withContext(NonCancellable) { ImportScanWorker.keepUnsaved(scan.toImportRequest(), null) }
        val dir = File(context.cacheDir, "add_scan_preview_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            dir to drawScanPages(scan, dir)
        } catch (error: Throwable) {
            dir.deleteRecursively()
            throw error
        }
    }

    /**
     * Pages scanned for a tool that have no PDF to go to: kept under "Unsaved scans", and the user is told. With [tell]
     * false the tool still uses them: they are only marked, and not listed until it has finished with them.
     */
    fun keepScanUnsaved(scan: ToolScanPages, tell: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) { ImportScanWorker.keepUnsaved(scan.toImportRequest(), null, letGo = tell) }
        if (tell) _message.value = context.getString(R.string.msg_tools_scan_kept)
    }

    /** Scans of a running Images to PDF whose page is gone: if that run fails, nothing else would list them. */
    private var pagelessScans: List<ToolScanPages> = emptyList()

    /**
     * Another tool was opened over Images to PDF while it was saving (or after its save failed), so its page will not come
     * back for [scans]. A run that still goes on decides about them at its end; otherwise they are listed now.
     */
    fun scansGivenUp(scans: List<ToolScanPages>) {
        if (job?.isActive == true) pagelessScans = scans else scans.forEach { keepScanUnsaved(it) }
    }

    /**
     * [scan] went into [result]: its photos are removed once that file is safe in Made with tools. If it could only stay in
     * the cache, which is emptied after a day, they stay too, under "Unsaved scans".
     */
    private fun settleScan(scan: ToolScanPages, result: PdfToolResult) {
        if (result.outputFile.parentFile == results.dir()) deleteScanSession(scan)
        else ImportScanWorker.keepUnsaved(scan.toImportRequest(), null, letGo = true)
    }

    private fun deleteScanSession(scan: ToolScanPages) {
        val photo = scan.uris.firstOrNull()?.takeIf { it.scheme == "file" } ?: return
        photo.path?.let { File(it).parentFile }
            ?.takeIf { it.parentFile?.name == SESSION_ROOT }
            ?.deleteRecursively()
    }

    fun imagesToPdf(
        uris: List<Uri>,
        pageSize: PdfPageSize = PdfPageSize.AUTO,
        quality: PdfQuality = PdfQuality.BALANCED,
        margin: ImageMargin = ImageMargin.SMALL,
        /** Camera scans among [uris]: kept under "Unsaved scans" until the PDF is kept, then removed there. */
        scans: List<ToolScanPages> = emptyList()
    ) =
        launchTool(context.resources.getQuantityString(R.plurals.msg_tools_converting_images, uris.size, uris.size), context.getString(R.string.msg_tools_convert_images_failed),
            readsOpened = false, onNotKept = {
                // The page holds its scans for another try, unless it was given up meanwhile.
                scans.filter { it in pagelessScans }.forEach { ImportScanWorker.letGoOfSession(it.toImportRequest()) }
                pagelessScans = emptyList()
            },
            onKept = { result -> scans.forEach { settleScan(it, result) } }) {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.getDefault()).format(java.util.Date())
            try {
                PdfToolsEngine.imagesToPdf(
                    context, uris, pageSize, quality,
                    PdfToolsEngine.outputLocation(context, context.getString(R.string.tools_images_pdf_name, stamp) + ".pdf"), ::report,
                    margin.points
                ).also { deleteOwnedPrecrop(*uris.toTypedArray()) }
            } finally {
                // NonCancellable: after Cancel, withContext would throw on entry and leave the ordered copies behind.
                withContext(NonCancellable + Dispatchers.IO) {
                    uris.asSequence()
                        .mapNotNull { uri -> if (uri.scheme == "file") uri.path?.let(::File)?.parentFile else null }
                        // Only the staging folder directly under the cache: this is a recursive delete.
                        .filter { it.name.startsWith("img2pdf_order_") && runCatching { it.canonicalFile.parentFile?.canonicalPath == context.cacheDir.canonicalPath }.getOrDefault(false) }
                        .distinct()
                        .forEach { it.deleteRecursively() }
                }
            }
        }

    private val _printFallback = MutableStateFlow<Triple<String, String, PrintAttributes>?>(null)
    /** HTML and a name to hand to the system print dialogue, when the PDF could not be written directly. */
    val printFallback: StateFlow<Triple<String, String, PrintAttributes>?> = _printFallback.asStateFlow()
    fun clearPrintFallback() { _printFallback.value = null }

    /**
     * Office to PDF: a Word, Excel, text, CSV or saved web page file becomes a PDF, entirely on the phone
     * ([OfficeToHtml], then the print engine via [HtmlToPdf]).
     */
    fun officeToPdf(uri: Uri, paper: PrintAttributes = HtmlToPdf.A4) = launchTool(R.string.msg_tools_converting_office, R.string.msg_tools_office_failed, readsOpened = false) {
        val resolver = context.contentResolver
        val fileName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        val kind = OfficeToHtml.kindOf(resolver.getType(uri), fileName) ?: userError(R.string.tools_err_office_unsupported)
        val name = PdfToolsEngine.sourceBaseName(context, uri, context.getString(R.string.tools_file_fallback_name))
        // The sentences the converter writes into the page are in the user's language.
        val notes = OfficeToHtml.Notes(
            imageNotShown = context.getString(R.string.tools_office_note_image),
            workbookEmpty = context.getString(R.string.tools_office_note_workbook_empty),
            fileEmpty = context.getString(R.string.tools_office_note_file_empty),
            fileTooLong = context.getString(R.string.tools_office_note_too_long),
            workbookTruncated = { cells -> context.getString(R.string.tools_office_note_workbook_truncated, cells) },
            fileTruncated = { cells -> context.getString(R.string.tools_office_note_file_truncated, cells) },
            slidesTruncated = { slides -> context.getString(R.string.office_note_slides_truncated, slides) },
        )
        val html = withContext(Dispatchers.IO) {
            try {
                resolver.openInputStream(uri)?.use { OfficeToHtml.convert(kind, it, name, notes) }
            } catch (error: OfficeConversionException) {
                userError(R.string.tools_err_office_unreadable, cause = error)
            }
        } ?: userError(R.string.tools_err_office_unreadable)
        val output = PdfToolsEngine.outputLocation(context, "$name.pdf")
        try {
            HtmlToPdf.write(context, html, output, paper)
        } catch (_: HtmlToPdf.DirectPrintUnavailable) {
            // This Android won't let the app drive the print engine itself: the user saves from the print dialogue.
            _printFallback.value = Triple(html, name, paper)
            return@launchTool null
        }
        val pages = withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(output, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { it.pageCount }
                }
            }.getOrDefault(0)
        }
        val sourceSize = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
        }.getOrNull() ?: 0L
        // A PDF the phone's own viewer cannot open, or one with no pages, is not a result (F211): it used to be kept
        // and reported as "Converted: 0 pages".
        if (pages <= 0) {
            output.delete()
            userError(R.string.office_err_empty_result)
        }
        PdfToolResult(output, pages, sourceSize, output.length(), context.resources.getQuantityString(R.plurals.msg_tools_office_done, pages, pages))
    }

    /**
     * A picked file's name, for the ordering step before Merge and Images to PDF. It asks the file's provider, which is
     * slow for a cloud file, so call it off the main thread.
     */
    fun displayName(uri: Uri): String = PdfToolsEngine.sourceBaseName(context, uri, context.getString(R.string.tools_file_fallback_name))

    private fun deleteOwnedPrecrop(vararg uris: Uri) {
        for (uri in uris) {
            if (uri.scheme != "file") continue
            val file = uri.path?.let(::File) ?: continue
            if (file.parentFile == context.cacheDir && file.name.startsWith("precrop_")) file.delete()
        }
    }

    fun compressImage(uri: Uri, config: ImageCompressConfig) =
        launchTool(R.string.tools_progress_compressing_img, R.string.tools_err_compress_img) {
            val out = named(uri, "compressed", config.outputFormat.extension)
            ImageToolsEngine.compressImage(context, uri, config, out, ::report).also { deleteOwnedPrecrop(uri) }
        }

    fun convertImage(uris: List<Uri>, targetFormat: ImageExportFormat, quality: Int = 100) =
        launchTool(R.string.tools_progress_converting_img, R.string.tools_err_convert_img) {
            val base = if (uris.size == 1) named(uris.first(), "converted", targetFormat.extension)
            else PdfToolsEngine.outputLocation(context, "converted ${nameStamp()}.${targetFormat.extension}")
            ImageToolsEngine.convertImage(context, uris, targetFormat, quality, base, ::report)
                .also { deleteOwnedPrecrop(*uris.toTypedArray()) }
        }

    fun resizeImage(uri: Uri, config: ImageResizeConfig) =
        launchTool(R.string.tools_progress_resizing_img, R.string.tools_err_resize_img) {
            val out = named(uri, ToolOutputNames.resized(config.targetWidth, config.targetHeight), config.outputFormat.extension)
            ImageToolsEngine.resizeImage(context, uri, config, out, ::report).also { deleteOwnedPrecrop(uri) }
        }

    /** A picture cropped for the dialog that asked for it ([target], see the screen's crop return); [uri] is null if the crop failed. */
    data class PrecropOutcome(val target: String, val uri: Uri?, val noSpace: Boolean = false)

    private val _precrop = MutableStateFlow<PrecropOutcome?>(null)
    val precrop: StateFlow<PrecropOutcome?> = _precrop.asStateFlow()
    fun consumePrecrop() { _precrop.value = null }

    /**
     * Crops the staged picture at [stagedPath] for a dialog to carry on with. Run here, not in the screen's own scope:
     * turning the phone cancels that scope, which dropped the crop, never reopened the dialog and left both files behind.
     * The staged copy is always removed; the result waits in [precrop] until the screen has taken it.
     */
    fun precropImage(stagedPath: String, spec: ImageCropSpec, target: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val staged = File(stagedPath)
            val format = ImageToolsEngine.formatOf(stagedPath) ?: ImageExportFormat.JPEG
            val dest = File(context.cacheDir, "precrop_${UUID.randomUUID()}.${format.extension}")
            var done = false
            var phoneFull = false
            try {
                ImageToolsEngine.cropToFile(staged, dest, spec, format)
                done = dest.exists() && dest.length() > 0
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // reported below as a failed crop, or as a full phone
                phoneFull = outOfSpaceMessageRes(error) != null
            } finally {
                staged.delete()
                if (!done) dest.delete()
            }
            _precrop.value = PrecropOutcome(target, if (done) Uri.fromFile(dest) else null, noSpace = phoneFull)
        }
    }

    /** Staged source picture for [ImageCropEditor]; [stagedPath] is null when staging failed. */
    data class CropStageOutcome(val sourceUri: Uri, val stagedPath: String?, val returnTo: String?, val noSpace: Boolean = false)

    private val _cropStage = MutableStateFlow<CropStageOutcome?>(null)
    val cropStage: StateFlow<CropStageOutcome?> = _cropStage.asStateFlow()
    fun consumeCropStage() { _cropStage.value = null }

    /**
     * Copies [uri] to a temporary file in [viewModelScope] so rotating the phone mid-copy does not cancel the copy
     * or leave a `crop_staged_*` file orphaned in cache.
     */
    fun stageCrop(uri: Uri, returnTo: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            var phoneFull = false
            var stagedFile: File? = null
            var ok = false
            try {
                stagedFile = PdfToolsEngine.copyUriToTemp(context, uri, "crop_staged_${UUID.randomUUID()}.jpg")
                ok = stagedFile.length() > 0
            } catch (cancelled: CancellationException) {
                stagedFile?.delete()
                throw cancelled
            } catch (error: Exception) {
                phoneFull = outOfSpaceMessageRes(error) != null
            } finally {
                if (!ok) stagedFile?.delete()
            }
            _cropStage.value = CropStageOutcome(
                sourceUri = uri,
                stagedPath = if (ok) stagedFile?.absolutePath else null,
                returnTo = returnTo,
                noSpace = phoneFull
            )
        }
    }

    fun cropImageRect(uri: Uri, spec: ImageCropSpec) =
        launchTool(R.string.tools_progress_cropping_img, R.string.tools_err_crop_img) {
            ImageToolsEngine.cropImageRect(context, uri, spec, File(context.cacheDir, "exports"), null, ::report)
        }

    /** Enhance photo (P3-1): a new picture with the scanner's look, shadows removed, turned or mirrored. */
    fun passportPhotos(uri: Uri, config: PassportSheetConfig) =
        launchTool(if (config.form != null) R.string.photo_form_progress else R.string.tools_passport_progress, if (config.form != null) R.string.photo_form_error else R.string.tools_passport_error) {
            PassportSheet.make(context, uri, config, File(context.cacheDir, "exports"), ::report)
        }

    fun enhanceImage(uri: Uri, config: ImageEnhanceConfig) =
        launchTool(R.string.tools_progress_enhancing_img, R.string.tools_err_enhance_img) {
            ImageToolsEngine.enhanceImage(context, uri, config, File(context.cacheDir, "exports"), ::report)
        }

    /** Image to text (P3-1): the words in one picture, read on the device, as a .txt file to copy, share or save. */
    fun imageToText(uri: Uri, script: OcrScript) =
        launchTool(R.string.tools_progress_img2text, R.string.tools_err_img2text) {
            ImageToolsEngine.imageToText(context, uri, script, ocr, File(context.cacheDir, "exports"), ::report)
        }

    fun watermarkPdf(uri: Uri, config: WatermarkConfig): Unit =
        launchTool(R.string.tools_progress_watermarking, R.string.tools_err_watermark, Repeat(STAMP_WATERMARK_ID) { watermarkPdf(it, config) }, limitsOf = uri) {
            val out = named(uri, "watermarked", "pdf")
            PdfToolsEngine.watermarkPdf(context, uri, config, out, ::report)
        }

    /** "Every page" with a picture as the mark: [options] says which pages (null: all) and where; same naming as a text watermark. */
    fun addPictureToPages(uri: Uri, options: PdfAddImageTools.Options): Unit =
        launchTool(R.string.tools_progress_watermarking, R.string.tools_err_watermark, Repeat(STAMP_WATERMARK_ID) { addPictureToPages(it, options) }, limitsOf = uri) {
            val out = named(uri, "watermarked", "pdf")
            PdfAddImageTools.addImage(context, uri, options, out, ::report)
        }

    /** Takes the watermark out of the PDF (F295). */
    fun removeWatermark(uri: Uri): Unit =
        launchTool(R.string.tools_progress_removing_watermark, R.string.tools_err_remove_watermark, Repeat(STAMP_WATERMARK_ID) { removeWatermark(it) }, limitsOf = uri) {
            val out = named(uri, ToolOutputNames.WATERMARK_REMOVED, "pdf")
            PdfStampTools.removeWatermarkFile(context, uri, out, ::report)
        }

    /** Takes the page numbers out of the PDF and adds none (F295). */
    fun removePageNumbers(uri: Uri): Unit =
        launchTool(R.string.tools_progress_page_numbers, R.string.tools_err_page_numbers, Repeat("page_numbers") { removePageNumbers(it) }, limitsOf = uri) {
            val out = named(uri, ToolOutputNames.PAGE_NUMBERS_REMOVED, "pdf")
            PdfStampTools.removePageNumbersFile(context, uri, out, ::report)
        }

    fun addPageNumbers(uri: Uri, config: PageNumbersConfig): Unit =
        launchTool(R.string.tools_progress_page_numbers, R.string.tools_err_page_numbers, Repeat("page_numbers") { addPageNumbers(it, config) }, limitsOf = uri) {
            val out = named(uri, "numbered", "pdf")
            PdfToolsEngine.addPageNumbers(context, uri, config, out, ::report)
        }

    suspend fun inspectImage(uri: Uri): ImageMetadata? = withContext(Dispatchers.IO) {
        ImageToolsEngine.inspectImage(context, uri)
    }

    // ---- Remove blank pages, Greyscale, Flatten, Extract images, PDF info and metadata ----

    private val _blankPages = MutableStateFlow<BlankPagesFound?>(null)
    /** What the blank-page check found, waiting for the user to confirm the removal. */
    val blankPages: StateFlow<BlankPagesFound?> = _blankPages.asStateFlow()
    fun clearBlankPages() {
        _blankPages.value = null
        releaseWorkingCopy()
    }

    fun findBlankPages(uri: Uri) = launchTool(R.string.tools_blank_progress_scanning, R.string.tools_blank_err_failed) {
        val scan = PdfCleanupTools.findBlankPages(context, uri, ::report)
        _blankPages.value = BlankPagesFound(uri, scan.pageCount, scan.blankPages)
        // A question, not a result: the working copy stays for the removal that may follow.
        endedWithQuestion = true
        null
    }

    fun removeBlankPages(found: BlankPagesFound) {
        _blankPages.value = null
        launchTool(R.string.tools_blank_progress_removing, R.string.tools_blank_err_failed, limitsOf = found.uri) {
            PdfCleanupTools.removePages(
                context, found.uri, found.blankPages.toSet(), named(found.uri, "no blank pages"), ::report
            )
        }
    }

    fun greyscale(uri: Uri, pages: Set<Int>? = null): Unit = launchTool(R.string.tools_grey_progress, R.string.tools_grey_err_failed, Repeat("greyscale") { greyscale(it, pages) }.takeIf { pages == null }, limitsOf = uri) {
        PdfCleanupTools.greyscale(context, uri, named(uri, ToolOutputNames.GREYSCALED), ::report, pages)
    }

    /**
     * Batch processing (F298): [steps] on each of [uris] in turn. Skipped files are listed in the result; when none
     * went through, the run fails with that list. [password] is used by a Protect step and is not kept anywhere.
     */
    fun batch(uris: List<Uri>, steps: List<BatchStep>, password: String?) =
        launchTool(R.string.tools_batch_progress, R.string.tools_batch_err_failed, readsOpened = false) {
            val chain = BatchStep.normalise(steps)
            val stamp = nameStamp()
            batchStopRequested = false
            batchRunning = true
            inScratchDir("Batch $stamp") { dir ->
                val outcome = try { BatchTools.run(
                    context, uris, chain, password, dir,
                    nameOf = { PdfToolsEngine.sourceBaseName(context, it, context.getString(R.string.tools_file_fallback_name)) },
                    onProgress = { file, files, stepIndex, step ->
                        report(
                            (file - 1) * chain.size + stepIndex, files * chain.size,
                            context.getString(R.string.tools_batch_progress_step, file, files, context.getString(stepTitleRes(step)))
                        )
                    },
                    shouldStop = { batchStopRequested }
                ) } finally { batchRunning = false }
                val skipped = batchSkippedReport(outcome.skipped)
                val limitsLost = if (outcome.limitsLost.isEmpty()) ""
                    else context.getString(R.string.tools_batch_limits_not_kept, outcome.limitsLost.joinToString(", "))
                val signed = outcome.signaturesLost
                val signaturesLost = if (signed.isEmpty()) ""
                    else context.resources.getQuantityString(R.plurals.tools_batch_signatures_not_valid, signed.size, signed.size, signed.joinToString(", "))
                if (outcome.outputs.isEmpty()) {
                    // The app's own text, so the failure line keeps the skipped list instead of the generic "Could not" (E01).
                    throw object : UserFacingException(R.string.tools_batch_err_none) {
                        override val message: String get() = listOf(super.message, skipped).filter { it.isNotEmpty() }.joinToString("\n")
                    }
                }
                val output = PdfToolsEngine.bundleOutputs(context, outcome.outputs, "Batch $stamp")
                // The zip holds them now; the loose copies would only double the space used.
                if (outcome.outputs.size > 1) dir.deleteRecursively()
                val done = outcome.outputs.size
                PdfToolResult(
                    outputFile = output,
                    pageCount = done,
                    originalSizeBytes = 0,
                    outputSizeBytes = output.length(),
                    message = listOf(batchResultLine(outcome, done), skipped, limitsLost, signaturesLost)
                        .filter { it.isNotEmpty() }.joinToString("\n")
                )
            }
        }

    /** "Processed 3 of 5 files.", or after Cancel "2 of 5 done, the rest cancelled." with the files that were kept (C07). */
    private fun batchResultLine(outcome: BatchOutcome, done: Int): String {
        if (!outcome.stopped) return context.resources.getQuantityString(R.plurals.tools_batch_result, outcome.total, done, outcome.total)
        val kept = outcome.outputs.joinToString("\n") { "• ${it.name}" }
        return context.getString(R.string.tools_batch_result_cancelled, done, outcome.total) + "\n" + kept
    }

    /** "Skipped 2 files:" and a line for each: which file, at which step, and why. Empty when none was skipped. */
    private fun batchSkippedReport(skipped: List<BatchSkip>): String {
        if (skipped.isEmpty()) return ""
        val lines = skipped.map { skip ->
            val step = skip.step
            if (step == null) context.getString(R.string.tools_batch_skip_line_open, skip.fileName, skip.reason)
            else context.getString(R.string.tools_batch_skip_line, skip.fileName, context.getString(stepTitleRes(step)), skip.reason)
        }
        return (listOf(context.resources.getQuantityString(R.plurals.tools_batch_skipped, skipped.size, skipped.size)) + lines.map { "• $it" })
            .joinToString("\n")
    }

    /** N-up: [grid] says how many pages and, when typed as rows by columns, the exact grid; a bare count is the automatic grid. */
    fun nup(uri: Uri, grid: PdfNupTools.NupGrid): Unit = launchTool(R.string.tools_nup_progress, R.string.tools_nup_err_failed, Repeat("nup") { nup(it, grid) }, limitsOf = uri) {
        PdfNupTools.nup(context, uri, grid, named(uri, "${grid.perSheet}-up"), ::report)
    }

    /** Compare PDFs (F296): the changed PDF comes back marked, with a summary of the changes in front. */
    fun compare(
        original: Uri,
        changed: Uri,
        ignoreCase: Boolean,
        originalPassword: String? = null,
        changedPassword: String? = null
    ): Unit =
        launchTool(
            R.string.tools_compare_progress, R.string.tools_compare_err_failed,
            // The summary quotes both files, so the result is as limited as the stricter of the two.
            limits = { strictestLimits(listOf(original to originalPassword, changed to changedPassword)) },
            lockedWith = changedPassword ?: originalPassword, readsOpened = false
        ) {
            try {
                val result = PdfCompareTools.compare(
                    context, original, changed, ignoreCase, named(changed, "compared"),
                    originalName = displayName(original), changedName = displayName(changed),
                    originalPassword = originalPassword, changedPassword = changedPassword, onProgress = ::report
                )
                // The marked PDF is the changed file with a summary of both: locked again with the password typed for the
                // changed file, or for the original when only that one was protected. Passwords stay in memory only.
                val locked = (changedPassword ?: originalPassword)?.let { protectResult(result, it) } ?: result
                // Two different passwords: a PDF has only one, so say which one this result is locked with.
                compareLockNoticeRes(originalPassword, changedPassword)?.let { notice ->
                    locked.copy(message = listOf(locked.message, context.getString(notice)).filter { it.isNotBlank() }.joinToString(" "))
                } ?: locked
            } catch (locked: PdfPasswordNeededException) {
                // One question per protected file: the answer goes to the file that asked (both, when it is the same file).
                askSourcePassword(locked, PasswordPurpose.OPEN) { typed ->
                    val (forOriginal, forChanged) = comparePasswordsAfterAnswer(locked.uri, original, changed, typed, originalPassword, changedPassword)
                    compare(original, changed, ignoreCase, originalPassword = forOriginal, changedPassword = forChanged)
                }
                null
            }
        }

    fun headerFooter(uri: Uri, config:PdfHeaderFooterTools.HeaderFooterConfig): Unit =
        launchTool(R.string.tools_hf_progress, R.string.tools_hf_err_failed, Repeat("header_footer") { headerFooter(it, config) }, limitsOf = uri) {
            PdfHeaderFooterTools.headerFooter(context, uri, config, named(uri, ToolOutputNames.HEADER_FOOTER), ::report)
        }

    /**
     * Redact areas: [prepared] is the redacted copy the user checked before saving (in the cache); it is kept as it is
     * rather than made again, and removed from the cache once copied. Without one the copy is made here.
     */
    fun redactBoxes(uri: Uri, boxes: List<PdfRedactTools.DrawnBox>, prepared: PdfToolResult? = null) =
        launchTool(R.string.tools_redact_progress, R.string.tools_redact_err_failed, onNotKept = { prepared?.outputFile?.delete() }, limitsOf = uri) {
            if (prepared == null) return@launchTool PdfRedactTools.redactBoxes(context, uri, boxes, named(uri, "redacted"), ::report)
            val target = named(uri, "redacted")
            try {
                prepared.outputFile.copyTo(target, overwrite = true)
            } finally {
                prepared.outputFile.delete()
            }
            prepared.copy(outputFile = target, outputSizeBytes = target.length())
        }

    /** Bookmarks editor (N5): a copy with the edited bookmarks in place of the file's own. */
    fun saveBookmarks(uri: Uri, bookmarks: List<PdfBookmarkTools.Bookmark>) =
        launchTool(R.string.bookmarks_progress, R.string.bookmarks_err_failed, limitsOf = uri) {
            PdfBookmarkTools.save(context, uri, bookmarks, named(uri, "bookmarks"), ::report)
        }

    /** PDF/A export (N6): a copy made for PDF/A-2b, with a note of what had to change. */
    fun exportPdfA(uri: Uri): Unit =
        launchTool(R.string.pdfa_progress, R.string.pdfa_err_failed, Repeat("pdfa") { exportPdfA(it) }, signedSources = mapOf(uri to null), lockAgain = false) {
            val result = PdfAExportTools.export(context, uri, named(uri, ToolOutputNames.PDF_A), context.getString(R.string.app_name), ::report)
            // PDF/A forbids encryption (ISO 19005-2, 6.1.3): a copy made from an unlocked protected PDF is not locked
            // again, and the result says so, instead of being re-encrypted into a file that is no longer PDF/A.
            if (!isUnlockedCopy(uri)) result
            else result.copy(message = listOf(result.message, context.getString(R.string.pdfa_unprotected_note)).filter { it.isNotBlank() }.joinToString(" "))
        }

    /** Straighten pages (N9): turns the chosen pages straight by the tilt measured on each. */
    fun straightenPages(uri: Uri, angles: Map<Int, Float>) =
        launchTool(R.string.straighten_progress, R.string.straighten_err_failed, limitsOf = uri) {
            PdfStraightenTools.straightenPdf(context, uri, angles, named(uri, "straightened"), ::report)
        }

    /** Remove hidden data (N7): removes the ticked kinds and saves the whole file afresh (earlier versions dropped). */
    fun sanitise(uri: Uri, chosen: Set<PdfSanitiseTools.Category>): Unit =
        launchTool(R.string.sanitise_progress, R.string.sanitise_err_failed, Repeat("sanitise") { sanitise(it, chosen) }, limitsOf = uri, signedSources = emptyMap()) { // The page warns before it saves.
            PdfSanitiseTools.sanitise(context, uri, chosen, named(uri, "cleaned"), ::report)
        }

    /** Fill scanned forms (N8): writes the typed text and ticks into the pages. */
    fun fillScannedForm(uri: Uri, entries: List<PdfFillScanTools.FillEntry>, name: String? = null, overwrite: Uri? = null) =
        launchTool(
            R.string.fill_scan_progress, R.string.fill_scan_err_failed, limitsOf = uri, signedSources = emptyMap(), // Its Save asks about a signature first.
            afterProtection = overwrite?.let { original -> { result -> saveOverOriginal(original, result, isUnlockedCopy(uri)) } }
        ) {
            PdfFillScanTools.fillPdf(context, uri, entries, chosenOutput(name, uri, "filled"), onProgress = ::report)
        }

    /** The file a save writes: [name] chosen in the Save sheet (without ".pdf"), or the tool's own rule when none was chosen. */
    private fun chosenOutput(name: String?, uri: Uri, suffix: String): File {
        val chosen = name?.trim()?.let { if (it.endsWith(".pdf", ignoreCase = true)) it.dropLast(4) else it }?.trim().orEmpty()
        return if (chosen.isEmpty()) named(uri, suffix) else PdfToolsEngine.outputLocation(context, fileSafeName(chosen) + ".pdf")
    }

    fun cropPdf(uri: Uri, options: PdfCropTools.CropOptions): Unit =
        launchTool(R.string.tools_crop_pdf_progress, R.string.tools_crop_pdf_err_failed, Repeat("crop_pdf") { cropPdf(it, options) }, limitsOf = uri) {
            PdfCropTools.cropPdf(context, uri, options, named(uri, "cropped"), ::report)
        }

    /** Crop chosen by hand: one crop for all pages, or a crop of its own on some (F241). */
    fun cropPdfPlan(uri: Uri, plan: CropPlan) =
        launchTool(R.string.tools_crop_pdf_progress, R.string.tools_crop_pdf_err_failed, limitsOf = uri) {
            PdfCropTools.cropPdfPlan(context, uri, plan, named(uri, "cropped"), ::report)
        }

    fun redact(uri: Uri, terms: List<String>, matchCase: Boolean, wholeWords: Boolean = true, kept: Set<Int> = emptySet()): Unit =
        launchTool(R.string.tools_redact_progress, R.string.tools_redact_err_failed, Repeat("redact") { redact(it, terms, matchCase, wholeWords) }, limitsOf = uri) {
            // A file name holding a redacted word would give it away: such a copy is named by the time instead.
            val base = PdfToolsEngine.sourceBaseName(context, uri)
            val out = if (terms.any { it.isNotBlank() && base.contains(it.trim(), ignoreCase = true) }) {
                PdfToolsEngine.outputLocation(context, "redacted ${nameStamp()}.pdf")
            } else {
                named(uri, "redacted")
            }
            PdfRedactTools.redact(context, uri, terms, matchCase, out, ::report, wholeWords = wholeWords, kept = kept)
        }

    /**
     * Edit PDF's Save a copy (P2-1): the open mode's [pending] changes written on the session's newest working copy
     * [base] (or that copy as it is) into a new file in Made with tools called [name]. The original is not changed. [locked]
     * says the session started on the unlocked copy of a protected PDF (see [canLockAgain]); [notes] is what the engine
     * said about the earlier modes' copies, added to the result's own.
     */
    internal fun saveEditSession(
        base: Uri,
        pending: PendingEdits?,
        name: String,
        locked: Boolean,
        notes: String,
        write: suspend (PendingEdits, Uri, File) -> PdfToolResult,
        /** The opened PDF to save over ([originalToOverwrite]), or null for Save a copy. */
        overwrite: Uri? = null,
        /** The PDF the session was opened on: a copy keeps its limits on printing, copying and editing. */
        source: Uri? = null,
        /** Those limits as they were read when the session opened; null (not read yet) or unknown reads [source] now. */
        limitsAtOpen: PdfLimits? = null
    ) = launchTool(
        R.string.tools_edit_progress, R.string.tools_edit_err_failed,
        limits = source?.let { { limitsAtOpen?.takeIf { known -> !known.unknown } ?: PdfSecurity.limits(context, it) } },
        afterProtection = overwrite?.let { original -> { result -> saveOverOriginal(original, result, locked) } }
    ) {
        if (!canLockAgain(locked)) userError(R.string.msg_tools_reprotect_failed)
        val trimmed = name.trim()
        val chosen = (if (trimmed.endsWith(".pdf", ignoreCase = true)) trimmed.dropLast(4) else trimmed).trim()
        val output = PdfToolsEngine.outputLocation(context, fileSafeName(chosen.ifEmpty { "edited" }) + ".pdf")
        if (pending != null && !pending.isEmpty) {
            write(pending, base, output).let { done ->
                done.copy(message = listOf(notes, done.message).filter { it.isNotBlank() }.joinToString(" "))
            }
        } else {
            withContext(Dispatchers.IO) {
                val staging = File(output.parentFile, "${output.name}.tmp_${UUID.randomUUID()}")
                try {
                    context.contentResolver.openInputStream(base)?.use { input -> staging.outputStream().use { input.copyTo(it) } }
                        ?: error("cannot read the working copy")
                    val pages = PdfToolsEngine.openPdf(staging).use { it.numberOfPages }
                    if (!staging.renameTo(output)) { staging.copyTo(output, overwrite = true) }
                    PdfToolResult(output, pages, output.length(), output.length(), notes)
                } finally {
                    staging.delete()
                }
            }
        }
    }

    /**
     * Writes the finished edit over [original] (PLAN-edit-3; the owner asked on 2026-12-10 to save the same PDF). The
     * version before the edits goes to Made with tools first and stays there; on any failure the original is left as it
     * was (or put back from that copy) and the edits are still kept as a copy, so nothing is lost either way.
     */
    private suspend fun saveOverOriginal(original: Uri, result: PdfToolResult, locked: Boolean): PdfToolResult =
        // NonCancellable (R236): a Cancel while the original is being written must not leave it half-replaced.
        withContext(NonCancellable + Dispatchers.IO) {
        val base = PdfToolsEngine.sourceBaseName(context, original)
        val safety = PdfToolsEngine.outputLocation(context, context.getString(R.string.edit_session_before_edit_name, base) + ".pdf")
        val outcome = OriginalPdfReplace.replace(
            edited = result.outputFile,
            password = if (locked) atWork?.unlocked?.password else null,
            expectProtected = locked,
            safetyCopy = safety,
            // In Made with tools before the original is touched: the app or phone may stop during the write. A copy that
            // could only stay in the cache is deleted after a day, so then the original is not touched at all.
            secure = { copy -> results.keep(copy).also { check(!it.isOnlyInCache(context)) { "the version before could not be kept" } } },
            readOriginal = { context.contentResolver.openInputStream(original) },
            writeOriginal = { context.contentResolver.openOutputStream(original, "wt") }
        )
        // Replaced: the version before moves on to the Recycle bin, restorable over the original for 30 days (A3). Any
        // other outcome leaves it in Made with tools, where the failure message points.
        val binned = (outcome as? OriginalPdfReplace.Outcome.Replaced)?.let {
            runCatching { recycleBin.adopt(it.safetyCopy, "$base.pdf", original.toString()) }.getOrNull()
        }
        if (binned != null) results.refresh()
        val kept = if (binned != null) null else outcome.safetyCopy
        // Kept before the note is written: on a full phone the edits may have no copy in Made with tools to point to.
        val edits = results.keep(result.outputFile)
        val note = when (outcome) {
            is OriginalPdfReplace.Outcome.Replaced ->
                if (binned != null) context.getString(R.string.save_replaced_with_backup)
                else context.getString(R.string.msg_edit_saved_original, kept?.name.orEmpty())
            is OriginalPdfReplace.Outcome.RestoreFailed ->
                context.getString(R.string.msg_edit_original_damaged, kept?.name.orEmpty())
            else -> context.getString(if (edits.isOnlyInCache(context)) R.string.keep14_original_unchanged else R.string.msg_edit_original_unchanged)
        }
        result.copy(outputFile = edits, message = listOf(result.message, note).filter { it.isNotBlank() }.joinToString(" "))
    }

    fun invertColors(uri: Uri, pages: Set<Int>? = null): Unit = launchTool(R.string.tools_invert_progress, R.string.tools_invert_err_failed, Repeat("invert_pdf") { invertColors(it, pages) }.takeIf { pages == null }, limitsOf = uri) {
        PdfCleanupTools.invertColors(context, uri, named(uri, "inverted"), ::report, pages)
    }

    fun flatten(uri: Uri, pages: Set<Int>? = null): Unit = launchTool(R.string.tools_flatten_progress, R.string.tools_flatten_err_failed, Repeat("flatten") { flatten(it, pages) }.takeIf { pages == null }, limitsOf = uri) {
        PdfCleanupTools.flatten(context, uri, named(uri, "flattened"), ::report, pages)
    }

    fun extractImages(uri: Uri) = launchTool(R.string.tools_ximg_progress, R.string.tools_ximg_err_failed) {
        val base = PdfToolsEngine.sourceBaseName(context, uri)
        inScratchDir("$base images") { dir ->
            var skipped = 0
            val files = PdfCleanupTools.extractImages(context, uri, dir, ::report) { skipped = it }
            bundled(files, "$base images", R.plurals.tools_ximg_done)()?.let { result ->
                withoutPassword(uri, if (skipped == 0) result
                else result.copy(message = result.message + " " + context.resources.getQuantityString(R.plurals.ximg_skipped, skipped, skipped)))
            }
        }
    }

    /**
     * Saves only the pictures the person ticked in the picker. They were already extracted to [previewDir] for the
     * picker, so nothing is read from the PDF again: the chosen ones are copied into a fresh folder (the result
     * bundle deletes its inputs), then the whole preview folder goes.
     */
    fun saveChosenImages(uri: Uri, previewDir: File, chosen: List<File>) = launchTool(R.string.tools_ximg_progress, R.string.tools_ximg_err_failed) {
        val base = PdfToolsEngine.sourceBaseName(context, uri)
        try {
            inScratchDir("$base images") { dir ->
                val copies = chosen.filter { it.isFile }.map { it.copyTo(File(dir, it.name), overwrite = true) }
                bundled(copies, "$base images", R.plurals.tools_ximg_done)()?.let { withoutPassword(uri, it) }
            }
        } finally {
            previewDir.deleteRecursively()
        }
    }

    private val _fileInfo = MutableStateFlow<FileInfoSession?>(null)
    /** The file open in File info and metadata (F243). */
    val fileInfo: StateFlow<FileInfoSession?> = _fileInfo.asStateFlow()
    fun closeFileInfo() {
        _fileInfo.value = null
        releaseWorkingCopy()
    }

    fun openFileInfo(uri: Uri) = launchTool(R.string.meta_progress_reading, R.string.meta_err_read) {
        val meta = FileMetadataEngine.read(context, uri)
        var signatures: List<PdfSignatureCheck.Result>? = null
        var locked = false
        var unchecked = false
        if (meta.format.family == FileFamily.PDF) {
            // F537: checked on a byte-for-byte copy of the file as it is (never on an unlocked or re-saved copy, which would
            // no longer match its signatures); a check that fails leaves the section out rather than saying anything.
            val copy = runCatching { PdfToolsEngine.copyUriToTemp(context, uri, "signature_check.pdf") }.getOrNull()
            try {
                if (copy != null) signatures = PdfSignatureCheck.check(copy) else unchecked = true
            } catch (_: InvalidPasswordException) {
                locked = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A check that could not run must not look like an unsigned file: the section says so.
                signatures = null
                unchecked = true
            } finally {
                copy?.delete()
            }
        }
        _fileInfo.value = FileInfoSession(uri, meta, signatures, locked, signaturesUnchecked = unchecked)
        endedWithQuestion = true
        null
    }

    /**
     * R258: checks the signatures of the open protected PDF with the password the person typed. Like [openFileInfo] it reads a
     * byte-for-byte copy of the file, so the check is of the file as it is; the password is used once and not kept.
     */
    fun checkSignaturesWithPassword(password: String) = launchTool(R.string.meta_progress_reading, R.string.meta_err_read) {
        val session = _fileInfo.value ?: return@launchTool null
        val copy = runCatching { PdfToolsEngine.copyUriToTemp(context, session.uri, "signature_check.pdf") }.getOrNull()
        try {
            if (copy != null) {
                val results = PdfSignatureCheck.check(copy, password)
                _fileInfo.value = session.copy(signatures = results, signaturesLocked = false, signaturesWrongPassword = false, signaturesUnchecked = false)
            } else {
                _fileInfo.value = session.copy(signaturesLocked = false, signatures = null, signaturesUnchecked = true)
            }
        } catch (_: InvalidPasswordException) {
            _fileInfo.value = session.copy(signaturesWrongPassword = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _fileInfo.value = session.copy(signaturesLocked = false, signatures = null, signaturesUnchecked = true)
        } finally {
            copy?.delete()
        }
        endedWithQuestion = true
        null
    }

    /** Saves a copy of the open file with [edit] applied; the original is never changed. */
    fun saveFileInfo(session: FileInfoSession, edit: MetadataEdit) {
        _fileInfo.value = null
        // Failed or cancelled: the page comes back with what was typed (the screen keeps it).
        launchTool(
            R.string.meta_progress_saving, R.string.meta_err_save,
            onNotKept = { if (_fileInfo.value == null) _fileInfo.value = session }, limitsOf = session.uri
        ) {
            val meta = session.meta
            // The copy keeps the file's own extension, so it opens in the same apps.
            // The name comes from another app's provider, so only letters and digits are kept: no "/" can reach the path.
            val ext = meta.fileName.substringAfterLast('.', "").filter { it.isLetterOrDigit() }.takeIf { it.isNotBlank() && it.length <= 8 }
                ?: meta.format.extension.filter { it.isLetterOrDigit() }.ifBlank { "bin" }
            val suffix = when {
                edit.removeAll -> "no metadata"
                edit.removeLocation -> "no location"
                edit.removePersonal -> "no personal details"
                else -> "edited"
            }
            FileMetadataEngine.write(context, session.uri, meta, edit, named(session.uri, suffix, ext))
        }
    }

    /** Writes the open file's details as JSON or CSV. */
    fun exportFileInfo(session: FileInfoSession, json: Boolean) {
        _fileInfo.value = null
        launchTool(R.string.meta_progress_exporting, R.string.meta_err_export) {
            FileMetadataEngine.export(session.meta, json, named(session.uri, "details", if (json) "json" else "csv"))
        }
    }

    // Last in the class: the form's restore reads state declared above (m1).
    init { restoreForm() }
}

/**
 * Runs [commit] on [value] so that a Cancel cannot stop it once it has started (R236: Edit PDF's Save to the original
 * may already have overwritten the file). A Cancel before it starts still cancels: [commit] then never runs.
 * [onCommitted] receives the finished result before this returns, so a caller whose coroutine was cancelled meanwhile
 * (and so gets a CancellationException from its own withContext) can still report what was done.
 */
internal suspend fun <T> commitUncancellable(value: T, onCommitted: (T) -> Unit, commit: suspend (T) -> T): T {
    currentCoroutineContext().ensureActive()
    return withContext(NonCancellable + FileLimits.toTheEnd()) { commit(value).also(onCommitted) }
}

private const val KEY_FORM_URI = "tools_form_uri"
private const val KEY_FORM_ANSWERS = "tools_form_answers"
