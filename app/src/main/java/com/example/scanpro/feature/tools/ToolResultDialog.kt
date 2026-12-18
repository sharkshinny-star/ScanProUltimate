package com.example.scanpro.feature.tools

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import com.example.scanpro.core.concurrent.BackgroundWork
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.core.ui.GallerySaver
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.core.ui.copyText
import com.example.scanpro.core.ui.MAX_INLINE_TEXT_CHARS
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.ui.platform.testTag
import com.example.scanpro.imaging.PdfToolResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import androidx.compose.material3.TextButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.withContext
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import java.util.Random
import java.util.zip.ZipInputStream
import kotlin.math.cos
import kotlin.math.sin

/** What the preview slot of the result shows when the file cannot be drawn (a zip, a text file, a locked PDF). */
private sealed interface ResultPreview {
    class Thumb(val bitmap: Bitmap) : ResultPreview
    class Placeholder(val icon: ImageVector) : ResultPreview
}

private fun placeholderFor(file: File): ImageVector = when (file.extension.lowercase()) {
    "zip" -> Icons.Default.FolderZip
    "txt", "docx", "xlsx", "pptx" -> Icons.Default.Description
    "png", "jpg", "jpeg", "webp" -> Icons.Default.Image
    else -> Icons.Default.PictureAsPdf
}

/** The first page of a PDF, or the image itself, scaled to [heightPx] tall. Off the main thread. */
private fun loadResultPreview(file: File, heightPx: Int): ResultPreview = runCatching {
    when (file.extension.lowercase()) {
        "pdf" -> try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount == 0) return@use ResultPreview.Placeholder(Icons.Default.PictureAsPdf)
                    renderer.openPage(0).use { page ->
                        val scale = heightPx.toFloat() / page.height
                        val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), heightPx, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(AndroidColor.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        ResultPreview.Thumb(bitmap)
                    }
                }
            }
        } catch (_: SecurityException) {
            // A password-protected PDF cannot be drawn without the password: say so with a lock.
            ResultPreview.Placeholder(Icons.Default.Lock)
        }
        "png", "jpg", "jpeg", "webp" -> {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while ((bounds.outHeight / (sample * 2)) >= heightPx) sample *= 2
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            if (bitmap != null) ResultPreview.Thumb(bitmap) else ResultPreview.Placeholder(placeholderFor(file))
        }
        else -> ResultPreview.Placeholder(placeholderFor(file))
    }
}.getOrElse { ResultPreview.Placeholder(placeholderFor(file)) }

/** The start of a text result, for the result card: a few hundred characters, never the whole file. */
internal fun readTextExcerpt(file: File, maxChars: Int = 600): String = file.bufferedReader().use { reader ->
    val buffer = CharArray(maxChars)
    var read = 0
    while (read < maxChars) {
        val n = reader.read(buffer, read, maxChars - read)
        if (n < 0) break
        read += n
    }
    String(buffer, 0, read).trim()
}

/** A text result larger than this is not copied (the clipboard refuses very long text anyway). */
private const val MAX_COPIED_TEXT_BYTES = 4L * MAX_INLINE_TEXT_CHARS

/** More files than this go out as the zip itself: a share intent carrying hundreds of links can fail to start. */
internal const val MAX_SHARED_PARTS = 200

/** Most bytes unpacked from one result zip for sharing; a larger (crafted or corrupt) zip is refused. */
internal const val MAX_SHARED_BYTES = 1L * 1024 * 1024 * 1024

/**
 * Unpacks a multi-file result (split parts, page images) next to the exports so the files can be shared one by one:
 * chat apps take ten pages, not a zip. Entry names are reduced to their last segment, so a crafted entry cannot
 * write outside the folder. Returns null when the zip holds too many files or cannot be read.
 */
