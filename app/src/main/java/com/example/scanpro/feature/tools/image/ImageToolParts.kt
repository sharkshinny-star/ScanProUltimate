package com.example.scanpro.feature.tools.image

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.heightIn
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.ui.rememberLivePicture
import androidx.compose.ui.platform.testTag
import com.example.scanpro.core.designsystem.isDarkTheme
import com.example.scanpro.core.designsystem.ScanProTheme
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.foundation.layout.Row
import com.example.scanpro.core.designsystem.isLargeText
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.edit.target
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.imaging.ImageExportFormat
import com.example.scanpro.imaging.ImageMetadata
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.ImageResizeFit
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.imaging.PdfToolsEngine
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import androidx.compose.ui.text.style.TextAlign
import androidx.exifinterface.media.ExifInterface
import kotlin.math.ceil

/** The longest side of the copy a tool screen shows and estimates from. */
private const val PREVIEW_SIDE = 1280

/** A picked picture as a tool screen needs it: its facts, its format and an upright preview-sized copy. */
internal class LoadedImage(
    val meta: ImageMetadata,
    /** JPEG, PNG or WebP; null for other formats (HEIC and the like), which every tool turns into one of those. */
    val format: ImageExportFormat?,
    val preview: Bitmap,
    /** True when the picture has see-through pixels: a JPG would turn them white. */
    val transparent: Boolean,
    /** Width and height as the picture is seen, with the camera's EXIF turn applied (as every tool writes it). */
    val width: Int,
    val height: Int,
)

/** Where loading a picked picture has got to. Failed is its own state: it used to look like loading that never ended. */
internal sealed interface ImageLoad {
    data object Loading : ImageLoad
    data object Failed : ImageLoad
    class Ready(val image: LoadedImage) : ImageLoad
}

/** Loads [uri] once, off the main thread. */
@Composable
internal fun rememberImageLoad(context: Context, uri: Uri): State<ImageLoad> =
    produceState<ImageLoad>(ImageLoad.Loading, uri) {
        value = withContext(Dispatchers.IO) { loadImage(context, uri) }?.let { ImageLoad.Ready(it) } ?: ImageLoad.Failed
    }

/**
 * The picture at [uri] as a tool screen needs it, or null when it cannot be read. Each step that can fail says which
 * one in logcat (as a warning, which release builds keep; no file name or address is logged), so a picture that will
 * not open can be traced on a phone with `adb logcat -s ImageTool`.
 */
internal fun loadImage(context: Context, uri: Uri): LoadedImage? {
    val temp = try {
        PdfToolsEngine.copyUriToTemp(context, uri, "img_preview_${UUID.randomUUID()}.tmp")
    } catch (error: Throwable) {
        Log.w(LOAD_TAG, "Could not copy the picked picture: ${error.javaClass.simpleName}")
        return null
    }
    try {
        val preview = ImageProcessor.decodeOrientedScaled(temp.absolutePath, PREVIEW_SIDE)
        if (preview == null) {
            val mime = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                .also { BitmapFactory.decodeFile(temp.absolutePath, it) }.outMimeType
            Log.w(LOAD_TAG, "The picked picture could not be decoded (type $mime, ${temp.length()} bytes)")
            return null
        }
        // The provider's own facts first; when it will not answer (some apps return no size or refuse a second
        // read), the copy already in hand gives the same facts.
        val meta = ImageToolsEngine.inspectImage(context, uri) ?: run {
            Log.w(LOAD_TAG, "The picture's provider gave no details; using the copy")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.absolutePath, bounds)
            ImageMetadata(
                fileName = PdfToolsEngine.sourceBaseName(context, uri),
                width = bounds.outWidth,
                height = bounds.outHeight,
                sizeBytes = temp.length(),
                mimeType = bounds.outMimeType
            )
        }
        val turn = runCatching { ExifInterface(temp.absolutePath).rotationDegrees }.getOrDefault(0)
        val sideways = turn == 90 || turn == 270
        return LoadedImage(
            meta = meta,
            format = ImageToolsEngine.formatForMime(meta.mimeType),
            preview = preview,
            transparent = preview.hasAlpha() && hasSeeThroughPixels(preview),
            width = if (sideways) meta.height else meta.width,
            height = if (sideways) meta.width else meta.height
        )
    } catch (error: Throwable) {
        Log.w(LOAD_TAG, "Reading the picked picture failed: ${error.javaClass.simpleName}")
        return null
    } finally {
        temp.delete()
    }
}

