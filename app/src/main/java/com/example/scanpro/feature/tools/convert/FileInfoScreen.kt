package com.example.scanpro.feature.tools.convert

import com.example.scanpro.core.ui.PreviewedBackHandler
import com.example.scanpro.feature.tools.FileInfoSession
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.pages.actions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import com.example.scanpro.imaging.PdfSignatureCheck
import com.example.scanpro.core.designsystem.AssistChip
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.TextInputDialog
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.imaging.metadata.FileFamily
import com.example.scanpro.imaging.metadata.FileFormat
import com.example.scanpro.imaging.metadata.FileMetadata
import com.example.scanpro.imaging.metadata.MetaField
import com.example.scanpro.imaging.metadata.MetaGroup
import com.example.scanpro.imaging.metadata.MetadataEdit
import com.example.scanpro.imaging.metadata.Sensitivity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import java.text.DateFormat
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.LocalChangeFile
import androidx.compose.foundation.layout.heightIn

internal const val FILE_INFO_STAGE_LOCATION_TAG = "file-info-stage-location"
internal const val FILE_INFO_STAGE_PERSONAL_TAG = "file-info-stage-personal"
internal const val FILE_INFO_STAGE_ALL_TAG = "file-info-stage-all"
internal const val FILE_INFO_CONFIRM_TAG = "file-info-confirm-remove"

/** Groups with more rows than this start folded, showing the first few. */
private const val FOLDED_ROWS = 8

/**
 * File info and metadata (F243): any file's details, grouped, searchable, with the ones this format can change marked
 * with a pencil (tap to edit) and the rest with a lock. Privacy actions at the top (Remove location, Remove personal
 * details, Remove all), export as JSON or CSV, and Save a copy once something is edited. The original is never changed.
 */
internal fun encodePendingMetadata(pending: Map<String, String>): List<String> =
    pending.entries.flatMap { (k, v) -> listOf(k, v) }

internal fun decodePendingMetadata(saved: List<String>): Map<String, String> =
    saved.chunked(2).mapNotNull { chunk -> if (chunk.size == 2) chunk[0] to chunk[1] else null }.toMap()

/**
 * T4: the privacy actions waiting to be saved. Nothing is written when a chip is tapped; the rows they would take out
 * are struck through, and the save asks first ("Remove 7 fields?").
 */
internal data class PrivacyStage(val location: Boolean = false, val personal: Boolean = false, val all: Boolean = false) {
    val isEmpty: Boolean get() = !location && !personal && !all
}

/**
 * The ids of the fields [stage] would take out of [meta], as [FileMetadataEngine.write] does: Remove all takes every
 * detail the file carries (not the file's own facts or its counted contents); personal details on a picture take its
 * location too, as the writer drops GPS with them.
 */
internal fun stagedRemovalIds(meta: FileMetadata, stage: PrivacyStage): Set<String> {
    if (stage.isEmpty) return emptySet()
    val image = meta.format.family == FileFamily.IMAGE
    return meta.fields.filter { field ->
        when {
            field.value.isEmpty() -> false
            stage.all && meta.abilities.canRemoveAll -> field.group != MetaGroup.FILE && field.group != MetaGroup.CONTENTS
            else -> (stage.location && field.sensitivity == Sensitivity.LOCATION) ||
                (stage.personal && (field.sensitivity == Sensitivity.PERSONAL || (image && field.sensitivity == Sensitivity.LOCATION)))
        }
    }.map { it.id }.toSet()
}

/** The one edit the save writes: the typed changes and the staged privacy actions together. */
internal fun stagedEdit(pending: Map<String, String>, stage: PrivacyStage): MetadataEdit = MetadataEdit(
    values = pending.mapValues { it.value.ifEmpty { null } },
    removeLocation = stage.location,
    removePersonal = stage.personal,
    removeAll = stage.all
)

