package com.example.scanpro.feature.tools.pages

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.withContext

internal const val PAGE_PICKER_CUSTOM_FIELD_TAG = "page_picker_custom_field"
internal const val PAGE_PICKER_SUMMARY_TAG = "page_picker_summary"
internal const val PAGE_PICKER_GRID_TAG = "page_picker_grid"

/**
 * A5: the chips and the summary line of the page-range picker, without a grid, for screens that already show the pages
 * (the organiser's Extract, Delete and Rotate). Pages are 0-based indices; [selected] is the current choice and every
 * chip answers with the new one through [onSelectedChange]. Chips: All, Odd pages, Even pages, This page (only when
 * [currentPage] is given), Custom range (a typed "1-3, 7" field) and Invert; [extraChips] adds screen-specific ones
 * (Landscape pages). The chips scroll sideways in one row, so the height is fixed at one chip row plus the summary
 * (plus the field while Custom is open); the width is the parent's.
 */
@Composable
internal fun PageSelectorChips(
    pageCount: Int,
    selected: Set<Int>,
    onSelectedChange: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    currentPage: Int? = null,
    extraChips: @Composable RowScope.() -> Unit = {},
    /** Replaces the summary line (for example "Page 3 marked. Tap the last page of the range."). */
    hint: String? = null
) {
    var customOpen by rememberSaveable { mutableStateOf(false) }
    var customText by rememberSaveable { mutableStateOf("") }
    var customError by rememberSaveable { mutableStateOf<String?>(null) }
    val all = PageSelection.all(pageCount)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectorChip(stringResource(R.string.prp_all), selected == all && pageCount > 0, "all") { customOpen = false; onSelectedChange(all) }
            SelectorChip(stringResource(R.string.prp_odd), selected == PageSelection.odd(pageCount) && pageCount > 0, "odd") { customOpen = false; onSelectedChange(PageSelection.odd(pageCount)) }
            SelectorChip(stringResource(R.string.prp_even), selected == PageSelection.even(pageCount) && pageCount > 1, "even") { customOpen = false; onSelectedChange(PageSelection.even(pageCount)) }
            if (currentPage != null) {
                SelectorChip(stringResource(R.string.prp_this_page), selected == PageSelection.only(currentPage, pageCount), "this") { customOpen = false; onSelectedChange(PageSelection.only(currentPage, pageCount)) }
            }
            extraChips()
            SelectorChip(stringResource(R.string.prp_custom), customOpen, "custom") {
                customOpen = !customOpen
                if (customOpen && customText.isEmpty()) customText = PageSelection.label(selected)
            }
            SelectorChip(stringResource(R.string.prp_invert), false, "invert") { onSelectedChange(PageSelection.invert(pageCount, selected)) }
        }
        if (customOpen) {
            OutlinedTextField(
                value = customText,
                onValueChange = { text ->
                    customText = text
                    if (text.isBlank()) { customError = null; onSelectedChange(emptySet()) }
                    else PageSelection.parse(text, pageCount).fold(
                        onSuccess = { customError = null; onSelectedChange(it) },
                        onFailure = { customError = it.message ?: "" }
                    )
                },
                label = { Text(stringResource(R.string.prp_custom_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                isError = customError != null,
                supportingText = customError?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(PAGE_PICKER_CUSTOM_FIELD_TAG)
            )
        }
        Text(
            hint ?: summaryText(pageCount, selected),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .testTag(PAGE_PICKER_SUMMARY_TAG)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

@Composable
private fun summaryText(pageCount: Int, selected: Set<Int>): String =
    if (selected.isEmpty()) stringResource(R.string.prp_summary_none, pageCount)
    else pluralStringResource(R.plurals.prp_summary, pageCount, selected.size, pageCount, PageSelection.label(selected))

@Composable
private fun SelectorChip(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("page_chip_$tag")
    )
}

/**
 * A5, the full picker: [PageSelectorChips] over a thumbnail grid. Tap a page to toggle it; press and hold a page to mark
 * the start of a range, then tap the last page ("to here") to choose every page between. Pages are 0-based; [thumbnail]
 * draws one page small (cache the bitmaps behind it: tiles ask again as they scroll back into view). The grid is lazy,
 * so a 500-page file costs only the tiles on screen. It needs a bounded height (a fixed one, or weight inside a Column):
 * never put it inside a vertical scroll.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PageRangePicker(
    pageCount: Int,
    selected: Set<Int>,
    onSelectedChange: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    currentPage: Int? = null,
    thumbnail: suspend (page: Int) -> Bitmap? = { null },
    tileMinSize: Dp = 96.dp,
    extraChips: @Composable RowScope.() -> Unit = {}
) {
    var anchor by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(modifier.fillMaxWidth()) {
        PageSelectorChips(
            pageCount, selected, onSelectedChange,
            currentPage = currentPage, extraChips = extraChips,
            hint = anchor?.let { stringResource(R.string.prp_anchor_hint, it + 1) }
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(tileMinSize),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth().testTag(PAGE_PICKER_GRID_TAG)
        ) {
            items((0 until pageCount).toList(), key = { it }) { page ->
                PickerTile(
                    page = page,
                    chosen = page in selected,
                    isAnchor = anchor == page,
                    thumbnail = thumbnail,
                    onClick = {
                        val start = anchor
                        when {
                            start == null -> onSelectedChange(PageSelection.toggle(selected, page))
                            start == page -> anchor = null
                            else -> { onSelectedChange(PageSelection.toHere(selected, start, page, pageCount)); anchor = null }
                        }
                    },
                    onLongClick = { anchor = page; onSelectedChange(selected + page) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PickerTile(
    page: Int,
    chosen: Boolean,
    isAnchor: Boolean,
    thumbnail: suspend (Int) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val bitmap by produceState<Bitmap?>(null, page) { value = withContext(BackgroundWork.thumbnails) { thumbnail(page) } }
    val name = stringResource(R.string.tools_page_number, page + 1)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (isAnchor) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(role = Role.Checkbox, onClick = onClick, onLongClick = onLongClick)
            .semantics { contentDescription = name; toggleableState = ToggleableState(chosen) }
            .testTag("page_tile_${page + 1}")
    ) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
            ) {
                bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            }
            Text(
                "${page + 1}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
