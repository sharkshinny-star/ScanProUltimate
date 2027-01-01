package com.example.scanpro.ui

import com.example.scanpro.data.PhoneCopySetting
import com.example.scanpro.core.designsystem.MotionTokens

import com.example.scanpro.navigation.LocalTabTaps
import com.example.scanpro.navigation.openTab
import kotlinx.coroutines.delay
import com.example.scanpro.core.ui.launchOrExplain
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import com.example.scanpro.core.util.findActivity
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.scanpro.OPEN_REQUEST_GRACE_MS
import com.example.scanpro.OpenRequestAction
import com.example.scanpro.openRequestAction
import com.example.scanpro.AppViewModel
import com.example.scanpro.core.operations.SavedScanAnnouncement
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.R
import com.example.scanpro.model.ScannerEngine
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.feature.lock.LockScreen
import com.example.scanpro.data.DefaultViewerPrompt
import com.example.scanpro.data.DefaultViewerPromptState
import com.example.scanpro.data.FilesAccessPrompts
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.feature.phonepdfs.DefaultViewerSheet
import com.example.scanpro.feature.phonepdfs.ImportTipSheet
import com.example.scanpro.feature.phonepdfs.isDefaultPdfViewer
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.navigation.ScanProNavHost
import com.example.scanpro.navigation.ScanProNavigationRail
import com.example.scanpro.navigation.navigateToTopLevel
import com.example.scanpro.navigation.openDocument
import com.example.scanpro.navigation.openSavedScan
import com.example.scanpro.navigation.showSavingScan
import com.example.scanpro.navigation.showsDocument
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import com.example.scanpro.core.text.AppLocale
import com.example.scanpro.data.FeedbackPrompts
import com.example.scanpro.data.FeedbackSchedule
import com.example.scanpro.feature.feedback.requestPlayReview
import com.example.scanpro.feature.phonepdfs.PhonePdfSource
import com.example.scanpro.feature.phonepdfs.rememberPhoneFilesAccessRequest
import com.example.scanpro.feature.settings.HomeScreenPins
import com.example.scanpro.feature.settings.SettingsDeepLink
import com.example.scanpro.feature.settings.SettingsPage
import com.example.scanpro.navigation.isWideWindow
import com.example.scanpro.core.util.googlePlayServicesAvailable
import com.example.scanpro.scanner.startScan
import com.example.scanpro.scanner.ScanDestination
import com.example.scanpro.scanner.scanRequestDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** App shell: app lock gate, app-wide snackbar and share effects, and the navigation graph. */
@Composable
fun ScanProApp(
    viewModel: AppViewModel,
    sessionUnlocked: Boolean,
    /** Opens the Google AI Scanner; its pages are saved into the folder given (null: none). */
    onFallbackScanner: (folder: String?) -> Unit,
    onImportImages: () -> Unit,
    onUnlock: () -> Unit,
    onAppLockChange: (Boolean) -> Unit,
    /** False while the launch animation plays: nothing that opens its own window may cover it. */
    launchSettled: Boolean = true
) {
    val context = LocalContext.current
    val libraryRevision by viewModel.libraryRevision.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val exportArtifact by viewModel.exportArtifact.collectAsStateWithLifecycle()
    val openDocumentRequest by viewModel.openDocumentRequest.collectAsStateWithLifecycle()
    val externalPdfViewRequest by viewModel.externalPdfViewRequest.collectAsStateWithLifecycle()
    val openWhenIdleRequest by viewModel.openWhenIdleRequest.collectAsStateWithLifecycle()
    val appLock by viewModel.appLockEnabled.collectAsStateWithLifecycle()
    val scanRequested by viewModel.scanRequested.collectAsStateWithLifecycle()
    val destinationRequest by viewModel.destinationRequest.collectAsStateWithLifecycle()
    val pdfPasswordRequest by viewModel.pdfPasswordRequest.collectAsStateWithLifecycle()
    val welcomeSeen by viewModel.welcomeSeen.collectAsStateWithLifecycle()
    val feedbackPrompt by viewModel.feedbackPrompt.collectAsStateWithLifecycle()
    val scanSavedPending by viewModel.scanSavedPending.collectAsStateWithLifecycle()
    // Stays open once shown, even if the screen underneath changes, until the user closes it.
    // Play's review flow is running (not saved: a restored "true" would hold back every other sheet).
    var feedbackOpen by remember { mutableStateOf(false) }
    val whatsNewDue by viewModel.whatsNewDue.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val shellResources = LocalResources.current
    /**
     * A plain Scan that starts outside the screens' own Scan buttons (shortcut, widget, tile, the welcome's "Scan first",
     * camera first after the Home tour): the same engine decision as the Scan button, so the chosen engine is honoured.
     */
    fun scanFromShell(engine: ScannerEngine) = startScan(
        engine = engine,
        playServicesAvailable = googlePlayServicesAvailable(context),
        notice = com.example.scanpro.scanner.sharedNoPlayNotice,
        explainNativeUsed = { viewModel.showMessage(shellResources.getString(R.string.scan_native_used_no_play)) },
        openCamera = { navController.navigate(ScanProDestinations.CAMERA) { launchSingleTop = true } },
        openMlKit = { onFallbackScanner(null) }
    )
    // Several PDFs may be picked at once (long-press in the picker); each becomes its own document, as when shared.
    val pdfImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.importPdfs(uris)
    }
    // The first PDF import explains the system picker once (tap, long-press for several, Select), then goes on to it.
    var importTipOpen by rememberSaveable { mutableStateOf(false) }
    val startPdfImport: () -> Unit = {
        if (FilesAccessPrompts.importTipShown(context)) pdfImportLauncher.launchOrExplain(context, arrayOf("application/pdf"))
        else importTipOpen = true
    }

    // Locked: messages (which can name documents) and a finished export's share sheet wait for the unlock. Shown over
    // the lock screen, the share sheet let anyone holding the phone send the document without unlocking (F293).
    val contentHidden = appLock != false && !sessionUnlocked
    LaunchedEffect(message, contentHidden) {
        if (contentHidden) return@LaunchedEffect
        message?.let { current ->
            val result = try {
                val shown: suspend (SnackbarDuration) -> SnackbarResult = {
                    snackbarHostState.showSnackbar(message = current.text, actionLabel = current.actionLabel, duration = it)
                }
                val window = current.durationMs
                // An Undo window of its own length: the message stays up exactly that long, then counts as dismissed.
                if (window != null) withTimeoutOrNull(window) { shown(SnackbarDuration.Indefinite) } ?: SnackbarResult.Dismissed
                else shown(snackbarDurationFor(current))
            } catch (cancelled: CancellationException) {
                // A newer message replaced this one: its undo window is over, so run its dismiss step (e.g. purge a
                // removed page's files). If it is still current (rotation), it is shown again, so leave it alone.
                if (viewModel.message.value !== current) current.onDismiss?.invoke()
                throw cancelled
            }
            // Clear before running the action, so a message the action posts (e.g. "Document restored")
            // isn't wiped by this clear.
            viewModel.clearMessage(current)
            if (result == SnackbarResult.ActionPerformed) current.onAction?.invoke() else current.onDismiss?.invoke()
        }
    }
    LaunchedEffect(exportArtifact, contentHidden) {
        if (contentHidden) return@LaunchedEffect
        exportArtifact?.let {
            shareFile(context, it.path, it.mimeType, it.title, it.extraPaths)
            viewModel.clearExportArtifact()
        }
    }
    // Holds the app's saved screen state while the lock screen below replaces it: locking after the timeout used to
    // drop every screen's unsaved work (an open dialog, pen strokes, a crop outline, text being typed), because the
    // whole app left composition. The back stack itself was already kept (the nav controller is above the gate).
    val unlockedState = rememberSaveableStateHolder()
    when {
        // Draw nothing until the lock setting is known, so a locked library never flashes on screen.
        appLock == null -> {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            return
        }
        appLock == true && !sessionUnlocked -> {
            val unlockProblem by viewModel.unlockProblem.collectAsStateWithLifecycle()
            LaunchedEffect(unlockProblem) {
                snackbarHostState.showSnackbar(unlockProblem ?: return@LaunchedEffect, duration = SnackbarDuration.Long)
                viewModel.clearUnlockProblem()
            }
            LockScreen(onUnlock, snackbarHostState)
            return
        }
    }

    // Started just to show another app's PDF: the viewer alone, before the first-run language picker too (it is for the
    // app; the viewer needs no choices). Home and the rest are built only if the person adds the PDF to the library.
    val standalonePdf by viewModel.standalonePdf.collectAsStateWithLifecycle()
    standalonePdf?.let { request ->
        // Its page, zoom and search come back after the lock screen, as those of the full app do.
        unlockedState.SaveableStateProvider("standalone-pdf") {
            ExternalPdfOnly(
                request = request,
                onClose = { context.findActivity()?.finish() },
                onAddToLibrary = { password ->
                    viewModel.leaveStandalonePdf()
                    // The import opens the new document when it is done, over Home.
                    viewModel.importPdf(request.uri, password)
                }
            )
        }
        return
    }

    unlockedState.SaveableStateProvider("unlocked-app") {
        // First launch: the language comes before the welcome, so the welcome is already in the chosen language.
        // Also before the navigation effects below: they need the NavHost, which isn't composed while the picker is
        // up (a "Scan" shortcut or notification opened before a language was chosen crashed the app).
        // First-run steps ([FirstRunStep]): the language on a screen of its own (owner's request, 2026-12-27: someone who does
        // not read English met the intro in English, with the language a small button on its picture), the intro pages in
        // that language, "Allow access" (the camera), the app. The intro's last page, "Scan your first page" (H22), opens the
        // camera at once. The welcome, What's new and the Home tour do not come first: the tour waits for the first saved
        // scan, the notification ask too, the files ask for Files > Phone.
        var introStep by rememberSaveable { mutableIntStateOf(if (AppLocale.needsPicker(context)) FirstRunStep.LANGUAGE else FirstRunStep.APP) }
        var scanAfterIntro by rememberSaveable { mutableStateOf(false) }
        var firstRunDone by rememberSaveable { mutableStateOf(false) }
        // Back on "Allow access", or the app swiped away there, leaves the language chosen but the welcome flag unset. A
        // cold start then returns to "Allow access" rather than the old welcome (lifecycle-1). The flag loads
        // asynchronously, so this waits for its first value.
        val cameraHintSeen = remember { !FirstRunHints.isUnseen(context, FirstRunHints.CAMERA_FIRST) }
        LaunchedEffect(welcomeSeen) {
            if (introStep == FirstRunStep.APP && !firstRunDone &&
                FirstRunStep.start(AppLocale.needsPicker(context), welcomeSeen, cameraHintSeen) == FirstRunStep.PERMISSIONS
            ) introStep = FirstRunStep.PERMISSIONS
        }
        Crossfade(
            targetState = introStep,
            animationSpec = tween(durationMillis = MotionTokens.MEDIUM_MS),
            label = "languagePickerCrossfade"
        ) { step ->
            if (step == 0) {
                // Back returns to the language, to choose another one.
                BackHandler { introStep = FirstRunStep.LANGUAGE }
                fun leaveIntro(scan: Boolean) {
                    scanAfterIntro = scan
                    introStep = FirstRunStep.next(FirstRunStep.INTRO)
                }
                IntroPagerScreen(onDone = { leaveIntro(false) }, onScanFirst = { leaveIntro(true) })
            } else if (step == 2) {
                // Back returns to the intro instead of closing the app partway through the first run (lifecycle-1).
                BackHandler { introStep = FirstRunStep.INTRO }
                PermissionsIntroScreen(onDone = {
                    FirstRunHints.markSeen(context, FirstRunHints.CAMERA_FIRST)
                    viewModel.markWelcomeSeen()
                    firstRunDone = true
                    introStep = FirstRunStep.next(FirstRunStep.PERMISSIONS)
                })
            } else if (step == 1) {
                LanguagePickerScreen(
                    initial = AppLocale.current(context)
                        ?: AppLocale.suggested()
                ) { tag ->
                    introStep = FirstRunStep.next(FirstRunStep.LANGUAGE)
                    context.findActivity()?.let { AppLocale.apply(it, tag) }
                }
            } else {
                LaunchedEffect(scanAfterIntro) {
                    if (scanAfterIntro) {
                        scanAfterIntro = false
                        scanFromShell(viewModel.scannerEngine.value)
                    }
                }
                // Launcher "Scan" shortcut, widget and Quick Settings tile, once the library is unlocked: a plain Scan follows the
                // chosen engine like the Scan button; a named mode (the widget's ID card) is a ScanAnyTime Scanner mode.
                LaunchedEffect(scanRequested) {
                    if (scanRequested) {
                        // Read first: clearing the request ends this effect at its next wait, and nothing opened (F885).
                        val engine = viewModel.currentScannerEngine()
                        val mode = viewModel.scanRequestMode.value
                        viewModel.clearScanRequest()
                        when (scanRequestDestination(mode, engine, googlePlayServicesAvailable(context))) {
                            ScanDestination.ML_KIT -> onFallbackScanner(null)
                            ScanDestination.NATIVE_CAMERA -> {
                                if (mode.isBlank()) scanFromShell(engine)
                                else navController.navigate(ScanProDestinations.camera(mode)) { launchSingleTop = true }
                            }
                        }
                    }
                }

                // A reminder notification's screen (recycle bin, settings), also only once the library is unlocked.
                LaunchedEffect(destinationRequest) {
                    val route = destinationRequest ?: return@LaunchedEffect
                    // A tab (the widget's Tools and Files) is switched to like a tap on the bottom bar, not stacked on top.
                    if (route == ScanProDestinations.TOOLS || route == ScanProDestinations.FILES || route == ScanProDestinations.HOME) {
                        // Already there, the request itself (a segment of Files) says what to show.
                        if (navController.currentDestination?.route != route) navController.openTab(route)
                    } else if (route == ScanProDestinations.SETTINGS_BACKUP) {
                        // Settings, on its Backup page: the page is asked for first, so the screen finds the request when it appears.
                        SettingsDeepLink.open(SettingsPage.BACKUP)
                        navController.navigateToTopLevel(ScanProDestinations.SETTINGS)
                    } else {
                        navController.navigate(route) { launchSingleTop = true }
                    }
                    viewModel.clearDestinationRequest()
                }

                // A finished camera scan opens its new document once the library has picked it up. This sits
                // below the lock gate: navigating before the NavHost has set its graph would crash.
                val documentGoneText = stringResource(R.string.msg_document_gone)
                LaunchedEffect(openDocumentRequest, libraryRevision) {
                    val id = openDocumentRequest ?: return@LaunchedEffect
                    var action = openRequestAction(viewModel.documentExists(id), 0)
                    if (action == OpenRequestAction.WAIT) {
                        // The library may still be catching up; a deleted document never turns up (G3).
                        delay(OPEN_REQUEST_GRACE_MS)
                        action = openRequestAction(viewModel.documentExists(id), OPEN_REQUEST_GRACE_MS)
                    }
                    when (action) {
                        OpenRequestAction.OPEN -> {
                            navController.openDocument(id)
                            viewModel.clearOpenDocumentRequest()
                        }
                        OpenRequestAction.GIVE_UP -> {
                            viewModel.clearOpenDocumentRequest()
                            viewModel.showMessage(documentGoneText)
                        }
                        OpenRequestAction.WAIT -> Unit
                    }
                }

                // Photos another app sent open in the scan review first (F482), to crop, filter and name them before saving.
                val photosToReview by viewModel.photosToReview.collectAsStateWithLifecycle()
                LaunchedEffect(photosToReview) {
                    if (photosToReview.isNullOrEmpty()) return@LaunchedEffect
                    // Not launchSingleTop: an open camera would be reused without the photos.
                    navController.navigate(ScanProDestinations.cameraIncoming())
                }

                // The Google AI Scanner's pages, with "Check pages before saving" on Always or When needed: the camera's review.
                val googlePagesToReview by viewModel.googlePagesToReview.collectAsStateWithLifecycle()
                LaunchedEffect(googlePagesToReview) {
                    val review = googlePagesToReview ?: return@LaunchedEffect
                    // Not launchSingleTop: an open camera would be reused without the pages.
                    navController.navigate(ScanProDestinations.cameraGoogleReview(review.folder))
                }

                // A PDF another app asked to view opens in the viewer, not copied into the library (R95 (1)).
                LaunchedEffect(externalPdfViewRequest) {
                    val request = externalPdfViewRequest ?: return@LaunchedEffect
                    // Not launchSingleTop: it would reuse an open viewer with its old page, zoom and search.
                    navController.navigate(ScanProDestinations.pdfViewer(request.uri, request.title, external = true))
                    viewModel.clearExternalPdfViewRequest()
                }

                // A scan has just gone to be saved. The camera's Save opens "Saving your scan" itself; one that starts from a tab
                // (the Google AI Scanner, which has no camera screen) opens it here, so the wait is visible and the document
                // follows it without a stop at Home (U29).
                val scanSaveStarted by viewModel.scanSaveStarted.collectAsStateWithLifecycle()
                LaunchedEffect(scanSaveStarted) {
                    val started = scanSaveStarted ?: return@LaunchedEffect
                    viewModel.clearScanSaveStarted()
                    if (savingScreenFor(navController.currentBackStackEntry?.destination?.route)) {
                        navController.showSavingScan(started.pages, started.session)
                    }
                }

                // "Keep using the app" (U30): the "… ready · Open" message of a background tool asks for the Tools tab, where
                // its result (or the reason it failed) is waiting.
                val openToolsRequest by viewModel.openToolsRequest.collectAsStateWithLifecycle()
                LaunchedEffect(openToolsRequest) {
                    if (!openToolsRequest) return@LaunchedEffect
                    viewModel.clearOpenToolsRequest()
                    navController.navigateToTopLevel(ScanProDestinations.TOOLS)
                }

                // A scan that finished in the background opens by itself only if the user is on a top-level screen. Anywhere else
                // (editing a document, scanning again) it would pull them away from what they are doing, so it is announced with
                // an Open button instead.
                val motionEnabled = com.example.scanpro.core.designsystem.rememberMotionEnabled()
                LaunchedEffect(openWhenIdleRequest, libraryRevision) {
                    val saved = openWhenIdleRequest ?: return@LaunchedEffect
                    if (viewModel.documentExists(saved.id)) {
                        // On the saving screen of this very scan: its tick shows first. Waited before the request is taken,
                        // as taking it restarts this effect.
                        val onSaving = navController.currentBackStackEntry?.takeIf { it.destination.route == ScanProDestinations.SAVING_SCAN_ROUTE }
                        if (motionEnabled && onSaving != null && saved.isFor(onSaving.arguments?.getString(ScanProDestinations.SAVING_SESSION_ARG).orEmpty())) {
                            kotlinx.coroutines.delay(com.example.scanpro.feature.document.SAVED_MOMENT_MS)
                        }
                        viewModel.clearOpenWhenIdleRequest()
                        navController.followSavedScan(saved) { earlier -> viewModel.announceScanSaved(saved.id, earlier) }
                    }
                }

                ImportedPdfHost(viewModel, navController)

                // One pop-up for a file over a size limit, wherever it was picked, shared or opened.
                com.example.scanpro.feature.feedback.TooBigFileHost(
                    toolLimit = com.example.scanpro.imaging.PdfToolsEngine.MAX_TOOL_INPUT_BYTES,
                    onCompress = { big ->
                        com.example.scanpro.feature.tools.ToolUseRequest.pending.value = com.example.scanpro.feature.tools.ToolOpenRequest("compress", big)
                        navController.navigateToTopLevel(ScanProDestinations.TOOLS)
                    }
                )

                pdfPasswordRequest?.let { request ->
                    PdfImportPasswordDialog(
                        request = request,
                        wrongPassword = request.wrongPassword,
                        permissions = request.permissions,
                        onCancel = viewModel::cancelPdfPassword,
                        onImport = { password -> viewModel.importPdf(request.uri, password) }
                    )
                }

                // Wide windows keep navigation at the side of the content instead of along the bottom.
                val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
                androidx.compose.runtime.SideEffect { viewModel.shownRoute = currentRoute }
                val showRail = isWideWindow() && currentRoute in ScanProDestinations.topLevel
                // Never for someone still owed "Allow access": that step replaces the welcome (H14, lifecycle-1).
                val welcomeShowing = welcomeSeen == false && !firstRunDone && cameraHintSeen
                Box(Modifier.fillMaxSize()) {
                    // While the welcome covers the app, screen readers must not reach the controls underneath.
                    val scannerEngine by viewModel.scannerEngine.collectAsStateWithLifecycle()
                    // One "native camera is used" notice per run, whichever Scan button (rail or screens) triggers it.
                    val railNoPlayNotice = com.example.scanpro.scanner.sharedNoPlayNotice
                    val appResources = LocalResources.current
                    Row(
                        Modifier
                            .fillMaxSize()
                            .then(if (welcomeShowing) Modifier.clearAndSetSemantics { } else Modifier)
                    ) {
                        val tabTaps = LocalTabTaps.current
                        if (showRail) {
                            ScanProNavigationRail(
                                selectedRoute = currentRoute.orEmpty(),
                                onTab = { route -> navController.openTab(route, tabTaps) },
                                // The rail's scan button respects the chosen scanner engine.
                                onScan = {
                                    startScan(
                                        engine = scannerEngine,
                                        playServicesAvailable = googlePlayServicesAvailable(context),
                                        notice = railNoPlayNotice,
                                        explainNativeUsed = { viewModel.showMessage(appResources.getString(R.string.scan_native_used_no_play)) },
                                        openCamera = { navController.navigate(ScanProDestinations.CAMERA) { launchSingleTop = true } },
                                        openMlKit = { onFallbackScanner(null) }
                                    )
                                }
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxSize()) {
                            // A PDF tool kept running in the background shows as a task banner under every tab's top bar; the Tools
                            // tab draws the same banner from its own progress, so it is left out there.
                            val backgroundTool by viewModel.backgroundTool.collectAsStateWithLifecycle()
                            val toolBanner = backgroundTool?.takeIf { currentRoute != ScanProDestinations.TOOLS }
                                ?.let { com.example.scanpro.core.designsystem.BackgroundToolBanner(it.status, it.stop, it.progress) }
                            androidx.compose.runtime.CompositionLocalProvider(
                                com.example.scanpro.core.designsystem.LocalBackgroundToolBanner provides toolBanner
                            ) {
                            ScanProNavHost(
                                navController = navController,
                                snackbarHostState = snackbarHostState,
                                onImportImages = onImportImages,
                                onImportPdf = startPdfImport,
                                onImportPdfUri = { uri -> viewModel.importPdf(uri) },
                                onImportPdfUriWithPassword = { uri, password -> viewModel.importPdf(uri, password) },
                                onCameraScanComplete = viewModel::importCameraSession,
                                onCameraRetakeComplete = viewModel::replacePageFromCamera,
                                onFallbackScanner = onFallbackScanner,
                                onDiscardScanWithUndo = viewModel::discardScanWithUndo,
                                onGoogleScanForReview = viewModel::requestGoogleScanForReview,
                                googleReviewResult = viewModel.googleReviewResult.collectAsStateWithLifecycle().value,
                                onGoogleReviewResultTaken = viewModel::googleReviewResultTaken,
                                onAppLockChange = onAppLockChange,
                                defaultScanMode = viewModel.defaultScanMode.collectAsStateWithLifecycle().value,
                                saveFolders = viewModel.saveFolders.collectAsStateWithLifecycle().value,
                                onCameraAppendComplete = viewModel::appendPagesFromCamera,
                                defaultFilter = viewModel.defaultFilter.collectAsStateWithLifecycle().value,
                                reviewMode = viewModel.reviewMode.collectAsStateWithLifecycle().value,
                                scannerEngine = scannerEngine,
                                playServicesAvailable = { googlePlayServicesAvailable(context) },
                                onNativeCameraUsed = { viewModel.showMessage(appResources.getString(R.string.scan_native_used_no_play)) },
                                takeIncomingPhotos = viewModel::takePhotosToReview,
                                takeGooglePages = viewModel::takeGooglePagesToReview,
                                suggestScanName = viewModel::suggestScanName
                            )
                            }
                        }
                    }

                    // Notifications (Android 13+), asked once after the first "Scan saved" sheet closes, when it is clear
                    // what they are for (U1, camera first; the welcome no longer asks). Only for someone new (FirstRunHints
                    // is armed by the welcome), and no other ask follows in the same session.
                    var sawScanSaved by remember { mutableStateOf(false) }
                    var scanSavedClosedAt by remember { mutableLongStateOf(0L) }
                    LaunchedEffect(scanSavedPending) {
                        if (scanSavedPending != null) sawScanSaved = true
                        else if (sawScanSaved) scanSavedClosedAt = SystemClock.elapsedRealtime()
                    }
                    // The prompt budget (U3, F391): at most one non-essential ask per session (notifications, the rating,
                    // the "All files access" ask, What's new, the default-viewer sheet). Each sets it when it shows.
                    var askedThisSession by rememberSaveable { mutableStateOf(false) }
                    NotificationsAskHost(
                        sawScanSaved = sawScanSaved,
                        scanSavedOpen = scanSavedPending != null,
                        askedThisSession = askedThisSession,
                        onAsked = { askedThisSession = true }
                    )

                    // The rating ask (FeedbackSchedule: from the second saved scan or finished tool): Google Play's own review
                    // card, on a main tab other than Tools (a tool may be open there), at least a minute after a "Scan saved"
                    // sheet closed, never in a session that already asked something (how the scan turned out included), never
                    // over the welcome or lock screens.
                    val feedbackCalm = feedbackPrompt && !contentHidden && welcomeSeen == true && launchSettled &&
                        scanSavedPending == null && !whatsNewDue && !askedThisSession &&
                        !FeedbackPrompts.askedAboutScanThisVisit &&
                        currentRoute in ScanProDestinations.topLevel && currentRoute != ScanProDestinations.TOOLS
                    val reviewScope = rememberCoroutineScope()
                    LaunchedEffect(feedbackCalm) {
                        if (feedbackCalm) {
                            val sinceSaved = SystemClock.elapsedRealtime() - scanSavedClosedAt
                            delay(maxOf(400L, FeedbackSchedule.AFTER_SCAN_SAVED_MS - sinceSaved))
                            askedThisSession = true
                            viewModel.onFeedbackPromptShown()
                            feedbackOpen = true
                            // Not in this effect: having asked makes it no longer calm, which ended the effect, and with it
                            // the wait for Google Play's card, every time (F885).
                            reviewScope.launch {
                                try {
                                    context.findActivity()?.let { requestPlayReview(it) }
                                } finally {
                                    feedbackOpen = false
                                }
                            }
                        }
                    }

                    // "All files access" is no longer asked for at start (H14): the Files > Phone tab explains it and asks the first
                    // time it is opened (AccessExplainer), so a first run shows the intro and the camera permission only.
                    // What's new is never shown on a fresh install (closing the welcome marks it seen), only after an update.
                    val whatsNewShowing = whatsNewDue && !welcomeShowing && !feedbackOpen && launchSettled
                    LaunchedEffect(whatsNewShowing) { if (whatsNewShowing) askedThisSession = true }
                    if (whatsNewShowing) {
                        WhatsNewSheet(
                            onPickColours = {
                                viewModel.markWhatsNewSeen()
                                navController.navigateToTopLevel(ScanProDestinations.SETTINGS)
                            },
                            onDismiss = viewModel::markWhatsNewSeen
                        )
                    }

                    // The short tour of scanning, Files and Tools (F146, restored by F426): once, on Home, for someone who has
                    // just been through the welcome, and never together with another sheet. Looked up again whenever the
                    // screen changes, so Settings > Show introductions again brings it back on the next visit to Home.
                    // H14: not before the first scan; it comes on a later visit to Home once a scan has been saved.
                    // F1011: and not straight after that scan, where it covered Home: from the next time the app is opened.
                    val scannedBefore = remember { FeedbackPrompts.load(context).completedScans >= 1 }
                    var tourDue by remember(welcomeSeen, currentRoute) {
                        mutableStateOf(
                            welcomeSeen == true && FirstRunHints.isDue(context, FirstRunHints.HOME_TOUR) &&
                                scannedBefore
                        )
                    }
                    val tourAllowed = tourDue && !welcomeShowing && !whatsNewDue && !feedbackOpen && launchSettled &&
                        currentRoute == ScanProDestinations.HOME
                    // A beat after the welcome has faded away, so the two never overlap.
                    var tourReady by remember { mutableStateOf(false) }
                    LaunchedEffect(tourAllowed) {
                        tourReady = false
                        if (tourAllowed) {
                            delay(450)
                            tourReady = true
                        }
                    }
                    if (tourAllowed && tourReady) {
                        HomeTourDialog(hasScanned = true, onDone = {
                            FirstRunHints.markSeen(context, FirstRunHints.HOME_TOUR)
                            tourDue = false
                            // Camera-first first run: once, after the tour or Skip. The camera screen asks for its own
                            // permission and explains a refusal, so a denial leaves a normal screen and cannot loop.
                            if (FirstRunHints.takeCameraFirst(context)) scanFromShell(viewModel.scannerEngine.value)
                        })
                    }

                    // F1021 (owner, 2027-01-01): after a couple of scans, once, on Home: are files kept in the app only, or on the
                    // phone too? One question a visit, like the others; closing it means "in the app", as it is now.
                    var copyQuestion by remember(currentRoute) {
                        mutableStateOf(PhoneCopySetting.isQuestionDue(context, FeedbackPrompts.load(context).completedScans))
                    }
                    val copyQuestionAllowed = copyQuestion && sessionUnlocked && welcomeSeen == true && !welcomeShowing && !whatsNewDue &&
                        !feedbackOpen && !tourAllowed && !importTipOpen && launchSettled && scanSavedPending == null &&
                        currentRoute == ScanProDestinations.HOME
                    var copyQuestionOpen by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(copyQuestionAllowed) {
                        if (copyQuestionAllowed && !askedThisSession) {
                            delay(500)
                            askedThisSession = true
                            copyQuestionOpen = true
                        }
                    }
                    if (copyQuestionOpen) {
                        PhoneCopyQuestion { onPhone ->
                            PhoneCopySetting.set(context, onPhone)
                            copyQuestion = false
                            copyQuestionOpen = false
                        }
                    }

                    if (importTipOpen) {
                        ImportTipSheet(
                            onImport = {
                                FilesAccessPrompts.markImportTipShown(context)
                                importTipOpen = false
                                pdfImportLauncher.launchOrExplain(context, arrayOf("application/pdf"))
                            },
                            onCancel = {
                                FilesAccessPrompts.markImportTipShown(context)
                                importTipOpen = false
                            }
                        )
                    }

                    // "Set ScanPro as your default PDF viewer": once, on Files (U3), after the first scan or the first PDF opened
                    // in the viewer, on a later visit than the scan, and only in a session that has asked nothing else.
                    var defaultViewerShown by remember { mutableStateOf(FilesAccessPrompts.defaultViewerShown(context)) }
                    // The feedback schedule counts saved scans (data/FeedbackSchedule.kt); read again when the screen changes.
                    val completedScans = remember(currentRoute) { FeedbackPrompts.load(context).completedScans }
                    // Looked up again whenever the screen changes: a PDF may just have been opened, or ScanPro made the default.
                    val pdfOpened = remember(currentRoute) { FilesAccessPrompts.pdfOpened(context) }
                    // Off the main thread: a package manager lookup in composition on every screen change (F293). Until it
                    // answers, counted as default, so the sheet never appears before the answer.
                    val alreadyDefault by androidx.compose.runtime.produceState(true, currentRoute, defaultViewerShown) {
                        value = !defaultViewerShown && withContext(Dispatchers.IO) { isDefaultPdfViewer(context) }
                    }
                    val defaultViewerAllowed = DefaultViewerPrompt.isDue(
                        DefaultViewerPromptState(
                            alreadyShown = defaultViewerShown,
                            pdfOpened = pdfOpened,
                            completedScans = completedScans,
                            alreadyDefault = alreadyDefault,
                            onFiles = currentRoute == ScanProDestinations.FILES,
                            // A later visit: never in the session a scan was saved in.
                            otherPromptDue = welcomeShowing || whatsNewDue || feedbackPrompt || sawScanSaved || importTipOpen || !launchSettled,
                            promptShownThisSession = askedThisSession
                        )
                    )
                    var defaultViewerReady by remember { mutableStateOf(false) }
                    LaunchedEffect(defaultViewerAllowed) {
                        defaultViewerReady = false
                        if (defaultViewerAllowed) {
                            delay(600)
                            defaultViewerReady = true
                        }
                    }
                    if (defaultViewerAllowed && defaultViewerReady) {
                        val failed = stringResource(R.string.default_viewer_settings_failed)
                        DefaultViewerSheet(
                            onSetDefault = {
                                FilesAccessPrompts.markDefaultViewerShown(context)
                                defaultViewerShown = true
                                askedThisSession = true
                                if (!HomeScreenPins.openDefaultAppSettings(context)) {
                                    Toast.makeText(context, failed, Toast.LENGTH_LONG).show()
                                }
                            },
                            onNotNow = {
                                FilesAccessPrompts.markDefaultViewerShown(context)
                                defaultViewerShown = true
                                askedThisSession = true
                            }
                        )
                    }

                    // First launch only, drawn over the app so the library is already there underneath when it
                    // closes; it fades and grows away rather than cutting to the home screen.
                    AnimatedVisibility(
                        visible = welcomeShowing,
                        enter = EnterTransition.None,
                        exit = fadeOut(tween(MotionTokens.LARGE_MS)) +
                            scaleOut(tween(MotionTokens.LARGE_MS), targetScale = 1.06f)
                    ) {
                        BackHandler { viewModel.markWelcomeSeen() }
                        WelcomeScreen(
                            onGetStarted = viewModel::markWelcomeSeen,
                            // Camera first (U1): one tap from the welcome to the camera, which asks for its permission.
                            onScanFirst = {
                                viewModel.markWelcomeSeen()
                                FirstRunHints.markSeen(context, FirstRunHints.CAMERA_FIRST) // already going there
                                scanFromShell(viewModel.scannerEngine.value)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** First-run steps: the language, the intro in that language, the camera permission, then the app (and the camera). */
internal object FirstRunStep {
    const val INTRO = 0
    const val LANGUAGE = 1
    const val PERMISSIONS = 2
    const val APP = 3

    /** The step after finishing [step]. */
    fun next(step: Int): Int = when (step) {
        LANGUAGE -> INTRO
        INTRO -> PERMISSIONS
        PERMISSIONS -> APP
        else -> step
    }

    /**
     * The step a cold start opens on (lifecycle-1): the language until one is chosen; "Allow access" while the welcome
     * flag is still unset and the camera explainer unseen (Back or a swipe away left the first run there); otherwise the
     * app. [welcomeSeen] is null until the setting has loaded, and then counts as not owed yet.
     */
    fun start(needsPicker: Boolean, welcomeSeen: Boolean?, cameraHintSeen: Boolean): Int = when {
        needsPicker -> LANGUAGE
        welcomeSeen == false && !cameraHintSeen -> PERMISSIONS
        else -> APP
    }
}

/** Undoable messages and failures stay up long enough to react to or read; plain notices go quickly (e2e-ux-3). */
internal fun snackbarDurationFor(message: UiMessage): SnackbarDuration =
    if (message.actionLabel != null || message.isError) SnackbarDuration.Long else SnackbarDuration.Short

/**
 * Whether "Saving your scan" opens when a scan starts being saved while [route] is on screen: from a tab, yes. A document
 * or the camera is something the person is in the middle of (the next scan has already begun), and the saving screen
 * itself is already the answer.
 */
internal fun savingScreenFor(route: String?): Boolean = route != null && route in ScanProDestinations.topLevel

/**
 * Whether a scan that has finished saving opens its document by itself from [route]: from a tab, and from "Saving your
 * scan" when that screen waits for this very scan ([savingSession] is the session it waits for, [saved] the scan that
 * finished): an earlier scan must not open in place of the one just saved. Anywhere else it would pull the person away
 * from what they are doing, so it is announced with a Share as PDF button instead.
 */
internal fun opensSavedScanFrom(route: String?, savingSession: String? = null, saved: SavedScanAnnouncement? = null): Boolean =
    route == null || route in ScanProDestinations.topLevel ||
        (route == ScanProDestinations.SAVING_SCAN_ROUTE && saved?.isFor(savingSession) != false)

/**
 * What the shell does with a scan that has finished saving: opens it, or [announce]s it (earlier = the person waits for a
 * later scan). Nothing when its document is already on screen: "Saving your scan" opens it too, and may be first when a
 * library change (the page text being read) restarts the shell's wait for the tick.
 */
internal fun NavHostController.followSavedScan(saved: SavedScanAnnouncement, announce: (earlier: Boolean) -> Unit) {
    val entry = currentBackStackEntry
    if (entry.showsDocument(saved.id)) return
    val route = entry?.destination?.route
    if (opensSavedScanFrom(route, entry?.arguments?.getString(ScanProDestinations.SAVING_SESSION_ARG), saved)) openSavedScan(saved.id)
    else announce(route == ScanProDestinations.SAVING_SCAN_ROUTE)
}

/**
 * Whether an imported PDF opens by itself from [route]: only from a tab. Not over the photo review, the camera or an open
 * document, nor over "Saving your scan", where the person is waiting for that scan.
 */
internal fun opensImportedPdfFrom(route: String?): Boolean = route == null || route in ScanProDestinations.topLevel

/**
 * A PDF import that has ended: its document opens from a tab; anywhere else a "PDF imported" message offers Open. The
 * screen is looked at when the import ends, not when it started: a long import leaves time to open the camera.
 */
@Composable
internal fun ImportedPdfHost(viewModel: AppViewModel, navController: NavHostController) {
    val request by viewModel.openImportedRequest.collectAsStateWithLifecycle()
    val libraryRevision by viewModel.libraryRevision.collectAsStateWithLifecycle()
    LaunchedEffect(request, libraryRevision) {
        val id = request ?: return@LaunchedEffect
        if (!viewModel.documentExists(id)) return@LaunchedEffect
        if (opensImportedPdfFrom(navController.currentBackStackEntry?.destination?.route)) {
            viewModel.onImportedPdfOpening(id)
            navController.openDocument(id)
        } else {
            viewModel.announceImportedPdf(id)
        }
        viewModel.clearOpenImportedRequest(id)
    }
}
