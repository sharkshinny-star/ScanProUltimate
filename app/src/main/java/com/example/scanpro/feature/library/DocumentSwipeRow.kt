package com.example.scanpro.feature.library

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.example.scanpro.R
import com.example.scanpro.core.ui.SwipeActionsRow
import com.example.scanpro.core.ui.SwipeRowAction
import com.example.scanpro.data.DocumentSummary

internal const val SWIPE_SHARE_TAG = "doc-swipe-share"
internal const val SWIPE_MOVE_TAG = "doc-swipe-move"
internal const val SWIPE_DELETE_TAG = "doc-swipe-delete"

/**
 * A document's list row with its swipes (Files in list layout and the scans found by Search; grid tiles keep
 * press-and-hold): left moves it to the recycle bin through the same call as the sheet's "Move to recycle bin" (so the
 * message with Undo and the locked-folder rules are the same, and nothing is ever deleted for good), right uncovers
 * Share and Move. Off while selecting ([menu] null) or renaming. TalkBack gets the three as custom actions on the row.
 */
@Composable
internal fun SwipeableDocumentListCard(
    document: DocumentSummary,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionOrder: Int = 0,
    menu: DocumentCardMenu? = null,
    reserveMenuSpace: Boolean = false,
    renaming: Boolean = false,
    onRenameDone: (String?) -> Unit = {}
) {
    val share = stringResource(R.string.common_share)
    val move = stringResource(R.string.lib_move)
    val delete = stringResource(R.string.common_delete)
    // TalkBack hears where the document goes: "Move to recycle bin", not a bare "Delete".
    val toBin = stringResource(R.string.doc_move_to_recycle_bin)
    SwipeActionsRow(
        enabled = menu != null && !renaming,
        startActions = listOf(
            SwipeRowAction(share, Icons.Default.Share, SWIPE_SHARE_TAG) { menu?.onShare?.invoke() },
            SwipeRowAction(move, Icons.Default.Folder, SWIPE_MOVE_TAG) { menu?.onMoveToFolder?.invoke() }
        ),
        endAction = SwipeRowAction(delete, Icons.Default.Delete, SWIPE_DELETE_TAG) { menu?.onMoveToRecycleBin?.invoke() },
        modifier = modifier
    ) {
        DocumentListCard(
            document = document, selected = selected, onClick = onClick, onLongClick = onLongClick, selectionOrder = selectionOrder,
            menu = menu, reserveMenuSpace = reserveMenuSpace, renaming = renaming, onRenameDone = onRenameDone,
            customActions = if (menu == null || renaming) emptyList() else listOf(
                CustomAccessibilityAction(toBin) { menu.onMoveToRecycleBin(); true },
                CustomAccessibilityAction(share) { menu.onShare(); true },
                CustomAccessibilityAction(move) { menu.onMoveToFolder(); true }
            )
        )
    }
}

internal const val FILES_SWIPE_HINT_TAG = "files-swipe-hint"
internal const val FILES_SWIPE_HINT_DISMISS_TAG = "files-swipe-hint-dismiss"

/** The once-ever line above the Files list: "Swipe a file left to delete, right to share or move", with "Got it". */
@Composable
internal fun SwipeHint(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    com.example.scanpro.core.designsystem.HintTimeout(onDismiss)
    // At a large text size the button goes under the words, which then have the whole width.
    val stacked = LocalDensity.current.fontScale >= 1.5f
    val words: @Composable (Modifier) -> Unit = { m ->
        Text(stringResource(R.string.lib_swipe_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = m)
    }
    val gotIt: @Composable (Modifier) -> Unit = { m ->
        TextButton(
            onClick = onDismiss, modifier = m.heightIn(min = 48.dp).testTag(FILES_SWIPE_HINT_DISMISS_TAG),
            // The card's own on-colour: the accent is as low as 1.9:1 on this tint in some themes (F805).
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
        ) { Text(stringResource(R.string.hint_got_it)) }
    }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.tertiaryContainer, modifier = modifier.fillMaxWidth().testTag(FILES_SWIPE_HINT_TAG)) {
        if (stacked) {
            Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
                words(Modifier.padding(end = 12.dp))
                gotIt(Modifier.align(Alignment.End))
            }
        } else {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                words(Modifier.weight(1f).padding(vertical = 8.dp))
                gotIt(Modifier)
            }
        }
    }
}
