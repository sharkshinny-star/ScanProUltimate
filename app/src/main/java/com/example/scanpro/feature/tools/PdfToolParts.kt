package com.example.scanpro.feature.tools

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import com.example.scanpro.feature.tools.image.OutcomePair
import com.example.scanpro.core.ui.awaitOpened
import com.example.scanpro.feature.tools.image.ChangeBadge
import com.example.scanpro.feature.tools.image.OutcomeColumn
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.feature.tools.pages.ResultPreviewScreen
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.designsystem.scenes.ToolDemo
import com.example.scanpro.core.designsystem.scenes.toolDemoScene
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.Dp
import com.example.scanpro.data.FirstRunHints

/*
 * Shared pieces for the PDF tool pages (F195): what the picked PDF is (pages, size, first page), what the tool will
 * make of it (a Now → After row), the first page with the result drawn on it, and the "How it works" demonstration.
 * Each tool page uses them so every tool says, before it runs, what will come out.
 */

/** The picked PDF as a tool page needs it. [pageCount] is null when the file cannot be opened (a password, damage). */
internal class PdfFacts(
    val pageCount: Int?,
    val sizeBytes: Long,
    /** The first page rendered about 900 px wide, upright, on white; null if it could not be drawn. */
    val firstPage: Bitmap?,
    /** The first page's size in points (1/72 inch). */
    val pageWidthPt: Int,
    val pageHeightPt: Int,
)

/** Reads [uri] once, off the main thread; null while reading. */
@Composable
internal fun rememberPdfFacts(uri: Uri): State<PdfFacts?> {
    val context = LocalContext.current
    return produceState<PdfFacts?>(null, uri) {
        value = withContext(Dispatchers.IO) { loadPdfFacts(context, uri) }
    }
}

internal suspend fun loadPdfFacts(context: Context, uri: Uri): PdfFacts {
    val size = sizeOf(context, uri)
    val session = try {
        PdfPreviewSession.open(context, uri)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        return PdfFacts(null, size, null, 0, 0)
    }
    return session.use {
        val (w, h) = it.pageSizePoints(0) ?: (595 to 842)
        PdfFacts(it.pageCount, size, it.render(0, 900), w, h)
    }
}

/** What a tool will produce from a PDF: pages (or sheets), files and a size, as far as they can be known beforehand. */
internal class PdfOutcome(
    val pages: Int?,
    val bytes: Long? = null,
    /** The size is an estimate ("About"). */
    val approximate: Boolean = true,
    /** More than one file comes out (Split, PDF to images). */
    val files: Int = 1,
    /** What the pages are called in the result, when not "pages" (e.g. "sheets" for N-up). */
    val pagesLabel: String? = null,
)

/**
 * Now → After for a PDF tool: pages and size of the picked file against what the tool will make, with the size change
 * as a badge. Shows "…" while [after] is still being worked out. [sized]: false where the tool never knows the size beforehand.
 * The choices are under it, so it stays as tall as it has been: they do not move when the result is there or a choice has less to
 * say (F1003, F1053).
 */
