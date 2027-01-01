package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.imaging.doc.NewGrid
import com.example.scanpro.imaging.doc.TableOp

internal const val DOC_INSERT_SHEET_TAG = "doc_insert_sheet"
internal const val DOC_INSERT_TAG = "doc_insert_"
internal const val DOC_INSERT_ADD_TABLE_TAG = "doc_insert_add_table"
internal const val DOC_TABLE_OP_TAG = "doc_table_op_"

/** What the Insert sheet offers. */
internal enum class InsertKind(val title: Int, val icon: ImageVector) {
    PICTURE(R.string.doc_insert_picture, Icons.Default.Image),
    TABLE(R.string.doc_insert_table, Icons.Default.TableChart),
    DATE(R.string.doc_insert_date, Icons.Default.Today),
    SIGNATURE(R.string.doc_insert_signature, Icons.Default.Draw),
    PAGE(R.string.doc_insert_page, Icons.AutoMirrored.Filled.NoteAdd)
}

private val TABLE_OPS = listOf(
    Triple(TableOp.ADD_ROW, R.string.doc_table_add_row, Icons.Default.Add), Triple(TableOp.ADD_COLUMN, R.string.doc_table_add_column, Icons.Default.Add),
    Triple(TableOp.DELETE_ROW, R.string.doc_table_delete_row, Icons.Default.Delete), Triple(TableOp.DELETE_COLUMN, R.string.doc_table_delete_column, Icons.Default.Delete),
    Triple(TableOp.DELETE_TABLE, R.string.doc_table_delete, Icons.Default.Delete)
)

/**
 * Insert (F1036): a sheet from the bottom with what can be put in the page, each a full-width row in words. With the cursor in a
 * table's cell it starts with what can be done to that table (F1037): only the choices in [tableOps] are shown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocInsertSheet(tableOps: List<TableOp>, onTableOp: (TableOp) -> Unit, onPick: (InsertKind) -> Unit, onTable: (NewGrid) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.testTag(DOC_INSERT_SHEET_TAG)) {
        DocInsertChoices(tableOps, onTableOp, onPick, onTable)
    }
}

/** What [DocInsertSheet] holds; scrolls where the screen is too low for all of it. */
@Composable
internal fun DocInsertChoices(tableOps: List<TableOp>, onTableOp: (TableOp) -> Unit, onPick: (InsertKind) -> Unit, onTable: (NewGrid) -> Unit) {
    var sizing by rememberSaveable { mutableStateOf(false) }
    var rows by rememberSaveable { mutableIntStateOf(3) }
    var cols by rememberSaveable { mutableIntStateOf(3) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        if (tableOps.isNotEmpty()) {
            Heading(R.string.doc_table_this)
            for ((op, text, icon) in TABLE_OPS) if (op in tableOps) Choice(icon, stringResource(text), null, DOC_TABLE_OP_TAG + op.name, warn = op == TableOp.DELETE_TABLE) { onTableOp(op) }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        Heading(R.string.doc_insert)
        for (kind in InsertKind.entries) {
            Choice(
                kind.icon, stringResource(kind.title), if (kind == InsertKind.PAGE) stringResource(R.string.doc_insert_page_hint) else null, DOC_INSERT_TAG + kind.name
            ) { if (kind == InsertKind.TABLE) sizing = !sizing else onPick(kind) }
            if (kind == InsertKind.TABLE && sizing) Column(Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Steps(R.string.doc_insert_rows, rows, 2..20) { rows = it }
                Steps(R.string.doc_insert_columns, cols, 2..8) { cols = it }
                Button({ onTable(NewGrid(rows, cols)) }, Modifier.heightIn(min = 48.dp).testTag(DOC_INSERT_ADD_TABLE_TAG)) { Text(stringResource(R.string.doc_insert_add_table)) }
            }
        }
    }
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
)

@Composable
private fun Choice(icon: ImageVector, text: String, hint: String?, tag: String, warn: Boolean = false, onClick: () -> Unit) {
    val colour = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).testTag(tag).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = if (warn) colour else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = colour)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Steps(name: Int, value: Int, range: IntRange, onValue: (Int) -> Unit) {
    val word = stringResource(name)
    val less = stringResource(R.string.doc_insert_less, word)
    val more = stringResource(R.string.doc_insert_more, word)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(word, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.cappedFontScale())
        IconButton({ onValue(value - 1) }, Modifier.size(48.dp).semantics { contentDescription = less }, enabled = value > range.first) { Icon(Icons.Default.Remove, contentDescription = null) }
        Text("$value", Modifier.widthIn(min = 32.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 1)
        IconButton({ onValue(value + 1) }, Modifier.size(48.dp).semantics { contentDescription = more }, enabled = value < range.last) { Icon(Icons.Default.Add, contentDescription = null) }
    }
}