private val MetadataPendingSaver = listSaver<Map<String, String>, String>(
    save = { encodePendingMetadata(it) },
    restore = ::decodePendingMetadata
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FileInfoScreen(
    session: FileInfoSession,
    onDismiss: () -> Unit,
    onSave: (MetadataEdit) -> Unit,
    onExport: (json: Boolean) -> Unit,
    onCheckSignatures: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val meta = session.meta
    val abilities = meta.abilities
    // Edits waiting to be saved, by field id: a value, or "" to remove.
    var pending by rememberSaveable(session.uri.toString(), stateSaver = MetadataPendingSaver) { mutableStateOf(emptyMap()) }
    var query by rememberSaveable(session.uri.toString()) { mutableStateOf("") }
    var editing by rememberSaveable(session.uri.toString()) { mutableStateOf<String?>(null) }
    var stageLocation by rememberSaveable(session.uri.toString()) { mutableStateOf(false) }
    var stagePersonal by rememberSaveable(session.uri.toString()) { mutableStateOf(false) }
    var stageAll by rememberSaveable(session.uri.toString()) { mutableStateOf(false) }
    var confirming by rememberSaveable(session.uri.toString()) { mutableStateOf(false) }
    val stage = PrivacyStage(stageLocation, stagePersonal, stageAll)
    val removals = stagedRemovalIds(meta, stage)
    // Every field the save would change once: typed edits, plus the rows the staged actions strike through.
    val changeCount = (pending.keys + removals).size
    val shown = meta.search(query)

    ToolPage(
        title = stringResource(R.string.tools_card_pdf_info),
        onClose = onDismiss,
        unsaved = changeCount > 0,
        actionLabel = if (changeCount == 0) stringResource(R.string.meta_action_save) else pluralStringResource(R.plurals.meta_action_save_changes, changeCount, changeCount),
        onAction = { if (stage.isEmpty) onSave(stagedEdit(pending, stage)) else confirming = true },
        actionEnabled = pending.isNotEmpty() || !stage.isEmpty,
        actionSupport = if (pending.isEmpty() && abilities.canEdit) stringResource(R.string.meta_action_hint) else null,
        demoToolId = "pdf_info"
    ) {
        if (meta.format.family == FileFamily.PDF || meta.format.family == FileFamily.IMAGE) PickedFileRow(session.uri)
        else FileHeader(meta.fileName, meta.format.name, formatBytes(context, meta.sizeBytes), meta.format.family)

        if (abilities.readOnlyReason != 0) {
            ImageToolNotice(stringResource(abilities.readOnlyReason))
        }

        val removeLocation = abilities.canRemoveLocation && meta.hasLocation
        val removePersonal = abilities.canRemovePersonal && meta.hasPersonal
        ToolTour("pdf_info", ready = removePersonal && pending.isEmpty() && stage.isEmpty)
        if (removeLocation || removePersonal || abilities.canRemoveAll) {
            ToolSection(stringResource(R.string.meta_section_privacy)) {
                // T4: each chip only marks what would go (tap again to keep it); the save button asks first.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (removeLocation) FilterChip(
                        selected = stageLocation || stageAll,
                        enabled = !stageAll,
                        onClick = { stageLocation = !stageLocation },
                        label = { Text(stringResource(R.string.meta_remove_location)) },
                        leadingIcon = { Icon(Icons.Default.LocationOff, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.testTag(FILE_INFO_STAGE_LOCATION_TAG)
                    )
                    if (removePersonal) FilterChip(
                        selected = stagePersonal || stageAll,
                        enabled = !stageAll,
                        onClick = { stagePersonal = !stagePersonal },
                        label = { Text(stringResource(R.string.meta_remove_personal)) },
                        leadingIcon = { Icon(Icons.Default.PersonOff, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.coachTarget("info-personal").testTag(FILE_INFO_STAGE_PERSONAL_TAG)
                    )
                    // Remove all is the destructive one: red outline and text, red fill when chosen.
                    if (abilities.canRemoveAll) FilterChip(
                        selected = stageAll,
                        onClick = { stageAll = !stageAll },
                        label = { Text(stringResource(R.string.meta_remove_all)) },
                        leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = MaterialTheme.colorScheme.error,
                            iconColor = MaterialTheme.colorScheme.error,
                            selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true, selected = stageAll,
                            borderColor = MaterialTheme.colorScheme.error, selectedBorderColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.testTag(FILE_INFO_STAGE_ALL_TAG)
                    )
                }
                ToolHint(stringResource(R.string.r7_meta_privacy_hint))
            }
        }

        SignatureSection(session, onCheckSignatures)
        // Back clears the search first.
        PreviewedBackHandler(enabled = query.isNotEmpty()) { query = "" }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.meta_search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, stringResource(R.string.meta_clear_search)) } }
            } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (shown.isEmpty()) ToolHint(stringResource(R.string.meta_search_none))

        MetaGroup.entries.forEach { group ->
            val rows = shown.filter { it.group == group }
            if (rows.isNotEmpty()) {
                FieldGroup(
                    title = stringResource(groupTitle(group)),
                    rows = rows,
                    // While searching, every match shows.
                    foldable = query.isBlank(),
                    pending = pending,
                    removals = removals,
                    showLocks = abilities.canEdit,
                    onEdit = { editing = it.id }
                )
            }
        }

        ToolSection(stringResource(R.string.meta_section_export)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { onExport(true) }, label = { Text("JSON") }, leadingIcon = { Icon(Icons.Default.DataObject, contentDescription = null, modifier = Modifier.size(18.dp)) })
                AssistChip(onClick = { onExport(false) }, label = { Text("CSV") }, leadingIcon = { Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp)) })
            }
            ToolHint(stringResource(R.string.meta_export_hint, meta.fields.size))
        }
        ToolHint(stringResource(R.string.meta_formats_note, FileFormat.knownExtensionCount))
    }

    if (confirming) {
        // "Remove 7 fields?" with the count before and after, so the person sees how much goes before anything is written.
        val before = meta.fields.count { it.value.isNotEmpty() }
        val gone = removals.size
        DecisionSheet(
            title = pluralStringResource(R.plurals.r7_meta_remove_title, gone, gone),
            body = stringResource(R.string.r7_meta_before_after, before, (before - gone).coerceAtLeast(0)) + " " +
                stringResource(R.string.r7_meta_original_kept),
            actions = listOf(
                DecisionAction(stringResource(R.string.r7_meta_remove_confirm), DecisionStyle.DESTRUCTIVE_FILLED, FILE_INFO_CONFIRM_TAG) {
                    confirming = false
                    onSave(stagedEdit(pending, stage))
                },
                DecisionAction(stringResource(R.string.tools_form_keep_editing)) { confirming = false }
            ),
            onDismiss = { confirming = false }
        )
    }

    editing?.let { fieldId ->
        val field = meta.fields.firstOrNull { it.id == fieldId }
        if (field == null) {
            editing = null
        } else {
            val shownName = fieldName(field)
            TextInputDialog(
                title = shownName,
                initial = pending[field.id] ?: field.value,
                label = shownName,
                allowBlank = true,
                message = stringResource(R.string.meta_edit_hint),
                onDismiss = { editing = null }
            ) { value ->
                pending = if (value == field.value) pending - field.id else pending + (field.id to value.trim())
                editing = null
            }
        }
    }
}

