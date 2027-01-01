package com.example.scanpro.feature.document

import androidx.compose.material3.ButtonDefaults
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.imaging.ViewerShareEngine
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.THUMBNAIL_SMALL
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.example.scanpro.imaging.PdfShare
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.scanpro.core.designsystem.SheetHeader
import com.example.scanpro.core.designsystem.MainButton

/**
 * The Share PDF card (R28), the way CamScanner, Genius Scan and Lens offer size or quality at share time: tick the
 * pages (all by default), see each quality with its estimated size, optionally keep the file under a size, share.
 * [estimates] is null until [onEstimate] has produced sizes for the current page choice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePdfSheet(
    pages: List<ScanPage>,
    preferredQuality: PdfQuality,
    estimates: Map<PdfQuality, Long>?,
    busy: Boolean,
    onEstimate: (Set<String>) -> Unit,
    onShare: (pageIds: Set<String>, quality: PdfQuality, maxBytes: Long?) -> Unit,
    onDismiss: () -> Unit,
    /** The document's name, shown as "Share as: Invoice.pdf (1.2 MB)"; blank hides the name. */
    fileName: String = "",
    /** Saves the same choice to the phone (the system file picker); null hides "Save to device". */
    onSave: ((pageIds: Set<String>, quality: PdfQuality, maxBytes: Long?) -> Unit)? = null
) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf(pages.map { it.id }.toSet()) }
    var quality by rememberSaveable { mutableStateOf(preferredQuality) }
    var maxBytes by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(selected) { if (selected.isNotEmpty()) onEstimate(selected) }
    // A size target picks the quality for you; the chips can still override it, and the share shrinks the file anyway.
    LaunchedEffect(maxBytes, estimates) {
        if (maxBytes != null && estimates != null) quality = PdfShare.pickQuality(estimates, maxBytes, quality)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            SheetHeader(stringResource(R.string.doc_share_pdf), onClose = onDismiss)
            val chosenBytes = estimates?.get(quality)?.takeIf { selected.isNotEmpty() }
            val first = pages.firstOrNull { it.id in selected } ?: pages.firstOrNull()
            ShareAsHeader(fileName, chosenBytes, pages.size) {
                if (first != null) PageThumbnail(first.imagePath, Modifier.fillMaxSize(), THUMBNAIL_SMALL, version = first)
            }
            // Delight 1: over what chat apps take, offer a copy of about 3 MB; the original can still be shared.
            if (chosenBytes != null && maxBytes == null && ViewerShareEngine.isLarge(chosenBytes)) {
                LargeFileNotice(onShrink = { maxBytes = ViewerShareEngine.SMALL_TARGET })
            }
            ShareFirstTimeTip()

            // Pages, all ticked to start with.
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (selected.size == pages.size) stringResource(R.string.doc_share_pdf_pages_all)
                    else stringResource(R.string.doc_share_pdf_pages_some, selected.size, pages.size),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (selected.size < pages.size) {
                    TextButton(onClick = { selected = pages.map { it.id }.toSet() }) { Text(stringResource(R.string.doc_share_pdf_select_all)) }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                items(pages, key = { it.id }, contentType = { "share_page_chip" }) { page ->
                    val on = page.id in selected
                    val label = stringResource(R.string.viewer_page_of, page.position + 1, pages.size)
                    Box(
                        Modifier
                            .width(64.dp)
                            .aspectRatio(210f / 297f)
                            .clip(RoundedCornerShape(8.dp))
                            .toggleable(
                                value = on,
                                role = Role.Checkbox,
                                onValueChange = { checked ->
                                    selected = if (checked) selected + page.id else selected - page.id
                                }
                            )
                            .semantics { contentDescription = label }
                    ) {
                        PageThumbnail(page.imagePath, Modifier.fillMaxWidth().aspectRatio(210f / 297f), THUMBNAIL_SMALL, version = page)
                        if (!on) Box(Modifier.fillMaxWidth().aspectRatio(210f / 297f).clip(RoundedCornerShape(8.dp)).padding(0.dp)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(210f / 297f).background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)))
                        }
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (on) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Quality, each with its estimated size.
            Text(stringResource(R.string.doc_quality), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PdfQuality.entries.forEach { q ->
                    val on = q == quality
                    val size = estimates?.get(q)
                    OutlinedCard(
                        onClick = { quality = q },
                        modifier = Modifier
                            .weight(1f)
                            .semantics {
                                role = Role.RadioButton
                                this.selected = on
                            },
                        border = BorderStroke(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.outlinedCardColors(containerColor = if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                            Text(stringResource(q.labelRes), style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                            Text(
                                when {
                                    selected.isEmpty() -> "—"
                                    size == null -> stringResource(R.string.doc_share_pdf_estimating)
                                    else -> stringResource(R.string.doc_share_pdf_about, Formatter.formatShortFileSize(context, size))
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Size target, for upload forms with a limit.
            Text(stringResource(R.string.doc_share_pdf_keep_under), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = maxBytes == null, onClick = { maxBytes = null }, label = { Text(stringResource(R.string.doc_share_pdf_no_limit)) })
                (PdfShare.SIZE_TARGETS + ViewerShareEngine.SMALL_TARGET).distinct().sorted().forEach { target ->
                    FilterChip(selected = maxBytes == target, onClick = { maxBytes = target }, label = { Text(Formatter.formatShortFileSize(context, target)) })
                }
            }
            val smallest = estimates?.get(PdfQuality.entries.last())
            if (maxBytes != null && smallest != null && smallest > maxBytes!!) {
                Text(
                    stringResource(R.string.doc_share_pdf_will_shrink, Formatter.formatShortFileSize(context, maxBytes!!)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MainButton(
                    onClick = { onShare(selected, quality, maxBytes); onDismiss() },
                    enabled = !busy && selected.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.doc_share_pdf))
                }
                if (onSave != null) {
                    OutlinedButton(
                        onClick = { onSave(selected, quality, maxBytes); onDismiss() },
                        enabled = !busy && selected.isNotEmpty(),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.doc_save_to_device))
                    }
                }
            }
        }
    }
}

/** A stack of pages for the file about to be sent: [top] is the first page, two plain sheets sit behind it. Fixed size. */
@Composable
internal fun PageStack(pages: Int, modifier: Modifier = Modifier, top: @Composable BoxScope.() -> Unit) {
    Box(modifier.requiredSize(width = 64.dp, height = 84.dp)) {
        val behind = (pages - 1).coerceIn(0, 2)
        for (layer in behind downTo 1) {
            Box(
                Modifier.align(Alignment.TopStart).offset(x = (layer * 4).dp, y = (layer * 4).dp)
                    .requiredSize(width = 56.dp, height = 76.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
            )
        }
        Box(
            Modifier.align(Alignment.TopStart).requiredSize(width = 56.dp, height = 76.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
            content = top
        )
    }
}

/** "Share as: Invoice.pdf (1.2 MB)" beside the page stack; the name keeps its extension when long (FileNameText). */
@Composable
internal fun ShareAsHeader(fileName: String, bytes: Long?, pages: Int, top: @Composable BoxScope.() -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PageStack(pages, top = top)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.share_as), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (fileName.isNotBlank()) FileNameText(fileName, maxLines = 2)
            Text(
                if (bytes == null) stringResource(R.string.doc_share_pdf_estimating) else "(${Formatter.formatShortFileSize(context, bytes)})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Delight 1: "Large for chat apps. Make it smaller (about 3 MB)?" with the choice to carry on with the original. */
@Composable
internal fun LargeFileNotice(onShrink: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("share-large-notice")
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.share_large_notice, Formatter.formatShortFileSize(LocalContext.current, ViewerShareEngine.SMALL_TARGET)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            TextButton(
                onClick = onShrink, modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
            ) { Text(stringResource(R.string.share_make_smaller)) }
        }
    }
}

/** The one-time tip (H18): shown the first time the sheet opens after the welcome, then never again. */
@Composable
internal fun ShareFirstTimeTip() {
    val context = LocalContext.current
    val due = remember { FirstRunHints.isDue(context, FirstRunHints.SHARE_SHEET) }
    LaunchedEffect(due) { if (due) FirstRunHints.markSeen(context, FirstRunHints.SHARE_SHEET) }
    if (due) {
        Text(
            stringResource(R.string.share_tip),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}
