package com.example.scanpro.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.data.prefs.TranslationDownloadPrefs
import com.example.scanpro.intelligence.LanguagePackUse
import com.example.scanpro.intelligence.TranslationEngine
import com.example.scanpro.intelligence.TranslationFeature
import com.example.scanpro.intelligence.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Translation languages (owner's request, 2026-12-27): the packs Translate has downloaded, each with a Delete. Only looks:
 * [translator] is null while the translation part is not on the phone, and nothing is installed or downloaded from here.
 */
@Composable
internal fun LanguagePacksPage(translator: suspend () -> Translator? = { withContext(Dispatchers.IO) { TranslationFeature.installed() } }) = SettingsPageColumn {
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val inUse by LanguagePackUse.inUse.collectAsState()
    // Null until the phone has answered.
    var packs by remember { mutableStateOf<List<String>?>(null) }
    var reads by remember { mutableIntStateOf(0) }
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    // Read again when a translation ends: it may have brought a pack.
    LaunchedEffect(reads, inUse == 0) {
        packs = try {
            translator()?.packs().orEmpty().sortedBy { TranslationEngine.labelFor(it, locale) }
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            packs.orEmpty()
        }
    }

    val shown = packs ?: return@SettingsPageColumn
    SettingsGroup(header = stringResource(R.string.packs_on_phone)) {
        if (shown.isEmpty()) {
            SettingsRow(
                title = stringResource(R.string.packs_none_title),
                icon = Icons.Rounded.Translate,
                summary = stringResource(R.string.packs_none_body),
                modifier = Modifier.testTag("packs-none")
            )
        }
        shown.forEach { tag ->
            val name = TranslationEngine.labelFor(tag, locale)
            val delete = stringResource(R.string.packs_delete_named, name)
            SettingsRow(
                title = name,
                icon = Icons.Rounded.Translate,
                summary = stringResource(if (deleting == tag) R.string.packs_deleting else R.string.packs_size),
                modifier = Modifier.testTag("pack-$tag"),
                trailing = {
                    IconButton(
                        onClick = { failed = false; asked = tag },
                        enabled = inUse == 0 && deleting == null,
                        modifier = Modifier.requiredSize(48.dp).testTag("pack-delete-$tag")
                    ) { Icon(Icons.Rounded.Delete, contentDescription = delete) }
                }
            )
        }
    }
    val note = when {
        failed -> R.string.packs_failed
        inUse > 0 -> R.string.packs_in_use
        shown.isNotEmpty() -> R.string.packs_note
        else -> null
    }
    if (note != null) {
        Text(
            stringResource(note),
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("packs-note")
        )
    }

    asked?.let { tag ->
        val name = TranslationEngine.labelFor(tag, locale)
        AlertDialog(
            onDismissRequest = { asked = null },
            title = { Text(stringResource(R.string.packs_ask_title, name)) },
            text = { Text(stringResource(R.string.packs_ask_body)) },
            confirmButton = {
                TextButton(
                    // Checked again here: a translation may have started while the question was open.
                    enabled = inUse == 0,
                    onClick = {
                        asked = null
                        deleting = tag
                        scope.launch {
                            try {
                                translator()?.deletePack(tag)
                                TranslationDownloadPrefs(context).forget(tag)
                            } catch (stopped: CancellationException) {
                                throw stopped
                            } catch (_: Exception) {
                                failed = true
                            } finally {
                                deleting = null
                                reads++
                            }
                        }
                    },
                    modifier = Modifier.testTag("pack-delete-confirm")
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = { TextButton(onClick = { asked = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
