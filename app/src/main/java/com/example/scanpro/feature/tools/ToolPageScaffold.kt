package com.example.scanpro.feature.tools

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.testTag
import com.example.scanpro.R
import com.example.scanpro.data.RecentPdf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen

/**
 * Tools that open on a page of their own (W4-B, U34): tapping the tile shows the tool's name, what it does in one line,
 * the file step (the "Choose a file" list, drawn in the page) and the button that names the job, with no introduction
 * dialog and no system picker in front of it. The options page that follows a chosen file wears the same header.
 * Every tool that starts from a PDF is here; the ones that start from pictures, an Office file or the camera (Images to
 * PDF, Convert to PDF, Office to PDF, Make a QR code and the image tools of the Images tab) keep their own first step.
 * (A tile that stands for two tools still opens its short chooser first; the tool picked then opens its page.)
 */
internal val PAGE_TOOL_IDS: Set<String> = linkedSetOf(
    "compress", "merge", "split", "protect", "page_numbers", STAMP_WATERMARK_ID,
    // Pages
    "organize", "delete_pages", "rotate", "extract", "blank_pages", "nup", "crop_pdf", "add_scan", "bookmarks",
    // Edit
    "edit_pdf", "sign", "annotate", "fill", "fill_scan", "header_footer", "redact", "redact_box",
    // Improve and convert
    "ocr", "straighten", "greyscale", "invert_pdf", "flatten", "repair", "pdf2img", "pdf2text", "pdf2excel",
    "extract_images", "pdfa", "translate",
    // Several files, protection and information
    "compare", "batch", "unlock", "pdf_info", "sanitise"
)

/** How many files the first page needs ticked before its button works, for a tool that takes several: Merge two, the others one. */
internal fun minFilesFor(toolId: String): Int = if (toolId == "merge") 2 else 1

/** Whether [toolId] starts on a tool page rather than with the introduction dialog and the picker. */
internal fun usesToolPage(toolId: String): Boolean = toolId in PAGE_TOOL_IDS

/** What a tool page's header says under the tool's name. */
internal class ToolPageHeader(val description: String)

/** Set around the pages of the tools in [PAGE_TOOL_IDS]; [ToolPage] draws the description when it is set. */
internal val LocalToolPageHeader = staticCompositionLocalOf<ToolPageHeader?> { null }

/** Provides the header of [toolId]'s pages (its one-line description) to everything inside; nothing for other tools. */
@Composable
internal fun ProvideToolPageHeader(toolId: String?, outputName: ToolOutputNamePreview? = null, content: @Composable () -> Unit) {
    val res = toolId?.takeIf(::usesToolPage)?.let { TOOL_DESCRIPTIONS[it] }
    val header = res?.let { ToolPageHeader(stringResource(it)) }
    CompositionLocalProvider(LocalToolPageHeader provides header, LocalToolOutputName provides outputName, content = content)
}

/** T22: what the tool's result will be called ("Invoice compressed.pdf"); [onRename] takes a typed name without ".pdf". */
internal class ToolOutputNamePreview(val name: String, val onRename: (String) -> Unit)

/** Set by the tools screen while a tool with one PDF result has its file; [ToolPage] shows "Will be saved as" above its button. */
internal val LocalToolOutputName = compositionLocalOf<ToolOutputNamePreview?> { null }

/**
 * Set by the tools screen when the open tool has a first page where another file can be chosen: it makes closing the tool
 * lead there. Null for a file handed over by the document page or the viewer, where closing goes back to that screen.
 */
internal val LocalReturnToFileStep = compositionLocalOf<(() -> Unit)?> { null }

/** [PickedFileRow]'s Change: to the tool's first page for another file, asking first when something was set up ([ToolPage] provides it). */
internal val LocalChangeFile = compositionLocalOf<(() -> Unit)?> { null }

/** The line under a tool page's title: at most three lines, so a large font or a long translation cannot push the page away. */
@Composable
internal fun ToolPageDescription(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).testTag("tool-page-description")
    )
}

