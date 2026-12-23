package com.example.scanpro.core.ui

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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FileNameText

internal const val FILE_SHEET_TAG = "file-actions-sheet"
internal const val FILE_SHEET_NAME_TAG = "file-actions-sheet-name"
internal const val FILE_SHEET_FACTS_TAG = "file-actions-sheet-facts"

/** Test tag of an action row in the sheet: [FILE_SHEET_TAG] plus "-" and its key (open, share, save, delete, ...). */
internal fun fileSheetRowTag(key: String) = "$FILE_SHEET_TAG-$key"

/** The size of the picture at the sheet's top; a caller decodes for this height. */
internal val FILE_SHEET_PICTURE_HEIGHT: Dp = 96.dp
private val FILE_SHEET_PICTURE_WIDTH: Dp = 72.dp

/**
 * The one menu of a file, whatever kind it is (a scan, a file made with tools, a phone file, a PDF opened from another
 * app): the file's picture, its whole name on up to two lines and a line of [facts], then the [rows] that kind of file
 * offers. The caller lists only what can really be done with the file.
 *
 * Every row is at least 56 dp tall and the sheet scrolls, so a large text size or a long language never pushes the last
 * row off the screen. Back closes the sheet in one step, also from full height. A row closes the sheet before its action
 * runs, so a message the action shows (Undo) is seen on the screen underneath.
 */
@Composable
internal fun FileActionsSheet(
    name: String,
    facts: String,
    onDismiss: () -> Unit,
    /** Draws the picture in the bounded slot it is given, and loads it off the main thread. */
    picture: @Composable (Modifier) -> Unit,
    /** True for a long list (a scan's): opens at half height first. The short ones open whole, so Delete is seen at once. */
    startsAtHalfHeight: Boolean = false,
    rows: @Composable FileSheetScope.() -> Unit
) {
    var unfolded by rememberSaveable { mutableStateOf(false) }
    AppBottomSheet(onDismissRequest = onDismiss, fullHeightOnly = !startsAtHalfHeight, closeOnBack = true, showWhole = unfolded) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp).testTag(FILE_SHEET_TAG)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                picture(Modifier.requiredSize(FILE_SHEET_PICTURE_WIDTH, FILE_SHEET_PICTURE_HEIGHT))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    FileNameText(
                        name,
                        modifier = Modifier.testTag(FILE_SHEET_NAME_TAG),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2
                    )
                    if (facts.isNotBlank()) Text(
                        facts,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        // Whole at 200 % text; only a folder name of absurd length ends in an ellipsis.
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp).testTag(FILE_SHEET_FACTS_TAG)
                    )
                }
            }
            FileSheetScope(onDismiss, unfolded) { unfolded = it }.rows()
        }
    }
}

/** The kinds of row a [FileActionsSheet] has. */
internal class FileSheetScope(
    private val dismiss: () -> Unit,
    private val unfolded: Boolean,
    private val onUnfold: (Boolean) -> Unit
) {
    /** One action: the sheet closes, then [onClick] runs. [destructive] draws it in the error colour. */
    @Composable
    fun Action(key: String, icon: ImageVector, label: String, destructive: Boolean = false, indent: Dp = 0.dp, onClick: () -> Unit) {
        SheetRow(key, icon, label, { dismiss(); onClick() }, tint = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified, indent = indent)
    }

    /** A heading over the rows after it. */
    @Composable
    fun Group(label: String) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp)
        )
    }

    /** The line that sets the last rows (Delete, Remove) apart. */
    @Composable
    fun Divider() = HorizontalDivider(Modifier.padding(vertical = 8.dp))

    /**
     * A row that opens and closes [content] under itself, in the sheet (Details, or the tools to use the file with); at
     * most one in a sheet. Opening it takes the sheet to full height and scrolls the first lines of [content] into view,
     * so a tap never seems to do nothing.
     */
    @Composable
    fun Fold(key: String, icon: ImageVector, label: String, content: @Composable () -> Unit) {
        SheetRow(
            key, icon, label, { onUnfold(!unfolded) },
            trailing = if (unfolded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            stateDescription = stringResource(if (unfolded) R.string.sheet_details_shown else R.string.sheet_details_hidden)
        )
        if (unfolded) {
            val requester = remember { BringIntoViewRequester() }
            val firstLines = with(LocalDensity.current) { 112.dp.toPx() }
            LaunchedEffect(Unit) {
                withFrameNanos {}
                requester.bringIntoView(Rect(0f, 0f, 1f, firstLines))
            }
            Column(Modifier.bringIntoViewRequester(requester)) { content() }
        }
    }
}

@Composable
private fun SheetRow(
    key: String, icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Color.Unspecified, indent: Dp = 0.dp,
    trailing: ImageVector? = null, stateDescription: String? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (stateDescription != null) Modifier.semantics { this.stateDescription = stateDescription } else Modifier)
            .padding(PaddingValues(start = 20.dp + indent, end = 20.dp, top = 8.dp, bottom = 8.dp))
            .testTag(fileSheetRowTag(key)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint)
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) Icon(trailing, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
