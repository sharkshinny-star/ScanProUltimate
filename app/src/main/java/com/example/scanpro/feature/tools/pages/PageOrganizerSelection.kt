package com.example.scanpro.feature.tools.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R

// W2-D: Organise pages selects several pages by tapping them and acts on them from a bar at the foot of the screen.
// The functions here are pure so the bar's work can be tested without a PDF.

/** The pages with the [picked] ones (by original index) turned a quarter clockwise. */
internal fun rotatePicked(pages: List<ThumbnailPageModel>, picked: Set<Int>): List<ThumbnailPageModel> =
    turnPicked(pages, picked, 90)

/** The pages with the [picked] ones turned by [degrees] (90 right, -90 left); the turn stays in 0..359, so left then right is no change. */
internal fun turnPicked(pages: List<ThumbnailPageModel>, picked: Set<Int>, degrees: Int): List<ThumbnailPageModel> =
    pages.map { if (it.index in picked) it.copy(rotation = turned(it.rotation, degrees)) else it }

/** [rotation] turned by [degrees], kept in 0..359. */
internal fun turned(rotation: Int, degrees: Int): Int = ((rotation + degrees) % 360 + 360) % 360

/**
 * Where the pages the person has chosen in [mode] stand: ticked ones in Extract, the ones marked for removal in Delete.
 * Positions in the list (0-based), as the cards are numbered, not the pages' original numbers: Extract reached from
 * Organise keeps the arranged order, and "Odd" or "2-4" must mean the numbers on screen.
 */
internal fun chosenPages(pages: List<ThumbnailPageModel>, mode: String): Set<Int> =
    pages.indices.filter { pages[it].selected != (mode == "delete") }.toSet()

/** [pages] with exactly those at the positions [chosen] ticked (Extract) or marked for removal (Delete). */
internal fun withChosenPages(pages: List<ThumbnailPageModel>, mode: String, chosen: Set<Int>): List<ThumbnailPageModel> =
    pages.mapIndexed { position, page -> page.copy(selected = (position in chosen) != (mode == "delete")) }

/** The pages with the [picked] ones marked kept or removed. */
internal fun keepPicked(pages: List<ThumbnailPageModel>, picked: Set<Int>, kept: Boolean): List<ThumbnailPageModel> =
    pages.map { if (it.index in picked) it.copy(selected = kept) else it }

/**
 * The pages with the [picked] ones together at the start or the end, in the order they were picked: the order the
 * numbered pills show.
 */
internal fun movePicked(pages: List<ThumbnailPageModel>, picked: List<Int>, toStart: Boolean): List<ThumbnailPageModel> {
    val (chosen, staying) = pages.partition { it.index in picked }
    val moving = chosen.sortedBy { picked.indexOf(it.index) }
    return if (toStart) moving + staying else staying + moving
}

/**
 * Extract with these pages: the pages as arranged now, the [picked] ones ticked, ready for the Extract mode's own
 * confirmation. Turns and order stay.
 */
internal fun pickedForExtract(pages: List<ThumbnailPageModel>, picked: Set<Int>): List<ThumbnailPageModel> =
    pages.map { it.copy(selected = it.index in picked) }

/** What Delete does to the selection: removes the pages, or, when every picked page is removed already, keeps them again. */
internal fun pickedAreAllRemoved(pages: List<ThumbnailPageModel>, picked: Set<Int>): Boolean =
    picked.isNotEmpty() && pages.filter { it.index in picked }.all { !it.selected }

internal const val ORGANIZER_SELECTION_BAR_TAG = "organizer_selection_bar"
internal const val ORGANIZER_ACTION_ROTATE_TAG = "organizer_action_rotate"
internal const val ORGANIZER_ACTION_DELETE_TAG = "organizer_action_delete"
internal const val ORGANIZER_ACTION_EXTRACT_TAG = "organizer_action_extract"
internal const val ORGANIZER_ACTION_MOVE_TAG = "organizer_action_move"
internal const val ORGANIZER_MOVE_START_TAG = "organizer_move_start"
internal const val ORGANIZER_MOVE_END_TAG = "organizer_move_end"
internal const val ORGANIZER_SELECT_ALL_TAG = "organizer_select_all"
internal const val ORGANIZER_CLEAR_SELECTION_TAG = "organizer_clear_selection"

