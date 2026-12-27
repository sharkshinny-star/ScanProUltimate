package com.example.scanpro.feature.tools.pages

import com.example.scanpro.core.designsystem.barTonalElevation
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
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
import androidx.compose.runtime.remember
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.text.TextAutoSize
import com.example.scanpro.core.designsystem.MainButton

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

/** The bar's fixed parts beside the title, as Material's TopAppBar lays them out. */
private val ORGANIZER_BAR_NAV = 52.dp // 4 dp edge + the 48 dp close button
private val ORGANIZER_BAR_ICONS = 96.dp // Undo and the menu
private val ORGANIZER_SAVE_PADDING = 28.dp // 14 dp each side of the Save label
private val ORGANIZER_SAVE_MIN = 58.dp // Material's smallest button
private val ORGANIZER_SAVE_MARGINS = 16.dp // 2 dp before Save, 10 dp after, 4 dp bar edge
private val ORGANIZER_TITLE_MARGINS = 10.dp // 4 dp each side of the title, and 2 dp to spare

/** How much smaller the title may get to stay in the bar, beside the back button. */
internal const val ORGANIZER_TITLE_SMALLEST = 0.8f

/**
 * Whether the organiser's title goes on a line of its own under the bar: when, even at [ORGANIZER_TITLE_SMALLEST] of its
 * size, it does not fit between the close button and Undo, the menu and Save. It used to move at the full size already,
 * which on a 360 dp phone took "Organise pages" out of the bar for a few dp and left a gap beside the arrow (the owner's
 * report); a title far too long (Tamil, Malayalam) still gets its own line rather than tiny letters.
 */
internal fun organizerTitleNeedsOwnLine(barWidth: Dp, titleWidth: Dp, saveLabelWidth: Dp, showSave: Boolean = true, showRedo: Boolean = false): Boolean {
    val save = if (!showSave) 0.dp else maxOf(ORGANIZER_SAVE_MIN, saveLabelWidth + ORGANIZER_SAVE_PADDING) + ORGANIZER_SAVE_MARGINS
    return titleWidth * ORGANIZER_TITLE_SMALLEST > barWidth - ORGANIZER_BAR_NAV - ORGANIZER_BAR_ICONS - (if (showRedo) 48.dp else 0.dp) - save - ORGANIZER_TITLE_MARGINS
}

/**
 * The organiser's bar: close, the title, Undo, the menu and a compact Save button. The title is on one line at the
 * size of the other screens' titles, or up to a fifth smaller to stay beside the back button; where the actions leave it
 * too little room even so (a long translation, large text) it moves to a line of its own under them, at full size.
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
    onSave: () -> Unit,
    /** False where the screen has its Save in a bottom bar ([OrganizerSaveBar]): the bar then keeps only Undo and the menu. */
    showSave: Boolean = true,
    canRedo: Boolean = false,
    /** Null leaves Redo out. */
    onRedo: (() -> Unit)? = null
) {
    // The same title type as the other screens' bars (Recycle bin, Unsaved scans), grown to 130 % at most
    // (design review 2026-12-16: it was titleMedium, a size smaller).
    val titleStyle = MaterialTheme.typography.titleLarge.cappedFontScale()
    val saveStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val colours = TopAppBarDefaults.topAppBarColors()
    val titleText: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            title,
            maxLines = 1,
            softWrap = false,
            style = titleStyle,
            // Only a last resort now (a title wider than the whole screen): it steps down before it is cut short.
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = titleStyle.fontSize),
            modifier = modifier.semantics { heading() }
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val barWidth = maxWidth
        val ownLine = remember(title, saveLabel, titleStyle, saveStyle, barWidth, density, showSave, onRedo != null) {
            with(density) {
                organizerTitleNeedsOwnLine(
                    barWidth = barWidth,
                    titleWidth = measurer.measure(title, titleStyle, maxLines = 1, softWrap = false).size.width.toDp(),
                    saveLabelWidth = measurer.measure(saveLabel, saveStyle, maxLines = 1, softWrap = false).size.width.toDp(),
                    showSave = showSave,
                    showRedo = onRedo != null
                )
            }
        }
        Column(Modifier.fillMaxWidth().background(colours.containerColor)) {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = colours,
                // With the title under it the bar is only a row of buttons: 56 dp, so the two lines stay compact.
                expandedHeight = if (ownLine) 56.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                title = { if (!ownLine) titleText(Modifier) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_close))
                    }
                },
                actions = {
                    IconButton(onClick = onUndo, enabled = canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
                    }
                    if (onRedo != null) IconButton(onClick = onRedo, enabled = canRedo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo))
                    }
                    Box {
                        IconButton(onClick = { onMenuOpenChange(true) }, enabled = menuEnabled) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }, content = menu)
                    }
                    if (showSave) Button(
                        onClick = onSave,
                        enabled = saveEnabled,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier.heightIn(min = 36.dp).padding(start = 2.dp, end = 10.dp)
                    ) {
                        Text(saveLabel, maxLines = 1)
                    }
                }
            )
            // Its own line, level with the close arrow: one line of title type and never taller than 48 dp.
            if (ownLine) {
                Box(
                    Modifier.fillMaxWidth().requiredHeightIn(max = 48.dp).padding(start = 16.dp, end = 16.dp, bottom = 6.dp).testTag(ORGANIZER_TITLE_LINE_TAG),
                    contentAlignment = Alignment.CenterStart
                ) { titleText(Modifier) }
            }
        }
    }
}

