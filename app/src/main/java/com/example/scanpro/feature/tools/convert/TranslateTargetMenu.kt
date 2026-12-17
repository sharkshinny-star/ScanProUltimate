package com.example.scanpro.feature.tools.convert

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.intelligence.TranslationEngine

/**
 * The language picker of both Translate screens: a button showing the chosen language and a scrolling menu of every
 * on-device target, with names in the app's language (not fixed English words). The button is a normal wrapped-size
 * control, so it is safe inside a row or a flow.
 */
@Composable
internal fun TranslateTargetMenu(selectedTag: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val displayLocale = LocalConfiguration.current.locales[0]
    val targets = remember(displayLocale) { TranslationEngine.targetsFor(displayLocale) }
    var open by remember { mutableStateOf(false) }
    val label = TranslationEngine.labelFor(selectedTag, displayLocale)
    Box(modifier) {
        val translateTo = stringResource(R.string.doc_translate_to_language, label)
        OutlinedButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = translateTo }) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.doc_translate_to),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
            targets.forEach { target ->
                val isSelected = selectedTag == target.languageTag
                DropdownMenuItem(
                    text = { Text(target.label(displayLocale)) },
                    onClick = { open = false; onSelect(target.languageTag) },
                    trailingIcon = { if (isSelected) Icon(Icons.Default.Check, contentDescription = null) },
                    modifier = Modifier.semantics { selected = isSelected }
                )
            }
        }
    }
}
