package com.example.scanpro.feature.idshare

import com.example.scanpro.feature.tools.moreBelowFade
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import com.example.scanpro.R
import com.example.scanpro.feature.tools.ChoiceCards
import com.example.scanpro.feature.tools.ChoiceOption
import com.example.scanpro.imaging.IdShare
import java.text.SimpleDateFormat
import kotlin.coroutines.cancellation.CancellationException
import java.util.Date
import com.example.scanpro.core.designsystem.MainButton

/** The ID preview's choices (S18) and, when sharing, its privacy options (D4). */
@Stable
class IdPreviewState(initialPurpose: String = "", sides: Int = 2, passport: Boolean = false, initialSheet: IdShare.Sheet? = null) {
    /** Side by side is for the front and back of a card; a passport's pages and a single side keep their own layouts. */
    val offersSideBySide = sides == 2 && !passport

    /**
     * What is on the page: [initialSheet], else a card's two sides side by side, filling the width. A passport's real size
     * is the data page (125 mm), not ID-1; pages start one per page.
     */
    var sheet by mutableStateOf(
        initialSheet ?: if (offersSideBySide) IdShare.Sheet(layout = IdShare.Layout.SIDE_BY_SIDE, size = IdShare.Size.FILL)
        else IdShare.Sheet(
            layout = if (sides > 2 || passport) IdShare.Layout.SEPARATE else IdShare.Layout.ONE_PAGE,
            realLongMm = if (passport) IdShare.ID3_LONG_MM else IdShare.ID1_LONG_MM,
        )
    )
    var hideNumbers by mutableStateOf(false)
    var masks by mutableStateOf(List(sides) { emptyList<IdShare.Box>() })
    /** Null until the numbers were looked for once; then whether the look is still running. */
    var finding by mutableStateOf<Boolean?>(null)
    /** Review M2: the last look for numbers failed (OCR not ready or an error); "Hide numbers" covers nothing yet. */
    var findFailed by mutableStateOf(false)
        private set
    /** After a failed look: the person chose to share with the numbers visible. */
    var shareUnhiddenConfirmed by mutableStateOf(false)
    /** Bumped by Retry so the look runs again. */
    var findAttempt by mutableIntStateOf(0)
        private set
    var watermark by mutableStateOf(false)
    var purpose by mutableStateOf(initialPurpose)
    var stripDetails by mutableStateOf(true)

    /** A tap at ([x], [y]) (0 to 1) on side [side]: removes the box there, or adds one centred on the tap. */
    fun toggleMask(side: Int, x: Float, y: Float) {
        val current = masks.getOrNull(side) ?: return
        val hit = current.lastOrNull { it.contains(x, y) }
        val next = if (hit != null) current - hit else current + IdShare.Box(
            (x - NEW_BOX_W / 2).coerceIn(0f, 1f - NEW_BOX_W), (y - NEW_BOX_H / 2).coerceIn(0f, 1f - NEW_BOX_H),
            (x + NEW_BOX_W / 2).coerceIn(NEW_BOX_W, 1f), (y + NEW_BOX_H / 2).coerceIn(NEW_BOX_H, 1f),
        )
        masks = masks.toMutableList().also { it[side] = next }
    }

    /**
     * Review M2: fails closed. With "Hide numbers" on and the look for numbers failed, Share waits until the person
     * covers something by hand or confirms sharing with the numbers visible.
     */
    val canConfirm: Boolean
        get() = finding != true && !(hideNumbers && findFailed && masks.all { it.isEmpty() } && !shareUnhiddenConfirmed)

    /**
     * Looks for numbers and dates on each of [sides] sides with [find]. A failure is shown (no silent "0 boxes"); a cancel (the
     * switch turned off meanwhile) leaves the look undone so turning it on again looks again.
     */
    suspend fun findNumbers(sides: Int, find: suspend (Int) -> List<com.example.scanpro.model.OcrWord>) {
        if (!hideNumbers || finding != null) return
        finding = true
        findFailed = false
        try {
            masks = (0 until sides).map { i -> IdShare.findSensitiveMasks(find(i)) }
            finding = false
        } catch (e: CancellationException) {
            finding = null
            throw e
        } catch (e: Exception) {
            findFailed = true
            finding = false
        }
    }

    /** Retry after a failed look. */
    fun retryFind() {
        finding = null
        findFailed = false
        shareUnhiddenConfirmed = false
        findAttempt++
    }

    fun request(watermarkText: String?) = IdShare.Request(
        sheet = sheet,
        masks = if (hideNumbers) masks else emptyList(),
        watermark = watermarkText.takeIf { watermark },
        stripDetails = stripDetails,
    )

