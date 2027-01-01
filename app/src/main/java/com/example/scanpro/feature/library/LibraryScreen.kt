package com.example.scanpro.feature.library

import com.example.scanpro.core.security.moveAfterUnlock
import com.example.scanpro.core.ui.endInlineRenameOnTapOutside
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.core.ui.rowMotion
import com.example.scanpro.data.FirstRunHints

import com.example.scanpro.core.ui.FolderPickerDialog
import androidx.compose.foundation.layout.requiredHeightIn
import com.example.scanpro.core.text.takeWhole


import androidx.compose.material.icons.rounded.Tag
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material.icons.rounded.LockOpen
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.rounded.Cloud
import com.example.scanpro.feature.phonepdfs.FilesSearchPill
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.FolderDelete
import com.example.scanpro.navigation.OnTabTappedAgain
import com.example.scanpro.navigation.TopOnTabTap
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import com.example.scanpro.navigation.ScanButtonRaise
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.util.fileSafeName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.CompositionLocalProvider
import com.example.scanpro.core.ui.rememberAppHaptics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.core.designsystem.BrandLockup
import com.example.scanpro.core.designsystem.ConfirmDialog
import com.example.scanpro.core.designsystem.TextInputDialog
import com.example.scanpro.core.designsystem.TitleWithStatus
import com.example.scanpro.core.designsystem.TopBarWithProgress
import com.example.scanpro.core.ui.sharePdfs
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.example.scanpro.R
import com.example.scanpro.feature.settings.SettingsDeepLink
import com.example.scanpro.feature.settings.SettingsPage
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.navigation.ScanProBottomBar
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.core.designsystem.cappedFontScale
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.scanpro.core.designsystem.greetingRes
import com.example.scanpro.core.designsystem.scenes.HeaderSceneStrip
import com.example.scanpro.core.ui.GridOutline
import com.example.scanpro.core.ui.ListOutline
import com.example.scanpro.core.ui.LoadingOutline
import com.example.scanpro.core.ui.OUTLINE_DELAY_MS
import com.example.scanpro.core.ui.rememberOutlineVisible
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentHeight
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.security.LocalDeviceUnlock
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.data.FilesAccessPrompts
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.phonepdfs.PhoneFileActions
import com.example.scanpro.feature.tools.HomeFileActions
import com.example.scanpro.feature.tools.ToolOpenRequest
import com.example.scanpro.feature.tools.ToolUseRequest
import com.example.scanpro.feature.tools.rememberToolResultActions
import com.example.scanpro.feature.phonepdfs.PhoneFilesPane
import com.example.scanpro.feature.phonepdfs.MadeWithToolsPane
import com.example.scanpro.feature.phonepdfs.rememberCloudPicker
import com.example.scanpro.feature.phonepdfs.PhoneFilesSearchField

/** The largest selection kept in the screen's saved state (about 80 bytes an id; the system allows roughly 1 MB for the whole app). */
private const val MAX_SAVED_SELECTION = 3_000

/** Test tag of the page loader shown while the Files and Home list waits for its first page. */
internal const val LIBRARY_FIRST_LOAD_TAG = "library_first_load"

/** The list's place while its first page is on its way, drawn or not (the outline above shows only after a moment): what a test waits for. */
internal const val LIBRARY_LOADING_TAG = "library_loading"

