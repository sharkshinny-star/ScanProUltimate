package com.example.scanpro.feature.tools.edit

import androidx.compose.foundation.layout.requiredSize
import com.example.scanpro.core.designsystem.barTonalElevation
import com.example.scanpro.core.designsystem.bottomBarPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.designsystem.InkColourRow
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.core.ui.InkColors
import com.example.scanpro.core.ui.PageThumbStrip
import com.example.scanpro.core.ui.SignaturePadDialog
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.feature.tools.pages.PageRangePicker
import com.example.scanpro.feature.tools.sign.SignStamps
import com.example.scanpro.feature.tools.sign.SignTextDialog
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SignSpots
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.Closeable
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val SIGN_MODE_TAG = "edit_sign_mode"
internal const val SIGN_TOOLS_TAG = "edit_sign_tools"
internal const val SIGN_BOTTOM_TAG = "edit_sign_bottom"
internal const val SIGN_PAGE_TAG = "edit_sign_page"
internal const val SIGN_ACTIONS_TAG = "edit_sign_actions"
internal const val SIGN_DATE_TAG = "edit_sign_date_formats"
internal const val SIGN_SUGGEST_TAG = "edit_sign_suggest"
internal const val SIGN_NOTICE_TAG = "edit_sign_notice"
internal const val SIGN_PUT_ON_TAG = "edit_sign_put_on"

/** Page pictures in Sign mode are drawn this wide in pixels: sharp on a phone, light on memory. */
private const val SIGN_RENDER_WIDTH = 1100

/**
 * The pages of the PDF Sign mode works on: how many there are, a picture of each, each page's shape (height / width,
 * for copies put on pages not shown yet) and its words with their boxes (E23). A test hands in its own.
 */
internal class SignPageSource(
    val pageCount: Int,
    val render: suspend (page: Int, width: Int) -> Bitmap?,
    val aspect: suspend (page: Int) -> Float? = { null },
    val words: suspend (page: Int) -> List<SignSpots.Word> = { emptyList() },
    /** Match PDF: the look of the PDF's own text on a page. */
    val matchedLook: suspend (page: Int) -> Pair<Typeface, Boolean> = { Typeface.DEFAULT to false }
)

/** One reading of a page's words. Not a data class: a new reading with the same words must have its facts worked out anew. */
private class PageWords(val page: Int, val words: List<SignSpots.Word>)

/**
 * A local file for [uri] to read its text from: the file itself, or a copy in the cache for a provider's uri. The copy
 * is made on first use, belongs to one opening of the PDF and is deleted by [close]: one kept under the uri's name was
 * still read after the same PDF had been saved over, so the page showed new words and the stamps followed the old ones.
 *
 * The document is opened once, on the first read, and kept until [close]: each page turned used to load the whole PDF
 * again, and quick page turns ran several of those loads at once. PDFBox documents are not thread-safe, so it is opened,
 * read and closed only on [reader]; a read whose page has been left before its turn came is dropped.
 */
