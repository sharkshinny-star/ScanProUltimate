package com.example.scanpro.feature.viewer

import com.example.scanpro.core.ui.EditedFile
import com.example.scanpro.core.ui.LocalEditedFile
import com.example.scanpro.core.ui.unsavedBody
import com.example.scanpro.core.ui.UnsavedChangesSheet
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import com.example.scanpro.core.ui.PreviewedBackHandler
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.state.ToggleableState
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.data.MAX_IMPORT_BYTES
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import com.example.scanpro.core.concurrent.BackgroundWork
import androidx.compose.ui.layout.onSizeChanged
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import com.example.scanpro.core.designsystem.scenes.rememberDelayedVisibility
import com.example.scanpro.core.designsystem.scenes.PageOutline
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.core.designsystem.scenes.ProcessingDots
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import android.view.KeyEvent
import androidx.core.view.ViewCompat
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.core.ui.PageThumbStrip
import com.example.scanpro.core.ui.pageThumbCache
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.core.ui.printPdfFile
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.example.scanpro.imaging.PdfRedactTools
import java.io.File
import java.io.FileOutputStream
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.scanpro.core.util.findActivity
import android.view.accessibility.AccessibilityManager
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import com.example.scanpro.core.designsystem.PasswordEye
import com.example.scanpro.core.memory.MemoryTrim
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    title: String,
    pdfUri: Uri,
    onBack: () -> Unit,
    onShare: () -> Unit,
    /**
     * Opens this PDF in a tool (its id: "sign", "fill", "edit_pdf", "compress", "protect"), so a form or contract
     * opened from another app can be signed or filled without finding it again in the picker. Null hides those items.
     */
    onOpenTool: ((toolId: String) -> Unit)? = null,
    /** Set only for a PDF opened from another app: copies it into the library. Null hides the action. */
    onAddToLibrary: (() -> Unit)? = null,
    /**
     * Like [onAddToLibrary], with the password this viewer was unlocked with (null when the PDF had none), so a
     * protected PDF is not asked for twice. Takes precedence when both are set.
     */
    onAddToLibraryWithPassword: ((password: String?) -> Unit)? = null,
    /**
     * Called when the first page on screen (the remembered page, if there is one) has its first picture, the quick
     * softer one included, or could not be drawn, and again when the file is reloaded: the moment a start made just to
     * show a PDF counts as fully drawn. May be called off the main thread.
     */
    onFirstPageShown: () -> Unit = {},
    /** How long the strip's pictures and the page sizes wait for that page; longer only in tests. */
    firstPageMaxWaitMs: Long = FIRST_PAGE_MAX_WAIT_MS
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var pageCount by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // One tap only: the copy takes a moment, and a second tap would make a second copy.
    var addedToLibrary by remember { mutableStateOf(false) }
    // The password that opened this PDF, kept only in memory for "Add to library".
    // Per file: a password typed for one PDF never applies to the next one shown here (M6 locks shared copies with it).
    var acceptedPassword by remember(pdfUri) { mutableStateOf<String?>(null) }
    // The Share sheet (E19): whole PDF, some pages, a smaller copy or pictures.
    var shareSheetOpen by remember { mutableStateOf(false) }
    val showAddToLibrary = onAddToLibrary != null || onAddToLibraryWithPassword != null
    val canAddToLibrary = showAddToLibrary && !isLoading && errorMessage == null && !addedToLibrary
    val addToLibrary = {
        addedToLibrary = true
        onAddToLibraryWithPassword?.invoke(acceptedPassword) ?: onAddToLibrary?.invoke()
        Unit
    }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var imageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isImageMode by remember { mutableStateOf(false) }

    var showJumpDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showToolsSheet by rememberSaveable { mutableStateOf(false) }
    val stripThumbs = remember(pdfRenderer) { pageThumbCache() }

    // Search state
    // Saved so a rotation keeps the open search bar, the query and the match being looked at.
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // E17: every place found (not every page), in page order, with its boxes and context.
    var searchHits by remember { mutableStateOf<List<PdfRedactTools.TextHit>>(emptyList()) }
    val matchingPageIndices = remember(searchHits) { searchHits.map { it.page } }
    var showSearchResults by remember { mutableStateOf(false) }
    var currentMatchIdx by rememberSaveable { mutableIntStateOf(0) }
    // True until the search effect has run once: after a recreation it must redo the search without jumping.
    var searchRestoring by remember { mutableStateOf(searchQuery.isNotBlank()) }
    var isSearchingText by remember { mutableStateOf(false) }
    // The last search could not read the file, so "0 matches" would be wrong.
    var searchFailed by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    // Immersive reading and markup (viewer round): see ViewerMarkup.kt and ViewerMarkupUi.kt.
    val chrome = remember { ViewerChromeState() }
    val markup = remember { ViewerMarkup() }
    val liveInk = remember { LiveInk() }
    var stylusSeen by remember { mutableStateOf(false) }
    val pageWidthsPt = remember { mutableStateMapOf<Int, Float>() }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val snackbarHostState = remember { SnackbarHostState() }
    var popoverTool by remember { mutableStateOf<MarkupTool?>(null) }
    var showDiscard by remember { mutableStateOf(false) }
    var showClearPage by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }
    // Bumped after Save updated the PDF in place: the file is opened again so the pages show the saved markup.
    var reloadKey by remember { mutableIntStateOf(0) }
    var keepScreenOn by remember { mutableStateOf(ViewerPrefs.keepScreenOn(context)) }
    var dragging by remember { mutableStateOf(false) }
    var handleVisible by remember { mutableStateOf(false) }
    var pageFlash by remember { mutableStateOf(false) }
    val touchExploration = remember {
        (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true
    }
    var scale by rememberSaveable { mutableFloatStateOf(1f) }
    var offsetX by rememberSaveable { mutableFloatStateOf(0f) }
    var offsetY by rememberSaveable { mutableFloatStateOf(0f) }
    // The zoom once the fingers have stopped: pages are redrawn sharp at this level (not on every frame of a pinch).
    var settledScale by remember { mutableFloatStateOf(1f) }
    // Read in a snapshot flow, not as an effect key: keyed on scale, every frame of a pinch recomposed the whole
    // screen and cancelled and restarted a coroutine.
    LaunchedEffect(Unit) {
        snapshotFlow { scale }.collectLatest { value ->
            delay(250.milliseconds)
            settledScale = value
        }
    }
    val zoomedOut by remember { derivedStateOf { scale <= 1.01f } }
    // Only the page under the middle of the zoomed view is redrawn sharp: each sharp page can be up to 40 MB, and every
    // page laid out on screen used to get one (two or three A4 pages at once, on top of the page cache).
    val sharpPageIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f - offsetY / scale
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - middle) }?.index
        }
    }

    val currentPage by remember {
        derivedStateOf {
            when {
                pageCount == 0 -> 1
                // Scrolled to the end, the last page cannot reach the top, so it would never count as current. A list
                // that has not been laid out yet cannot scroll either: without the last check a remembered page 8 of 12
                // showed as "Page 12 of 12" at first, and the strip set off for page 12.
                !listState.canScrollForward && listState.firstVisibleItemIndex > 0 && listState.layoutInfo.totalItemsCount > 0 -> pageCount
                else -> (listState.firstVisibleItemIndex + 1).coerceIn(1, pageCount)
            }
        }
    }

    // PdfRenderer can have only one page open at a time, so every page render and the final close share this lock.
    val renderLock = remember { Mutex() }
    val closeScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    // Rendered pages, kept so scrolling back doesn't render again. A page is drawn up to 2400 px wide, 13 to 33 MB, so
    // a fixed 24 MB held only one of them; the budget is a share of the app's memory limit instead (24 to 96 MB, a few
    // pages). Evicted pages are not recycled: a page on screen can be evicted while it is still drawn, and the garbage
    // collector frees it once nothing shows it.
    // Trimmed when memory runs short or the app goes to the background (F308): pages on screen stay, being held by
    // their own items, and the rest are drawn again when scrolled back to.
    val pageCache = remember {
        val budget = (Runtime.getRuntime().maxMemory() / 6).coerceIn(24L * 1024 * 1024, 96L * 1024 * 1024).toInt()
        MemoryTrim.track(object : LruCache<Int, Bitmap>(budget) {
            override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
        })
    }
    DisposableEffect(Unit) { onDispose { pageCache.evictAll() } }
    // The text of every page with its glyph boxes, read once per file; each search then scans it (E17).
    var searchIndex by remember { mutableStateOf<PdfRedactTools.TextIndex?>(null) }
    // Copies made for viewing (including decrypted ones) are removed when the viewer closes.
    // Added to from the loading and unlock coroutines and read on the main thread when the viewer closes, so it must
    // tolerate both at once.
    val tempFiles = remember { CopyOnWriteArrayList<File>() }
    var needsPassword by remember { mutableStateOf(false) }
    // The file actually on screen: an unlocked or unrestricted copy when the original is protected.
    var openedFile by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(openedFile) { searchIndex = null }
    var lockedFile by remember { mutableStateOf<File?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }

    // Each page's width / height, read in the background once the file is open, so every page has its real height
    // before it is drawn: with mixed page sizes the list no longer jumps as pages render, and "go to page" and search
    // jumps land where they should. A page not read yet (or one that cannot be read) keeps the A4 default.
    val pageAspects = remember { mutableStateMapOf<Int, Float>() }
    // Opens when the page at the top of the screen has been drawn sharp. Until then the page-size pass below and the
    // strip's small pictures wait: all of them share renderLock, which serves in order of asking, and both could ask
    // before the page on screen (it has to be laid out first), leaving it blank while thumbnails were drawn
    // (performance audit 2026-12-22, finding 1). One per renderer: a password unlock or a reload starts again.
    val firstPage = remember(pdfRenderer) { FirstPageGate() }
    val latestFirstPageShown by rememberUpdatedState(onFirstPageShown)
    LaunchedEffect(pdfRenderer) {
        pageAspects.clear()
        pageWidthsPt.clear()
        val renderer = pdfRenderer ?: return@LaunchedEffect
        // Timed off the main thread, like the strip's wait.
        withContext(Dispatchers.IO) { firstPage.await(firstPageMaxWaitMs) }
        val batch = HashMap<Int, Float>()
        for (index in 0 until renderer.pageCount) {
            ensureActive()
            val aspect = withContext(Dispatchers.IO) {
                // The lock is taken per page, so page renders on screen are never kept waiting for the whole document.
                runCatching {
                    renderLock.withLock {
                        renderer.openPage(index).use {
                            // The page's own size in points: markup widths and the saved annotations are in points.
                            pageWidthsPt[index] = it.width.toFloat()
                            it.width.toFloat() / it.height
                        }
                    }
                }.getOrNull()
            }
            // A renderer that has been closed throws for every page: stop instead of trying them all.
            if (aspect == null) break
            if (aspect.isFinite() && aspect > 0f) batch[index] = aspect
            // Published in batches: each publish redraws the pages on screen.
            if (batch.size >= 25) { pageAspects.putAll(batch); batch.clear() }
        }
        pageAspects.putAll(batch)
    }

    // Set when the viewer closes; a renderer that finishes opening after that is closed at once instead of leaking.
    val viewerClosed = remember { AtomicBoolean(false) }
    var unlocking by remember { mutableStateOf(false) }
    // Where this PDF was left last time: read by the load below, before the renderer is published.
    var rememberedPage by remember(pdfUri) { mutableIntStateOf(0) }
    var lastPageRestored by remember(pdfUri) { mutableStateOf(false) }

    /** Shows the PDF read through [descriptor]; [file] is the local copy it came from, null when read in place. */
    suspend fun openRendererFrom(descriptor: ParcelFileDescriptor, file: File?) {
        try {
            val renderer = PdfRenderer(descriptor)
            // Nothing to show: say so as a failed load rather than leave a blank screen.
            if (renderer.pageCount == 0) {
                renderer.close()
                throw IllegalStateException("The PDF has no pages")
            }
            // Read here, off the main thread, so the list can start at that page (see rememberedPage's effect).
            rememberedPage = ViewerPrefs.lastPage(context, pdfUri)
            // Stale when the viewer has closed, or when this load's effect was disposed (a reload after a save over the
            // original starts a new one): only the current load may show its renderer.
            val loadActive = currentCoroutineContext().isActive
            val stale = renderLock.withLock {
                if (viewerClosed.get() || !loadActive) true else {
                    // Replace (and close) any renderer already open, e.g. after a second password attempt.
                    runCatching { pdfRenderer?.close() }
                    runCatching { pfd?.close() }
                    // Pages rendered from the previous file must never show for this one.
                    pageCache.evictAll()
                    false
                }
            }
            if (stale) {
                renderer.close()
                descriptor.close()
                return
            }
            pfd = descriptor
            // Before the renderer: whoever sees the renderer also sees its page count.
            pageCount = renderer.pageCount
            pdfRenderer = renderer
            openedFile = file
        } catch (error: Throwable) {
            runCatching { descriptor.close() }
            throw error
        }
    }

    suspend fun openRenderer(file: File): Unit = openRendererFrom(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), file)

    /** Opens [uri] without copying it; false (with nothing left open) when that is not possible. */
    suspend fun openInPlace(uri: Uri): Boolean {
        val descriptor = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return false
        return try {
            openRendererFrom(descriptor, null)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (notInPlace: Exception) {
            // openRenderer closed the descriptor; the caller copies the file and tries again (and asks for a password).
            false
        }
    }

    DisposableEffect(pdfUri, reloadKey) {
        // The previous key's onDispose set this; a reload (pdfUri or reloadKey changed) is a live viewer again (M1).
        viewerClosed.set(false)
        val job = scope.launch(Dispatchers.IO) {
            try {
                isLoading = true
                errorMessage = null
                val path = pdfUri.path?.lowercase() ?: ""
                val uriStr = pdfUri.toString().lowercase()
                val isImage = path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
                        uriStr.endsWith(".jpg") || uriStr.endsWith(".jpeg") || uriStr.endsWith(".png")

                if (isImage) {
                    isImageMode = true
                    // Decoded at screen size and turned by its EXIF tag: a full 50 MP photo would need
                    // hundreds of megabytes and show sideways.
                    val bmp = if (pdfUri.scheme == "file" && pdfUri.path != null) {
                        ImageProcessor.decodeOrientedScaled(pdfUri.path.orEmpty(), 2400)
                    } else {
                        val copy = File(context.cacheDir, "view_${UUID.randomUUID()}.img")
                        try {
                            FileLimits.copy(context, pdfUri, copy, MAX_IMPORT_BYTES)
                            ImageProcessor.decodeOrientedScaled(copy.absolutePath, 2400)
                        } finally {
                            copy.delete()
                        }
                    }
                    if (bmp != null) {
                        imageBitmap = bmp
                        pageCount = 1
                        return@launch
                    }
                }

                isImageMode = false
                val local = pdfUri.path?.let { File(it) }?.takeIf { pdfUri.scheme == "file" && it.exists() }
                // Another app's PDF (a file manager, a download, an attachment) is read in place when its provider allows
                // it, as other PDF viewers do: copying the whole file first kept a large PDF on a spinner for seconds.
                // A provider that streams through a pipe, or a protected file, falls back to the copy below.
                if (local == null && pdfUri.scheme == "content" && openInPlace(pdfUri)) return@launch
                val file = local ?: File(context.cacheDir, "view_temp_${System.currentTimeMillis()}.pdf").also { temp ->
                    tempFiles += temp
                    FileLimits.copy(context, pdfUri, temp, MAX_IMPORT_BYTES)
                }
                try {
                    openRenderer(file)
                } catch (first: Exception) {
                    // The renderer's error for a protected file differs between Android versions, so ask
                    // PDFBox what is wrong instead of relying on the exception type.
                    when (runCatching { PdfSecurity.protection(file) }.getOrNull()) {
                        PdfProtection.PASSWORD_REQUIRED -> {
                            lockedFile = file
                            needsPassword = true
                        }
                        PdfProtection.RESTRICTED_ONLY -> {
                            // Opens without a password but with restrictions some renderers refuse.
                            val open = File(context.cacheDir, "view_unrestricted_${System.currentTimeMillis()}.pdf")
                            tempFiles += open
                            PdfSecurity.unlock(file, open, "")
                            openRenderer(open)
                        }
                        else -> throw first
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Fixed messages: the exception's own text is English and can contain file paths. A refused or
                // missing link is told apart, because the fix is different (pick the file again).
                errorMessage = resources.getString(
                    if (e is SecurityException || e is FileNotFoundException) R.string.viewer_access_lost else R.string.viewer_load_failed
                )
            } finally {
                isLoading = false
            }
        }

        onDispose {
            viewerClosed.set(true)
            job.cancel()
            // Closing waits for any page render holding the lock, so it runs off the main thread on a scope
            // that outlives this screen; the captured values are the ones to close.
            val renderer = pdfRenderer
            val descriptor = pfd
            pdfRenderer = null
            closeScope.launch {
                renderLock.withLock {
                    runCatching { renderer?.close() }
                    runCatching { descriptor?.close() }
                }
            }
            imageBitmap?.recycle()
            tempFiles.forEach { it.delete() }
        }
    }

    val pageSideMarginPx = with(LocalDensity.current) { 24.dp.toPx() }
    // E17: the hit's page, scrolled so the hit sits about a third of the way down the screen, not at the page's top.
    suspend fun scrollToHit(hit: PdfRedactTools.TextHit) {
        val widthPt = pageWidthsPt[hit.page] ?: 595f
        val scale = (viewportSize.width - pageSideMarginPx).coerceAtLeast(1f) / widthPt.coerceAtLeast(1f)
        val top = hit.boxes.minOfOrNull { it.top } ?: 0f
        listState.scrollToItem(hit.page, (top * scale - viewportSize.height * 0.3f).toInt().coerceAtLeast(0))
    }

    val closeSearch = { isSearchActive = false; searchQuery = "" }
    PreviewedBackHandler(enabled = isSearchActive) { closeSearch() }

    LaunchedEffect(searchQuery, openedFile) {
        if (searchQuery.isBlank() || isImageMode) {
            searchHits = emptyList()
            if (!searchRestoring) currentMatchIdx = 0
            isSearchingText = false
            searchFailed = false
            return@LaunchedEffect
        }

        // Wait until typing pauses; a new keystroke cancels this effect before any work starts.
        delay(350.milliseconds)
        isSearchingText = true
        searchFailed = false
        try {
            val query = searchQuery
            val index = searchIndex ?: withContext(Dispatchers.IO) {
                // Read once per file (and once per protected copy); later queries only scan the strings.
                val tempPdf = File(context.cacheDir, "search_temp_${System.currentTimeMillis()}.pdf")
                try {
                    // Search the file being shown; for a protected PDF that is the unlocked copy, not the original.
                    val stream = openedFile ?: if (pdfUri.scheme == "file" && pdfUri.path != null) {
                        File(pdfUri.path.orEmpty())
                    } else {
                        FileLimits.copy(context, pdfUri, tempPdf, MAX_IMPORT_BYTES)
                        tempPdf
                    }
                    // Glyph positions as Redact text reads them (hidden OCR text included), so every place found has
                    // boxes to highlight; line breaks and runs of spaces are one space, and hyphenated words join.
                    if (!stream.exists()) PdfRedactTools.TextIndex(emptyList())
                    else PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { pdDoc ->
                        // Stop as soon as a newer query replaces this one.
                        PdfRedactTools.buildIndex(pdDoc) { ensureActive() }
                    }
                } finally {
                    // The copy is read once; never leave it behind.
                    tempPdf.delete()
                }
            }.also { searchIndex = it }
            val hits = withContext(Dispatchers.Default) { PdfRedactTools.findHits(index, query) }
            searchHits = hits
            val matches = hits.map { it.page }
            if (searchRestoring) {
                searchRestoring = false
                currentMatchIdx = currentMatchIdx.coerceIn(0, (matches.size - 1).coerceAtLeast(0))
            } else {
                // Start from the page being read, not page 1: a search started on page 30 goes to the next match from there.
                currentMatchIdx = firstMatchFrom(matches, currentPage - 1)
                if (matches.isNotEmpty()) scrollToHit(hits[currentMatchIdx])
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            searchHits = emptyList()
            searchFailed = true
        } finally {
            isSearchingText = false
        }
    }

    // Why nothing was found: a scan with no text layer or an unreadable file is not the same as a word that is missing.
    val searchNotice = if (isSearchActive && searchQuery.isNotBlank() && !isSearchingText) {
        searchNoticeFor(searchIndex?.takeIf { it.pageCount > 0 }?.hasText, searchFailed, matchingPageIndices)
    } else null

    val pdfReady = !isLoading && errorMessage == null && !isImageMode && pageCount > 0 && pdfRenderer != null
    // The controls stay up while markup, search or a password dialog needs them, and for TalkBack users, who have no
    // scroll to hide them with and have the "Show controls" action instead.
    val controlsShown = chrome.visible || markup.active || isSearchActive || touchExploration || !pdfReady || needsPassword
    val topInset = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    // How high the top bar is under the status bar: 64 dp, more with a name on two lines in large text or the line for a PDF
    // that is not in the library. The first page starts under it.
    var barHeight by remember { mutableStateOf(if (showAddToLibrary) 112.dp else 64.dp) }
    val titleBarDensity = LocalDensity.current
    val view = LocalView.current
    val hideBars = pdfReady && !controlsShown
    DisposableEffect(hideBars) {
        // Edge to edge while reading: the system bars slide away and come back with a swipe from the edge.
        val controller = context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            if (hideBars) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    // A finger scrolling the pages hides the controls; a jump the app made (thumbnail, search, "go to page") does not.
    val hideOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) chrome.onUserScroll()
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { listState.isScrollInProgress || dragging }.collectLatest { busy ->
            if (busy) handleVisible = true else { delay(1200.milliseconds); handleVisible = false }
        }
    }
    var shownPage by remember { mutableIntStateOf(0) }
    LaunchedEffect(currentPage) {
        // "Page n of N" for a moment when the page changes with the controls away.
        if (shownPage != 0 && shownPage != currentPage && !controlsShown && !dragging) {
            pageFlash = true
            delay(1100.milliseconds)
            pageFlash = false
        }
        shownPage = currentPage
    }
    // Asked for while the composition is applied, before the list is laid out for this PDF, so the remembered page is the
    // first one drawn. scrollToItem waits for a first layout: page 1 was drawn in full and then thrown away (finding 4).
    DisposableEffect(pdfRenderer, pdfUri) {
        if (pdfRenderer != null && pageCount > 1 && !lastPageRestored && !isImageMode) {
            lastPageRestored = true
            if (rememberedPage in 2..pageCount && listState.firstVisibleItemIndex == 0) listState.requestScrollToItem(rememberedPage - 1)
        }
        onDispose { }
    }
    LaunchedEffect(pdfUri) {
        snapshotFlow { currentPage }.collectLatest { page ->
            delay(600.milliseconds)
            if (lastPageRestored && pageCount > 1) ViewerPrefs.setLastPage(context, pdfUri, page)
        }
    }
    val leaveMarkup = { if (markup.hasChanges) showDiscard = true else { markup.active = false; popoverTool = null } }
    PreviewedBackHandler(enabled = markup.active) { leaveMarkup() }
    PreviewedBackHandler(enabled = popoverTool != null) { popoverTool = null }
    LaunchedEffect(markup.strokes.size) { popoverTool = null }
    val pageSizePt: (Int) -> Pair<Float, Float> = { page ->
        val w = pageWidthsPt[page] ?: 595f
        w to w / (pageAspects[page] ?: 0.707f)
    }
    val showControlsLabel = stringResource(R.string.viewer_show_controls)
    val zoomInLabel = stringResource(R.string.viewer_zoom_in)
    val resetZoomLabel = stringResource(R.string.viewer_reset_zoom)
    val density = LocalDensity.current
    val canZoom = pdfReady || imageBitmap != null
    /** Zooms on the middle of the view, for the menu, TalkBack and the keyboard; a pinch and a double tap have their own spot. */
    fun zoomTo(target: Float) {
        val next = target.coerceIn(1f, MAX_ZOOM)
        val maxX = viewportSize.width * (next - 1f) / 2f
        val maxY = viewportSize.height * (next - 1f) / 2f
        offsetX = (offsetX * next / scale).coerceIn(-maxX, maxX)
        offsetY = (offsetY * next / scale).coerceIn(-maxY, maxY)
        scale = next
    }
    /** Two fingers on the pages: zooms by [zoom] and moves by [pan], both as they are on the screen. */
    fun transformPages(pan: Offset, zoom: Float) {
        scale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        // Inside the zoomed layer the list moves by the screen distance over the zoom.
        val wanted = -pan.y / scale
        val taken = listState.dispatchRawDelta(wanted)
        if (scale > 1f) {
            val maxX = viewportSize.width * (scale - 1f) / 2f
            val maxY = viewportSize.height * (scale - 1f) / 2f
            offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
            // What the list cannot scroll at the first or last page moves the view, so the page's edge can be reached.
            offsetY = (offsetY - (wanted - taken) * scale).coerceIn(-maxY, maxY)
        } else {
            offsetX = 0f
            offsetY = 0f
        }
    }
    // Ctrl with +, - or 0 on a keyboard. Listened for on the view, after everything on screen has let the key pass, so it
    // works wherever the focus is; a Compose key handler hears nothing until something inside it is focused.
    val onZoomKey by rememberUpdatedState { event: KeyEvent ->
        val target = if (canZoom) zoomForKey(event, scale) else null
        if (target != null) zoomTo(target)
        target != null
    }
    DisposableEffect(view) {
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event -> onZoomKey(event) }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
    // Print needs a file. The one on screen: a picked (content://) PDF has no path of its own, and a protected one is shown
    // from its unlocked copy. Before it is open, share instead.
    val printShown: () -> Unit = {
        val shown = openedFile
        if (shown != null) printPdfFile(context, shown, title)
        else scope.launch {
            // Read in place: printing needs a file, so it is copied only now, when asked for.
            val copy = withContext(Dispatchers.IO) {
                runCatching {
                    File(context.cacheDir, "view_print_${System.currentTimeMillis()}.pdf").also { temp ->
                        tempFiles += temp
                        FileLimits.copy(context, pdfUri, temp, MAX_IMPORT_BYTES)
                    }
                }.getOrNull()
            }
            if (copy != null) printPdfFile(context, copy, title) else onShare()
        }
    }
    // What a PDF that opens still forbids (no printing, no copying): the copy on screen has lost it, so it is read from the PDF
    // as it came, after the first page is drawn.
    val permissions = rememberPdfPermissionGate(pdfUri, acceptedPassword)
    LaunchedEffect(permissions, pdfRenderer) {
        if (pdfRenderer == null) return@LaunchedEffect
        withContext(Dispatchers.IO) { firstPage.await(firstPageMaxWaitMs) }
        permissions.read()
    }
    val printPdf: () -> Unit = {
        if (openedFile == null && pdfRenderer == null) onShare() else permissions.run(PdfRight.PRINT, printShown)
    }
    val normalTopBar: @Composable () -> Unit = {
            Column(
                modifier = Modifier.fillMaxWidth().wrapContentHeight().onSizeChanged { size ->
                    val measured = with(titleBarDensity) { size.height.toDp() } - topInset
                    // Not while searching: the pages would jump as the count line comes and goes.
                    if (!isSearchActive && measured >= 64.dp && abs((measured - barHeight).value) > 1f) barHeight = measured
                }
            ) {
                if (isSearchActive) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                            // Focused when it opens, so the keyboard comes up (2026-11-18): a second tap was needed before.
                            val searchFocus = remember { FocusRequester() }
                            LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
                            val searchKeyboard = LocalSoftwareKeyboardController.current
                            // The bar is a fixed 64 dp: at very large text the outlined field grew to 80 dp and spilled out
                            // of it (E17 UI-3), so its text grows only to 1.1x inside the bar.
                            val barDensity = LocalDensity.current
                            CompositionLocalProvider(
                                LocalDensity provides Density(barDensity.density, barDensity.fontScale.coerceAtMost(SEARCH_FIELD_MAX_FONT_SCALE))
                            ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.viewer_search_placeholder)) },
                                singleLine = true,
                                // The key shows a magnifier and closes the keyboard: results update as you type (audit row 8).
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { searchKeyboard?.hide() }),
                                // No fixed height: an outlined field needs 56 dp, and 52 dp clipped the bottom of the typed text.
                                modifier = Modifier.fillMaxWidth().focusRequester(searchFocus).testTag(SEARCH_FIELD_TAG),
                                trailingIcon = {
                                    if (isSearchingText) {
                                        ProcessingDots(MaterialTheme.colorScheme.primary)
                                    } else if (searchQuery.isNotBlank()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.viewer_clear))
                                        }
                                    }
                                }
                            )
                            }
                    },
                    navigationIcon = {
                        // While searching the arrow ends the search, as Back does; the next one leaves the PDF.
                        IconButton(onClick = closeSearch) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                        }
                    },
                    actions = {
                            if (matchingPageIndices.isNotEmpty()) {
                                // The count ("3 of 17") is under the bar with Show all (E17), so the field keeps its width.
                                IconButton(
                                    onClick = {
                                        if (matchingPageIndices.isNotEmpty()) {
                                            currentMatchIdx = steppedMatchIndex(matchingPageIndices, currentMatchIdx, -1, listState)
                                                ?: previousMatchIndex(matchingPageIndices, currentPage - 1)
                                            scope.launch { scrollToHit(searchHits[currentMatchIdx]) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.viewer_previous_match))
                                }
                                IconButton(
                                    onClick = {
                                        if (matchingPageIndices.isNotEmpty()) {
                                            currentMatchIdx = steppedMatchIndex(matchingPageIndices, currentMatchIdx, 1, listState)
                                                ?: nextMatchIndex(matchingPageIndices, currentPage - 1)
                                            scope.launch { scrollToHit(searchHits[currentMatchIdx]) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.viewer_next_match))
                                }
                            } else if (searchNotice == R.string.viewer_no_matches) {
                                Text(
                                    stringResource(R.string.viewer_no_matches),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                            IconButton(onClick = { isSearchActive = false; searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.viewer_close_search))
                            }
                    }
                )
                } else {
                ViewerTitleBar(
                    title = title,
                    pageLine = when {
                        pageCount <= 0 -> null
                        isImageMode -> stringResource(R.string.viewer_image_preview)
                        else -> stringResource(R.string.viewer_page_of, currentPage, pageCount)
                    },
                    onBack = onBack
                ) {
                    // Share is on the bottom bar once the pages are up. Before that (still opening, a picture, a file that did
                    // not open) it is here, and sends the file as it is.
                    if (!pdfReady) {
                        IconButton(onClick = onShare) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.common_share))
                        }
                    }
                            if (!isImageMode) {
                                IconButton(onClick = { isSearchActive = true }) {
                                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.viewer_search_pdf))
                                }
                            }
                            if (!isImageMode) {
                                IconButton(onClick = { showMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more))
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false }
                                ) {
                                    // Moving around the PDF only: what can be made of it is on the bottom bar (F795).
                                    if (pageCount > 1) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.viewer_go_to_page)) },
                                            onClick = { showMenu = false; showJumpDialog = true },
                                            // A numbered-list icon, not the magnifier the top bar's Search already uses.
                                            leadingIcon = { Icon(Icons.Default.FormatListNumbered, contentDescription = null) }
                                        )
                                    }
                                    // For whoever cannot pinch or double tap (one hand, a keyboard, a mouse).
                                    DropdownMenuItem(
                                        text = { Text(if (zoomedOut) zoomInLabel else resetZoomLabel) },
                                        enabled = canZoom,
                                        onClick = { showMenu = false; zoomTo(if (zoomedOut) STEP_IN_ZOOM else 1f) },
                                        leadingIcon = { Icon(if (zoomedOut) Icons.Default.ZoomIn else Icons.Default.ZoomOut, contentDescription = null) }
                                    )
                                    // Mark up is the labelled button on the page: not repeated here.
                                    // On or off is a switch (P3: no tick); the menu stays open so the change is seen.
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.viewer_keep_screen_on)) },
                                        onClick = {
                                            keepScreenOn = !keepScreenOn
                                            ViewerPrefs.setKeepScreenOn(context, keepScreenOn)
                                        },
                                        trailingIcon = { Switch(checked = keepScreenOn, onCheckedChange = null) },
                                        leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null) },
                                        modifier = Modifier.testTag(KEEP_SCREEN_ON_TAG).semantics { role = Role.Switch; toggleableState = ToggleableState(keepScreenOn) }
                                    )
                                }
                            }
                }
                // A PDF opened from another app is only shown: said under the bar, with the way to keep it.
                if (showAddToLibrary) NotInLibraryRow(enabled = canAddToLibrary, onAdd = addToLibrary)
                }
                if (isSearchActive && searchHits.isNotEmpty() && !isSearchingText) {
                    SearchResultsRow(
                        position = currentMatchIdx + 1,
                        total = searchHits.size,
                        onShowAll = { showSearchResults = true }
                    )
                }
                if (searchNotice != null && searchNotice != R.string.viewer_no_matches) {
                    // Under the bar, not in it: the bar is a fixed 64 dp and a sentence there would squeeze the search field.
                    Text(
                        text = if (searchNotice == R.string.viewer_search_no_text) {
                            stringResource(searchNotice, stringResource(R.string.tools_ocr_title))
                        } else {
                            stringResource(searchNotice)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag(SEARCH_NOTICE_TAG)
                    )
                }
            }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        // Over the bar of actions when that is up, not on it.
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.navigationBarsPadding().padding(bottom = if (pdfReady && controlsShown && !markup.active && !isSearchActive) 72.dp else 0.dp)) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding).consumeWindowInsets(padding)
                // Dark behind the pages in both themes, as other PDF readers have it: on the app's near-white background the room
                // over the first page and between pages looked like more paper (owner, 2026-12-25). Messages keep the theme's.
                .background(if (isLoading || pdfReady) ViewerDesk else MaterialTheme.colorScheme.background)
                .onSizeChanged { viewportSize = it }
                // Zoom is a pinch or a double tap, which TalkBack cannot make: it is an action here as well.
                .semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(showControlsLabel) { chrome.show(); true },
                        if (!canZoom) null
                        else if (zoomedOut) CustomAccessibilityAction(zoomInLabel) { zoomTo(STEP_IN_ZOOM); true }
                        else CustomAccessibilityAction(resetZoomLabel) { zoomTo(1f); true }
                    )
                }
        ) {
            when {
                isLoading -> {
                    // In the first page's own place (the list's padding below), so the page takes over without a jump.
                    PageOutlineArea(
                        Modifier.padding(top = topInset + 64.dp + PAGE_GAP, bottom = 24.dp).navigationBarsPadding(),
                        label = stringResource(R.string.viewer_loading_document),
                        onDark = true,
                        alignment = Alignment.TopCenter
                    )
                }
                errorMessage != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        IconTile(
                            Icons.Rounded.ErrorOutline,
                            TileTone.Rose,
                            size = 72.dp, corner = 24.dp, iconSize = 36.dp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.viewer_file_couldnt_open),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMessage ?: stringResource(R.string.viewer_unknown_error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        // A way out in the content area: a damaged file opened from another app otherwise ends here
                        // with only the small top-bar arrow to tap.
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onBack,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .widthIn(max = 360.dp)
                                .fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.common_back))
                        }
                    }
                }
                isImageMode && imageBitmap != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                                    if (scale > 1f) {
                                        // Kept within the zoomed page (2026-11-18): it could be panned right off the screen.
                                        val maxX = size.width * (scale - 1f) / 2f
                                        val maxY = size.height * (scale - 1f) / 2f
                                        offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                        offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = (imageBitmap ?: return@Box).asImageBitmap(),
                            contentDescription = title,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                pageCount > 0 && pdfRenderer != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(VIEWER_PAGES_TAG)
                            .then(
                                if (markup.active) {
                                    Modifier.markupPointer(
                                        markup = markup,
                                        live = liveInk,
                                        hitPage = { p ->
                                            val w = viewportSize.width.toFloat()
                                            val h = viewportSize.height.toFloat()
                                            val cx = w / 2f + (p.x - w / 2f - offsetX) / scale
                                            val cy = h / 2f + (p.y - h / 2f - offsetY) / scale
                                            val info = listState.layoutInfo
                                            val pad = with(density) { 12.dp.toPx() }
                                            info.visibleItemsInfo.firstOrNull {
                                                val top = (it.offset - info.viewportStartOffset).toFloat()
                                                cy >= top && cy <= top + it.size
                                            }?.takeIf { cx in pad..(w - pad) }?.let {
                                                PageHit(it.index, pad, (it.offset - info.viewportStartOffset).toFloat(), w - 2f * pad, it.size.toFloat())
                                            }
                                        },
                                        pageSizePt = pageSizePt,
                                        onTransform = ::transformPages,
                                        stylusSeen = { stylusSeen },
                                        onStylus = { stylusSeen = true },
                                        // The colours open over the foot of the page: out of the way as soon as a line is drawn.
                                        onDraw = { popoverTool = null }
                                    )
                                } else {
                                    Modifier
                                        .pinchBeforeScroll(::transformPages)
                                        .pointerInput(Unit) {
                                            detectTransformGestures { _, pan, zoom, _ ->
                                                scale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                                                if (scale > 1f) {
                                                    // Kept within the zoomed page (2026-11-18): it could be panned right off the screen.
                                                    val maxX = size.width * (scale - 1f) / 2f
                                                    val maxY = size.height * (scale - 1f) / 2f
                                                    offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                                    offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                                                } else {
                                                    offsetX = 0f
                                                    offsetY = 0f
                                                }
                                            }
                                        }
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                // One tap shows or hides the controls.
                                                onTap = { chrome.onTap() },
                                                // Double tap zooms in on the spot, and out again.
                                                onDoubleTap = { at ->
                                                    if (scale > 1.01f) {
                                                        scale = 1f; offsetX = 0f; offsetY = 0f
                                                    } else {
                                                        val target = STEP_IN_ZOOM
                                                        val maxX = size.width * (target - 1f) / 2f
                                                        val maxY = size.height * (target - 1f) / 2f
                                                        scale = target
                                                        offsetX = ((1f - target) * (at.x - size.width / 2f)).coerceIn(-maxX, maxX)
                                                        offsetY = ((1f - target) * (at.y - size.height / 2f)).coerceIn(-maxY, maxY)
                                                    }
                                                }
                                            )
                                        }
                                }
                            )
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            }
                    ) {
                        // Taken once here: the list builds its items later, by which time the state may already be cleared.
                        val activeRenderer = pdfRenderer
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().nestedScroll(hideOnScroll),
                            // In markup a finger draws: pages are moved with two fingers instead (see markupPointer).
                            userScrollEnabled = !markup.active,
                            // Room at the top for the bar that slides over the first page, and at the end for the strip.
                            contentPadding = PaddingValues(top = topInset + barHeight + PAGE_GAP, bottom = if (pageCount > 1) 190.dp else 96.dp),
                            verticalArrangement = Arrangement.spacedBy(PAGE_GAP)
                        ) {
                            items(count = pageCount, key = { it }, contentType = { "pdf_page" }) { index ->
                                val renderer = activeRenderer ?: return@items
                                PdfPageItem(
                                    zoom = if (index == sharpPageIndex) settledScale else 1f,
                                    renderer = renderer,
                                    renderLock = renderLock,
                                    pageCache = pageCache,
                                    pageIndex = index,
                                    pageCount = pageCount,
                                    knownAspect = pageAspects[index],
                                    awaitTurn = { firstPage.awaitTurn { index == listState.firstVisibleItemIndex } },
                                    // The page a PDF opens on gets a quick, softer picture first; scrolling draws each page once.
                                    wantsQuickPass = { !firstPage.isOpen && index == listState.firstVisibleItemIndex },
                                    onDrawn = { sharp -> firstPage.drawn(index == listState.firstVisibleItemIndex, sharp) { latestFirstPageShown() } },
                                    // Known from the draw itself: markup may start on this page before the page-size pass gets to it.
                                    onSize = { widthPt, aspect ->
                                        firstPage.drawingStarted()
                                        if (index !in pageWidthsPt) pageWidthsPt[index] = widthPt
                                        if (index !in pageAspects && aspect.isFinite() && aspect > 0f) pageAspects[index] = aspect
                                    },
                                    overlay = Modifier
                                        .searchHighlights(index, { if (isSearchActive) searchHits else emptyList() }, { currentMatchIdx }) { pageWidthsPt[index] ?: 595f }
                                        .markupLayer(index, markup, liveInk) { pageWidthsPt[index] ?: 595f }
                                )
                            }
                        }
                    }

                }
            }

            if (!hideBars && (isLoading || pdfReady)) {
                // The phone's own buttons keep the theme's background: their icons are dark in the light theme.
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars)
                        .background(MaterialTheme.colorScheme.background)
                )
            }
            if (pdfReady) {
                if (pageCount > 1) {
                    FastScrollHandle(
                        listState = listState,
                        pageCount = pageCount,
                        currentPage = currentPage,
                        visible = handleVisible,
                        onDragging = { dragging = it },
                        onJump = { index -> scope.launch { listState.scrollToItem(index) } },
                        modifier = Modifier.align(Alignment.TopEnd).fillMaxHeight().padding(top = topInset + 72.dp, bottom = 150.dp)
                    )
                }
                // "Page 3 of 18" for a moment after the page changes with the controls away, but never beside the
                // fast-scroll badge, which already shows the page (owner, 2026-12-18: the number appeared twice).
                AnimatedVisibility(
                    visible = pageFlash && !dragging && !controlsShown && !handleVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp)
                ) {
                    // A tap on the page number opens Go to page (the menu has it too).
                    val jumpLabel = stringResource(R.string.viewer_go_to_page)
                    Surface(
                        onClick = { if (pageCount > 1) showJumpDialog = true },
                        shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f), shadowElevation = 6.dp,
                        modifier = Modifier.semantics { onClick(label = jumpLabel, action = null) }
                    ) {
                        Text(
                            text = stringResource(R.string.viewer_page_counter, currentPage, pageCount),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.inverseOnSurface
                        )
                    }
                }
                // Bottom: the strip of every page over the bar of actions, or the markup toolbar.
                AnimatedVisibility(
                    visible = controlsShown && !markup.active && !isSearchActive,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val renderer = pdfRenderer
                        if (pageCount > 1 && renderer != null) {
                            // Fades when the zoom changes instead of going in one frame. Only a fade: nothing sits above the
                            // strip and the bar under it stands on the bottom edge, so nothing has to move with it.
                            val motion = rememberMotionEnabled()
                            AnimatedVisibility(
                                visible = zoomedOut,
                                enter = if (motion) fadeIn(tween(MotionTokens.SMALL_MS)) else EnterTransition.None,
                                exit = if (motion) fadeOut(tween(MotionTokens.SMALL_MS)) else ExitTransition.None
                            ) {
                                PageThumbStrip(
                                    pageCount = pageCount,
                                    currentPage = currentPage - 1,
                                    cacheKey = renderer,
                                    // Kept while the PDF is open: the strip goes away with the controls on every scroll, and
                                    // drew its pictures again each time they came back, ahead of the page being read.
                                    cache = stripThumbs,
                                    // The strip is laid out at once (the bar under it must not jump); its pictures
                                    // are asked for after the first page, see firstPage.
                                    thumbnail = { index -> firstPage.await(firstPageMaxWaitMs); renderPage(renderer, renderLock, index, 96) },
                                    marked = markup.strokes.mapTo(HashSet()) { it.page },
                                    modifier = Modifier.padding(bottom = 8.dp),
                                    onJump = { index -> scope.launch { listState.animateScrollToItem(index) } }
                                )
                            }
                        }
                        // What a PDF is opened for, each with its name: Share first, then marking it up, signing and editing
                        // (why a form or contract from another app is opened), and the rest under Tools.
                        ViewerBottomBar(
                            listOfNotNull(
                                ViewerBarAction("share", Icons.Default.Share, stringResource(R.string.common_share)) { shareSheetOpen = true },
                                ViewerBarAction("markup", Icons.Default.BorderColor, stringResource(R.string.viewer_mk_short)) {
                                    permissions.run(PdfRight.MARK_UP) { markup.active = true }
                                },
                                onOpenTool?.let { open -> ViewerBarAction("sign", Icons.Default.Draw, stringResource(R.string.edit_mode_short_sign)) { open("sign") } },
                                onOpenTool?.let { open -> ViewerBarAction("edit_pdf", Icons.Default.EditNote, stringResource(R.string.doc_edit_action_edit)) { open("edit_pdf") } },
                                if (onOpenTool != null) ViewerBarAction("tools", Icons.Default.Handyman, stringResource(R.string.nav_tab_tools)) { showToolsSheet = true }
                                else ViewerBarAction("print", Icons.Default.Print, stringResource(R.string.doc_print), printPdf)
                            )
                        )
                    }
                }
                if (markup.active) {
                    // The page used to show through behind the phone's own buttons.
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars)
                            .background(MaterialTheme.colorScheme.background)
                    )
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        popoverTool?.let { tool ->
                            MarkupPopover(
                                markup = markup,
                                tool = tool,
                                onClearPage = { popoverTool = null; showClearPage = true },
                                onDismiss = { popoverTool = null }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        MarkupToolbar(
                            markup = markup,
                            onTool = { markup.tool = it; popoverTool = null },
                            onPopover = { popoverTool = if (popoverTool == it) null else it }
                        )
                    }
                }
            }

            // The bar slides over the first page and away again; in markup it holds Back (guarded) and Save.
            AnimatedVisibility(
                visible = controlsShown,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                if (markup.active) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        title = { Text(stringResource(R.string.viewer_mk_title), fontWeight = FontWeight.Bold) },
                        navigationIcon = {
                            IconButton(onClick = leaveMarkup) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                            }
                        },
                        actions = {
                            Button(
                                onClick = { popoverTool = null; showSaveSheet = true },
                                enabled = markup.hasChanges,
                                modifier = Modifier.heightIn(min = 48.dp).padding(end = 8.dp).testTag("viewer_markup_save")
                            ) { Text(stringResource(R.string.common_save)) }
                        }
                    )
                } else {
                    normalTopBar()
                }
            }
        }

        // Composed even when markup mode has ended: a saved copy's "Saved as" dialog shows after markup.reset() (M2).
        MarkupSaveFlow(
            markup = markup,
            pdfUri = pdfUri,
            openedFile = openedFile,
            password = acceptedPassword?.takeIf { openedFile != null },
            title = title,
            pageSizePt = pageSizePt,
            sheetRequested = showSaveSheet,
            onSheetDismiss = { showSaveSheet = false },
            snackbar = snackbarHostState,
            onFinished = { reload ->
                markup.reset()
                if (reload) reloadKey++
            },
            permissionsPassword = { permissions.accepted }
        )
        if (markup.active) {
            if (showDiscard) {
                CompositionLocalProvider(LocalEditedFile provides EditedFile(title.takeIf { it.isNotBlank() })) {
                    UnsavedChangesSheet(
                        body = unsavedBody(markup.strokes.mapTo(HashSet()) { it.page }.size),
                        onSave = { showDiscard = false; showSaveSheet = true },
                        onDiscard = { showDiscard = false; markup.reset() },
                        onKeepEditing = { showDiscard = false }
                    )
                }
            }
            if (showClearPage) {
                AlertDialog(
                    onDismissRequest = { showClearPage = false },
                    title = { Text(stringResource(R.string.viewer_mk_clear_title)) },
                    text = { Text(stringResource(R.string.viewer_mk_clear_body, currentPage)) },
                    confirmButton = {
                        TextButton(onClick = { showClearPage = false; markup.clearPage(currentPage - 1) }) {
                            Text(stringResource(R.string.viewer_mk_clear_confirm), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = { TextButton(onClick = { showClearPage = false }) { Text(stringResource(R.string.common_cancel)) } }
                )
            }
        }

        if (showToolsSheet && onOpenTool != null) {
            ViewerToolsSheet(
                rows = VIEWER_TOOLS.map { tool -> ViewerBarAction(tool.id, tool.icon, stringResource(tool.label)) { onOpenTool(tool.id) } } +
                    ViewerBarAction("print", Icons.Default.Print, stringResource(R.string.viewer_print_save_as_pdf), printPdf),
                onDismiss = { showToolsSheet = false }
            )
        }
        if (shareSheetOpen && !needsPassword) {
            ViewerShare(
                source = openedFile?.let { Uri.fromFile(it) } ?: pdfUri,
                original = pdfUri,
                title = title,
                pageCount = pageCount,
                thumbnail = { index ->
                    val renderer = pdfRenderer
                    if (renderer == null) null else withContext(Dispatchers.IO) { renderPage(renderer, renderLock, index, 120) }
                },
                onShareOriginal = onShare,
                onDismiss = { shareSheetOpen = false },
                // Set only once the PDF was opened with a password: copies made from the unlocked copy are locked again.
                password = acceptedPassword?.takeIf { openedFile != null },
                permissions = permissions
            )
        }
        PdfPermissionDialog(permissions)
        if (needsPassword) {
            PdfPasswordDialog(
                error = passwordError,
                onCancel = onBack,
                onSubmit = { password ->
                    val source = lockedFile ?: return@PdfPasswordDialog
                    // A second tap while the first attempt runs would open a second renderer.
                    if (unlocking) return@PdfPasswordDialog
                    unlocking = true
                    scope.launch(Dispatchers.IO) {
                        try {
                            val unlocked = File(context.cacheDir, "view_unlocked_${System.currentTimeMillis()}.pdf")
                            tempFiles += unlocked
                            PdfSecurity.unlock(source, unlocked, password)
                            openRenderer(unlocked)
                            acceptedPassword = password
                            passwordError = null
                            needsPassword = false
                        } catch (error: InvalidPasswordException) {
                            passwordError = resources.getString(R.string.viewer_wrong_password)
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            passwordError = resources.getString(R.string.viewer_could_not_open_file)
                        } finally {
                            unlocking = false
                        }
                    }
                }
            )
        }

        if (showSearchResults && isSearchActive && searchHits.isNotEmpty()) {
            SearchResultsSheet(
                query = searchQuery.trim(),
                hits = searchHits,
                current = currentMatchIdx,
                pageCount = pageCount,
                onPick = { i ->
                    showSearchResults = false
                    currentMatchIdx = i
                    scope.launch { scrollToHit(searchHits[i]) }
                },
                onDismiss = { showSearchResults = false }
            )
        }
        if (showJumpDialog) {
            JumpToPageDialog(
                pageCount = pageCount,
                currentPage = currentPage,
                onDismiss = { showJumpDialog = false },
                onJump = { pageNum ->
                    showJumpDialog = false
                    scope.launch {
                        listState.scrollToItem((pageNum - 1).coerceIn(0, pageCount - 1))
                    }
                }
            )
        }
    }
}

@Composable
private fun PdfPageItem(
    zoom: Float,
    renderer: PdfRenderer,
    renderLock: Mutex,
    pageCache: LruCache<Int, Bitmap>,
    pageIndex: Int,
    pageCount: Int,
    knownAspect: Float? = null,
    /** Suspends until this page may ask for the renderer; asked off the main thread, before each full-size draw. */
    awaitTurn: suspend () -> Unit = {},
    /** Whether this page, still blank, should show a quick picture at lower resolution while the sharp one is drawn. */
    wantsQuickPass: () -> Boolean = { false },
    /**
     * This page has a picture: sharp, or (false) the quick one. A page that cannot be drawn counts as sharp, so nothing
     * waits for it; a render that was cancelled is not reported.
     */
    onDrawn: (sharp: Boolean) -> Unit = {},
    /** The page's width in points and its width / height, known once it is being drawn. */
    onSize: (widthPt: Float, aspect: Float) -> Unit = { _, _ -> },
    overlay: Modifier = Modifier
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var sharp by remember { mutableStateOf<Bitmap?>(null) }
    // The file [bitmap] was drawn from: a picture of this file is worth keeping when a redraw fails, another file's is not.
    val drawnFrom = remember { AtomicReference<PdfRenderer?>(null) }
    var isPageLoading by remember { mutableStateOf(true) }
    var aspectRatio by remember { mutableFloatStateOf(knownAspect ?: 0.707f) }
    LaunchedEffect(knownAspect) { if (knownAspect != null) aspectRatio = knownAspect }
    var widthPx by remember { mutableIntStateOf(0) }
    // The effects below work with the width they are keyed on. Reading widthPx itself, the effect of the first composition
    // (width 0) could start after the layout had set it, draw, and be cancelled a frame later by the one keyed on the real
    // width: the opening page's quick picture was drawn for nothing and its sharp one queued behind the page below.
    val drawWidth = widthPx

    // Keyed on the renderer too: after a password unlock the same page index belongs to a different file.
    // Drawn at 1.5x the page's width on screen (a fixed 1440 px left small print soft on high-density phones).
    LaunchedEffect(renderer, pageIndex, drawWidth) {
        if (drawWidth == 0) return@LaunchedEffect
        val targetW = (drawWidth * 1.5f).toInt().coerceIn(720, 2400)
        // A cached page counts as sharp enough when it is as wide as renderPage would make it now: that width is capped
        // by the pixel budget, so on a tablet or in landscape (and for receipts) comparing with targetW alone never
        // matched, and every page scrolled back into view was rendered again.
        pageCache[pageIndex]?.takeIf { it.width >= minOf(targetW, cappedPageWidth(it.width.toFloat() / it.height.toFloat())) - 1 }?.let { cached ->
            bitmap = cached
            drawnFrom.set(renderer)
            aspectRatio = cached.width.toFloat() / cached.height.toFloat()
            isPageLoading = false
            onDrawn(true)
            return@LaunchedEffect
        }
        withContext(BackgroundWork.viewerPages) {
            var quick: Bitmap? = null
            try {
                isPageLoading = bitmap == null
                awaitTurn()
                val quickWidth = if (bitmap == null && wantsQuickPass()) drawWidth / 2 else 0
                // One page at a time: PdfRenderer throws if a second page is opened before the first is closed,
                // which is what left most pages blank when several were on screen.
                val bmp = renderPage(
                    renderer, renderLock, pageIndex, targetW, quickWidth = quickWidth,
                    // Never cached: a page scrolled back to must not come back soft.
                    onQuick = { quick = it; bitmap = it; drawnFrom.set(renderer); onDrawn(false) }
                ) { widthPt, aspect -> aspectRatio = aspect; onSize(widthPt, aspect) }
                pageCache.put(pageIndex, bmp)
                bitmap = bmp
                drawnFrom.set(renderer)
                onDrawn(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Throwable) {
                // Out of memory too: one page that cannot be drawn shows blank (or its quick picture, when that much
                // worked) instead of closing the app. Drawn again at another width (the phone was turned), it keeps the
                // picture it had.
                bitmap = quick ?: bitmap.takeIf { drawnFrom.get() === renderer }
                onDrawn(true)
            } finally {
                isPageLoading = false
            }
        }
    }

    // Zoomed in: redraw this page at the zoomed resolution so text stays crisp, within a memory budget. Not cached;
    // dropped again when zoomed back out or the page scrolls away.
    LaunchedEffect(renderer, pageIndex, drawWidth, zoom) {
        if (zoom < 1.2f || drawWidth == 0) {
            sharp = null
            return@LaunchedEffect
        }
        val wanted = (drawWidth * zoom * 1.25f).toInt()
        val maxW = cappedPageWidth(aspectRatio, ZOOM_PIXEL_BUDGET)
        val targetW = minOf(wanted, maxW)
        if (targetW <= (bitmap?.width ?: 0)) {
            sharp = null
            return@LaunchedEffect
        }
        // Rendered within the zoom budget: renderPage used to cap it at the normal page budget, so a page already
        // drawn at that cap was rendered again at the same size, gaining nothing.
        sharp = withContext(BackgroundWork.viewerPages) {
            runCatching { renderPage(renderer, renderLock, pageIndex, targetW, ZOOM_PIXEL_BUDGET) }.getOrNull()
        }
    }

    // The sheet as it is: square corners and the screen's full width, so nothing of the page is cut off or shrunk.
    Surface(modifier = Modifier.fillMaxWidth(), shape = RectangleShape, color = Color.White) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .background(Color.White)
                .onSizeChanged { widthPx = it.width }
                .then(overlay),
            contentAlignment = Alignment.Center
        ) {
            val shown = sharp ?: bitmap
            if (shown != null) {
                Image(
                    bitmap = shown.asImageBitmap(),
                    contentDescription = stringResource(R.string.viewer_page_of, pageIndex + 1, pageCount),
                    modifier = Modifier.fillMaxSize(),
                    filterQuality = FilterQuality.High
                )
            } else if (isPageLoading) {
                // The page being read while it renders. A page that is ready in a blink shows only its white paper.
                if (rememberDelayedVisibility(true)) PageOutline(Modifier.fillMaxSize())
            }
        }
    }
}

