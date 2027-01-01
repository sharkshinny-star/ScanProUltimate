package com.example.scanpro.feature.tools.image

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Flip
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.ui.rememberChangedFromStart
import com.example.scanpro.core.ui.rememberLivePicture
import com.example.scanpro.feature.tools.PREF_PASSPORT_COUNT
import com.example.scanpro.feature.tools.PREF_PASSPORT_FORM
import com.example.scanpro.feature.tools.PREF_PASSPORT_FORM_KB
import com.example.scanpro.feature.tools.PREF_PASSPORT_PAPER
import com.example.scanpro.feature.tools.PREF_PASSPORT_PDF
import com.example.scanpro.feature.tools.PREF_PASSPORT_SIZE
import com.example.scanpro.feature.tools.PageSizeCards
import com.example.scanpro.feature.tools.PageSizeOption
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.readToolInt
import com.example.scanpro.feature.tools.saveToolChoice
import com.example.scanpro.feature.tools.saveToolInt
import com.example.scanpro.imaging.ImageCropSpec
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.ImageLook
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.imaging.PassportBorder
import com.example.scanpro.imaging.PassportForm
import com.example.scanpro.imaging.PassportLayout
import com.example.scanpro.imaging.PassportPaper
import com.example.scanpro.imaging.PassportPhotoSize
import com.example.scanpro.imaging.PassportSheet
import com.example.scanpro.imaging.PassportSheetConfig
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext

private const val MAX_ZOOM = 4f