@Composable
internal fun PdfOutcomeRow(before: PdfFacts, after: PdfOutcome?, sized: Boolean = true) {
    val context = LocalContext.current
    var tallest by remember { mutableIntStateOf(0) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().heightIn(min = with(LocalDensity.current) { tallest.toDp() })
            .onSizeChanged { if (it.height > tallest) tallest = it.height }
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        OutcomePair(now = {
            OutcomeColumn(
                label = stringResource(R.string.img_tool_now),
                size = before.pageCount?.let { pluralStringResource(R.plurals.pdf_outcome_pages, it, it) } ?: "—",
                // Nothing rather than "0 B" when the size could not be read.
                detail = if (before.sizeBytes > 0) formatBytes(context, before.sizeBytes) else ""
            )
        }, after = {
            // What was said while waiting took two lines and the result one; now it has the room of a size, and of the badge.
            val about = @Composable { bytes: Long, near: Boolean -> formatBytes(context, bytes).let { if (near) stringResource(R.string.img_tool_about, it) else it } }
            val pages = after?.pages?.let { after.pagesLabel ?: pluralStringResource(R.plurals.pdf_outcome_pages, it, it) } ?: "—"
            val sizeText = after?.let { a -> a.bytes?.let { about(it, a.approximate) } ?: stringResource(R.string.pdf_outcome_size_unknown) }
            OutcomeColumn(
                label = stringResource(R.string.img_tool_after),
                size = when {
                    after == null -> "…"
                    after.files > 1 -> pluralStringResource(R.plurals.pdf_outcome_files, after.files, after.files)
                    else -> pages
                },
                detail = if (after != null && after.files > 1) "$pages · $sizeText" else sizeText,
                room = if (sized) about(before.sizeBytes.coerceAtLeast(1), true) else stringResource(R.string.pdf_outcome_size_unknown),
                sizeRoom = before.pageCount?.let { pluralStringResource(R.plurals.pdf_outcome_pages, it, it) }
            )
            if (before.sizeBytes > 0) {
                val change = after?.bytes?.let { ((it - before.sizeBytes) * 100f / before.sizeBytes).roundToInt() } ?: 0
                val keeps = sized && (after == null || after.bytes != null && after.bytes != before.sizeBytes)
                if (change != 0 || keeps) Spacer(Modifier.height(6.dp))
                if (change != 0) ChangeBadge(change) else if (keeps) Box(Modifier.alpha(0f).clearAndSetSemantics {}) { ChangeBadge(-50) }
            }
        })
    }
}

