package com.example.scanpro.feature.document

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/** R153: a dismissable warning that some pages look the same. Never removes anything. Its height follows its text. */
@Composable
internal fun DuplicatePagesBanner(groups: List<List<Int>>) {
    var dismissed by rememberSaveable(groups) { mutableStateOf(false) }
    if (dismissed) return
    val pages = groups.flatten().sorted().joinToString(", ")
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(stringResource(R.string.document_duplicate_pages, pages), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.document_duplicate_dismiss)) }
        }
    }
}
