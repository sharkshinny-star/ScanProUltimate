package com.example.scanpro.feature.tools.redact

import com.example.scanpro.core.designsystem.onPaperAccent
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfRedactTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val REDACT_PREVIEW_TAG = "redact_preview"
internal const val REDACT_PREVIEW_UNDO_TAG = "redact_preview_undo"
internal fun redactBoxTag(occurrence: Int) = "redact_box_$occurrence"

/**
 * E21: every page with a match, full screen, one at a time, with its boxes. A black box is blacked out; tapping it
 * keeps that one place readable (an outlined box), and tapping again blacks it out again. Undo steps back.
 */
@Composable
internal fun RedactMatchesPreview(
    uri: Uri,
    index: PdfRedactTools.TextIndex,
    search: PdfRedactTools.RedactSearch,
    startPage: Int,
    kept: Set<Int>,
    canUndo: Boolean,
    onToggle: (Int) -> Unit,
    onUndo: () -> Unit,
    onClose: () -> Unit
) {
    val pages = search.matchedPages
    if (pages.isEmpty()) return
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag(REDACT_PREVIEW_TAG), color = MaterialTheme.colorScheme.surface) {
            val session by rememberPdfPreviewSession(uri)
            val pager = rememberPagerState(initialPage = pages.indexOf(startPage).coerceAtLeast(0)) { pages.size }
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().wrapContentHeight()) {
                    IconButton(onClick = onClose, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                    }
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            stringResource(R.string.tools_redact_review_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val page = pages[pager.currentPage.coerceIn(0, pages.lastIndex)]
                        Text(
                            stringResource(R.string.viewer_page_of, page + 1, index.pageCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    stringResource(R.string.tools_redact_preview_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                )
                HorizontalPager(pager, modifier = Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 0) { i ->
                    val page = pages[i]
                    RedactPreviewPage(session, page, index.pageSize(page), search.occurrencesOn(page), kept, onToggle)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().wrapContentHeight().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (kept.isEmpty()) {
                            pluralStringResource(R.plurals.edit_redact_matches, search.occurrences, search.occurrences)
                        } else {
                            pluralStringResource(R.plurals.tools_redact_kept, kept.size, kept.size)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    TextButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.heightIn(min = 48.dp).testTag(REDACT_PREVIEW_UNDO_TAG)) {
                        Text(stringResource(R.string.common_undo), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** One page: its picture, a black box per place to black out and an outlined one per place kept, each a toggle. */
@Composable
private fun RedactPreviewPage(
    session: PdfPreviewSession?,
    page: Int,
    sizePt: Pair<Float, Float>,
    places: Map<Int, List<RectF>>,
    kept: Set<Int>,
    onToggle: (Int) -> Unit
) {
    val (widthPt, heightPt) = sizePt
    val picture by produceState<Bitmap?>(null, session, page) {
        val open = session ?: return@produceState
        value = withContext(Dispatchers.IO) { runCatching { open.render(page, PREVIEW_RENDER_WIDTH) }.getOrNull() }
    }
    val keptLabel = stringResource(R.string.tools_redact_box_kept)
    val goneLabel = stringResource(R.string.tools_redact_box_hidden)
    val outline = onPaperAccent()
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        // The whole page fits the space, by width or by height, whichever runs out first.
        val pageW = minOf(maxWidth, maxHeight * (widthPt / heightPt))
        val pageH = pageW * (heightPt / widthPt)
        val k = pageW.value / widthPt
        Box(
            Modifier
                .requiredSize(pageW, pageH)
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            picture?.let { bitmap ->
                val image = remember(bitmap) { bitmap.asImageBitmap() }
                Image(image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            }
            for ((occurrence, rects) in places) {
                val isKept = occurrence in kept
                for (r in rects) {
                    // At least 24 dp to tap, centred on the word, so a small line of text can still be reached.
                    val w = (r.width() * k).dp
                    val h = (r.height() * k).dp
                    val tw = maxOf(w, MIN_TAP)
                    val th = maxOf(h, MIN_TAP)
                    Box(
                        Modifier
                            .offset((r.left * k).dp - (tw - w) / 2, (r.top * k).dp - (th - h) / 2)
                            .requiredSize(tw, th)
                            .testTag(redactBoxTag(occurrence))
                            .semantics { contentDescription = if (isKept) keptLabel else goneLabel }
                            .toggleable(value = !isKept, role = Role.Checkbox) { onToggle(occurrence) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .requiredSize(w, h)
                                .then(if (isKept) Modifier.border(2.dp, outline) else Modifier.background(Color.Black))
                        )
                    }
                }
            }
        }
    }
}

private val MIN_TAP: Dp = 24.dp
private const val PREVIEW_RENDER_WIDTH = 1080