/** The job the page's button names before a file is chosen: the same words the options page's button carries. */
@Composable
internal fun startActionLabel(toolId: String): String = stringResource(startActionLabelRes(toolId))

internal fun startActionLabelRes(toolId: String): Int = when (toolId) {
    "compress" -> R.string.tools_compress_pdf
    "split" -> R.string.tools_split_pdf
    "protect" -> R.string.tools_protect_pdf
    "page_numbers" -> R.string.tools_page_numbers_action
    "merge" -> R.string.tools_card_merge
    "organize" -> R.string.tools_card_organize
    "delete_pages" -> R.string.tools_card_delete_pages
    "rotate" -> R.string.tools_card_rotate
    "extract" -> R.string.tools_card_extract
    "blank_pages" -> R.string.tools_card_blank_pages
    "nup" -> R.string.tools_nup_action
    "crop_pdf" -> R.string.tools_crop_pdf_action
    "add_scan" -> R.string.tools_card_add_scan
    "bookmarks" -> R.string.tools_card_bookmarks
    "edit_pdf" -> R.string.tools_card_edit_pdf
    "sign" -> R.string.tools_card_sign
    "annotate" -> R.string.tools_card_annotate
    "fill" -> R.string.tools_card_fill
    STAMP_WATERMARK_ID -> R.string.tools_card_stamp_watermark
    "fill_scan" -> R.string.tools_card_fill_scan
    "header_footer" -> R.string.tools_card_header_footer
    "redact" -> R.string.tools_card_redact
    "redact_box" -> R.string.tools_card_redact_box
    "ocr" -> R.string.tools_card_ocr
    "straighten" -> R.string.tools_card_straighten
    "greyscale" -> R.string.tools_grey_confirm_action
    "invert_pdf" -> R.string.tools_invert_confirm_action
    "flatten" -> R.string.tools_card_flatten
    "repair" -> R.string.tools_card_repair
    "pdf2img" -> R.string.tools_card_pdf2img
    "pdf2text" -> R.string.r6_tool_page_action_convert
    "pdf2excel" -> R.string.tools_pdf2text_action_excel
    "extract_images" -> R.string.tools_card_extract_images
    "pdfa" -> R.string.tools_card_pdfa
    TRANSLATE_ID -> R.string.tools_card_translate
    "compare" -> R.string.tools_card_compare
    "batch" -> R.string.tools_card_batch
    "unlock" -> R.string.r6_tool_page_action_unlock
    "pdf_info" -> R.string.r6_tool_page_action_info
    "sanitise" -> R.string.tools_card_sanitise
    else -> R.string.tools_card_merge
}

/**
 * T13: the action button's plural for tools whose output has a count, in the tile's own verb ("Rotate 3 pages",
 * "Straighten 2 pages"); null for a tool whose button names the job alone ("Compress PDF"). Pure, so it can be tested.
 */
internal fun toolActionPluralRes(toolId: String): Int? = when (toolId) {
    "rotate" -> R.plurals.r7_act_rotate
    "delete_pages" -> R.plurals.tools_delete_pages_action
    "extract" -> R.plurals.r7_act_extract
    "ocr" -> R.plurals.r7_act_ocr
    "straighten" -> R.plurals.r7_act_straighten
    "extract_images" -> R.plurals.r7_act_ximg
    "pdf2img" -> R.plurals.cvt_pdf2img_action
    else -> null
}

/** The label for [toolId]'s action button: the tile's verb with [count] outputs when it counts, else the verb alone. */
@Composable
internal fun toolActionLabel(toolId: String, count: Int?): String {
    val plural = toolActionPluralRes(toolId)
    return if (plural != null && count != null && count > 0) pluralStringResource(plural, count, count) else startActionLabel(toolId)
}

