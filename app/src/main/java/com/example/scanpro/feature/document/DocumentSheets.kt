package com.example.scanpro.feature.document

import com.example.scanpro.feature.tools.choiceHintColour
import com.example.scanpro.feature.tools.CardRows
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.THUMBNAIL_SMALL
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.feature.tools.ChoiceOption
import com.example.scanpro.feature.tools.ChoiceOptionCard
import com.example.scanpro.feature.tools.ChoiceSurface
import com.example.scanpro.feature.tools.PageSizeCards
import com.example.scanpro.feature.tools.PageSizeOption
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanMode
import java.text.DateFormat
import java.util.Date
import com.example.scanpro.core.designsystem.MainButton

// R3-a: the document screen's sheets (S1 export, S2 page tiles, S13 PDF settings, S9 merge). Each *Content is the sheet
// without its window so UI-3 layout tests can render it at 360 x 640.

const val EXPORT_CARD_SHARE_TAG = "export_card_share"
const val EXPORT_CARD_SAVE_TAG = "export_card_save"
const val EXPORT_CARD_IMAGES_TAG = "export_card_images"
const val EXPORT_CARD_MORE_TAG = "export_card_more"
const val EXPORT_CONFIRM_TAG = "export_confirm"
const val MERGE_CONFIRM_TAG = "merge_confirm"
const val MERGE_AT_START_TAG = "merge_at_start"
const val MERGE_AT_END_TAG = "merge_at_end"
const val MERGE_RESULT_TAG = "merge_result"

/** A big tappable card: icon, a title of up to two lines, and a short line saying what happens. At least 72 dp tall. */
@Composable
internal fun BigCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    chevron: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, TileTone.Indigo, size = 44.dp, corner = 12.dp, iconSize = 22.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            if (chevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Where the export sheet is: the four cards, one "Preview and send" step, or the rarer formats. */
internal enum class ExportStep { MAIN, SHARE, SAVE, IMAGES, MORE }

@Composable
private fun StepHeader(title: String, onBack: (() -> Unit)?, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
        }
        Text(
            title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = if (onBack == null) 4.dp else 0.dp).semantics { heading() }
        )
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) }
    }
}

/** The export actions the sheet can start. Every one closes the sheet first (the caller wraps them). */
internal class ExportActions(
    val sharePdf: () -> Unit,
    val savePdf: () -> Unit,
    val shareImages: () -> Unit,
    val choosePages: () -> Unit,
    val protectedPdf: () -> Unit,
    val longImage: () -> Unit,
    val idCopy: () -> Unit,
    val print: () -> Unit,
    val word: () -> Unit,
    val excel: () -> Unit,
    val drive: () -> Unit,
    val backup: () -> Unit
)

/**
 * S1: four big cards (Share PDF, Save to device, Send as images, More formats). The first three open one "Preview and
 * send" step: the first page, page count, size and the file name, then a single confirm button. The rarer formats are
 * listed under More; nothing was dropped.
 */