@Composable
fun LibraryRoute(
    mode: String,
    snackbarHostState: SnackbarHostState,
    onOpenDocument: (String) -> Unit,
    /** Opens the camera; Files passes the folder it is showing, so the scan is filed there (blank: none). */
    onStartScan: (folder: String) -> Unit,
    onImportImages: () -> Unit,
    onImportPdf: () -> Unit,
    onTrash: () -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onTab: (String) -> Unit,
    onQuickScan: (String) -> Unit = {},
    onOpenTools: () -> Unit = {},
    onKeptScans: () -> Unit = {},
    onOpenPdfViewer: (Uri, String) -> Unit = { _, _ -> },
    /** Copies a PDF from the phone into the library. */
    onImportPdfUri: (Uri) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val phoneFileActions = remember(onOpenPdfViewer, onImportPdfUri, onOpenTools) {
        PhoneFileActions(
            onOpenPdf = onOpenPdfViewer,
            onAddToScanPro = onImportPdfUri,
            onOpenTools = onOpenTools,
            // Made with tools is a segment of Files now: the request opens it (while Files shows, and from Home).
            onOpenProcessed = { FilesSegmentRequest.madeWithTools(); if (mode != ScanProDestinations.FILES) onTab(ScanProDestinations.FILES) }
        )
    }
    val openCloud = rememberCloudPicker(phoneFileActions)
    // The ⋮ sheet of a tool's file and of an opened PDF, on Home and in Files > Made with tools.
    val toolResultActions = rememberToolResultActions(snackbarHostState, onOpenPdfViewer, onOpenTools)
    val homeFileActions = remember(toolResultActions, viewModel, onOpenTools) {
        HomeFileActions(
            results = toolResultActions,
            onUseRecentWithTool = { pdf, tool ->
                ToolUseRequest.pending.value = ToolOpenRequest(tool, pdf.uri)
                onOpenTools()
            },
            onForgetRecent = { pdf -> viewModel.forgetRecentPdf(pdf.uri) },
            onClearRecent = viewModel::clearRecentPdfs,
            onSeeAllResults = { FilesSegmentRequest.madeWithTools(); onTab(ScanProDestinations.FILES) }
        )
    }
    var saveTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val id = saveTarget
        if (uri != null && id != null) viewModel.savePdfTo(id, uri)
    }
    val homeRecentPdfs by viewModel.recentPdfs.collectAsStateWithLifecycle()
    val homeToolResults by viewModel.toolResults.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val favoritesOnly by viewModel.favoritesOnly.collectAsStateWithLifecycle()
    val tag by viewModel.tag.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val sortAscending by viewModel.sortAscending.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    // Home shows the few newest documents from the overview and Search its sections (OneSearch); only Files pages the database.
    val items = if (mode == ScanProDestinations.HOME || mode == ScanProDestinations.SEARCH) null else viewModel.documents.collectAsLazyPagingItems()
    val trashCount by viewModel.trashCount.collectAsStateWithLifecycle()
    val keptScanCount by viewModel.keptScanCount.collectAsStateWithLifecycle()
    val keptScanPreview by viewModel.keptScanPreview.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val busyLabel by viewModel.busyLabel.collectAsStateWithLifecycle()
    val savedGrid by viewModel.libraryGrid.collectAsStateWithLifecycle()
    val lockedFolders by viewModel.lockedFolders.collectAsStateWithLifecycle()
    val hiddenFolders by viewModel.hiddenFolders.collectAsStateWithLifecycle()
    val listedFolders by viewModel.listedFolders.collectAsStateWithLifecycle()
    val homeTips by viewModel.homeTips.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val homeBackupCard = if (mode == ScanProDestinations.HOME) {
        rememberHomeBackupCard(overview.documentCount, lastBackupAt, onSetUp = { SettingsDeepLink.open(SettingsPage.BACKUP); onTab(ScanProDestinations.SETTINGS) })
    } else null
    val homeUnfinished = if (mode == ScanProDestinations.HOME) rememberHomeUnfinished(onOpenTools) else null
    val oneSearch = if (mode == ScanProDestinations.SEARCH) {
        rememberOneSearch(viewModel, phoneFileActions, toolResultActions, onTab)
    } else null
    val movedAside by viewModel.movedAsideLibrary.collectAsStateWithLifecycle()
    if (movedAside != null) {
        AlertDialog(
            onDismissRequest = viewModel::deferMovedAsideRestore,
            title = { Text(stringResource(R.string.lib_restore_aside_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.lib_restore_aside_body))
                    TextButton(onClick = viewModel::declineMovedAside) { Text(stringResource(R.string.lib_restore_aside_never)) }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::restoreMovedAside) { Text(stringResource(R.string.lib_restore_aside_confirm)) } },
            dismissButton = { TextButton(onClick = viewModel::deferMovedAsideRestore) { Text(stringResource(R.string.lib_restore_aside_later)) } }
        )
    }
    LibraryScreen(
        mode = mode,
        overview = overview,
        recentPdfs = homeRecentPdfs,
        toolResults = homeToolResults,
        onOpenPdfViewer = onOpenPdfViewer,
        homeFileActions = homeFileActions,
        items = items,
        folder = folder,
        favoritesOnly = favoritesOnly,
        sort = sort,
        onFolderChange = viewModel::setFolder,
        lockedFolders = lockedFolders,
        hiddenFolders = hiddenFolders,
        onSetFolderLocked = viewModel::setFolderLocked,
        onUnlockFolder = viewModel::unlockFolder,
        onFavoritesOnlyChange = viewModel::setFavoritesOnly,
        tag = tag,
        onTagChange = viewModel::setTag,
        savedGrid = savedGrid,
        onSortChange = viewModel::setSort,
        sortAscending = sortAscending,
        onSortAscendingChange = viewModel::setSortAscending,
        recentSearches = recentSearches,
        onRecordSearch = viewModel::recordSearch,
        onClearRecentSearches = viewModel::clearRecentSearches,
        onGridChange = viewModel::setLibraryGrid,
        onStop = viewModel::stopCurrent,
        canStop = viewModel.stoppable.collectAsStateWithLifecycle().value,
        onMoveToFolder = viewModel::moveToFolder,
        onSetFavorite = viewModel::setFavorite,
        loadForExport = viewModel::loadForExport,
        onDeleteFolder = viewModel::deleteFolder,
        folderExists = viewModel::folderExists,
        existingIds = viewModel::existingIds,
        allListed = if (mode == ScanProDestinations.FILES) viewModel::allListed else null,
        trashCount = trashCount,
        keptScanCount = keptScanCount,
        keptScanPreview = keptScanPreview,
        onKeptScans = onKeptScans,
        query = query,
        busy = busy,
        busyLabel = busyLabel,
        snackbarHostState = snackbarHostState,
        onQueryChange = viewModel::setQuery,
        // Opening a result from Search keeps the term for next time (R35).
        onOpenDocument = { id -> if (mode == ScanProDestinations.SEARCH && query.isNotBlank()) viewModel.recordSearch(query); onOpenDocument(id) },
        onStartScan = { onStartScan(if (mode == ScanProDestinations.FILES) folder else "") },
        onImportImages = onImportImages,
        onImportPdf = onImportPdf,
        onTrash = onTrash,
        onSearch = onSearch,
        onBack = onBack,
        onBulkDelete = viewModel::moveManyToTrash,
        onShareSelected = { ids -> viewModel.withFreshPdfs(ids) { docs -> sharePdfs(context, docs) } },
        onDuplicateDocument = viewModel::duplicateDocument,
        onSaveDocumentToDevice = { id, title -> saveTarget = id; savePdfLauncher.launchOrExplain(context, "${fileSafeName(title)}.pdf") },
        trashRetentionDays = viewModel.trashRetentionDays.collectAsStateWithLifecycle().value,
        onShareCombined = { ids ->
            viewModel.combinePdfs(ids) { file -> shareFile(context, file.absolutePath, "application/pdf", file.name) }
        },
        onRenameFolder = viewModel::renameFolder,
        oneSearch = oneSearch,
        listedFolders = listedFolders,
        onCreateFolder = viewModel::createFolder,
        documentsToMove = viewModel::documentsToMove,
        onRenameDocument = viewModel::renameDocument,
        swipeHintDue = remember { mode == ScanProDestinations.FILES && FirstRunHints.isUnseen(context, FirstRunHints.FILES_SWIPE) },
        onSwipeHintSeen = { FirstRunHints.markSeen(context, FirstRunHints.FILES_SWIPE) },
        onTab = onTab,
        onQuickScan = onQuickScan,
        onOpenTools = onOpenTools,
        showTips = homeTips,
        onHideTips = viewModel::hideHomeTips,
        onTipAction = { action ->
            when (action) {
                is TipAction.Camera -> onQuickScan(action.mode)
                TipAction.Tools -> onOpenTools()
                TipAction.Search -> onSearch()
                TipAction.Settings -> onTab(ScanProDestinations.SETTINGS)
            }
        },
        homeBackupCard = homeBackupCard,
        homeUnfinished = homeUnfinished,
        phoneFilesPane = if (mode != ScanProDestinations.FILES) null else {
            { PhoneFilesPane(actions = phoneFileActions, onNotNow = null, inFiles = true) }
        },
        madeWithToolsPane = if (mode != ScanProDestinations.FILES) null else {
            { toolsQuery, openedRequest ->
                MadeWithToolsPane(
                    results = homeToolResults,
                    opened = homeRecentPdfs,
                    actions = toolResultActions,
                    onOpenRecent = { pdf -> onOpenPdfViewer(pdf.uri, pdf.name) },
                    onUseRecentWithTool = homeFileActions.onUseRecentWithTool,
                    onForgetRecent = homeFileActions.onForgetRecent,
                    onClearRecent = homeFileActions.onClearRecent,
                    query = toolsQuery,
                    onOpenTools = onOpenTools,
                    openedRequest = openedRequest
                )
            }
        },
        onOpenCloud = if (mode == ScanProDestinations.FILES) openCloud else null,
        phoneFilesSearch = if (mode != ScanProDestinations.FILES) null else {
            { modifier -> PhoneFilesSearchField(modifier) }
        }
    )
}

