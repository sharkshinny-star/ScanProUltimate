package com.example.scanpro.feature.library

import com.example.scanpro.core.ui.AppBottomSheet
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.core.text.takeWhole
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.selected
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import com.example.scanpro.core.designsystem.TextInputDialog
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentFacet
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.core.designsystem.MainButton

// Folders as places (UX round 4, W4-A): Files > Scans shows its folders as tiles with a document count, ending in a
// "New folder" tile. A folder is still only a field on its documents; the names of folders made empty are kept in
// SettingsStore.listedFolders, so no database change is involved.

/** Test tags of the folders block, a folder's tile and the "New folder" tile. */
internal const val FOLDER_TILES_TAG = "folder_tiles"
internal const val FOLDER_NEW_TILE_TAG = "folder_new_tile"
internal const val FOLDER_TILES_TOGGLE_TAG = "folder_tiles_toggle"
internal const val FOLDER_IN_LINE_TAG = "folder_in_line"
internal const val MOVE_HERE_SHEET_TAG = "move_here_sheet"
internal const val MOVE_HERE_LOCK_TAG = "move_here_lock"
internal fun folderTileTag(name: String) = "folder_tile_$name"
internal const val FOLDER_DROP_ROW_TAG = "folder_drop_row"
/** A folder on the line shown over the list while a file is dragged. */
internal fun folderDropChipTag(name: String) = "folder_drop_chip_$name"

/** One folder as a tile: [count] documents; [locked] folders show a lock, and a [closed] one (not opened this session) hides its count. */
internal data class FolderTile(val name: String, val count: Int, val locked: Boolean, val closed: Boolean)

/**
 * The folder names to list: those the documents carry, then the listed (empty) ones and those just made on this screen,
 * one entry per name whatever its case, by name. The first spelling met wins, so a document's own spelling is kept.
 */
internal fun mergeFolderNames(vararg sources: List<String>): List<String> =
    sources.asSequence().flatMap { it.asSequence() }.map { it.trim() }.filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.toList()

/**
 * The folders a document can be saved into: those holding documents and those only listed (made with "New folder", still
 * empty), minus closed locked ones.
 */
internal fun saveFolderChoices(withDocuments: List<String>, listed: List<String>, hidden: Set<String>): List<String> =
    mergeFolderNames(withDocuments, listed).filterNot { FolderLock.hides(hidden, it) }

/** The tiles for [names], counting documents from [facets] (the active documents' folder), ignoring case. */
internal fun buildFolderTiles(names: List<String>, facets: List<DocumentFacet>, locked: Set<String>, hidden: Set<String>): List<FolderTile> {
    val counts = HashMap<String, Int>()
    facets.forEach { f -> if (f.folder.isNotBlank()) counts.merge(FolderLock.key(f.folder), 1, Int::plus) }
    return names.map { name ->
        FolderTile(name, counts[FolderLock.key(name)] ?: 0, locked = FolderLock.key(name) in locked, closed = FolderLock.hides(hidden, name))
    }
}

/** Columns of the grid: two on a phone, three from a wide screen, one at a large text size on a narrow one. */
internal fun folderTileColumns(available: Dp, fontScale: Float): Int = when {
    available >= 560.dp -> 3
    fontScale >= 1.6f && available < 420.dp -> 1
    else -> 2
}

/**
 * The folders block at the top of Scans. Closed (the usual state) it is one sideways-scrolling line of compact chips
 * (icon, name, and the count when the folder holds something), ending in "New folder" and, with more than two folders,
 * "All folders (n)": five empty folders used to fill most of the first screen as tiles and push the documents off it
 * (UX audit 2026-12-19, item 6). "All folders" opens the grid of tiles, with its heading; the choice is kept across a
 * rotation. Not a lazy grid: it is one item of the document list, so it never nests a vertical scroller in a scroller.
 */
