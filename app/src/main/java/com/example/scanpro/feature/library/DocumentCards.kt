package com.example.scanpro.feature.library

import com.example.scanpro.core.designsystem.pressSink
import com.example.scanpro.core.designsystem.paperTint
import com.example.scanpro.core.designsystem.softLift
import com.example.scanpro.core.designsystem.FileNameText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import com.example.scanpro.data.SNIPPET_MATCH_START
import com.example.scanpro.data.SNIPPET_MATCH_END
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import com.example.scanpro.core.designsystem.favouriteStarColour
import com.example.scanpro.core.designsystem.pressTilt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.scanpro.core.designsystem.sharedDocumentTitle
import com.example.scanpro.core.designsystem.sharedDocumentThumbnail
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import com.example.scanpro.core.ui.InlineRenameField
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.THUMBNAIL_GRID
import com.example.scanpro.core.designsystem.THUMBNAIL_SMALL
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.core.ui.pagesLabel
import com.example.scanpro.core.ui.SelectionMark
import com.example.scanpro.data.DocumentSummary
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.ui.semantics.Role
import com.example.scanpro.core.ui.cardTitleLines
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag

/*
 * Document cards for the library. Three shapes share one look: a paper-like thumbnail with a soft shadow on
 * a tonal surface, a bold title, quiet metadata, a star for favourites and an animated check for selection.
 */

@Composable
private fun rememberUpdatedText(updatedAt: Long): String =
    // Formatting a date allocates a formatter; do it once per value rather than on every recomposition.
    remember(updatedAt) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(updatedAt)) }

/** The first page as a sheet of paper: white card, hairline, soft shadow, on a tonal backdrop. */
@Composable
internal fun PaperThumbnail(document: DocumentSummary, modifier: Modifier = Modifier, maxDimension: Int, corner: Dp = 8.dp) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
            .clip(shape)
            // Paper white in the light theme. In the dark theme the lowest surface is near black, and a page that does
            // not fill the frame (a landscape photo, a receipt) sat in a black slab; a raised grey reads as a sheet.
            .background(
                if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) MaterialTheme.colorScheme.surfaceContainerHighest
                else MaterialTheme.colorScheme.surfaceContainerLowest
            )
            .border(BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)), shape)
    ) {
        PageThumbnail(
            path = document.coverPath,
            version = document.updatedAt,
            modifier = Modifier.fillMaxSize(),
            maxDimension = maxDimension,
            shape = shape,
            background = Color.Transparent
        )
    }
}

@Composable
private fun SelectionBadge(selected: Boolean, order: Int, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = selected,
        modifier = modifier,
        enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 900f)) + fadeIn(),
        exit = scaleOut() + fadeOut()
    ) {
        // The pick order, not a tick (owner's principle: clear selection, no ticks). The last order is kept while the pill
        // animates out, so it does not flash an empty pill.
        val last = remember { IntArray(1) }
        if (order > 0) last[0] = order
        SelectionMark(last[0])
    }
}

@Composable
private fun FavoriteBadge(modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f), shadowElevation = 1.dp, modifier = modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Star, contentDescription = stringResource(R.string.lib_cd_favorite), tint = favouriteStarColour(), modifier = Modifier.size(size * 0.62f))
        }
    }
}

/** How far a selected card settles in (a visual scale only: the card keeps its layout size). */
internal const val SELECTED_CARD_SCALE = 0.985f

/** The scale a card aims for: settled in while selected, unchanged when selection is off or animations are turned off. */
internal fun selectedCardScaleTarget(selected: Boolean, motionEnabled: Boolean): Float =
    if (selected && motionEnabled) SELECTED_CARD_SCALE else 1f

@Composable
private fun selectedCardScale(selected: Boolean): Float {
    val motionEnabled = rememberMotionEnabled()
    val scale by animateFloatAsState(
        targetValue = selectedCardScaleTarget(selected, motionEnabled),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "documentCardScale"
    )
    return scale
}

@Composable
private fun cardColors(selected: Boolean): Pair<Color, Color> {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "container"
    )
    // A card is told from the page by its fill, and in light by its soft shadow as well; only a selected one has an edge.
    val border by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, label = "border")
    return container to border
}

/** The page preview of a grid card (layout tests measure it). */
internal const val DOCUMENT_GRID_PREVIEW_TAG = "document_grid_preview"

/** The narrowest grid card at the normal text size: two columns on a 360 dp phone. */
private val GRID_CELL_MIN = 156.dp

/** A page preview in a one-column grid is no taller than this (the card is as wide as the screen there). */
private val GRID_SINGLE_COLUMN_THUMBNAIL_MAX = 200.dp

