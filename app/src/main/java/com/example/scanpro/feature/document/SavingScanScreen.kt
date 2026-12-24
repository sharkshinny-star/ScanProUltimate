package com.example.scanpro.feature.document

import androidx.compose.foundation.layout.consumeWindowInsets
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.SavedScanAnnouncement
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.work.ImportScanWorker
import com.example.scanpro.work.KeptScanStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import com.example.scanpro.core.designsystem.MainButton

/** Where a scan handed to [ImportScanWorker] has got to, as the "Saving your scan" screen shows it. */
internal enum class SavingScanState {
    /** The work is queued, running or waiting to try again. */
    SAVING,
    /**
     * The hand-over or the run's record is slow, or the run ended without saying whether the scan was saved: a neutral
     * "Still saving…" while the screen keeps watching. Never a failure (R3-m3).
     */
    STILL_SAVING,
    /** The PDF exists; the screen opens the document (see [SavingScanViewModel.savedDocumentId]). */
    SAVED,
    /** The work ended without a document: the pages are under "Unsaved scans", with Retry. */
    FAILED
}

/** One run of [ImportScanWorker] as WorkManager reports it: its state and, for a run that saved the scan, the document's id. */
internal data class SavingRun(val state: WorkInfo.State, val documentId: String? = null)

/** How long the screen waits for the work to appear in WorkManager before it says "Still saving…". */
internal const val SAVING_NO_WORK_GRACE_MS = 10_000L

/**
 * The state of a save from what WorkManager reports for it ([work]: every run tagged with the scan's session), from the id
 * of the document the worker announced in this process ([savedId], see `OperationRunner.openWhenIdleRequest`) and from
 * whether the scan's session is listed under Unsaved scans ([unsaved]). The worker stays the owner of the save: this only
 * watches it.
 *
 * - A run that SUCCEEDED with a document id (or the announcement): SAVED, whatever else is listed. The id lives in the
 *   run's output, so this also holds after the app was restarted, or when the run took the "already saved" path.
 * - No run listed yet: the hand-over is still writing its files, so SAVING; if nothing turns up within [noWorkGraceMs]
 *   it is "Still saving…" (STILL_SAVING), or FAILED if the session is already listed under Unsaved scans.
 * - A run still queued, running or blocked (a retry wait counts): SAVING.
 * - Every run finished with no document: FAILED for an explicit FAILED or CANCELLED run, or when the session is listed under
 *   Unsaved scans (the worker keeps the pages there and offers Retry; a Retry starts a run again, which turns this back
 *   to SAVING); otherwise STILL_SAVING, not a failure.
 * - Once SAVED it stays SAVED, even after the shell has taken the announcement.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun savingScanState(
    work: Flow<List<SavingRun>>,
    savedId: Flow<String?>,
    unsaved: Flow<Boolean> = flowOf(false),
    noWorkGraceMs: Long = SAVING_NO_WORK_GRACE_MS
): Flow<SavingScanState> {
    val saved = savedId.map { it != null }.scan(false) { seen, now -> seen || now }
    return combine(work, saved, unsaved) { runs, wasSaved, listed -> Triple(runs, wasSaved, listed) }
        .transformLatest { (runs, wasSaved, listed) ->
            when {
                wasSaved || runs.any { it.state == WorkInfo.State.SUCCEEDED && it.documentId != null } -> emit(SavingScanState.SAVED)
                runs.isEmpty() -> {
                    emit(SavingScanState.SAVING)
                    delay(noWorkGraceMs)
                    emit(if (listed) SavingScanState.FAILED else SavingScanState.STILL_SAVING)
                }
                runs.any { !it.state.isFinished } -> emit(SavingScanState.SAVING)
                runs.any { it.state == WorkInfo.State.FAILED || it.state == WorkInfo.State.CANCELLED } || listed ->
                    emit(SavingScanState.FAILED)
                else -> emit(SavingScanState.STILL_SAVING)
            }
        }
        .distinctUntilChanged()
}

/** The announced document's id when it is the scan of [session]; null for another scan, saved earlier, that finished meanwhile. */
internal fun announcedIdFor(session: String, announced: Flow<SavedScanAnnouncement?>): Flow<String?> =
    announced.map { it?.takeIf { saved -> saved.isFor(session) }?.id }

/** The id of the document a finished run saved, or null (the first one, if more than one run saved). */
internal fun savedDocumentIdOf(runs: List<SavingRun>): String? =
    runs.firstOrNull { it.state == WorkInfo.State.SUCCEEDED && it.documentId != null }?.documentId

/**
 * The name of the scanner session folder the worker tags its run with: the first photo's folder, or "scan" for photos
 * that are not in a session. Mirrors [ImportScanWorker.enqueue], which tags the work the same way.
 */
internal fun scanSessionKey(photos: List<Uri>): String =
    photos.firstOrNull()?.path?.let { File(it).parentFile?.name } ?: "scan"