internal fun unpackForSharing(cacheDir: File, zip: File): List<File>? = runCatching {
    val dir = File(File(cacheDir, "exports/shared_parts"), zip.nameWithoutExtension).apply {
        deleteRecursively()
        mkdirs()
    }
    val destinationPrefix = dir.canonicalPath + File.separator
    val parts = mutableListOf<File>()
    var total = 0L
    ZipInputStream(zip.inputStream().buffered()).use { input ->
        while (true) {
            val entry = input.nextEntry ?: break
            if (entry.isDirectory) continue
            if (parts.size >= MAX_SHARED_PARTS) return@runCatching null
            // A counter prefix on a repeated name keeps two entries from overwriting each other; it counts up
            // because the prefixed name can be taken as well, by an entry that was really called that.
            val base = File(entry.name).name.ifBlank { "part_${parts.size + 1}" }
            var out = File(dir, base)
            var attempt = 1
            while (out.exists()) out = File(dir, "${attempt++}_$base")
            // Check the final destination, including any symbolic links, before opening the file.
            if (!out.canonicalPath.startsWith(destinationPrefix)) return@runCatching null
            out.outputStream().use { sink ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_SHARED_BYTES) return@runCatching null
                    sink.write(buffer, 0, read)
                }
            }
            parts += out
        }
    }
    parts.takeIf { it.isNotEmpty() }
}.getOrNull()

internal fun sharedMimeFor(files: List<File>): String {
    val types = files.asSequence().map { mimeFor(it) }.distinct().toList()
    return when {
        types.size == 1 -> types.first()
        types.all { it.startsWith("image/") } -> "image/*"
        else -> "*/*"
    }
}

/**
 * The screen every tool ends on. It shows what was made (a real thumbnail, not a generic icon), what it is called and
 * how big it is, the tool's own one-line message, and the three things people do next: open it, share it, save it.
 */
