package com.example.scanpro.scanner.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FitText
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.REVIEW_SLIDER_MAX
import com.example.scanpro.scanner.REVIEW_SLIDER_MIN
import kotlin.math.roundToInt

/*
 * The review's page-area controls (2026-12-17 redesign, modelled on TapScanner): a thin brightness slider on the left
 * edge of the preview and a contrast slider on the right, the page-note chip that replaced the dark notice box above
 * the page, the compact Enhance switch chip, and the layout that gives the page every dp the tools leave over.
 */

/** Width of a side slider's touch area; the drawn track is only 4 dp. */
internal val SideSliderTouchWidth = 48.dp

/** Visible thickness of the track. */
private val SideTrackWidth = 4.dp

/** Space above the track for the icon and, while dragging, the value. */
private val SideSliderHeader = 44.dp

/** Space below the track. */
private val SideSliderFooter = 10.dp

/**
 * The slider value at [y] on a track that runs from [top] (the largest value) to [bottom] (the smallest), in whole
 * steps and clamped to the range the Adjust tab's sliders use.
 */
internal fun sideSliderValue(y: Float, top: Float, bottom: Float): Int {
    if (bottom <= top) return 0
    val fraction = ((y - top) / (bottom - top)).coerceIn(0f, 1f)
    val span = REVIEW_SLIDER_MAX - REVIEW_SLIDER_MIN
    return (REVIEW_SLIDER_MAX - fraction * span).roundToInt().coerceIn(REVIEW_SLIDER_MIN, REVIEW_SLIDER_MAX)
}

/** The value as shown while dragging: whole number with an explicit plus sign above 0. */
internal fun sideSliderText(value: Int): String = if (value > 0) "+$value" else value.toString()

/** Android honours at most 200 dp of gesture exclusion per screen edge, so a slider asks for no more than that. */
internal val SideSliderMaxExclusion = 200.dp

/**
 * The part of a [width] x [height] px side slider that is kept out of the system Back gesture: the full width, and up
 * to [maxHeight] px of the height, centred on the track (which runs from [header] px down to [footer] px above the
 * bottom). A drag along a slider that sits on the screen edge used to be read as Back and left the review (U3).
 */
internal fun sideSliderExclusionRect(width: Float, height: Float, header: Float, footer: Float, maxHeight: Float): Rect {
    val excluded = minOf(height, maxHeight)
    val centre = (header + (height - footer)) / 2f
    val top = (centre - excluded / 2f).coerceIn(0f, (height - excluded).coerceAtLeast(0f))
    return Rect(0f, top, width, top + excluded)
}

/**
 * A thin vertical slider for the edge of the page preview, centred on 0 (the neutral value): drag up for more, down
 * for less, double-tap to reset. The track is 4 dp wide but the touch area is [SideSliderTouchWidth], and it lies on a
 * translucent backing so it reads on a white page and on a dark one. Idle it fades; while dragging it shows its value.
 * For TalkBack it is a slider with a label, a value and Increase, Decrease and Reset actions.
 */