    private companion object {
        const val NEW_BOX_W = 0.3f
        const val NEW_BOX_H = 0.1f
    }
}

/** "For <purpose> only · 18 Dec 2026", or "Copy · 18 Dec 2026" with no purpose typed. */
@Composable
fun idWatermarkText(purpose: String, timeMillis: Long = System.currentTimeMillis()): String {
    val locale = LocalConfiguration.current.locales[0]
    val day = SimpleDateFormat("d MMM yyyy", locale).format(Date(timeMillis))
    return if (purpose.isBlank()) stringResource(R.string.id_share_watermark_plain, day)
    else stringResource(R.string.id_share_watermark_text, purpose.trim(), day)
}

/** The purpose typed and the layout picked last time, kept on this phone only. */
object IdSharePrefs {
    private const val FILE = "id_share"
    private const val PURPOSE = "purpose"
    private const val LAYOUT = "two_sides_layout"
    private const val SIZE = "two_sides_size"
    fun purpose(context: Context): String = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(PURPOSE, "").orEmpty()
    fun savePurpose(context: Context, purpose: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(PURPOSE, purpose.trim().take(60)) }
    }

    /** The layout and size the last shared two-sided copy had; null (side by side) until one was shared. */
    fun sheet(context: Context): IdShare.Sheet? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val layout = IdShare.Layout.entries.firstOrNull { it.name == prefs.getString(LAYOUT, null) } ?: return null
        val size = IdShare.Size.entries.firstOrNull { it.name == prefs.getString(SIZE, null) } ?: return null
        return IdShare.Sheet(layout = layout, size = size)
    }
    fun saveSheet(context: Context, sheet: IdShare.Sheet) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(LAYOUT, sheet.layout.name); putString(SIZE, sheet.size.name) }
    }
}

/**
 * Full-screen preview of the ID page(s). Closing it (the cross, Back) keeps editing and saves nothing. With
 * [findWords] (the share path) the privacy options show; it reads side [index]'s words on the phone for "Hide numbers".
 */
@Composable
fun IdPreviewDialog(
    sides: List<Bitmap>,
    state: IdPreviewState,
    confirmLabel: String,
    onConfirm: (IdShare.Request) -> Unit,
    onClose: () -> Unit,
    findWords: (suspend (Int) -> List<com.example.scanpro.model.OcrWord>)? = null,
    /** Opens the crop of one side's photo (F1008); null where the photos are not there. */
    onCropSide: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val words by rememberUpdatedState(findWords)
    LaunchedEffect(state.hideNumbers, state.findAttempt) {
        val find = words ?: return@LaunchedEffect
        state.findNumbers(sides.size, find)
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val images = remember(sides) { sides.map { it.asImage() } }
        val text = idWatermarkText(state.purpose)
        IdPreviewContent(images, state, findWords != null, confirmLabel, {
            if (findWords != null && state.watermark) IdSharePrefs.savePurpose(context, state.purpose)
            onConfirm(state.request(text))
        }, onClose, onCropSide)
    }
}

private fun Bitmap.asImage(): ImageBitmap = asImageBitmap()