@Composable
internal fun ResultDialog(
    result: PdfToolResult,
    onDismiss: () -> Unit,
    onView: () -> Unit,
    onSaveAs: () -> Unit,
    /** Separate-files results ([PdfToolResult.parts]): Save all into a folder the person picks, and open one part. */
    onSaveAll: () -> Unit = onSaveAs,
    onOpenPart: (File) -> Unit = {},
    /** Tools the finished file can go straight into; empty when there is nothing sensible to offer. */
    nextTools: List<PdfToolCard> = emptyList(),
    onContinue: (PdfToolCard) -> Unit = {},
    /** E11: the same tool with the same choices on another PDF; null when this run cannot be repeated. */
    onRepeat: (() -> Unit)? = null,
    /** True for tools that make pictures (PDF to images, Extract images): the card then offers Save to Photos. */
    offerSaveToPhotos: Boolean = false,
    /** Whether this phone can save to the gallery without a permission; a parameter so tests can check older Android. */
    gallerySupported: Boolean = GallerySaver.isSupported,
    /** Test hooks for the first-time tour (TalkBack, announcements, share apps). */
    coachEnv: ResultCoachEnv = ResultCoachEnv()
) {
    val context = LocalContext.current
    val file = result.outputFile
    val mime = mimeFor(file)
    val isBundle = mime == "application/zip"
    val parts = result.parts.takeIf { it.size > 1 }.orEmpty()
    val multi = parts.isNotEmpty()
    val scope = rememberCoroutineScope()
    val coach = rememberResultCoach(file, multi, coachEnv)
    var saveHintUsed by remember { mutableStateOf(ResultSaveHint.used(context)) }
    var preparingShare by remember { mutableStateOf(false) }
    val shareResult: () -> Unit = {
        if (multi) {
            shareFile(context, parts.first().absolutePath, mime, file.nameWithoutExtension, parts.drop(1).map { it.absolutePath })
        } else if (!isBundle) {
            shareFile(context, file.absolutePath, mime, file.name)
        } else if (!preparingShare) {
            preparingShare = true
            scope.launch {
                val parts = withContext(Dispatchers.IO) { unpackForSharing(context.cacheDir, file) }
                preparingShare = false
                if (parts == null) shareFile(context, file.absolutePath, mime, file.name)
                else shareFile(context, parts.first().absolutePath, sharedMimeFor(parts), file.name, parts.drop(1).map { it.absolutePath })
            }
        }
    }
    val saveLabel = stringResource(
        when (mime) {
            "application/zip" -> R.string.tools_result_save_zip_cd
            "application/pdf" -> R.string.tools_result_save_pdf_cd
            "text/plain" -> R.string.tools_result_save_text_cd
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> R.string.tools_result_save_file_cd
            else -> R.string.tools_result_save_image_cd
        }
    )
    // Pictures go to the gallery: a zip in Downloads is a dead end on a phone. Android 10 and later only (no permission).
    val showSaveToPhotos = offerSaveToPhotos && gallerySupported && (isBundle || GallerySaver.imageMimeFor(file) != null)
    var savingToPhotos by remember { mutableStateOf(false) }
    val saveToPhotosFailed = stringResource(R.string.tools_result_save_to_photos_failed)
    val saveToPhotos: () -> Unit = {
        if (!savingToPhotos) {
            savingToPhotos = true
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    val pictures = if (isBundle) unpackForSharing(context.cacheDir, file).orEmpty() else listOf(file)
                    GallerySaver.save(context, pictures)
                }
                savingToPhotos = false
                val message = if (saved > 0) context.resources.getQuantityString(R.plurals.tools_result_saved_to_photos, saved, saved)
                else saveToPhotosFailed
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }
    val heightPx = with(LocalDensity.current) { 156.dp.roundToPx() }
    val preview by produceState<ResultPreview?>(null, file) { value = withContext(BackgroundWork.thumbnails) { loadResultPreview(file, heightPx) } }

    val isCompression = result.comparesSize && result.originalSizeBytes > 0 && result.outputSizeBytes > 0
    val savedBytes = if (isCompression) (result.originalSizeBytes - result.outputSizeBytes).coerceAtLeast(0L) else 0L
    val savingsPct = if (isCompression) ((savedBytes.toDouble() / result.originalSizeBytes.toDouble()) * 100).toInt().coerceIn(0, 99) else 0

    // The tick springs in once, so completion feels like an event rather than a screen change.
    var shown by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        shown = true
        // One short tick with the tick mark: a long job is often finished while the phone is looked away from.
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    // Kept as the State and read only in the tick's layer, so a spring frame redraws the tick instead of composing the
    // whole result again.
    val tickScale = animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "tick"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        text = {
          Box {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = 3.dp,
                        modifier = Modifier.height(156.dp).semantics { contentDescription = file.name }
                    ) {
                        when (val p = preview) {
                            is ResultPreview.Thumb -> Image(
                                bitmap = remember(p.bitmap) { p.bitmap.asImageBitmap() },
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                // The placeholder's size (2026-11-18): sized by the picture, the dialog widened when it
                                // loaded and the tick and the burst slid sideways mid-animation.
                                modifier = Modifier.size(width = 118.dp, height = 156.dp)
                            )
                            is ResultPreview.Placeholder -> Box(Modifier.size(width = 118.dp, height = 156.dp), contentAlignment = Alignment.Center) {
                                Icon(p.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            }
                            null -> Box(Modifier.size(width = 118.dp, height = 156.dp))
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).size(30.dp)
                            .graphicsLayer { scaleX = tickScale.value; scaleY = tickScale.value }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                    // Drawn over the thumbnail, so the specks are seen leaving it rather than hidden behind it.
                    SuccessBurst(Modifier.matchParentSize())
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    if (multi) pluralStringResource(R.plurals.tools_result_parts_title, parts.size, parts.size) else file.nameWithoutExtension,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    file.extension.uppercase() + " · " + formatBytes(context, result.outputSizeBytes.takeIf { it > 0 } ?: file.length()) +
                        // How many pages came out, for a PDF (F197): the first thing to check after Split, Merge or N-up.
                        (if (!multi && file.extension.equals("pdf", ignoreCase = true) && result.pageCount > 0) " · " + pluralStringResource(R.plurals.pdf_outcome_pages, result.pageCount, result.pageCount) else ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (result.message.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        result.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                // Says where the file lives on, so closing this without Save does not feel like losing it (W1-D: the
                // list is called "Made with tools" in Files too).
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.ux3_result_saved_in),
                    modifier = Modifier.testTag("result-saved-in"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )

                if (isCompression) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SizeColumn(stringResource(R.string.tools_result_original_label), formatBytes(context, result.originalSizeBytes), highlight = false)
                            Icon(Icons.AutoMirrored.Filled.ArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            SizeColumn(stringResource(R.string.tools_result_compressed_label), formatBytes(context, result.outputSizeBytes), highlight = true)
                        }
                    }
                    if (savingsPct > 0) {
                        Spacer(Modifier.height(8.dp))
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primary) {
                            Text(
                                stringResource(R.string.tools_result_saved_badge, savingsPct),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Every other tool: the size before and after, quieter than the compression card (F197), so a result that
                // grew (a watermark, OCR text) is seen, not discovered later.
                if (!isCompression && result.originalSizeBytes > 0 && result.outputSizeBytes > 0) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SizeColumn(stringResource(R.string.tools_result_original_label), formatBytes(context, result.originalSizeBytes), highlight = false)
                            Icon(Icons.AutoMirrored.Filled.ArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            SizeColumn(stringResource(R.string.img_tool_result), formatBytes(context, result.outputSizeBytes), highlight = false)
                        }
                    }
                }

                if (mime == "text/plain") {
                    // Text results (Image to text, PDF to plain text): the first lines are shown here, and the whole
                    // text is one tap from the clipboard, without opening another app.
                    val excerpt by produceState<String?>(null, file) {
                        value = withContext(Dispatchers.IO) { runCatching { readTextExcerpt(file) }.getOrNull() }
                    }
                    excerpt?.takeIf { it.isNotBlank() }?.let { shownText ->
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp).testTag("result-text")
                        ) {
                            Text(
                                shownText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                if (multi) {
                    Spacer(Modifier.height(10.dp))
                    ResultPartsList(parts, onOpenPart)
                }

                Spacer(Modifier.height(18.dp))
                // Open and Share are the two actions most people want; the rest sit under "More", which unfolds in place.
                var moreOpen by rememberSaveable { mutableStateOf(false) }
                // The tour's first step points at Save to device, which lives under More: unfold it.
                LaunchedEffect(coach.currentKey) { if (coach.currentKey == "save") moreOpen = true }
                // At a large text size the pair stacks (Open on top), so neither label is cut short; otherwise side by side
                // at the same height.
                val labelStyle = MaterialTheme.typography.labelLarge
                val stacked = LocalDensity.current.fontScale >= 1.5f
                val openButton: @Composable (Modifier) -> Unit = { modifier ->
                    Button(
                        onClick = { coach.finish(); if (multi) onSaveAll() else onView() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = modifier.heightIn(min = 48.dp).coachTarget(coach.state, "open").testTag(if (multi) "result-save-all" else "result-open"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(if (multi) Icons.Default.Download else Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (multi) R.string.tools_result_save_all
                                else if (file.extension.equals("pdf", ignoreCase = true)) R.string.tools_result_preview_pdf else R.string.tools_result_open
                            ),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = labelStyle.fontSize)
                        )
                    }
                }
                val shareButton: @Composable (Modifier) -> Unit = { modifier ->
                    FilledTonalButton(
                        onClick = { coach.finish(); shareResult() },
                        enabled = !preparingShare,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = modifier.heightIn(min = 48.dp).coachTarget(coach.state, "share").testTag("result-share"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(if (multi) R.string.tools_result_share_all else R.string.common_share),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = labelStyle.fontSize)
                        )
                    }
                }
                if (stacked) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        openButton(Modifier.fillMaxWidth())
                        shareButton(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        openButton(Modifier.weight(1f).fillMaxHeight())
                        shareButton(Modifier.weight(1f).fillMaxHeight())
                    }
                }
                if (!saveHintUsed && !multi) Text(
                    stringResource(R.string.result_save_hint),
                    modifier = Modifier.padding(top = 6.dp).testTag("result-save-hint"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                TextButton(
                    onClick = { moreOpen = !moreOpen },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("result-more")
                ) {
                    Text(stringResource(R.string.tools_result_more))
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (moreOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (moreOpen) {
                    Column(Modifier.fillMaxWidth().animateContentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!multi) OutlinedButton(
                            onClick = { coach.finish(); ResultSaveHint.markUsed(context); saveHintUsed = true; onSaveAs() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).coachTarget(coach.state, "save").testTag("result-save").semantics { contentDescription = saveLabel },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            // "Save to device", not "Save": the result is already kept in Made with tools, and a bare "Save"
                            // made people think it was not (E09). The button exports a copy.
                            Text(
                                stringResource(R.string.tools_results_save),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize)
                            )
                        }
                        if (showSaveToPhotos) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = saveToPhotos,
                                enabled = !savingToPhotos,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 64.dp).testTag("result-save-to-photos"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.tools_result_save_to_photos),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize)
                                )
                            }
                        }
                        if (isBundle) {
                            // Share sends the files themselves; the zip stays one tap away for email or a computer.
                            TextButton(onClick = { shareFile(context, file.absolutePath, mime, file.name) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.tools_result_share_zip))
                            }
                        }
                        if (mime == "text/plain") {
                            // Resolved in composition so it follows configuration changes (lint LocalContextGetResourceValueCall).
                            val tooLongToCopy = stringResource(R.string.core_text_too_long_to_copy)
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        val all = withContext(Dispatchers.IO) {
                                            runCatching { file.takeIf { it.length() <= MAX_COPIED_TEXT_BYTES }?.readText() }.getOrNull()
                                        }
                                        // The clipboard and its toast belong on the main thread.
                                        withContext(Dispatchers.Main) {
                                            if (all != null) copyText(context, all.trimEnd())
                                            else Toast.makeText(
                                                context, tooLongToCopy, Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("result-copy-text")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.tools_result_copy_text))
                            }
                        }
                        if (onRepeat != null) {
                            // Batch work, one file at a time: the next PDF with the same choices, without setting them again.
                            TextButton(onClick = onRepeat, modifier = Modifier.heightIn(min = 48.dp)) {
                                Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.tools_result_repeat), textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
                if (nextTools.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    NextToolsRow(nextTools, onContinue)
                }
            }
            ResultCoachOverlay(coach, Modifier.matchParentSize())
          }
        },
        confirmButton = {
            // Done is the quiet way out; Open is the one filled button (W1-D).
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("result-done")) {
                Text(stringResource(R.string.common_done))
            }
        }
    )
}

