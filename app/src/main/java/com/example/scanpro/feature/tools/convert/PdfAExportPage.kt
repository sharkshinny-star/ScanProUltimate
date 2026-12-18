package com.example.scanpro.feature.tools.convert

import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.rememberPdfFacts
import com.example.scanpro.imaging.PdfAExportTools

/**
 * PDF/A export (N6): says what the copy will change and that it is made for PDF/A-2b but not checked by a validator,
 * then makes it.
 */
@Composable
internal fun PdfAExportPage(fileName: String?, onDismiss: () -> Unit, onConfirm: () -> Unit, uri: Uri? = null) {
    // T19: the file's own facts, counted before anything is written (a protected file is said so; the page still opens).
    val facts = uri?.let { rememberPdfFacts(it).value }
    val surveyed = uri?.let { rememberPdfSurvey(it) { doc -> PdfAExportTools.survey(doc) }.value }
    val survey = (surveyed as? Survey.Ready<PdfAExportTools.Survey>)?.value
    ToolPage(
        title = stringResource(R.string.tools_card_pdfa),
        onClose = onDismiss,
        actionLabel = stringResource(R.string.pdfa_action),
        actionIcon = Icons.Default.Archive,
        onAction = onConfirm,
        demoToolId = "pdfa",
        about = stringResource(R.string.hint_tool_pdfa)
    ) {
        if (uri != null) PickedFileRow(uri)
        else if (!fileName.isNullOrBlank()) FileNameText(fileName, style = MaterialTheme.typography.titleMedium)
        if (survey != null) {
            FactsCard {
                FactRow(stringResource(R.string.r7_pdfa_fact_fonts), survey.fontsToEmbed.toString())
                FactRow(stringResource(R.string.r7_pdfa_fact_pictures), survey.pagesToPictures.toString())
                if (facts != null) {
                    val after = PdfAExportTools.estimateBytes(facts.sizeBytes, survey)
                    FactRow(stringResource(R.string.r7_pdfa_fact_size), stringResource(R.string.r7_pdfa_size_value, android.text.format.Formatter.formatShortFileSize(LocalContext.current, after)))
                }
            }
        }
        ToolSection(stringResource(R.string.pdfa_changes_title)) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(R.string.pdfa_change_fonts, R.string.pdfa_change_pictures, R.string.pdfa_change_removed, R.string.pdfa_change_colour)
                        .forEach { PdfAPoint(stringResource(it)) }
                }
            }
        }
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.requiredSize(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.pdfa_not_validated), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        ToolHint(stringResource(R.string.pdfa_body))
    }
}

@Composable
private fun PdfAPoint(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.requiredSize(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