@Composable
internal fun ReviewSideSlider(
    label: String,
    icon: ImageVector,
    value: Int,
    enabled: Boolean,
    atStart: Boolean,
    onValueChange: (Int) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val motion = rememberMotionEnabled()
    var dragging by remember { mutableStateOf(false) }
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onValueChange)
    val latestReset by rememberUpdatedState(onReset)
    val alpha by animateFloatAsState(
        targetValue = when { !enabled -> 0.38f; dragging -> 1f; else -> 0.7f },
        animationSpec = if (motion) tween(180) else snap(),
        label = "sideSliderAlpha"
    )
    val up = stringResource(R.string.scan_review_slider_increase)
    val down = stringResource(R.string.scan_review_slider_decrease)
    val reset = stringResource(R.string.common_reset)
    val step = 5
    val trackColor = scheme.onSurface
    val activeColor = scheme.primary
    val backing = scheme.surface
    val headerPx = with(density) { SideSliderHeader.toPx() }
    val footerPx = with(density) { SideSliderFooter.toPx() }
    val insetPx = with(density) { 18.dp.toPx() }
    val maxExclusionPx = with(density) { SideSliderMaxExclusion.toPx() }

    Box(
        modifier
            .requiredWidth(SideSliderTouchWidth)
            .alpha(alpha)
            // The slider sits on the screen's edge, where a drag can start Android's Back gesture: keep it out of it.
            .systemGestureExclusion { coordinates ->
                sideSliderExclusionRect(coordinates.size.width.toFloat(), coordinates.size.height.toFloat(), headerPx, footerPx, maxExclusionPx)
            }
            .semantics {
                contentDescription = label
                stateDescription = value.toString()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    value.toFloat(), REVIEW_SLIDER_MIN.toFloat()..REVIEW_SLIDER_MAX.toFloat(),
                    steps = REVIEW_SLIDER_MAX - REVIEW_SLIDER_MIN - 1
                )
                if (!enabled) disabled()
                setProgress { target ->
                    if (!enabled) return@setProgress false
                    latestChange(target.roundToInt().coerceIn(REVIEW_SLIDER_MIN, REVIEW_SLIDER_MAX)); true
                }
                customActions = if (!enabled) emptyList() else listOf(
                    CustomAccessibilityAction(up) { latestChange((latestValue + step).coerceAtMost(REVIEW_SLIDER_MAX)); true },
                    CustomAccessibilityAction(down) { latestChange((latestValue - step).coerceAtLeast(REVIEW_SLIDER_MIN)); true },
                    CustomAccessibilityAction(reset) { latestReset(); true }
                )
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val doubleTapMs = viewConfiguration.doubleTapTimeoutMillis
                val slop = viewConfiguration.touchSlop
                var lastTapAt = Long.MIN_VALUE / 2
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val top = headerPx
                    val bottom = size.height - footerPx
                    val second = down.uptimeMillis - lastTapAt <= doubleTapMs
                    var moved = false
                    var last = down.uptimeMillis
                    fun apply(y: Float) {
                        val next = sideSliderValue(y, top, bottom)
                        if (next != latestValue) {
                            if (next == 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestChange(next)
                        }
                    }
                    dragging = true
                    // A touch on the icon and value above the track only starts a drag; it does not jump the value.
                    if (!second && down.position.y >= top - 8.dp.toPx()) apply(down.position.y)
                    drag(down.id) { change ->
                        if ((change.position - down.position).getDistance() > slop) moved = true
                        if (moved) apply(change.position.y)
                        last = change.uptimeMillis
                        change.consume()
                    }
                    dragging = false
                    when {
                        moved -> lastTapAt = Long.MIN_VALUE / 2
                        second -> { latestReset(); lastTapAt = Long.MIN_VALUE / 2 }
                        else -> lastTapAt = last
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = if (atStart) insetPx else size.width - insetPx
            val half = 14.dp.toPx()
            drawRoundRect(
                color = backing.copy(alpha = 0.5f),
                topLeft = Offset(cx - half, 0f),
                size = Size(half * 2, size.height),
                cornerRadius = CornerRadius(half, half)
            )
            val top = headerPx
            val bottom = size.height - footerPx
            if (bottom > top) {
                val mid = (top + bottom) / 2f
                val thumbY = top + (REVIEW_SLIDER_MAX - value) / (REVIEW_SLIDER_MAX - REVIEW_SLIDER_MIN).toFloat() * (bottom - top)
                val stroke = SideTrackWidth.toPx()
                drawLine(trackColor.copy(alpha = 0.45f), Offset(cx, top), Offset(cx, bottom), stroke, StrokeCap.Round)
                if (value != 0) drawLine(activeColor, Offset(cx, mid), Offset(cx, thumbY), stroke, StrokeCap.Round)
                // The neutral mark: a short tick across the track at 0.
                drawLine(trackColor.copy(alpha = 0.8f), Offset(cx - 6.dp.toPx(), mid), Offset(cx + 6.dp.toPx(), mid), 1.5.dp.toPx(), StrokeCap.Round)
                drawCircle(backing, radius = (if (dragging) 9.dp else 7.dp).toPx(), center = Offset(cx, thumbY))
                drawCircle(activeColor, radius = (if (dragging) 7.dp else 5.dp).toPx(), center = Offset(cx, thumbY))
            }
        }
        // Icon and, while dragging, the value: both sit in the header above the track, on the track's own axis.
        Column(
            Modifier
                .align(if (atStart) Alignment.TopStart else Alignment.TopEnd)
                .padding(start = if (atStart) 4.dp else 0.dp, end = if (atStart) 0.dp else 4.dp, top = 4.dp)
                .requiredWidth(28.dp)
                .clearAndSetSemantics { },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.requiredSize(20.dp))
            Text(
                if (dragging) sideSliderText(value) else "",
                style = MaterialTheme.typography.labelSmall.cappedFontScale(1.0f),
                color = scheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
                modifier = Modifier.requiredHeight(16.dp).requiredWidth(40.dp)
            )
        }
    }
}

/** What the page-note chip says: the one issue named briefly, "Duplicate?" for a repeat alone, else "Needs a look". */
internal fun reviewNoteChipLabelRes(issues: Set<PageIssue>, duplicate: Boolean): Int = when {
    issues.isEmpty() -> R.string.scan_duplicate_chip
    issues.size > 1 || duplicate -> R.string.scan_quality_chip_several
    else -> when (issues.first()) {
        PageIssue.BLURRY -> R.string.scan_quality_chip_blurry
        PageIssue.GLARE -> R.string.scan_quality_chip_glare
        PageIssue.DARK -> R.string.scan_quality_chip_dark
        PageIssue.BLANK -> R.string.scan_quality_chip_blank
        PageIssue.NOT_CHECKED -> R.string.scan_quality_chip_not_checked
        PageIssue.CHECK_EDGES -> R.string.scan_quality_chip_check_edges
    }
}

/**
 * The small chip in the review's top bar that replaced the dark notice box above the page: an amber dot and a short
 * label, 36 dp tall inside a 48 dp touch target. Tapping it opens the details and actions. A polite live region, so
 * TalkBack reads [description] when it appears for the page on screen.
 */
