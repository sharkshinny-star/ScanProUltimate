package com.example.scanpro.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

const val INLINE_RENAME_TAG = "inline-rename"
const val INLINE_RENAME_FIELD_TAG = "inline-rename-field"
const val INLINE_RENAME_DONE_TAG = "inline-rename-done"

/** Where the [InlineRenameField] inside an [endInlineRenameOnTapOutside] is, so a tap on it is told from one beside it. */
private class InlineRenameSpot {
    var field: LayoutCoordinates? = null
}

private val ModifierLocalInlineRenameSpot = modifierLocalOf<InlineRenameSpot?> { null }

/**
 * On the container of an [InlineRenameField]: while [editing], a tap anywhere outside the field and its tick calls [onEnd].
 * The tap is only watched, never taken: what it lands on still gets it first, and a scroll or a drag ends nothing.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.endInlineRenameOnTapOutside(editing: Boolean, onEnd: () -> Unit): Modifier {
    val spot = remember { InlineRenameSpot() }
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val latestOnEnd by rememberUpdatedState(onEnd)
    return this
        .modifierLocalProvider(ModifierLocalInlineRenameSpot) { spot }
        .onGloballyPositioned { area[0] = it }
        .pointerInput(editing) {
            if (!editing) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                val container = area[0]?.takeIf { it.isAttached }
                val field = spot.field?.takeIf { it.isAttached }
                if (container != null && field != null && down.position in container.localBoundingBoxOf(field)) return@awaitEachGesture
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                    if (!change.pressed) break
                }
                latestOnEnd()
            }
        }
}

/**
 * A name edited where it stands (a file row or tile), in place of a rename dialog: the old name is selected so typing
 * replaces it, the keyboard opens, and the keyboard's Done or the tick hands the text to [onDone]. Back, or leaving the
 * field and its tick, hands null (cancelled: nothing is renamed). A blank name cannot be saved; the caller trims and checks the
 * rest, as its dialog did.
 *
 * One line that scrolls sideways, so the row keeps its height at any text size: the field is as tall as one line of
 * [textStyle] plus 12 dp, and at least 48 dp with its tick (a 48 dp target).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun InlineRenameField(
    initial: String,
    onDone: (String?) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.titleSmall
) {
    var value by rememberSaveable(initial, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var hasFocus by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    fun finish(result: String?) {
        if (finished) return
        finished = true
        onDone(result)
    }
    val canSave = value.text.isNotBlank()
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    // Looked at once the focus has settled: on its way from the field to the tick it is, for a moment, on neither.
    LaunchedEffect(hasFocus) { if (hadFocus && !hasFocus) finish(null) }
    BackHandler { finish(null) }
    val label = stringResource(R.string.doc_name)
    val spot = remember { arrayOfNulls<InlineRenameSpot>(1) }
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(INLINE_RENAME_TAG)
            .modifierLocalConsumer { spot[0] = ModifierLocalInlineRenameSpot.current }
            .onGloballyPositioned { spot[0]?.field = it }
            // The whole row, not the field alone: Tab moves on to the tick, which must not cancel what it is there to save.
            .onFocusChanged { hasFocus = it.hasFocus; if (it.hasFocus) hadFocus = true },
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = { value = it },
            singleLine = true,
            textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canSave) finish(value.text) }),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                .semantics { contentDescription = label }
                .testTag(INLINE_RENAME_FIELD_TAG),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) { inner() }
            }
        )
        IconButton(
            onClick = { finish(value.text) },
            enabled = canSave,
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.requiredSize(48.dp).testTag(INLINE_RENAME_DONE_TAG)
        ) {
            Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.common_save))
        }
    }
}