/** What the pages lie on: near black, so where a page ends is plain in the light theme and the dark one. */
internal val ViewerDesk = Color(0xFF17191E)

/** The strip of desk between two pages. */
private val PAGE_GAP = 8.dp

/**
 * The match to go to for "next": the first page after the one on screen ([currentPage], 0-based), wrapping to the first
 * match past the end. [matches] are page indices, ascending. Going by the page on screen (not by the last match visited)
 * keeps Next sensible after the reader has scrolled away from the match.
 */
internal fun nextMatchIndex(matches: List<Int>, currentPage: Int): Int =
    matches.indexOfFirst { it > currentPage }.takeIf { it >= 0 } ?: 0

/**
 * One match on from [current] (wrapping), when that match's page is still on screen: near the end of the file the
 * last pages can never reach the top, so going by the page on screen kept returning to the same match (F293). Null
 * when the reader has scrolled away, so the page on screen decides as before.
 */
private fun steppedMatchIndex(matches: List<Int>, current: Int, step: Int, listState: LazyListState): Int? {
    val page = matches.getOrNull(current) ?: return null
    if (listState.layoutInfo.visibleItemsInfo.none { it.index == page }) return null
    return Math.floorMod(current + step, matches.size)
}

/**
 * The match a new search starts at: the first on or after the page being read ([currentPage], 0-based), wrapping to
 * the first match when none is left after it. 0 when there are no matches.
 */