/**
 * The first page large, with the result drawn on it: [result] paints over the page in its own coordinates (the rect
 * the page occupies) and [resultFilter] tints it (greyscale, invert). A switch underneath shows Original or Result, so
 * the person sees where the header goes, what is blacked out or how the sheet is laid out before running the tool.
 *
 * Given the file's [uri], a PDF of several pages can be swiped through (owner, 2026-11-19): the other pages are
 * rendered only when reached, with [resultFilter] on every page. [result] is drawn on the first page only unless
 * [resultOnEveryPage], because most tools work it out for the first page (a redaction box, a crop).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PdfResultPreview(
    facts: PdfFacts?,
    result: (DrawScope.(page: Rect, index: Int) -> Unit)? = null,
    resultFilter: ColorFilter? = null,
    /** Null: about 45 % of the screen's height (T2, 2026-12-18). */
    height: Dp? = null,
    uri: Uri? = null,
    resultOnEveryPage: Boolean = false,
    /**
     * Like [result], on every page, and given the page's own picture ([Bitmap]) so it can redraw the page itself (the
     * header and footer's make-room preview shrinks or extends each page, not only the first). Used instead of [result].
     */
    resultOnPage: (DrawScope.(page: Rect, index: Int, bitmap: Bitmap) -> Unit)? = null,
    /** A tap on the card opens the large preview of the result (Page numbers). */
    onOpen: (() -> Unit)? = null,
) {
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    val hasResult = result != null || resultOnPage != null || resultFilter != null
    val pageCount = facts?.pageCount ?: 0
    val swipeable = uri != null && pageCount > 1 && facts?.firstPage != null
    val context = LocalContext.current
    var viewing by rememberSaveable { mutableStateOf(false) }
    // Opened for a PDF that can be swiped or is being viewed large, and closed with the preview.
    var sessionFailed by remember(uri) { mutableStateOf(false) }
    val session by rememberPdfPreviewSession(if (swipeable || viewing) uri else null) { sessionFailed = true }
    // Read, but its first page could not be drawn: a line of words, not an empty panel (F945).
    val unreadable = facts != null && facts.firstPage == null
    val shownHeight = height ?: (LocalConfiguration.current.screenHeightDp * 0.45f).dp
    // Tap opens the shared large preview with pinch zoom (T2); a caller's own [onOpen] wins.
    val openLarge: (() -> Unit)? = onOpen ?: if (facts?.firstPage != null) ({ viewing = true }) else null
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val frame = Modifier
            .fillMaxWidth()
            .then(if (unreadable) Modifier.heightIn(min = 48.dp) else Modifier.height(shownHeight))
            .clip(RoundedCornerShape(20.dp))
            .then(if (openLarge != null) Modifier.clickable(onClickLabel = stringResource(R.string.orgp_view_preview), onClick = openLarge) else Modifier)
            .padding(4.dp)
        if (swipeable) {
            val pager = rememberPagerState { pageCount }
            HorizontalPager(state = pager, modifier = frame) { index ->
                val bitmap = if (index == 0) facts?.firstPage else {
                    val rendered by produceState<Bitmap?>(null, session, index) {
                        val open = session ?: return@produceState
                        value = withContext(Dispatchers.IO) { open.render(index, PREVIEW_PAGE_WIDTH) }
                    }
                    rendered
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (bitmap == null) PageOutlineArea()
                    else PreviewPageCanvas(
                        bitmap,
                        filter = if (showOriginal) null else resultFilter,
                        overlay = when {
                            showOriginal -> null
                            resultOnPage != null -> { page: Rect -> resultOnPage(page, index, bitmap) }
                            index > 0 && !resultOnEveryPage -> null
                            else -> result?.let { draw -> { page: Rect -> draw(page, index) } }
                        },
                        description = stringResource(R.string.viewer_page_of, index + 1, pageCount)
                    )
                }
            }
            // Where the person is, and that there is more to see.
            Text(
                stringResource(R.string.viewer_page_of, pager.currentPage + 1, pageCount) +
                    if (pager.currentPage == 0) " · " + stringResource(R.string.tools_preview_swipe_hint) else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        } else {
            Box(frame, contentAlignment = Alignment.Center) {
                val bitmap = facts?.firstPage
                if (bitmap == null) {
                    if (facts == null) FileLoadingAnimation(size = 88.dp)
                    else Text(
                        stringResource(R.string.orgp_page_not_shown),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(12.dp)
                    )
                } else {
                    PreviewPageCanvas(
                        bitmap,
                        filter = if (showOriginal) null else resultFilter,
                        overlay = when {
                            showOriginal -> null
                            resultOnPage != null -> { page: Rect -> resultOnPage(page, 0, bitmap) }
                            else -> result?.let { draw -> { page: Rect -> draw(page, 0) } }
                        },
                        description = stringResource(if (hasResult && !showOriginal) R.string.img_tool_result else R.string.img_tool_original)
                    )
                }
            }
        }
        if (hasResult && facts?.firstPage != null) {
            SegmentedChoice(
                options = listOf(false to stringResource(R.string.img_tool_result), true to stringResource(R.string.img_tool_original)),
                selected = showOriginal,
                onSelect = { showOriginal = it }
            )
        }
    }
    if (viewing && facts?.firstPage != null) {
        val density = LocalDensity.current
        val first = facts.firstPage
        val total = if (pageCount > 0) pageCount else 1
        fun draw(bitmap: Bitmap, index: Int): Bitmap = composeResultBitmap(
            bitmap, resultFilter,
            resultOnPage?.let { d -> { page: Rect -> d(page, index, bitmap) } }
                ?: result?.takeIf { index == 0 || resultOnEveryPage }?.let { d -> { page: Rect -> d(page, index) } },
            density
        )
        ResultPreviewScreen(
            title = stringResource(R.string.orgp_view_preview),
            pageCount = total,
            render = { index, width ->
                val source = withContext(Dispatchers.IO) { if (index == 0 && session == null) first else awaitOpened({ session }, { sessionFailed })?.render(index, width) ?: first.takeIf { index == 0 } }
                source?.let { draw(it, index) }
            },
            originalRender = if (hasResult) ({ index, width ->
                withContext(Dispatchers.IO) { if (index == 0 && session == null) first else awaitOpened({ session }, { sessionFailed })?.render(index, width) ?: first.takeIf { index == 0 } }
            }) else null,
            confirmLabel = stringResource(R.string.common_close),
            onConfirm = { viewing = false },
            onBack = { viewing = false }
        )
    }
}

