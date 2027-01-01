package com.example.scanpro.ui

import androidx.activity.enableEdgeToEdge
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.feature.document.DocumentActions
import com.example.scanpro.feature.document.DocumentDetailScreen
import com.example.scanpro.feature.document.SavingScanScreen
import com.example.scanpro.feature.document.SavingScanState
import com.example.scanpro.feature.document.ScanSavedSheet
import com.example.scanpro.feature.library.LibraryScreen
import com.example.scanpro.feature.settings.SettingsScreen
import com.example.scanpro.feature.tools.PdfToolsScreen
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProBottomBar
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.scanner.ui.PermissionPanel
import com.example.scanpro.scanner.ui.ScanReviewScreen
import java.io.File
import kotlinx.coroutines.flow.flowOf

/** W6-D: the system-bar set-ups the insets sweep delivers to every window of the screen under test. */
internal enum class BarSetup(val statusDp: Int, val navDp: Int, val cutoutTopDp: Int) {
    /** Gesture navigation: a slim handle area at the bottom. */
    GESTURE(statusDp = 24, navDp = 16, cutoutTopDp = 0),

    /** Three-button navigation: a 48 dp bar at the bottom. */
    THREE_BUTTON(statusDp = 24, navDp = 48, cutoutTopDp = 0),

    /** A notch: the status bar grows to the cut-out's height and the cut-out reports the same band. */
    CUTOUT(statusDp = 48, navDp = 16, cutoutTopDp = 48),
}

/** The ten screens the sweeps render, each as the real composable with fixed data and no-op actions. */
internal enum class SweepScreen { HOME, FILES, TOOLS, SETTINGS, DOCUMENT, REVIEW, SCAN_SAVED_SHEET, CHOOSE_A_FILE_SHEET, SAVING, CAMERA_PERMISSION }

/** Hands the ten screens fixed sample data; pictures are plain bitmaps, so nothing here needs OpenCV. */
internal class SweepSamples(dir: File) {
    val pageFiles: List<File> = (0 until 3).map { i ->
        File(dir, "page$i.jpg").also { file ->
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(425, 550, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(250 - i * 6, 248, 240)) }
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            }
        }
    }

    private val now = System.currentTimeMillis()
    val summaries: List<DocumentSummary> = (0 until 6).map { i ->
        DocumentSummary(
            id = "doc$i", title = listOf("Acme Supplies invoice 4471", "Lease agreement, flat 3B", "Blue Bottle receipt", "Passport copy", "Sprint planning", "Chapter 4 field notes")[i],
            createdAt = now - i * 86_400_000L, updatedAt = now - i * 86_400_000L, pdfPath = "", pageCount = i + 1,
            coverPath = pageFiles[i % 3].path, sizeBytes = 100_000L * (i + 1), folderName = if (i % 2 == 0) "Work" else "Home"
        )
    }
    val overview = LibraryOverview(documentCount = 6, favoriteCount = 1, folders = listOf("Work", "Home"), recent = summaries.take(4))
    val document = ScanDocument(
        id = "doc0", title = summaries[0].title, createdAt = now, updatedAt = now, pdfPath = File(dir, "doc0.pdf").path, sizeBytes = 412_000L,
        folderName = "Work", tags = listOf("finance"),
        pages = (0 until 2).map { pos ->
            ScanPage(id = "p$pos", documentId = "doc0", position = pos, sourcePath = pageFiles[pos].path, imagePath = pageFiles[pos].path, ocrText = if (pos == 0) "Invoice INV-4471 Total due: 189.50" else "")
        }
    )
}

