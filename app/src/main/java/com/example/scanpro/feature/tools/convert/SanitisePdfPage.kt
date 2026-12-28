package com.example.scanpro.feature.tools.convert

import com.example.scanpro.feature.tools.choiceHintColour
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.core.designsystem.isLargeText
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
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
    // T24: the button says how much goes ("Remove 5 items"), counted from what is ticked.
    val items = findings?.let { f -> chosen.sumOf { f.count(it) } } ?: 0
    ToolPage(
        title = stringResource(R.string.tools_card_sanitise),
        onClose = onDismiss,
        actionLabel = if (items > 0) pluralStringResource(R.plurals.r7_sanitise_action_count, items, items) else stringResource(R.string.sanitise_action),
        actionIcon = Icons.Default.CleaningServices,
        onAction = { onConfirm(chosen) },
        actionEnabled = findings != null && anything,
        actionSupportIsHint = scan !is SanitiseScan.Failed,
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
                            examples = scan.findings.examples(category).map { exampleText(it) },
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

/** "Author: J. Smith" for document details whose key the app can name; the value alone for the other kinds. */
@Composable
private fun exampleText(example: PdfSanitiseTools.Example): String {
    val label = when (example.key) {
        "" -> return example.value
        "Author" -> stringResource(R.string.meta_field_author)
        "Creator" -> stringResource(R.string.meta_field_created_with)
        "Producer" -> stringResource(R.string.meta_field_pdf_producer)
        "Title" -> stringResource(R.string.meta_field_title)
        "Subject" -> stringResource(R.string.meta_field_subject)
        "Keywords" -> stringResource(R.string.meta_field_keywords)
        else -> example.key
    }
    return stringResource(R.string.r7_sanitise_example, label, example.value)
}

/**
 * One kind of hidden data (T24): a tinted, outlined card when ticked, with up to three real values found in the file
 * under its explanation, so the person sees what will go before choosing.
 */
@Composable
private fun CategoryRow(title: String, hint: String, count: Int, examples: List<String>, checked: Boolean, onChange: (Boolean) -> Unit) {
    val found = count > 0
    // In large text a count beside the words left them a column one letter wide, and a long one breaks them: it then
    // stands under them.
    val countText = if (found) pluralStringResource(R.plurals.sanitise_found_count, count, count) else stringResource(R.string.sanitise_none_found)
    val countWidth = rememberTextMeasurer().measure(countText, MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false).size.width
    val under = isLargeText() || with(LocalDensity.current) { countWidth.toDp() } > 88.dp
    val countLabel = @Composable {
        Text(
            countText,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (found) FontWeight.SemiBold else FontWeight.Normal,
            // On a ticked card the tint is under it: its on-colour, not the accent (F805).
            color = if (!found) choiceHintColour(checked) else if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
            maxLines = if (under) 2 else 1
        )
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(if (checked) 2.dp else 1.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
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
                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (found) LocalContentColor.current else choiceHintColour(checked)
                )
                Text(hint, style = MaterialTheme.typography.bodySmall, color = choiceHintColour(checked))
                if (found) examples.forEach { example ->
                    Text(
                        example,
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = LocalContentColor.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (under) countLabel()
            }
            if (!under) {
                Spacer(Modifier.width(8.dp))
                countLabel()
            }
        }
    }
}
