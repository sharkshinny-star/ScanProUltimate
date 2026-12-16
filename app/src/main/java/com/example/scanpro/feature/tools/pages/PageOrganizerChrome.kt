package com.example.scanpro.feature.tools.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.text.TextAutoSize

/** The organiser's title in [mode]: each tool opens under its tile's name (Delete pages, not Organise). */
internal fun organizerTitleRes(mode: String): Int = when (mode) {
    // The bar is narrow: a short title here, and "Select pages to extract" in the line under it.
    "extract" -> R.string.tools_organizer_extract_short_title
    "rotate" -> R.string.tools_organizer_rotate_title
    "delete" -> R.string.tools_card_delete_pages
    else -> R.string.tools_card_organize
}

/** Page tools that work on the whole PDF, offered from the organiser's menu: tool id to its name. */
internal val ORGANIZER_OTHER_TOOLS = listOf(
    "blank_pages" to R.string.tools_card_blank_pages,
    "crop_pdf" to R.string.tools_card_crop_pdf
)

/** Menu items that open Remove blank pages and Crop pages on the PDF in the organiser. */
@Composable
internal fun OrganizerOtherToolItems(onOpenTool: (tool: String) -> Unit) {
    ORGANIZER_OTHER_TOOLS.forEach { (tool, label) ->
        DropdownMenuItem(
            text = { Text(stringResource(label)) },
            leadingIcon = {
                Icon(if (tool == "crop_pdf") Icons.Default.Crop else Icons.Default.DeleteSweep, contentDescription = null)
            },
            onClick = { onOpenTool(tool) }
        )
    }
}

/**
 * The organiser's bar: close, the title on one line (it shrinks a little before it is cut short), Undo, the menu and
 * a compact Save button, so the actions leave the title room on a narrow phone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OrganizerTopBar(
    title: String,
    onClose: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    menuEnabled: Boolean,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    menu: @Composable ColumnScope.() -> Unit,
    saveLabel: String,
    saveEnabled: Boolean,
    onSave: () -> Unit
) {
    val titleStyle = MaterialTheme.typography.titleLarge.cappedFontScale()
    TopAppBar(
        windowInsets = WindowInsets(0, 0, 0, 0),
        title = {
            Text(
                title,
                maxLines = 1,
                softWrap = false,
                // The same title type as the other screens' bars (Recycle bin, Unsaved scans), grown to 130 % at most
                // (design review 2026-12-16: it was titleMedium, a size smaller).
                style = titleStyle,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = titleStyle.fontSize),
                modifier = Modifier.semantics { heading() }
            )
        },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_close))
            }
        },
        actions = {
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
            }
            Box {
                IconButton(onClick = { onMenuOpenChange(true) }, enabled = menuEnabled) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }, content = menu)
            }
            Button(
                onClick = onSave,
                enabled = saveEnabled,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.heightIn(min = 36.dp).padding(start = 2.dp, end = 10.dp)
            ) {
                Text(saveLabel, maxLines = 1)
            }
        }
    )
}