/**
 * The bar at the foot of Organise pages while pages are selected: how many, Select all and Clear, then Rotate, Delete
 * (Keep when every picked page is removed already), Extract (when the mode switch exists) and Move (to start or end). Its
 * height is its content's: one line of count and four one-line actions, each at least 56 dp tall.
 */
@Composable
internal fun OrganizerSelectionBar(
    pickedCount: Int,
    allPicked: Boolean,
    deleteMeansKeep: Boolean,
    onRotate: () -> Unit,
    onDelete: () -> Unit,
    onExtract: (() -> Unit)?,
    onMoveToStart: () -> Unit,
    onMoveToEnd: () -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().testTag(ORGANIZER_SELECTION_BAR_TAG)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.ux3_org_selected, pickedCount, pickedCount),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                )
                if (!allPicked) {
                    TextButton(onClick = onSelectAll, modifier = Modifier.heightIn(min = 48.dp).testTag(ORGANIZER_SELECT_ALL_TAG)) {
                        Text(stringResource(R.string.ux3_org_select_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = onClear, modifier = Modifier.size(48.dp).testTag(ORGANIZER_CLEAR_SELECTION_TAG)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ux3_org_clear_selection))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                BarAction(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.tools_page_rotate), onRotate, Modifier.weight(1f).testTag(ORGANIZER_ACTION_ROTATE_TAG))
                BarAction(
                    if (deleteMeansKeep) Icons.AutoMirrored.Filled.Undo else Icons.Default.Delete,
                    stringResource(if (deleteMeansKeep) R.string.ux3_org_action_keep else R.string.common_delete),
                    onDelete,
                    Modifier.weight(1f).testTag(ORGANIZER_ACTION_DELETE_TAG),
                    destructive = !deleteMeansKeep
                )
                if (onExtract != null) {
                    BarAction(Icons.Default.Output, stringResource(R.string.doc_extract), onExtract, Modifier.weight(1f).testTag(ORGANIZER_ACTION_EXTRACT_TAG))
                }
                var moveMenu by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    BarAction(Icons.Default.SwapVert, stringResource(R.string.ux3_org_action_move), { moveMenu = true }, Modifier.testTag(ORGANIZER_ACTION_MOVE_TAG))
                    DropdownMenu(expanded = moveMenu, onDismissRequest = { moveMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tools_page_move_start)) },
                            onClick = { moveMenu = false; onMoveToStart() },
                            modifier = Modifier.testTag(ORGANIZER_MOVE_START_TAG)
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tools_page_move_end)) },
                            onClick = { moveMenu = false; onMoveToEnd() },
                            modifier = Modifier.testTag(ORGANIZER_MOVE_END_TAG)
                        )
                    }
                }
            }
        }
    }
}

internal const val ORGANIZER_ROTATE_LEFT_TAG = "organizer_rotate_selected_left"
internal const val ORGANIZER_ROTATE_RIGHT_TAG = "organizer_rotate_selected_right"

/** Rotate mode's bar while pages are selected: how many, Rotate selected left, Rotate selected right and Clear. */
@Composable
internal fun OrganizerRotateBar(
    pickedCount: Int,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().testTag(ORGANIZER_SELECTION_BAR_TAG)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.ux3_org_selected, pickedCount, pickedCount),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                )
                IconButton(onClick = onClear, modifier = Modifier.size(48.dp).testTag(ORGANIZER_CLEAR_SELECTION_TAG)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ux3_org_clear_selection))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                BarAction(Icons.AutoMirrored.Filled.RotateLeft, stringResource(R.string.prp_rotate_selected_left), onLeft, Modifier.weight(1f).testTag(ORGANIZER_ROTATE_LEFT_TAG), maxLines = 2)
                BarAction(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.prp_rotate_selected_right), onRight, Modifier.weight(1f).testTag(ORGANIZER_ROTATE_RIGHT_TAG), maxLines = 2)
            }
        }
    }
}

/** One action of the selection bar: an icon over a one-line label, at least 56 dp tall and as wide as its share of the bar. */
@Composable
private fun BarAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, destructive: Boolean = false, maxLines: Int = 1) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(
        modifier
            .fillMaxWidth()
            .requiredHeightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize)
        )
    }
}
