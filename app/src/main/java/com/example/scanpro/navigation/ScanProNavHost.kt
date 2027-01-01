package com.example.scanpro.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.compose.currentBackStackEntryAsState
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.core.ui.shareUri
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.feature.document.DocumentRoute
import com.example.scanpro.feature.document.SavingScanRoute
import com.example.scanpro.feature.document.scanSessionKey
import com.example.scanpro.feature.library.LibraryRoute
import com.example.scanpro.feature.settings.SettingsRoute
import com.example.scanpro.feature.tools.PdfToolsScreen
import com.example.scanpro.feature.tools.ToolScanPages
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.feature.kept.KeptScansRoute
import com.example.scanpro.feature.qr.QrGeneratorRoute
import com.example.scanpro.feature.qr.QrHistoryRoute
import com.example.scanpro.feature.trash.TrashRoute
import com.example.scanpro.feature.viewer.PdfViewerScreen
import com.example.scanpro.feature.phonepdfs.PhoneFile
import com.example.scanpro.feature.phonepdfs.PhoneFileActions
import com.example.scanpro.model.ScannerEngine
import com.example.scanpro.feature.phonepdfs.PhoneFileKind
import com.example.scanpro.feature.phonepdfs.PhonePdfSource
import com.example.scanpro.scanner.ui.CameraScannerScreen
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.core.designsystem.LocalNavAnimatedScope
import com.example.scanpro.core.designsystem.LocalSharedTransitionScope
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.data.FilesAccessPrompts
import com.example.scanpro.feature.tools.ToolOpenRequest
import com.example.scanpro.feature.tools.ToolUseRequest
import com.example.scanpro.feature.phonepdfs.PhoneFilesToTools
import android.os.Bundle
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.scanner.cameraOffersGoogleScanner
import com.example.scanpro.scanner.startScan

