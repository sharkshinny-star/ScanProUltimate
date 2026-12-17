package com.example.scanpro.feature.document

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.intelligence.DetectedTable
import com.example.scanpro.intelligence.OcrLayout
import com.example.scanpro.model.ScanPage

/** A table found on one page of the document, for the check before the Excel export (W8-C). */
internal data class PageTable(val pageNumber: Int, val table: DetectedTable)

/**
 * The tables on the document's pages, in page order. Pages without recognised word positions (corrected by hand, or
 * read before positions were kept) are left out: the export writes those one line per row, as before.
 */
internal fun pageTables(pages: List<ScanPage>): List<PageTable> =
    pages.sortedBy { it.position }.mapIndexedNotNull { index, page ->
        if (page.ocrWords.isEmpty()) null else OcrLayout.detectTable(page.ocrWords)?.let { PageTable(index + 1, it) }
    }

/** The table list inside the sheet (layout tests find it by this). */
internal const val TABLE_PREVIEW_LIST_TAG = "tablePreviewList"

/** One table's grid. */
internal const val TABLE_PREVIEW_GRID_TAG = "tablePreviewGrid"

/** The Export button. */
internal const val TABLE_PREVIEW_EXPORT_TAG = "tablePreviewExport"

/** A grid shows this many rows; a table with only one or two more shows them all rather than "+1 more rows". */
private const val PREVIEW_ROWS = 8

/**
 * "Check the table" before an Excel export (W8-C): what Excel is about to get, as a grid per page that has a table
 * (rows by columns, the first lines of it), with Export and Cancel. The grid is read-only; the export is the same one
 * the document screen already had, so Export here and the old direct export give the same file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TablePreviewSheet(tables: List<PageTable>, onDismiss: () -> Unit, onExport: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        TablePreviewContent(tables, onDismiss, onExport)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TablePreviewContent(tables: List<PageTable>, onCancel: () -> Unit, onExport: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            stringResource(R.string.r4_table_review_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        // The grids first, the one-line explanation under them as a footnote: at large text or in a long translation it scrolls
        // with them and never pushes the grids or the buttons off.
        LazyColumn(
            Modifier.weight(1f, fill = false).padding(top = 4.dp).testTag(TABLE_PREVIEW_LIST_TAG),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(tables, key = { it.pageNumber }) { TableGrid(it) }
            item(key = "hint") {
                Text(
                    stringResource(R.string.r4_table_review_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.common_cancel)) }
            Button(onClick = onExport, modifier = Modifier.heightIn(min = 48.dp).testTag(TABLE_PREVIEW_EXPORT_TAG)) {
                Text(stringResource(R.string.r4_table_review_export))
            }
        }
    }
}

@Composable
private fun TableGrid(entry: PageTable) {
    val rows = entry.table.rows
    val shown = if (rows.size <= PREVIEW_ROWS + 1) rows else rows.take(PREVIEW_ROWS)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.r4_table_review_page, entry.pageNumber, rows.size, entry.table.columns),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        BoxWithConstraints(Modifier.fillMaxWidth().testTag(TABLE_PREVIEW_GRID_TAG)) {
            // Few columns share the width; many scroll sideways at a readable cell width.
            val cell: Dp = (maxWidth / entry.table.columns).coerceIn(88.dp, 140.dp)
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                    .horizontalScroll(rememberScrollState())
            ) {
                Column {
                    shown.forEach { row ->
                        // One row is read as one piece by a screen reader.
                        Row(Modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) {}) {
                            repeat(entry.table.columns) { column ->
                                Box(
                                    Modifier
                                        .width(cell)
                                        .fillMaxHeight()
                                        .heightIn(min = 36.dp)
                                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(row.getOrElse(column) { "" }, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (shown.size < rows.size) {
            Text(
                stringResource(R.string.r4_table_review_more_rows, rows.size - shown.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