/**
 * The first page of a tool in [PAGE_TOOL_IDS]: header, the file step and the sticky button. One file: tapping a recent
 * file goes on to the options at once, and the button is Browse files (F788; it was the tool's name, always grey). Several
 * files (Merge, Compare, Batch): tick them, then the button, "Use 3 files", goes on (Merge needs two).
 */
@Composable
internal fun ToolStartPage(
    tool: PdfToolCard,
    kind: PickKind,
    files: List<PickFile>,
    onBrowse: () -> Unit,
    onUse: (List<PickFile>) -> Unit,
    onRemoveRecent: (RecentPdf) -> Unit,
    onClearRecent: () -> Unit,
    onClose: () -> Unit,
    /** Said inside the page, which is a window over the screen's snackbar: a recent file that is gone, for one. */
    notice: String? = null,
    /** The screen's snackbars, shown at the top of this page: "Left without saving", with Undo. */
    snackbar: SnackbarHostState? = null,
    windowed: Boolean = true
) {
    val several = kind == PickKind.SEVERAL
    val minFiles = minFilesFor(tool.id)
    var chosen by remember { mutableStateOf(emptyList<PickFile>()) }
    val ready = several && chosen.size >= minFiles
    // The start page has no file yet, so no "Will be saved as" line.
    ProvideToolPageHeader(tool.id, outputName = null) {
        ToolPage(
            title = stringResource(tool.title),
            onClose = onClose,
            actionLabel = if (several && chosen.isNotEmpty() && tool.id == "merge") pluralStringResource(R.plurals.tools_pick_merge_count, chosen.size, chosen.size)
            else if (several && chosen.isNotEmpty()) pluralStringResource(R.plurals.tools_pick_use_count, chosen.size, chosen.size)
            else if (several) startActionLabel(tool.id)
            else stringResource(R.string.tools_pick_browse),
            actionIcon = if (several) null else Icons.Rounded.FolderOpen,
            onAction = { if (several) onUse(chosen) else onBrowse() },
            // One file: a tap on it goes on, so a button for it would stay grey for ever; the button opens the phone's files.
            actionEnabled = ready || !several,
            actionSupport = if (several && !ready) stringResource(if (minFiles > 1) R.string.tools_merge_need_two else R.string.r5_tool_page_choose_first) else null,
            actionSupportIsHint = true,
            demoToolId = tool.id,
            windowed = windowed
        ) {
            if (snackbar != null) SnackbarHost(snackbar)
            if (!notice.isNullOrBlank()) {
                Text(
                    notice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().testTag("tool-page-notice").semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            ToolSection(stringResource(R.string.tools_pick_title)) {
                ToolPickSheetContent(
                    files = files,
                    several = several,
                    maxPick = pickLimitFor(tool.id),
                    onBrowse = onBrowse,
                    onUse = onUse,
                    onRemoveRecent = onRemoveRecent,
                    onClearRecent = onClearRecent,
                    inline = true,
                    orderMatters = tool.id == "merge",
                    browse = if (several) PickBrowse.SECOND else PickBrowse.NONE,
                    onTickedChange = { chosen = it }
                )
                if (files.isEmpty()) ToolHint(stringResource(R.string.r5_tool_page_no_recent))
            }
        }
    }
}

/**
 * The files chosen on [id]'s first page: those that can still be read ([readable] drops a gone one from Recent with its
 * message). With one, the page closes, so the Tools screen's messages and progress show for the damaged-file and busy
 * cases (M4, round 5); with none it stays and the message is said inside it ([PdfToolsUiState.showOnStartPage]).
 */
internal suspend fun chooseOnStartPage(
    ui: PdfToolsUiState,
    id: String,
    chosen: List<PickFile>,
    readable: suspend (Uri) -> Boolean
): List<PickFile> {
    ui.toolPageNotice = null
    val usable = chosen.filter { readable(it.uri) }
    if (usable.isNotEmpty() && ui.toolPageId == id) ui.startPageDone(id)
    return usable
}
