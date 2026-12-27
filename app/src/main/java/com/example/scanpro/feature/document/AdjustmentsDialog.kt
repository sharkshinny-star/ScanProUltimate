package com.example.scanpro.feature.document

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import com.example.scanpro.core.designsystem.scenes.PagePictureWait
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import androidx.compose.foundation.layout.displayCutoutPadding
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PenInk
import com.example.scanpro.model.ScanPage
import java.io.File
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.Dispatchers

/** Low-resolution live preview; full-resolution processing is committed only on Apply. */
@Composable
fun AdjustmentsDialog(
    page: ScanPage,
    pageCount: Int = 1,
    onDismiss: () -> Unit,
    /** The new settings, and whether the shadow and finger clean-up should go to every page. */
    onConfirm: (PageAdjustments, Boolean) -> Unit
) {
    var baseFailed by remember(page.id, page.sourcePath, page.rotationDegrees, page.crop) { mutableStateOf(false) }
    val base by produceState<Bitmap?>(
        initialValue = null,
        page.id,
        page.sourcePath,
        page.rotationDegrees,
        page.crop
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageProcessor.preparePreviewBase(
                    source = File(page.sourcePath),
                    manualRotationDegrees = page.rotationDegrees,
                    crop = page.crop,
                    maxDimension = 900
                )
            }.getOrNull()
        }
        baseFailed = value == null
    }
    AdjustmentsEditor(
        page = page,
        pageCount = pageCount,
        base = base,
        render = { prepared, adjustments ->
            runCatching {
                ImageProcessor.renderLookPreview(
                    warpedBase = prepared,
                    filter = page.filter,
                    adjustments = adjustments,
                    annotations = page.annotations
                )
            }.getOrNull()
        },
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        baseFailed = baseFailed
    )
}

/** Share of the editor's height the page preview takes: at least half (S15). */
internal const val ADJUST_PREVIEW_WEIGHT = 1.7f

/**
 * S15: the full-screen "Clean up" editor like the review's Filters editor: the page on the top half with hold-to-compare
 * Original, the sliders and switches below, Reset, and an "Apply to all N pages" card. [render] draws [base] with the
 * chosen settings (a seam so a test needs no OpenCV).
 */