private const val LOAD_TAG = "ImageTool"

/** Samples a grid of pixels: a PNG can carry an alpha channel without using it. */
private fun hasSeeThroughPixels(bitmap: Bitmap): Boolean {
    val stepX = max(1, bitmap.width / 48)
    val stepY = max(1, bitmap.height / 48)
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            if (android.graphics.Color.alpha(bitmap.getPixel(x, y)) < 250) return true
            x += stepX
        }
        y += stepY
    }
    return false
}

/** What a tool will produce, worked out on the preview copy. [approximate] when it was scaled up from a smaller sample. */
internal class ImageEstimate(val bytes: Long, val width: Int, val height: Int, val preview: Bitmap?, val approximate: Boolean)

/**
 * What the tool will really produce with the choices in [keys] (the picture first), kept up with them while they change: the
 * result follows a quality or size slider ([rememberLivePicture]). The last one stays until the next is there; it used to
 * go at every step, and the untouched picture stood in its place until the finger rested.
 */
@Composable
internal fun rememberEstimate(vararg keys: Any?, compute: () -> ImageEstimate?): State<ImageEstimate?> =
    rememberLivePicture(keys.firstOrNull(), keys.toList()) { withContext(BackgroundWork.livePreview) { runCatching(compute).getOrNull() } }

/**
 * Encodes [image]'s preview made into a [outWidth] × [outHeight] picture by [shape] (resize and fit), as [format] at
 * [quality], and scales the size up to the full picture. Sizes from a sample are close, not exact, hence "About".
 */
internal fun estimateOutput(
    image: LoadedImage,
    outWidth: Int,
    outHeight: Int,
    format: ImageExportFormat,
    quality: Int,
    shape: (Bitmap, Int, Int) -> Bitmap = { b, w, h -> Bitmap.createScaledBitmap(b, w, h, true) },
): ImageEstimate {
    val (sample, k) = sampleFor(image, outWidth, outHeight, shape)
    val bytes = ImageToolsEngine.encodeBytes(sample, format, quality)
    if (sample !== image.preview) sample.recycle()
    return ImageEstimate(
        bytes = (bytes.size / (k * k)).toLong(),
        width = outWidth,
        height = outHeight,
        preview = BitmapFactory.decodeByteArray(bytes, 0, bytes.size),
        approximate = k < 0.999f
    )
}

/**
 * What Compress with a target size will produce: the engine's own search (keep the resolution while the quality can stay
 * at 40 or more, otherwise 80% smaller a step at a time), run on samples.
 */
internal fun estimateTargetSize(image: LoadedImage, maxSide: Int, format: ImageExportFormat, targetBytes: Long): ImageEstimate {
    var side = maxSide
    var last: ImageEstimate? = null
    repeat(8) { attempt ->
        val scale = side.toFloat() / max(image.width, image.height)
        val w = (image.width * scale).roundToInt().coerceAtLeast(1)
        val h = (image.height * scale).roundToInt().coerceAtLeast(1)
        val (sample, k) = sampleFor(image, w, h) { b, sw, sh -> Bitmap.createScaledBitmap(b, sw, sh, true) }
        val sampleTarget = (targetBytes * k * k).toLong().coerceAtLeast(1)
        val minQuality = if (side <= 320 || attempt == 7) 10 else 40
        val found = ImageToolsEngine.bestQualityWithin(sample, format, sampleTarget, minQuality)
        val bytes = found?.second ?: ImageToolsEngine.encodeBytes(sample, format, 10)
        if (sample !== image.preview) sample.recycle()
        last = ImageEstimate((bytes.size / (k * k)).toLong(), w, h, BitmapFactory.decodeByteArray(bytes, 0, bytes.size), k < 0.999f)
        if (found != null) return last
        val next = (side * 0.8f).toInt().coerceAtLeast(320)
        if (next == side) return last
        side = next
    }
    return last!!
}

/** The preview shaped to [w] × [h], or to the same proportions at the preview's own size when that is smaller; and the scale used. */
private fun sampleFor(image: LoadedImage, w: Int, h: Int, shape: (Bitmap, Int, Int) -> Bitmap): Pair<Bitmap, Float> {
    val previewPixels = image.preview.width.toFloat() * image.preview.height
    val k = minOf(1f, sqrt(previewPixels / (w.toFloat() * h)))
    val sw = (w * k).roundToInt().coerceAtLeast(1)
    val sh = (h * k).roundToInt().coerceAtLeast(1)
    val sample = if (sw == image.preview.width && sh == image.preview.height) image.preview else shape(image.preview, sw, sh)
    return sample to k
}