@Composable
internal fun LibraryScreen(
    mode: String,
    overview: LibraryOverview,
    items: LazyPagingItems<DocumentSummary>?,
    folder: String,
    favoritesOnly: Boolean,
    sort: LibrarySort,
    onFolderChange: (String) -> Unit,
    lockedFolders: Set<String> = emptySet(),
    hiddenFolders: Set<String> = emptySet(),
    onSetFolderLocked: (String, Boolean) -> Unit = { _, _ -> },
    onUnlockFolder: (String) -> Unit = {},
    onFavoritesOnlyChange: (Boolean) -> Unit,
    trashCount: Int,
    query: String,
    busy: Boolean,
    busyLabel: String?,
    snackbarHostState: SnackbarHostState,
    onQueryChange: (String) -> Unit,
    onOpenDocument: (String) -> Unit,
    onStartScan: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdf: () -> Unit,
    onTrash: () -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onBulkDelete: (Set<String>) -> Boolean,
    savedGrid: Boolean = true,
    onSortChange: (LibrarySort) -> Unit = {},
    /** Tag filter (R35): the chosen tag, blank for none; the tags in use come from [overview]. */
    tag: String = "",
    onTagChange: (String) -> Unit = {},
    /** Sort direction and recent searches (R35). */
    sortAscending: Boolean = sort.defaultAscending,
    onSortAscendingChange: (Boolean) -> Unit = {},
    recentSearches: List<String> = emptyList(),
    onRecordSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    onGridChange: (Boolean) -> Unit = {},
    onStop: () -> Unit = {},
    /** False while the running work cannot be stopped (a scan being saved): the banner shows without Stop. */
    canStop: Boolean = true,
    onMoveToFolder: (Set<String>, String) -> Unit = { _, _ -> },
    onSetFavorite: (Set<String>, Boolean) -> Unit = { _, _ -> },
    /** Loads a whole document (with its text) for Export expenses (W8-A); the list rows may carry no text. */
    loadForExport: suspend (String) -> com.example.scanpro.model.ScanDocument? = { null },
    onDeleteFolder: (String) -> Unit = {},
    folderExists: suspend (String) -> Boolean = { false },
    /** The ids among those given that are still in the library; the default keeps every one (previews). */
    existingIds: suspend (Set<String>) -> Set<String> = { it },
    /** Files: every document the list holds, in its order, for Select all ([items] has only the pages loaded so far); null: what is loaded. */
    allListed: (suspend () -> List<DocumentSummary>)? = null,
    onShareSelected: (Set<String>) -> Unit,
    /** The card sheet's Duplicate and Save to device; null hides the row. */
    onDuplicateDocument: ((String) -> Unit)? = null,
    onSaveDocumentToDevice: ((id: String, title: String) -> Unit)? = null,
    trashRetentionDays: Int = 30,
    /** Shares the selection as one combined PDF, in selection order. */
    onShareCombined: (List<String>) -> Unit = {},
    onRenameFolder: (String, String) -> Unit,
    onRenameDocument: (id: String, title: String) -> Unit = { _, _ -> },
    onTab: (String) -> Unit,
    onQuickScan: (String) -> Unit = {},
    onOpenTools: () -> Unit = {},
    keptScanCount: Int = 0,
    keptScanPreview: KeptPreview? = null,
    onKeptScans: () -> Unit = {},
    showTips: Boolean = false,
    onHideTips: () -> Unit = {},
    onTipAction: (TipAction) -> Unit = {},
    recentPdfs: List<RecentPdf> = emptyList(),
    toolResults: List<ToolResultFile> = emptyList(),
    onOpenPdfViewer: (Uri, String) -> Unit = { _, _ -> },
    /** Home's file cards: their long-press menus and where See all for results goes; null leaves the cards as plain links. */
    homeFileActions: HomeFileActions? = null,
    /** Home: the one-time backup card (U23), null while it is not due. */
    homeBackupCard: (@Composable () -> Unit)? = null,
    homeUnfinished: (@Composable () -> Unit)? = null,
    /** Files, On this phone tab: its search field, shown in the top bar beside the title. */
    phoneFilesSearch: (@Composable (Modifier) -> Unit)? = null,
    /** Files > My documents: the access card, until granted or closed. */
    filesAccessCard: (@Composable () -> Unit)? = null,
    /** Files > On this phone (sideload builds). Null leaves that segment out. */
    phoneFilesPane: (@Composable () -> Unit)? = null,
    /** Files > Made with tools: the tools' results, given the top bar search text and how many times the Opened list was asked for. Null leaves the segment out. */
    madeWithToolsPane: (@Composable (query: String, openedRequest: Int) -> Unit)? = null,
    /** The phone's own picker, for a file in Google Drive, Dropbox or any other storage app: the ⋮ menu's "Cloud drives and other apps". */
    onOpenCloud: (() -> Unit)? = null,
    /** Folders made with "New folder" that may hold no document yet (W4-A); shown beside the folders the documents carry. */
    listedFolders: List<String> = emptyList(),
    onCreateFolder: (String) -> Unit = {},
    /** The documents "Move documents here" offers for the folder given (read off the main thread by the caller). */
    documentsToMove: suspend (folder: String) -> List<DocumentSummary> = { emptyList() },
    /** Search: the sections' results, the Type and Date filters and what a tap on a file does (W5-A); null shows no results. */
    oneSearch: OneSearchUi? = null,
    /** The once-ever line above the list that says rows can be swiped; [onSwipeHintSeen] is called when it has been shown. */
    swipeHintDue: Boolean = false,
    onSwipeHintSeen: () -> Unit = {}
) {
    val isHome = mode == ScanProDestinations.HOME
    val isSearch = mode == ScanProDestinations.SEARCH
    // Files has three segments under one top bar (UX round 3, U27): Scans, Made with tools and On this phone (in every
    // build: without All files access, On this phone asks for it first). Each has the same control row; Made with tools and On this phone
    // search by name from a pill in the bar, Scans from the Search screen.
    val segments = remember(madeWithToolsPane != null, phoneFilesPane != null) {
        listOfNotNull(FilesSegment.SCANS, FilesSegment.TOOLS.takeIf { madeWithToolsPane != null }, FilesSegment.PHONE.takeIf { phoneFilesPane != null })
    }
    var segmentName by rememberSaveable { mutableStateOf(FilesSegment.SCANS.name) }
    val segment = FilesSegment.valueOf(segmentName).takeIf { it in segments && mode == ScanProDestinations.FILES } ?: FilesSegment.SCANS
    var toolsQuery by rememberSaveable { mutableStateOf("") }
    var toolsOpenedRequests by rememberSaveable { mutableIntStateOf(0) }
    // Files keeps the saved layout; Search is always a list. The saved sort orders both.
    val gridMode = mode == ScanProDestinations.FILES && savedGrid
    var moveToFolderOpen by rememberSaveable { mutableStateOf(false) }
    // The document whose card ⋮ asked to move it; null when no such dialog is open.
    var movingDocument by rememberSaveable { mutableStateOf<String?>(null) }
    // The document whose card ⋮ asked to rename it (id to current title); null when the dialog is closed.
    var renamingDocument by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    // The name is edited in place on the document's own row or tile; the checks are the rename dialog's.
    fun finishRename(name: String?) {
        val (id, title) = renamingDocument ?: return
        renamingDocument = null
        val clean = name?.trim()?.takeWhole(120).orEmpty()
        if (clean.isNotEmpty() && clean != title) onRenameDocument(id, clean)
    }
    // Receipts to a spreadsheet (W8-A). Created here, not in the selection bar or its menu: both leave the screen while the
    // export still runs, and would cancel it.
    val expenses = rememberExpenseExporter(loadForExport)
    var swipeHintShown by rememberSaveable { mutableStateOf(swipeHintDue) }
    // The folder it asks about, not just that it asks: Files can show another folder by the time it is answered (F885).
    var removingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var renameMergeTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var renameFolderSource by rememberSaveable { mutableStateOf<String?>(null) }
    var lockFolderOpen by rememberSaveable { mutableStateOf<String?>(null) }
    val deviceUnlock = LocalDeviceUnlock.current
    val fileDrag = remember { FileDragState() }
    // Every move from Files (the Move menu, the selection's Move, "Move here" and a drag) goes this way: a closed locked
    // folder takes nothing until the phone's own unlock; when that is refused, nothing moves and the selection stays.
    val moveInto: (Set<String>, String, () -> Unit) -> Unit = { ids, target, onMoved ->
        moveAfterUnlock(target, hiddenFolders, deviceUnlock, onUnlockFolder) { onMoveToFolder(ids, target); onMoved() }
    }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    // A very large selection is not saved: at about 80 bytes an id it would be too much for the system's saved state, and
    // the app would close when left. It is then lost on a rotation.
    val selected = rememberSaveable(saver = listSaver(save = { if (it.size <= MAX_SAVED_SELECTION) it.toList() else emptyList() }, restore = { mutableStateListOf(*it.toTypedArray()) })) { mutableStateListOf<String>() }
    // F1029: Select at the top of Files starts selecting before anything is ticked. Once something is, [selected] alone says so,
    // and an emptied selection ends selecting as it always did.
    var startedSelecting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(selected.isNotEmpty()) { if (selected.isNotEmpty()) startedSelecting = false }
    val selecting = selected.isNotEmpty() || startedSelecting
    fun endSelecting() { selected.clear(); startedSelecting = false }
    if (mode == ScanProDestinations.FILES) {
        // Home's See all, the Files menu and the tiles ask for a segment before they open Files, or while it is open.
        LaunchedEffect(Unit) {
            FilesSegmentRequest.pending.collect { request ->
                if (request != null) {
                    // A request that arrives while documents are selected ends the selection first: the segment buttons are
                    // disabled then, and the selection would otherwise be left behind on a list that is no longer shown.
                    if (segmentName != request.segment.name) endSelecting()
                    segmentName = request.segment.name
                    if (request.openedList) toolsOpenedRequests++
                    FilesSegmentRequest.pending.value = null
                }
            }
        }
    }
    // One entry per folder whatever the case of its name: the folders the documents carry, the ones made empty with "New
    // folder" (stored list), and the ones just made on this screen (the stored list catches up a moment later).
    var justCreated by rememberSaveable { mutableStateOf(listOf<String>()) }
    LaunchedEffect(listedFolders) {
        if (justCreated.isNotEmpty()) justCreated = justCreated.filterNot { c -> listedFolders.any { it.equals(c, ignoreCase = true) } }
    }
    val folders = remember(overview.folders, listedFolders, justCreated) { mergeFolderNames(overview.folders, listedFolders, justCreated) }
    var newFolderOpen by rememberSaveable { mutableStateOf(false) }
    var moveHereOpen by rememberSaveable { mutableStateOf(false) }
    val inFolder = mode == ScanProDestinations.FILES && segment == FilesSegment.SCANS && folder.isNotBlank()

    // A folder filter whose folder no longer exists (renamed, or its documents trashed) would hide
    // everything with no chip left to clear it.
    // Only on Files, and only once documents have loaded: an empty overview just after launch doesn't
    // mean the folder is gone.
    LaunchedEffect(folders) {
        if (mode == ScanProDestinations.FILES && overview.documentCount > 0 && folder.isNotBlank() &&
            folders.none { it.equals(folder, ignoreCase = true) }
        ) onFolderChange("")
    }

    // The documents on screen: Home's recents, or the pages of the list loaded so far. On Files, Select all asks for the
    // rest of the list (allListed) when not every page is loaded.
    val visible: List<DocumentSummary> = if (isHome) overview.recent else if (isSearch) oneSearch?.state?.results?.scans.orEmpty() else items?.itemSnapshotList?.items.orEmpty()
    // What Select all picks at once: on Search only the scans listed, not the ones still behind Show all.
    val searchExpanded = rememberExpandedSections()
    val selectable = if (isSearch && oneSearch != null) oneSearch.state.results.listedScans(searchExpanded) else visible

    // Home's selection is limited to the documents it shows.
    val homeIds = remember(overview) { overview.recent.mapTo(HashSet()) { it.id } }
    LaunchedEffect(homeIds) {
        if (isHome) selected.removeAll { it !in homeIds }
    }
    // On Search the selection holds only scans that are listed: one that slips behind Show all (a new hit sorts above it,
    // Show fewer), or was picked from the old results while new ones were on their way, leaves it, so Share, Move and
    // Delete never act on it unseen. Not while there are no results yet (coming back to the app starts the search again).
    val searchDone = isSearch && oneSearch?.state?.active == true
    val listedIds = if (searchDone) selectable.map { it.id } else emptyList()
    LaunchedEffect(searchDone, listedIds) {
        if (searchDone) selected.removeAll { it !in listedIds }
    }
    // A selected document deleted elsewhere (the recycle bin emptied, a delete from its own screen) must not stay selected:
    // the title would count it and the bulk actions would hit a document that is gone. Home is pruned above; here the
    // library is asked, because the loaded pages can leave a far-off document out without it being gone. Only ids that
    // were selected when asked are removed, so a document selected meanwhile is not.
    LaunchedEffect(overview.revision) {
        if (selected.isNotEmpty()) {
            val asked = selected.toSet()
            val alive = existingIds(asked)
            selected.removeAll { it in asked && it !in alive }
        }
    }
    // A locked folder closing again (the app was left past the timeout) hides its documents, but a selection made
    // while it was open kept them: the title counted them and Share or Move to folder acted on them with no unlock.
    var lastHidden by remember { mutableStateOf(hiddenFolders) }
    LaunchedEffect(hiddenFolders) {
        if (!lastHidden.containsAll(hiddenFolders)) endSelecting()
        lastHidden = hiddenFolders
    }
    // A new folder, favourites filter, search or search filter (type, date) shows different documents, so a selection made before it would
    // act on items no longer on screen. The last filters are saved with the selection, so a rotation keeps it.
    // (A new sort only reorders the same documents, and the saved sort loads asynchronously.)
    val filterKey = "$folder|$favoritesOnly|$tag|$query|${oneSearch?.type}|${oneSearch?.date}"
    var selectionFilterKey by rememberSaveable { mutableStateOf(filterKey) }
    LaunchedEffect(filterKey) {
        if (selectionFilterKey != filterKey) {
            endSelecting()
            selectionFilterKey = filterKey
        }
    }

    val haptic = LocalHapticFeedback.current
    fun toggleSelection(id: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (id in selected) selected.remove(id) else selected.add(id)
    }

    // While a name is edited in place, a tap on another row only ends the edit (cancelled, as leaving the field is), and
    // no other row can be swiped or opens its menu; the row being renamed ignores taps beside its field. Any other tap
    // outside the field (empty space, a date header, a button of the bar) ends it too: [endInlineRenameOnTapOutside].
    val renamingId = renamingDocument?.first?.takeIf { !selecting }
    fun openOrToggle(id: String) {
        when {
            renamingId == id -> Unit
            renamingId != null -> finishRename(null)
            selecting -> toggleSelection(id)
            else -> onOpenDocument(id)
        }
    }
    fun holdRow(id: String) = if (renamingId != null) finishRename(null) else toggleSelection(id)

    fun cardMenu(doc: DocumentSummary) = DocumentCardMenu(
        onRename = { renamingDocument = doc.id to doc.title },
        onShare = { onShareSelected(setOf(doc.id)) },
        onMoveToFolder = { movingDocument = doc.id },
        onToggleFavourite = { onSetFavorite(setOf(doc.id), !doc.isFavorite) },
        onMoveToRecycleBin = { onBulkDelete(setOf(doc.id)) },
        onOpen = { onOpenDocument(doc.id) },
        onSelect = { toggleSelection(doc.id) },
        onDuplicate = onDuplicateDocument?.let { f -> { f(doc.id) } },
        onSaveToDevice = onSaveDocumentToDevice?.let { f -> { f(doc.id, doc.title) } },
        retentionDays = trashRetentionDays
    )

    // Made with tools: back clears its search first (On this phone does the same in its own pane).
    BackHandler(enabled = mode == ScanProDestinations.FILES && segment == FilesSegment.TOOLS && toolsQuery.isNotEmpty()) { toolsQuery = "" }
    // Files tapped again at its top: the whole list from the start, as on a new visit. The sort and the layout stay.
    OnTabTappedAgain {
        val away = mode == ScanProDestinations.FILES &&
            (segment != FilesSegment.SCANS || folder.isNotBlank() || favoritesOnly || tag.isNotBlank() || selecting || toolsQuery.isNotEmpty())
        if (away) {
            segmentName = FilesSegment.SCANS.name
            toolsQuery = ""
            endSelecting()
            onFolderChange(""); onFavoritesOnlyChange(false); onTagChange("")
        }
        away
    }
    // Standard selection mode: system back leaves selection before leaving the screen.
    BackHandler(enabled = selecting) { endSelecting() }
    // Inside a folder, back goes up to all the documents before it leaves Files (the selection above ends first).
    BackHandler(enabled = inFolder && !selecting) { onFolderChange("") }

    val searchFocus = remember { FocusRequester() }
    if (isSearch) {
        LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
    }

    // Select all on Files takes the whole list, read from the library when pages are still to load. A changed library or
    // filter makes the list read before out of date; a changed filter or an ended selection also drops a read still running.
    val allLoaded = allListed == null || items?.loadState?.run { prepend.endOfPaginationReached && append.endOfPaginationReached } == true
    var wholeList by remember(filterKey, hiddenFolders, overview.revision) { mutableStateOf<List<DocumentSummary>?>(null) }
    var readingWholeList by remember(filterKey, hiddenFolders, selecting) { mutableStateOf(false) }
    LaunchedEffect(readingWholeList, overview.revision) {
        if (readingWholeList && allListed != null) {
            val all = allListed()
            if (selecting) {
                wholeList = all
                // The ones already picked keep their place; the rest follow in the list's order.
                val picked = selected.toHashSet()
                selected.addAll(all.map { it.id }.filter { it !in picked })
            }
            readingWholeList = false
        }
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    LaunchedEffect(mode) {
        if (mode == ScanProDestinations.HOME) {
            scrollBehavior.state.contentOffset = 0f
        }
    }
    val topBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
            .endInlineRenameOnTapOutside(editing = renamingId != null) { finishRename(null) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
          // Focus order (R277): the bar is read before the list and the bottom bar, as it is drawn.
          Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f }) {
            // Home's title is the greeting, so the banner carries the task's words there; the other titles show them.
            TopBarWithProgress(busy, onStop = onStop, status = if (isHome) busyLabel else null, canStop = canStop) {
                TopAppBar(
                    colors = topBarColors,
                    scrollBehavior = scrollBehavior,
                    // Files and Search: a lower bar, so the list starts higher (owner, 2026-11-19: "a lot of gap").
                    expandedHeight = if (isHome) TopAppBarDefaults.TopAppBarExpandedHeight else 56.dp,
                    title = {
                        when {
                            selecting -> TitleWithStatus(pluralStringResource(R.plurals.lib_title_selected_count, selected.size, selected.size), if (busy) busyLabel else null)
                            isHome -> Row(verticalAlignment = Alignment.CenterVertically) {
                                // The mark's scan line sweeps once per launch and after each new document; the count is
                                // only passed once the library has loaded, so the first load is not taken for a new scan.
                                BrandLockup(
                                    subtitle = stringResource(greetingRes()),
                                    sweep = true,
                                    documentCount = overview.documentCount.takeIf { overview.revision > 0L }
                                )
                                // Fixed height, the whole of the 64 dp bar (was 52 dp: the scenes are drawn in proportion to their height, so
                                // this makes them about 23% bigger); it takes the width the name and the menu leave.
                                HeaderSceneStrip(Modifier.weight(1f).padding(start = 2.dp).height(HOME_SCENE_STRIP_HEIGHT).testTag(HOME_SCENE_STRIP_TAG))
                            }
                            isSearch -> Text(stringResource(R.string.common_search), style = MaterialTheme.typography.titleLarge.cappedFontScale(), modifier = Modifier.semantics { heading() })
                            // Never taller than the bar (F294): the On this phone search beside the title once stretched it to
                            // the whole screen on a phone.
                            else -> Row(Modifier.requiredHeightIn(max = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                                TitleWithStatus(
                                    // Inside a folder the bar names it (W4-A).
                                    if (inFolder) folder else stringResource(R.string.lib_title_files),
                                    // The count moved to the control row under the segments (UX round 3).
                                    if (busy) busyLabel else null
                                )
                                // Made with tools and On this phone: the search sits here, in the free space beside the title
                                // (a 44 dp pill, never taller than the bar: F294).
                                val pillModifier = Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)
                                when (segment) {
                                    FilesSegment.PHONE -> phoneFilesSearch?.invoke(pillModifier)
                                    FilesSegment.TOOLS -> FilesSearchPill(toolsQuery, { toolsQuery = it }, stringResource(R.string.phone_pdfs_search_hint), pillModifier)
                                    FilesSegment.SCANS -> Unit
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        if (selecting) {
                            IconButton(onClick = { endSelecting() }) {
                                Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.lib_cd_clear_selection))
                            }
                        } else if (inFolder) {
                            IconButton(onClick = { onFolderChange("") }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.r4f_folder_back_cd))
                            }
                        } else if (isSearch) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.common_back))
                            }
                        }
                    },
                    actions = {
                        if (selecting) {
                            // Only the count, the way out and Select all stay up here; what can be done with the
                            // selection is in the bar at the bottom, where a thumb reaches it (UX audit 2026-12-19, item 3).
                            val whole = if (allLoaded) selectable else wholeList
                            val picked = selected.toHashSet()
                            val allSelected = whole != null && whole.all { it.id in picked }
                            SelectAllButton(
                                allSelected = allSelected,
                                count = whole?.size,
                                onClick = {
                                    when {
                                        allSelected -> endSelecting()
                                        whole == null -> readingWholeList = true
                                        else -> selected.addAll(whole.map { it.id }.filter { it !in picked })
                                    }
                                }
                            )
                        } else {
                            if (!isSearch && !isHome && segment == FilesSegment.SCANS) {
                                if (selectable.isNotEmpty()) SelectButton { finishRename(null); startedSelecting = true }
                                IconButton(onClick = onSearch) {
                                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.common_search))
                                }
                            }
                            // Search results are ordered by the saved sort, so the Search screen keeps the sort button here; on Files it is in the control row.
                            if (isSearch) Box {
                                // The icon alone does not say which order is on: TalkBack reads it as the button's state.
                                val sortState = stringResource(sort.label) + ", " + stringResource(if (sortAscending) sort.ascendingLabel else sort.descendingLabel)
                                IconButton(onClick = { sortMenuOpen = true }, modifier = Modifier.semantics { stateDescription = sortState }) {
                                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = stringResource(R.string.lib_cd_sort))
                                }
                                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                    LibrarySort.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(option.label)) },
                                            trailingIcon = { if (sort == option) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.lib_cd_selected)) },
                                            onClick = {
                                                onSortChange(option)
                                                sortMenuOpen = false
                                            }
                                        )
                                    }
                                    HorizontalDivider()
                                    // The direction, in the key's own words: Newest / Oldest first, A to Z / Z to A, Largest / Smallest first.
                                    listOf(true to sort.ascendingLabel, false to sort.descendingLabel).forEach { (asc, label) ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(label)) },
                                            trailingIcon = { if (sortAscending == asc) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.lib_cd_selected)) },
                                            onClick = {
                                                onSortAscendingChange(asc)
                                                sortMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                            if (!isSearch) Box {
                                IconButton(onClick = { moreMenuOpen = true }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.lib_cd_more_options))
                                }
                                DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.lib_menu_import_photos)) },
                                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                        enabled = !busy,
                                        onClick = { moreMenuOpen = false; onImportImages() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.lib_menu_import_pdf)) },
                                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                                        enabled = !busy,
                                        onClick = { moreMenuOpen = false; onImportPdf() }
                                    )
                                    // Cloud drives and other apps: the phone's own picker (UX round 3: it left the storage tiles).
                                    if (mode == ScanProDestinations.FILES && onOpenCloud != null) DropdownMenuItem(
                                        text = { Text(stringResource(R.string.phone_files_cloud_title)) },
                                        leadingIcon = { Icon(Icons.Rounded.Cloud, contentDescription = null) },
                                        onClick = { moreMenuOpen = false; onOpenCloud() }
                                    )
                                    if (mode == ScanProDestinations.FILES && folder.isNotBlank()) {
                                        val folderLocked = FolderLock.key(folder) in lockedFolders
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.lib_menu_rename_folder)) },
                                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                            // A locked folder can be renamed or removed only after the phone's unlock, like removing its lock.
                                            onClick = { moreMenuOpen = false; val name = folder; if (folderLocked) deviceUnlock { renameFolderSource = name } else renameFolderSource = name }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(if (folderLocked) R.string.lib_menu_unlock_folder else R.string.lib_menu_lock_folder)) },
                                            leadingIcon = { Icon(if (folderLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null) },
                                            onClick = {
                                                moreMenuOpen = false
                                                val name = folder
                                                // Removing a lock needs the phone's unlock too; adding one does not.
                                                if (folderLocked) deviceUnlock { onSetFolderLocked(name, false) } else lockFolderOpen = name
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.lib_menu_remove_folder)) },
                                            leadingIcon = { Icon(Icons.Rounded.FolderDelete, contentDescription = null) },
                                            enabled = !busy,
                                            onClick = { moreMenuOpen = false; val name = folder; if (folderLocked) deviceUnlock { removingFolder = name } else removingFolder = name }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (trashCount > 0) stringResource(R.string.lib_menu_recycle_bin_count, trashCount) else stringResource(R.string.lib_menu_recycle_bin)) },
                                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                        onClick = { moreMenuOpen = false; onTrash() }
                                    )
                                }
                            }
                        }
                    }
                )
            }
          }
        },
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = if (!isSearch && !selecting) ScanButtonRaise else 0.dp)) },
        bottomBar = {
            // While documents are selected the actions take the place of the tabs (also on Search, which has no tabs).
            if (selecting) FilesSelectionBar(
                count = selected.size,
                busy = busy,
                anyUnstarred = run {
                    // Selected documents that have not been read count as unstarred, so the action stars them.
                    val loadedFavorites = (visible + wholeList.orEmpty()).filter { it.isFavorite }.mapTo(HashSet()) { it.id }
                    selected.any { it !in loadedFavorites }
                },
                onShareSeparate = { onShareSelected(selected.toSet()) },
                onShareCombined = { onShareCombined(selected.toList()) },
                onMove = { moveToFolderOpen = true },
                // The selection stays if the app was busy and nothing moved. The message offers Undo.
                onDelete = { if (onBulkDelete(selected.toSet())) selected.clear() },
                onSetFavorite = { star -> onSetFavorite(selected.toSet(), star); selected.clear() },
                exportMenuItem = { close -> ExportExpensesMenuItem(expenses, selected.toSet(), enabled = !busy, onClick = close) }
            )
            else if (!isSearch) ScanProBottomBar(selectedRoute = mode, onTab = onTab, onScan = onStartScan)
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (isHome) {
                HomeDashboard(
                    overview = overview,
                    trashCount = trashCount,
                    keptScanCount = keptScanCount,
                    keptScanPreview = keptScanPreview,
                    onKeptScans = onKeptScans,
                    busy = busy,
                    selected = selected,
                    onStartScan = onStartScan,
                    onImportImages = onImportImages,
                    onImportPdf = onImportPdf,
                    onQuickScan = onQuickScan,
                    onOpenTools = onOpenTools,
                    onSearch = onSearch,
                    onSeeAll = { onTab(ScanProDestinations.FILES) },
                    onOpenDocument = ::openOrToggle,
                    onToggleSelection = ::holdRow,
                    showTips = showTips,
                    onHideTips = onHideTips,
                    onTipAction = onTipAction,
                    recentPdfs = recentPdfs,
                    toolResults = toolResults,
                    onOpenPdfViewer = onOpenPdfViewer,
                    fileActions = homeFileActions,
                    scanMenu = ::cardMenu,
                    renamingId = renamingId,
                    onRenameDone = ::finishRename,
                    backupCard = homeBackupCard,
                    unfinishedRow = homeUnfinished
                )
            } else {
                Column(Modifier.fillMaxSize().centredWidth(1100.dp)) {
                    // Files: ScanPro's own documents, or every file on the phone (F168).
                    // Kept while selecting, only disabled (2026-11-18): hiding it moved the list 48dp up under the finger
                    // that had just long-pressed a document.
                    if (segments.size > 1) {
                        FilesSegmentRow(segments = segments, selected = segment, enabled = !selecting, onSelect = { segmentName = it.name })
                    }
                    if (segment == FilesSegment.PHONE && !selecting) {
                        phoneFilesPane?.invoke()
                        return@Column
                    }
                    if (segment == FilesSegment.TOOLS) {
                        madeWithToolsPane?.invoke(toolsQuery, toolsOpenedRequests)
                        return@Column
                    }
                    if (isSearch) {
                        SearchField(
                            query = query,
                            onQueryChange = onQueryChange,
                            onSubmit = onRecordSearch,
                            focusRequester = searchFocus,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                        // Recent searches while the field is empty (R35): one tap searches again.
                        if (query.isBlank() && recentSearches.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.lib_recent_searches), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                TextButton(onClick = onClearRecentSearches) { Text(stringResource(R.string.lib_recent_searches_clear)) }
                            }
                            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                recentSearches.forEach { term ->
                                    AssistChip(onClick = { onQueryChange(term); onRecordSearch(term) }, label = { Text(term, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                }
                            }
                        }
                    }

                    // The All files access ask lives in On this phone only (UX round 3, U27): no card here.

                    // Folder/favourite filters only earn their space once there is something to filter.
                    var tagSheetOpen by rememberSaveable { mutableStateOf(false) }
                    if (!isSearch && overview.documentCount > 0 && (overview.favoriteCount > 0 || favoritesOnly || overview.tags.isNotEmpty() || tag.isNotBlank())) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                LibraryChip(selected = folder.isBlank() && !favoritesOnly && tag.isBlank(), label = stringResource(R.string.lib_filter_all)) { onFolderChange(""); onFavoritesOnlyChange(false); onTagChange("") }
                            }
                            if (overview.tags.isNotEmpty() || tag.isNotBlank()) item {
                                // One Tags chip; it names the tag while one is chosen and opens the sheet to change it.
                                LibraryChip(
                                    selected = tag.isNotBlank(),
                                    label = tag.ifBlank { stringResource(R.string.lib_filter_tags) },
                                    icon = Icons.Rounded.Tag
                                ) { tagSheetOpen = true }
                            }
                            item {
                                LibraryChip(
                                    selected = favoritesOnly,
                                    label = stringResource(R.string.lib_filter_favorites),
                                    icon = if (favoritesOnly) Icons.Rounded.Star else Icons.Outlined.StarOutline
                                ) { onFavoritesOnlyChange(!favoritesOnly) }
                            }
                        }
                    }

                    if (tagSheetOpen) {
                        TagFilterSheet(
                            tags = overview.tags,
                            selected = tag,
                            onSelect = { onTagChange(it); tagSheetOpen = false },
                            onDismiss = { tagSheetOpen = false }
                        )
                    }

                    // Search (W5-A): Type, Folder and Date chips, then the hits in sections; nothing below is the Files list.
                    if (isSearch) {
                        val ui = oneSearch ?: remember { OneSearchUi(OneSearchState()) }
                        SearchFilterRow(
                            ui = ui, folder = folder, folders = folders, lockedFolders = lockedFolders, hiddenFolders = hiddenFolders,
                            onFolderChange = onFolderChange, onUnlockFolder = onUnlockFolder, deviceUnlock = deviceUnlock,
                            tag = tag, hasTags = overview.tags.isNotEmpty(), onOpenTags = { tagSheetOpen = true },
                            favoritesOnly = favoritesOnly, onFavoritesOnlyChange = onFavoritesOnlyChange
                        )
                        val found = ui.state.results
                        // The words typed have not been searched yet (the pause after the last letter, then the search
                        // itself, off the main thread) and there are no hits of the words before to keep showing. What was
                        // there stays until the search itself has taken 150 ms, so a fast one never flashes an outline.
                        val searchPending = query.isNotBlank() && ui.state.query != query && (!ui.state.active || found.isEmpty)
                        val searchOutline = rememberOutlineVisible(searchPending, delayMs = SEARCH_PAUSE_MS + OUTLINE_DELAY_MS)
                        when {
                            // The outline of the result rows, clipped to the list's slot.
                            searchPending && searchOutline -> Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().padding(horizontal = 16.dp, vertical = 4.dp)) {
                                LoadingOutline(loading = true, delayed = false, modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true).testTag(SEARCH_LOADING_TAG)) {
                                    ListOutline(rows = 6, spacing = 10.dp)
                                }
                            }
                            // Nothing typed and no filter: the recent searches above (or a line saying what is searched),
                            // then four suggested tools.
                            !ui.state.active -> SearchStartPane(ui, showHint = recentSearches.isEmpty(), modifier = Modifier.weight(1f))
                            // Found nothing (and the phone's files are not still being listed): the way on, not a dead end.
                            found.isEmpty && found.phoneSearch != PhoneSearch.LOOKING -> EmptyLibrary(
                                query = ui.state.query, favoritesOnly = favoritesOnly, folder = "", tag = tag, busy = busy,
                                onStartScan = onStartScan, onImportImages = onImportImages, onImportPdf = onImportPdf,
                                onClearFilters = {
                                    onQueryChange(""); onFavoritesOnlyChange(false); onTagChange(""); onFolderChange("")
                                    ui.onTypeChange(SearchType.ANY); ui.onDateChange(SearchDate.ANY)
                                },
                                browsing = ui.type != SearchType.ANY || ui.date != SearchDate.ANY || folder.isNotBlank(),
                                scansStillReading = ui.state.scansStillReading,
                                // Offered while that part was not searched (no access yet) and the phone can list its files.
                                onSearchOnPhone = if (ui.phoneOffered && found.phoneSearch == PhoneSearch.NOT_SEARCHED) ui.onSearchOnPhone else null,
                                // Offered while the Type filter keeps the scans (and the words inside them) out.
                                onSearchInsideScans = if (ui.state.query.isNotBlank() && !OneSearch.scansMatchType(ui.type)) { { ui.onTypeChange(SearchType.ANY) } } else null
                            )
                            else -> OneSearchResultsList(
                                ui, folder = folder, cardMenu = ::cardMenu, onOpenDocument = onOpenDocument, selected = selected, onToggleSelection = ::toggleSelection,
                                renamingId = renamingId, onRenameDone = ::finishRename, expanded = searchExpanded
                            )
                        }
                        return@Column
                    }

                    val list = items
                    val loading = list == null || list.loadState.refresh is LoadState.Loading
                    // The folders block heads the Scans list while nothing filters it (W4-A); a closed locked folder keeps its lock.
                    val folderTilesShown = mode == ScanProDestinations.FILES && segment == FilesSegment.SCANS && folder.isBlank() &&
                        query.isBlank() && !favoritesOnly && tag.isBlank()
                    val folderTiles = if (folderTilesShown) remember(folders, overview.facets, lockedFolders, hiddenFolders) {
                        buildFolderTiles(folders, overview.facets, lockedFolders, hiddenFolders)
                    } else emptyList()
                    val openFolderTile: (FolderTile) -> Unit = { tile ->
                        // A closed locked folder opens only after the phone's own unlock.
                        if (tile.closed) deviceUnlock { onUnlockFolder(tile.name); onFolderChange(tile.name) } else onFolderChange(tile.name)
                    }
                    // A file (or the selection) held and dragged onto a folder is moved there by the same call as Move,
                    // with its message and Undo. A closed locked folder asks for the phone's unlock first, as opening it does.
                    val dropView = LocalView.current
                    val dropHaptics = rememberAppHaptics()
                    val dropCancelled = stringResource(R.string.files_drag_cancelled)
                    fileDrag.onStart = { id ->
                        if (selecting) { if (id !in selected) selected.add(id); selected.size } else 1
                    }
                    fileDrag.onDrop = { id, target ->
                        val ids = if (selecting) (selected.toSet() + id) else setOf(id)
                        dropHaptics.confirm()
                        moveInto(ids, target) { selected.clear() }
                    }
                    fileDrag.onCancel = { @Suppress("DEPRECATION") dropView.announceForAccessibility(dropCancelled) }
                    val dropFolder = fileDrag.hovered
                    LaunchedEffect(dropFolder) { if (dropFolder != null) dropHaptics.drag() }
                    val listState = rememberLazyListState()
                    val gridState = rememberLazyGridState()
                    TopOnTabTap(listState)
                    TopOnTabTap(gridState)
                    val dragOn = folderTilesShown && folderTiles.isNotEmpty() && !busy
                    if (inFolder) {
                        InFolderLine(folder, locked = FolderLock.key(folder) in lockedFolders, modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 2.dp))
                    }
                    // The one control row (count, sort, list/grid), the same in every Files segment.
                    if (mode == ScanProDestinations.FILES && overview.documentCount > 0) {
                        val shownCount = when {
                            folder.isNotBlank() || tag.isNotBlank() || query.isNotBlank() -> null
                            favoritesOnly -> overview.favoriteCount
                            else -> overview.documentCount
                        }
                        FilesControlRow(
                            count = shownCount?.let { pluralStringResource(R.plurals.lib_document_count, it, it) },
                            sortButton = { LibrarySortButton(sort, sortAscending, onSortChange, onSortAscendingChange) },
                            grid = gridMode,
                            onGridChange = onGridChange,
                            modifier = Modifier.padding(start = 20.dp, end = 8.dp)
                        )
                    }
                    // Date headers while the list is ordered by date (UX round 3): Today, Yesterday, This week, ...
                    val headersOn = mode == ScanProDestinations.FILES && query.isBlank() && (sort == LibrarySort.UPDATED || sort == LibrarySort.CREATED)
                    val snapshot = list?.itemSnapshotList
                    val entries = remember(snapshot, headersOn, sort) {
                        val docs = snapshot?.items.orEmpty()
                        datedEntries(docs.map { if (sort == LibrarySort.CREATED) it.createdAt else it.updatedAt }, headersOn, System.currentTimeMillis())
                    }
                    CompositionLocalProvider(LocalFileDrag provides fileDrag.takeIf { dragOn }) {
                    when {
                        // First page on its way: no "empty" message that would flash.
                        list == null || (list.itemCount == 0 && loading) -> BoxWithConstraints(
                            Modifier.weight(1f).fillMaxWidth().testTag(LIBRARY_LOADING_TAG).clipToBounds().padding(start = 16.dp, end = 16.dp, top = 6.dp)
                        ) {
                            // The outline of the list or grid about to show, in its real row and card sizes, clipped to
                            // the list's slot: no spinner, and nothing at all for a first page that takes under 150 ms.
                            val columns = documentGridColumns(maxWidth, LocalDensity.current.fontScale)
                            LoadingOutline(loading = true, modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true).testTag(LIBRARY_FIRST_LOAD_TAG)) {
                                if (gridMode) GridOutline(columns = columns, cells = columns * 3, pictureHeight = maxWidth / columns * 1.1f)
                                else ListOutline(rows = 7, rowHeight = 90.dp, spacing = 12.dp, thumbWidth = 50.dp, thumbHeight = 66.dp)
                            }
                        }
                        list.itemCount == 0 -> Column(Modifier.weight(1f).fillMaxWidth()) {
                            // With no document yet the folders block (and its New folder) still shows: a folder can be made first.
                            if (folderTilesShown) FolderTilesSection(
                                folderTiles, onOpen = openFolderTile, onNewFolder = { newFolderOpen = true },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                EmptyLibrary(
                                    query = query,
                                    favoritesOnly = favoritesOnly,
                                    folder = folder,
                                    tag = tag,
                                    busy = busy,
                                    onStartScan = onStartScan,
                                    onImportImages = onImportImages,
                                    onImportPdf = onImportPdf,
                                    onClearFilters = { onQueryChange(""); onFavoritesOnlyChange(false); onTagChange("") },
                                    onMoveHere = if (inFolder) { { moveHereOpen = true } } else null
                                )
                            }
                        }
                        // As many columns as fit cards wide enough for a name at this text size (fewer at a large one):
                        // counted here, so a card knows when it is alone in its row. The box has the list's bounded slot.
                        gridMode -> BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val columns = documentGridColumns(maxWidth - 32.dp, LocalDensity.current.fontScale)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                state = gridState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (folderTilesShown) item(key = "folder_tiles", span = { GridItemSpan(maxLineSpan) }, contentType = "folder_tiles") {
                                    FolderTilesSection(folderTiles, onOpen = openFolderTile, onNewFolder = { newFolderOpen = true })
                                }
                                gridItems(
                                    entries,
                                    key = { entry -> if (entry is DatedEntry.Item) list.peekSafe(entry.index)?.id ?: "slot_${entry.index}" else "header_" + (entry as DatedEntry.Header).bucket.key },
                                    span = { entry -> if (entry is DatedEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                                    contentType = { entry -> if (entry is DatedEntry.Header) "date_header" else "document_grid_card" }
                                ) { entry ->
                                    when (entry) {
                                        is DatedEntry.Header -> DateHeader(entry.bucket, rowMotion())
                                        is DatedEntry.Item -> {
                                            val doc = list.getSafe(entry.index) ?: return@gridItems
                                            // New, deleted and re-sorted documents fade and glide into place (F146).
                                            Box(rowMotion()) {
                                                DocumentGridCard(
                                                    document = doc,
                                                    selected = doc.id in selected,
                                                    selectionOrder = selected.indexOf(doc.id) + 1,
                                                    onClick = { openOrToggle(doc.id) },
                                                    onLongClick = { holdRow(doc.id) },
                                                    menu = if (selecting || (renamingId != null && renamingId != doc.id)) null else cardMenu(doc),
                                                    singleColumn = columns == 1,
                                                    renaming = renamingId == doc.id,
                                                    onRenameDone = ::finishRename
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (dragOn) FileDragLayer(fileDrag, folderTiles, showDock = gridState.canScrollBackward)
                        }
                        // The box has the list's bounded slot; the drag's folder line and badge are drawn over the list.
                        else -> Box(Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (folderTilesShown) item(key = "folder_tiles", contentType = "folder_tiles") {
                                FolderTilesSection(folderTiles, onOpen = openFolderTile, onNewFolder = { newFolderOpen = true })
                            }
                            // Once ever: rows can be swiped (nothing on the row itself says so).
                            if (swipeHintShown && !selecting) item(key = "swipe_hint", contentType = "swipe_hint") {
                                LaunchedEffect(Unit) { onSwipeHintSeen() }
                                SwipeHint(onDismiss = { swipeHintShown = false }, modifier = rowMotion())
                            }
                            items(
                                entries,
                                key = { entry -> if (entry is DatedEntry.Item) list.peekSafe(entry.index)?.id ?: "slot_${entry.index}" else "header_" + (entry as DatedEntry.Header).bucket.key },
                                contentType = { entry -> if (entry is DatedEntry.Header) "date_header" else "document_list_card" }
                            ) { entry ->
                                when (entry) {
                                    is DatedEntry.Header -> DateHeader(entry.bucket, rowMotion())
                                    is DatedEntry.Item -> {
                                        val doc = list.getSafe(entry.index) ?: return@items
                                        // New, deleted, moved and re-sorted documents fade, and the others slide closed (F146).
                                        Box(rowMotion()) {
                                            SwipeableDocumentListCard(
                                                document = doc,
                                                selected = doc.id in selected,
                                                selectionOrder = selected.indexOf(doc.id) + 1,
                                                onClick = { openOrToggle(doc.id) },
                                                onLongClick = { holdRow(doc.id) },
                                                menu = if (selecting || (renamingId != null && renamingId != doc.id)) null else cardMenu(doc),
                                                reserveMenuSpace = selecting || (renamingId != null && renamingId != doc.id),
                                                renaming = renamingId == doc.id,
                                                onRenameDone = ::finishRename
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (dragOn) FileDragLayer(fileDrag, folderTiles, showDock = listState.canScrollBackward)
                        }
                    }
                    }
                }
            }
        }
    }

    if (newFolderOpen) {
        NewFolderDialog(
            onDismiss = { newFolderOpen = false },
            onCreate = { typed ->
                newFolderOpen = false
                // A name that is already a folder (any case) opens it instead of making a second one.
                val target = when (val outcome = newFolderOutcome(typed, folders)) {
                    NewFolderOutcome.Nothing -> null
                    is NewFolderOutcome.OpenExisting -> outcome.name
                    is NewFolderOutcome.Create -> {
                        justCreated = justCreated + outcome.name
                        onCreateFolder(outcome.name)
                        outcome.name
                    }
                }
                if (target != null) {
                    if (FolderLock.hides(hiddenFolders, target)) deviceUnlock { onUnlockFolder(target); onFolderChange(target) } else onFolderChange(target)
                }
            }
        )
    }
    if (moveHereOpen && inFolder) {
        val target = folder
        MoveHereSheet(
            folder = target,
            load = { documentsToMove(target) },
            lockedFolders = lockedFolders,
            onDismiss = { moveHereOpen = false },
            onMove = { ids -> moveHereOpen = false; moveInto(ids, target) {} }
        )
    }
    lockFolderOpen?.let { name ->
        // Said plainly before locking: this hides the folder inside the app; it does not encrypt the files.
        ConfirmDialog(
            title = stringResource(R.string.lib_lock_folder_title, name),
            message = stringResource(R.string.lib_lock_folder_message),
            confirmLabel = stringResource(R.string.lib_menu_lock_folder),
            onDismiss = { lockFolderOpen = null },
            onConfirm = {
                lockFolderOpen = null
                onSetFolderLocked(name, true)
            }
        )
    }
    renameFolderSource?.let { source ->
        TextInputDialog(
            title = stringResource(R.string.lib_menu_rename_folder),
            initial = source,
            label = stringResource(R.string.lib_rename_folder_label),
            confirmLabel = stringResource(R.string.common_rename),
            onDismiss = { renameFolderSource = null }
        ) { target ->
            val clean = target.trim().takeWhole(80)
            scope.launch {
                val merges = !clean.equals(source, ignoreCase = true) && folderExists(clean)
                if (merges) {
                    renameMergeTarget = clean
                } else {
                    onRenameFolder(source, clean); onFolderChange(clean)
                    renameFolderSource = null
                }
            }
        }
    }
    renameMergeTarget?.let { target ->
        val source = renameFolderSource.orEmpty()
        ConfirmDialog(
            title = stringResource(R.string.lib_merge_folder_title, target),
            message = stringResource(R.string.lib_merge_folder_message, target, source),
            confirmLabel = stringResource(R.string.lib_merge_folder_confirm),
            onDismiss = { renameMergeTarget = null },
            onConfirm = {
                renameMergeTarget = null
                onRenameFolder(source, target); onFolderChange(target)
                renameFolderSource = null
            }
        )
    }
    removingFolder?.let { removed ->
        ConfirmDialog(
            title = stringResource(R.string.lib_remove_folder_title, removed),
            message = stringResource(R.string.lib_remove_folder_message),
            confirmLabel = stringResource(R.string.lib_menu_remove_folder),
            destructive = true,
            onDismiss = { removingFolder = null },
            onConfirm = {
                removingFolder = null
                onDeleteFolder(removed)
                if (folder == removed) onFolderChange("")
            }
        )
    }
    // One document moved from its card's ⋮ menu.
    movingDocument?.let { id ->
        FolderPickerDialog(
            title = pluralStringResource(R.plurals.lib_move_documents_title, 1, 1),
            confirmLabel = stringResource(R.string.lib_move),
            folders = folders,
            onDismiss = { movingDocument = null },
            onConfirm = { target -> movingDocument = null; moveInto(setOf(id), target) {} }
        )
    }
    if (moveToFolderOpen) {
        FolderPickerDialog(
            title = pluralStringResource(R.plurals.lib_move_documents_title, selected.size, selected.size),
            confirmLabel = stringResource(R.string.lib_move),
            folders = folders,
            onDismiss = { moveToFolderOpen = false },
            onConfirm = { target ->
                moveToFolderOpen = false
                moveInto(selected.toSet(), target) { selected.clear() }
            }
        )
    }
}

/** The height of the sky and scene strip beside Home's name: the full height of the bar. */
internal val HOME_SCENE_STRIP_HEIGHT = 64.dp
internal const val HOME_SCENE_STRIP_TAG = "home-scene-strip"

/**
 * The date-grouped entries are worked out from an earlier item count, so after a delete or a filter change a row can
 * ask for an index the paged list no longer has; Paging then throws (crash on a OnePlus, 2026-12-18). Out of range means
 * "no item": the row is skipped and the next frame lays out the new list.
 */
internal fun <T : Any> androidx.paging.compose.LazyPagingItems<T>.peekSafe(index: Int): T? =
    if (index in 0 until itemCount) peek(index) else null

internal fun <T : Any> androidx.paging.compose.LazyPagingItems<T>.getSafe(index: Int): T? =
    if (index in 0 until itemCount) get(index) else null