@Composable
internal fun AdjustmentsEditor(
    page: ScanPage,
    pageCount: Int,
    base: Bitmap?,
    render: (Bitmap, PageAdjustments) -> Bitmap?,
    onDismiss: () -> Unit,
    onConfirm: (PageAdjustments, Boolean) -> Unit,
    findFingers: (Bitmap) -> Boolean = ImageProcessor::hasFingers,
    /** The page's picture could not be read, so [base] stays null. */
    baseFailed: Boolean = false
) {
    var allPages by rememberSaveable(page.id) { mutableStateOf(false) }
    var brightness by rememberSaveable(page.id, page.adjustments) { mutableFloatStateOf(page.adjustments.brightness) }
    var contrast by rememberSaveable(page.id, page.adjustments) { mutableFloatStateOf(page.adjustments.contrast) }
    var saturation by rememberSaveable(page.id, page.adjustments) { mutableFloatStateOf(page.adjustments.saturation) }
    var removeShadows by rememberSaveable(page.id, page.adjustments) { mutableStateOf(page.adjustments.removeShadows) }
    var removeFingers by rememberSaveable(page.id, page.adjustments) { mutableStateOf(page.adjustments.removeFingers) }
    var penInk by rememberSaveable(page.id, page.adjustments) { mutableStateOf(page.adjustments.penInk) }
    var comparing by remember { mutableStateOf(false) }
    // Remove fingers looks for a finger first: with none on the page it says so and goes back off.
    var checkFingers by remember { mutableStateOf(false) }
    var noFingers by remember { mutableStateOf(false) }
    LaunchedEffect(checkFingers, base) {
        val prepared = base
        if (!checkFingers || prepared == null) return@LaunchedEffect
        val found = withContext(BackgroundWork.previews) { findFingers(prepared) }
        checkFingers = false
        noFingers = !found
        if (!found && !allPages) removeFingers = false
    }
    val adjustments = PageAdjustments(brightness, contrast, saturation, removeShadows, removeFingers, penInk = penInk).normalized()

    val preview by produceState<Bitmap?>(
        initialValue = null,
        base,
        page.filter,
        adjustments,
        page.annotations
    ) {
        val prepared = base ?: return@produceState
        // Avoid spawning look work for every tiny slider movement while keeping discrete switch taps responsive.
        if (value != null) delay(40.milliseconds)
        value = withContext(BackgroundWork.previews) { render(prepared, adjustments) }
    }

    val guard = rememberLeaveGuard({ adjustments != page.adjustments.normalized() }, onDismiss, onSave = { onConfirm(adjustments, allPages) })
    Dialog(onDismissRequest = guard::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = guard::close, modifier = Modifier.size(48.dp).testTag("adjust-close")) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                    }
                    Text(
                        stringResource(R.string.doc_adjustments_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() }
                    )
                    Button(onClick = { onConfirm(adjustments, allPages) }, modifier = Modifier.heightIn(min = 48.dp).testTag("adjust-apply")) {
                        Text(stringResource(R.string.common_apply), maxLines = 2, textAlign = TextAlign.Center)
                    }
                }
                // The top half: the page on a tonal desk. Hold the chip to see the untouched original.
                Box(
                    Modifier
                        .weight(ADJUST_PREVIEW_WEIGHT)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .testTag("adjust-preview"),
                    contentAlignment = Alignment.Center
                ) {
                    val shown = if (comparing) base ?: preview else preview
                    if (shown != null) {
                        val originalLabel = stringResource(R.string.img_tool_original)
                        val onText = stringResource(R.string.scan_review_state_on)
                        Image(
                            bitmap = shown.asImageBitmap(),
                            contentDescription = stringResource(R.string.doc_adjustment_preview),
                            modifier = Modifier.fillMaxSize().padding(10.dp),
                            contentScale = ContentScale.Fit
                        )
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).requiredHeight(48.dp).testTag("adjust-compare")
                        ) {
                            Box(
                                Modifier
                                    .requiredHeight(48.dp)
                                    .pointerInput(Unit) { detectTapGestures(onPress = { comparing = true; tryAwaitRelease(); comparing = false }) }
                                    // A screen reader cannot hold: its double tap switches the original on and off (F942).
                                    .semantics(mergeDescendants = true) {
                                        role = Role.Button
                                        if (comparing) stateDescription = onText
                                        onClick(label = originalLabel) { comparing = !comparing; true }
                                    }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) { Text(stringResource(R.string.doc_hold_compare), style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                        }
                    } else PagePictureWait(baseFailed, Modifier.padding(24.dp))
                }
                // The lower half scrolls: sliders, switches, Reset and the apply-to-all card.
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).testTag("adjust-controls")) {
                    AdjustmentSlider(stringResource(R.string.doc_brightness), false, brightness, -1f..1f) { brightness = it }
                    AdjustmentSlider(stringResource(R.string.doc_contrast), true, contrast, 0.6f..1.6f) { contrast = it }
                    AdjustmentSlider(stringResource(R.string.doc_saturation), true, saturation, 0f..2f) { saturation = it }
                    Spacer(Modifier.height(4.dp))
                    CleanupSwitch(stringResource(R.string.doc_remove_shadows), stringResource(R.string.doc_remove_shadows_hint), removeShadows) { removeShadows = it }
                    CleanupSwitch(stringResource(R.string.doc_remove_fingers), stringResource(if (noFingers) R.string.doc_no_fingers_found else R.string.doc_remove_fingers_hint), removeFingers) {
                        removeFingers = it
                        noFingers = false
                        checkFingers = it
                    }
                    PenInkRow(penInk, Modifier.testTag("adjustments_pen_ink")) { penInk = it }
                    if (pageCount > 1) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("adjust-all-card")
                        ) {
                            CleanupSwitch(
                                pluralStringResource(R.plurals.doc_apply_all_pages, pageCount, pageCount),
                                stringResource(R.string.doc_apply_all_pages_hint),
                                allPages,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            ) { allPages = it }
                        }
                    }
                    TextButton(
                        onClick = {
                            brightness = 0f
                            contrast = 1f
                            saturation = 1f
                            removeShadows = false
                            removeFingers = false
                            penInk = PenInk.NONE
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("adjust-reset")
                    ) { Text(stringResource(R.string.common_reset)) }
                }
            }
        }
    }
}

@Composable
private fun CleanupSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * W8-B: "Remove pen ink" with Off / Blue / Red / Both. A wrapping row of chips with a bounded size each, so it grows
 * downwards (never sideways) at a large font; the dialog's column scrolls.
 */
@Composable
internal fun PenInkRow(selected: PenInk, modifier: Modifier = Modifier, onChange: (PenInk) -> Unit) {
    val options = listOf(
        PenInk.NONE to stringResource(R.string.common_off),
        PenInk.BLUE to stringResource(R.string.r5_ink_blue),
        PenInk.RED to stringResource(R.string.r5_ink_red),
        PenInk.BOTH to stringResource(R.string.r5_ink_both)
    )
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(stringResource(R.string.r5_ink_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.r5_ink_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (ink, label) ->
                FilterChip(
                    selected = selected == ink,
                    onClick = { onChange(ink) },
                    label = { Text(label, maxLines = 2) },
                    modifier = Modifier.testTag("pen_ink_${ink.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
private fun AdjustmentSlider(
    label: String,
    /** Show the value as a percentage; brightness is a plain offset. */
    percent: Boolean,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val display = if (percent) stringResource(R.string.doc_percent_value, (value * 100).roundToInt()) else "${(value * 100).roundToInt()}"
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Text(display, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(value = value, onValueChange = onValueChange, valueRange = range, modifier = Modifier.semantics { contentDescription = label })
}