/**
 * The narrowest a grid card may be at [fontScale]: wide enough for about eleven bold characters of a name on a line.
 * Up to 150 % text that is the usual 156 dp; above it the card must be wider, so a phone's grid drops to one column
 * (at 200 % two columns fitted eight characters and broke "agreement," in the middle: "agreemen / t, flat 3B").
 */
internal fun documentGridMinCell(fontScale: Float): Dp = maxOf(GRID_CELL_MIN, (20f + 90f * fontScale).dp)

/** Columns of the Files grid in [available] width (the grid's own, without its 16 dp sides), 12 dp apart. */
internal fun documentGridColumns(available: Dp, fontScale: Float): Int =
    ((available + 12.dp) / (documentGridMinCell(fontScale) + 12.dp)).toInt().coerceAtLeast(1)

/**
 * Lines a name may take in a list row: as on a grid card, and one more from 175 % text, where the row fits about ten
 * characters a line beside the thumbnail, the star and ⋮ (two lines ended at "Acme Supplies in…").
 */
@Composable
@ReadOnlyComposable
private fun listTitleLines(): Int = cardTitleLines() + if (LocalDensity.current.fontScale >= 1.75f) 1 else 0

/**
 * A search snippet cut to begin at most [maxLead] characters before its first matched word, on a word, with "…"
 * where it was cut. FTS puts up to a dozen words before the match; at a large text size the two lines of the card
 * ended before the matched word, so the card did not show why the document was found.
 */
internal fun snippetFromMatch(snippet: String, maxLead: Int = 14): String {
    val match = snippet.indexOf(SNIPPET_MATCH_START)
    if (match <= maxLead) return snippet
    val space = snippet.indexOf(' ', match - maxLead)
    val start = if (space < 0 || space >= match) match else space + 1
    return "…" + snippet.substring(start)
}

/** Test tag of a document's list row (the whole card: what a swipe, a tap and TalkBack's actions act on). */
internal fun documentListCardTag(id: String) = "document-list-card-$id"
internal fun documentGridCardTag(id: String) = "document-grid-card-$id"