internal fun firstMatchFrom(matches: List<Int>, currentPage: Int): Int =
    matches.indexOfFirst { it >= currentPage }.takeIf { it >= 0 } ?: 0

/**
 * Why a search found nothing, as a string resource, or null when it found something. [texts] are the page texts read
 * (null when none were read). A PDF whose pages are all blank has no text layer (a scan), which is not the same as the
 * word being missing; [failed] means the file could not be read at all.
 */
internal fun searchNotice(texts: List<String>?, failed: Boolean, matches: List<Int>): Int? =
    searchNoticeFor(if (texts.isNullOrEmpty()) null else texts.any { it.isNotBlank() }, failed, matches)

/** [searchNotice] for a read text index: [hasText] is null when nothing was read, false for a scan without OCR. */
internal fun searchNoticeFor(hasText: Boolean?, failed: Boolean, matches: List<Int>): Int? = when {
    matches.isNotEmpty() -> null
    failed -> R.string.viewer_search_failed
    hasText == false -> R.string.viewer_search_no_text
    else -> R.string.viewer_no_matches
}

/** The match to go to for "previous": the last page before the one on screen, wrapping to the last match. */
internal fun previousMatchIndex(matches: List<Int>, currentPage: Int): Int =
    matches.indexOfLast { it < currentPage }.takeIf { it >= 0 } ?: matches.lastIndex


