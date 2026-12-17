package com.example.scanpro.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.data.LibrarySort

/** Test tag of the control row ("n items · Date ↓ · list/grid") every Files segment shows above its list. */
internal const val FILES_CONTROL_ROW_TAG = "files-control-row"

/**
 * The one control row of every Files segment (UX round 3, U27): how many items, the sort order as one button and the
 * list/grid switch. Each part is bounded (a 48 dp icon button, a text button that wraps its label), so the row is never
 * taller than its buttons, and the count may take two lines at a large text size rather than push the buttons out.
 */
@Composable
internal fun FilesControlRow(
    count: String?,
    sortButton: @Composable () -> Unit,
    grid: Boolean,
    onGridChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    heading: String? = null
) {
    Row(modifier.fillMaxWidth().testTag(FILES_CONTROL_ROW_TAG), verticalAlignment = Alignment.CenterVertically) {
        if (heading != null) {
            Text(heading, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            count.orEmpty(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        sortButton()
        IconButton(onClick = { onGridChange(!grid) }) {
            Icon(
                if (grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                contentDescription = stringResource(if (grid) R.string.lib_cd_show_as_list else R.string.lib_cd_show_as_grid)
            )
        }
    }
}

/** A sort order as one text button: its name and a direction arrow; the menu is [content]. */
@Composable
internal fun SortButton(label: String, ascending: Boolean, modifier: Modifier = Modifier, stateText: String? = null, content: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val direction = stringResource(if (ascending) R.string.phone_pdfs_sort_ascending else R.string.phone_pdfs_sort_descending)
    Box(modifier) {
        TextButton(onClick = { open = true }, modifier = Modifier.semantics { stateDescription = stateText ?: "$label, $direction" }) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            Icon(if (ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { content { open = false } }
    }
}

/** The documents' sort menu (key, then direction in the key's own words), as one button for the control row. */
@Composable
internal fun LibrarySortButton(sort: LibrarySort, ascending: Boolean, onSortChange: (LibrarySort) -> Unit, onAscendingChange: (Boolean) -> Unit) {
    // The state is the order in the key's own words ("Recent, Newest first"), as the bar's sort icon said it.
    val state = stringResource(sort.label) + ", " + stringResource(if (ascending) sort.ascendingLabel else sort.descendingLabel)
    SortButton(stringResource(sort.label), ascending, stateText = state) { close ->
        LibrarySort.entries.forEach { option ->
            DropdownMenuItem(
                text = { Text(stringResource(option.label)) },
                trailingIcon = { if (sort == option) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.lib_cd_selected)) },
                onClick = { onSortChange(option); close() }
            )
        }
        HorizontalDivider()
        // The direction, in the key's own words: Newest / Oldest first, A to Z / Z to A, Largest / Smallest first.
        listOf(true to sort.ascendingLabel, false to sort.descendingLabel).forEach { (asc, label) ->
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                trailingIcon = { if (ascending == asc) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.lib_cd_selected)) },
                onClick = { onAscendingChange(asc); close() }
            )
        }
    }
}

/** What the segments are: Scans (the library), Made with tools (the tools' results) and On this phone (every file). */
internal enum class FilesSegment { SCANS, TOOLS, PHONE }

/**
 * Asks Files to open on a segment. Home's See all, the "Made in ScanAnyTime" tile and the Files menu set it before they
 * switch to the Files tab (or while Files is showing); the Files screen takes it once and clears it, like
 * `ToolsFocusRequest` for the Tools tab.
 */
object FilesSegmentRequest {
    internal data class Request(val segment: FilesSegment, val openedList: Boolean = false)
    internal val pending = kotlinx.coroutines.flow.MutableStateFlow<Request?>(null)

    fun scans() { pending.value = Request(FilesSegment.SCANS) }
    fun madeWithTools(opened: Boolean = false) { pending.value = Request(FilesSegment.TOOLS, opened) }
    fun onThisPhone() { pending.value = Request(FilesSegment.PHONE) }

    /**
     * Home's Recent "See all": Files on the segment of the newest item in that list (a scan: Scans; a tool's result: Made
     * with tools; an opened PDF: Made with tools on its Opened list), so See all starts where the first row came from
     * (R3-m8). An empty list asks for Scans.
     */
    internal fun forRecent(newest: HomeRecentEntry?) {
        when (newest) {
            is HomeRecentEntry.Made -> madeWithTools()
            is HomeRecentEntry.Opened -> madeWithTools(opened = true)
            is HomeRecentEntry.Scan, null -> scans()
        }
    }
}

/** A date header of the Scans list ("Today", "Yesterday", "This week", "Earlier this month", then month names). */
@Composable
internal fun DateHeader(bucket: DateBucket, modifier: Modifier = Modifier) {
    val label = when (bucket.kind) {
        DateBucket.Kind.TODAY -> stringResource(R.string.files_hdr_today)
        DateBucket.Kind.YESTERDAY -> stringResource(R.string.files_hdr_yesterday)
        DateBucket.Kind.THIS_WEEK -> stringResource(R.string.files_hdr_this_week)
        DateBucket.Kind.EARLIER_THIS_MONTH -> stringResource(R.string.files_hdr_earlier_month)
        DateBucket.Kind.MONTH -> remember(bucket) { monthLabel(bucket) }
    }
    Text(
        label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 2.dp)
            .semantics { heading() }.testTag("files-date-header")
    )
}

/** "November", or "November 2024" when it is not this year, in the phone's language. */
private fun monthLabel(bucket: DateBucket): String {
    val cal = java.util.Calendar.getInstance().also { it.clear(); it.set(bucket.year, bucket.month, 15, 12, 0) }
    val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) == bucket.year
    return android.text.format.DateUtils.formatDateTime(
        null, cal.timeInMillis,
        android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_NO_MONTH_DAY or
            if (thisYear) android.text.format.DateUtils.FORMAT_NO_YEAR else android.text.format.DateUtils.FORMAT_SHOW_YEAR
    )
}