/** [source] fitted into, filled to or stretched over a [w] × [h] box, as Resize does it. */
internal fun shapeForFit(fit: ImageResizeFit): (Bitmap, Int, Int) -> Bitmap = { source, w, h ->
    when (fit) {
        ImageResizeFit.STRETCH, ImageResizeFit.FIT -> Bitmap.createScaledBitmap(source, w, h, true)
        ImageResizeFit.FILL -> {
            val k = maxOf(w.toFloat() / source.width, h.toFloat() / source.height)
            val gw = ceil(source.width * k).toInt().coerceAtLeast(w)
            val gh = ceil(source.height * k).toInt().coerceAtLeast(h)
            val grown = Bitmap.createScaledBitmap(source, gw, gh, true)
            val cut = Bitmap.createBitmap(grown, (gw - w) / 2, (gh - h) / 2, w, h)
            if (grown !== cut && grown !== source) grown.recycle()
            cut
        }
    }
}

/** "JPG", "PNG", "WebP"; "Image" for anything else. */
@Composable
internal fun formatLabel(format: ImageExportFormat?): String = when (format) {
    ImageExportFormat.JPEG -> "JPG"
    ImageExportFormat.PNG -> "PNG"
    ImageExportFormat.WEBP -> "WebP"
    null -> stringResource(R.string.img_tool_other_format)
}

/**
 * The picture large, in its own shape ([PictureFrame]), with Crop under it. When there is a [result], a
 * switch underneath shows Original or Result: the result is the real output of the chosen settings (on a sample), so
 * compression blur, a crop from Fill or a white background is seen before the tool runs.
 */
@Composable
internal fun ImagePreviewCard(
    image: LoadedImage?,
    result: ImageEstimate?,
    onCrop: (() -> Unit)?,
    loading: Boolean = false,
    /** The picture could not be read: says so instead of showing the loading animation for ever. */
    failed: Boolean = false
) {
    var showOriginal by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val resultPreview = result?.preview
        val shown = if (showOriginal || resultPreview == null) image?.preview else resultPreview
        val seeThrough = image?.transparent == true && shown?.hasAlpha() == true
        // The result's shape also while the original shows, so the switch below does not move under the finger.
        PictureFrame(resultPreview ?: image?.preview, 260.dp, seeThrough, Modifier.testTag("image-preview")) {
            if (shown != null) {
                Image(
                    shown.asImageBitmap(),
                    contentDescription = stringResource(if (shown === image?.preview) R.string.img_tool_original else R.string.img_tool_result),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (failed) {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        stringResource(R.string.img_tool_unreadable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                FileLoadingAnimation(size = 88.dp)
            }
        }
        // Under the picture, not on it: beside a tall one the frame is too narrow for a button with a long word.
        if (image != null && (onCrop != null || loading)) {
            // In large text the words have a line of their own (F992): beside the button they broke in the middle of a word. The line
            // stays once the result is there, so the button does not move each time a choice is made.
            val large = isLargeText()
            val status = @Composable { modifier: Modifier ->
                Text(
                    if (loading) stringResource(R.string.img_tool_estimating) else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = modifier
                )
            }
            if (large && (loading || result != null)) status(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (large) Spacer(Modifier.weight(1f)) else status(Modifier.weight(1f))
                if (onCrop != null) {
                    FilledTonalButton(onClick = onCrop, modifier = Modifier.heightIn(min = 48.dp).testTag("image-crop")) {
                        Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.img_tool_crop))
                    }
                }
            }
        }
        // There from the start, before there is a result to switch to: it came a moment later and moved the choices below it (F1035).
        if (image != null) {
            SegmentedChoice(
                options = listOf(false to stringResource(R.string.img_tool_result), true to stringResource(R.string.img_tool_original)),
                selected = showOriginal,
                onSelect = { showOriginal = it }
            )
        }
    }
}