@Composable
private fun FileHeader(name: String, format: String, size: String, family: FileFamily) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(familyIcon(family), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(10.dp).size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("$format · $size", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LocalChangeFile.current?.let { change ->
                    TextButton(onClick = change, modifier = Modifier.heightIn(min = 48.dp).testTag("picked-file-change")) { Text(stringResource(R.string.tools_picked_change)) }
                }
            }
        }
    }
}

private fun familyIcon(family: FileFamily): ImageVector = when (family) {
    FileFamily.PDF -> Icons.Default.PictureAsPdf
    FileFamily.IMAGE, FileFamily.RAW_IMAGE, FileFamily.VECTOR_IMAGE -> Icons.Default.Image
    FileFamily.AUDIO -> Icons.Default.Audiotrack
    FileFamily.VIDEO -> Icons.Default.Movie
    FileFamily.OFFICE, FileFamily.OFFICE_LEGACY, FileFamily.OPEN_DOCUMENT, FileFamily.EBOOK, FileFamily.TEXT -> Icons.Default.Description
    FileFamily.ARCHIVE -> Icons.Default.FolderZip
    FileFamily.OTHER -> Icons.Default.InsertDriveFile
}

private fun groupTitle(group: MetaGroup): Int = when (group) {
    MetaGroup.FILE -> R.string.meta_group_file
    MetaGroup.DOCUMENT -> R.string.meta_group_document
    MetaGroup.IMAGE -> R.string.meta_group_image
    MetaGroup.CAMERA -> R.string.meta_group_camera
    MetaGroup.LOCATION -> R.string.meta_group_location
    MetaGroup.AUDIO -> R.string.meta_group_audio
    MetaGroup.VIDEO -> R.string.meta_group_video
    MetaGroup.CONTENTS -> R.string.meta_group_contents
    MetaGroup.TAGS -> R.string.meta_group_tags
}

/** One group of details in a card; long groups fold to their first rows, with "Show all" under them. */
@Composable
private fun FieldGroup(
    title: String,
    rows: List<MetaField>,
    foldable: Boolean,
    pending: Map<String, String>,
    removals: Set<String>,
    showLocks: Boolean,
    onEdit: (MetaField) -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val folded = foldable && !open && rows.size > FOLDED_ROWS
    val visible = if (folded) rows.take(FOLDED_ROWS) else rows
    ToolSection(title) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column {
                visible.forEachIndexed { i, field ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    FieldRow(field, pending[field.id], field.id in removals, showLocks, onEdit)
                }
                if (foldable && rows.size > FOLDED_ROWS) {
                    TextButton(onClick = { open = !open }, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(if (open) stringResource(R.string.meta_show_fewer) else pluralStringResource(R.plurals.meta_show_all, rows.size, rows.size))
                    }
                }
            }
        }
    }
}

