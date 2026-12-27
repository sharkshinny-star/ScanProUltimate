package com.example.scanpro.feature.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.scenes.ToolBeforeAfter
import com.example.scanpro.core.designsystem.scenes.hasBeforeAfter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.data.prefs.ToolUiPrefs

/** The question under each group's name. */
internal val CHOOSER_QUESTIONS: Map<String, Int> = mapOf(
    REDACT_TILE.id to R.string.chooser_q_redact,
    FILL_TILE.id to R.string.chooser_q_fill,
    PDF_TO_IMAGES_TILE.id to R.string.chooser_q_pdf2img,
    HEADERS_TILE.id to R.string.chooser_q_headers,
    COLOURS_TILE.id to R.string.chooser_q_colours,
    INFO_TILE.id to R.string.chooser_q_info
)

/** One line on what each option does; its picture is [ToolBeforeAfter]. */
internal val CHOOSER_OPTIONS: Map<String, Int> = mapOf(
    "redact" to R.string.chooser_ex_redact,
    "redact_box" to R.string.chooser_ex_redact_box,
    "fill" to R.string.chooser_ex_fill,
    "fill_scan" to R.string.chooser_ex_fill_scan,
    "pdf2img" to R.string.chooser_ex_pdf2img,
    "extract_images" to R.string.chooser_ex_extract_images,
    "page_numbers" to R.string.chooser_ex_page_numbers,
    "header_footer" to R.string.chooser_ex_header_footer,
    "greyscale" to R.string.chooser_ex_greyscale,
    "invert_pdf" to R.string.chooser_ex_invert_pdf,
    "pdf_info" to R.string.chooser_ex_pdf_info,
    "sanitise" to R.string.chooser_ex_sanitise
)

private fun lastKey(tileId: String) = "chooser_last_$tileId"

/**
 * The sheet a grouped tile opens: the group's name, a short question, and one large card per tool. Every card has the
 * same kind of picture (a page before the tool, an arrow, the page after it), its name and one line on
 * what it does. No Cancel: swipe down, Back or a tap outside closes it. The option picked last time carries a "Last used" badge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolChooser(tile: PdfToolCard, onPick: (PdfToolCard) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val tools = chooserTools(tile.id)
    val lastUsed = remember(tile.id) { ToolUiPrefs(context).getString(lastKey(tile.id), null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("chooser-sheet")
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(tile.title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                CHOOSER_QUESTIONS[tile.id]?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            tools.forEach { tool ->
                ChooserCard(tool, last = tool.id == lastUsed) {
                    ToolUiPrefs(context).putString(lastKey(tile.id), tool.id)
                    onPick(tool)
                }
            }
        }
    }
}

@Composable
internal fun ChooserCard(tool: PdfToolCard, last: Boolean, onClick: () -> Unit) {
    val name = stringResource(tool.title)
    val example = CHOOSER_OPTIONS[tool.id]?.let { stringResource(it) }
    val lastLabel = stringResource(R.string.chooser_last_used)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .testTag("chooser-${tool.id}")
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClickLabel = name, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(name, example, lastLabel.takeIf { last }).joinToString(". ")
            }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasBeforeAfter(tool.id)) ToolBeforeAfter(tool.id)
                else IconTile(tool.icon, tool.tone, size = 48.dp, corner = 14.dp, iconSize = 26.dp)
                Spacer(Modifier.weight(1f))
                if (last) {
                    Text(
                        lastLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .testTag("chooser-last-${tool.id}")
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // One line, not two: what the tool does and its example said the same thing twice (the owner's report).
            if (example != null) {
                Text(example, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