/** Renders [screen] inside the active theme. Called from the composition of the rule under test. */
@Composable
internal fun SweepContent(screen: SweepScreen, samples: SweepSamples, theme: ThemeMode = ThemeMode.LIGHT, palette: AccentPalette = AccentPalette.INDIGO) {
    ScanProTheme(themeMode = theme, palette = palette) {
        when (screen) {
            SweepScreen.HOME -> Library(ScanProDestinations.HOME, samples)
            SweepScreen.FILES -> Library(ScanProDestinations.FILES, samples)
            SweepScreen.TOOLS -> PdfToolsScreen(bottomBar = { ScanProBottomBar(ScanProDestinations.TOOLS, onTab = {}) })
            SweepScreen.SETTINGS -> SettingsScreen(
                pdfQuality = PdfQuality.BALANCED, autoTitle = true, appLock = false, themeMode = theme, dynamicColor = false,
                documentCount = samples.summaries.size, trashCount = 2, storageBytes = 48_300_000L,
                snackbarHostState = remember { SnackbarHostState() }, onPdfQualityChange = {}, onAutoTitleChange = {},
                onAppLockChange = {}, onThemeModeChange = {}
            )
            SweepScreen.DOCUMENT -> DocumentDetailScreen(
                document = samples.document, otherDocuments = samples.summaries.drop(1), busy = false, busyLabel = null,
                snackbarHostState = remember { SnackbarHostState() }, actions = noActions(samples.document)
            )
            SweepScreen.REVIEW -> {
                val pages = remember { mutableStateListOf(*samples.pageFiles.map { it.toUri() }.toTypedArray()) }
                ScanReviewScreen(
                    pages = pages, quads = remember { mutableStateMapOf<String, CropQuad>() }, filters = remember { mutableStateMapOf<String, PageFilter>() },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {}, index = 0, processing = false,
                    onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = {},
                    name = "", onNameChange = {}, folder = "Work", folders = listOf("Work", "Home"), onFolderChange = {}
                )
            }
            SweepScreen.SCAN_SAVED_SHEET -> ScanSavedSheet(
                document = samples.document, busy = false, onRename = {}, onSharePdf = {}, onShareJpg = {}, onSaveToDevice = {},
                onSaveToDrive = {}, onPrint = {}, onDismiss = {}, onCopy = {}, onAddPages = {}, onScanAnother = {},
                onChooseFolder = {}, onSign = {}
            )
            SweepScreen.CHOOSE_A_FILE_SHEET -> com.example.scanpro.feature.tools.ToolPickSheet(
                files = (1..4).map { com.example.scanpro.feature.tools.PickFile(android.net.Uri.fromFile(File("/x/File $it.pdf")), "File number $it.pdf", 1_000L * it, 2048L, null) },
                several = false, maxPick = 6, onBrowse = {}, onUse = {}, onRemoveRecent = {}, onClearRecent = {}, onDismiss = {}
            )
            SweepScreen.SAVING -> SavingScanScreen(pages = 5, state = SavingScanState.SAVING, progressLabel = "Saving scan: page 3 of 5…", onBack = {}, onOpenUnsavedScans = {})
            SweepScreen.CAMERA_PERMISSION -> PermissionPanel(askable = true, onRequest = {}, onFallback = {}, onClose = {})
        }
    }
}

@Composable
private fun Library(mode: String, samples: SweepSamples) {
    val flow = remember { flowOf(PagingData.from(samples.summaries)) }
    val items = if (mode == ScanProDestinations.HOME) null else flow.collectAsLazyPagingItems()
    LibraryScreen(
        mode = mode, overview = samples.overview, items = items, folder = "", favoritesOnly = false,
        sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 2,
        query = "", busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() },
        onQueryChange = {}, onOpenDocument = {}, onStartScan = {}, onImportImages = {}, onImportPdf = {},
        onTrash = {}, onSearch = {}, onBack = {}, onBulkDelete = { false }, onShareSelected = {},
        onRenameFolder = { _, _ -> }, onTab = {}, savedGrid = true
    )
}