/** A chequerboard behind the picture, so see-through areas read as see-through, not as white. */
@Composable
internal fun Modifier.chequerboard(): Modifier {
    val light = MaterialTheme.colorScheme.surfaceContainerLow
    val dark = MaterialTheme.colorScheme.surfaceContainerHighest
    return drawBehind {
        drawRect(light)
        val cell = 10.dp.toPx()
        var y = 0f
        var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) 0f else cell
            while (x < size.width) {
                drawRect(dark, topLeft = Offset(x, y), size = Size(cell, cell))
                x += cell * 2
            }
            y += cell
            row++
        }
    }
}

/**
 * Now → After, side by side: size, pixel size and format, with the change in size as a badge. [after] null while it
 * is being worked out.
 */
@Composable
internal fun BeforeAfterRow(context: Context, image: LoadedImage, after: ImageEstimate?, afterFormat: ImageExportFormat?) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        OutcomePair(now = {
            OutcomeColumn(
                label = stringResource(R.string.img_tool_now),
                size = formatBytes(context, image.meta.sizeBytes),
                detail = stringResource(R.string.img_tool_dims, image.width, image.height) + " · " + formatLabel(image.format)
            )
        }, after = {
            // What is said while waiting took two lines and the result one, so the choices below came up a line when it was there
            // (F1051). The picture's own line, the longest a result gets unless it is made larger, keeps the room in both states.
            val room = stringResource(R.string.img_tool_dims, image.width, image.height) + " · " + formatLabel(afterFormat)
            val size = after?.let { formatBytes(context, it.bytes) }
            OutcomeColumn(
                label = stringResource(R.string.img_tool_after),
                size = when {
                    size == null -> "…"
                    after.approximate -> stringResource(R.string.img_tool_about, size)
                    else -> size
                },
                detail = after?.let { stringResource(R.string.img_tool_dims, it.width, it.height) + " · " + formatLabel(afterFormat) },
                room = room
            )
            // Its room is kept while the size is worked out and when there is no change, so nothing below moves (F1035).
            val original = image.meta.sizeBytes
            if (original > 0) {
                val change = after?.let { ((it.bytes - original) * 100f / original).roundToInt() } ?: 0
                Spacer(Modifier.height(6.dp))
                if (change != 0) ChangeBadge(change) else Box(Modifier.alpha(0f).clearAndSetSemantics {}) { ChangeBadge(-50) }
            }
        })
    }
}

/** What there is [now] beside what comes [after], from one line; under each other in large text, where half a card is no room. */
@Composable
internal fun OutcomePair(now: @Composable () -> Unit, after: @Composable () -> Unit) {
    if (isLargeText()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column { now() }
            Column { after() }
        }
    } else Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) { now() }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 8.dp).size(20.dp)
        )
        Column(Modifier.weight(1f)) { after() }
    }
}

@Composable
internal fun OutcomeColumn(
    label: String, size: String, /** Null while it is worked out: said to a screen reader, not shown. */ detail: String?, modifier: Modifier = Modifier,
    /** A text whose height [detail] always has at least. */ room: String? = null,
    /** And one for [size]: "12 pages" can take two lines where "…" takes one. */ sizeRoom: String? = null
) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            val line = @Composable { text: String, modifier: Modifier ->
                Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = modifier)
            }
            if (sizeRoom != null) line(sizeRoom, Modifier.alpha(0f).clearAndSetSemantics {})
            line(size, Modifier)
        }
        Box {
            val waiting = stringResource(R.string.img_tool_estimating)
            val line = @Composable { text: String, modifier: Modifier ->
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, modifier = modifier)
            }
            if (room != null) line(room, Modifier.alpha(0f).clearAndSetSemantics { if (detail == null) contentDescription = waiting })
            if (detail != null) line(detail, Modifier)
        }
    }
}

/** "62% smaller" in green, or "12% larger" in the error colour. */
@Composable
internal fun ChangeBadge(changePercent: Int) {
    val smaller = changePercent < 0
    // The dark green is 3:1 on a dark card: there the theme's bright green is used (F805).
    val green = if (isDarkTheme()) ScanProTheme.colors.scanLine else Color(0xFF1B7F4B)
    val background = if (smaller) green.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer
    val foreground = if (smaller) green else MaterialTheme.colorScheme.onErrorContainer
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(background).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(
            if (smaller) stringResource(R.string.img_tool_smaller, -changePercent) else stringResource(R.string.img_tool_larger, changePercent),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = foreground
        )
    }
}

/** A notice on a tinted card: a warning that is not an error (white background, enlarging). */
@Composable
internal fun ImageToolNotice(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}
