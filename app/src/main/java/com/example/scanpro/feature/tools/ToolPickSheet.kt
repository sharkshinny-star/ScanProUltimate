package com.example.scanpro.feature.tools

import androidx.compose.material3.LocalTextStyle
import com.example.scanpro.core.designsystem.cappedFontScale
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.MainButton
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.size

/**
 * One file offered by a tool's pick step: a PDF a tool made, or one opened recently. [recent] is the Recent entry it
 * came from (so it can be removed from that list); null for a tool result, which is deleted from Files > Processed.
 */
internal data class PickFile(val uri: Uri, val name: String, val time: Long, val sizeBytes: Long, val recent: RecentPdf?)

/** How many recent files the pick step shows. */
internal const val PICK_RECENT_MAX = 6

/**
 * The files the pick step offers: tool results that are PDFs and recently opened PDFs, merged, newest first, each file
 * once (a result that is also in Recent shows once) and only those still on disk. A Recent entry from another app cannot
 * be checked here without reading it; it is checked when tapped (see PdfToolsViewModel.checkRecent), and the Recent
 * store drops dead ones when the screen opens.
 */
internal fun mergePickFiles(recents: List<RecentPdf>, results: List<ToolResultFile>, limit: Int = PICK_RECENT_MAX): List<PickFile> {
    val fromResults = results.asSequence()
        .filter { it.file.extension.equals("pdf", ignoreCase = true) && it.file.isFile }
        .map { PickFile(Uri.fromFile(it.file), it.name, it.modifiedAt, it.sizeBytes, null) }
    val fromRecent = recents.asSequence()
        .filter { it.uri.scheme != "file" || it.uri.path?.let { path -> File(path).isFile } == true }
        .map { PickFile(it.uri, it.name, it.openedAt, 0L, it) }
    return (fromResults + fromRecent)
        .sortedByDescending { it.time }
        .distinctBy { it.uri.toString() }
        .take(limit)
        .toList()
}

/** What a tool's pick step takes. */
internal enum class PickKind { ONE, ONE_ANY_FILE, SEVERAL }

/**
 * Whether the tool starts from a PDF (or from any file, which includes PDFs) and so can offer recent files before the
 * system picker; null for a tool that takes pictures or Office files, or that has no file to pick.
 */
internal fun pickKindFor(toolId: String): PickKind? = when (toolId) {
    "merge", "compare", "batch" -> PickKind.SEVERAL
    "pdf_info" -> PickKind.ONE_ANY_FILE
    "img2pdf", "office", CONVERT_TO_PDF_ID, QR_GENERATOR_ID,
    "crop_img", "compress_img", "resize_img", "enhance_img", "img2text", "convert_img" -> null
    else -> PickKind.ONE
}

/** How many files the tool can take from the sheet: Compare works on two, the others on as many as the list shows. */
internal fun pickLimitFor(toolId: String): Int = if (toolId == "compare") 2 else PICK_RECENT_MAX

/**
 * The step before the system picker (market practice: Smallpdf, iLovePDF and Adobe offer recent files first): Browse
 * files on top, then the recent files. A tool for several files lets several be ticked and used together.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolPickSheet(
    files: List<PickFile>,
    several: Boolean,
    maxPick: Int,
    onBrowse: () -> Unit,
    onUse: (List<PickFile>) -> Unit,
    onRemoveRecent: (RecentPdf) -> Unit,
    onClearRecent: () -> Unit,
    onDismiss: () -> Unit,
    /** The tool the file is for: the title then says so ("Compress PDF: choose a file") instead of only "Choose a file" (P2). */
    toolName: String? = null
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ToolPickSheetContent(files, several, maxPick, onBrowse, onUse, onRemoveRecent, onClearRecent, toolName = toolName)
    }
}

/** How [ToolPickSheetContent] shows Browse files, so a page has one main button. */
internal enum class PickBrowse { MAIN, SECOND, NONE }