/**
 * Passport photos (F993, owner's request 2027-01-01): one picked picture, moved and zoomed in a frame of the photo's own
 * shape, coloured with the looks and sliders of Enhance photo, and laid 6, 9, 12 or 24 times on a sheet to print at its true
 * size. The sheet at the foot of the page is drawn from the same places as the saved one ([PassportSheet.layout]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PassportPhotosPage(
    context: Context,
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (PassportSheetConfig) -> Unit,
    lookFn: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = ImageProcessor::filterPhoto,
) {
    val load by rememberImageLoad(context, uri)
    val image = (load as? ImageLoad.Ready)?.image
    val unreadable = load is ImageLoad.Failed
    var size by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_PASSPORT_SIZE, PassportPhotoSize.MM_35_45)) }
    var paper by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_PASSPORT_PAPER, PassportPaper.A4)) }
    // What was asked for; a paper too small for it shows fewer, and a larger one brings it back.
    var wanted by rememberSaveable { mutableIntStateOf(readToolInt(context, PREF_PASSPORT_COUNT, PassportSheet.COUNTS, 6)) }
    var asPdf by rememberSaveable { mutableStateOf(readToolInt(context, PREF_PASSPORT_PDF, listOf(0, 1), 1) == 1) }
    var cutLines by rememberSaveable { mutableStateOf(true) }
    var border by rememberSaveable { mutableStateOf(PassportBorder.NONE) }
    var borderColour by rememberSaveable { mutableIntStateOf(BORDER_COLOURS[0].first) }
    var look by rememberSaveable { mutableStateOf(ImageLook.ORIGINAL) }
    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var flip by rememberSaveable { mutableStateOf(false) }
    var brightness by rememberSaveable { mutableFloatStateOf(0f) }
    var contrast by rememberSaveable { mutableFloatStateOf(1f) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var centreX by rememberSaveable { mutableFloatStateOf(0.5f) }
    var centreY by rememberSaveable { mutableFloatStateOf(0.5f) }

    // One photo for an online form instead of a sheet (F1047).
    var forForm by rememberSaveable { mutableStateOf(readToolInt(context, PREF_PASSPORT_FORM, listOf(0, 1), 0) == 1) }
    var ownSize by rememberSaveable { mutableStateOf(false) }
    var ownWidth by rememberSaveable { mutableStateOf("") }
    var ownHeight by rememberSaveable { mutableStateOf("") }
    var formKb by rememberSaveable { mutableIntStateOf(readToolInt(context, PREF_PASSPORT_FORM_KB, PassportForm.SIZES_KB, 50)) }
    var ownKb by rememberSaveable { mutableStateOf<String?>(null) }
    val form = if (!forForm) null else {
        val (w, h) = PassportForm.pixelsOf(size)
        val kb = ownKb?.let { it.toIntOrNull() ?: 0 } ?: formKb
        if (ownSize) PassportForm.of(ownWidth.toIntOrNull(), ownHeight.toIntOrNull(), kb) else PassportForm.of(w, h, kb)
    }
    val ratio = form?.ratio ?: size.ratio

    val colours = ImageEnhanceConfig(look, rotation = rotation, flipHorizontal = flip, brightness = brightness, contrast = contrast)
    val made by rememberLivePicture(image, colours) { asked ->
        image?.preview?.let { source ->
            asked to withContext(BackgroundWork.livePreview) { runCatching { ImageToolsEngine.applyEnhance(source, asked, lookFn) }.getOrDefault(source) }
        }
    }
    val thumbs by rememberLookThumbs(image, colours, lookFn)
    val shown = made?.second
    val picture = remember(shown) { shown?.asImageBitmap() }
    val count = PassportSheet.fittingCount(size, wanted, paper)
    val layout = remember(size, count, paper) { PassportSheet.layout(size, count, paper) }

    fun cropOf(width: Int, height: Int) = PassportSheet.cropFor(width, height, ratio, zoom, centreX, centreY)
    fun moveTo(x: Float, y: Float, width: Int, height: Int) {
        // Kept where the picture's edge lets it, so dragging back answers at once.
        val c = PassportSheet.cropFor(width, height, ratio, zoom, x, y)
        centreX = (c.left + c.right) / 2f
        centreY = (c.top + c.bottom) / 2f
    }
    // The saved picture's own measures, turned as it is shown: the preview is a smaller copy.
    val fullWidth = image?.let { if (rotation % 180 == 0) it.width else it.height } ?: 1
    val fullHeight = image?.let { if (rotation % 180 == 0) it.height else it.width } ?: 1
    val soft = image != null && cropOf(fullWidth, fullHeight).let { cut ->
        if (form != null) (cut.right - cut.left) * fullWidth < form.widthPx * 0.7f else PassportSheet.looksSoft(fullWidth, fullHeight, cut, size)
    }

    // The photo stays in view while its colours are set below; a low screen or very large text has no room for that.
    val window = LocalConfiguration.current
    val pinned = window.screenHeightDp >= 560 && window.fontScale <= 1.3f
    val frame = @Composable {
        PhotoFrame(
            picture, unreadable, ratio, { w, h -> cropOf(w, h) }, border.widthMm / size.widthMm, Color(borderColour),
            onMove = { pan, by, frame, w, h ->
                val next = (zoom * by).coerceIn(1f, MAX_ZOOM)
                val c = cropOf(w, h)
                zoom = next
                moveTo(centreX - pan.x / frame.width * (c.right - c.left), centreY - pan.y / frame.height * (c.bottom - c.top), w, h)
            },
        )
    }

    ToolPage(
        title = stringResource(R.string.tools_card_passport),
        demoToolId = "passport_photo",
        onClose = onDismiss,
        unsaved = rememberChangedFromStart(look, rotation, flip, brightness, contrast, zoom, centreX, centreY, border, borderColour, ownWidth, ownHeight),
        actionLabel = stringResource(if (forForm) R.string.photo_form_action else R.string.tools_passport_action),
        onAction = {
            saveToolChoice(context, PREF_PASSPORT_SIZE, size)
            saveToolChoice(context, PREF_PASSPORT_PAPER, paper)
            saveToolInt(context, PREF_PASSPORT_COUNT, count)
            saveToolInt(context, PREF_PASSPORT_FORM, if (forForm) 1 else 0)
            saveToolInt(context, PREF_PASSPORT_FORM_KB, formKb)
            saveToolInt(context, PREF_PASSPORT_PDF, if (asPdf) 1 else 0)
            onConfirm(PassportSheetConfig(size, count, paper, colours, cropOf(fullWidth, fullHeight), cutLines, border, borderColour, asPdf, form))
        },
        actionEnabled = image != null && if (forForm) form != null else layout != null,
        actionSupport = if (unreadable) stringResource(R.string.img_tool_unreadable_short) else null,
        header = if (pinned) ({ Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { frame() } }) else null,
    ) {
        PickedFileRow(uri)
        SegmentedChoice(
            listOf(false to stringResource(R.string.photo_form_sheet), true to stringResource(R.string.photo_form_online)), forForm, { forForm = it },
            modifier = Modifier.testTag("passport-for"),
        )
        if (forForm) FormSizes(
            size, { size = it; ownSize = false }, ownSize, { ownSize = true }, ownWidth, { ownWidth = it }, ownHeight, { ownHeight = it },
            formKb, { formKb = it; ownKb = null }, ownKb, { ownKb = it }
        ) else ToolSection(stringResource(R.string.tools_passport_size)) {
            PageSizeCards(
                listOf(
                    PageSizeOption(PassportPhotoSize.MM_35_45, stringResource(R.string.tools_passport_size_passport), 35, 45),
                    PageSizeOption(PassportPhotoSize.INCH_2_2, stringResource(R.string.tools_passport_size_inch), 51, 51),
                    PageSizeOption(PassportPhotoSize.MM_25_35, stringResource(R.string.tools_passport_size_small), 25, 35)
                ),
                size, { size = it }
            )
            ToolHint(stringResource(R.string.tools_passport_size_note))
        }
        ToolSection(stringResource(R.string.tools_passport_position)) {
            if (!pinned) frame()
            ToolHint(stringResource(R.string.tools_passport_position_hint))
            EnhanceSlider(stringResource(R.string.tools_passport_zoom), stringResource(R.string.doc_percent_value, (zoom * 100).roundToInt()), zoom, 1f..MAX_ZOOM, "passport-zoom") {
                zoom = it
                moveTo(centreX, centreY, fullWidth, fullHeight)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { rotation = (rotation + 90) % 360; centreX = 0.5f; centreY = 0.5f },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("passport-rotate"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.img_crop_rotate), modifier = Modifier.padding(start = 8.dp))
                }
                FilterChip(
                    selected = flip,
                    // The face stays in the frame: what was on the left is now on the right.
                    onClick = { flip = !flip; centreX = 1f - centreX },
                    leadingIcon = { Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.img_crop_flip)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("passport-mirror"),
                )
                TextButton(
                    onClick = {
                        look = ImageLook.ORIGINAL; rotation = 0; flip = false; brightness = 0f; contrast = 1f
                        zoom = 1f; centreX = 0.5f; centreY = 0.5f
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("passport-reset"),
                ) { Text(stringResource(R.string.common_reset)) }
            }
            if (soft) ImageToolNotice(stringResource(if (forForm) R.string.photo_form_soft else R.string.tools_passport_soft), Modifier.testTag("passport-soft"))
        }
        ToolSection(stringResource(R.string.tools_passport_colours)) {
            LookStrip(look, thumbs, image?.transparent == true) { look = it }
            EnhanceSlider(stringResource(R.string.doc_brightness), "${(brightness * 100).roundToInt()}", brightness, -1f..1f, "passport-brightness") { brightness = it }
            EnhanceSlider(stringResource(R.string.doc_contrast), stringResource(R.string.doc_percent_value, (contrast * 100).roundToInt()), contrast, 0.6f..1.6f, "passport-contrast") { contrast = it }
        }
        ToolSection(stringResource(R.string.border_photo)) {
            SegmentedChoice(
                listOf(
                    PassportBorder.NONE to stringResource(R.string.border_none), PassportBorder.THIN to stringResource(R.string.border_thin),
                    PassportBorder.MEDIUM to stringResource(R.string.border_medium), PassportBorder.THICK to stringResource(R.string.border_thick)
                ),
                border, { border = it }
            )
            if (border != PassportBorder.NONE) ColourDots(BORDER_COLOURS, borderColour) { borderColour = it }
        }
        if (forForm) return@ToolPage
        ToolSection(stringResource(R.string.tools_passport_count)) {
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PassportSheet.COUNTS.forEach { n ->
                    FilterChip(
                        selected = count == n,
                        onClick = { wanted = n },
                        enabled = PassportSheet.layout(size, n, paper) != null,
                        label = { Text("$n", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 8.dp)) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("passport-count-$n"),
                    )
                }
            }
            if (PassportSheet.COUNTS.any { PassportSheet.layout(size, it, paper) == null }) ToolHint(stringResource(R.string.tools_passport_count_note))
        }
        ToolSection(stringResource(R.string.tools_passport_paper)) {
            PageSizeCards(
                listOf(
                    PageSizeOption(PassportPaper.A4, stringResource(R.string.data_page_size_a4), 210, 297),
                    PageSizeOption(PassportPaper.INCH_4_6, stringResource(R.string.tools_passport_paper_4_6), 102, 152),
                    PageSizeOption(PassportPaper.INCH_5_7, stringResource(R.string.tools_passport_paper_5_7), 127, 178)
                ),
                paper, { paper = it }
            )
            if (layout != null) SheetPicture(layout, count, picture, { w, h -> cropOf(w, h) }, cutLines, border.widthMm, Color(borderColour))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(value = cutLines, role = Role.Switch, onValueChange = { cutLines = it }).testTag("passport-lines"),
            ) {
                Text(stringResource(R.string.tools_passport_lines), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
                Switch(checked = cutLines, onCheckedChange = null)
            }
        }
        ToolSection(stringResource(R.string.tools_passport_save_as)) {
            SegmentedChoice(listOf(true to stringResource(R.string.tools_passport_pdf), false to stringResource(R.string.tools_passport_jpg)), asPdf, { asPdf = it })
            ToolHint(stringResource(R.string.tools_passport_print_note))
        }
    }
}

/** The size in pixels and the largest file an online form takes: the usual ones, or the form's own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormSizes(
    size: PassportPhotoSize, onSize: (PassportPhotoSize) -> Unit, own: Boolean, onOwn: () -> Unit,
    width: String, onWidth: (String) -> Unit, height: String, onHeight: (String) -> Unit,
    kb: Int, onKb: (Int) -> Unit, ownKb: String?, onOwnKb: (String) -> Unit,
) {
    ToolSection(stringResource(R.string.tools_passport_size)) {
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                PassportPhotoSize.MM_35_45 to stringResource(R.string.photo_form_mm, 35, 45), PassportPhotoSize.INCH_2_2 to stringResource(R.string.tools_passport_size_inch),
                PassportPhotoSize.MM_25_35 to stringResource(R.string.photo_form_mm, 25, 35)
            ).forEach { (one, label) -> FormChip(label, !own && size == one, "passport-form-${one.name}") { onSize(one) } }
            FormChip(stringResource(R.string.photo_form_own), own, "passport-form-own", onOwn)
        }
        if (own) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(width, onWidth, stringResource(R.string.photo_form_width), "passport-form-width", Modifier.weight(1f))
            NumberField(height, onHeight, stringResource(R.string.photo_form_height), "passport-form-height", Modifier.weight(1f))
        }
        val pixels = PassportForm.pixelsOf(size)
        ToolHint(
            if (!own) stringResource(R.string.photo_form_pixels, pixels.first, pixels.second)
            else stringResource(R.string.photo_form_range, PassportForm.SIDE_PX.first, PassportForm.SIDE_PX.last)
        )
    }
    ToolSection(stringResource(R.string.photo_form_largest)) {
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PassportForm.SIZES_KB.forEach { n -> FormChip("$n " + stringResource(R.string.tools_compress_unit_kb), ownKb == null && kb == n, "passport-form-kb-$n") { onKb(n) } }
            FormChip(stringResource(R.string.photo_form_own), ownKb != null, "passport-form-kb-own") { if (ownKb == null) onOwnKb("$kb") }
        }
        if (ownKb != null) NumberField(ownKb, onOwnKb, stringResource(R.string.tools_compress_img_target_kb), "passport-form-kb", Modifier.fillMaxWidth())
        ToolHint(stringResource(R.string.photo_form_note))
    }
}

@Composable
private fun FormChip(label: String, selected: Boolean, tag: String, onClick: () -> Unit) = FilterChip(
    selected = selected, onClick = onClick, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp).testTag(tag)
)

@Composable
private fun NumberField(value: String, onValue: (String) -> Unit, label: String, tag: String, modifier: Modifier) = OutlinedTextField(
    value = value, onValueChange = { typed -> if (typed.length <= 4 && typed.all { it in '0'..'9' }) onValue(typed) }, label = { Text(label) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier.testTag(tag)
)

/** [crop] of [picture], filling [at] .. [at] + [area]. */
private fun DrawScope.drawCut(picture: ImageBitmap, crop: ImageCropSpec, at: Offset, area: Size) {
    val left = (crop.left * picture.width).roundToInt().coerceIn(0, picture.width - 1)
    val top = (crop.top * picture.height).roundToInt().coerceIn(0, picture.height - 1)
    drawImage(
        picture,
        srcOffset = IntOffset(left, top),
        srcSize = IntSize(((crop.right - crop.left) * picture.width).roundToInt().coerceIn(1, picture.width - left), ((crop.bottom - crop.top) * picture.height).roundToInt().coerceIn(1, picture.height - top)),
        dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()),
        dstSize = IntSize(area.width.roundToInt().coerceAtLeast(1), area.height.roundToInt().coerceAtLeast(1)),
        filterQuality = FilterQuality.Medium,
    )
}

