package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.LocalToolPageHeader
import com.example.scanpro.feature.tools.ToolPageDescription
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.feature.tools.ToolDemoCard
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.sizeOf
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.concurrent.BackgroundWork
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import com.example.scanpro.core.designsystem.scenes.LoadingShimmer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.liveRegion
import com.example.scanpro.core.util.formatBytes
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.heading
import com.example.scanpro.R
import kotlinx.coroutines.withContext
import android.content.Context
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableStateOf
import com.example.scanpro.feature.tools.PREF_MERGE_INTERLEAVE
import com.example.scanpro.feature.tools.PREF_MERGE_REVERSE
import com.example.scanpro.feature.tools.readToolBool
import com.example.scanpro.feature.tools.saveToolBool
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.example.scanpro.core.designsystem.DragHintLayout
import com.example.scanpro.core.ui.DiscardEditsDialog
import com.example.scanpro.feature.tools.firstPageThumbWidth
import com.example.scanpro.imaging.MergeOptions

/**
 * What the Merge editor shows about one picked PDF. [pages] is null when it could not be counted: [locked] when the
 * file needs a password (the merge asks for it), otherwise the system renderer could not read it.
 */
private class MergeFileInfo(val name: String, val sizeBytes: Long, val pages: Int?, val thumbnail: Bitmap?, val locked: Boolean = false)

private fun loadMergeInfo(context: Context, uri: Uri, name: String, thumbHeightPx: Int): MergeFileInfo {
    var pages: Int? = null
    var thumb: Bitmap? = null
    var size = 0L
    var locked = false
    runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            size = pfd.statSize.coerceAtLeast(0L)
            // A password-protected PDF makes PdfRenderer throw SecurityException: shown as locked, still mergeable.
            try {
                PdfRenderer(pfd).use { renderer ->
                    pages = renderer.pageCount
                    if (renderer.pageCount > 0) renderer.openPage(0).use { page ->
                        val bitmap = Bitmap.createBitmap(firstPageThumbWidth(page.width, page.height, thumbHeightPx), thumbHeightPx, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(AndroidColor.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        thumb = bitmap
                    }
                }
            } catch (_: SecurityException) {
                locked = true
            } catch (_: Exception) {
                // Damaged for the system renderer; PDFBox may still read it when merging.
            }
        }
    }
    // Some providers report no size through the descriptor (-1): ask them directly (F210).
    if (size <= 0L) size = sizeOf(context, uri)
    return MergeFileInfo(name, size, pages, thumb, locked)
}

