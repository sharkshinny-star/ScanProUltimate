package com.example.scanpro.scanner.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import com.example.scanpro.core.designsystem.FitTextLines
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.imaging.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import com.example.scanpro.core.designsystem.MainButton

/*
 * The review is three steps (owner, 2026-12-18, after comparing with TapScanner): the main review (page, strip, one row of
 * big actions, a line saying what will be saved, Save), the Filters editor (page with brightness and contrast at its sides, the
 * filters, clean-ups, Cancel and Done) and
 * the Save step (name, folder, format, Save). The steps share one state, so going back and forth loses nothing.
 */

/** The page and its actions: Retake, Crop, Filters, Rotate, Delete, then the summary line and Save. */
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
        MainButton(
            enabled = enabled,
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().testTag(REVIEW_PANEL_DONE_TAG),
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

internal const val REVIEW_SUMMARY_LINE_TAG = "review_save_summary_line"

/** The way from the main review to the Save step: since 2026-12-19 the summary line above Save (it was a Next button). */
internal const val REVIEW_NEXT_BUTTON_TAG = REVIEW_SUMMARY_LINE_TAG
internal const val REVIEW_SCOPE_THIS_TAG = "review_scope_this"
internal const val REVIEW_NAME_FIELD_TAG = "review_name_field"

/**
 * What Save will write, above the Save button: "Receipt 19 Dec · Work · PDF", whole (it wraps; nothing is cut), with a
 * pencil. Tapping it opens the Save step, where the name, folder and format are changed. At least 48 dp tall.
 */
@Composable
internal fun ReviewSaveSummaryLine(parts: List<String>, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val change = stringResource(R.string.scan_review_summary_change)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = change, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(REVIEW_SUMMARY_LINE_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            parts.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium.cappedFontScale(),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Default.Edit, contentDescription = change,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp).requiredSize(20.dp)
        )
    }
}

/**
 * The Filters editor's "This page | All pages": two halves of one row, each at least 48 dp tall, the chosen one filled
 * (no tick). With All pages chosen a look goes to every page of the scan.
 */
@Composable
internal fun ReviewScopeToggle(allPages: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.surfaceContainerHighest)
            .padding(3.dp)
            .selectableGroup()
    ) {
        listOf(false to R.string.scan_review_scope_this, true to R.string.scan_review_scope_all).forEach { (all, label) ->
            val chosen = all == allPages
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (chosen) scheme.primary else Color.Transparent)
                    .selectable(selected = chosen, enabled = enabled, role = Role.RadioButton, onClick = { onChange(all) })
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag(if (all) REVIEW_EDITOR_APPLY_ALL_TAG else REVIEW_SCOPE_THIS_TAG),
                contentAlignment = Alignment.Center
            ) {
                FitTextLines(
                    stringResource(label),
                    style = MaterialTheme.typography.labelLarge.cappedFontScale(),
                    color = if (chosen) scheme.onPrimary else scheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}

/**
 * The Save step's name, typed in place (it was a cell that opened a dialog: one tap more, and the cell cut long names).
 * It shows the typed name, else the automatic one, on up to two lines. The first time it is focused with the automatic
 * name in it, the whole name is selected, so typing replaces it. Emptied, or left equal to the automatic name, it hands
 * the name back to the automatic title ([onNameChange] gets a blank).
 */
@Composable
internal fun ReviewNameField(
    name: String,
    suggestedName: String?,
    enabled: Boolean,
    onNameChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val suggested = suggestedName?.trim().orEmpty()
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(name.ifBlank { suggested })) }
    // True once a name has been typed (or came typed): the automatic name then no longer fills the field by itself.
    var edited by rememberSaveable { mutableStateOf(name.isNotBlank()) }
    // What this field last reported: a [name] that differs was set from outside (a restored scan) and is shown.
    var reported by rememberSaveable { mutableStateOf(name) }
    LaunchedEffect(suggested, name) {
        if (name != reported) {
            reported = name
            edited = name.isNotBlank()
            value = TextFieldValue(name.ifBlank { suggested })
        } else if (!edited && value.text != suggested) {
            // The automatic name is worked out a moment after the review opens: it fills the field until something is typed.
            value = TextFieldValue(suggested)
        }
    }
    val focus = LocalFocusManager.current
    var selectOnFocus by remember { mutableStateOf(false) }
    LaunchedEffect(selectOnFocus) {
        if (selectOnFocus) {
            // After the tap that gave focus has placed its cursor.
            kotlinx.coroutines.delay(60)
            value = value.copy(selection = TextRange(0, value.text.length))
            selectOnFocus = false
        }
    }
    Column(modifier) {
        Text(
            stringResource(R.string.scan_review_name_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        )
        OutlinedTextField(
            value = value,
            onValueChange = { typed ->
                val clean = typed.copy(text = typed.text.replace("\n", " ").takeWhole(REVIEW_NAME_MAX_LENGTH))
                if (clean.text != value.text) {
                    edited = clean.text.isNotBlank()
                    val trimmed = clean.text.trim()
                    val named = if (trimmed == suggested) "" else trimmed
                    reported = named
                    onNameChange(named)
                }
                value = clean
            },
            enabled = enabled,
            // Shown while the field is empty: the scan is then named automatically.
            placeholder = { Text(stringResource(R.string.scan_review_name_auto)) },
            // Whole on up to three lines, at 130 % at most: a long automatic name is not cut and Save stays on screen.
            textStyle = MaterialTheme.typography.bodyLarge.cappedFontScale(),
            maxLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { if (it.isFocused && !edited && value.text.isNotEmpty()) selectOnFocus = true }
                .testTag(REVIEW_NAME_FIELD_TAG)
        )
    }
}

/** Longest name the field takes; the file name is made safe and shortened further when the scan is saved. */
private const val REVIEW_NAME_MAX_LENGTH = 120

/**
 * One page in the Reorder row: its picture (72 x 96 dp, the number on it) over ‹ and ›, each a 48 dp target. Tapping the
 * picture shows that page above.
 */
@Composable
internal fun ReviewReorderTile(
    uri: Uri,
    refresh: Int,
    number: Int,
    current: Boolean,
    enabled: Boolean,
    canMoveEarlier: Boolean,
    canMoveLater: Boolean,
    onSelect: () -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    modifier: Modifier = Modifier
) {
    val picture by produceState<Bitmap?>(null, uri, refresh) {
        value = withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 240) }.getOrNull() }
    }
    val scheme = MaterialTheme.colorScheme
    val pageLabel = stringResource(R.string.scan_review_page_n, number)
    Column(modifier.requiredWidth(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .requiredSize(72.dp, 96.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.surfaceVariant)
                .border(if (current) 2.dp else 1.dp, if (current) scheme.primary else scheme.outlineVariant, RoundedCornerShape(8.dp))
                .clickable(enabled = enabled, role = Role.Tab, onClickLabel = pageLabel, onClick = onSelect)
                .semantics { contentDescription = pageLabel; selected = current }
        ) {
            picture?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            Text(
                "$number",
                style = MaterialTheme.typography.labelMedium.cappedFontScale(),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(topStart = 8.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
        Row {
            IconButton(enabled = enabled && canMoveEarlier, onClick = onMoveEarlier, modifier = Modifier.requiredSize(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.scan_review_move_earlier))
            }
            IconButton(enabled = enabled && canMoveLater, onClick = onMoveLater, modifier = Modifier.requiredSize(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.scan_review_move_later))
            }
        }
    }
}
