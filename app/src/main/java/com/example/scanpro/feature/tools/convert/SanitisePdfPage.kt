package com.example.scanpro.feature.tools.convert

import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.kind
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.imaging.PdfSanitiseTools
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import com.example.scanpro.feature.tools.toolFailureText
import kotlinx.coroutines.CancellationException

/** What the scan of the picked PDF came to: still reading, the findings, or why it could not be read. */
internal sealed class SanitiseScan {
    data object Reading : SanitiseScan()
    data class Found(val findings: PdfSanitiseTools.Findings) : SanitiseScan()
    data class Failed(val message: String) : SanitiseScan()
}

/**
 * Remove hidden data (N7): the picked PDF is scanned first, and each kind of hidden data is listed with how many were
 * found and a box to tick. Kinds with nothing found are shown greyed so the person sees they were checked.
 */
@Composable
internal fun SanitisePdfPage(uri: Uri, onDismiss: () -> Unit, onConfirm: (Set<Category>) -> Unit) {
    val context = LocalContext.current
    val failedText = stringResource(R.string.sanitise_scan_failed)
    val scan by produceState<SanitiseScan>(SanitiseScan.Reading, uri) {
        value = try {
            SanitiseScan.Found(PdfSanitiseTools.inspect(context, uri))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SanitiseScan.Failed(toolFailureText(error, failedText))
        }
    }
    SanitisePdfContent(uri, scan, onDismiss, onConfirm)
}

@Composable
internal fun SanitisePdfContent(uri: Uri?, scan: SanitiseScan, onDismiss: () -> Unit, onConfirm: (Set<Category>) -> Unit) {
    var ticked by rememberSaveable { mutableStateOf(PdfSanitiseTools.DEFAULT_ON.map { it.name }) }
    val findings = (scan as? SanitiseScan.Found)?.findings
    val chosen = Category.values().filter { it.name in ticked && (findings?.count(it) ?: 0) > 0 }.toSet()
    val anything = chosen.isNotEmpty() || (findings?.earlierVersions ?: 0) > 0
    ToolPage(
        title = stringResource(R.string.tools_card_sanitise),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.sanitise_action),
        actionIcon = Icons.Default.CleaningServices,
        onAction = { onConfirm(chosen) },
        actionEnabled = findings != null && anything,
        actionSupport = when {
            scan is SanitiseScan.Failed -> scan.message
            findings != null && !anything -> stringResource(R.string.sanitise_nothing_ticked)
            else -> null
        },
        demoToolId = "sanitise",
        about = stringResource(R.string.hint_tool_sanitise) + " " + stringResource(R.string.sanitise_body)
    ) {
        if (uri != null) PickedFileRow(uri)
        when (scan) {
            SanitiseScan.Reading -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                FileLoadingAnimation(size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.sanitise_scanning), style = MaterialTheme.typography.bodyMedium)
            }
            is SanitiseScan.Failed -> ToolHint(scan.message)
            is SanitiseScan.Found -> {
                ToolSection(stringResource(R.string.sanitise_section_found)) {
                    Category.values().forEach { category ->
                        val count = scan.findings.count(category)
                        CategoryRow(
                            title = stringResource(PdfSanitiseTools.labelOf(category)),
                            hint = stringResource(PdfSanitiseTools.hintOf(category)),
                            count = count,
                            checked = count > 0 && category.name in ticked,
                            onChange = { on -> ticked = if (on) ticked + category.name else ticked - category.name }
                        )
                    }
                }
                ToolSection(stringResource(R.string.sanitise_section_versions)) {
                    val signatures = scan.findings.signatures
                    if (signatures > 0) {
                        ToolHint(pluralStringResource(R.plurals.sanitise_signed, signatures, signatures))
                    }
                    val versions = scan.findings.earlierVersions
                    ToolHint(
                        if (versions > 0) pluralStringResource(R.plurals.sanitise_versions, versions, versions)
                        else stringResource(R.string.sanitise_versions_none)
                    )
                    ToolHint(stringResource(R.string.sanitise_ocr_text_hint))
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(title: String, hint: String, count: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    val found = count > 0
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = checked, enabled = found, role = Role.Checkbox, onValueChange = onChange)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = null, enabled = found, modifier = Modifier.wrapContentSize())
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (found) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (found) pluralStringResource(R.plurals.sanitise_found_count, count, count) else stringResource(R.string.sanitise_none_found),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (found) FontWeight.SemiBold else FontWeight.Normal,
                color = if (found) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.wrapContentSize()
            )
        }
    }
}