/**
 * How long the strip's pictures and the page-size pass wait for the first page before going ahead anyway, so a first
 * page that is never laid out (or is very slow to ask) cannot leave them undone.
 */
internal const val FIRST_PAGE_MAX_WAIT_MS = 1_500L

/**
 * Holds back the work that shares the renderer with the page a PDF opens on. Pages report from the render threads, so
 * everything here is safe to call from any thread.
 */
internal class FirstPageGate {
    private val opened = CompletableDeferred<Unit>()
    private val turn = CompletableDeferred<Unit>()
    private val shown = AtomicBoolean(false)
    private val lowerPageDrawn = AtomicBoolean(false)

    val isOpen: Boolean get() = opened.isCompleted

    /**
     * A page has a picture, [sharp] or quick. The page at the top of the screen counts ([atTop]); so does a second page
     * drawn lower down, for a reader who scrolled the first one away before it was ready. [onShown] is called once, for
     * the first picture that counts; the gate opens with the first sharp one.
     */
    fun drawn(atTop: Boolean, sharp: Boolean, onShown: () -> Unit) {
        if (!atTop && lowerPageDrawn.compareAndSet(false, true)) return
        if (shown.compareAndSet(false, true)) onShown()
        if (sharp) open()
    }

    /**
     * For the other pages laid out with the first one: the one below it, and on a remembered page the one above, which
     * lies hidden under the top bar and asked first. They may ask once the page at the top has the renderer
     * ([drawingStarted]), so they come right after it and before the strip's pictures, or when one of them has been
     * scrolled to the top itself.
     */
    suspend fun awaitTurn(atTop: () -> Boolean) {
        if (turn.isCompleted || atTop()) return
        coroutineScope {
            val scrolledTo = launch { snapshotFlow(atTop).first { it }; turn.complete(Unit) }
            turn.await()
            scrolledTo.cancel()
        }
    }