/** Back handlers use dropUnlessResumed so a double tap during the exit animation can't pop two screens. */
@Composable
fun ScanProNavHost(
    navController: NavHostController,
    snackbarHostState: SnackbarHostState,
    onImportImages: () -> Unit,
    onImportPdf: () -> Unit,
    onCameraScanComplete: (List<Uri>, ScanMode, List<CropQuad>, List<PageFilter>, List<PageAdjustments?>, String?, String?, String?) -> Unit,
    onCameraRetakeComplete: (RetakeTarget, Uri, CropQuad, PageFilter, PageAdjustments?) -> Unit,
    /** Opens the Google AI Scanner; its pages are saved into the folder given (the Files folder scanned from; null: none). */
    onFallbackScanner: (folder: String?) -> Unit,
    /** Add page and Retake on the review of Google pages: Google's scanner again (see [com.example.scanpro.scanner.GoogleReviewRequest]). */
    /** "Discard" in the camera's quit dialog: the session and its page count; the pages go after an Undo message. */
    onDiscardScanWithUndo: ((String, Int) -> Unit)? = null,
    onGoogleScanForReview: ((com.example.scanpro.scanner.GoogleReviewRequest) -> Unit)? = null,
    googleReviewResult: com.example.scanpro.scanner.GoogleReviewResult? = null,
    onGoogleReviewResultTaken: (com.example.scanpro.scanner.GoogleReviewResult) -> Unit = {},
    onAppLockChange: (Boolean) -> Unit,
    defaultScanMode: String = "",
    /** Pages shot from a document's Add page: document id, then the pages as for a new scan. */
    onCameraAppendComplete: (String, List<Uri>, List<CropQuad>, List<PageFilter>, List<PageAdjustments?>) -> Unit = { _, _, _, _, _ -> },
    /** Folders a new scan can be saved into, for the review screen's Folder choice. */
    saveFolders: List<String> = emptyList(),
    defaultFilter: PageFilter? = null,
    /** Check pages before saving (Settings): whether the camera's Done opens the review. */
    reviewMode: ReviewMode = ReviewMode.ALWAYS,
    /** Copies a PDF from shared storage into the library (Files on this phone > Add to ScanPro). */
    onImportPdfUri: (Uri) -> Unit = {},
    /** Copies a PDF into the library with the password it was opened with (null: none). */
    onImportPdfUriWithPassword: (Uri, String?) -> Unit = { uri, _ -> onImportPdfUri(uri) },
    scannerEngine: ScannerEngine = ScannerEngine.SCANPRO_NATIVE,
    /** Whether Google ML Kit AI Scanner can run here (Google Play services present); asked at every tap on Scan. */
    playServicesAvailable: () -> Boolean = { true },
    /** Said once when Scan opens ScanPro Native Camera because ML Kit cannot run here. */
    onNativeCameraUsed: () -> Unit = {},
    /** Hands over (and forgets) the photos another app sent, for the camera's review (F482). */
    takeIncomingPhotos: () -> List<Uri> = { emptyList() },
    /** Hands over (and forgets) the pages the Google AI Scanner returned, for the camera's review. */
    takeGooglePages: () -> List<Uri> = { emptyList() },
    /** The automatic name a scan in the review would get (first page, its outline, the mode); null: the row says Automatic. */
    suggestScanName: (suspend (Uri, CropQuad, ScanMode) -> String?)? = null,
) {
    val context = LocalContext.current
    val pdfDocumentTitle = stringResource(R.string.nav_pdf_document)
    val tabTaps = LocalTabTaps.current
    val onTab: (String) -> Unit = { route -> navController.openTab(route, tabTaps) }
    val noPlayNotice = com.example.scanpro.scanner.sharedNoPlayNotice
    // Without Google Play services the ML Kit engine cannot run: Scan opens the native camera instead (T54-02).
    // Every plain Scan (bottom bar, a folder's Scan, the saved sheet's Scan another) decides here, so all follow the engine.
    fun scanWith(folder: String? = null, openCamera: () -> Unit) = startScan(
        engine = scannerEngine, playServicesAvailable = playServicesAvailable(), notice = noPlayNotice,
        explainNativeUsed = onNativeCameraUsed, openCamera = openCamera, openMlKit = { onFallbackScanner(folder) }
    )
    val onScan: () -> Unit = {
        scanWith { navController.navigate(ScanProDestinations.CAMERA) { launchSingleTop = true } }
    }
    val onOpenPdfViewer: (Uri, String) -> Unit = { uri, title ->
        navController.navigate(ScanProDestinations.pdfViewer(uri, title))
    }
    // The viewer's Sign, Fill form, Edit PDF text, Compress and Protect: switch to Tools, then hand it the PDF there.
    val onOpenPdfInTool: (Uri, String) -> Unit = { uri, toolId ->
        navController.showToolsKeepingOrigin()
        val tools = runCatching { navController.getBackStackEntry(ScanProDestinations.TOOLS) }.getOrNull()
        handOpenToolToTools(tools?.destination?.route, tools?.savedStateHandle, toolId, uri)
    }
    // Home and Files open Tools as a tab, or with a file for one tool ("Use with a tool"): then closing the tool comes back.
    val onOpenToolsFromLibrary: () -> Unit = {
        if (ToolUseRequest.pending.value != null || PhoneFilesToTools.pending.value != null) navController.showToolsKeepingOrigin()
        else onTab(ScanProDestinations.TOOLS)
    }

    // With animations turned off in system settings, screens change at once.
    val motion = rememberMotionEnabled()
    // A shared-transition scope around every screen, for the document title that travels from Files (U7, F397).
    SharedTransitionLayout {
    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
    NavHost(
        navController = navController,
        startDestination = ScanProDestinations.HOME,
        // The theme background behind every screen, so nothing during a transition shows the darker window.
        modifier = Modifier.background(MaterialTheme.colorScheme.background),
        // Tab switches use Material "fade through"; screens pushed on top slide in from the end edge
        // (shared axis X) and slide back out when popped. The camera rises from the bottom like a sheet,
        // leaving the caller stationary and visible underneath with zero blank screen flicker.
        enterTransition = { if (motion) enterFor(pop = false) else EnterTransition.None },
        exitTransition = { if (motion) exitFor(pop = false) else ExitTransition.None },
        popEnterTransition = { if (motion) enterFor(pop = true) else EnterTransition.None },
        popExitTransition = { if (motion) exitFor(pop = true) else ExitTransition.None },
        // The back gesture follows the same transitions as the close buttons. Left unset, the library's own predictive
        // transition took over: the camera shrank into a card while its controls re-laid themselves out (seen in an
        // owner's screen recording), which looked like dropped frames.
        predictivePopEnterTransition = { if (motion) enterFor(pop = true) else EnterTransition.None },
        predictivePopExitTransition = { if (motion) exitFor(pop = true) else ExitTransition.None }
    ) {
        // Search shares the library screen but is pushed on top of a tab rather than being one.
        listOf(ScanProDestinations.HOME, ScanProDestinations.FILES, ScanProDestinations.SEARCH).forEach { route ->
            composable(route) { entry ->
                val visit by entry.savedStateHandle.getStateFlow(TAB_VISIT_KEY, 0).collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                FreshEachVisit(visit) {
                // UI audit row 16: a window 840 dp or wider shows the open document beside Files; phones never do.
                val twoPane = route == ScanProDestinations.FILES && isListDetailWindow()
                val pane = rememberDocumentPane(
                    active = route == ScanProDestinations.FILES,
                    twoPane = twoPane,
                    onCarryToFullScreen = { id -> navController.navigate(ScanProDestinations.document(id)) }
                )
                val paneNav = pane.nav
                val library = @Composable {
                LibraryRoute(
                    mode = route,
                    snackbarHostState = snackbarHostState,
                    onOpenDocument = { id ->
                        if (twoPane && paneNav != null) {
                            pane.open(id)
                        } else {
                            navController.navigate(ScanProDestinations.document(id))
                        }
                    },
                    onStartScan = { folder ->
                        scanWith(folder) { navController.navigate(ScanProDestinations.cameraInFolder(folder)) }
                    },
                    onQuickScan = { mode -> navController.navigate(ScanProDestinations.camera(mode)) },
                    onOpenTools = onOpenToolsFromLibrary,
                    onOpenPdfViewer = onOpenPdfViewer,
                    onImportImages = onImportImages,
                    onImportPdf = onImportPdf,
                    onTrash = { navController.navigate(ScanProDestinations.TRASH) },
                    onKeptScans = { navController.navigate(ScanProDestinations.KEPT_SCANS) { launchSingleTop = true } },
                    onSearch = { navController.navigate(ScanProDestinations.SEARCH) { launchSingleTop = true } },
                    onImportPdfUri = onImportPdfUri,
                    onBack = dropUnlessResumed { navController.popBackStack() },
                    onTab = onTab
                )
                }
                if (route == ScanProDestinations.FILES && paneNav != null) {
                    ListDetailLayout(
                        twoPane = twoPane,
                        list = library,
                        detail = {
                            DocumentPaneHost(
                                paneNav = paneNav,
                                snackbarHostState = snackbarHostState,
                                onRetakePage = { documentId, pageId, position ->
                                    navController.navigate(ScanProDestinations.cameraRetake(documentId, pageId, position)) { launchSingleTop = true }
                                },
                                onAddPagesWithCamera = { documentId ->
                                    navController.navigate(ScanProDestinations.cameraAppend(documentId)) { launchSingleTop = true }
                                },
                                onScanAnother = onScan,
                                onOpenTools = { onTab(ScanProDestinations.TOOLS) }
                            )
                        }
                    )
                } else {
                    library()
                }
                }
                }
            }
        }
        composable(ScanProDestinations.SETTINGS) {
            SettingsRoute(
                snackbarHostState = snackbarHostState,
                onAppLockChange = onAppLockChange,
                onTab = onTab,
                onScan = onScan,
                onOpenFiles = { onTab(ScanProDestinations.FILES) },
                onOpenRecycleBin = { navController.navigate(ScanProDestinations.TRASH) }
            )
        }
        composable(ScanProDestinations.TOOLS) { entry ->
            // Pages the camera scanned for Add scan to PDF, handed back through this screen's saved state.
            val scanned by entry.savedStateHandle.getStateFlow<android.os.Bundle?>(ScanProDestinations.TOOLS_SCAN_RESULT_KEY, null)
                .collectAsStateWithLifecycle()
            // A PDF the viewer asked to open in one tool (Sign, Fill form...), handed over the same way.
            val openRequest by entry.savedStateHandle.getStateFlow<android.os.Bundle?>(ScanProDestinations.TOOLS_OPEN_REQUEST_KEY, null)
                .collectAsStateWithLifecycle()
            // Where that file came from, so closing the tool goes back there.
            val origin by entry.savedStateHandle.getStateFlow<android.os.Bundle?>(ScanProDestinations.TOOLS_ORIGIN_KEY, null)
                .collectAsStateWithLifecycle()
            val visit by entry.savedStateHandle.getStateFlow(TAB_VISIT_KEY, 0).collectAsStateWithLifecycle()
            val forgetOrigin = { entry.savedStateHandle[ScanProDestinations.TOOLS_ORIGIN_KEY] = null }
            PdfToolsScreen(
                visit = visit,
                onOpenPdfViewer = onOpenPdfViewer,
                bottomBar = {
                    ScanProBottomBar(selectedRoute = ScanProDestinations.TOOLS, onTab = onTab, onScan = onScan)
                },
                returnTo = ToolsOrigin.fromBundle(origin)?.let { from -> { forgetOrigin(); navController.returnToOrigin(from) } },
                onReturnDropped = forgetOrigin,
                onScanForTool = dropUnlessResumed { navController.navigate(ScanProDestinations.cameraForTools()) },
                scannedPages = ToolScanPages.fromBundle(scanned),
                onScannedPagesTaken = { entry.savedStateHandle.remove<android.os.Bundle>(ScanProDestinations.TOOLS_SCAN_RESULT_KEY) },
                openRequest = ToolOpenRequest.fromBundle(openRequest),
                onOpenRequestTaken = { entry.savedStateHandle.remove<android.os.Bundle>(ScanProDestinations.TOOLS_OPEN_REQUEST_KEY) },
                onOpenQrGenerator = dropUnlessResumed { navController.navigate(ScanProDestinations.QR_GENERATOR) { launchSingleTop = true } },
                // A job kept running in the background belongs to this entry's view model: Back saves Tools and goes to
                // Home instead of popping it, which would stop the job without a word (R3-M1).
                onBackWithBackgroundJob = { navController.navigateToTopLevel(ScanProDestinations.HOME) }
            )
        }
        composable(
            route = ScanProDestinations.PDF_VIEWER,
            arguments = listOf(
                navArgument(ScanProDestinations.PDF_URI_ARG) { type = NavType.StringType },
                navArgument(ScanProDestinations.PDF_TITLE_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(ScanProDestinations.PDF_EXTERNAL_ARG) { type = NavType.BoolType; defaultValue = false }
            )
        ) { entry ->
            val pdfUri = entry.arguments?.getString(ScanProDestinations.PDF_URI_ARG).orEmpty().toUri()
            // The default is resolved here, not in the argument: a translated default made the graph differ after a
            // language change, and NavHost then reset it, sending the user back to Home with every tab's state lost.
            val title = entry.arguments?.getString(ScanProDestinations.PDF_TITLE_ARG).orEmpty().ifEmpty { pdfDocumentTitle }
            // One of the moments after which the "default PDF viewer" sheet may be offered on Home.
            LaunchedEffect(Unit) { FilesAccessPrompts.markPdfOpened(context) }
            val isExternal = entry.arguments?.getBoolean(ScanProDestinations.PDF_EXTERNAL_ARG) == true
            PdfViewerScreen(
                title = title,
                pdfUri = pdfUri,
                onBack = dropUnlessResumed { navController.popBackStack() },
                // A PDF opened from another app is shown in place; this copies it into the library, which then opens the copy.
                onAddToLibraryWithPassword = if (isExternal) { { password -> onImportPdfUriWithPassword(pdfUri, password); navController.popBackStack() } } else null,
                onShare = { sharePdf(context, pdfUri, title) },
                onOpenTool = { toolId -> onOpenPdfInTool(pdfUri, toolId) }
            )
        }
        composable(
            route = ScanProDestinations.CAMERA_ROUTE,
            arguments = listOf(
                navArgument(ScanProDestinations.CAMERA_MODE_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(ScanProDestinations.CAMERA_RETAKE_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(ScanProDestinations.CAMERA_FOLDER_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(ScanProDestinations.CAMERA_APPEND_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(ScanProDestinations.CAMERA_INCOMING_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(ScanProDestinations.CAMERA_RETURN_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(ScanProDestinations.CAMERA_RESUME_ARG) { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            val returnsToTools = ScanProDestinations.returnsToTools(entry.arguments?.getString(ScanProDestinations.CAMERA_RETURN_ARG))
            val retake = ScanProDestinations.parseRetake(entry.arguments?.getString(ScanProDestinations.CAMERA_RETAKE_ARG))
            val appendTo = entry.arguments?.getString(ScanProDestinations.CAMERA_APPEND_ARG)?.takeIf { it.isNotBlank() }
            // Act only while this screen is resumed, so a double tap during the exit animation can't
            // import twice or pop Home and leave an empty screen.
            fun resumed() = entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            // Photos another app sent, taken over once by this screen (it keeps its pages through a screen turn itself).
            val incomingArg = entry.arguments?.getString(ScanProDestinations.CAMERA_INCOMING_ARG)
            val fromGoogle = incomingArg == ScanProDestinations.CAMERA_INCOMING_GOOGLE
            val forIncoming = incomingArg == "true" || fromGoogle
            val incoming = remember {
                when {
                    fromGoogle -> takeGooglePages()
                    forIncoming -> takeIncomingPhotos()
                    else -> emptyList()
                }
            }
            val cameraFolder = entry.arguments?.getString(ScanProDestinations.CAMERA_FOLDER_ARG).orEmpty()
            CameraScannerScreen(
                // A shortcut or quick action names its mode; otherwise the camera opens in the mode chosen in Settings.
                initialMode = ScanProDestinations.cameraStartMode(
                    entry.arguments?.getString(ScanProDestinations.CAMERA_MODE_ARG), defaultScanMode,
                    forPages = appendTo != null || !entry.arguments?.getString(ScanProDestinations.CAMERA_RESUME_ARG).isNullOrBlank()
                ),
                incomingPhotos = incoming,
                incomingFromGoogle = fromGoogle,
                defaultFilter = defaultFilter,
                reviewMode = reviewMode,
                retakeOfPage = retake?.position,
                folders = saveFolders,
                suggestName = suggestScanName,
                initialFolder = cameraFolder,
                appending = appendTo != null || returnsToTools,
                resumeSessionId = entry.arguments?.getString(ScanProDestinations.CAMERA_RESUME_ARG)?.takeIf { it.isNotBlank() },
                onDiscardForUndo = onDiscardScanWithUndo,
                // Only a plain new scan reopens Google's scanner from its review; Add page and Retake of a saved document, and
                // pages for a tool, keep the camera. A scan picked up again may be one of Google's: its review knows (R392).
                onGoogleScanForReview = onGoogleScanForReview.takeIf { (fromGoogle || !entry.arguments?.getString(ScanProDestinations.CAMERA_RESUME_ARG).isNullOrBlank()) && retake == null && appendTo == null && !returnsToTools },
                googleReviewResult = googleReviewResult,
                onGoogleReviewResultTaken = onGoogleReviewResultTaken,
                onOpenQrHistory = { if (resumed()) navController.navigate(ScanProDestinations.QR_HISTORY) { launchSingleTop = true } },
                onOpenQrGenerator = { if (resumed()) navController.navigate(ScanProDestinations.QR_GENERATOR) { launchSingleTop = true } },
                onClose = dropUnlessResumed { navController.popBackStack() },
                onComplete = { uris, mode, crops, filters, adjustments, name, folder, imagesFolder ->
                    if (resumed()) {
                        // A new scan goes to "Saving your scan" and from there to its document, not back to wherever the
                        // camera was opened from (U29): the Home detour made the app jump around.
                        var savingScan = false
                        if (retake != null) onCameraRetakeComplete(retake, uris.first(), crops.first(), filters.first(), adjustments.firstOrNull())
                        else if (appendTo != null) onCameraAppendComplete(appendTo, uris, crops, filters, adjustments)
                        else if (!handBackToTools(
                                navController.previousBackStackEntry?.destination?.route, navController.previousBackStackEntry?.savedStateHandle,
                                returnsToTools, ToolScanPages(uris, crops, filters, adjustments)
                            )) {
                            onCameraScanComplete(uris, mode, crops, filters, adjustments, name, folder, imagesFolder)
                            savingScan = uris.isNotEmpty()
                        }
                        if (savingScan) navController.showSavingScan(uris.size, scanSessionKey(uris), leaving = entry.destination.id)
                        else navController.popBackStack()
                    }
                },
                // Its Google AI buttons only for a new scan: the Google AI Scanner cannot add to a document, replace a page,
                // hand pages to a tool or take photos another app sent (they would be dropped).
                offerGoogleScanner = cameraOffersGoogleScanner(
                    playServicesReady = true,
                    scanHasTarget = retake != null || appendTo != null || returnsToTools || forIncoming,
                    pagesShot = 0
                ),
                onFallbackScanner = {
                    if (resumed()) {
                        navController.popBackStack()
                        // A scan started in a Files folder is saved there by the Google AI Scanner too.
                        onFallbackScanner(cameraFolder.ifBlank { null })
                    }
                }
            )
        }
        composable(
            route = ScanProDestinations.SAVING_SCAN_ROUTE,
            arguments = listOf(
                navArgument(ScanProDestinations.SAVING_PAGES_ARG) { type = NavType.IntType; defaultValue = 0 },
                navArgument(ScanProDestinations.SAVING_SESSION_ARG) { type = NavType.StringType; defaultValue = "" }
            )
        ) {
            // Back leaves without stopping the save: the work belongs to ImportScanWorker, not to this screen.
            SavingScanRoute(
                onBack = dropUnlessResumed { navController.popBackStack() },
                onOpenSaved = { id -> navController.openSavedScan(id) },
                snackbarHostState = snackbarHostState,
                onOpenUnsavedScans = dropUnlessResumed {
                    navController.navigate(ScanProDestinations.KEPT_SCANS) {
                        popUpTo(ScanProDestinations.SAVING_SCAN_ROUTE) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }
        composable(ScanProDestinations.QR_HISTORY) {
            QrHistoryRoute(onBack = dropUnlessResumed { navController.popBackStack() })
        }
        composable(ScanProDestinations.QR_GENERATOR) {
            QrGeneratorRoute(onBack = dropUnlessResumed { navController.popBackStack() })
        }
        composable(ScanProDestinations.KEPT_SCANS) {
            KeptScansRoute(
                snackbarHostState = snackbarHostState,
                onContinue = { id -> navController.navigate(ScanProDestinations.cameraResume(id)) { launchSingleTop = true } },
                onBack = dropUnlessResumed { navController.popBackStack() }
            )
        }
        composable(ScanProDestinations.TRASH) {
            TrashRoute(
                snackbarHostState = snackbarHostState,
                onBack = dropUnlessResumed { navController.popBackStack() }
            )
        }
        composable(
            route = ScanProDestinations.DOCUMENT,
            arguments = listOf(navArgument(ScanProDestinations.DOCUMENT_ID_ARG) { type = NavType.StringType })
        ) {
            CompositionLocalProvider(LocalNavAnimatedScope provides this) {
            DocumentRoute(
                snackbarHostState = snackbarHostState,
                onBack = dropUnlessResumed { navController.popBackStack() },
                onRetakePage = { documentId, pageId, position ->
                    navController.navigate(ScanProDestinations.cameraRetake(documentId, pageId, position)) { launchSingleTop = true }
                },
                onAddPagesWithCamera = { documentId ->
                    navController.navigate(ScanProDestinations.cameraAppend(documentId)) { launchSingleTop = true }
                },
                onScanAnother = onScan,
                onOpenTools = { onTab(ScanProDestinations.TOOLS) }
            )
            }
        }
    }
    }
    }
}

/** Shares the PDF the viewer shows: ScanPro's own files through its FileProvider, others as they are. */
internal fun sharePdf(context: Context, pdfUri: Uri, title: String) {
    val path = pdfUri.path.orEmpty()
    when {
        // Files ScanPro made are shared through its FileProvider; picked files are passed on as they are.
        pdfUri.scheme == "file" && !PhonePdfSource.isInSharedStorage(path) ->
            shareFile(context, path, "application/pdf", title)
        // A PDF that Files on this phone found by walking shared storage: ScanPro's FileProvider
        // covers only its own folders, so it is shared by its MediaStore address.
        pdfUri.scheme == "file" -> PhonePdfSource.shareableUri(context, PhoneFile(pdfUri, title, PhoneFileKind.PDF, "application/pdf", 0, 0, path = path)) { uri ->
            if (uri != null) shareUri(context, uri, "application/pdf", title)
        }
        else -> shareUri(context, pdfUri, "application/pdf", title)
    }
}

/**
 * The document pane of the list-detail layout (UI audit row 16): its own small back stack, so the document screen and
 * its view model work as they do full screen, and Back or Close goes back to the empty pane. Opening another document
 * replaces the one shown, so only one is kept in memory.
 */
@Composable
private fun DocumentPaneHost(
    paneNav: NavHostController,
    snackbarHostState: SnackbarHostState,
    onRetakePage: (String, String, Int) -> Unit,
    onAddPagesWithCamera: (String) -> Unit,
    onScanAnother: () -> Unit,
    onOpenTools: () -> Unit
) {
    NavHost(navController = paneNav, startDestination = PANE_EMPTY) {
        composable(PANE_EMPTY) { DocumentPaneEmpty() }
        composable(
            route = ScanProDestinations.DOCUMENT,
            arguments = listOf(navArgument(ScanProDestinations.DOCUMENT_ID_ARG) { type = NavType.StringType })
        ) {
            // No shared title animation from the list: both stay on screen, so there is nothing to travel.
            CompositionLocalProvider(LocalNavAnimatedScope provides null) {
                DocumentRoute(
                    snackbarHostState = snackbarHostState,
                    onBack = { paneNav.popBackStack(PANE_EMPTY, inclusive = false) },
                    onRetakePage = onRetakePage,
                    onAddPagesWithCamera = onAddPagesWithCamera,
                    onScanAnother = onScanAnother,
                    onOpenTools = onOpenTools
                )
            }
        }
    }
}

// The motion tokens (U7, F397): screens LARGE, tabs and the camera SMALL; the emphasised decelerate curve (F197).
private const val PushDuration = MotionTokens.LARGE_MS
private val EmphasizedDecelerate = MotionTokens.Emphasized
/** Screens going out leave with the accelerate curve; screens coming in keep the decelerate one. */
private val EmphasizedAccelerate = MotionTokens.EmphasizedAccelerate
private const val TabFadeDuration = MotionTokens.SMALL_MS
/** How long the camera takes to appear; the camera screen waits this long before binding the camera (see there). */
internal const val CameraEnterDuration = MotionTokens.SMALL_MS
private const val CameraExitDuration = MotionTokens.SMALL_MS

private fun NavBackStackEntry.isTopLevel() = destination.route in ScanProDestinations.topLevel
private fun NavBackStackEntry.isSheetLike() = destination.route?.startsWith("camera") == true
private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() = initialState.isTopLevel() && targetState.isTopLevel()

/*
 * Tabs (F140). Switching to Home pops back to the start destination, so it used to take the "back" branch: Home slid in
 * from the side like a closing screen while the other way round faded and scaled. Each tab draws its own bottom bar, so
 * the bar shrank to 96 % and both bars were half transparent at the same moment, letting the background flash through.
 * Now a tab switch is one layer fading over a screen that stays opaque underneath, whichever way the back stack moved:
 * the incoming tab fades in on top (navigate), or the outgoing tab fades off the incoming one (pop to Home). The bar's
 * pixels are the same in both, so only the selected tab's highlight changes.
 *
 * Pushed screens slide without fading (Android's parallax): fading both layers at once dimmed the screen mid-way, and
 * every alpha layer costs an offscreen buffer per frame.
 */

/** The transition for the screen coming in. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.enterFor(pop: Boolean): EnterTransition = when {
    betweenTabs() -> if (pop) EnterTransition.None else fadeIn(tween(TabFadeDuration, easing = LinearOutSlowInEasing))
    // Sheet rising from bottom: opaque slide up over the stationary caller screen with maximum initial velocity on frame 1.
    // The camera grows a little and fades in over the caller. It used to slide up the whole screen: a full-height
    // slide shows every late frame as a jump, and the camera's first frames are its heaviest. A short fade with a small
    // scale covers the same distance in pixels of almost nothing, so a late frame is not seen.
    !pop && targetState.isSheetLike() ->
        fadeIn(tween(CameraEnterDuration, easing = LinearOutSlowInEasing)) +
            scaleIn(tween(CameraEnterDuration, easing = LinearOutSlowInEasing), initialScale = 0.94f)
    // Sheet popping back to caller: caller is already rendered and stationary underneath.
    pop && initialState.isSheetLike() -> EnterTransition.None
    // The screen underneath comes back from a quarter of the way across, opaque.
    pop -> slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(PushDuration, easing = EmphasizedDecelerate)) { it / 4 }
    // The pushed screen draws its own background, so it slides in opaque.
    else -> slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(PushDuration, easing = EmphasizedDecelerate)) { it }
}

/** The transition for the screen going out, mirroring [enterFor]. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.exitFor(pop: Boolean): ExitTransition = when {
    betweenTabs() -> if (pop) fadeOut(tween(TabFadeDuration, easing = FastOutLinearInEasing)) else ExitTransition.KeepUntilTransitionsFinished
    // Sheet rising on top: the caller screen stays stationary and fully visible underneath. ExitTransition.None removed
    // the caller on the first frame, so the camera faded in over the bare background (a flash of empty screen).
    !pop && targetState.isSheetLike() -> ExitTransition.KeepUntilTransitionsFinished
    // Sheet popping: drops immediately off-screen accelerating downward with zero hesitation.
    pop && initialState.isSheetLike() ->
        fadeOut(tween(CameraExitDuration, easing = FastOutLinearInEasing)) +
            scaleOut(tween(CameraExitDuration, easing = FastOutLinearInEasing), targetScale = 0.96f)
    pop -> slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(PushDuration, easing = EmphasizedAccelerate), targetOffset = { it })
    else -> slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(PushDuration, easing = EmphasizedAccelerate), targetOffset = { it / 4 })
}

/**
 * Save in the review: the camera (or the Google scan's review) [leaving] is replaced by "Saving your scan", so Back there
 * returns to where the scan was started, never to the camera. [session] is the scanner session folder's name.
 * Not launchSingleTop, as in [openDocument]: with an earlier scan's saving screen under the camera, that screen was reused
 * with its view model and opened the earlier scan's document. That older screen is closed together with the camera.
 */
internal fun NavHostController.showSavingScan(pages: Int, session: String, leaving: Int? = null) {
    val overSaving = leaving != null &&
        previousBackStackEntry?.destination?.route == ScanProDestinations.SAVING_SCAN_ROUTE
    navigate(ScanProDestinations.savingScan(pages, session)) {
        if (overSaving) popUpTo(ScanProDestinations.SAVING_SCAN_ROUTE) { inclusive = true }
        else if (leaving != null) popUpTo(leaving) { inclusive = true }
    }
}

/**
 * The saved scan's document replaces "Saving your scan" (when that is on screen) so Back from the document goes to where
 * the scan was started, not back to the saving screen. The Scan saved sheet comes with the document (`scanSaved`).
 */
internal fun NavHostController.openSavedScan(id: String) {
    val onSaving = currentBackStackEntry?.destination?.route == ScanProDestinations.SAVING_SCAN_ROUTE
    if (onSaving && previousBackStackEntry.showsDocument(id)) popBackStack()
    else openDocument(id, replacing = if (onSaving) ScanProDestinations.SAVING_SCAN_ROUTE else null)
}

/**
 * Opens document [id] over the current screen, or in place of the [replacing] route. Not launchSingleTop: another document
 * on top would be reused with its view model, so it stayed on screen instead of [id]. Already showing [id], it does nothing.
 */
internal fun NavHostController.openDocument(id: String, replacing: String? = null) {
    if (currentBackStackEntry.showsDocument(id)) return
    navigate(ScanProDestinations.document(id)) {
        if (replacing != null) popUpTo(replacing) { inclusive = true }
    }
}

internal fun NavBackStackEntry?.showsDocument(id: String): Boolean =
    this?.destination?.route == ScanProDestinations.DOCUMENT &&
        arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG) == id

/** Switches bottom-bar tabs the standard way: one copy of each tab, with its state saved and restored. A tap on a tab is [openTab]. */
fun NavHostController.navigateToTopLevel(route: String) {
    if (currentDestination?.route == route) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = route != ScanProDestinations.SETTINGS
    }
}

/**
 * Switches to the Tools tab with the Tools screen itself on top (M4). The tab's saved stack is restored as usual, and a
 * screen opened from Tools (a viewer on a result, the QR generator) is closed, so the handed-over tool shows at once
 * instead of the request waiting under the screen the user was already on.
 */
internal fun NavHostController.showToolsForHandOver() {
    navigateToTopLevel(ScanProDestinations.TOOLS)
    if (currentDestination?.route != ScanProDestinations.TOOLS) popBackStack(ScanProDestinations.TOOLS, inclusive = false)
}

/**
 * Where the user was when a file was handed to a tool: the tab, and what stood on it that the tab's saved stack may not
 * bring back (the viewer, by its route's arguments, or Search).
 */
internal data class ToolsOrigin(val tab: String, val route: String? = null) {
    fun toBundle(): Bundle = Bundle().apply { putString("tab", tab); putString("route", route) }

    companion object {
        fun fromBundle(bundle: Bundle?): ToolsOrigin? = bundle?.getString("tab")?.let { ToolsOrigin(it, bundle.getString("route")) }
    }
}

/** The place now on screen, to come back to from a tool; null when it is no tab's. */
internal fun NavHostController.currentOrigin(): ToolsOrigin? {
    val entry = currentBackStackEntry ?: return null
    val here = entry.destination.route
    if (here in ScanProDestinations.topLevel) return ToolsOrigin(here!!)
    // A tab opens on Home alone (see navigateToTopLevel), so another tab on the stack is the one the user is in.
    val tab = (ScanProDestinations.topLevel - ScanProDestinations.HOME + ScanProDestinations.HOME)
        .firstOrNull { route -> runCatching { getBackStackEntry(route) }.isSuccess } ?: return null
    val args = entry.arguments
    val again = when (here) {
        ScanProDestinations.PDF_VIEWER -> args?.getString(ScanProDestinations.PDF_URI_ARG)?.takeIf { it.isNotBlank() }?.let { uri ->
            ScanProDestinations.pdfViewer(
                uri.toUri(), args.getString(ScanProDestinations.PDF_TITLE_ARG).orEmpty(), args.getBoolean(ScanProDestinations.PDF_EXTERNAL_ARG)
            )
        }
        ScanProDestinations.SEARCH -> here
        else -> null
    }
    return ToolsOrigin(tab, again)
}

/** [showToolsForHandOver], with the place it was called from kept in the Tools screen's saved state for [returnToOrigin]. */
internal fun NavHostController.showToolsKeepingOrigin() {
    val origin = currentOrigin()
    showToolsForHandOver()
    runCatching { getBackStackEntry(ScanProDestinations.TOOLS) }.getOrNull()
        ?.savedStateHandle?.set(ScanProDestinations.TOOLS_ORIGIN_KEY, origin?.toBundle())
}

/** Back from a tool to where its file was handed over: the tab with its stack as it was, with the viewer or Search on it. */
internal fun NavHostController.returnToOrigin(origin: ToolsOrigin) {
    if (currentDestination?.route != ScanProDestinations.TOOLS) return
    navigateToTopLevel(origin.tab)
    // The tab's saved stack usually has it; when it does not, it is opened again.
    if (origin.route != null && currentDestination?.route == origin.tab) navigate(origin.route) { launchSingleTop = true }
}

/**
 * Hands a PDF the viewer asked to open in [toolId] to the Tools screen, in that screen's saved state. False when the
 * entry found is not the Tools screen or has no saved state; nothing is handed over then.
 */
internal fun handOpenToolToTools(
    toolsRoute: String?,
    toolsState: SavedStateHandle?,
    toolId: String,
    uri: Uri
): Boolean {
    if (toolsRoute != ScanProDestinations.TOOLS || toolsState == null) return false
    toolsState[ScanProDestinations.TOOLS_OPEN_REQUEST_KEY] = ToolOpenRequest(toolId, uri).toBundle()
    return true
}

/**
 * Hands pages the camera scanned for a tool back to the Tools screen it was opened from, in that screen's saved state.
 * False when the camera was not opened for a tool or that screen is not under it; the pages are then saved as a scan.
 */
internal fun handBackToTools(
    previousRoute: String?,
    previousState: SavedStateHandle?,
    returnsToTools: Boolean,
    pages: ToolScanPages
): Boolean {
    if (!returnsToTools || previousRoute != ScanProDestinations.TOOLS || previousState == null) return false
    previousState[ScanProDestinations.TOOLS_SCAN_RESULT_KEY] = pages.toBundle()
    return true
}
