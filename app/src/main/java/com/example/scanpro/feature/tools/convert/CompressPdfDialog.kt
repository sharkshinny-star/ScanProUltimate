package com.example.scanpro.feature.tools.convert

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import com.example.scanpro.feature.tools.ChoiceCard
import com.example.scanpro.data.prefs.ToolUiPrefs
import com.example.scanpro.feature.tools.ChoiceGroup
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.rememberPdfFacts
import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.ui.displayedKiloByte
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.imaging.CompressPdfEngine
import com.example.scanpro.imaging.CompressionPreset
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.scanpro.core.text.UserFacingException
import kotlinx.coroutines.CancellationException
import com.example.scanpro.feature.tools.PickedFileRow

/** Where Compress PDF keeps the level chosen last time, in the Tools preferences. */
private const val LAST_COMPRESS_PRESET = "last_compress_preset"

/**
 * Compress PDF (rebuilt, F210). Before anything runs the PDF is sampled ([CompressPdfEngine.estimate]): its biggest
 * pictures re-encoded and a page or two rendered at each level, so every level shows the size it is likely to give,
 * a text PDF says it will barely change instead of promising "60% smaller", and a scan shows its first page as the
 * chosen level will leave it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompressPdfDialog(
    context: Context,
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (preset: CompressionPreset, customTargetBytes: Long?) -> Unit
) {
    val facts by rememberPdfFacts(uri)
    // Starts on the level chosen last time (iLovePDF remembers it too): most people compress the same way every time.
    val toolPrefs = remember(context) { ToolUiPrefs(context) }
    var preset by rememberSaveable {
        mutableStateOf(
            CompressionPreset.entries.firstOrNull { it.name == toolPrefs.getString(LAST_COMPRESS_PRESET, null) } ?: CompressionPreset.BALANCED
        )
    }
    var isCustomTarget by rememberSaveable { mutableStateOf(false) }
    var targetInput by rememberSaveable { mutableStateOf("") }
    var targetUnit by rememberSaveable { mutableStateOf("KB") }

    // Worked out once per file, off the main thread (the engine moves to its own dispatcher).
    var estimateError by remember(uri) { mutableStateOf<Throwable?>(null) }
    val estimate by produceState<CompressPdfEngine.CompressEstimate?>(null, uri) {
        value = try {
            CompressPdfEngine.estimate(context, uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            estimateError = error
            null
        }
    }
    val est = estimate
    val failure = estimateError
    // A file that needs a password cannot be compressed: say so rather than fail at the end.
    val locked = failure is UserFacingException
    val originalSize = facts?.sizeBytes?.takeIf { it > 0 } ?: est?.originalBytes ?: 0L

    val customBytes: Long? = remember(targetInput, targetUnit) {
        // Same unit as the sizes the page shows (decimal kB/MB on Android 8+), or "170 KB" would be
        // rejected against a file shown as 171 kB.
        customTargetBytes(targetInput, targetUnit, displayedKiloByte())
    }

    val isTargetTooLarge = isCustomTarget && customBytes != null && originalSize > 0 && customBytes >= originalSize
    val isTargetMissing = isCustomTarget && (customBytes == null || customBytes <= 0)
    val presetBytes = est?.bytes?.get(preset)
    // What the chosen level is expected to give: the preset's estimate, or the target (the engine aims just under it),
    // or, when even the strongest setting stays above the target, the smallest it is likely to reach.
    val expected: Long? = when {
        est == null -> null
        !isCustomTarget -> presetBytes
        customBytes == null || isTargetTooLarge -> null
        else -> maxOf(customBytes, est.smallestBytes).coerceAtMost(est.originalBytes)
    }
    val noGain = !isCustomTarget && est != null && presetBytes != null && presetBytes >= est.originalBytes * 0.98
    val unreachable = isCustomTarget && est != null && customBytes != null && !isTargetTooLarge && est.smallestBytes > customBytes
    val textMayGo = isCustomTarget && est != null && customBytes != null && !isTargetTooLarge && compressTextMayGo(est, customBytes)

    val problem = when {
        locked -> failure?.message
        isTargetTooLarge -> stringResource(R.string.tools_compress_err_target_larger, formatBytes(context, originalSize))
        isCustomTarget && targetInput.isNotBlank() && isTargetMissing -> stringResource(R.string.tools_compress_err_target_positive)
        isTargetMissing -> stringResource(R.string.tools_compress_custom_target_hint)
        else -> null
    }
    // On its own and not inside ToolPage(…) as `problem ?: when { … }`: the Compose compiler then opened the page's window
    // again, scrolled to the top, whenever `problem` came or went (F1003).
    val support = when {
        problem != null -> problem
        est == null && failure == null -> stringResource(R.string.pages_compress_estimating)
        expected != null && originalSize > 0 && expected < originalSize ->
            stringResource(R.string.tools_compress_expected_summary, formatBytes(context, expected), formatBytes(context, originalSize), ((originalSize - expected) * 100 / originalSize).toInt().coerceIn(1, 99))
        else -> null
    }
    val previewBitmap = if (!isCustomTarget) est?.firstPage?.get(preset) else null
    val previewImage = remember(previewBitmap) { previewBitmap?.asImageBitmap() }

    ToolPage(
        title = stringResource(R.string.tools_card_compress),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_compress_pdf),
        onAction = {
            if (!isCustomTarget) toolPrefs.putString(LAST_COMPRESS_PRESET, preset.name)
            onConfirm(preset, if (isCustomTarget) customBytes else null)
        },
        actionEnabled = problem == null,
        actionIcon = Icons.Default.Compress,
        actionSupportIsHint = !locked && !isTargetTooLarge && targetInput.isBlank(),
        actionSupport = support,
        demoToolId = "compress"
    ) {
        PickedFileRow(uri)
        val image = previewImage
        // A scan's first page as the chosen level leaves it; a PDF with text keeps its pages as they are.
        val drawResult: (DrawScope.(androidx.compose.ui.geometry.Rect, Int) -> Unit)? =
            if (image == null) null else { page, index ->
              if (index == 0)
                drawImage(
                    image,
                    dstOffset = IntOffset(page.left.roundToInt(), page.top.roundToInt()),
                    dstSize = IntSize(page.width.roundToInt().coerceAtLeast(1), page.height.roundToInt().coerceAtLeast(1))
                )
            }
        PdfResultPreview(facts = facts, result = drawResult, uri = uri)
        // The engine's preview is the first page only; the other pages are squeezed the same way but not drawn here.
        if (est?.firstPage?.isNotEmpty() == true && (facts?.pageCount ?: 0) > 1) ToolHint(stringResource(R.string.tools_compress_page1_sample))
        val loaded = facts
        if (loaded != null) {
// As tall as it has been, so what is below stays put when a choice has less to say (F1003).
            var tallest by remember { mutableIntStateOf(0) }
            Box(Modifier.heightIn(min = with(LocalDensity.current) { tallest.toDp() }).onSizeChanged { if (it.height > tallest) tallest = it.height }, propagateMinConstraints = true) {
                PdfOutcomeRow(loaded, if (est == null || expected == null) null else PdfOutcome(pages = loaded.pageCount ?: est.pageCount, bytes = expected))
            }
        }
        ToolTour("compress", ready = est != null && !isCustomTarget)
        ToolSection(stringResource(R.string.pages_compress_level)) {
            ChoiceGroup {
                CompressionPreset.entries.forEach { item ->
                    val bytes = est?.bytes?.get(item)
                    ChoiceCard(
                        selected = !isCustomTarget && preset == item,
                        title = stringResource(item.labelRes),
                        subtitle = stringResource(item.descriptionRes),
                        onClick = { isCustomTarget = false; preset = item },
                        trailing = {
                            EstimateTag(
                                text = when {
                                    bytes == null -> "…"
                                    est != null && bytes >= est.originalBytes * 0.98 -> stringResource(R.string.pages_compress_no_change)
                                    else -> stringResource(R.string.tools_compress_estimated_tag, formatBytes(context, bytes))
                                },
                                selected = !isCustomTarget && preset == item
                            )
                        }
                    )
                }
                Box(Modifier.coachTarget("compress-size")) {
                    ChoiceCard(
                        selected = isCustomTarget,
                        title = stringResource(R.string.tools_compress_preset_custom),
                        subtitle = stringResource(R.string.tools_compress_preset_custom_desc),
                        onClick = {
                            isCustomTarget = !isCustomTarget
                            if (!isCustomTarget) targetInput = ""
                        }
                    )
                }
            }
            if (isCustomTarget) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetInput,
                        onValueChange = { text ->
                            if (text.length <= 8 && (text.isEmpty() || text.matches(Regex("""^\d*[.,]?\d*$""")))) targetInput = text
                        },
                        label = { Text(stringResource(R.string.tools_compress_custom_target_hint)) },
                        singleLine = true,
                        isError = isTargetTooLarge || (targetInput.isNotBlank() && isTargetMissing),
                        supportingText = {
                            when {
                                isTargetTooLarge -> Text(stringResource(R.string.tools_compress_err_target_larger, formatBytes(context, originalSize)))
                                targetInput.isNotBlank() && isTargetMissing -> Text(stringResource(R.string.tools_compress_err_target_positive))
                                customBytes != null && originalSize > 0 -> Text(
                                    stringResource(R.string.tools_compress_target_valid_hint, ((originalSize - customBytes) * 100 / originalSize).toInt().coerceIn(1, 99))
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    // T23: the unit as two chips under the field, not a cramped segmented control beside it.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("KB" to R.string.tools_compress_unit_kb, "MB" to R.string.tools_compress_unit_mb).forEach { (unit, label) ->
                            FilterChip(selected = targetUnit == unit, onClick = { targetUnit = unit }, label = { Text(stringResource(label)) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                // Sizes a person can pick without typing: the levels' own estimates, below the file's size.
                val suggestions = compressSizeSuggestions(displayedKiloByte())
                    .filter { originalSize <= 0 || it < originalSize * 0.9 }
                    .filter { est == null || it >= est.smallestBytes }
                    .takeLast(4)
                if (suggestions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        suggestions.forEach { bytes ->
                            val kb = (bytes / displayedKiloByte()).roundToInt()
                            // 1000 or 1024 per MB, as the phone shows sizes (C09): Android 7 counts in 1024s.
                            val perMb = displayedKiloByte().roundToInt()
                            FilterChip(
                                selected = customBytes == bytes,
                                onClick = {
                                    if (kb >= perMb && kb % perMb == 0) { targetUnit = "MB"; targetInput = (kb / perMb).toString() }
                                    else { targetUnit = "KB"; targetInput = kb.toString() }
                                },
                                label = { Text(formatBytes(context, bytes)) }
                            )
                        }
                    }
                }
                if (unreachable && est != null) ImageToolNotice(stringResource(R.string.pages_compress_target_unreachable, formatBytes(context, est.smallestBytes)))
                if (textMayGo) ImageToolNotice(stringResource(R.string.pages_compress_target_text_warning))
            }
        }
        // What the chosen level means for this file: under the levels, so choosing one never moves them (F1003).
        when {
            locked -> Unit
            failure != null -> ImageToolNotice(stringResource(R.string.pages_compress_estimate_failed))
            est == null -> Unit
            !isCustomTarget && est.hasText && est.imageBytes < est.originalBytes / 10 -> ImageToolNotice(stringResource(R.string.pages_compress_text_note))
            noGain -> ImageToolNotice(stringResource(R.string.pages_compress_no_gain))
            !isCustomTarget && !est.hasText -> ToolHint(stringResource(R.string.pages_compress_picture_note))
        }
        ToolHint(stringResource(R.string.tools_compress_note))
    }
}

/** The expected size on a level's card. */
@Composable
private fun EstimateTag(text: String, selected: Boolean) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1,
            softWrap = false
        )
    }
}

