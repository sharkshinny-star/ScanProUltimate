package com.example.scanpro.feature.tools.image

import com.example.scanpro.feature.tools.edit.ToolDemoDialog
import com.example.scanpro.feature.tools.edit.ToolDemoMenuItem
import com.example.scanpro.core.designsystem.barTonalElevation
import com.example.scanpro.feature.tools.pages.OrganizerBanner
import androidx.compose.ui.res.pluralStringResource
import com.example.scanpro.feature.tools.kept.PROTECTED_PICTURES
import com.example.scanpro.feature.tools.kept.pictureFolder
import com.example.scanpro.feature.tools.kept.LocalWorkKeeping
import com.example.scanpro.feature.tools.kept.imagesPayload
import com.example.scanpro.feature.tools.kept.WorkDraft
import com.example.scanpro.feature.tools.kept.KeepWork
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.designsystem.scenes.LoadingArea
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.feature.tools.PageAction
import com.example.scanpro.feature.tools.PageActionsSheet
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.pages.ReorderHintBanner
import com.example.scanpro.feature.tools.pages.actions
import com.example.scanpro.core.ui.launchOrExplain
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.memory.MemoryTrim
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import com.example.scanpro.core.designsystem.scenes.LoadingShimmer
import com.example.scanpro.core.designsystem.scenes.ProcessingAnimation
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.heading
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import com.example.scanpro.R
import com.example.scanpro.core.ui.AddMoreCell
import com.example.scanpro.core.ui.FilterStrip
import com.example.scanpro.feature.tools.ToolScanPages
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.core.ui.CropEditorDialog
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.example.scanpro.core.designsystem.DragHintLayout
import com.example.scanpro.work.CacheCleaner
import kotlinx.coroutines.sync.Mutex
import com.example.scanpro.core.designsystem.MainButton

/**
 * One picked photo in the Images to PDF editor. [file] is what goes into the PDF; [original] is the photo
 * untouched; [unstyled] holds the latest crop/rotation before any [filter] so changing filters never stacks quality loss.
 */
internal data class OrderedImage(
    val id: String = UUID.randomUUID().toString(),
    val file: File,
    val name: String,
    /** The picked photo, untouched: Reset goes back to this. */
    val original: File = file,
    val rotation: Int = 0,
    val filter: PageFilter = PageFilter.ORIGINAL,
    val unstyled: File = file
) {
    val isEdited: Boolean get() = file != original || unstyled != original || rotation != 0 || filter != PageFilter.ORIGINAL
}

internal fun encodeOrderedImages(list: List<OrderedImage>): List<Any> =
    list.flatMap { listOf(it.id, it.file.absolutePath, it.name, it.original.absolutePath, it.rotation, it.filter.name, it.unstyled.absolutePath) }

internal fun decodeOrderedImages(saved: List<Any>): List<OrderedImage> =
    saved.chunked(7).mapNotNull { chunk ->
        if (chunk.size < 7) return@mapNotNull null
        val id = chunk[0] as? String ?: return@mapNotNull null
        val filePath = chunk[1] as? String ?: return@mapNotNull null
        val name = chunk[2] as? String ?: return@mapNotNull null
        val originalPath = chunk[3] as? String ?: return@mapNotNull null
        val rotation = (chunk[4] as? Number)?.toInt() ?: (chunk[4] as? String)?.toIntOrNull() ?: 0
        val filter = (chunk[5] as? String)?.let { nameStr -> PageFilter.entries.firstOrNull { it.name == nameStr } } ?: PageFilter.ORIGINAL
        val unstyledPath = chunk[6] as? String ?: filePath
        OrderedImage(id, File(filePath), name, File(originalPath), rotation, filter, File(unstyledPath))
    }

internal val OrderedImageListSaver = listSaver<SnapshotStateList<OrderedImage>, Any>(
    save = { list -> encodeOrderedImages(list) },
    restore = { saved -> mutableStateListOf<OrderedImage>().apply { addAll(decodeOrderedImages(saved)) } }
)