internal class SignTextCopy(
    private val context: Context,
    private val uri: Uri,
    private val load: (File) -> PDDocument = PdfToolsEngine::loadPdf
) : Closeable {
    private val reader: CoroutineDispatcher = BackgroundWork.tools.limitedParallelism(1)
    private val copy = File(context.cacheDir, "sign_text_${UUID.randomUUID()}.pdf")

    @Volatile private var closed = false

    /** Null when the PDF cannot be read or copied whole. The user's or the session's own file is never deleted here. */
    val file: File? by lazy { if (uri.scheme == "file") uri.path?.let(::File) else copied() }

    /** On [reader] only. */
    private var doc: PDDocument? = null

    /** The words on [page], see [SignStamps.pageWords]; empty when the PDF cannot be read. */
    suspend fun words(page: Int): List<SignSpots.Word> = read { SignStamps.pageWords(it, page) }.orEmpty()

    /** See [SignStamps.matchedLook]; plain sans when the PDF cannot be read. */
    suspend fun matchedLook(page: Int): Pair<Typeface, Boolean> =
        read { SignStamps.matchedLook(it, page) } ?: (Typeface.DEFAULT to false)

    /** withContext does not start a block whose caller was cancelled while it waited for its turn. */
    private suspend fun <T> read(block: (PDDocument) -> T): T? = withContext(reader) { document()?.let(block) }

    private fun document(): PDDocument? {
        if (closed) return null
        return doc ?: try {
            file?.let(load)?.also { doc = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun copied(): File? {
        val whole = !closed && runCatching {
            context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } } != null
        }.getOrDefault(false)
        // Closed while copying: the file may have been made after close() looked for it.
        if (whole && !closed) return copy
        copy.delete()
        return null
    }

    /**
     * Never waits: a copy being made deletes itself when it ends, and the document is closed on [reader] after any read
     * still running there (a page being read cannot be stopped half way).
     */
    override fun close() {
        closed = true
        copy.delete()
        reader.asExecutor().execute {
            runCatching { doc?.close() }
            doc = null
        }
    }
}

/**
 * Sign inside Edit PDF (W2-C), and the Sign PDF tool since E7: choose a signature (drawn, from the saved ones, typed or
 * from a picture), your initials or today's date; it appears on the page at once, selected ([EditSignDraft.placeByItself]),
 * to move (or send to a suggested place), pinch, twist or pull by its corners until Save. A selected stamp can be put on other pages, duplicated, turned or deleted; a
 * date stamp's format and colour can still be changed. A stamp dropped over words is moved to the nearest blank place.
 * The stamps are written by the Sign PDF engine when the mode is left or the file is saved, and Undo and Redo on the
 * mode bar step through every change. The page shown is the one the other modes showed ([pageIndex]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SignModePage(
    uri: Uri,
    draft: EditSignDraft,
    pageIndex: Int,
    onClose: () -> Unit,
    host: EditHost,
    /** Null: the PDF is opened for its page pictures; a test passes stand-ins (PdfRenderer does not render under Robolectric). */
    pages: SignPageSource? = null
) {
    val state by draft.state.collectAsStateWithLifecycle()
    val saved by draft.savedSignatures.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val source: SignPageSource? = pages ?: run {
        val opened by rememberPdfPreviewSession(uri)
        opened?.let { open ->
            val text = remember(open) { SignTextCopy(context.applicationContext, uri) }
            DisposableEffect(text) { onDispose { BackgroundWork.closeInBackground(text) } }
            remember(open) {
                SignPageSource(
                    open.pageCount,
                    render = { page, width -> withContext(Dispatchers.IO) { open.render(page, width) } },
                    aspect = { page -> withContext(Dispatchers.IO) { open.pageSizePoints(page)?.let { (w, h) -> if (w > 0) h.toFloat() / w else null } } },
                    words = text::words,
                    matchedLook = text::matchedLook
                )
            }
        }
    }
    val pageCount = source?.pageCount ?: 0
    val page = if (pageCount > 0) pageIndex.coerceIn(0, pageCount - 1) else 0
    LaunchedEffect(page, pageCount) { if (pageCount > 0) host.onPage(page) }
    val rendered by produceState<Pair<Int, Bitmap?>?>(null, source, page) {
        value = source?.let { page to runCatching { it.render(page, SIGN_RENDER_WIDTH) }.getOrNull() }
    }
    val bitmap = rendered?.takeIf { it.first == page }?.second
    // Zoomed in, the page is shown from a picture in more detail (F923); everything worked out from its picture keeps to the first.
    var zoomedIn by remember(page) { mutableStateOf(false) }
    val sharp by produceState<Bitmap?>(null, source, page, bitmap, zoomedIn) {
        value = null
        val width = bitmap?.takeIf { zoomedIn }?.let { sharpPageWidth(it.width.toFloat() / it.height, SIGN_RENDER_WIDTH) } ?: return@produceState
        if (width > SIGN_RENDER_WIDTH) value = runCatching { source?.render?.invoke(page, width) }.getOrNull()
    }
    val pageAspect = bitmap?.let { it.height.toFloat() / it.width } ?: 1.414f
    // The page's words, read once per page: not again when its picture arrives.
    val wordsOf by produceState<PageWords?>(null, source, page) {
        value = null
        val words = source?.let { runCatching { it.words(page) }.getOrNull() }.orEmpty()
        // A page left before its words were read must not pass for a page without words.
        ensureActive()
        value = PageWords(page, words)
    }
    val words = wordsOf?.takeIf { it.page == page }
    // E23: the page's words, lines and ink, worked out off the main thread; null until the words of this page are there.
    val factsOf by produceState<Triple<PageWords, Bitmap?, SignStamps.PageFacts>?>(null, words, bitmap) {
        value = null
        if (words != null) {
            value = withContext(Dispatchers.Default) {
                Triple(words, bitmap, SignStamps.pageFacts(words.words, bitmap?.takeIf { !it.isRecycled }))
            }
        }
    }
    // Only the facts of the page on the screen: for one frame after a page change the old page's are still there.
    val facts = factsOf?.takeIf { it.first === words && it.second === bitmap }?.third
    LaunchedEffect(state.armed, bitmap, facts) {
        if (state.armed != null && bitmap != null && facts != null) draft.placeByItself(page, pageAspect, facts)
    }
    val aspects = remember(source) { HashMap<Int, Float>() }
    LaunchedEffect(bitmap, page) { if (bitmap != null) aspects[page] = pageAspect }
    // Pages given a copy by "Put on" before their shape was known: the copies are there at once and are made whole here.
    var toFit by remember(source) { mutableStateOf(emptySet<Int>()) }
    LaunchedEffect(source, toFit) {
        if (source != null) for (p in toFit) {
            val shape = aspects[p] ?: source.aspect(p)?.also { aspects[p] = it } ?: continue
            draft.keepWhole(p, shape)
        }
    }

    var padOpen by rememberSaveable { mutableStateOf(false) }
    var typeOpen by rememberSaveable { mutableStateOf(false) }
    var askInitials by rememberSaveable { mutableStateOf(false) }
    var putOnOpen by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked -> if (picked != null) draft.addPicture(picked) }

    val selected = state.selected
    val chosen = state.placements.getOrNull(selected)
    val date = state.dateOf(selected)
    val spots = facts?.spots.orEmpty()
    val actions = remember(draft, pageAspect, facts) {
        SignStampActions(
            onSelect = draft::select,
            onMove = { index, dx, dy -> draft.move(index, dx, dy, pageAspect) },
            onGestureStart = { draft.beginChange() },
            onGestureEnd = { index -> draft.endChange(); draft.checkClear(index, pageAspect, facts) },
            onPinch = { index, zoom, twist, raw -> draft.pinch(index, zoom, twist, raw, pageAspect) },
            onResize = { index, width -> draft.resize(index, width, pageAspect) },
            onDelete = draft::remove
        )
    }
    // Back and Close let go of the selected stamp first, then leave.
    val stepBack: () -> Unit = { if (chosen != null) draft.select(-1) else onClose() }
    Dialog(onDismissRequest = stepBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag(SIGN_MODE_TAG), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    EditHostBar(
                        host,
                        EditorUndo(
                            state.undo.isNotEmpty(), state.redo.isNotEmpty(), draft::undo, draft::redo,
                            lead = EditLead(onBack = stepBack, page = page, pageCount = pageCount, onPage = host.onPage)
                        )
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                        Column(Modifier.fillMaxWidth().bottomBarPadding().testTag(SIGN_BOTTOM_TAG)) {
                            if (state.notice != 0 && chosen != null) {
                                // E23: faint, never a dialog: the stamp was moved off the words, or it covers them.
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp).testTag(SIGN_NOTICE_TAG),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(state.notice),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (state.notice == R.string.r6_sign_covers_text) {
                                        TextButton(onClick = { draft.moveClear(selected, pageAspect, facts) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                            Text(stringResource(R.string.r6_sign_move_clear), maxLines = 1)
                                        }
                                    }
                                }
                            }
                            if (chosen == null) {
                                // What to do next: nothing chosen, a stamp waiting for its tap, or stamps to select.
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(
                                            when {
                                                state.armed != null -> R.string.ep2_sign_hint_place
                                                state.placements.isNotEmpty() -> R.string.ep2_sign_hint_select
                                                else -> R.string.ep2_sign_hint_idle
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (state.armed != null) {
                                        TextButton(onClick = draft::disarm, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.common_cancel)) }
                                    } else Box(Modifier.requiredSize(48.dp)) { ToolDemoHelpButton("sign") }
                                }
                            }
                            if (spots.isNotEmpty() && bitmap != null && date == null && (state.armed != null || chosen?.pageIndex == page)) {
                                // E23: "Suggest places" from the page's signature lines and labels, for the stamp being placed.
                                SignChipRow(SIGN_SUGGEST_TAG, stringResource(R.string.r6_sign_suggest)) {
                                    spots.forEach { spot ->
                                        val label = spot.label?.let { stringResource(R.string.r6_sign_suggest_near, it.take(24)) }
                                            ?: stringResource(R.string.r6_sign_suggest_line)
                                        SuggestionChip(
                            shape = androidx.compose.foundation.shape.CircleShape,
                                            onClick = { draft.placeAt(spot, page, pageAspect) },
                                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }
                            }
                            if (chosen != null) {
                                // E5, E6: what can be done to the selected stamp; the row scrolls sideways where it does not fit.
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp).testTag(SIGN_ACTIONS_TAG),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (pageCount > 1) {
                                        SignActionButton(R.string.r6_sign_put_on, SIGN_PUT_ON_TAG) { putOnOpen = true }
                                    }
                                    SignActionButton(R.string.r6_sign_duplicate, "edit_sign_duplicate") { draft.duplicate(selected, pageAspect) }
                                    SignActionButton(R.string.r6_sign_turn, "edit_sign_turn") { draft.rotate(selected, chosen.rotationDegrees + 90f) }
                                    SignActionButton(R.string.sign_remove, "edit_sign_remove") { draft.remove(selected) }
                                }
                            }
                            if (date != null) {
                                // E22: the placed date's format and colour, remembered for the next date.
                                SignChipRow(SIGN_DATE_TAG, stringResource(R.string.r6_sign_date_format)) {
                                    SignDateFormat.entries.forEach { format ->
                                        FilterChip(
                                            selected = date.format == format,
                                            onClick = { draft.setDateStyle(format, date.argb, selected) },
                                            label = { Text(format.format(date.millis), maxLines = 1) },
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("edit_sign_date_${format.name}")
                                        )
                                    }
                                }
                                InkColourRow(
                                    presets = InkColors,
                                    selected = Color(date.argb),
                                    onSelect = { draft.setDateStyle(date.format, it.toArgb(), selected) },
                                    modifier = Modifier.padding(horizontal = 16.dp).testTag("edit_sign_date_colour")
                                )
                            }
                            if (pageCount > 1) {
                                PageThumbStrip(
                                    pageCount = pageCount,
                                    currentPage = page,
                                    onJump = { host.onPage(it) },
                                    cacheKey = source,
                                    thumbnail = { source?.render(it, 96) },
                                    marked = state.placements.mapTo(HashSet()) { it.pageIndex },
                                    floating = false,
                                    modifier = Modifier.fillMaxWidth().testTag("sign_strip")
                                )
                            }
                            if (chosen == null) {
                                // The five things to put on the page; the row scrolls sideways where they do not fit (Tamil, large text).
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag(SIGN_TOOLS_TAG),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SignToolButton(R.string.sign_add_signature, "edit_sign_signature", Modifier.coachTarget("sign-signature")) { padOpen = true }
                                    SignToolButton(R.string.ep2_sign_type, "edit_sign_type") { typeOpen = true }
                                    SignToolButton(R.string.r5_stamp_initials, "edit_sign_initials") { if (!draft.addInitials()) askInitials = true }
                                    SignToolButton(R.string.r5_stamp_date, "edit_sign_date") { draft.addDate() }
                                    SignToolButton(R.string.ep2_sign_picture, "edit_sign_picture", Modifier.coachTarget("sign-picture")) { picker.launchOrExplain(context, "image/*") }
                                }
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    ToolTour("sign", ready = bitmap != null && state.placements.isEmpty() && state.armed == null)
                    if (state.placements.isNotEmpty()) {
                        val onPages = state.placements.map { it.pageIndex }.distinct().size
                        Text(
                            stringResource(
                                R.string.edit_sign_summary,
                                pluralStringResource(R.plurals.edit_sign_stamps, state.placements.size, state.placements.size),
                                pluralStringResource(R.plurals.pdf_outcome_pages, onPages, onPages)
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).testTag(SIGN_PAGE_TAG), contentAlignment = Alignment.Center) {
                        when {
                            source == null || rendered == null -> PageOutlineArea()
                            bitmap == null -> Text(stringResource(R.string.annotate_err_preview), style = MaterialTheme.typography.bodyMedium)
                            else -> SignEditSurface(
                                image = sharp ?: bitmap,
                                page = page,
                                placements = state.placements,
                                selected = selected,
                                actions = actions,
                                onBackground = { x, y -> if (!draft.place(page, x, y, pageAspect, facts)) draft.select(-1) },
                                onSwipe = { step -> (page + step).takeIf { it in 0 until pageCount }?.let(host.onPage) },
                                warnSelected = state.notice == R.string.r6_sign_covers_text,
                                onZoomedIn = { zoomedIn = it }
                            )
                        }
                    }
                }
            }
        }
    }

    if (putOnOpen && chosen != null) {
        // E6: This page / Every page (All) / Odd / Even / chosen pages, with the A5 picker; the stamp's own page always stays.
        var pagesChosen by remember(selected) { mutableStateOf(state.pagesWith(selected)) }
        Dialog(onDismissRequest = { putOnOpen = false }) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(vertical = 16.dp).heightIn(max = 560.dp)) {
                    Text(
                        stringResource(R.string.r6_sign_put_on_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                    )
                    PageRangePicker(
                        pageCount = pageCount,
                        selected = pagesChosen,
                        onSelectedChange = { pagesChosen = it + chosen.pageIndex },
                        currentPage = chosen.pageIndex,
                        thumbnail = { source?.render(it, 96) },
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { putOnOpen = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.common_cancel)) }
                        TextButton(
                            onClick = {
                                val wanted = pagesChosen
                                putOnOpen = false
                                draft.putOn(selected, wanted) { aspects[it] }
                                toFit = toFit + wanted.filter { it !in aspects }
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("edit_sign_put_on_confirm")
                        ) { Text(pluralStringResource(R.plurals.r6_sign_put_on_pages, pagesChosen.size, pagesChosen.size), maxLines = 1) }
                    }
                }
            }
        }
        // Copies land on pages not shown yet: learn their shapes so each copy is kept whole on its page (B09).
        LaunchedEffect(source) { if (source != null) for (p in 0 until pageCount) if (p !in aspects) source.aspect(p)?.let { aspects[p] = it } }
    }

    if (padOpen) {
        SignaturePadDialog(
            saved = saved,
            onUseSaved = { file -> draft.addSaved(file); padOpen = false },
            onDeleteSaved = draft::deleteSaved,
            onDismiss = { padOpen = false }
        ) { signature, keep ->
            draft.addDrawn(signature, keep)
            padOpen = false
        }
    }
    if (typeOpen) {
        // Match PDF (the Sign tool's parity, E7): the words are saved as real text in the PDF's own font.
        var matchedBold by remember { mutableStateOf(false) }
        SignTextDialog(
            onDismiss = { typeOpen = false },
            onConfirm = { text, colour, typeface: Typeface?, match -> draft.addText(text, colour, typeface, match, matchedBold); typeOpen = false },
            initial = "",
            offerMatch = true,
            matchLook = { (source?.matchedLook?.invoke(page) ?: (Typeface.DEFAULT to false)).also { matchedBold = it.second }.first }
        )
    }
    if (askInitials) {
        var letters by rememberSaveable { mutableStateOf(state.initials) }
        AlertDialog(
            onDismissRequest = { askInitials = false },
            title = { Text(stringResource(R.string.r5_stamp_initials_title)) },
            text = { StampInitialsFields(letters) { letters = it } },
            confirmButton = {
                TextButton(enabled = letters.isNotBlank(), onClick = { draft.setInitials(letters); askInitials = false }) {
                    Text(stringResource(R.string.sign_text_add))
                }
            },
            dismissButton = { TextButton(onClick = { askInitials = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    if (state.error != 0) {
        AlertDialog(
            onDismissRequest = draft::dismissError,
            text = { Text(stringResource(state.error)) },
            confirmButton = { TextButton(onClick = draft::dismissError) { Text(stringResource(R.string.common_close)) } }
        )
    }
}

/** One of the things Sign mode puts on the page: a tonal button of at least 48 dp, one line. */
@Composable
private fun SignToolButton(label: Int, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp).testTag(tag)) {
        Text(stringResource(label), maxLines = 1)
    }
}

/** Something to do to the selected stamp: an outlined button of at least 48 dp, one line. */
@Composable
private fun SignActionButton(label: Int, tag: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.wrapContentWidth().heightIn(min = 48.dp).testTag(tag)) {
        Text(stringResource(label), maxLines = 1)
    }
}

/** A one-line row of chips that scrolls sideways, named [name] for TalkBack. */
@Composable
private fun SignChipRow(tag: String, name: String, chips: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .height(56.dp)
            .testTag(tag)
            .semantics { contentDescription = name },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { chips() }
}