@get:StringRes
private val CompressionPreset.labelRes: Int
    get() = when (this) {
        CompressionPreset.HIGH -> R.string.tools_compress_preset_high
        CompressionPreset.BALANCED -> R.string.tools_compress_preset_balanced
        CompressionPreset.MAXIMUM -> R.string.tools_compress_preset_maximum
    }

@get:StringRes
private val CompressionPreset.descriptionRes: Int
    get() = when (this) {
        CompressionPreset.HIGH -> R.string.tools_compress_preset_high_desc
        CompressionPreset.BALANCED -> R.string.tools_compress_preset_balanced_desc
        CompressionPreset.MAXIMUM -> R.string.tools_compress_preset_maximum_desc
    }

/**
 * Whether a custom target of [target] bytes makes the engine rebuild the pages from pictures, so the text stops being
 * text (C08). A file with pictures keeps its text down to the smallest the picture pass can reach; a file with no
 * pictures to shrink loses it for any target below its size.
 */
internal fun compressTextMayGo(estimate: CompressPdfEngine.CompressEstimate, target: Long): Boolean =
    estimate.hasText && target < estimate.originalBytes && (estimate.imageBytes <= 0L || target < estimate.smallestBytes)

/** "1,500": a comma before exactly three digits groups thousands, unless the number starts with 0 ("0,500" is a half). */
private val THOUSANDS_COMMA = Regex("""^[1-9]\d{0,2},\d{3}$""")

/**
 * The typed custom target in bytes, [kiloByte] (1000 or 1024) per kB; null when [input] is not a number above zero.
 * Any comma that does not group thousands is a decimal comma, so "1,5" MB is one and a half megabytes.
 */
internal fun customTargetBytes(input: String, unit: String, kiloByte: Double): Long? {
    val typed = input.trim()
    val plain = if (typed.matches(THOUSANDS_COMMA)) typed.replace(",", "") else typed.replace(',', '.')
    val number = plain.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
    return if (unit == "MB") (number * kiloByte * kiloByte).toLong() else (number * kiloByte).toLong()
}

/** The target sizes offered as chips: 100, 200, 500 kB and 1, 2, 5 MB, counted [kiloByte] (1000 or 1024) per kB (C09). */
internal fun compressSizeSuggestions(kiloByte: Double): List<Long> =
    listOf(100.0, 200.0, 500.0).map { (it * kiloByte).toLong() } + listOf(1.0, 2.0, 5.0).map { (it * kiloByte * kiloByte).toLong() }