/** Full-width row: thumbnail, title and metadata. Used by Files in list mode and by the Home recents. */
@Composable
internal fun DocumentListCard(
    document: DocumentSummary,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** The document's place in the pick order while [selected] (1, 2, 3); 0 when the caller keeps no order. */
    selectionOrder: Int = 0,
    /** The card's ⋮ quick menu; null hides it (while selecting). */
    menu: DocumentCardMenu? = null,
    /**
     * Keeps the ⋮ button's 48 dp free while [menu] is null. Files passes it while selecting: without it the name
     * gained that width, a two-line name became one line and the list moved under the finger that had just
     * long-pressed (seen in the 2026-12-16 review renders).
     */
    reserveMenuSpace: Boolean = false,
    /** The name is being edited in place ([InlineRenameField]); [onRenameDone] gets the new name, or null when cancelled. */
    renaming: Boolean = false,
    onRenameDone: (String?) -> Unit = {},
    /** The row's swipe actions, offered to TalkBack as custom actions (a swipe cannot be made with it on). */
    customActions: List<CustomAccessibilityAction> = emptyList()
) {
    val updatedText = rememberUpdatedText(document.updatedAt)
    var sheetOpen by remember { mutableStateOf(false) }
    var previewOpen by remember { mutableStateOf(false) }
    if (sheetOpen && menu != null) DocumentActionsSheet(document, menu, onDismiss = { sheetOpen = false })
    if (previewOpen && menu != null) DocumentPreviewCard(document, menu, onDismiss = { previewOpen = false }, onMore = { previewOpen = false; sheetOpen = true })
    val (fill, border) = cardColors(selected)
    // Each paper's card has a little colour of its own (F1062); a selected card keeps the selection colour.
    val container = if (selected) fill else paperTint(fill, document.id)
    val cardScale = selectedCardScale(selected)
    val shape = MaterialTheme.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .pressSink(interaction)
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
            // (Before the size animation, which cuts off what is outside the card.)
            .then(if (selected) Modifier else Modifier.softLift(shape))
            .animateContentSize(animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f))
            .clip(shape)
            .background(container)
            .border(if (selected) 2.dp else 1.5.dp, border, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = stringResource(R.string.lib_card_open),
                onLongClickLabel = stringResource(if (menu != null) R.string.lib_card_preview else if (selected) R.string.lib_card_deselect else R.string.lib_card_select),
                onClick = onClick,
                // Press and hold: the preview card with the actions (the plain sheet is behind its More and the ⋮ button).
                onLongClick = if (menu != null) ({ previewOpen = true }) else onLongClick
            )
            // Press and hold, then move: the file is carried to a folder (the preview that the hold opened closes).
            .fileDragSource(document.id, enabled = !renaming, onLift = { previewOpen = false })
            .testTag(documentListCardTag(document.id))
            // One traversal group per card: its name, then its ⋮ menu, before the next card (R277).
            .semantics {
                this.selected = selected; isTraversalGroup = true
                if (customActions.isNotEmpty()) this.customActions = customActions
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.padding(start = 2.dp, top = 2.dp, bottom = 2.dp)) {
            PaperThumbnail(document, Modifier.size(width = 50.dp, height = 66.dp).sharedDocumentThumbnail(document.id), THUMBNAIL_SMALL)
            SelectionBadge(selected, selectionOrder, Modifier.align(Alignment.TopStart))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (renaming) InlineRenameField(document.title, onRenameDone, textStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            else FileNameText(
                document.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                // Two lines, like the grid card (audit 2026-12-11, U10): one line cut "Acme Supplies invoice 4471" before
                // the number that tells two invoices apart. More at a large text size, as on the grid card; when it still
                // does not fit, the middle ellipsis keeps the ending and a long-press shows the whole name (A2).
                maxLines = listTitleLines(),
                // Travels to the document screen's title bar when opened (U7, F397).
                modifier = Modifier.sharedDocumentTitle(document.id)
            )
            Spacer(Modifier.height(3.dp))
            Text(
                stringResource(R.string.lib_card_meta_three, pagesLabel(LocalContext.current, document.pageCount), formatBytes(LocalContext.current, document.sizeBytes), updatedText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // More lines at a large text size, in step with the name: one line ended at "2 pages · 412 …", without
                // the size or the date.
                maxLines = listTitleLines() - 1,
                overflow = TextOverflow.Ellipsis
            )
            // Search: the page text around a word that matched only there, so it is clear why the document is listed.
            document.matchSnippet?.let { snippet ->
                Spacer(Modifier.height(4.dp))
                Text(
                    highlightedSnippet(remember(snippet) { snippetFromMatch(snippet) }, MaterialTheme.colorScheme.primary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (document.folderName.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    document.folderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (document.isFavorite) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Star, contentDescription = stringResource(R.string.lib_cd_favorite), tint = favouriteStarColour(), modifier = Modifier.size(18.dp))
        }
        // No ⋮ while the name is being edited: the field has its own tick, and needs the width.
        if (menu != null && !renaming) DocumentCardMenuButton({ sheetOpen = true })
        else if (reserveMenuSpace) Spacer(Modifier.size(48.dp))
    }
}

/** A search snippet with its matched words in bold and [highlight]; the markers themselves are dropped. */
internal fun highlightedSnippet(snippet: String, highlight: Color): AnnotatedString = buildAnnotatedString {
    var open = 0
    var i = 0
    while (i < snippet.length) {
        when {
            snippet.startsWith(SNIPPET_MATCH_START, i) -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlight)); open++
                i += SNIPPET_MATCH_START.length
            }
            snippet.startsWith(SNIPPET_MATCH_END, i) -> {
                if (open > 0) { pop(); open-- }
                i += SNIPPET_MATCH_END.length
            }
            else -> { append(snippet[i]); i++ }
        }
    }
    repeat(open) { pop() }
}

/**
 * The actions behind a card's ⋮: what is otherwise reached by long-pressing to select, or by opening the document
 * (Adobe Scan, Lens and CamScanner put the same few actions on every file).
 */
internal class DocumentCardMenu(
    val onRename: () -> Unit,
    val onShare: () -> Unit,
    val onMoveToFolder: () -> Unit,
    val onToggleFavourite: () -> Unit,
    val onMoveToRecycleBin: () -> Unit,
    /** Opens the document (the sheet's first row). */
    val onOpen: () -> Unit = {},
    /** Starts multi-select with this document (long-press now opens the sheet instead); null hides the row. */
    val onSelect: (() -> Unit)? = null,
    /** Null hides the row. */
    val onDuplicate: (() -> Unit)? = null,
    /** Null hides the row. */
    val onSaveToDevice: (() -> Unit)? = null,
    /** Days the Recycle bin keeps a document, from Settings. */
    val retentionDays: Int = 30
)

@Composable
private fun DocumentCardMenuButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            Icons.Default.MoreVert,
            contentDescription = stringResource(R.string.lib_cd_more_options),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Grid tile: a tall thumbnail with the title underneath. */