/** The sheet's contents, apart from its window so a test can lay them out in a box of a known size. */
@Composable
internal fun ToolPickSheetContent(
    files: List<PickFile>,
    several: Boolean,
    maxPick: Int,
    onBrowse: () -> Unit,
    onUse: (List<PickFile>) -> Unit,
    onRemoveRecent: (RecentPdf) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Drawn in the page of a tool (W4-B) instead of a sheet: no title or insets of its own, the list is part of the
     * page's own scroll, and for several files the page's sticky button (not a button here) uses the ticked files,
     * which are reported through [onTickedChange].
     */
    inline: Boolean = false,
    /** Merge: the badge shows the tap order and a note under the list says the files are joined in it. */
    orderMatters: Boolean = false,
    onTickedChange: (List<PickFile>) -> Unit = {},
    /** The tool's name for the sheet's title; null keeps the plain "Choose a file". */
    toolName: String? = null,
    /** Where Browse files is: the main button here, second to the page's own button, or on that button and not here. */
    browse: PickBrowse = PickBrowse.MAIN
) {
    // Ticked files by address: kept through a turn of the phone, dropped from the tick list when the file leaves the list.
    var ticked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // In tap order, which is the order Merge joins them in.
    val chosen = ticked.mapNotNull { key -> files.firstOrNull { it.uri.toString() == key } }
    if (inline) SideEffect { onTickedChange(chosen) }
    val now = remember { System.currentTimeMillis() }
    var removing by remember { mutableStateOf<RecentPdf?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val frame = if (inline) modifier.fillMaxWidth().testTag("tool-page-file-step")
    else modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).testTag("tool-pick-sheet")
    Column(frame) {
        if (!inline) {
            Text(
                if (toolName != null) stringResource(R.string.tools_pick_title_for, toolName) else stringResource(R.string.tools_pick_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(12.dp))
        }
        // First and outside the scrolling list, so it is on screen however large the text is.
        if (browse == PickBrowse.MAIN) MainButton(
            text = stringResource(R.string.tools_pick_browse),
            onClick = onBrowse,
            icon = Icons.Rounded.FolderOpen,
            modifier = Modifier.fillMaxWidth().testTag("tool-pick-browse")
        ) else if (browse == PickBrowse.SECOND) OutlinedButton(
            onClick = onBrowse,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("tool-pick-browse")
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.tools_pick_browse), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (files.isNotEmpty()) {
            if (browse != PickBrowse.NONE) Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.tools_pick_recent),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { heading() }
            )
            val listModifier = if (inline) Modifier else Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
            Column(listModifier.testTag("tool-pick-list")) {
                files.forEach { file ->
                    val key = file.uri.toString()
                    val isTicked = key in ticked
                    PickFileRow(
                        file = file,
                        now = now,
                        several = several,
                        ticked = isTicked,
                        order = ticked.indexOf(key) + 1,
                        showOrder = orderMatters,
                        enabled = !several || isTicked || chosen.size < maxPick,
                        onClick = {
                            if (several) ticked = if (isTicked) ticked - key else ticked + key
                            else onUse(listOf(file))
                        },
                        onRemove = { removing = file.recent },
                        onClear = { clearing = true }
                    )
                }
            }
            if (several && orderMatters && chosen.isNotEmpty()) {
                Text(
                    pluralStringResource(R.plurals.tools_pick_order_note, chosen.size, chosen.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("tool-pick-order-note").semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            if (several && !inline) {
                Spacer(Modifier.height(8.dp))
                MainButton(
                    onClick = { onUse(chosen) },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().testTag("tool-pick-use")
                ) {
                    Text(pluralStringResource(R.plurals.tools_pick_use_count, chosen.size, chosen.size), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        if (!inline) Spacer(Modifier.height(16.dp))
    }
    removing?.let { pdf ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.tools_recent_remove_title)) },
            text = { Text(stringResource(R.string.tools_recent_remove_body, pdf.name)) },
            confirmButton = { TextButton(onClick = { removing = null; onRemoveRecent(pdf) }) { Text(stringResource(R.string.tools_recent_remove)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text(stringResource(R.string.tools_recent_clear_title)) },
            text = { Text(stringResource(R.string.tools_recent_clear_body)) },
            confirmButton = { TextButton(onClick = { clearing = false; onClearRecent() }) { Text(stringResource(R.string.tools_recent_clear)) } },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

/** One recent file: its first page, name over "size · when", and a selection badge (several) or a menu to forget it (one). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickFileRow(
    file: PickFile,
    now: Long,
    several: Boolean,
    ticked: Boolean,
    order: Int,
    showOrder: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val size by produceState(file.sizeBytes, file.uri) {
        if (value <= 0L) value = withContext(Dispatchers.IO) { sizeOf(context, file.uri) }
    }
    val details = listOfNotNull(size.takeIf { it > 0 }?.let { formatBytes(context, it) }, recentTime(file.time, now)).joinToString(" · ")
    val animate = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    val scheme = MaterialTheme.colorScheme
    val highlighted = several && ticked
    val bg by animateColorAsState(
        if (highlighted) scheme.primaryContainer.copy(alpha = 0.18f) else Color.Transparent,
        if (animate) tween(160) else snap(), label = "pick-row-bg"
    )
    val outline by animateColorAsState(
        if (highlighted) scheme.primary else Color.Transparent,
        if (animate) tween(160) else snap(), label = "pick-row-outline"
    )
    val shape = RoundedCornerShape(12.dp)
    val selectedText = stringResource(R.string.tools_pick_state_selected, order)
    val notSelectedText = stringResource(R.string.tools_pick_state_not_selected)
    val rowModifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 3.dp)
        .alpha(if (enabled) 1f else 0.5f)
        .clip(shape)
        .background(bg, shape)
        .border(1.5.dp, outline, shape)
        .then(
            if (several) Modifier
                .semantics { stateDescription = if (ticked) selectedText else notSelectedText }
                .toggleable(value = ticked, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
            else Modifier.clickable(role = Role.Button, onClick = onClick)
        )
        .heightIn(min = 64.dp)
        .padding(start = 8.dp, top = 6.dp, bottom = 6.dp)
        .testTag("tool-pick-row")
    Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
        FileThumbnail(file.uri, "pdf", "${file.uri}|${file.time}", keepOnDisk = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            PickFileName(file.name)
            if (details.isNotBlank()) {
                Text(details, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (several) {
            Box(Modifier.requiredSize(48.dp), contentAlignment = Alignment.Center) {
                val fill by animateColorAsState(
                    if (ticked) scheme.primary else Color.Transparent,
                    if (animate) tween(160) else snap(), label = "pick-badge"
                )
                Box(
                    Modifier
                        .requiredSize(26.dp)
                        .background(fill, CircleShape)
                        .border(2.dp, if (ticked) scheme.primary else scheme.outline, CircleShape)
                        .testTag(if (ticked) "tool-pick-badge-selected" else "tool-pick-badge"),
                    contentAlignment = Alignment.Center
                ) {
                    if (ticked && showOrder) {
                        // Not grown with the font size: the badge is not, and it cut the figure (F944).
                        Text(order.toString(), color = scheme.onPrimary, fontWeight = FontWeight.Bold, maxLines = 1,
                            style = LocalTextStyle.current.copy(fontSize = 14.sp).cappedFontScale(1f),
                            modifier = Modifier.testTag("tool-pick-order"))
                    } else if (ticked) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.requiredSize(18.dp))
                    }
                }
            }
        }
        else if (file.recent != null) {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "${stringResource(R.string.common_more)}: ${file.name}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.tools_recent_remove_from_recent)) }, onClick = { menuOpen = false; onRemove() })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(stringResource(R.string.tools_pick_clear_recent)) }, onClick = { menuOpen = false; onClear() })
                }
            }
        }
        if (several || file.recent == null) Spacer(Modifier.width(if (several) 4.dp else 12.dp))
    }
}

@Composable
private fun PickFileName(name: String) = com.example.scanpro.core.designsystem.FileNameText(name)