/**
 * Arranges the PDFs before they are merged: each file is a card with its first page, page count and size; press and
 * hold a card to drag it up or down, remove it with the cross, or add more files. The first card comes first in the
 * merged PDF. [onConfirm] gets the files in the order shown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MergeEditor(
    initialUris: List<Uri>,
    displayName: (Uri) -> String,
    onDismiss: () -> Unit,
    onConfirm: (List<Uri>, MergeOptions) -> Unit,
    onPicked: (List<Uri>) -> Unit = {},
    /** The page order chosen last time, when the editor comes back after a failure or a cancelled password. */
    initialOptions: MergeOptions = MergeOptions(reverseSecond = true)
) {
    val context = LocalContext.current
    // Front and back scans (N10): offered for two files, kept through a screen turn.
    // The choice of the last merge comes back (Merge remembers it between runs, not only while the app is open).
    var interleave by rememberSaveable { mutableStateOf(readToolBool(context, PREF_MERGE_INTERLEAVE, initialOptions.interleave)) }
    var reverseSecond by rememberSaveable { mutableStateOf(readToolBool(context, PREF_MERGE_REVERSE, initialOptions.reverseSecond)) }
    val order = rememberSaveable(
        saver = listSaver<SnapshotStateList<Uri>, String>(
            save = { list -> list.map(Uri::toString) },
            restore = { saved -> mutableStateListOf(*saved.map(Uri::parse).toTypedArray()) }
        )
    ) { mutableStateListOf<Uri>().apply { addAll(initialUris.distinct()) } }
    // Read once per file, off the main thread, and kept while the editor is open: the cards and the totals both use it
    // (F210; each card used to read its file again whenever it scrolled back into view).
    val infos = remember { mutableStateMapOf<Uri, MergeFileInfo>() }
    val thumbPx = with(LocalDensity.current) { 88.dp.roundToPx() }
    val orderNow = order.toList()
    LaunchedEffect(orderNow) {
        val active = orderNow.toSet()
        infos.keys.filter { it !in active }.forEach { infos.remove(it) }
        for (uri in orderNow) {
            if (uri !in infos) infos[uri] = withContext(BackgroundWork.thumbnails) { loadMergeInfo(context, uri, displayName(uri), thumbPx) }
        }
    }
    // Closing after the list was rearranged, added to or trimmed asks first, as Organise and Sign do.
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val close = { if (order.toList() != initialUris) confirmDiscard = true else onDismiss() }
    if (confirmDiscard) {
        DiscardEditsDialog(onKeepEditing = { confirmDiscard = false }, onDiscard = { confirmDiscard = false; onDismiss() })
    }
    val addFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val fresh = uris.filter { it !in order }
        if (fresh.isNotEmpty()) { order.addAll(fresh); onPicked(fresh) }
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                  Column {
                    TopAppBar(
                        title = {
                            Column {
                                Text(stringResource(R.string.tools_order_merge_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                                Text(pluralStringResource(R.plurals.tools_merge_files_count, order.size, order.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } },
                        actions = {
                            IconButton(onClick = { addFiles.launchOrExplain(context, arrayOf("application/pdf")) }) {
                                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.tools_merge_add_files))
                            }
                        }
                    )
                    // W4-B: what the tool does, under its name (replaces the first-use introduction).
                    LocalToolPageHeader.current?.let { ToolPageDescription(it.description) }
                  }
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            if (orderNow.size == 2) {
                                MergeOrderOptions(
                                    interleave = interleave,
                                    reverseSecond = reverseSecond,
                                    pageCounts = orderNow.map { infos[it]?.pages },
                                    onInterleave = { interleave = it },
                                    onReverseSecond = { reverseSecond = it }
                                )
                            }
                            MergeSummary(orderNow, infos)
                            Button(
                                onClick = {
                                    val alternate = interleave && order.size == 2
                                    saveToolBool(context, PREF_MERGE_INTERLEAVE, interleave)
                                    saveToolBool(context, PREF_MERGE_REVERSE, reverseSecond)
                                    onConfirm(order.toList(), MergeOptions(interleave = alternate, reverseSecond = alternate && reverseSecond))
                                },
                                enabled = order.size >= 2,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            ) {
                                Text(
                                    if (order.size >= 2) stringResource(R.string.tools_merge_action, order.size) else stringResource(R.string.tools_merge_need_two),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { ToolDemoCard("merge") }
                    if (order.isEmpty()) {
                        Column(
                            Modifier.fillMaxSize().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.tools_merge_need_two),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(onClick = { addFiles.launchOrExplain(context, arrayOf("application/pdf")) }) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.tools_merge_add_files))
                            }
                        }
                    } else {
                        ReorderHintBanner(
                            stringResource(R.string.tools_merge_hint),
                            DragHintLayout.List,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                        ReorderablePageGrid(
                            items = order.toList(),
                            key = { it.toString() },
                            onMove = { from, to -> if (from in order.indices) order.add(to.coerceIn(0, order.lastIndex), order.removeAt(from)) },
                            columns = GridCells.Fixed(1),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) { uri, index, dragging ->
                            MergeFileCard(
                                info = infos[uri],
                                position = index + 1,
                                lifted = dragging,
                                onRemove = { order.remove(uri) },
                                onMoveUp = if (index > 0) ({ order.add(index - 1, order.removeAt(index)) }) else null,
                                onMoveDown = if (index < order.lastIndex) ({ order.add(index + 1, order.removeAt(index)) }) else null,
                                context = context
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MergeFileCard(
    info: MergeFileInfo?,
    position: Int,
    lifted: Boolean,
    onRemove: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    context: Context
) {
    // Dragging is the only visible way to reorder; TalkBack and switch users get Move up / Move down actions.
    val moveUpLabel = stringResource(R.string.tools_order_move_up)
    val moveDownLabel = stringResource(R.string.tools_order_move_down)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = if (lifted) 6.dp else 0.dp,
        shadowElevation = if (lifted) 8.dp else 0.dp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics {
            customActions = buildList {
                onMoveUp?.let { add(CustomAccessibilityAction(moveUpLabel) { it(); true }) }
                onMoveDown?.let { add(CustomAccessibilityAction(moveDownLabel) { it(); true }) }
            }
        }
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$position", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
            Box(
                Modifier.size(width = 64.dp, height = 88.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val loaded = info
                when {
                    loaded == null -> LoadingShimmer(Modifier.matchParentSize())
                    loaded.thumbnail != null -> Image(loaded.thumbnail.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    loaded.pages == null -> Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(info?.name ?: stringResource(R.string.tools_file_fallback_name), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val loaded = info
                if (loaded != null) {
                    val size = Formatter.formatShortFileSize(context, loaded.sizeBytes)
                    Text(
                        when {
                            loaded.pages != null -> pluralStringResource(R.plurals.tools_merge_meta, loaded.pages, loaded.pages, size)
                            loaded.locked -> stringResource(R.string.tools_merge_meta_locked, size)
                            else -> stringResource(R.string.pages_merge_unreadable, size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (loaded.pages == null && !loaded.locked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(Icons.Default.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.tools_merge_remove, info?.name ?: ""))
            }
        }
    }
}

/**
 * Page order for a merge of two files (N10): file after file, or alternating pages for front and back scans from a
 * one-sided feeder, with the backs optionally last page first. Each row is one tap target of at least 48 dp and wraps
 * its text, so the bottom bar grows only by the rows' own height.
 */
@Composable
private fun MergeOrderOptions(
    interleave: Boolean,
    reverseSecond: Boolean,
    pageCounts: List<Int?>,
    onInterleave: (Boolean) -> Unit,
    onReverseSecond: (Boolean) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        MergeSwitchRow(
            title = stringResource(R.string.tools_merge_interleave_title),
            subtitle = stringResource(R.string.tools_merge_interleave_sub),
            checked = interleave,
            onChange = onInterleave,
            tag = "merge_interleave"
        )
        if (interleave) {
            MergeSwitchRow(
                title = stringResource(R.string.tools_merge_reverse_title),
                subtitle = stringResource(R.string.tools_merge_reverse_sub),
                checked = reverseSecond,
                onChange = onReverseSecond,
                tag = "merge_reverse_second"
            )
            val first = pageCounts.getOrNull(0)
            val second = pageCounts.getOrNull(1)
            if (first != null && second != null && first != second) {
                Text(
                    stringResource(R.string.tools_merge_interleave_uneven, first, second),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun MergeSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .testTag(tag)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * What the merge will make, above its button: one PDF of so many pages and about so big (the sizes added up), or
 * "Counting pages" while files are still being read. Files that need a password are counted when the merge asks for it.
 */
@Composable
private fun MergeSummary(order: List<Uri>, infos: Map<Uri, MergeFileInfo>) {
    if (order.size < 2) return
    val context = LocalContext.current
    val known = order.mapNotNull { infos[it] }
    val text = if (known.size < order.size) {
        stringResource(R.string.pages_merge_counting)
    } else {
        val pages = known.sumOf { it.pages ?: 0 }
        val bytes = known.sumOf { it.sizeBytes }
        val pagesText = pluralStringResource(R.plurals.pdf_outcome_pages, pages, pages)
        val unknown = known.count { it.pages == null }
        stringResource(R.string.pages_merge_summary, pagesText, formatBytes(context, bytes)) +
            if (unknown > 0) " " + pluralStringResource(R.plurals.pages_merge_not_counted, unknown, unknown) else ""
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}