/** The parts of a separate-files result, one row each, in a box of bounded height that scrolls; tapping a row opens that PDF. */
@Composable
private fun ResultPartsList(parts: List<File>, onOpen: (File) -> Unit) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).testTag("result-parts")
    ) {
        LazyColumn(Modifier.fillMaxWidth()) {
            items(parts, key = { it.absolutePath }) { part ->
                val openLabel = stringResource(R.string.tools_result_open_part_cd, part.name)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(onClickLabel = openLabel, role = Role.Button) { onOpen(part) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        part.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.MiddleEllipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(formatBytes(context, part.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SizeColumn(label: String, size: String, highlight: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(
            size,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** One speck of the success burst: its direction, how far it flies, size, shape and colour. */
private class Speck(val angle: Float, val reach: Float, val sizeDp: Float, val shape: Int, val colour: Int, val spin: Float)

/**
 * A short burst of brand-coloured specks from the result, played once when a tool finishes (a celebration, the way
 * iLovePDF marks a finished task, drawn in ScanPro's own colours). Under a second, behind nothing important, and not
 * played at all when the phone's animations are turned off (Developer options or the accessibility setting).
 */
@Composable
private fun SuccessBurst(modifier: Modifier) {
    val context = LocalContext.current
    val animationsOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    if (!animationsOn) return
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(950, easing = LinearOutSlowInEasing))
    }
    val colours = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        androidx.compose.ui.graphics.Color(0xFF2BD4A4),
        androidx.compose.ui.graphics.Color(0xFFF59E0B),
        MaterialTheme.colorScheme.secondary
    )
    val specks = remember {
        val random = Random(20261111L)
        List(24) { i ->
            Speck(
                angle = (i / 24f) * (2f * Math.PI.toFloat()) + random.nextFloat() * 0.35f,
                reach = 0.55f + random.nextFloat() * 0.5f,
                sizeDp = 4f + random.nextFloat() * 4f,
                shape = i % 3,
                colour = i % 5,
                spin = random.nextFloat() * 360f
            )
        }
    }
    androidx.compose.foundation.Canvas(modifier) {
        val t = progress.value
        if (t >= 1f) return@Canvas
        val distance = size.maxDimension * 1.05f
        // Stays bright while the specks fly out, then fades quickly at the end.
        val fade = 1f - t * t
        specks.forEach { speck ->
            val travel = distance * speck.reach * t
            val x = center.x + cos(speck.angle) * travel
            // A little gravity, so the specks fall away rather than freeze in a ring.
            val y = center.y + sin(speck.angle) * travel + distance * 0.25f * t * t
            val px = speck.sizeDp * density
            val colour = colours[speck.colour].copy(alpha = fade)
            val at = androidx.compose.ui.geometry.Offset(x, y)
            rotate(speck.spin + 300f * t, at) {
                when (speck.shape) {
                    0 -> drawCircle(colour, px / 2f, at)
                    1 -> drawRect(colour, androidx.compose.ui.geometry.Offset(x - px / 2f, y - px / 4f), androidx.compose.ui.geometry.Size(px, px / 2f))
                    else -> drawRoundRect(
                        colour, androidx.compose.ui.geometry.Offset(x - px / 2f, y - px / 2f), androidx.compose.ui.geometry.Size(px, px),
                        CornerRadius(px / 4f)
                    )
                }
            }
        }
    }
}
