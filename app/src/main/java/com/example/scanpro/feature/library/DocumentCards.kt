package com.example.scanpro.feature.library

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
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
import com.example.scanpro.data.DocumentSummary
import java.text.DateFormat
import java.util.Date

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
private fun SelectionBadge(selected: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = selected,
        modifier = modifier,
        enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 900f)) + fadeIn(),
        exit = scaleOut() + fadeOut()
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, shadowElevation = 2.dp, modifier = Modifier.size(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.lib_cd_selected), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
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
    // In dark the card colour is about 1.08:1 against the page, so an unselected card gets a hairline edge there, like
    // Home's tiles (audit 2026-12-11, D2). Light themes keep the borderless card.
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val border by animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.secondary
            dark -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            else -> Color.Transparent
        },
        label = "border"
    )
    return container to border
}

/** Full-width row: thumbnail, title and metadata. Used by Files in list mode and by the Home recents. */
@Composable
internal fun DocumentListCard(
    document: DocumentSummary,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** The card's ⋮ quick menu; null hides it (while selecting). */
    menu: DocumentCardMenu? = null
) {
    val updatedText = rememberUpdatedText(document.updatedAt)
    val (container, border) = cardColors(selected)
    val cardScale = selectedCardScale(selected)
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
            .animateContentSize(animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f))
            .clip(shape)
            .background(container)
            .border(1.5.dp, border, shape)
            .combinedClickable(
                role = androidx.compose.ui.semantics.Role.Button,
                onClickLabel = stringResource(R.string.lib_card_open),
                onLongClickLabel = stringResource(if (selected) R.string.lib_card_deselect else R.string.lib_card_select),
                onClick = onClick,
                onLongClick = onLongClick
            )
            // One traversal group per card: its name, then its ⋮ menu, before the next card (R277).
            .semantics { this.selected = selected; isTraversalGroup = true }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.padding(start = 2.dp, top = 2.dp, bottom = 2.dp)) {
            PaperThumbnail(document, Modifier.size(width = 50.dp, height = 66.dp), THUMBNAIL_SMALL)
            SelectionBadge(selected, Modifier.align(Alignment.TopStart))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                document.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                // Two lines, like the grid card (audit 2026-12-11, U10): one line cut "Acme Supplies invoice 4471" before
                // the number that tells two invoices apart.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // Travels to the document screen's title bar when opened (U7, F397).
                modifier = Modifier.sharedDocumentTitle(document.id)
            )
            Spacer(Modifier.height(3.dp))
            Text(
                stringResource(R.string.lib_card_meta_three, pagesLabel(LocalContext.current, document.pageCount), formatBytes(LocalContext.current, document.sizeBytes), updatedText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Search: the page text around a word that matched only there, so it is clear why the document is listed.
            document.matchSnippet?.let { snippet ->
                Spacer(Modifier.height(4.dp))
                Text(
                    highlightedSnippet(snippet, MaterialTheme.colorScheme.primary),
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
        if (menu != null) DocumentCardMenuButton(document, menu)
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
    val onMoveToRecycleBin: () -> Unit
)

@Composable
private fun DocumentCardMenuButton(document: DocumentSummary, menu: DocumentCardMenu, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = modifier) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.lib_cd_more_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // Rename first: it was only inside the document's own menu, while other scanners offer it on the card.
            DropdownMenuItem(text = { Text(stringResource(R.string.common_rename)) }, onClick = { open = false; menu.onRename() })
            DropdownMenuItem(text = { Text(stringResource(R.string.doc_share_pdf)) }, onClick = { open = false; menu.onShare() })
            DropdownMenuItem(text = { Text(stringResource(R.string.lib_menu_move_to_folder)) }, onClick = { open = false; menu.onMoveToFolder() })
            DropdownMenuItem(
                text = { Text(stringResource(if (document.isFavorite) R.string.lib_menu_remove_from_favorites else R.string.lib_menu_add_to_favorites)) },
                onClick = { open = false; menu.onToggleFavourite() }
            )
            DropdownMenuItem(text = { Text(stringResource(R.string.doc_move_to_recycle_bin)) }, onClick = { open = false; menu.onMoveToRecycleBin() })
        }
    }
}

/** Grid tile: a tall thumbnail with the title underneath. */
@Composable
internal fun DocumentGridCard(
    document: DocumentSummary,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** The card's ⋮ quick menu; null hides it (while selecting). */
    menu: DocumentCardMenu? = null
) {
    val (container, border) = cardColors(selected)
    val cardScale = selectedCardScale(selected)
    val shape = MaterialTheme.shapes.medium
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            // The card tilts towards the finger as it is pressed, like picking up a page (F197).
            .pressTilt(interaction)
            // And settles in a little while selected (the first version of this declared the scale but never applied it).
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
            .clip(shape)
            .background(container)
            .border(1.5.dp, border, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                role = androidx.compose.ui.semantics.Role.Button,
                onClickLabel = stringResource(R.string.lib_card_open),
                onLongClickLabel = stringResource(if (selected) R.string.lib_card_deselect else R.string.lib_card_select),
                onClick = onClick,
                onLongClick = onLongClick
            )
            // One traversal group per card: its name, then its ⋮ menu, before the next card (R277).
            .semantics { this.selected = selected; isTraversalGroup = true }
            // Less at the bottom: the 48 dp row of the size and ⋮ button carries its own space (UI pass 2026-12-11).
            .padding(start = 10.dp, top = 10.dp, end = 10.dp, bottom = 2.dp)
    ) {
        // The page fills most of a page-shaped panel: at 78% of a squarer one the scan itself was small (UI pass 2026-11-16).
        // No grey panel behind it any more (UI pass 2026-12-11, item 3): a page in a frame in a card read as three boxes.
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f),
            contentAlignment = Alignment.Center
        ) {
            PaperThumbnail(
                document,
                Modifier
                    .fillMaxSize(0.96f)
                    .aspectRatio(0.72f, matchHeightConstraintsFirst = true),
                THUMBNAIL_GRID
            )
            if (document.isFavorite && !selected) FavoriteBadge(Modifier.align(Alignment.TopEnd).padding(6.dp))
            SelectionBadge(selected, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        // Two lines: at half the screen width one line showed only ~10 characters ("Android St…", "Scan 2026-…"),
        // so scans could not be told apart by name. Two lines are always reserved so the cards in a row line up.
        // The whole card width (UI pass 2026-12-11, item 3): the ⋮ button beside the name cut it to "Acme Supplies in…";
        // it now sits beside the page count and size, which are short.
        Text(
            document.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = com.example.scanpro.core.ui.cardTitleLines(),
            minLines = com.example.scanpro.core.ui.cardTitleLines(),
            overflow = TextOverflow.Ellipsis,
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
                modifier = Modifier.weight(1f)
            )
            // 48 dp: the smallest touch target Android recommends (it was 32 dp).
            if (menu != null) DocumentCardMenuButton(document, menu, Modifier.size(48.dp))
        }
    }
}
