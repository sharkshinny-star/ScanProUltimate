package com.example.scanpro.feature.tools

import com.example.scanpro.core.designsystem.FileNameText
import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.example.scanpro.core.designsystem.GestureHand
import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.core.designsystem.HintTimeout
import com.example.scanpro.data.FirstRunHints
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import com.example.scanpro.core.util.formatBytes
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import com.example.scanpro.core.designsystem.IconTile
import android.provider.DocumentsContract
import androidx.compose.material.icons.filled.Lock
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn

/** What the options step of a tool says about the file it is about to work on. */
private class PickedFile(val name: String, val sizeBytes: Long, val pages: Int?, val isPdf: Boolean, val key: String, val canPreview: Boolean)

/** The unlocked working copy of a protected PDF: its pages are never drawn into the shared picture cache. */
private fun isUnlockedCopy(uri: Uri) = uri.scheme == "file" && File(uri.path.orEmpty()).parentFile?.name == WORKING_COPY_DIR

/** Name, size and (for a PDF that opens without a password) page count of [uri]. Reads disk: call off the main thread. */
private fun readPickedFile(context: Context, uri: Uri): PickedFile {
    var name: String? = null
    var size = 0L
    var changed = 0L
    if (uri.scheme == "file") {
        val file = File(uri.path.orEmpty())
        name = file.name
        size = file.length()
        changed = file.lastModified()
    } else {
        // Not every provider says when its file changed; the size alone then tells one version from the next.
        changed = runCatching {
            context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }
        }.getOrNull() ?: 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    name = cursor.getString(0)
                    size = if (cursor.isNull(1)) 0L else cursor.getLong(1)
                }
            }
        }
    }
    val shownName = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    val isPdf = shownName.endsWith(".pdf", ignoreCase = true) ||
        runCatching { context.contentResolver.getType(uri) }.getOrNull() == "application/pdf"
    // A protected or damaged PDF cannot be counted; the row then shows the size alone.
    val pages = if (!isPdf) null else runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { PdfRenderer(it).use { renderer -> renderer.pageCount } }
    }.getOrNull()
    val isPicture = !isPdf && (shownName.substringAfterLast('.', "").lowercase() in PICTURE_ENDINGS ||
        runCatching { context.contentResolver.getType(uri) }.getOrNull()?.startsWith("image/") == true)
    return PickedFile(shownName, size, pages, isPdf, "picked:$uri:$size:$changed", canPreview = isPicture || (pages ?: 0) > 0)
}

private val PICTURE_ENDINGS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

/** The first time a file with pages to look at is shown, a hand taps it (F1026). */
internal const val FILE_PREVIEW_HAND = "hand_file_preview"
internal const val FILE_PREVIEW_HAND_TAG = "picked-file-hand"

/**
 * The file a tool is about to change, at the top of its options: its first page, name, size and page count, and Change
 * for another one (F789) where the tool has a first page to go back to. Between the system
 * picker and the result nothing used to say which file had been chosen, so a wrong pick was only seen at the end.
 */
@Composable
internal fun PickedFileRow(uri: Uri, modifier: Modifier = Modifier, onPreview: (() -> Unit)? = null) {
    val context = LocalContext.current
    val info by produceState<PickedFile?>(null, uri) { value = withContext(Dispatchers.IO) { readPickedFile(context, uri) } }
    val previewLabel = stringResource(R.string.tools_picked_file_preview_cd, info?.name.orEmpty())
    // A tap shows the file full screen over this page; Split opens it in the viewer instead ([onPreview]).
    var previewing by rememberSaveable(uri) { mutableStateOf(false) }
    var hand by rememberSaveable { mutableStateOf(FirstRunHints.isUnseen(context, FILE_PREVIEW_HAND)) }
    val open: (() -> Unit)? = when {
        onPreview != null -> onPreview
        info?.canPreview == true -> ({ previewing = true })
        else -> null
    }
    val showHand = hand && open != null && info != null
    LaunchedEffect(showHand) { if (showHand) FirstRunHints.markSeen(context, FILE_PREVIEW_HAND) }
    if (showHand) HintTimeout { hand = false }
    if (previewing) info?.let { file -> PickedFilePreview(uri, file.pages.takeIf { file.isPdf }) { previewing = false } }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().let {
            if (open != null) it.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = previewLabel, role = Role.Button, onClick = { hand = false; open() }).testTag("picked-file-preview")
            else it
        }
    ) {
        val change = LocalChangeFile.current
        // Beside the name when there is room, under it when the text is large or Preview is there too.
        val under = onPreview != null || LocalDensity.current.fontScale >= 1.3f
        val changeButton: @Composable () -> Unit = {
            if (change != null) TextButton(onClick = change, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.heightIn(min = 48.dp).testTag("picked-file-change")) {
                Text(stringResource(R.string.tools_picked_change), maxLines = 1)
            }
        }
        Column {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val file = info
                Box(contentAlignment = Alignment.Center) {
                if (file == null || isUnlockedCopy(uri)) Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(width = 46.dp, height = 60.dp).testTag("picked-file-symbol")) {
                    Box(contentAlignment = Alignment.Center) {
                        if (file != null) Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
                    }
                } else FileThumbnail(
                    source = uri,
                    extension = if (file.isPdf) "pdf" else file.name.substringAfterLast('.', "").lowercase(),
                    cacheKey = file.key,
                    modifier = Modifier.testTag("picked-file-picture")
                )
                    // On the picture, so it covers no words. Only drawn: the tap goes to the card.
                    if (showHand) GestureHand(HandMove.TAP, Modifier.requiredSize(64.dp).testTag(FILE_PREVIEW_HAND_TAG), handSize = 32.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    FileNameText(info?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    val details = info?.let { file ->
                        listOfNotNull(
                            file.sizeBytes.takeIf { it > 0 }?.let { formatBytes(context, it) },
                            file.pages?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.doc_page_count, it, it) }
                        ).joinToString(" · ")
                    }.orEmpty()
                    // At least one line tall, so the dialog does not jump when the details arrive.
                    if (showHand) Text(
                        stringResource(R.string.tools_picked_tap_to_preview),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    ) else Text(
                        details,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = 1,
                        maxLines = 3
                    )
                }
                if (onPreview != null) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.tools_picked_file_preview),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
                if (!under) changeButton()
            }
            if (under && change != null) Box(Modifier.align(Alignment.End).padding(end = 4.dp)) { changeButton() }
        }
    }
}