    /** A page holds the renderer now. */
    fun drawingStarted() { turn.complete(Unit) }

    private fun open() {
        turn.complete(Unit)
        opened.complete(Unit)
    }

    /** Waits for the gate, but never longer than [maxWaitMs]: after that it is open for everyone. */
    suspend fun await(maxWaitMs: Long) {
        if (withTimeoutOrNull(maxWaitMs) { opened.await() } == null) open()
    }
}

/** Largest page bitmap at normal size, in pixels (about 24 MB as ARGB). */
private const val PAGE_PIXEL_BUDGET = 6_000_000f

/** The most a page is enlarged, and what a double tap or Zoom in goes to. */
private const val MAX_ZOOM = 3.5f

/**
 * Gives a gesture to [onTransform] from its second finger on, before the list inside sees it: the list follows one finger
 * and took an up-and-down pinch for a scroll (R61). A gesture of one finger passes through untouched.
 */
private fun Modifier.pinchBeforeScroll(onTransform: (pan: Offset, zoom: Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var pinching = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) pinching = true
            if (pinching) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoom != 1f || pan != Offset.Zero) onTransform(pan, zoom)
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}
private const val STEP_IN_ZOOM = 2.2f

/** The zoom a key press asks for, from [scale]: Ctrl with + (or the = on its key), - or 0; null for any other key. */
internal fun zoomForKey(event: KeyEvent, scale: Float): Float? {
    if (event.action != KeyEvent.ACTION_DOWN || !event.isCtrlPressed || event.isAltPressed) return null
    return when (event.keyCode) {
        KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> (scale * 1.25f).coerceAtMost(MAX_ZOOM)
        KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> (scale / 1.25f).coerceAtLeast(1f)
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> 1f
        else -> null
    }
}

