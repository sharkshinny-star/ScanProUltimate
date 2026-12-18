package com.example.scanpro.feature.document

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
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
    var allPages by rememberSaveable(page.id) { mutableStateOf(false) }
    var brightness by rememberSaveable(page.id, page.adjustments) { mutableFloatStateOf(page.adjustments.brightness) }
    var contrast by rememberSaveable(page.id, page.adjustments) { mutableFloatStateOf(page.adjustments.contrast) }
    var saturation by rememberSaveable(page.id, page.adjustments) { mutableFloatStateOf(page.adjustments.saturation) }
    var removeShadows by rememberSaveable(page.id, page.adjustments) { mutableStateOf(page.adjustments.removeShadows) }
    var removeFingers by rememberSaveable(page.id, page.adjustments) { mutableStateOf(page.adjustments.removeFingers) }
    var enhance by rememberSaveable(page.id, page.adjustments) { mutableStateOf(page.adjustments.enhance) }
    var penInk by rememberSaveable(page.id, page.adjustments) { mutableStateOf(page.adjustments.penInk) }
    val enhanceOriginal = page.filter == PageFilter.ORIGINAL
    val adjustments = PageAdjustments(brightness, contrast, saturation, removeShadows, removeFingers, enhance = enhance, penInk = penInk).normalized()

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
    }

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
        value = withContext(BackgroundWork.previews) {
            runCatching {
                ImageProcessor.renderLookPreview(
                    warpedBase = prepared,
                    filter = page.filter,
                    adjustments = adjustments,
                    annotations = page.annotations
                )
            }.getOrNull()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.doc_adjustments_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // Preview on a tonal desk, matching the page in the editor.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(10.dp)
                        .sizeIn(minHeight = 120.dp, maxHeight = 300.dp),
                    contentAlignment = Alignment.Center
                ) {
                    preview?.let { bitmap ->
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.doc_adjustment_preview),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Fit
                        )
                    } ?: FileLoadingAnimation(Modifier.padding(24.dp))
                }

                Spacer(Modifier.height(8.dp))
                CleanupSwitch(
                    title = stringResource(R.string.settings_enhance_title),
                    subtitle = stringResource(if (enhanceOriginal) R.string.scan_review_enhance_original else R.string.settings_enhance_body),
                    checked = enhance && !enhanceOriginal,
                    enabled = !enhanceOriginal,
                    modifier = Modifier.testTag("adjustments_enhance")
                ) { enhance = it }
                CleanupSwitch(stringResource(R.string.doc_remove_shadows), stringResource(R.string.doc_remove_shadows_hint), removeShadows) { removeShadows = it }
                CleanupSwitch(stringResource(R.string.doc_remove_fingers), stringResource(R.string.doc_remove_fingers_hint), removeFingers) { removeFingers = it }
                PenInkRow(penInk, Modifier.testTag("adjustments_pen_ink")) { penInk = it }
                if (pageCount > 1) {
                    CleanupSwitch(pluralStringResource(R.plurals.doc_clean_up_all_pages, pageCount, pageCount), stringResource(R.string.doc_clean_up_all_pages_hint), allPages) { allPages = it }
                }
                AdjustmentSlider(stringResource(R.string.doc_brightness), false, brightness, -1f..1f) { brightness = it }
                AdjustmentSlider(stringResource(R.string.doc_contrast), true, contrast, 0.6f..1.6f) { contrast = it }
                AdjustmentSlider(stringResource(R.string.doc_saturation), true, saturation, 0f..2f) { saturation = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(adjustments, allPages) }) { Text(stringResource(R.string.common_apply)) }
        },
        dismissButton = {
            TextButton(onClick = {
                brightness = 0f
                contrast = 1f
                saturation = 1f
                removeShadows = false
                removeFingers = false
                penInk = PenInk.NONE
                enhance = PageAdjustments.DEFAULT.enhance
            }) { Text(stringResource(R.string.common_reset)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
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