internal fun noActions(doc: ScanDocument, onBack: () -> Unit = {}) = DocumentActions(
    onBack = onBack, onRename = {}, onTags = {}, onFolder = {}, onToggleFavorite = {}, onPdfQuality = {}, onPdfPageSize = {},
    onSearchablePdf = {}, onPageNumbers = {}, onScanMode = {}, onApplyFilter = { _, _ -> }, onRotate = {}, onCrop = { _, _ -> },
    onAdjustments = { _, _, _ -> }, onResetPage = {}, onMove = { _, _ -> }, onDuplicatePage = {}, onExtractPage = {},
    onSplitBook = { _, _ -> }, onDeletePage = {}, onSign = { _, _, _, _ -> }, onTextAnnotation = { _, _ -> }, onHighlight = {},
    onRedact = {}, onUndoAnnotation = {}, onWatermark = {}, onLoadMarkupBase = { File(doc.pages.first().imagePath) },
    onApplyMarkup = { _, _ -> }, onAppendImages = {}, onMergeWith = {}, onReOcr = {}, onUpdateOcrText = { _, _ -> },
    onOcrScript = {}, onExportIdCopy = {}, onExportLongImage = {}, onExportOcrTextFile = {}, onSplitDocument = {},
    onExportProtectedPdf = {}, onExportEncryptedBackup = {}, onWithFreshPdf = { _, _ -> }, onSavePdfTo = {}, onDeleteDocument = {}
)

internal typealias SweepRule = AndroidComposeTestRule<androidx.test.ext.junit.rules.ActivityScenarioRule<ComponentActivity>, ComponentActivity>

/** What one sweep found: a clickable node, where it is and what it overlaps. */
internal class Finding(val label: String, val bounds: androidx.compose.ui.geometry.Rect, val problem: String) {
    override fun toString() = "$label ${bounds.left.toInt()},${bounds.top.toInt()}-${bounds.right.toInt()},${bounds.bottom.toInt()} px: $problem"
}

internal object Sweep {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    fun samples() = SweepSamples(File(app.cacheDir, "sweep-pages").apply { mkdirs() })

    fun show(rule: SweepRule, screen: SweepScreen, samples: SweepSamples = samples()) {
        edgeToEdge(rule)
        rule.setContent { SweepContent(screen, samples) }
        settle(rule)
    }

    fun settle(rule: SweepRule) {
        repeat(4) {
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            Thread.sleep(50)
        }
    }

    /** Every window of the app: the activity's and the sheet or dialog windows the screen opened. */
    private fun rootViews(): List<View> = runCatching {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = global.getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val names = global.getMethod("getViewRootNames").invoke(instance) as Array<String>
        names.mapNotNull { global.getMethod("getRootView", String::class.java).invoke(instance, it) as? View }
    }.getOrDefault(emptyList())

    /** Delivers [setup]'s bars to every window as the system would, then lets the screen lay out again. */
    fun applyBars(rule: SweepRule, setup: BarSetup) = applyInsets(rule, setup.statusDp, setup.navDp, cutoutTop = setup.cutoutTopDp)