/** Largest zoomed page bitmap, in pixels (about 40 MB as ARGB). */
private const val ZOOM_PIXEL_BUDGET = 10_000_000f

/** The widest a page of [aspect] (width / height) is rendered within [budget] pixels. */
private fun cappedPageWidth(aspect: Float, budget: Float = PAGE_PIXEL_BUDGET): Int = sqrt(budget * aspect).toInt()

/**
 * Renders one page [targetW] px wide on white, within [pixelBudget]; reports the page's width in points and its aspect
 * ratio. With a [quickWidth], a picture that wide goes to [onQuick] first, unless the page itself is not even twice as
 * wide: both are drawn while the page is open, so nothing waiting for the lock comes between them.
 */
private suspend fun renderPage(
    renderer: PdfRenderer,
    renderLock: Mutex,
    pageIndex: Int,
    targetW: Int,
    pixelBudget: Float = PAGE_PIXEL_BUDGET,
    quickWidth: Int = 0,
    onQuick: (Bitmap) -> Unit = {},
    onSize: (widthPt: Float, aspect: Float) -> Unit = { _, _ -> }
): Bitmap =
    renderLock.withLock {
        renderer.openPage(pageIndex).use { page ->
            val aspect = page.width.toFloat() / page.height.toFloat()
            onSize(page.width.toFloat(), aspect)
            // Capped by pixels as well as width: a receipt or long strip (1:10) asked for 2400 x 24000, about 230 MB,
            // and the viewer crashed out of memory (F293).
            val width = minOf(targetW, cappedPageWidth(aspect, pixelBudget)).coerceAtLeast(1)
            if (quickWidth in 1..width / 2) {
                onQuick(page.drawOnWhite(quickWidth, aspect))
                // Scrolled away or turned meanwhile: the sharp picture is not wanted any more.
                currentCoroutineContext().ensureActive()
            }
            page.drawOnWhite(width, aspect)
        }
    }

