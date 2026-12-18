package com.example.scanpro.core.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/** The trailing ".ext" of a file name (1 to 6 characters after the last dot), or "" when there is none. */
fun fileExtensionOf(name: String): String =
    name.substringAfterLast('.', "").let { if (it.isEmpty() || it.length > 6 || name.startsWith(".") && name.count { c -> c == '.' } == 1) "" else ".$it" }

/**
 * A file or document name over at most [maxLines] lines (default 2); when it still does not fit it is cut in the middle
 * of the last line so the extension stays visible. Long-press shows the whole name in a tooltip; TalkBack reads the
 * whole name. One component for every file title in the app (S8, T11, H10).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileNameText(
    name: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    fontWeight: FontWeight? = FontWeight.Medium,
    color: Color = Color.Unspecified,
    maxLines: Int = 2,
    minLines: Int = 1,
    /** False where the name sits inside a clickable parent that must keep its merged semantics (the document top bar). */
    tooltip: Boolean = true
) {
    var shown by remember(name) { mutableStateOf(name) }
    val text: @Composable (Modifier) -> Unit = { m ->
        Text(
            shown,
            style = style,
            fontWeight = fontWeight,
            color = color,
            maxLines = maxLines,
            minLines = minLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout ->
                if (shown == name && layout.hasVisualOverflow && layout.lineCount >= maxLines) {
                    val ext = fileExtensionOf(name)
                    val keep = (layout.getLineEnd(maxLines - 1, visibleEnd = true) - ext.length - 3).coerceAtLeast(1)
                    shown = name.take(keep).trimEnd() + "\u2026" + ext
                }
            },
            modifier = m.semantics { contentDescription = name }.testTag("file-name")
        )
    }
    if (!tooltip) {
        text(modifier)
    } else {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(name, modifier = Modifier.testTag("file-name-tip")) } },
            state = rememberTooltipState(),
            modifier = modifier
        ) { text(Modifier) }
    }
}

/**
 * Name field for renaming or saving: 2 to 3 lines, everything before the fixed [extension] is selected on first focus,
 * the extension is shown as a suffix the user cannot delete, and a "Saved as: name.pdf" line shows the result.
 */
@Composable
fun FileNameField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    extension: String = ".pdf",
    onDone: () -> Unit = {},
    focusRequester: FocusRequester? = null
) {
    var selectedOnce by remember { mutableStateOf(false) }
    Column(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            suffix = if (extension.isNotEmpty()) ({ Text(extension, modifier = Modifier.testTag("file-name-ext")) }) else null,
            minLines = 2,
            maxLines = 3,
            modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier).onFocusChanged {
                if (it.isFocused && !selectedOnce) {
                    selectedOnce = true
                    onValueChange(value.copy(selection = TextRange(0, value.text.length)))
                }
            }.testTag("file-name-field"),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() })
        )
        val saved = value.text.trim().ifEmpty { "\u2026" } + extension
        Text(
            stringResource(R.string.file_name_saved_as, saved),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, start = 4.dp).testTag("file-name-saved-as")
        )
    }
}