/**
 * Shown when a tool could not finish. A message at the bottom of the screen vanished after a few seconds and left the
 * user to start again from the tile; this stays until answered and offers the two useful ways on.
 */
@Composable
internal fun ToolFailureDialog(
    message: String,
    onRetry: (() -> Unit)?,
    onChooseAnother: (() -> Unit)?,
    onDismiss: () -> Unit,
    onRepair: (() -> Unit)? = null
) {
    val actions = buildList {
        if (onRetry != null) add(DecisionAction(stringResource(R.string.tools_failure_try_again), DecisionStyle.PRIMARY, "failure_try_again", onRetry))
        if (onChooseAnother != null) add(DecisionAction(stringResource(R.string.tools_failure_choose_another), DecisionStyle.SECONDARY, "failure_choose_another", onChooseAnother))
        if (onRepair != null) add(DecisionAction(stringResource(R.string.tools_failure_repair), DecisionStyle.SECONDARY, "failure_repair", onRepair))
        add(DecisionAction(stringResource(R.string.common_close), if (onRetry == null) DecisionStyle.PRIMARY else DecisionStyle.SECONDARY, "failure_close", onDismiss))
    }
    DecisionSheet(title = stringResource(R.string.tools_failure_title), body = message, actions = actions, onDismiss = onDismiss)
}

/** Asked before a running tool is stopped: one stray Back press used to throw away minutes of work. */
@Composable
internal fun StopTaskDialog(onKeepGoing: () -> Unit, onStop: () -> Unit) {
    DecisionSheet(
        title = stringResource(R.string.tools_stop_title),
        body = stringResource(R.string.tools_stop_body),
        actions = listOf(
            DecisionAction(stringResource(R.string.common_stop), DecisionStyle.DESTRUCTIVE_FILLED, "stop_task_stop", onStop),
            DecisionAction(stringResource(R.string.tools_stop_keep_going), DecisionStyle.SECONDARY, "stop_task_keep", onKeepGoing)
        ),
        onDismiss = onKeepGoing
    )
}

/** The tools worth offering on a finished file, most likely first, for a PDF or a picture result. */
internal fun nextToolsFor(extension: String, justUsed: String?): List<PdfToolCard> {
    val ids = when (extension.lowercase()) {
        "pdf" -> listOf("compress", "protect", "sign", STAMP_WATERMARK_ID, "page_numbers", "organize", "split", "pdf2img")
        "jpg", "jpeg", "png", "webp" -> listOf("compress_img", "resize_img", "crop_img", "enhance_img", PASSPORT_ID, "img2text", "convert_img")
        else -> emptyList()
    }
    return ids.filter { it != justUsed }.mapNotNull { id -> ALL_TOOLS.firstOrNull { it.id == id } }
}

/**
 * "Continue with this file" on the result: the finished file goes straight into the next tool (compress, then
 * protect, then sign) without saving it and picking it again from the phone's files.
 */
@Composable
internal fun NextToolsRow(tools: List<PdfToolCard>, onPick: (PdfToolCard) -> Unit, modifier: Modifier = Modifier) {
    if (tools.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.tools_result_continue),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tools.forEach { tool ->
                AssistChip(
                    onClick = { onPick(tool) },
                    label = { Text(stringResource(tool.title), maxLines = 1) },
                    leadingIcon = { Icon(tool.icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }
        }
    }
}
