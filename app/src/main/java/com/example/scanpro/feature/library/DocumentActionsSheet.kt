package com.example.scanpro.feature.library

import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.core.ui.pagesLabel
import com.example.scanpro.core.designsystem.THUMBNAIL_MEDIUM
import com.example.scanpro.data.DocumentSummary

internal const val DOC_SHEET_TAG = "doc-actions-sheet"
internal const val DOC_SHEET_NAME_TAG = "doc-actions-sheet-name"

/** Test tag of an action row in the sheet: [DOC_SHEET_TAG] plus "-" and its key (open, rename, move, favourite, ...). */
internal fun docSheetRowTag(key: String) = "$DOC_SHEET_TAG-$key"

/**
 * H9: a card's ⋮ (and a long-press on the card) opens this sheet: a thumbnail and the full name, then grouped actions
 * (Open; Organise; Export; Details; Delete). Every row is at least 56 dp tall and the sheet scrolls, so a large text
 * size or a long name never pushes Delete off the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocumentActionsSheet(document: DocumentSummary, menu: DocumentCardMenu, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).testTag(DOC_SHEET_TAG)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperThumbnail(document, Modifier.requiredSize(width = 72.dp, height = 96.dp), THUMBNAIL_MEDIUM)
                Spacer(Modifier.width(16.dp))
                FileNameText(
                    document.title,
                    modifier = Modifier.weight(1f).testTag(DOC_SHEET_NAME_TAG),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
            }
            fun act(action: () -> Unit): () -> Unit = { onDismiss(); action() }
            SheetRow(Icons.Default.Description, stringResource(R.string.lib_card_open), "open", act(menu.onOpen))
            menu.onSelect?.let { SheetRow(Icons.Default.SelectAll, stringResource(R.string.lib_sheet_select), "select", act(it)) }

            SheetGroup(stringResource(R.string.lib_sheet_group_organise))
            SheetRow(Icons.Default.Edit, stringResource(R.string.common_rename), "rename", act(menu.onRename))
            SheetRow(Icons.Default.Folder, stringResource(R.string.lib_menu_move_to_folder), "move", act(menu.onMoveToFolder))
            SheetRow(
                if (document.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                stringResource(if (document.isFavorite) R.string.lib_menu_remove_from_favorites else R.string.lib_menu_add_to_favorites),
                "favourite", act(menu.onToggleFavourite)
            )
            menu.onDuplicate?.let { SheetRow(Icons.Default.ContentCopy, stringResource(R.string.lib_sheet_duplicate), "duplicate", act(it)) }

            SheetGroup(stringResource(R.string.lib_sheet_group_export))
            SheetRow(Icons.Default.Share, stringResource(R.string.doc_share_pdf), "share", act(menu.onShare))
            menu.onSaveToDevice?.let { SheetRow(Icons.Default.Download, stringResource(R.string.doc_save_to_device), "save", act(it)) }

            // Details fold behind one row (UX audit 2026-12-19, item 17): the four lines used to stand between Export and
            // Delete on every open, and the sheet needed a scroll at a large text size.
            var detailsOpen by rememberSaveable { mutableStateOf(false) }
            SheetRow(
                Icons.Default.Info, stringResource(R.string.lib_sheet_group_details), "details", { detailsOpen = !detailsOpen },
                trailing = if (detailsOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                stateDescription = stringResource(if (detailsOpen) R.string.sheet_details_shown else R.string.sheet_details_hidden)
            )
            if (detailsOpen) {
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

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SheetRow(Icons.Default.Delete, stringResource(R.string.doc_move_to_recycle_bin), "trash", act(menu.onMoveToRecycleBin), tint = MaterialTheme.colorScheme.error)
            Text(
                pluralStringResource(R.plurals.lib_sheet_delete_note, menu.retentionDays, menu.retentionDays),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 56.dp, end = 20.dp, bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun SheetGroup(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp)
    )
}

@Composable
private fun SheetRow(
    icon: ImageVector, label: String, key: String, onClick: () -> Unit, tint: Color = Color.Unspecified,
    trailing: ImageVector? = null, stateDescription: String? = null
) {
    val colour = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (stateDescription != null) Modifier.semantics { this.stateDescription = stateDescription } else Modifier)
            .padding(PaddingValues(horizontal = 20.dp, vertical = 8.dp))
            .testTag(docSheetRowTag(key)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colour, modifier = Modifier.weight(1f))
        if (trailing != null) Icon(trailing, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
    }
}