/**
 * Arranges the photos before they become a PDF. Each photo is a portrait page card that shows its real shape (so a
 * crop is visible), press-and-hold picks it up to drag, and a tap opens everything else (crop, rotate, move, reset,
 * remove) in one sheet. Working on a photo shows a progress veil over the grid instead of replacing it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImagesToPdfEditor(
    initialUris: List<Uri>,
    displayName: (Uri) -> String,
    onDismiss: () -> Unit,
    /** Kept work gone on with: the pictures as they were arranged. */
    startWith: List<OrderedImage>? = null,
    onConfirm: (List<Uri>) -> Unit,
    /** Opens the camera for more pages; they come back as [scanned]. Null where there is no camera. */
    onScan: (() -> Unit)? = null,
    /** Pages the camera handed back, until [onScannedAdded] says they are among the pages here. */
    scanned: ToolScanPages? = null,
    drawScan: suspend (ToolScanPages) -> Pair<File, List<Uri>> = { throw IllegalStateException("no camera") },
    onScannedAdded: (added: Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keeping = LocalWorkKeeping.current
    // With the kept work, so the arranged pictures are still there after the app was closed.
    val keptDirPath = rememberSaveable { (keeping?.pictureFolder() ?: File(context.cacheDir, "img2pdf_order_${UUID.randomUUID()}")).apply {
        mkdirs()
        // R288: a killed app can restore this screen, so the cleaner keeps the pictures a day, not an hour.
        runCatching { File(this, CacheCleaner.RESTORABLE_MARKER).createNewFile() }
    }.absolutePath }
    // Pages of a protected PDF, and everything made after them, stay in the cache, and such work is not kept: nothing
    // that shows what it holds may outlive the app (F787). The cleaner keeps the pictures a day, as above.
    val protectedDirPath = rememberSaveable { File(context.cacheDir, "$PROTECTED_PICTURES${UUID.randomUUID()}").absolutePath }
    var holdsProtected by rememberSaveable { mutableStateOf(initialUris.any { it.scheme == "file" && it.path.orEmpty().contains("/$PROTECTED_PICTURES") }) }
    fun protectedDir() = File(protectedDirPath).apply { mkdirs(); runCatching { File(this, CacheCleaner.RESTORABLE_MARKER).createNewFile() } }
    val stagingDir = remember(keptDirPath, holdsProtected) { if (holdsProtected) protectedDir() else File(keptDirPath).apply { mkdirs() } }

    val order = rememberSaveable(saver = OrderedImageListSaver) { mutableStateListOf<OrderedImage>().apply { startWith?.let(::addAll) } }
    val photos = remember { photoCache() }
    var isLoading by remember { mutableStateOf(false) }
    // Jobs still running on the photos: "Rotate all" starts one per photo, and the first to finish used to switch the
    // veil off and enable Continue while the others were still writing their files (F211).
    var pendingJobs by remember { mutableIntStateOf(0) }
    val isProcessing = pendingJobs > 0
    var croppingItem by remember { mutableStateOf<OrderedImage?>(null) }
    var cropFailed by rememberSaveable { mutableStateOf(false) }
    var actionItem by remember { mutableStateOf<OrderedImage?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var demoOpen by rememberSaveable { mutableStateOf(false) }
    // Anything moved, cropped, rotated, added or removed: closing then asks first.
    var changed by rememberSaveable { mutableStateOf(startWith != null) }
    // Tracks whether initialUris were already staged so removing every image and rotating does not re-import them.
    var initialLoaded by rememberSaveable { mutableStateOf(startWith != null) }
    // The pictures as they were first loaded: moved back to that order with nothing else done is no change.
    var startIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    // Pictures of the last pick that could not be read. The next step only gets the copies made here, so it cannot count them.
    var leftOut by rememberSaveable { mutableIntStateOf(0) }

    suspend fun stage(uri: Uri, tag: Int): OrderedImage? = withContext(Dispatchers.IO) {
        var file: File? = null
        try {
            val name = displayName(uri)
            val ext = name.substringAfterLast('.', "")
                .filter { it.isLetterOrDigit() }
                .takeIf { it.isNotBlank() && it.length <= 8 }
                ?: "jpg"
            val dest = File(stagingDir, "item_${tag}_${UUID.randomUUID()}.$ext")
            file = dest
            context.contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
            if (dest.length() > 0 && ImageProcessor.imageAspect(dest.absolutePath) != null) OrderedImage(file = dest, name = name)
            else { dest.delete(); null }
        } catch (cancelled: CancellationException) {
            file?.delete()
            throw cancelled
        } catch (_: Throwable) {
            file?.delete()
            null
        }
    }

    val addImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            pendingJobs++
            leftOut = 0
            scope.launch {
                try {
                    val base = order.size
                    val added = uris.mapIndexedNotNull { i, uri -> stage(uri, base + i) }
                    order.addAll(added)
                    leftOut = uris.size - added.size
                    if (added.isNotEmpty()) changed = true
                } finally {
                    pendingJobs--
                }
            }
        }
    }

    // Pages the camera scanned, with the outline and filter chosen there, go after the last page. The photos stay under
    // "Unsaved scans" until the PDF is written, so closing the app here loses nothing.
    LaunchedEffect(scanned) {
        val scan = scanned ?: return@LaunchedEffect
        pendingJobs++
        try {
            snapshotFlow { isLoading || !initialLoaded }.first { !it }
            leftOut = 0
            val (dir, drawn) = drawScan(scan)
            val added = try {
                drawn.mapIndexedNotNull { i, uri -> stage(uri, order.size + i) }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { dir.deleteRecursively() }
            }
            order.addAll(added)
            leftOut = drawn.size - added.size
            if (added.isNotEmpty()) changed = true
            onScannedAdded(added.isNotEmpty())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            onScannedAdded(false)
        } finally {
            pendingJobs--
        }
    }

    // One sheet for every way to add pages: from the empty page after the last one, the plus at the top and the empty state.
    var adding by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    var addingPdf by rememberSaveable { mutableStateOf<Uri?>(null) }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) addingPdf = uri }
    if (adding) PageActionsSheet(
        title = stringResource(R.string.tools_add_more),
        subtitle = null,
        onDismiss = { adding = false },
        actions = listOfNotNull(
            PageAction(Icons.Default.PhotoLibrary, stringResource(R.string.tools_add_more_photos)) { addImages.launchOrExplain(context, "image/*") },
            onScan?.let { scan -> PageAction(Icons.Default.PhotoCamera, stringResource(R.string.tools_add_more_camera)) { adding = false; scan() } },
            PageAction(Icons.Default.PictureAsPdf, stringResource(R.string.tools_add_more_pdf)) { pickPdf.launchOrExplain(context, arrayOf("application/pdf")) }
        )
    )

    LaunchedEffect(initialUris) {
        if (!initialLoaded && order.isEmpty()) {
            isLoading = true
            try {
                val loaded = initialUris.mapIndexedNotNull { i, uri -> stage(uri, i) }
                order.clear()
                order.addAll(loaded)
                startIds = ArrayList(loaded.map { it.id })
                leftOut = initialUris.size - loaded.size
                initialLoaded = true
            } finally {
                isLoading = false
            }
        }
    }

    val finishAndClean = {
        val dir = stagingDir
        // Kept work is the screen's to remove: Undo can still bring the pictures back.
        if (keeping == null || holdsProtected) Thread { dir.deleteRecursively() }.start()
        onDismiss()
    }
    // Pictures that come back from the options page are this editor's own copies, with the work already in them.
    val carried = remember(initialUris) { initialUris.any { it.scheme == "file" && it.path.orEmpty().contains("/img2pdf_order_") } }
    val confirm = { onConfirm(order.map { Uri.fromFile(it.file) }) }
    val guard = rememberLeaveGuard(
        { carried || (changed && (order.map { it.id } != startIds || order.any { it.isEdited })) }, finishAndClean,
        onSave = confirm.takeIf { !isLoading && !isProcessing && order.isNotEmpty() }
    )
    val requestClose = guard::close
    KeepWork(order.toList(), changed, holdsProtected, ready = !isLoading && initialLoaded) {
        val now = order.toList()
        if (now.isNotEmpty() && !holdsProtected && guard.hasChanges()) WorkDraft({ 0 }) { imagesPayload(now) } else null
    }

    // One job at a time, each from the picture as it is when the job starts: two quick Rotate taps both turned the
    // original, so one turn was lost while the count said 180 (F290).
    val jobLock = remember { Mutex() }

    suspend fun applyGeometry(id: String, addRotation: Int = 0, makeUnstyled: (File) -> File) = jobLock.withLock {
        val item = order.firstOrNull { it.id == id } ?: return@withLock
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val newUnstyled = makeUnstyled(item.unstyled)
                val newFinal = if (item.filter == PageFilter.ORIGINAL) {
                    newUnstyled
                } else {
                    try {
                        File(stagingDir, "filtered_${UUID.randomUUID()}.jpg").also {
                            ImageProcessor.applyFilterToFile(newUnstyled, it, item.filter)
                        }
                    } catch (error: Throwable) {
                        if (newUnstyled != item.original) newUnstyled.delete()
                        throw error
                    }
                }
                newUnstyled to newFinal
            }
        }
        result.onSuccess { (newUnstyled, newFinal) ->
            val idx = order.indexOfFirst { it.id == id }
            if (idx != -1) {
                val currentItem = order[idx]
                val prevFile = currentItem.file
                val prevUnstyled = currentItem.unstyled
                val original = currentItem.original
                order[idx] = currentItem.copy(
                    file = newFinal,
                    unstyled = newUnstyled,
                    rotation = (currentItem.rotation + addRotation) % 360
                )
                changed = true
                withContext(Dispatchers.IO) {
                    if (prevFile != original && prevFile != newFinal && prevFile != newUnstyled) prevFile.delete()
                    if (prevUnstyled != original && prevUnstyled != newFinal && prevUnstyled != newUnstyled && prevUnstyled != prevFile) prevUnstyled.delete()
                }
            } else {
                withContext(Dispatchers.IO) {
                    if (newFinal != item.original) newFinal.delete()
                    if (newUnstyled != item.original && newUnstyled != newFinal) newUnstyled.delete()
                }
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            cropFailed = true
        }
    }

    suspend fun applyFilterToItem(id: String, chosen: PageFilter) = jobLock.withLock {
        val item = order.firstOrNull { it.id == id } ?: return@withLock
        if (item.filter == chosen) return@withLock
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (chosen == PageFilter.ORIGINAL) {
                    item.unstyled
                } else {
                    File(stagingDir, "filtered_${UUID.randomUUID()}.jpg").also {
                        ImageProcessor.applyFilterToFile(item.unstyled, it, chosen)
                    }
                }
            }
        }
        result.onSuccess { dest ->
            val idx = order.indexOfFirst { it.id == id }
            if (idx != -1) {
                val currentItem = order[idx]
                val previous = currentItem.file
                val original = currentItem.original
                val unstyled = currentItem.unstyled
                order[idx] = currentItem.copy(file = dest, filter = chosen)
                changed = true
                if (previous != original && previous != unstyled && previous != dest) {
                    withContext(Dispatchers.IO) { previous.delete() }
                }
            } else if (dest != item.unstyled && dest != item.original) {
                withContext(Dispatchers.IO) { dest.delete() }
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            cropFailed = true
        }
    }

    fun applyFilter(id: String, chosen: PageFilter) {
        pendingJobs++
        scope.launch {
            try {
                applyFilterToItem(id, chosen)
            } finally {
                pendingJobs--
            }
        }
    }

    fun applyFilterAll(chosen: PageFilter) {
        val ids = order.filter { it.filter != chosen }.map { it.id }
        if (ids.isEmpty()) return
        pendingJobs++
        scope.launch {
            try {
                for (id in ids) applyFilterToItem(id, chosen)
            } finally {
                pendingJobs--
            }
        }
    }

    fun replaceGeometry(id: String, addRotation: Int = 0, makeUnstyled: (File) -> File) {
        pendingJobs++
        scope.launch {
            try {
                applyGeometry(id, addRotation, makeUnstyled)
            } finally {
                pendingJobs--
            }
        }
    }

    fun rotate(id: String) = replaceGeometry(id, addRotation = 90) { source ->
        File(stagingDir, "rotated_${UUID.randomUUID()}.jpg").also { ImageProcessor.rotateImageFile(source, it, 90) }
    }

    // Serialized one photo at a time so rotating a large batch never decodes N full-resolution bitmaps concurrently.
    fun rotateAll() {
        val ids = order.map { it.id }
        if (ids.isEmpty()) return
        pendingJobs++
        scope.launch {
            try {
                for (id in ids) {
                    applyGeometry(id, addRotation = 90) { source ->
                        File(stagingDir, "rotated_${UUID.randomUUID()}.jpg").also { ImageProcessor.rotateImageFile(source, it, 90) }
                    }
                }
            } finally {
                pendingJobs--
            }
        }
    }

    fun reset(id: String) {
        val idx = order.indexOfFirst { it.id == id }
        val item = order.getOrNull(idx) ?: return
        if (!item.isEdited) return
        val previous = item.file
        val prevUnstyled = item.unstyled
        order[idx] = item.copy(file = item.original, unstyled = item.original, rotation = 0, filter = PageFilter.ORIGINAL)
        scope.launch(Dispatchers.IO) {
            if (previous != item.original) previous.delete()
            if (prevUnstyled != item.original && prevUnstyled != previous) prevUnstyled.delete()
        }
        changed = true
    }

    fun remove(id: String) {
        val idx = order.indexOfFirst { it.id == id }
        if (idx < 0) return
        val removed = order.removeAt(idx)
        scope.launch(Dispatchers.IO) {
            if (removed.file != removed.original) removed.file.delete()
            if (removed.unstyled != removed.original && removed.unstyled != removed.file) removed.unstyled.delete()
            removed.original.delete()
        }
        changed = true
    }

    fun move(id: String, to: (Int, Int) -> Int) {
        val from = order.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = to(from, order.lastIndex).coerceIn(0, order.lastIndex)
        if (target != from) { order.add(target, order.removeAt(from)); changed = true }
    }

    croppingItem?.let { current ->
        CropEditorDialog(
            sourcePath = current.unstyled.absolutePath,
            initial = CropQuad(),
            onDismiss = { croppingItem = null },
            onConfirm = { quad ->
                croppingItem = null
                replaceGeometry(current.id) { source ->
                    File(stagingDir, "cropped_${UUID.randomUUID()}.jpg").also { ImageProcessor.cropSourceToNewFile(source, it, quad) }
                }
            }
        )
    }

    if (cropFailed) {
        AlertDialog(
            onDismissRequest = { cropFailed = false },
            title = { Text(stringResource(R.string.tools_img2pdf_crop_failed_title)) },
            text = { Text(stringResource(R.string.tools_img2pdf_crop_failed)) },
            confirmButton = { TextButton(onClick = { cropFailed = false }) { Text(stringResource(R.string.common_close)) } }
        )
    }
    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)
    ) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(stringResource(if (order.size == 1) R.string.tools_img2pdf_title_one else R.string.tools_order_pages_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                                Text(
                                    pluralStringResource(R.plurals.core_pages, order.size, order.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = requestClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) }
                        },
                        actions = {
                            IconButton(onClick = { adding = true }, enabled = !isLoading && !isProcessing, modifier = Modifier.coachTarget("img2pdf-plus")) {
                                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.tools_add_more))
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }, enabled = order.isNotEmpty() && !isProcessing) {
                                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.tools_img2pdf_rotate_all)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null) },
                                        onClick = { menuOpen = false; rotateAll() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.scan_review_use_on_all, stringResource(PageFilter.AUTO.labelRes))) },
                                        leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null) },
                                        enabled = order.any { it.filter != PageFilter.AUTO },
                                        onClick = { menuOpen = false; applyFilterAll(PageFilter.AUTO) }
                                    )
                                    ToolDemoMenuItem { menuOpen = false; demoOpen = true }
                                }
                            }
                            if (demoOpen) ToolDemoDialog("img2pdf") { demoOpen = false }
                        }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                        MainButton(
                            onClick = confirm,
                            enabled = !isLoading && !isProcessing && order.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().bottomBarPadding().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth()
                        ) { Text(stringResource(R.string.tools_img2pdf_next), textAlign = TextAlign.Center) }
                    }
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
                    when {
                        isLoading -> LoadingArea(size = 96.dp)
                        order.isEmpty() -> Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.tools_err_no_images), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            if (leftOut > 0) {
                                Spacer(Modifier.height(8.dp))
                                OrganizerBanner(pluralStringResource(R.plurals.cvt_img2pdf_unreadable, leftOut, leftOut), warning = true)
                            }
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(onClick = { adding = true }) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.tools_add_more))
                            }
                        }
                        else -> Column(Modifier.fillMaxSize().centredWidth(1200.dp)) {
                            ToolTour(
                                "img2pdf", ready = !isProcessing && !changed,
                                reveal = mapOf("img2pdf-add" to { grid.scrollToItem(order.size) }, "img2pdf-page" to { grid.scrollToItem(0) }),
                                items = order.size
                            )
                            if (leftOut > 0) OrganizerBanner(pluralStringResource(R.plurals.cvt_img2pdf_unreadable, leftOut, leftOut), warning = true)
                            // One page cannot be put in order: only what a tap does is said then.
                            if (order.size == 1) OrganizerBanner(stringResource(R.string.tools_img2pdf_one_hint), warning = false)
                            else ReorderHintBanner(stringResource(R.string.tools_img2pdf_drag_hint), DragHintLayout.Grid)
                            ReorderablePageGrid(
                                items = order,
                                key = { it.id },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                columns = GridCells.Adaptive(minSize = 150.dp),
                                onMove = { from, to -> order.add(to, order.removeAt(from)) },
                                onDragFinished = { changed = true },
                                gridState = grid,
                                footer = {
                                    AddMoreCell(
                                        stringResource(R.string.tools_add_more),
                                        stringResource(if (onScan != null) R.string.tools_add_more_detail else R.string.tools_add_more_detail_no_camera),
                                        onClick = { adding = true }, modifier = Modifier.coachTarget("img2pdf-add"), enabled = !isProcessing
                                    )
                                }
                            ) { item, index, dragging ->
                                ImageCard(
                                    modifier = if (index == 0) Modifier.coachTarget("img2pdf-page") else Modifier,
                                    item = item,
                                    photos = photos,
                                    position = index + 1,
                                    isDragging = dragging,
                                    onClick = { actionItem = item }
                                )
                            }
                        }
                    }
                    if (isProcessing) {
                        // A veil over the grid, not a replacement for it: the pages stay where they are while one is worked on.
                        Box(
                            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.25f)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(shape = RoundedCornerShape(28.dp), tonalElevation = 6.dp, shadowElevation = 6.dp) {
                                ProcessingAnimation(progress = null, modifier = Modifier.padding(16.dp), size = 96.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    addingPdf?.let { uri ->
        val name = remember(uri) { displayName(uri) }
        PdfPagesForImages(uri, name, dirFor = { locked -> if (locked) protectedDir() else stagingDir }, onDismiss = { addingPdf = null }) { drawn, locked ->
            addingPdf = null
            if (locked) holdsProtected = true
            leftOut = 0
            order.addAll(drawn.map { (page, file) -> OrderedImage(file = file, name = "$name, ${page + 1}") })
            changed = true
        }
    }

    actionItem?.let { target ->
        val index = order.indexOfFirst { it.id == target.id }
        if (index >= 0) {
            val item = order[index]
            PageActionsSheet(
                title = item.name,
                subtitle = stringResource(R.string.tools_page_position, index + 1, order.size),
                onDismiss = { actionItem = null },
                header = {
                    Box(Modifier.size(width = 40.dp, height = 54.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                        PageImage(item, photos, Modifier.fillMaxSize(), maxDimension = 160)
                    }
                },
                middleContent = {
                    val previews by produceState<Map<PageFilter, Bitmap>>(
                        emptyMap(), item.id, item.unstyled.absolutePath, item.unstyled.lastModified()
                    ) {
                        value = withContext(Dispatchers.Default) {
                            runCatching {
                                val photo = ImageProcessor.decodeOrientedScaled(item.unstyled.absolutePath, 600) ?: return@runCatching emptyMap()
                                try {
                                    ImageProcessor.filterPreviews(photo, CropQuad.DEFAULT)
                                } finally {
                                    photo.recycle()
                                }
                            }.getOrDefault(emptyMap())
                        }
                    }
                    FilterStrip(
                        previews = previews,
                        selected = item.filter,
                        enabled = !isProcessing,
                        onSelect = { chosen -> applyFilter(item.id, chosen) },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    if (order.size > 1 && order.any { it.filter != item.filter }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                            TextButton(
                                enabled = !isProcessing,
                                onClick = { applyFilterAll(item.filter) }
                            ) {
                                Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.scan_review_use_on_all, stringResource(item.filter.labelRes)))
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                },
                actions = listOf(
                    PageAction(Icons.Default.Crop, stringResource(R.string.tools_img2pdf_crop_button)) { croppingItem = item },
                    PageAction(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.tools_img2pdf_rotate_button)) { rotate(item.id) },
                    PageAction(Icons.Default.VerticalAlignTop, stringResource(R.string.tools_page_move_start), index > 0) { move(item.id) { _, _ -> 0 } },
                    PageAction(Icons.Default.KeyboardArrowUp, stringResource(R.string.tools_page_move_earlier), index > 0) { move(item.id) { from, _ -> from - 1 } },
                    PageAction(Icons.Default.KeyboardArrowDown, stringResource(R.string.tools_page_move_later), index < order.lastIndex) { move(item.id) { from, _ -> from + 1 } },
                    PageAction(Icons.Default.VerticalAlignBottom, stringResource(R.string.tools_page_move_end), index < order.lastIndex) { move(item.id) { _, last -> last } },
                    PageAction(Icons.Default.RestartAlt, stringResource(R.string.tools_img2pdf_reset), item.isEdited) { reset(item.id) },
                    PageAction(Icons.Default.Delete, stringResource(R.string.tools_img2pdf_remove), destructive = true) { remove(item.id) }
                )
            )
        }
    }
}


/** The pictures of the photo grid, kept while the editor is open: at most 16 MB, about seventeen, given up when the phone is short of memory. */
private fun photoCache(): LruCache<String, Bitmap> = MemoryTrim.track(object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
})

/**
 * The photo as it will appear on the page, loaded off the main thread and reloaded when the file changes (a crop or turn).
 * One seen before comes from [cache]: scrolled back to, every photo was read again and showed the loading card first.
 */
@Composable
private fun PageImage(item: OrderedImage, cache: LruCache<String, Bitmap>, modifier: Modifier, maxDimension: Int = 420) {
    val path = item.file.absolutePath
    val key = "$path|${item.file.lastModified()}|$maxDimension"
    val bitmap by produceState(cache.get(key), key) {
        // On the thumbnail threads: a photo scrolled away before its turn is not read at all.
        value = cache.get(key) ?: withContext(BackgroundWork.thumbnails) { ImageProcessor.decodeOrientedScaled(path, maxDimension) }?.also { cache.put(key, it) }
    }
    val shown = bitmap
    if (shown != null) {
        Image(shown.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            LoadingShimmer(Modifier.matchParentSize())
        }
    }
}

@Composable
private fun ImageCard(item: OrderedImage, photos: LruCache<String, Bitmap>, position: Int, isDragging: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(R.string.tools_page_number, position)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = if (isDragging) 8.dp else 0.dp,
        modifier = modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "$name, ${item.name}" }
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.74f).padding(10.dp), contentAlignment = Alignment.Center) {
            PageImage(item, photos, Modifier.fillMaxSize())
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f),
                modifier = Modifier.align(Alignment.TopStart).offset((-6).dp, (-6).dp)
            ) {
                Text(
                    "$position",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            if (item.isEdited) {
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.BottomStart)) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.tools_img2pdf_edited_badge), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                modifier = Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp)
            ) {
                Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp).size(18.dp))
            }
        }
    }
}