@Composable
internal fun FolderTilesSection(
    tiles: List<FolderTile>,
    onOpen: (FolderTile) -> Unit,
    onNewFolder: () -> Unit,
    modifier: Modifier = Modifier,
    /** The line shown over the list while a file is dragged ([FileDragLayer]): the folders only, as drop targets. */
    dropOnly: Boolean = false
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val canExpand = tiles.size > 2 && !dropOnly
    if (!expanded || !canExpand) {
        val scroll = rememberScrollState()
        val drag = LocalFileDrag.current
        val rowBounds = remember { mutableStateOf(Rect.Zero) }
        // While a file is held near one end of the line, the line scrolls under it (only then: no idle frame loop).
        if (drag != null) {
            val density = LocalDensity.current
            val step by remember(drag, density) {
                derivedStateOf {
                    if (drag.active == null) 0f
                    else chipRowAutoScrollStep(drag.position, rowBounds.value, with(density) { 56.dp.toPx() }, with(density) { 14.dp.toPx() })
                }
            }
            val pulling = (step < 0f && scroll.canScrollBackward) || (step > 0f && scroll.canScrollForward)
            LaunchedEffect(pulling) {
                while (pulling) {
                    withFrameNanos { }
                    scroll.scrollBy(step)
                }
            }
        }
        Row(
            modifier.fillMaxWidth().testTag(if (dropOnly) FOLDER_DROP_ROW_TAG else FOLDER_TILES_TAG)
                .then(if (drag != null) Modifier.onGloballyPositioned { rowBounds.value = it.boundsInRoot() } else Modifier)
                .horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tiles.forEach { tile -> FolderChip(tile, onClick = { onOpen(tile) }, dropPriority = if (dropOnly) 1 else 0) }
            if (!dropOnly) NewFolderChip(onNewFolder)
            if (canExpand) TextButton(onClick = { expanded = true }, modifier = Modifier.heightIn(min = 48.dp).testTag(FOLDER_TILES_TOGGLE_TAG)) {
                Text(stringResource(R.string.r4f_folders_all, tiles.size), maxLines = 1)
            }
        }
        return
    }
    Column(modifier.fillMaxWidth().testTag(FOLDER_TILES_TAG)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.r4f_folders_heading),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }
            )
            TextButton(onClick = { expanded = false }, modifier = Modifier.testTag(FOLDER_TILES_TOGGLE_TAG)) {
                Text(stringResource(R.string.r4f_folders_fewer), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = folderTileColumns(maxWidth, LocalDensity.current.fontScale)
            // The tiles, then "New folder" as the last cell (null stands for it).
            val cells: List<FolderTile?> = tiles + listOf(null)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                cells.chunked(columns).forEach { row ->
                    // Every tile of a row is as tall as the tallest: a two-line name does not leave its neighbour short.
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { tile ->
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                if (tile == null) NewFolderTile(onNewFolder) else FolderTileCard(tile, onClick = { onOpen(tile) })
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private val ChipShape = RoundedCornerShape(14.dp)

/** A folder on the one-line row: never under 48 dp tall, never wider than 220 dp (a long name takes a second line). */
@Composable
private fun FolderChip(tile: FolderTile, onClick: () -> Unit, dropPriority: Int = 0) {
    val dropHere = LocalFileDrag.current?.hovered == tile.name
    val countText = if (tile.closed) stringResource(R.string.r4f_folder_locked) else pluralStringResource(R.plurals.lib_document_count, tile.count, tile.count)
    val description = stringResource(R.string.r4f_folder_tile_cd, tile.name, countText)
    Surface(
        onClick = onClick,
        shape = ChipShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        // A file held over the folder: a thick outline says "drop here" (a shape, not a colour alone).
        border = if (dropHere) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.heightIn(min = 48.dp).widthIn(max = 220.dp).folderDropTarget(tile.name, dropPriority)
            .testTag(if (dropPriority > 0) folderDropChipTag(tile.name) else folderTileTag(tile.name))
            .semantics(mergeDescendants = true) { contentDescription = description; if (dropHere) selected = true }
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (tile.locked) Icons.Rounded.Lock else Icons.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(tile.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            // An empty folder shows no "0", and a closed locked one keeps its count to itself.
            if (tile.count > 0 && !tile.closed) {
                Spacer(Modifier.width(8.dp))
                Text(tile.count.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun NewFolderChip(onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    val stroke = with(LocalDensity.current) { 1.5.dp.toPx() }
    val dash = with(LocalDensity.current) { 6.dp.toPx() }
    Row(
        Modifier
            .heightIn(min = 48.dp).widthIn(max = 220.dp)
            .testTag(FOLDER_NEW_TILE_TAG)
            .drawBehind {
                drawRoundRect(
                    color = outline,
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
                )
            }
            .clip(ChipShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.r4f_folder_new), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private val TileShape = RoundedCornerShape(16.dp)

@Composable
private fun FolderTileCard(tile: FolderTile, onClick: () -> Unit) {
    val dropHere = LocalFileDrag.current?.hovered == tile.name
    val countText = if (tile.closed) stringResource(R.string.r4f_folder_locked) else pluralStringResource(R.plurals.lib_document_count, tile.count, tile.count)
    val description = stringResource(R.string.r4f_folder_tile_cd, tile.name, countText)
    Surface(
        onClick = onClick,
        shape = TileShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (dropHere) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
        // Never shorter than a 48 dp target, and the same height for the tiles of one row.
        modifier = Modifier.fillMaxWidth().fillMaxHeight().heightIn(min = 64.dp).folderDropTarget(tile.name).testTag(folderTileTag(tile.name))
            .semantics(mergeDescendants = true) { contentDescription = description; if (dropHere) selected = true }
    ) {
        // The icon and the name on the first line, the count under both with the tile's whole width: in a long script
        // ("3 ஆவணங்கள்") the count did not fit beside the icon at 130 % text.
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (tile.locked) Icons.Rounded.Lock else Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(tile.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            Text(countText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NewFolderTile(onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    val stroke = with(LocalDensity.current) { 1.5.dp.toPx() }
    val dash = with(LocalDensity.current) { 6.dp.toPx() }
    Box(
        Modifier
            .fillMaxWidth().fillMaxHeight().heightIn(min = 64.dp)
            .testTag(FOLDER_NEW_TILE_TAG)
            // A dashed outline says "empty slot to fill"; drawn, as the framework has no dashed border.
            .drawBehind {
                drawRoundRect(
                    color = outline,
                    cornerRadius = CornerRadius(16.dp.toPx()),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.r4f_folder_new), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Inside a folder: one line saying where a new scan goes. */
@Composable
internal fun InFolderLine(name: String, locked: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().testTag(FOLDER_IN_LINE_TAG), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (locked) Icons.Rounded.Lock else Icons.Rounded.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.r4f_in_folder_scans_go_here, name),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The name asked for by "New folder", trimmed and cut to the length a folder name may have. */
internal fun cleanNewFolderName(raw: String): String = raw.trim().takeWhole(80).trim()

/** What "New folder" does with a typed name: nothing, make the folder, or open the one that already has that name (any case). */
internal sealed interface NewFolderOutcome {
    data object Nothing : NewFolderOutcome
    data class Create(val name: String) : NewFolderOutcome
    data class OpenExisting(val name: String) : NewFolderOutcome
}

internal fun newFolderOutcome(typed: String, existing: List<String>): NewFolderOutcome {
    val clean = cleanNewFolderName(typed)
    if (clean.isEmpty()) return NewFolderOutcome.Nothing
    val same = existing.firstOrNull { it.equals(clean, ignoreCase = true) }
    return if (same != null) NewFolderOutcome.OpenExisting(same) else NewFolderOutcome.Create(clean)
}

@Composable
internal fun NewFolderDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    TextInputDialog(
        title = stringResource(R.string.r4f_folder_new),
        label = stringResource(R.string.lib_rename_folder_label),
        confirmLabel = stringResource(R.string.r4f_new_folder_confirm),
        onDismiss = onDismiss
    ) { name -> onCreate(name) }
}

/**
 * "Move documents here" on an empty folder: the newest documents from elsewhere, each with a tick, and one button that
 * moves the ticked ones into [folder]. Nothing is deleted; the documents keep everything but their folder.
 */
@Composable
internal fun MoveHereSheet(
    folder: String,
    load: suspend () -> List<DocumentSummary>,
    onDismiss: () -> Unit,
    onMove: (Set<String>) -> Unit,
    /** Locked folders (see FolderLock.key): a document from one that is open keeps a lock mark, as moving it ends its lock. */
    lockedFolders: Set<String> = emptySet()
) {
    var documents by remember { mutableStateOf<List<DocumentSummary>?>(null) }
    LaunchedEffect(Unit) { documents = load() }
    val picked = remember { mutableStateListOf<String>() }
    // Always whole: the Move button stays at the sheet's foot, on screen.
    AppBottomSheet(onDismissRequest = onDismiss, fullHeightOnly = true) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp).testTag(MOVE_HERE_SHEET_TAG)) {
            Text(stringResource(R.string.r4f_move_here_title, folder), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            val list = documents
            when {
                list == null -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    ScanProLoading(loading = true, kind = LoadingKind.Page)
                }
                list.isEmpty() -> Text(
                    stringResource(R.string.r4f_move_here_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
                else -> {
                    LazyColumn(Modifier.weight(1f, fill = false).padding(top = 8.dp)) {
                        items(list, key = { it.id }) { doc ->
                            val on = doc.id in picked
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                    .clickable(role = Role.Checkbox) { if (on) picked.remove(doc.id) else picked.add(doc.id) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = on, onCheckedChange = null)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                    FileNameText(doc.title, style = MaterialTheme.typography.bodyLarge)
                                    if (doc.folderName.isNotBlank()) {
                                        val fromLocked = FolderLock.key(doc.folderName) in lockedFolders
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            // Documents of an open locked folder are offered too, marked: the move takes them out of the lock.
                                            if (fromLocked) {
                                                Icon(
                                                    Icons.Rounded.Lock,
                                                    contentDescription = stringResource(R.string.r4x_move_here_from_locked, doc.folderName),
                                                    modifier = Modifier.requiredSize(14.dp).testTag(MOVE_HERE_LOCK_TAG),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.width(4.dp))
                                            }
                                            Text(doc.folderName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    MainButton(
                        onClick = { onMove(picked.toSet()) },
                        enabled = picked.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    ) {
                        Text(pluralStringResource(R.plurals.r4f_move_here_confirm, picked.size, picked.size), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