@Composable
internal fun ReviewPageNoteChip(label: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .requiredHeight(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            Modifier
                .testTag(REVIEW_NOTE_CHIP_TAG)
                .requiredHeight(36.dp)
                .widthIn(max = 220.dp)
                .clip(RoundedCornerShape(50))
                .background(scheme.surfaceContainerHigh)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(50))
                .padding(horizontal = 12.dp)
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).background(QualityAmber, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.cappedFontScale(),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal const val REVIEW_NOTE_CHIP_TAG = "review_note_chip"
internal const val REVIEW_PAGE_AREA_TAG = "review_page_area"
internal const val REVIEW_SIDE_BRIGHTNESS_TAG = "review_side_brightness"
internal const val REVIEW_SIDE_CONTRAST_TAG = "review_side_contrast"

/**
 * The details behind the chip: what is wrong with the page (every issue, most serious first), whether it repeats an
 * earlier page, and the actions that fit: Adjust crop, Retake, Keep (the chip goes), Remove for a repeat.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReviewPageNoteSheet(
    page: Int,
    issues: Set<PageIssue>,
    duplicateOf: Int,
    onAdjustCrop: (() -> Unit)?,
    onRetake: (() -> Unit)?,
    onKeep: () -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(QualityAmber, CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.scan_review_page_n, page), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
            qualityMessages(issues).forEach { res ->
                Text(stringResource(res), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
            }
            if (duplicateOf > 0) {
                Text(stringResource(R.string.scan_duplicate_notice, page, duplicateOf), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onAdjustCrop != null && PageIssue.CHECK_EDGES in issues) {
                    OutlinedButton(onClick = onAdjustCrop, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.scan_quality_adjust_crop)) }
                }
                if (onRetake != null) {
                    Button(onClick = onRetake, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.scan_quality_retake)) }
                }
                TextButton(onClick = onKeep, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.scan_duplicate_keep)) }
                if (duplicateOf > 0 && onRemove != null) {
                    TextButton(onClick = onRemove, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.scan_duplicate_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/**
 * The review's per-page Enhance switch (T52) as a switch chip that sits beside the filter tiles, as tall as they are.
 * On Original (the photo as taken) it is greyed and says why to screen readers; the setting is kept for the other looks.
 */
@Composable
internal fun ReviewEnhanceChip(enhance: Boolean, original: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.scan_review_enhance)
    val caption = stringResource(R.string.scan_review_enhance_original)
    val active = enabled && !original
    val on = enhance && !original
    val content = if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .requiredSize(width = 72.dp, height = REVIEW_FILTER_TILE_HEIGHT)
            .alpha(if (active) 1f else 0.5f)
            .clip(shape)
            .background(if (on) scheme.secondaryContainer else scheme.surfaceContainerHigh)
            .border(1.dp, if (on) scheme.primary else scheme.outlineVariant, shape)
            .toggleable(value = enhance, enabled = active, role = Role.Switch, onValueChange = onChange)
            .semantics { if (original) stateDescription = caption }
            .testTag("review_enhance")
            .padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        FitText(label, style = MaterialTheme.typography.labelSmall.cappedFontScale(), color = content, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        // The switch itself, drawn small: a track and a thumb.
        Box(
            Modifier
                .size(width = 30.dp, height = 16.dp)
                .clip(CircleShape)
                .background(if (on) scheme.primary else scheme.outline)
                .padding(3.dp)
        ) {
            Box(
                Modifier
                    .align(if (on) Alignment.CenterEnd else Alignment.CenterStart)
                    .size(10.dp)
                    .background(if (on) scheme.onPrimary else scheme.surface, CircleShape)
            )
        }
    }
}

/** Height of the review's filter tiles, and of the Enhance chip beside them. */
internal val REVIEW_FILTER_TILE_HEIGHT = 72.dp

/**
 * The review's middle: the page area above and the tools below. The tools take the height they need; the page gets
 * everything that is left, but never less than [minPage] (capped at 60 % of the [regionHeight]). When the tools and
 * that minimum no longer fit (200 % text, a small phone) the whole thing is taller than the region, and the caller's
 * vertical scroll lets the tools be scrolled up.
 */
@Composable
internal fun ReviewPageAndTools(
    regionHeight: Int,
    minPage: Dp,
    modifier: Modifier = Modifier,
    page: @Composable () -> Unit,
    tools: @Composable ColumnScope.() -> Unit
) {
    val minPx = with(LocalDensity.current) { minPage.roundToPx() }
    Layout(
        content = {
            Box { page() }
            Column(content = tools)
        },
        modifier = modifier
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val toolsPlaced = measurables[1].measure(Constraints(minWidth = width, maxWidth = width))
        val floor = minOf(minPx, (regionHeight * 0.6f).roundToInt())
        val pageHeight = maxOf(regionHeight - toolsPlaced.height, floor)
        val pagePlaced = measurables[0].measure(Constraints.fixed(width, pageHeight))
        layout(width, pageHeight + toolsPlaced.height) {
            pagePlaced.placeRelative(0, 0)
            toolsPlaced.placeRelative(0, pageHeight)
        }
    }
}
