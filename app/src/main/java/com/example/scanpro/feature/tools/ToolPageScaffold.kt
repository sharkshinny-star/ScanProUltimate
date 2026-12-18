package com.example.scanpro.feature.tools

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

/**
 * Tools that open on a page of their own (W4-B, U34): tapping the tile shows the tool's name, what it does in one line,
 * the file step (the "Choose a file" list, drawn in the page) and the button that names the job, with no chooser or
 * introduction dialog and no system picker in front of it. The options page that follows a chosen file wears the same
 * header. Tools are moved here one at a time; the others keep their old start (introduction, then picker).
 */
internal val PAGE_TOOL_IDS: Set<String> = linkedSetOf("compress", "merge", "split", "protect", "page_numbers", "watermark")

/** Whether [toolId] starts on a tool page rather than with the introduction dialog and the picker. */
internal fun usesToolPage(toolId: String): Boolean = toolId in PAGE_TOOL_IDS

/** What a tool page's header says under the tool's name. */
internal class ToolPageHeader(val description: String)

/** Set around the pages of the tools in [PAGE_TOOL_IDS]; [ToolPage] draws the description when it is set. */
internal val LocalToolPageHeader = staticCompositionLocalOf<ToolPageHeader?> { null }

/** Provides the header of [toolId]'s pages (its one-line description) to everything inside; nothing for other tools. */
@Composable
internal fun ProvideToolPageHeader(toolId: String?, content: @Composable () -> Unit) {
    val res = toolId?.takeIf(::usesToolPage)?.let { TOOL_DESCRIPTIONS[it] }
    val header = res?.let { ToolPageHeader(stringResource(it)) }
    CompositionLocalProvider(LocalToolPageHeader provides header, content = content)
}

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
private fun startActionLabel(toolId: String): String = stringResource(
    when (toolId) {
        "compress" -> R.string.tools_compress_pdf
        "split" -> R.string.tools_split_pdf
        "protect" -> R.string.tools_protect_pdf
        "page_numbers" -> R.string.tools_page_numbers_action
        "watermark" -> R.string.tools_card_watermark
        else -> R.string.tools_card_merge
    }
)

/**
 * The first page of a tool in [PAGE_TOOL_IDS]: header, the file step and the sticky button. One file: tapping a recent
 * file (or Browse files) goes on to the options at once and the button, disabled, says what the tool will do. Several
 * files (Merge): tick them, then the button, "Use 3 files", goes on to arranging them.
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
    windowed: Boolean = true
) {
    val several = kind == PickKind.SEVERAL
    var chosen by remember { mutableStateOf(emptyList<PickFile>()) }
    val ready = several && chosen.size >= 2
    ProvideToolPageHeader(tool.id) {
        ToolPage(
            title = stringResource(tool.title),
            onClose = onClose,
            actionLabel = if (several && chosen.isNotEmpty()) pluralStringResource(R.plurals.tools_pick_use_count, chosen.size, chosen.size)
            else startActionLabel(tool.id),
            onAction = { onUse(chosen) },
            actionEnabled = ready,
            actionSupport = stringResource(if (several) R.string.tools_merge_need_two else R.string.r5_tool_page_choose_first).takeIf { !ready },
            actionSupportIsHint = true,
            demoToolId = tool.id,
            windowed = windowed
        ) {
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