/** The preview's content, without the dialog window (the layout tests render this). */
@Composable
fun IdPreviewContent(
    sides: List<ImageBitmap>,
    state: IdPreviewState,
    shareOptions: Boolean,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    onCropSide: ((Int) -> Unit)? = null,
) {
    val watermarkText = idWatermarkText(state.purpose)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("idPreviewClose")) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.id_preview_close))
                }
                Text(
                    stringResource(R.string.id_preview_title), style = MaterialTheme.typography.titleLarge,
                    maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("idPreviewTitle"),
                )
            }
            val scroll = rememberScrollState()
            Column(
                Modifier.weight(1f).fillMaxWidth().moreBelowFade(scroll, MaterialTheme.colorScheme.surface).verticalScroll(scroll).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IdPages(sides, state, if (shareOptions && state.watermark) watermarkText else null)
                if (onCropSide != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sides.indices.forEach { side ->
                        OutlinedButton(
                            onClick = { onCropSide(side) },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("idPreviewCrop$side"),
                        ) {
                            val words = when {
                                sides.size == 1 -> stringResource(R.string.id_crop_card)
                                state.offersSideBySide -> stringResource(if (side == 0) R.string.id_crop_front else R.string.id_crop_back)
                                else -> stringResource(R.string.id_crop_page, side + 1)
                            }
                            if (sides.size < 3) {
                                Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(words, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                Text(stringResource(R.string.id_preview_drag_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // One side has nothing to lay out: one page either way.
                if (sides.size > 1) {
                    Text(stringResource(R.string.id_preview_layout), style = MaterialTheme.typography.titleSmall)
                    ChoiceCards(
                        listOfNotNull(
                            if (state.offersSideBySide) ChoiceOption(IdShare.Layout.SIDE_BY_SIDE, stringResource(R.string.id_preview_side_by_side)) else null,
                            ChoiceOption(
                                IdShare.Layout.ONE_PAGE,
                                stringResource(if (state.offersSideBySide) R.string.id_preview_front_above_back else R.string.id_preview_one_page),
                            ),
                            ChoiceOption(IdShare.Layout.SEPARATE, stringResource(R.string.id_preview_separate)),
                        ),
                        state.sheet.layout, { state.sheet = state.sheet.copy(layout = it, moved = emptyMap()) },
                        Modifier.testTag("idPreviewLayout"),
                    )
                }
                if (IdShare.layoutFor(state.sheet, sides.size) == IdShare.Layout.SIDE_BY_SIDE) {
                    SwitchRow(stringResource(R.string.id_preview_two_copies), stringResource(R.string.id_preview_two_copies_hint), state.sheet.copies >= 2, "idPreviewCopies") {
                        state.sheet = state.sheet.copy(copies = if (it) 2 else 1, moved = emptyMap())
                    }
                }
                Text(stringResource(R.string.id_preview_size), style = MaterialTheme.typography.titleSmall)
                ChoiceCards(
                    listOf(
                        ChoiceOption(IdShare.Size.REAL, stringResource(R.string.id_preview_real_size)),
                        ChoiceOption(IdShare.Size.FILL, stringResource(R.string.id_preview_fill)),
                    ),
                    state.sheet.size, { state.sheet = state.sheet.copy(size = it, moved = emptyMap()) },
                    Modifier.testTag("idPreviewSize"),
                )
                if (shareOptions) {
                    SwitchRow(stringResource(R.string.id_share_hide_numbers), stringResource(R.string.id_share_hide_numbers_hint), state.hideNumbers, "idShareHide") {
                        state.hideNumbers = it
                    }
                    if (state.hideNumbers && state.findFailed && state.finding != true) {
                        FindFailedNotice(state)
                    } else if (state.hideNumbers) {
                        Text(
                            if (state.finding == true) stringResource(R.string.id_share_finding_numbers)
                            else stringResource(R.string.id_share_boxes_found, state.masks.sumOf { it.size }),
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("idShareBoxes"),
                        )
                    }
                    SwitchRow(stringResource(R.string.id_share_watermark), null, state.watermark, "idShareWatermark") { state.watermark = it }
                    if (state.watermark) {
                        OutlinedTextField(
                            value = state.purpose, onValueChange = { state.purpose = it.take(60) },
                            label = { Text(stringResource(R.string.id_share_purpose)) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("idSharePurpose"),
                        )
                    }
                    SwitchRow(stringResource(R.string.id_share_strip), stringResource(R.string.id_share_strip_hint), state.stripDetails, "idShareStrip") {
                        state.stripDetails = it
                    }
                }
                Spacer(Modifier.requiredHeight(4.dp))
            }
            MainButton(
                onClick = onConfirm, enabled = state.canConfirm,
                modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("idPreviewConfirm")
            ) { Text(confirmLabel, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Review M2: the numbers could not be read; Retry, cover them by hand, or share them visible on purpose. */
@Composable
private fun FindFailedNotice(state: IdPreviewState) {
    Column(Modifier.fillMaxWidth().testTag("idShareFindFailed"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.id_share_find_failed), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = state::retryFind,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("idShareRetryFind"),
            ) { Text(stringResource(R.string.id_share_find_retry), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (state.masks.all { it.isEmpty() }) {
                OutlinedButton(
                    onClick = { state.shareUnhiddenConfirmed = true },
                    enabled = !state.shareUnhiddenConfirmed,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("idShareUnhidden"),
                ) { Text(stringResource(R.string.id_share_unhidden), maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** The page(s) at a bounded height: sides drawn where [IdShare.place] puts them, draggable; boxes and watermark on top. */
@Composable
private fun IdPages(sides: List<ImageBitmap>, state: IdPreviewState, watermark: String?) {
    val aspects = sides.map { it.width.toFloat() / it.height.coerceAtLeast(1) }
    val pages = IdShare.pageCount(state.sheet, sides.size)
    BoxWithConstraints(Modifier.fillMaxWidth().requiredHeight(PAGES_HEIGHT).testTag("idPreviewPages"), contentAlignment = Alignment.Center) {
        val gap = 8.dp
        val byWidth = (maxWidth - gap * (pages - 1)) / pages
        val pageWidth: Dp = minOf(byWidth, PAGES_HEIGHT * (IdShare.PAGE_WIDTH_MM / IdShare.PAGE_HEIGHT_MM))
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            repeat(pages) { index ->
                IdPage(index, pages, sides, aspects, state, watermark, pageWidth)
            }
        }
    }
}

@Composable
private fun IdPage(index: Int, pages: Int, sides: List<ImageBitmap>, aspects: List<Float>, state: IdPreviewState, watermark: String?, width: Dp) {
    val height = width * (IdShare.PAGE_HEIGHT_MM / IdShare.PAGE_WIDTH_MM)
    val dpPerMm = width / IdShare.PAGE_WIDTH_MM
    val placed = IdShare.place(state.sheet, aspects).filter { it.page == index }
    val pageLabel = stringResource(R.string.id_preview_page, index + 1, pages)
    val sideLabels = listOf(stringResource(R.string.id_preview_side_front), stringResource(R.string.id_preview_side_back))
    val currentState by rememberUpdatedState(state)
    val edges = IdShare.drawsEdges(state.sheet, sides.size)
    // The second row's pieces have their own names: the first row's stay what they were.
    fun copyTag(copy: Int) = if (copy == 0) "" else "_copy$copy"
    Box(
        Modifier.requiredSize(width, height).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            .semantics { contentDescription = pageLabel }.testTag("idPreviewPage$index")
            .pointerInput(index, aspects) {
                val pxPerMm = size.width / IdShare.PAGE_WIDTH_MM
                var dragging: Int? = null
                detectDragGestures(
                    onDragStart = { at -> dragging = sideAt(currentState, aspects, index, at, pxPerMm)?.first },
                    onDragEnd = { dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, amount ->
                    val side = dragging ?: return@detectDragGestures
                    change.consume()
                    currentState.sheet = IdShare.drag(currentState.sheet, aspects, side, amount.x / pxPerMm, amount.y / pxPerMm)
                }
            }
            .pointerInput(index, aspects) {
                val pxPerMm = size.width / IdShare.PAGE_WIDTH_MM
                detectTapGestures { at ->
                    if (!currentState.hideNumbers) return@detectTapGestures
                    val (side, point) = sideAt(currentState, aspects, index, at, pxPerMm) ?: return@detectTapGestures
                    currentState.toggleMask(side, point.x, point.y)
                }
            }
    ) {
        placed.forEach { p ->
            val r = p.rect
            Box(Modifier.offset(dpPerMm * r.left, dpPerMm * r.top).requiredSize(dpPerMm * r.width, dpPerMm * r.height).testTag("idPreviewSide${p.side}${copyTag(p.copy)}")) {
                Image(
                    sides[p.side], contentDescription = sideLabels.getOrNull(p.side), contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize().then(if (edges) Modifier.border(0.5.dp, Color(0xFFD8DCE6)) else Modifier),
                )
            }
        }
        if (watermark != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { IdShare.drawWatermark(it.nativeCanvas, size.width.toInt(), size.height.toInt(), watermark) }
            }
        }
        if (state.hideNumbers) placed.forEach { p ->
            val r = p.rect
            state.masks.getOrNull(p.side).orEmpty().forEachIndexed { i, box ->
                Box(
                    Modifier.offset(dpPerMm * (r.left + box.left * r.width), dpPerMm * (r.top + box.top * r.height))
                        .size(dpPerMm * ((box.right - box.left) * r.width), dpPerMm * ((box.bottom - box.top) * r.height))
                        .background(Color.Black).testTag("idMask${p.side}_$i${copyTag(p.copy)}")
                )
            }
        }
    }
}

/** The side under [at] (page pixels) and where on it (0 to 1), or null. */
private fun sideAt(state: IdPreviewState, aspects: List<Float>, page: Int, at: Offset, pxPerMm: Float): Pair<Int, Offset>? {
    val x = at.x / pxPerMm
    val y = at.y / pxPerMm
    val hit = IdShare.place(state.sheet, aspects).lastOrNull { it.page == page && x in it.rect.left..it.rect.right && y in it.rect.top..it.rect.bottom }
        ?: return null
    return hit.side to Offset((x - hit.rect.left) / hit.rect.width, (y - hit.rect.top) / hit.rect.height)
}

private val PAGES_HEIGHT = 300.dp