@Composable
internal fun ExportSheetContent(
    pdfName: String,
    pageCount: Int,
    sizeBytes: Long,
    firstPagePath: String?,
    firstPageVersion: Any?,
    pdfHint: String,
    enabled: Boolean,
    hasText: Boolean,
    actions: ExportActions,
    onClose: () -> Unit,
    initialStep: ExportStep = ExportStep.MAIN
) {
    var step by rememberSaveable { mutableStateOf(initialStep) }
    if (step != ExportStep.MAIN) BackHandler { step = ExportStep.MAIN }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        when (step) {
            ExportStep.MAIN -> {
                StepHeader(stringResource(R.string.doc_export_title, pdfName.removeSuffix(".pdf")), null, onClose)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigCard(Icons.Default.PictureAsPdf, stringResource(R.string.doc_share_pdf), pdfHint, enabled, { step = ExportStep.SHARE }, Modifier.testTag(EXPORT_CARD_SHARE_TAG), chevron = true)
                    BigCard(Icons.Default.Save, stringResource(R.string.doc_save_pdf), stringResource(R.string.doc_save_to_device_hint), enabled, { step = ExportStep.SAVE }, Modifier.testTag(EXPORT_CARD_SAVE_TAG), chevron = true)
                    BigCard(Icons.Default.Image, stringResource(R.string.doc_share_as_images), stringResource(R.string.doc_share_as_images_hint), enabled, { step = ExportStep.IMAGES }, Modifier.testTag(EXPORT_CARD_IMAGES_TAG), chevron = true)
                    BigCard(Icons.Default.MoreHoriz, stringResource(R.string.doc_export_more_formats), stringResource(R.string.doc_export_more_formats_hint), enabled, { step = ExportStep.MORE }, Modifier.testTag(EXPORT_CARD_MORE_TAG), chevron = true)
                }
            }
            ExportStep.MORE -> {
                StepHeader(stringResource(R.string.doc_export_more_formats), { step = ExportStep.MAIN }, onClose)
                ExportRow(Icons.Default.Tune, stringResource(R.string.doc_share_pdf_options), null, enabled, actions.choosePages)
                ExportRow(Icons.Default.Lock, stringResource(R.string.doc_protected_pdf), stringResource(R.string.doc_protected_pdf_hint), enabled, actions.protectedPdf)
                ExportRow(Icons.Default.ViewDay, stringResource(R.string.doc_long_image), stringResource(R.string.doc_long_image_hint), enabled, actions.longImage)
                ExportRow(Icons.Default.Badge, stringResource(R.string.doc_id_copy_sheet), stringResource(R.string.doc_id_copy_sheet_hint), enabled, actions.idCopy)
                ExportRow(Icons.Default.Print, stringResource(R.string.doc_print), stringResource(R.string.doc_print_hint), enabled, actions.print)
                ExportRow(Icons.Default.Description, stringResource(R.string.doc_word_docx), stringResource(R.string.doc_word_docx_hint), enabled && hasText, actions.word)
                ExportRow(Icons.Default.TableChart, stringResource(R.string.doc_excel_xlsx), stringResource(R.string.doc_excel_xlsx_hint), enabled && hasText, actions.excel)
                ExportRow(Icons.Default.AddToDrive, stringResource(R.string.doc_save_to_drive), stringResource(R.string.doc_save_to_google_drive_hint), enabled, actions.drive)
                ExportRow(Icons.Default.Backup, stringResource(R.string.doc_encrypted_backup), stringResource(R.string.doc_encrypted_backup_hint), enabled, actions.backup)
            }
            else -> {
                StepHeader(stringResource(R.string.doc_preview_send_title), { step = ExportStep.MAIN }, onClose)
                val context = LocalContext.current
                val images = step == ExportStep.IMAGES
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PageThumbnail(
                        firstPagePath,
                        Modifier.width(96.dp).aspectRatio(210f / 297f).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)).testTag("export_preview_page"),
                        THUMBNAIL_SMALL, version = firstPageVersion, shape = RoundedCornerShape(8.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (images) {
                            FileNameText(pdfName.removeSuffix(".pdf"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(pluralStringResource(R.plurals.doc_images_count, pageCount, pageCount), style = MaterialTheme.typography.bodyMedium)
                        } else {
                            FileNameText(pdfName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                pluralStringResource(R.plurals.doc_page_count, pageCount, pageCount) + " \u00B7 " + Formatter.formatShortFileSize(context, sizeBytes),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(pdfHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                val (icon, label, go) = when (step) {
                    ExportStep.SAVE -> Triple(Icons.Default.Save, stringResource(R.string.doc_save_pdf), actions.savePdf)
                    ExportStep.IMAGES -> Triple(Icons.Default.Image, stringResource(R.string.doc_share_as_images), actions.shareImages)
                    else -> Triple(Icons.Default.Share, stringResource(R.string.doc_share_pdf), actions.sharePdf)
                }
                MainButton(onClick = go, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag(EXPORT_CONFIRM_TAG)) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(label, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** One of the six big tiles at the top of the page options sheet (S2). */
internal class PageTile(val icon: ImageVector, val label: String, val enabled: Boolean, val onClick: () -> Unit)

/** The six tiles in rows of three (two when text is large), each at least 72 dp tall with a label of up to two lines. */
@Composable
internal fun PageTileGrid(tiles: List<PageTile>, modifier: Modifier = Modifier) {
    val perRow = if (LocalDensity.current.fontScale > 1.15f) 2 else 3
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 72.dp)
                            .alpha(if (tile.enabled) 1f else 0.38f)
                            .clickable(enabled = tile.enabled, role = Role.Button, onClick = tile.onClick)
                    ) {
                        Column(Modifier.padding(horizontal = 6.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(tile.icon, contentDescription = null, modifier = Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(4.dp))
                            Text(tile.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A section title in the page options sheet ("Look", "Mark up", "Page", "Delete"). */
@Composable
internal fun SheetSection(title: String) {
    Text(
        title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp).semantics { heading() }
    )
}

/** The mode's page shape for its thumbnail: a receipt is tall and thin, a whiteboard and an ID card wide, a book two pages. */
private fun modeRatio(mode: ScanMode) = when (mode) {
    ScanMode.RECEIPT -> 0.42f
    ScanMode.WHITEBOARD -> 1.4f
    ScanMode.ID_CARD -> 1.58f
    ScanMode.BOOK -> 1.3f
    else -> 210f / 297f
}

/**
 * S13: PDF settings as cards. Quality shows its size per page, page size shows the paper's shape and dimensions, and each
 * document mode shows a thumbnail of its page shape (the SharePdfSheet card pattern).
 */
@Composable
internal fun PdfSettingsContent(
    quality: PdfQuality,
    pageSize: PdfPageSize,
    mode: ScanMode,
    searchable: Boolean,
    pageNumbers: Boolean,
    busy: Boolean,
    onQuality: (PdfQuality) -> Unit,
    onPageSize: (PdfPageSize) -> Unit,
    onMode: (ScanMode) -> Unit,
    onSearchable: (Boolean) -> Unit,
    onPageNumbers: (Boolean) -> Unit,
    onShare: () -> Unit
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        Text(stringResource(R.string.doc_tab_pdf_settings), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        SubHeader(stringResource(R.string.doc_quality))
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PdfQuality.entries.forEach { q ->
                val example = stringResource(
                    when (q) {
                        PdfQuality.HIGH -> R.string.settings_example_quality_high
                        PdfQuality.BALANCED -> R.string.settings_example_quality_balanced
                        PdfQuality.SMALL -> R.string.settings_example_quality_small
                    }
                )
                ChoiceOptionCard(ChoiceOption(q, stringResource(q.labelRes), example, enabled = !busy), quality == q, onQuality)
            }
        }
        SubHeader(stringResource(R.string.doc_page_size))
        PageSizeCards(
            listOf(
                PageSizeOption(PdfPageSize.AUTO, stringResource(PdfPageSize.AUTO.labelRes), note = stringResource(R.string.choice_page_fits_page)),
                PageSizeOption(PdfPageSize.A4, stringResource(PdfPageSize.A4.labelRes), 210, 297),
                PageSizeOption(PdfPageSize.LETTER, stringResource(PdfPageSize.LETTER.labelRes), 216, 279),
                PageSizeOption(PdfPageSize.LEGAL, stringResource(PdfPageSize.LEGAL.labelRes), 216, 356)
            ),
            pageSize, { if (!busy) onPageSize(it) }
        )
        SubHeader(stringResource(R.string.doc_document_mode))
        val modes = ScanMode.entries.filter { it != ScanMode.TEXT }
        CardRows(modes, if (LocalDensity.current.fontScale > 1.15f) 2 else 3, { stringResource(it.labelRes) }, cardPadding = 8.dp) { m, cell ->
            val on = mode == m
            ChoiceSurface(on, !busy, { onMode(m) }, cell) {
                Column(Modifier.padding(8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .height(if (modeRatio(m) > 1f) 32.dp else 44.dp)
                                .aspectRatio(modeRatio(m))
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(BorderStroke(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline), RoundedCornerShape(3.dp))
                        ) {
                            if (m == ScanMode.BOOK) Box(Modifier.align(Alignment.Center).fillMaxHeight().width(1.dp).background(MaterialTheme.colorScheme.outline))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(m.labelRes), style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        ToggleRow(stringResource(R.string.doc_searchable_pdf), stringResource(R.string.doc_searchable_pdf_hint), searchable, !busy, onSearchable)
        ToggleRow(stringResource(R.string.doc_page_numbers), stringResource(R.string.doc_page_numbers_hint), pageNumbers, !busy, onPageNumbers)
        MainButton(onClick = onShare, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.doc_share_pdf))
        }
    }
}

/** The merge picker's list is not lazy, so it shows at most this many documents: the newest ones, or those the typed text matches. */
private const val MERGE_NEWEST_SHOWN = 12
private const val MERGE_MATCHES_SHOWN = 50

/**
 * The rows of the merge picker, from [others] (newest first) and the typed [query]. The picked document stays, at the
 * top, when it matches but would be cut off.
 */
internal fun mergeCandidates(others: List<DocumentSummary>, query: String, pickedId: String?): List<DocumentSummary> {
    val matches = if (query.isBlank()) others else others.filter { it.title.contains(query, ignoreCase = true) }
    val shown = matches.take(if (query.isBlank()) MERGE_NEWEST_SHOWN else MERGE_MATCHES_SHOWN)
    val picked = matches.firstOrNull { it.id == pickedId }
    return if (picked == null || picked in shown) shown else listOf(picked) + shown
}

/**
 * S9: the merge-into sheet. Cover-card rows (thumbnail, a name of up to two lines, "N pages · date"), then "Result: 5
 * pages = 3 + 2", Add at start or end, and one Merge button. There is no Cancel: the X and swiping down leave.
 */
@Composable
internal fun MergeSheetContent(
    currentPages: Int,
    candidates: List<DocumentSummary>,
    query: String,
    onQuery: (String) -> Unit,
    selectedId: String?,
    onSelect: (String) -> Unit,
    atStart: Boolean,
    onAtStart: (Boolean) -> Unit,
    busy: Boolean,
    onMerge: () -> Unit,
    onClose: () -> Unit
) {
    val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val selected = candidates.firstOrNull { it.id == selectedId }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
        StepHeader(stringResource(R.string.doc_merge_with_another), null, onClose)
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            label = { Text(stringResource(R.string.doc_search_documents)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        if (candidates.isEmpty()) {
            Text(stringResource(R.string.doc_no_documents_match), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f, fill = false).heightIn(max = 260.dp).verticalScroll(rememberScrollState()).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            candidates.forEach { other ->
                ChoiceSurface(other.id == selectedId, true, { onSelect(other.id) }, Modifier.fillMaxWidth().testTag("merge_candidate")) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        PageThumbnail(other.coverPath, Modifier.width(48.dp).aspectRatio(210f / 297f), THUMBNAIL_SMALL, version = other.updatedAt, shape = RoundedCornerShape(6.dp))
                        Column(Modifier.weight(1f)) {
                            FileNameText(other.title, tooltip = false)
                            Text(
                                pluralStringResource(R.plurals.doc_page_count, other.pageCount, other.pageCount) + " \u00B7 " + dates.format(Date(other.updatedAt)),
                                style = MaterialTheme.typography.bodySmall, color = choiceHintColour(other.id == selectedId)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (selected != null) {
            val total = currentPages + selected.pageCount
            val (first, second) = if (atStart) selected.pageCount to currentPages else currentPages to selected.pageCount
            Text(
                pluralStringResource(R.plurals.doc_merge_result, total, total, first, second),
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag(MERGE_RESULT_TAG)
            )
            Spacer(Modifier.height(8.dp))
        }
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val atEndLabel = stringResource(R.string.doc_merge_at_end)
            val atStartLabel = stringResource(R.string.doc_merge_at_start)
            if (LocalDensity.current.fontScale > 1.15f) {
                ChoiceOptionCard(ChoiceOption(false, atEndLabel), !atStart, onAtStart, Modifier.testTag(MERGE_AT_END_TAG))
                ChoiceOptionCard(ChoiceOption(true, atStartLabel), atStart, onAtStart, Modifier.testTag(MERGE_AT_START_TAG))
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceOptionCard(ChoiceOption(false, atEndLabel), !atStart, onAtStart, Modifier.weight(1f).fillMaxHeight().testTag(MERGE_AT_END_TAG))
                    ChoiceOptionCard(ChoiceOption(true, atStartLabel), atStart, onAtStart, Modifier.weight(1f).fillMaxHeight().testTag(MERGE_AT_START_TAG))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        MainButton(onClick = onMerge, enabled = selected != null && !busy, modifier = Modifier.fillMaxWidth().testTag(MERGE_CONFIRM_TAG)) {
            Text(stringResource(R.string.doc_merge))
        }
    }
}