/** A frame [line] pixels thick just inside [area], as the engine draws it. */
private fun DrawScope.drawBorder(at: Offset, area: Size, line: Float, colour: Color) {
    if (line > 0f) drawRect(colour, at + Offset(line / 2f, line / 2f), Size(area.width - line, area.height - line), style = Stroke(line))
}

/** The photo in its own shape: one finger moves the picture under the frame, two make it bigger; an oval shows where the head goes. */
@Composable
private fun PhotoFrame(
    picture: ImageBitmap?,
    unreadable: Boolean,
    ratio: Float,
    crop: (width: Int, height: Int) -> ImageCropSpec,
    /** The border's thickness as a share of the photo's width; 0 for none. */
    borderShare: Float,
    borderColour: Color,
    onMove: (pan: Offset, zoom: Float, frame: IntSize, width: Int, height: Int) -> Unit,
) {
    val move by rememberUpdatedState(onMove)
    val now by rememberUpdatedState(picture)
    val words = stringResource(R.string.tools_passport_frame)
    val steps = listOf(
        stringResource(R.string.doc_move_left) to Offset(-1f, 0f), stringResource(R.string.doc_move_right) to Offset(1f, 0f),
        stringResource(R.string.a11y_move_up) to Offset(0f, -1f), stringResource(R.string.a11y_move_down) to Offset(0f, 1f)
    )
    val tallest = (LocalConfiguration.current.screenHeightDp * 0.34f).dp.coerceIn(160.dp, 300.dp)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // Room is left at the sides: a finger there scrolls the page.
        val width = minOf(tallest * ratio, maxWidth - 64.dp)
        Box(
            Modifier.requiredSize(width, width / ratio).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .pointerInput(Unit) { detectTransformGestures { _, pan, by, _ -> now?.let { move(pan, by, size, it.width, it.height) } } }
                .semantics {
                    contentDescription = words
                    customActions = steps.map { (label, way) ->
                        CustomAccessibilityAction(label) { now?.let { move(way * 20f, 1f, IntSize(200, 200), it.width, it.height) }; true }
                    }
                }
                .testTag("passport-frame"),
            contentAlignment = Alignment.Center,
        ) {
            when {
                picture != null -> Canvas(Modifier.matchParentSize()) {
                    drawCut(picture, crop(picture.width, picture.height), Offset.Zero, size)
                    drawBorder(Offset.Zero, size, borderShare * size.width, borderColour)
                    // A head is about three quarters of the photo's height.
                    val head = Size(size.height * 0.74f * 0.74f, size.height * 0.74f)
                    val at = Offset((size.width - head.width) / 2f, size.height * 0.1f)
                    drawOval(Color.Black.copy(alpha = 0.35f), at, head, style = Stroke(3.5.dp.toPx()))
                    drawOval(Color.White, at, head, style = Stroke(1.5.dp.toPx()))
                }
                unreadable -> Text(
                    stringResource(R.string.img_tool_unreadable), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp)
                )
                else -> FileLoadingAnimation(size = 72.dp)
            }
        }
    }
}

/** The sheet as it will be printed, small. */
@Composable
private fun SheetPicture(layout: PassportLayout, count: Int, picture: ImageBitmap?, crop: (width: Int, height: Int) -> ImageCropSpec, cutLines: Boolean, borderMm: Float, borderColour: Color) {
    val words = stringResource(R.string.tools_passport_sheet, count)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val ratio = layout.sheetWidthMm / layout.sheetHeightMm
        val width = minOf(240.dp * ratio, maxWidth, 300.dp)
        Canvas(
            Modifier.requiredSize(width, width / ratio).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                .semantics { contentDescription = words }.testTag("passport-sheet")
        ) {
            val mm = size.width / layout.sheetWidthMm
            layout.photos.forEach { p ->
                val at = Offset(p.left * mm, p.top * mm)
                val area = Size(p.width() * mm, p.height() * mm)
                if (picture != null) drawCut(picture, crop(picture.width, picture.height), at, area) else drawRect(Color(0xFFE2E5EA), at, area)
                drawBorder(at, area, borderMm * mm, borderColour)
                if (cutLines) drawRect(Color(0xFF999999), at, area, style = Stroke(1f))
            }
        }
    }
}
