package com.example.scanpro.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.core.designsystem.THUMBNAIL_MEDIUM
import com.example.scanpro.core.ui.cardTitleLines
import com.example.scanpro.data.DocumentSummary

internal const val DOC_PREVIEW_TAG = "doc-preview"
internal const val DOC_PREVIEW_IMAGE_TAG = "doc-preview-image"
internal const val DOC_PREVIEW_NAME_TAG = "doc-preview-name"

/** Test tag of a button on the preview card: rename, share, move, trash, select, more. */
internal fun docPreviewActionTag(key: String) = "$DOC_PREVIEW_TAG-$key"

/**
 * The tallest the page preview may be on a screen [screenHeight] tall: never more than 60 % of it, and no more than
 * the card (90 % of the screen) has left once the name and the buttons are in, so those show without scrolling on a
 * short phone (at 60 % flat, Select and More were below the fold at 360 x 640). 30 % at a large text size.
 */
internal fun previewImageMaxHeight(screenHeight: Dp, fontScale: Float): Dp =
    if (fontScale >= 1.5f) screenHeight * 0.3f
    else (screenHeight * 0.9f - 270.dp * fontScale).coerceIn(screenHeight * 0.25f, screenHeight * 0.6f)

/**
 * Press and hold on a file: a floating card over the dimmed screen with a large first page, the whole name and the four
 * actions used most (Rename, Share, Move, Delete), then Select (multi-select, one tap away) and More, which opens the
 * full actions sheet ([DocumentActionsSheet]: Open, Favourite, Duplicate, Save to device, Details), so nothing the
 * sheet offered is lost. A tap outside or Back closes it.
 *
 * Sizes are bounded: the page is at most 60 % of the screen's height, the card at most 90 %, and the card scrolls, so
 * no button is pushed off the screen by a long name or a large text size. Every button is at least 48 dp tall.
 */
@Composable
internal fun DocumentPreviewCard(document: DocumentSummary, menu: DocumentCardMenu, onDismiss: () -> Unit, onMore: () -> Unit) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val fontScale = LocalDensity.current.fontScale
    // The platform dialog window dims everything behind it and closes on a tap outside the card.
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().heightIn(max = screenHeight * 0.9f).testTag(DOC_PREVIEW_TAG)
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PaperThumbnail(
                    document,
                    Modifier.heightIn(max = previewImageMaxHeight(screenHeight, fontScale)).aspectRatio(0.72f).testTag(DOC_PREVIEW_IMAGE_TAG),
                    THUMBNAIL_MEDIUM,
                    corner = 12.dp
                )
                Spacer(Modifier.height(12.dp))
                FileNameText(
                    document.title,
                    modifier = Modifier.fillMaxWidth().testTag(DOC_PREVIEW_NAME_TAG),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    // Two lines, and more at a large text size, so the name is whole.
                    maxLines = cardTitleLines() + if (fontScale >= 1.5f) 1 else 0
                )
                Spacer(Modifier.height(12.dp))
                fun act(action: () -> Unit): () -> Unit = { onDismiss(); action() }
                val rename: @Composable (Modifier) -> Unit = { PreviewAction(Icons.Default.Edit, stringResource(R.string.common_rename), "rename", act(menu.onRename), it) }
                val share: @Composable (Modifier) -> Unit = { PreviewAction(Icons.Default.Share, stringResource(R.string.common_share), "share", act(menu.onShare), it) }
                val move: @Composable (Modifier) -> Unit = { PreviewAction(Icons.Default.Folder, stringResource(R.string.lib_move), "move", act(menu.onMoveToFolder), it) }
                val delete: @Composable (Modifier) -> Unit = {
                    PreviewAction(Icons.Default.Delete, stringResource(R.string.common_delete), "trash", act(menu.onMoveToRecycleBin), it, MaterialTheme.colorScheme.error)
                }
                if (fontScale >= 1.5f) {
                    // One button a line: two side by side broke the longer languages' words in the middle.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { listOf(rename, share, move, delete).forEach { it(Modifier.fillMaxWidth()) } }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { rename(Modifier.weight(1f)); share(Modifier.weight(1f)) }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { move(Modifier.weight(1f)); delete(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    menu.onSelect?.let { select ->
                        TextButton(onClick = act(select), modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(docPreviewActionTag("select"))) {
                            Text(stringResource(R.string.lib_sheet_select))
                        }
                    }
                    TextButton(onClick = onMore, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(docPreviewActionTag("more"))) {
                        Text(stringResource(R.string.common_more))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewAction(icon: ImageVector, label: String, key: String, onClick: () -> Unit, modifier: Modifier, tint: Color = Color.Unspecified) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).testTag(docPreviewActionTag(key)),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        colors = if (tint == Color.Unspecified) ButtonDefaults.filledTonalButtonColors()
        else ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
