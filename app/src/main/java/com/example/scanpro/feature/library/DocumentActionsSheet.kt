package com.example.scanpro.feature.library

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.THUMBNAIL_MEDIUM
import com.example.scanpro.core.ui.FileActionsSheet
import com.example.scanpro.core.ui.pagesLabel
import com.example.scanpro.core.ui.rememberFileMeta
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.data.DocumentSummary

/**
 * H9: a scan's ⋮ (and More on its press-and-hold card) opens this, the shared [FileActionsSheet] with what can be done
 * with a scan: Open; Organise; Export; Details; Move to Recycle bin, with the days the bin keeps it.
 */
@Composable
internal fun DocumentActionsSheet(document: DocumentSummary, menu: DocumentCardMenu, onDismiss: () -> Unit) {
    val context = LocalContext.current
    FileActionsSheet(
        name = document.title,
        facts = rememberFileMeta(pagesLabel(context, document.pageCount), document.sizeBytes, document.updatedAt),
        onDismiss = onDismiss,
        picture = { PaperThumbnail(document, it, THUMBNAIL_MEDIUM) },
        startsAtHalfHeight = true
    ) {
        // First: a tap on the card opens it already (F1029).
        menu.onSelect?.let { Action("select", Icons.Default.SelectAll, stringResource(R.string.lib_sheet_select), onClick = it) }
        Action("open", Icons.Default.Description, stringResource(R.string.lib_card_open), onClick = menu.onOpen)

        Group(stringResource(R.string.lib_sheet_group_organise))
        Action("rename", Icons.Default.Edit, stringResource(R.string.common_rename), onClick = menu.onRename)
        Action("move", Icons.Default.Folder, stringResource(R.string.lib_menu_move_to_folder), onClick = menu.onMoveToFolder)
        Action(
            "favourite",
            if (document.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
            stringResource(if (document.isFavorite) R.string.lib_menu_remove_from_favorites else R.string.lib_menu_add_to_favorites),
            onClick = menu.onToggleFavourite
        )
        menu.onDuplicate?.let { Action("duplicate", Icons.Default.ContentCopy, stringResource(R.string.lib_sheet_duplicate), onClick = it) }

        Group(stringResource(R.string.lib_sheet_group_export))
        Action("share", Icons.Default.Share, stringResource(R.string.doc_share_pdf), onClick = menu.onShare)
        menu.onSaveToDevice?.let { Action("save", Icons.Default.Download, stringResource(R.string.doc_save_to_device), onClick = it) }

        // Details fold behind one row (UX audit 2026-12-19, item 17): the four lines used to stand between Export and
        // Delete on every open, and the sheet needed a scroll at a large text size.
        Fold("details", Icons.Default.Info, stringResource(R.string.lib_sheet_group_details)) {
            // Short dates in the phone's own order ("19 Dec 2026, 19:38").
            val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
            val created = DateUtils.formatDateTime(context, document.createdAt, flags)
            val modified = DateUtils.formatDateTime(context, document.updatedAt, flags)
            DetailLine(stringResource(R.string.lib_sheet_detail_pages_size), stringResource(R.string.lib_card_meta_two, pagesLabel(context, document.pageCount), formatBytes(context, document.sizeBytes)))
            DetailLine(stringResource(R.string.lib_sheet_detail_created), created)
            // Modified only when it says something Created does not.
            if (modified != created) DetailLine(stringResource(R.string.lib_sheet_detail_modified), modified)
            DetailLine(stringResource(R.string.lib_sheet_detail_folder), document.folderName.ifBlank { stringResource(R.string.lib_sheet_no_folder) })
        }

        Divider()
        Action("trash", Icons.Default.Delete, stringResource(R.string.doc_move_to_recycle_bin), destructive = true, onClick = menu.onMoveToRecycleBin)
        Text(
            pluralStringResource(R.plurals.lib_sheet_delete_note, menu.retentionDays, menu.retentionDays),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 60.dp, end = 20.dp, bottom = 8.dp)
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
    }
}
