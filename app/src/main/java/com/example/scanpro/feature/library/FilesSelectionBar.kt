package com.example.scanpro.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.SelectionActionBar
import com.example.scanpro.core.ui.SelectionBarAction

internal const val SELECT_ALL_TAG = "files_select_all"
internal const val SELECTION_SHARE_TAG = "files_selection_share"
internal const val SELECTION_MOVE_TAG = "files_selection_move"
internal const val SELECTION_DELETE_TAG = "files_selection_delete"
internal const val SELECTION_MORE_TAG = "files_selection_more"

/**
 * What can be done with the selected documents, in place of the tabs at the bottom of Files, Home and Search: Share,
 * Move, Delete and More, each with its word under it. Delete moves to the recycle bin and the message offers Undo;
 * nothing here deletes for good.
 */
@Composable
internal fun FilesSelectionBar(
    count: Int,
    busy: Boolean,
    anyUnstarred: Boolean,
    onShareSeparate: () -> Unit,
    onShareCombined: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onSetFavorite: (Boolean) -> Unit,
    exportMenuItem: @Composable (close: () -> Unit) -> Unit
) {
    var shareChoice by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    Box {
        SelectionActionBar(
            listOf(
                SelectionBarAction(
                    Icons.Rounded.Share, stringResource(R.string.common_share),
                    // Several documents: separate PDFs, or one combined PDF in the order they were picked.
                    onClick = { if (count > 1) shareChoice = true else onShareSeparate() },
                    description = stringResource(R.string.lib_cd_share_selected), tag = SELECTION_SHARE_TAG
                ),
                SelectionBarAction(
                    Icons.AutoMirrored.Rounded.DriveFileMove, stringResource(R.string.sel_bar_move), onClick = onMove,
                    description = stringResource(R.string.lib_menu_move_to_folder), enabled = !busy, tag = SELECTION_MOVE_TAG
                ),
                SelectionBarAction(
                    Icons.Rounded.Delete, stringResource(R.string.common_delete), onClick = onDelete,
                    description = stringResource(R.string.lib_cd_move_selected_to_trash), destructive = true, tag = SELECTION_DELETE_TAG
                ),
                SelectionBarAction(
                    Icons.Rounded.MoreHoriz, stringResource(R.string.common_more), onClick = { moreOpen = true },
                    description = stringResource(R.string.lib_cd_more_selection_actions), tag = SELECTION_MORE_TAG
                )
            )
        )
        // The menus open upwards from their own end of the bar.
        Box(Modifier.align(Alignment.TopStart).padding(start = 8.dp)) {
            DropdownMenu(expanded = shareChoice, onDismissRequest = { shareChoice = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.lib_share_separate, count)) }, onClick = { shareChoice = false; onShareSeparate() })
                DropdownMenuItem(text = { Text(stringResource(R.string.lib_share_one_pdf)) }, onClick = { shareChoice = false; onShareCombined() })
            }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 8.dp)) {
            DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (anyUnstarred) R.string.lib_menu_add_to_favorites else R.string.lib_menu_remove_from_favorites)) },
                    leadingIcon = { Icon(Icons.Rounded.Star, contentDescription = null) },
                    enabled = !busy,
                    onClick = { moreOpen = false; onSetFavorite(anyUnstarred) }
                )
                exportMenuItem { moreOpen = false }
            }
        }
    }
}