/** [source] with [filter] and [overlay] baked in, for the large preview; the overlay gets the whole bitmap as the page. */
internal fun composeResultBitmap(source: Bitmap, filter: ColorFilter?, overlay: (DrawScope.(page: Rect) -> Unit)?, density: androidx.compose.ui.unit.Density): Bitmap {
    if (filter == null && overlay == null) return source
    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val target = out.asImageBitmap()
    val canvas = androidx.compose.ui.graphics.Canvas(target)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, canvas, Size(source.width.toFloat(), source.height.toFloat())) {
        drawImage(source.asImageBitmap(), colorFilter = filter)
        overlay?.invoke(this, Rect(Offset.Zero, size))
    }
    return out
}

/** Width the swiped-to pages are rendered at: the same as the first page in [loadPdfFacts]. */
private const val PREVIEW_PAGE_WIDTH = 900

/** One page fitted into the space, with a soft shadow and an outline, tinted by [filter] and painted on by [overlay]. */
@Composable
private fun PreviewPageCanvas(
    bitmap: Bitmap,
    filter: ColorFilter?,
    overlay: (DrawScope.(page: Rect) -> Unit)?,
    description: String
) {
    val pageColour = MaterialTheme.colorScheme.outlineVariant
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }) {
        val scale = minOf(size.width / bitmap.width, size.height / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val page = Rect(Offset((size.width - w) / 2f, (size.height - h) / 2f), Size(w, h))
        drawRoundRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.12f), page.topLeft + Offset(0f, 6f), page.size, CornerRadius(6f))
        drawImage(
            image,
            dstOffset = IntOffset(page.left.roundToInt(), page.top.roundToInt()),
            dstSize = IntSize(w.roundToInt(), h.roundToInt()),
            colorFilter = filter
        )
        drawRect(pageColour, page.topLeft, page.size, style = Stroke(1f))
        overlay?.invoke(this, page)
    }
}

/**
 * "How it works": the tool's own demonstration, with a word on what it does ([about] when the page gives one, else
 * the tool's one-line introduction). Folded when the page opens (declutter, 2026-11-19: it used to open at full height
 * above the file), except on a new user's first visit to the tool; one tap shows or hides it, and it stays as left while
 * the page is open.
 */
@Composable
internal fun ToolDemoCard(toolId: String?, about: String? = null) {
    val scene = toolId?.let { toolDemoScene(it) }
    if (scene == null && about == null) return
    // Open the first time someone new to the app reaches this tool, so they see what it does without hunting for it;
    // folded on every later visit until they tap it (owner, 2026-11-19). "New" is as for the other introductions
    // (FirstRunHints: armed by finishing the welcome, re-armed by Settings > Show introductions again), so someone
    // updating from an older version is not shown every card again.
    val context = LocalContext.current
    val firstVisit = remember(toolId) {
        toolId != null && FirstRunHints.isDue(context, FirstRunHints.demoKey(toolId))
    }
    var open by rememberSaveable(toolId) { mutableStateOf(firstVisit) }
    LaunchedEffect(toolId) {
        if (firstVisit && toolId != null) {
            FirstRunHints.markSeen(context, FirstRunHints.demoKey(toolId))
        }
    }
    val stateText = stringResource(if (open) R.string.tool_demo_shown else R.string.tool_demo_hidden)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { open = !open }
                    .semantics { stateDescription = stateText }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.PlayCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(12.dp))
                Text(stringResource(R.string.tool_demo_how_it_works), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    if (scene != null) ToolDemo(scene, Modifier.fillMaxWidth().height(160.dp).testTag("tool-demo-$toolId"))
                    val text = about ?: toolId?.let { id -> toolIntro(id)?.let { stringResource(it.description) } }
                    if (text != null) {
                        if (scene != null) Spacer(Modifier.height(8.dp))
                        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