private fun PdfRenderer.Page.drawOnWhite(width: Int, aspect: Float): Bitmap {
    val bmp = createBitmap(width, (width / aspect).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.WHITE)
    render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    // Handed to the graphics chip from this thread, not in the frame that first shows the page (some 15 MB on a phone).
    bmp.prepareToDraw()
    return bmp
}

/** The page a typed number leads to, or null when it is not a page of this file. */
internal fun jumpTarget(text: String, pageCount: Int): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..pageCount }

/** The body of [JumpToPageDialog], apart from its window, so a layout test can render the real field. */
@Composable
internal fun JumpToPageFields(textValue: String, onTextChange: (String) -> Unit, isError: Boolean, pageCount: Int, onDone: () -> Unit) {
    Column {
        Text(stringResource(R.string.viewer_enter_page_number, pageCount), style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = textValue,
            onValueChange = onTextChange,
            isError = isError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.testTag(JUMP_PAGE_FIELD_TAG),
            label = { Text(stringResource(R.string.viewer_page_number_label)) }
        )
        if (isError) {
            Text(
                stringResource(R.string.viewer_page_number_error, pageCount),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

/** The body of [PdfPasswordDialog], apart from its window, so a layout test can render the real field. */
@Composable
internal fun PdfPasswordFields(
    password: String, onPasswordChange: (String) -> Unit, error: String?, onDone: () -> Unit,
    body: String = stringResource(R.string.viewer_password_body), label: String = stringResource(R.string.viewer_password_label)
) {
    var passwordVisible by remember { mutableStateOf(false) }
    Column {
        Text(body, style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            singleLine = true,
            isError = error != null,
            label = { Text(label) },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            // A password type (even while shown) keeps the keyboard from learning the password or suggesting it later.
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            trailingIcon = { PasswordEye(passwordVisible) { passwordVisible = !passwordVisible } },
            modifier = Modifier.testTag(VIEWER_PASSWORD_FIELD_TAG)
        )
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

internal const val JUMP_PAGE_FIELD_TAG = "viewer-jump-page-field"
private const val SEARCH_FIELD_MAX_FONT_SCALE = 1.1f
internal const val SEARCH_FIELD_TAG = "viewer-search-field"
internal const val SEARCH_NOTICE_TAG = "viewer-search-notice"
internal const val VIEWER_PASSWORD_FIELD_TAG = "viewer-password-field"

@Composable
internal fun JumpToPageDialog(
    pageCount: Int,
    currentPage: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    var textValue by remember { mutableStateOf(currentPage.toString()) }
    var isError by remember { mutableStateOf(false) }
    // One check for the Jump button and the keyboard's Done key (F427).
    val submit: () -> Unit = { jumpTarget(textValue, pageCount)?.let(onJump) ?: run { isError = true } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viewer_go_to_page)) },
        text = {
            JumpToPageFields(textValue, { textValue = it; isError = false }, isError, pageCount, onDone = submit)
        },
        confirmButton = {
            TextButton(onClick = submit) {
                Text(stringResource(R.string.viewer_jump))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
internal fun PdfPasswordDialog(error: String?, onCancel: () -> Unit, onSubmit: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.viewer_password_required)) },
        text = {
            PdfPasswordFields(password, { password = it }, error, onDone = { if (password.isNotEmpty()) onSubmit(password) })
        },
        confirmButton = { TextButton(enabled = password.isNotEmpty(), onClick = { onSubmit(password) }) { Text(stringResource(R.string.viewer_open)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** A tool the viewer's menu opens on the PDF on screen, labelled with the name its Tools card or the viewer already uses. */
private class ViewerTool(val id: String, val label: Int, val icon: ImageVector)

/** The tools under the bar's Tools; Sign and Edit are on the bar itself. */
private val VIEWER_TOOLS = listOf(
    ViewerTool("fill", R.string.tools_card_fill, Icons.AutoMirrored.Filled.FactCheck),
    ViewerTool("compress", R.string.viewer_compress_pdf, Icons.Default.Compress),
    ViewerTool("protect", R.string.viewer_protect_with_password, Icons.Default.Lock)
)

/** The pages of an opened PDF (shown once a renderer is open). */
internal const val VIEWER_PAGES_TAG = "viewer_pages"

/** The menu's Keep screen on row: a switch, not a tick. */
internal const val KEEP_SCREEN_ON_TAG = "viewer_keep_screen_on"