@HiltViewModel
internal class SavingScanViewModel @Inject constructor(
    @ApplicationContext context: Context,
    operations: OperationRunner,
    keptScans: KeptScanStore,
    savedState: SavedStateHandle
) : ViewModel() {
    val pages: Int = savedState.get<Int>(ScanProDestinations.SAVING_PAGES_ARG) ?: 0
    private val session: String = savedState.get<String>(ScanProDestinations.SAVING_SESSION_ARG).orEmpty()

    /** "Saving scan: page 3 of 12…", as the worker reports it, or null before the first page. */
    val progressLabel: StateFlow<String?> = operations.busyLabel

    private val runs: Flow<List<SavingRun>> = WorkManager.getInstance(context)
        .getWorkInfosByTagFlow(if (session.isBlank()) ImportScanWorker.TAG else ImportScanWorker.SESSION_TAG_PREFIX + session)
        .map { infos -> infos.map { SavingRun(it.state, it.outputData.getString(ImportScanWorker.KEY_DOCUMENT_ID)) } }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /** Whether this scan's session is listed under Unsaved scans (its import failed and the pages are kept there). */
    private val unsaved: Flow<Boolean> =
        if (session.isBlank()) flowOf(false) else keptScans.scans.map { list -> list.any { it.id == session } }.distinctUntilChanged()

    val state: StateFlow<SavingScanState> = savingScanState(
        work = runs,
        savedId = announcedIdFor(session, operations.openWhenIdleRequest),
        unsaved = unsaved
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavingScanState.SAVING)

    /**
     * The id of the document a finished run saved, read from the run's output: the way to the document when the announcement
     * was missed (the app was restarted while the work finished). Null until then.
     */
    val savedDocumentId: StateFlow<String?> = runs.map(::savedDocumentIdOf)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** The route's screen: reads the worker's progress and hands the buttons to the shell. */
@Composable
internal fun SavingScanRoute(
    onBack: () -> Unit,
    onOpenUnsavedScans: () -> Unit,
    onOpenSaved: (String) -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    viewModel: SavingScanViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val savedId by viewModel.savedDocumentId.collectAsStateWithLifecycle()
    // The run says which document it saved: open it (also after a restart, when no announcement is left to open it).
    // The shell opens it too when the announcement arrives; the document route is single-top, so that is one screen.
    savedId?.let { id -> LaunchedEffect(id) { onOpenSaved(id) } }
    val label by viewModel.progressLabel.collectAsStateWithLifecycle()
    SavingScanScreen(
        pages = viewModel.pages,
        state = state,
        progressLabel = label,
        onBack = onBack,
        onOpenUnsavedScans = onOpenUnsavedScans,
        snackbarHostState = snackbarHostState
    )
}

/**
 * "Saving your scan" (U29, P2): where Save in the review lands while [ImportScanWorker] makes the PDF, so the app does not
 * jump to Home and back. It names the page count and the worker's progress line. Back leaves it without stopping the save
 * (the work does not belong to the screen); the screen opens the document by itself when the PDF is ready (the shell does too, when it is told).
 * Every part has a bounded size, so it fits a 360 dp phone at 200 % font (the body scrolls).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavingScanScreen(
    pages: Int,
    state: SavingScanState,
    progressLabel: String?,
    onBack: () -> Unit,
    onOpenUnsavedScans: () -> Unit,
    /** The shell's messages, such as an earlier scan that finished while this one waits. */
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state == SavingScanState.FAILED) {
                    Icon(
                        Icons.Filled.ErrorOutline, contentDescription = null,
                        tint = MaterialTheme.colorScheme.error, modifier = Modifier.requiredSize(56.dp)
                    )
                    Text(
                        stringResource(R.string.ux3_saving_failed_title),
                        style = MaterialTheme.typography.titleLarge.cappedFontScale(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }
                    )
                    Text(
                        stringResource(R.string.ux3_saving_failed_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    MainButton(onClick = onOpenUnsavedScans, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.kept_title))
                    }
                    TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
                } else {
                    FileLoadingAnimation(size = 88.dp)
                    Text(
                        stringResource(R.string.ux3_saving_title),
                        style = MaterialTheme.typography.titleLarge.cappedFontScale(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }
                    )
                    if (pages > 0) {
                        Text(
                            pluralStringResource(R.plurals.ux3_saving_pages, pages, pages),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                    Text(
                        when {
                            state == SavingScanState.SAVED -> stringResource(R.string.ux3_saving_opening)
                            state == SavingScanState.STILL_SAVING -> progressLabel ?: stringResource(R.string.r3_saving_still)
                            else -> progressLabel ?: stringResource(R.string.ux3_saving_making_pdf)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    LinearProgressIndicator(Modifier.fillMaxWidth().requiredHeight(4.dp))
                    Text(
                        stringResource(R.string.r3_saving_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