    /** As [applyBars] with every edge named, in dp: a phone on its side has its buttons on the right and its cut-out on the left. */
    fun applyInsets(rule: SweepRule, status: Int, navBottom: Int, navRight: Int = 0, cutoutTop: Int = 0, cutoutLeft: Int = 0, navLeft: Int = 0) {
        val d = app.resources.displayMetrics.density
        fun px(dp: Int) = (dp * d).toInt()
        val builder = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(status), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(px(navLeft), 0, px(navRight), px(navBottom)))
        if (cutoutTop > 0 || cutoutLeft > 0) builder.setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(cutoutLeft), px(cutoutTop), 0, 0))
        val insets = builder.build()
        rule.runOnUiThread { rootViews().forEach { ViewCompat.dispatchApplyWindowInsets(it, insets) } }
        settle(rule)
    }

    /** Which ways a scrolling ancestor lets [node] move: "V", "H", both or none. */
    private fun scrollKinds(node: SemanticsNode): Set<Char> {
        val kinds = mutableSetOf<Char>()
        var p = node.parent
        while (p != null) {
            val c = p.config
            if (c.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) kinds += 'V'
            if (c.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null) kinds += 'H'
            p = p.parent
        }
        return kinds
    }

    private fun label(node: SemanticsNode): String {
        val c = node.config
        val text = c.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf { it.isNotBlank() }
        val desc = c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.takeIf { it.isNotBlank() }
        val tag = c.getOrNull(SemanticsProperties.TestTag)
        // A clickable row holds its words in the children: use them when the node has none of its own.
        val child = node.children.firstNotNullOfOrNull { ch -> ch.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } }
        return "\"${text ?: desc ?: child ?: tag ?: "(unnamed clickable)"}\""
    }

    /** A clickable node and the ways it can scroll. */
    class Control(val node: SemanticsNode, val scrolls: Set<Char>)

    /**
     * Every clickable node. Those inside a scrolling list or column are marked: they sit under a bar only once scrolled
     * there, which is normal, so the sweeps judge them less strictly than the fixed controls (bars, buttons, sheet actions).
     */
    fun controls(rule: SweepRule): List<Control> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = false).fetchSemanticsNodes()
            .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
            // The scrim behind a sheet ("Close sheet") covers the whole window by design: it is not a control to reach.
            .filterNot { n -> window().let { (w, h) -> n.boundsInRoot.width >= w * 0.95f && n.boundsInRoot.height >= h * 0.95f } }
            .map { Control(it, scrollKinds(it)) }

    fun fixedControls(rule: SweepRule): List<SemanticsNode> = controls(rule).filter { it.scrolls.isEmpty() }.map { it.node }

    /** Window size in px, from the display the activity runs on. */
    fun window(): Pair<Float, Float> = app.resources.displayMetrics.let { it.widthPixels.toFloat() to it.heightPixels.toFloat() }

    /**
     * Controls that overlap the status bar or cut-out band, or (fixed ones only) the navigation bar of [setup], in the
     * screen as first shown. A control in a scrolling area is judged at the top only: what is first in the list must not
     * start under the status bar, while the rest may run under the navigation bar until scrolled.
     */
    fun underBars(rule: SweepRule, setup: BarSetup): List<Finding> {
        val d = app.resources.displayMetrics.density
        val (_, h) = window()
        val top = maxOf(setup.statusDp, setup.cutoutTopDp) * d
        val bottomEdge = h - setup.navDp * d
        return controls(rule).mapNotNull { c ->
            val n = c.node
            val b = n.boundsInRoot
            when {
                b.top < top - 1f && b.bottom > 1f && !(c.scrolls.contains('V') && b.bottom <= 0f) ->
                    Finding(label(n), b, "under the status bar or cut-out (top ${top.toInt()} px, overlap ${(minOf(b.bottom, top) - maxOf(b.top, 0f)).toInt()} px)" + if (c.scrolls.isEmpty()) "" else ", in a scrolling area")
                c.scrolls.isEmpty() && b.bottom > bottomEdge + 1f && b.top < h ->
                    Finding(label(n), b, "under the navigation bar (starts at ${bottomEdge.toInt()} px, overlap ${(minOf(b.bottom, h) - maxOf(b.top, bottomEdge)).toInt()} px)")
                else -> null
            }
        }
    }

    /**
     * Controls that are not inside the window or are as large as it (a control stretched to the whole screen). A control in
     * a scrolling area is judged only across the way it does not scroll.
     */
    fun unboundedOrHidden(rule: SweepRule): List<Finding> {
        val (w, h) = window()
        return controls(rule).mapNotNull { c ->
            val b = c.node.boundsInRoot
            val v = 'V' in c.scrolls
            val hz = 'H' in c.scrolls
            val outside = (!hz && (b.left < -1f || b.right > w + 1f)) || (!v && (b.top < -1f || b.bottom > h + 1f))
            when {
                outside -> Finding(label(c.node), b, "outside the ${w.toInt()}x${h.toInt()} px window")
                (!hz && b.width > w + 1f) || (!v && b.height > h * 0.6f) ->
                    Finding(label(c.node), b, "not bounded: ${b.width.toInt()}x${b.height.toInt()} px in a ${w.toInt()}x${h.toInt()} px window")
                else -> null
            }
        }
    }

    /** The topmost window (the sheet or the page in a window of its own, when one is open) as a picture. */
    fun picture(): Bitmap {
        val view = rootViews().last()
        return Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) }
    }

    /** Lets the activity draw behind the system bars, as MainActivity does; without it the bars never reach its screens. */
    fun edgeToEdge(rule: SweepRule) = rule.runOnUiThread { rule.activity.enableEdgeToEdge() }

    fun newRule(): SweepRule = createAndroidComposeRule<ComponentActivity>()
}
