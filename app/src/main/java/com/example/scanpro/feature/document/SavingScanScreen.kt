package com.example.scanpro.feature.document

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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.work.ImportScanWorker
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

/** Where a scan handed to [ImportScanWorker] has got to, as the "Saving your scan" screen shows it. */
internal enum class SavingScanState {
    /** The work is queued, running or waiting to try again. */
    SAVING,
    /** The PDF exists; the shell is about to open the document (see `openSavedScan`). */
    SAVED,
    /** The work ended without a document: the pages are under "Unsaved scans", with Retry. */
    FAILED
}

/** How long the screen waits for the work to appear in WorkManager before it takes the save as lost. */
internal const val SAVING_NO_WORK_GRACE_MS = 10_000L

/**
 * The state of a save from what WorkManager reports for it ([work]: the state of every run tagged with the scan's session)
 * and from the id of the document the worker announced ([savedId], see `OperationRunner.openWhenIdleRequest`). The worker
 * stays the owner of the save: this only watches it.
 *
 * - No run listed yet: the hand-over is still writing its files, so SAVING; if nothing turns up within [noWorkGraceMs]
 *   the save is taken as lost (FAILED) rather than left spinning.
 * - A run still queued, running or blocked (a retry wait counts): SAVING.
 * - Every run finished: SAVED if a document was announced, otherwise FAILED (the worker keeps the pages under
 *   "Unsaved scans" and offers Retry; a Retry starts a run again, which turns this back to SAVING).
 * - Once SAVED it stays SAVED, even after the shell has taken the announcement.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun savingScanState(
    work: Flow<List<WorkInfo.State>>,
    savedId: Flow<String?>,
    noWorkGraceMs: Long = SAVING_NO_WORK_GRACE_MS
): Flow<SavingScanState> {
    val saved = savedId.map { it != null }.scan(false) { seen, now -> seen || now }
    return combine(work, saved) { runs, wasSaved -> runs to wasSaved }
        .transformLatest { (runs, wasSaved) ->
            when {
                wasSaved -> emit(SavingScanState.SAVED)
                runs.isEmpty() -> {
                    emit(SavingScanState.SAVING)
                    delay(noWorkGraceMs)
                    emit(SavingScanState.FAILED)
                }
                runs.any { !it.isFinished } -> emit(SavingScanState.SAVING)
                else -> emit(SavingScanState.FAILED)
            }
        }
        .distinctUntilChanged()
}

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
    savedState: SavedStateHandle
) : ViewModel() {
    val pages: Int = savedState.get<Int>(ScanProDestinations.SAVING_PAGES_ARG) ?: 0
    private val session: String = savedState.get<String>(ScanProDestinations.SAVING_SESSION_ARG).orEmpty()

    /** "Saving scan: page 3 of 12…", as the worker reports it, or null before the first page. */
    val progressLabel: StateFlow<String?> = operations.busyLabel

    val state: StateFlow<SavingScanState> = savingScanState(
        work = WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(if (session.isBlank()) ImportScanWorker.TAG else ImportScanWorker.SESSION_TAG_PREFIX + session)
            .map { runs -> runs.map { it.state } },
        savedId = operations.openWhenIdleRequest
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavingScanState.SAVING)
}

/** The route's screen: reads the worker's progress and hands the buttons to the shell. */
@Composable
internal fun SavingScanRoute(
    onBack: () -> Unit,
    onOpenUnsavedScans: () -> Unit,
    viewModel: SavingScanViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val label by viewModel.progressLabel.collectAsStateWithLifecycle()
    SavingScanScreen(
        pages = viewModel.pages,
        state = state,
        progressLabel = label,
        onBack = onBack,
        onOpenUnsavedScans = onOpenUnsavedScans
    )
}

/**
 * "Saving your scan" (U29, P2): where Save in the review lands while [ImportScanWorker] makes the PDF, so the app does not
 * jump to Home and back. It names the page count and the worker's progress line. Back leaves it without stopping the save
 * (the work does not belong to the screen); the shell opens the document by itself when the PDF is ready.
 * Every part has a bounded size, so it fits a 360 dp phone at 200 % font (the body scrolls).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavingScanScreen(
    pages: Int,
    state: SavingScanState,
    progressLabel: String?,
    onBack: () -> Unit,
    onOpenUnsavedScans: () -> Unit
) {
    Scaffold(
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
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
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
                    Button(onClick = onOpenUnsavedScans, modifier = Modifier.fillMaxWidth()) {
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
                            else -> progressLabel ?: stringResource(R.string.ux3_saving_making_pdf)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    LinearProgressIndicator(Modifier.fillMaxWidth().requiredHeight(4.dp))
                    Text(
                        stringResource(R.string.ux3_saving_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
