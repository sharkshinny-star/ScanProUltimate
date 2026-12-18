package com.example.scanpro.feature.viewer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfRedactTools

/*
 * E17: the viewer's search shows where each word was found. Every place has its translucent box on the page (the one
 * being looked at in a stronger colour), the count is of places, not pages, and a sheet lists every place with the
 * words around it.
 */

internal const val SEARCH_RESULTS_ROW_TAG = "viewer-search-results-row"
internal const val SEARCH_RESULTS_SHEET_TAG = "viewer-search-results-sheet"
internal fun searchResultTag(i: Int) = "viewer-search-result-$i"

private val HitFill = Color(0x66FFD54F)
private val CurrentFill = Color(0x99FF8F00)
private val CurrentEdge = Color(0xFFE65100)

/**
 * Draws the boxes of [hits] that are on [page] over it. Read when drawing, so a new search or the next match redraws
 * the page without composing it again. Boxes are in points from the page's top-left corner, as shown.
 */
internal fun Modifier.searchHighlights(
    page: Int,
    hits: () -> List<PdfRedactTools.TextHit>,
    current: () -> Int,
    pageWidthPt: () -> Float
): Modifier = drawWithContent {
    drawContent()
    val all = hits()
    if (all.isEmpty()) return@drawWithContent
    val k = size.width / pageWidthPt().coerceAtLeast(1f)
    val now = current()
    all.forEachIndexed { i, hit ->
        if (hit.page != page) return@forEachIndexed
        for (r in hit.boxes) {
            val topLeft = Offset(r.left * k, r.top * k)
            val box = Size(r.width() * k, r.height() * k)
            if (i == now) {
                drawRect(CurrentFill, topLeft, box)
                drawRect(CurrentEdge, topLeft, box, style = Stroke(2.dp.toPx()))
            } else {
                drawRect(HitFill, topLeft, box)
            }
        }
    }
}

/** Under the search bar: "3 of 17" and Show all. Its height follows the text, so large text does not clip it. */
@Composable
internal fun SearchResultsRow(position: Int, total: Int, onShowAll: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .padding(start = 16.dp, end = 8.dp)
            .testTag(SEARCH_RESULTS_ROW_TAG)
    ) {
        Text(
            stringResource(R.string.viewer_search_position, position, total),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
        )
        TextButton(onClick = onShowAll, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.viewer_search_show_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Every place found, with the words around it; tapping one goes there. The one being looked at is in bold type. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchResultsSheet(
    query: String,
    hits: List<PdfRedactTools.TextHit>,
    current: Int,
    pageCount: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().testTag(SEARCH_RESULTS_SHEET_TAG)) {
            Text(
                pluralStringResource(R.plurals.viewer_search_results_title, hits.size, hits.size, query),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }
            )
            val list = rememberLazyListState()
            LaunchedEffect(Unit) { if (current in hits.indices) list.scrollToItem(current) }
            LazyColumn(state = list, modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(hits) { i, hit ->
                    SearchResultItem(hit, pageCount, selected = i == current, modifier = Modifier.testTag(searchResultTag(i))) { onPick(i) }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SearchResultItem(hit: PdfRedactTools.TextHit, pageCount: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val snippet = buildAnnotatedString {
        append(hit.before)
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, background = HitFill)) { append(hit.match) }
        append(hit.after)
    }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            stringResource(R.string.viewer_page_of, hit.page + 1, pageCount.coerceAtLeast(hit.page + 1)),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else null
        )
        Text(snippet, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
