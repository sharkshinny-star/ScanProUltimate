package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale

internal const val DOC_FIND_BAR_TAG = "doc_find_bar"
internal const val DOC_FIND_TAG = "doc_find_query"
internal const val DOC_REPLACE_TAG = "doc_find_with"
internal const val DOC_FIND_COUNT_TAG = "doc_find_count"
internal const val DOC_FIND_PREVIOUS_TAG = "doc_find_previous"
internal const val DOC_FIND_NEXT_TAG = "doc_find_next"
internal const val DOC_FIND_CLOSE_TAG = "doc_find_close"
internal const val DOC_FIND_CASE_TAG = "doc_find_case"
internal const val DOC_REPLACE_ONE_TAG = "doc_find_replace_one"
internal const val DOC_REPLACE_ALL_TAG = "doc_find_replace_all"

/** From this width both fields are on one row (a phone on its side, a tablet), which leaves the page its room. */
private val ONE_ROW = 640.dp

/** What is looked for and what goes in its place. */
internal data class DocFind(val query: String = "", val with: String = "", val matchCase: Boolean = false)

/**
 * Find and replace, right above the keyboard like the format bar (F1032): the words looked for with how many there are and the
 * way to the one before and after, then what to put in their place. Fields and buttons are 48 dp high at every text size;
 * the two Replace buttons go under the second field where their words leave it no room.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DocFindBar(
    find: DocFind, onFind: (DocFind) -> Unit,
    /** Which match is the current one (from 0, -1 for none) and how many there are; null while they are being looked for. */
    at: Int, count: Int?,
    onStep: (Int) -> Unit, onReplace: () -> Unit, onReplaceAll: () -> Unit, onClose: () -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val any = (count ?: 0) > 0
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).testTag(DOC_FIND_BAR_TAG)) {
            val wide = maxWidth >= ONE_ROW
            val case: @Composable () -> Unit = {
                val words = stringResource(R.string.tools_edit_match_case)
                Box(
                    Modifier.requiredSize(48.dp).clip(RoundedCornerShape(12.dp))
                        .toggleable(find.matchCase, role = Role.Checkbox) { onFind(find.copy(matchCase = it)) }
                        .semantics { contentDescription = words }.testTag(DOC_FIND_CASE_TAG),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.requiredSize(40.dp).background(if (find.matchCase) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Aa", style = MaterialTheme.typography.labelLarge.cappedFontScale(1f), maxLines = 1, softWrap = false,
                            color = if (find.matchCase) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            val search: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                    Field(
                        find.query, { onFind(find.copy(query = it)) }, R.string.tools_edit_find_label, DOC_FIND_TAG, ImeAction.Search, { onStep(1) },
                        Modifier.weight(1f).focusRequester(first)
                    ) {
                        if (find.query.isNotBlank() && count != null) {
                            val spoken = if (count == 0) stringResource(R.string.doc_find_none) else stringResource(R.string.doc_find_place, at + 1, count)
                            Text(
                                if (count == 0) "0" else "${at + 1}/$count", maxLines = 1, softWrap = false,
                                style = MaterialTheme.typography.labelMedium.cappedFontScale(1f),
                                color = if (count == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite }.testTag(DOC_FIND_COUNT_TAG)
                            )
                        }
                    }
                    if (!wide) case()
                    Press(Icons.Default.KeyboardArrowUp, R.string.doc_find_previous, any, DOC_FIND_PREVIOUS_TAG) { onStep(-1) }
                    Press(Icons.Default.KeyboardArrowDown, R.string.doc_find_next, any, DOC_FIND_NEXT_TAG) { onStep(1) }
                    if (!wide) Press(Icons.Default.Close, R.string.common_close, true, DOC_FIND_CLOSE_TAG, onClose)
                }
            }
            val replace: @Composable (Modifier, Dp) -> Unit = { modifier, least ->
                FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End), itemVerticalAlignment = Alignment.CenterVertically) {
                    Field(
                        find.with, { onFind(find.copy(with = it)) }, R.string.tools_edit_replace_label, DOC_REPLACE_TAG, ImeAction.Done, null,
                        Modifier.widthIn(min = least).weight(1f)
                    )
                    if (wide) case()
                    val can = any && find.query != find.with
                    Words(R.string.doc_replace, can, DOC_REPLACE_ONE_TAG, onReplace)
                    Words(R.string.tools_edit_replace_all, can, DOC_REPLACE_ALL_TAG, onReplaceAll)
                }
            }
            if (wide) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                search(Modifier.weight(0.42f))
                replace(Modifier.weight(0.58f), 96.dp)
                Press(Icons.Default.Close, R.string.common_close, true, DOC_FIND_CLOSE_TAG, onClose)
            } else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { search(Modifier.fillMaxWidth()); replace(Modifier.fillMaxWidth(), 112.dp) }
        }
    }
}

@Composable
private fun Field(
    text: String, onText: (String) -> Unit, label: Int, tag: String, action: ImeAction, onAction: (() -> Unit)?, modifier: Modifier,
    end: @Composable () -> Unit = {}
) {
    val words = stringResource(label)
    val style = MaterialTheme.typography.bodyLarge.cappedFontScale()
    BasicTextField(
        text, { onText(it.replace('\n', ' ').take(LONGEST)) }, singleLine = true,
        textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = action),
        keyboardActions = KeyboardActions(onSearch = { onAction?.invoke() }),
        modifier = modifier.requiredHeight(48.dp).semantics { contentDescription = words }.testTag(tag),
        decorationBox = { inner ->
            Row(
                Modifier.requiredHeight(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text(words, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                end()
            }
        }
    )
}

private const val LONGEST = 200

@Composable
private fun Press(icon: ImageVector, words: Int, enabled: Boolean, tag: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.requiredSize(48.dp).testTag(tag), enabled = enabled) { Icon(icon, contentDescription = stringResource(words)) }
}

@Composable
private fun Words(words: Int, enabled: Boolean, tag: String, onClick: () -> Unit) {
    TextButton(onClick, Modifier.requiredHeight(48.dp).testTag(tag), enabled = enabled, contentPadding = PaddingValues(horizontal = 10.dp)) {
        Text(stringResource(words), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1, softWrap = false)
    }
}
