package com.example.scanpro.licences

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import androidx.compose.foundation.layout.Arrangement

/**
 * Settings > About > Open-source licences. Plain (non-lazy) column: it sits inside the Settings page's own scroll, where a
 * lazy list would crash. Rows are cheap; a licence's full text is only composed while its row is open.
 */
@Composable
internal fun LicencesContent(modifier: Modifier = Modifier, loader: (Context) -> List<LicenceEntry> = LicenceCatalogue::load) {
    val context = LocalContext.current.applicationContext
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    val result by produceState<Result<List<LicenceEntry>>?>(null, context, attempt) {
        value = null
        value = try {
            Result.success(withContext(Dispatchers.IO) { loader(context) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
    Column(modifier.fillMaxWidth().testTag("licences_content"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.settings_licences_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(R.string.settings_licences_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val loaded = result
        when {
            loaded == null -> Text(stringResource(R.string.settings_licences_loading))
            loaded.isFailure -> {
                Text(stringResource(R.string.settings_licences_error), color = MaterialTheme.colorScheme.error)
                Button(onClick = { attempt++ }) { Text(stringResource(R.string.settings_licences_retry)) }
            }
            else -> LicenceList(loaded.getOrThrow())
        }
    }
}

@Composable
internal fun LicenceList(entries: List<LicenceEntry>) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().testTag("licence_list")) {
        entries.forEach { entry ->
            val expanded = open == entry.id
            TextButton(onClick = { open = if (expanded) null else entry.id }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(entry.name, style = MaterialTheme.typography.titleSmall)
                    Text("${entry.version} · ${entry.licence}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        stringResource(if (expanded) R.string.settings_licences_hide else R.string.settings_licences_show),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (expanded) {
                SelectionContainer {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("licence_text")) {
                        if (entry.notice.isNotBlank()) Text(entry.notice, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                        entry.texts.forEach { Text(it.body, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp)) }
                    }
                }
            }
            HorizontalDivider()
        }
    }
}