@Composable
internal fun DocumentGridCard(
    document: DocumentSummary,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** The document's place in the pick order while [selected] (1, 2, 3); 0 when the caller keeps no order. */
    selectionOrder: Int = 0,
    /** The card's ⋮ quick menu; null hides it (while selecting). */
    menu: DocumentCardMenu? = null,
    /**
     * The grid has one column (a narrow phone, or a large text size): the card is as wide as the screen, so the page
     * preview is kept to 200 dp tall and the name takes only the lines it needs (no neighbour to line up with).
     */
    singleColumn: Boolean = false,
    /** The name is being edited in place ([InlineRenameField]); [onRenameDone] gets the new name, or null when cancelled. */
    renaming: Boolean = false,
    onRenameDone: (String?) -> Unit = {}
) {
    var sheetOpen by remember { mutableStateOf(false) }
    var previewOpen by remember { mutableStateOf(false) }
    if (sheetOpen && menu != null) DocumentActionsSheet(document, menu, onDismiss = { sheetOpen = false })
    if (previewOpen && menu != null) DocumentPreviewCard(document, menu, onDismiss = { previewOpen = false }, onMore = { previewOpen = false; sheetOpen = true })
    val (fill, border) = cardColors(selected)
    // Each paper's card has a little colour of its own (F1062); a selected card keeps the selection colour.
    val container = if (selected) fill else paperTint(fill, document.id)
    val cardScale = selectedCardScale(selected)
    val shape = MaterialTheme.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            // The card tilts towards the finger as it is pressed, like picking up a page (F197).
            .pressTilt(interaction)
            // And settles in a little while selected (the first version of this declared the scale but never applied it).
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
            .then(if (selected) Modifier else Modifier.softLift(shape))
            .clip(shape)
            .background(container)
            .border(if (selected) 2.dp else 1.5.dp, border, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = stringResource(R.string.lib_card_open),
                onLongClickLabel = stringResource(if (menu != null) R.string.lib_card_preview else if (selected) R.string.lib_card_deselect else R.string.lib_card_select),
                onClick = onClick,
                onLongClick = if (menu != null) ({ previewOpen = true }) else onLongClick
            )
            .fileDragSource(document.id, enabled = !renaming, onLift = { previewOpen = false })
            .testTag(documentGridCardTag(document.id))
            // One traversal group per card: its name, then its ⋮ menu, before the next card (R277).
            .semantics { this.selected = selected; isTraversalGroup = true }
            // Less at the bottom: the 48 dp row of the size and ⋮ button carries its own space (UI pass 2026-12-11).
            .padding(start = 10.dp, top = 10.dp, end = 10.dp, bottom = 2.dp)
    ) {
        // The page fills most of a page-shaped panel: at 78% of a squarer one the scan itself was small (UI pass 2026-11-16).
        // No grey panel behind it any more (UI pass 2026-12-11, item 3): a page in a frame in a card read as three boxes.
        // As wide as the card when it has neighbours (the width decides); centred and at most 200 dp tall when alone.
        Box(
            Modifier
                .heightIn(max = if (singleColumn) GRID_SINGLE_COLUMN_THUMBNAIL_MAX else Dp.Unspecified)
                .aspectRatio(0.78f)
                .align(Alignment.CenterHorizontally)
                .testTag(DOCUMENT_GRID_PREVIEW_TAG),
            contentAlignment = Alignment.Center
        ) {
            PaperThumbnail(
                document,
                Modifier
                    .fillMaxSize(0.96f)
                    .aspectRatio(0.72f, matchHeightConstraintsFirst = true)
                    .sharedDocumentThumbnail(document.id),
                THUMBNAIL_GRID
            )
            if (document.isFavorite && !selected) FavoriteBadge(Modifier.align(Alignment.TopEnd).padding(6.dp))
            SelectionBadge(selected, selectionOrder, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        // Two lines: at half the screen width one line showed only ~10 characters ("Android St…", "Scan 2026-…"),
        // so scans could not be told apart by name. Two lines are always reserved so the cards in a row line up.
        // The whole card width (UI pass 2026-12-11, item 3): the ⋮ button beside the name cut it to "Acme Supplies in…";
        // it now sits beside the page count and size, which are short.
        if (renaming) InlineRenameField(document.title, onRenameDone, textStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        else FileNameText(
            document.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = cardTitleLines(),
            minLines = if (singleColumn) 1 else cardTitleLines(),
            modifier = Modifier.fillMaxWidth().sharedDocumentTitle(document.id)
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                stringResource(R.string.lib_card_meta_two, pagesLabel(LocalContext.current, document.pageCount), formatBytes(LocalContext.current, document.sizeBytes)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Two lines: at a 200 % font size one line showed only "2 pag…" beside the ⋮ button.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // Clear of the card's edge when it does take two lines (they filled the row to the border).
                modifier = Modifier.weight(1f).padding(vertical = 4.dp)
            )
            // 48 dp: the smallest touch target Android recommends (it was 32 dp).
            if (menu != null) DocumentCardMenuButton({ sheetOpen = true }, Modifier.size(48.dp))
        }
    }
}
