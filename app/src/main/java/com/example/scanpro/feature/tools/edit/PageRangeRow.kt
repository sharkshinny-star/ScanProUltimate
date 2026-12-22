package com.example.scanpro.feature.tools.edit

import androidx.compose.foundation.layout.FlowRow
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.rememberPdfPageRender
import com.example.scanpro.feature.tools.pages.PageRangePicker
import com.example.scanpro.feature.tools.pages.PageSelection

/** Keeps a page set (0-based) across rotation and process death. */
internal val PageSetSaver = listSaver<Set<Int>, Int>(save = { it.sorted() }, restore = { it.toSet() })

internal const val PAGE_RANGE_ROW_TAG = "page_range_row"
internal const val PAGE_RANGE_CHOOSE_TAG = "page_range_choose"

/**
 * T21: the page-range row shared by Greyscale, Invert colours, Flatten and OCR. One line, "All pages" or the chosen pages
 * and a "Choose pages…" button that opens the shared [PageRangePicker] in a bottom sheet of bounded height (a picker
 * must never sit inside the page's own vertical scroll). [selected] is null for every page; the sheet's Done button
 * answers with the new choice, and an empty choice is not accepted (Done stays off) so there is never a run on nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageRangeRow(
    uri: Uri,
    pageCount: Int?,
    selected: Set<Int>?,
    onSelectedChange: (Set<Int>?) -> Unit,
    modifier: Modifier = Modifier
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val enabled = pageCount != null && pageCount > 1
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().testTag(PAGE_RANGE_ROW_TAG)
    ) {
        // The button goes under the words where the two do not fit side by side (long words, large text).
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                when {
                    selected == null || pageCount == null -> stringResource(R.string.prr_all_pages)
                    else -> pluralStringResource(R.plurals.prr_chosen, selected.size, selected.size, pageCount, PageSelection.label(selected))
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 10.dp)
            )
            TextButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.testTag(PAGE_RANGE_CHOOSE_TAG)) {
                Text(stringResource(R.string.prr_choose), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (open && pageCount != null) {
        var draft by rememberSaveable(stateSaver = PageSetSaver) { mutableStateOf(selected ?: PageSelection.all(pageCount)) }
        val drawPage = rememberPdfPageRender(uri)
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(Modifier.fillMaxHeight(0.85f)) {
                PageRangePicker(
                    pageCount = pageCount,
                    selected = draft,
                    onSelectedChange = { draft = it },
                    modifier = Modifier.weight(1f),
                    currentPage = 0,
                    thumbnail = { page -> drawPage(page, PICKER_THUMB_WIDTH) }
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { open = false }) { Text(stringResource(R.string.common_cancel)) }
                    TextButton(
                        enabled = draft.isNotEmpty(),
                        onClick = {
                            onSelectedChange(if (draft.size == pageCount) null else draft)
                            open = false
                        }
                    ) { Text(stringResource(R.string.prr_done)) }
                }
            }
        }
    }
}

private const val PICKER_THUMB_WIDTH = 200