/** The line under the organiser's bar that carries the title when it does not fit beside the actions. */
internal const val ORGANIZER_TITLE_LINE_TAG = "organizer_title_line"

internal const val ORGANIZER_SAVE_BAR_TAG = "organizer_save_bar"
internal const val ORGANIZER_SAVE_BUTTON_TAG = "organizer_save_button"
internal const val ORGANIZER_RESTORE_TAG = "organizer_restore_removed"

/**
 * The organiser's bottom bar, as on the other tool pages: one full-width button that says what it does and to how many
 * pages ("Save 6 pages"), and over it, when pages are marked removed, how many and a way to bring them back. As tall
 * as its content and no taller: one line of note (two at most) and the button.
 */
@Composable
internal fun OrganizerSaveBar(
    label: String,
    enabled: Boolean,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    /** Pages marked removed (Organise); 0 hides the line. */
    removedCount: Int = 0,
    onRestoreRemoved: () -> Unit = {}
) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation(), modifier = modifier.fillMaxWidth().testTag(ORGANIZER_SAVE_BAR_TAG)) {
        // No navigation-bar padding: the Tools tab, which this is drawn in, already keeps clear of the bar.
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).centredWidth()) {
            if (removedCount > 0) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        pluralStringResource(R.plurals.orgx_pages_removed, removedCount, removedCount),
                        style = MaterialTheme.typography.bodyMedium.cappedFontScale(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    TextButton(onClick = onRestoreRemoved, modifier = Modifier.heightIn(min = 48.dp).testTag(ORGANIZER_RESTORE_TAG)) {
                        Text(stringResource(R.string.orgp_restore_short), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1)
                    }
                }
            }
            MainButton(
                onClick = onSave,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().testTag(ORGANIZER_SAVE_BUTTON_TAG)
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge.cappedFontScale(), textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

/**
 * The bottom button of the pages and of the review alike: the verb, the object and the real count ("Save 6 pages",
 * "Extract 2 pages", "Delete 2 pages"), or, with nothing chosen yet, what to do first ("Choose pages to delete").
 */
@Composable
internal fun organizerActionLabel(mode: String, keptCount: Int, total: Int): String = when (mode) {
    "extract" -> if (keptCount == 0) stringResource(R.string.orgx_choose_to_extract) else pluralStringResource(R.plurals.orgx_extract_pages, keptCount, keptCount)
    "delete" -> (total - keptCount).let { if (it == 0) stringResource(R.string.orgx_choose_to_delete) else pluralStringResource(R.plurals.tools_delete_pages_action, it, it) }
    "rotate" -> pluralStringResource(R.plurals.orgx_save_pages, total, total)
    else -> pluralStringResource(R.plurals.orgx_save_pages, keptCount, keptCount)
}