/** The app's own name for a detail in the phone's language; a format tag keeps the name its format gives it. */
@Composable
private fun fieldName(field: MetaField): String = if (field.label != 0) stringResource(field.label) else field.name

@Composable
private fun FieldRow(field: MetaField, pendingValue: String?, removing: Boolean, showLocks: Boolean, onEdit: (MetaField) -> Unit) {
    val changed = pendingValue != null
    val value = pendingValue ?: field.value
    val readOnly = stringResource(R.string.meta_read_only)
    val name = fieldName(field)
    val editLabel = stringResource(R.string.meta_edit_field, name)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (field.editable) Modifier.clickable { onEdit(field) } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                // Why the privacy actions would take it out.
                when (field.sensitivity) {
                    Sensitivity.LOCATION -> Icon(Icons.Default.LocationOn, stringResource(R.string.meta_is_location), tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 4.dp).size(14.dp))
                    Sensitivity.PERSONAL -> Icon(Icons.Default.Person, stringResource(R.string.meta_is_personal), tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(start = 4.dp).size(14.dp))
                    Sensitivity.NONE -> Unit
                }
                if (field.source.isNotEmpty()) {
                    Text(" · ${field.source}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1)
                }
            }
            Text(
                when {
                    changed && value.isEmpty() -> stringResource(R.string.meta_will_be_removed)
                    value.isEmpty() -> stringResource(R.string.meta_empty)
                    else -> value
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (changed) FontWeight.SemiBold else FontWeight.Normal,
                // T4: a staged privacy action strikes the row through in red until it is saved or undone.
                textDecoration = if (removing) TextDecoration.LineThrough else null,
                color = when {
                    removing -> MaterialTheme.colorScheme.error
                    changed -> MaterialTheme.colorScheme.primary
                    value.isEmpty() -> MaterialTheme.colorScheme.outline
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        when {
            field.editable -> Icon(Icons.Default.Edit, editLabel, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp).size(18.dp))
            showLocks -> Icon(Icons.Default.Lock, readOnly, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 8.dp).size(16.dp).semantics { contentDescription = readOnly })
        }
    }
}

/**
 * F537: each digital signature's state, worded so it never claims more than was checked: integrity only; who signed it
 * and whether the certificate was revoked are said to be not checked (`SECURITY.md` rule 10).
 */
@Composable
internal fun SignatureSection(session: FileInfoSession, onCheck: ((String) -> Unit)? = null) {
    val results = session.signatures
    if (!session.signaturesLocked && !session.signaturesUnchecked && results.isNullOrEmpty()) return
    ToolSection(stringResource(R.string.meta_section_signatures)) {
        if (session.signaturesLocked) {
            ToolHint(stringResource(R.string.meta_sig_locked))
            if (onCheck != null) {
                // R258: the password is kept in memory only (plain remember, never saved with the screen's state) and cleared once sent.
                var password by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.meta_sig_password_label)) },
                    singleLine = true,
                    isError = session.signaturesWrongPassword,
                    supportingText = if (session.signaturesWrongPassword) ({ Text(stringResource(R.string.meta_sig_wrong_password)) }) else null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    onClick = { val typed = password; password = ""; onCheck(typed) },
                    enabled = password.isNotEmpty()
                ) { Text(stringResource(R.string.meta_sig_check_action)) }
            }
            return@ToolSection
        }
        if (session.signaturesUnchecked) {
            ToolHint(stringResource(R.string.meta_sig_not_checked))
            return@ToolSection
        }
        val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
        results.orEmpty().forEach { result ->
            val (icon, tint, state) = when (result.integrity) {
                PdfSignatureCheck.Integrity.INTACT -> Triple(Icons.Default.CheckCircle, MaterialTheme.colorScheme.primary, R.string.meta_sig_intact)
                PdfSignatureCheck.Integrity.CHANGED_AFTER -> Triple(Icons.Default.Warning, MaterialTheme.colorScheme.tertiary, R.string.meta_sig_changed_after)
                PdfSignatureCheck.Integrity.BROKEN -> Triple(Icons.Default.Error, MaterialTheme.colorScheme.error, R.string.meta_sig_broken)
                PdfSignatureCheck.Integrity.UNSUPPORTED -> Triple(Icons.AutoMirrored.Filled.HelpOutline, MaterialTheme.colorScheme.onSurfaceVariant, R.string.meta_sig_unsupported)
            }
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(state), style = MaterialTheme.typography.bodyMedium)
                    val who = result.signer ?: stringResource(R.string.meta_sig_signer_unknown)
                    val line = result.signedAt?.let { stringResource(R.string.meta_sig_by_on, who, dateFormat.format(it)) }
                        ?: stringResource(R.string.meta_sig_by, who)
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ToolHint(stringResource(R.string.meta_sig_trust_note))
    }
}
