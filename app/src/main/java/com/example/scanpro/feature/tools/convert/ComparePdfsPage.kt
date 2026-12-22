package com.example.scanpro.feature.tools.convert

import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.feature.tools.FileThumbnail
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compare PDFs (F296): the two files, which can be swapped or picked again, and whether case counts. [files] holds the
 * original first and the changed one second; either may still be missing (picked one at a time).
 */
@Composable
internal fun ComparePdfsPage(
    files: List<Uri?>,
    displayName: (Uri) -> String,
    onPick: (slot: Int) -> Unit,
    onSwap: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (original: Uri, changed: Uri, ignoreCase: Boolean) -> Unit
) {
    var ignoreCase by rememberSaveable { mutableStateOf(false) }
    val original = files.getOrNull(0)
    val changed = files.getOrNull(1)
    val ready = original != null && changed != null
    ToolPage(
        title = stringResource(R.string.tools_card_compare),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_compare_action),
        actionIcon = Icons.Default.Difference,
        onAction = { if (original != null && changed != null) onConfirm(original, changed, ignoreCase) },
        actionEnabled = ready,
        actionSupport = if (ready) null else stringResource(R.string.tools_compare_need_two),
        demoToolId = "compare",
        about = stringResource(R.string.hint_tool_compare)
    ) {
        ToolTour("compare", ready)
        ToolSection(stringResource(R.string.tools_compare_files_title)) {
            CompareFileRow(stringResource(R.string.tools_compare_original), original, displayName) { onPick(0) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                FilledTonalButton(onClick = onSwap, enabled = original != null || changed != null, modifier = Modifier.coachTarget("compare-swap")) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.tools_compare_swap))
                }
            }
            CompareFileRow(stringResource(R.string.tools_compare_changed), changed, displayName) { onPick(1) }
        }
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .toggleable(value = ignoreCase, role = Role.Switch, onValueChange = { ignoreCase = it })
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tools_compare_ignore_case), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.tools_compare_ignore_case_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = ignoreCase, onCheckedChange = null)
            }
        }
        ToolHint(stringResource(R.string.tools_compare_body))
    }
}

/** One of the two files: its role, its first page and name (or "Choose a PDF"); tapping it picks another. */
@Composable
private fun CompareFileRow(role: String, uri: Uri?, displayName: (Uri) -> String, onPick: () -> Unit) {
    val name by produceState<String?>(null, uri) {
        value = uri?.let { withContext(Dispatchers.IO) { runCatching { displayName(it) }.getOrNull() } }
    }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.tools_compare_pick_label), onClick = onPick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (uri != null) {
                FileThumbnail(uri, "pdf", "compare:$uri", Modifier.requiredSize(width = 46.dp, height = 60.dp))
            } else {
                Box(Modifier.requiredSize(width = 46.dp, height = 60.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(role, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FileNameText(
                    if (uri == null) stringResource(R.string.tools_compare_choose) else name ?: "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (uri == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
