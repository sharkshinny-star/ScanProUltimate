package com.example.scanpro.feature.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import com.example.scanpro.core.designsystem.IconTile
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.HighlightAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.PhotoSizeSelectSmall
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.CleaningServices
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
import androidx.compose.ui.graphics.vector.ImageVector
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

/** What a chooser says about one option: an example line, and a small "from, to" picture of what the tool does. */
internal class ChooserOption(@StringRes val example: Int, val from: ImageVector, val to: ImageVector)

/** The question under each group's name. */
internal val CHOOSER_QUESTIONS: Map<String, Int> = mapOf(
    REDACT_TILE.id to R.string.chooser_q_redact,
    FILL_TILE.id to R.string.chooser_q_fill,
    PDF_TO_IMAGES_TILE.id to R.string.chooser_q_pdf2img,
    HEADERS_TILE.id to R.string.chooser_q_headers,
    COLOURS_TILE.id to R.string.chooser_q_colours,
    INFO_TILE.id to R.string.chooser_q_info,
    IMAGE_SIZE_TILE.id to R.string.chooser_q_image
)

internal val CHOOSER_OPTIONS: Map<String, ChooserOption> = mapOf(
    "redact" to ChooserOption(R.string.chooser_ex_redact, Icons.Default.TextFields, Icons.Default.VisibilityOff),
    "redact_box" to ChooserOption(R.string.chooser_ex_redact_box, Icons.Default.HighlightAlt, Icons.Default.VisibilityOff),
    "fill" to ChooserOption(R.string.chooser_ex_fill, Icons.Default.Description, Icons.Default.EditNote),
    "fill_scan" to ChooserOption(R.string.chooser_ex_fill_scan, Icons.Default.DocumentScanner, Icons.Default.EditNote),
    "pdf2img" to ChooserOption(R.string.chooser_ex_pdf2img, Icons.Default.Description, Icons.Default.Image),
    "extract_images" to ChooserOption(R.string.chooser_ex_extract_images, Icons.Default.Description, Icons.Default.Collections),
    "page_numbers" to ChooserOption(R.string.chooser_ex_page_numbers, Icons.Default.Description, Icons.Default.FormatListNumbered),
    "header_footer" to ChooserOption(R.string.chooser_ex_header_footer, Icons.Default.Description, Icons.Default.VerticalAlignTop),
    "greyscale" to ChooserOption(R.string.chooser_ex_greyscale, Icons.Default.Description, Icons.Default.Contrast),
    "invert_pdf" to ChooserOption(R.string.chooser_ex_invert_pdf, Icons.Default.Description, Icons.Default.InvertColors),
    "pdf_info" to ChooserOption(R.string.chooser_ex_pdf_info, Icons.Default.Description, Icons.Default.Info),
    "sanitise" to ChooserOption(R.string.chooser_ex_sanitise, Icons.Default.Description, Icons.Default.CleaningServices),
    "compress_img" to ChooserOption(R.string.chooser_ex_compress_img, Icons.Default.Image, Icons.Default.PhotoSizeSelectSmall),
    "convert_img" to ChooserOption(R.string.chooser_ex_convert_img, Icons.Default.Image, Icons.Default.SyncAlt)
)

private fun lastKey(tileId: String) = "chooser_last_$tileId"

/**
 * The sheet a grouped tile opens: the group's name, a short question, and one large card per tool. Every card has the
 * same picture (the thing you start with, an arrow, what you get, in the tool's colour), its name, what it does and an
 * example. No Cancel: swipe down, Back or a tap outside closes it. The option picked last time carries a "Last used" badge.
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
private fun ChooserCard(tool: PdfToolCard, last: Boolean, onClick: () -> Unit) {
    val name = stringResource(tool.title)
    val description = TOOL_DESCRIPTIONS[tool.id]?.let { stringResource(it) }
    val option = CHOOSER_OPTIONS[tool.id]
    val example = option?.let { stringResource(it.example) }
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
                contentDescription = listOfNotNull(name, description, example, lastLabel.takeIf { last }).joinToString(". ")
            }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (option != null) {
                    MiniPage(option.from)
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp).size(20.dp)
                    )
                    IconTile(option.to, tool.tone, size = 48.dp, corner = 14.dp, iconSize = 26.dp)
                } else {
                    IconTile(tool.icon, tool.tone, size = 48.dp, corner = 14.dp, iconSize = 26.dp)
                }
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
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (example != null) {
                Text(example, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** The "before" half of the picture: what you start with, on a plain tile (the result gets the tool's colour). */
@Composable
private fun MiniPage(icon: ImageVector) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(11.dp))
    }
}
