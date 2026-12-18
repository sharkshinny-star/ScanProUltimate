package com.example.scanpro.scanner.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FitText
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.imaging.ToneCurve
import com.example.scanpro.model.PageAdjustments

/*
 * The review is three steps (owner, 2026-12-18, after comparing with TapScanner): the main review (page, strip, one row of
 * big actions, Next), the Filters editor (page with brightness and contrast at its sides, the filters, clean-ups, Done) and
 * the Save step (name, folder, format, Save). The steps share one state, so going back and forth loses nothing.
 */

/** The page and its actions: Crop, Filters, Rotate, Delete, Retake, then Next. */
internal const val STEP_MAIN = 0

/** The full-screen Filters editor for the page on screen (the old Filters and Adjust tabs together). */
internal const val STEP_EDITOR = 1

/** Name, folder, format and the Save button. */
internal const val STEP_SAVE = 2

internal const val REVIEW_ACTION_ROW_TAG = "review_action_row"
internal const val REVIEW_ACTION_CROP_TAG = "review_action_crop"
internal const val REVIEW_ACTION_FILTERS_TAG = "review_action_filters"
internal const val REVIEW_ACTION_ROTATE_TAG = "review_action_rotate"
internal const val REVIEW_ACTION_DELETE_TAG = "review_action_delete"
internal const val REVIEW_ACTION_RETAKE_TAG = "review_action_retake"
internal const val REVIEW_NEXT_BUTTON_TAG = "review_next_button"
internal const val REVIEW_EDITOR_DONE_TAG = "review_editor_done"
internal const val REVIEW_EDITOR_CANCEL_TAG = "review_editor_cancel"
internal const val REVIEW_EDITOR_APPLY_ALL_TAG = "review_editor_apply_all"
internal const val REVIEW_PANEL_DONE_TAG = "review_panel_done"
internal const val REVIEW_SAVE_STEP_TAG = "review_save_step"

/** Height of a main-review action: an icon over a one-line label, a full touch target and a little more. */
internal val REVIEW_ACTION_HEIGHT = 56.dp

/**
 * One of the main review's large actions: an icon over its label, in an equal share of the row. [onLongClick] is the
 * second gesture (Rotate: long press turns the other way). The label is the control's name for TalkBack.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReviewActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    /** Shared by the actions in a row, so their labels end at one size even when one of them has to shrink. */
    sharedScale: androidx.compose.runtime.MutableFloatState? = null
) {
    val content = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Column(
        modifier
            .requiredHeight(REVIEW_ACTION_HEIGHT)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
        FitText(
            label,
            style = MaterialTheme.typography.labelMedium.cappedFontScale(),
            color = content,
            fontWeight = FontWeight.Medium,
            // Long words (Tamil at 200 % text on a 320 dp phone) may shrink further than the default before they are cut.
            minScale = 0.45f,
            sharedScale = sharedScale
        )
    }
}

/** The Done button that closes the Crop or Reorder controls and returns to the plain review. */
@Composable
internal fun ReviewPanelDone(enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Button(
            enabled = enabled,
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(REVIEW_PANEL_DONE_TAG),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) { Text(stringResource(R.string.common_done)) }
    }
}

/**
 * What to draw over the picture on screen so a slider drag shows at once: the picture was rendered with [rendered]
 * (null when it was not rendered with any look, so nothing is added) and the page now has [now]. The brightness and
 * contrast difference is a colour matrix over the picture; when the render for [now] arrives, [rendered] becomes [now]
 * and this is null again. Saturation and clean-ups wait for the render.
 */
internal fun reviewLiveTone(rendered: PageAdjustments?, now: PageAdjustments): ColorFilter? {
    val curve = reviewLiveToneCurve(rendered, now) ?: return null
    val g = curve.gain
    val o = curve.offset
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                g, 0f, 0f, 0f, o,
                0f, g, 0f, 0f, o,
                0f, 0f, g, 0f, o,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
}

/** The line behind [reviewLiveTone] (plain numbers, so it can be tested): null when the picture already matches. */
internal fun reviewLiveToneCurve(rendered: PageAdjustments?, now: PageAdjustments): ToneCurve? {
    if (rendered == null) return null
    return ToneCurve.of(now).relativeTo(ToneCurve.of(rendered))
}

/** What every page's look was when the Filters editor opened: Cancel puts it back. */
internal class ReviewEditorStart(
    val filters: Map<String, com.example.scanpro.model.PageFilter?>,
    val adjustments: Map<String, PageAdjustments?>,
    val defaultFilter: com.example.scanpro.model.PageFilter
)
