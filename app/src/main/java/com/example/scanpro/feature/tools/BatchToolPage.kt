package com.example.scanpro.feature.tools

import com.example.scanpro.core.ui.AddMoreRow
import com.example.scanpro.core.designsystem.isLargeText
import com.example.scanpro.core.designsystem.FileNameText
import com.example.scanpro.feature.tools.edit.kind
import com.example.scanpro.feature.tools.image.ImageToolNotice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.R
import com.example.scanpro.imaging.BatchChain
import com.example.scanpro.imaging.BatchChainStore
import com.example.scanpro.imaging.BatchStep
import com.example.scanpro.imaging.BatchTools
import com.example.scanpro.imaging.CompressionPreset
import com.example.scanpro.imaging.PageNumberFormat
import com.example.scanpro.imaging.PageNumberGeometry
import com.example.scanpro.imaging.PageNumberPosition
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ReadyMadeChain
import org.json.JSONArray
import androidx.compose.ui.graphics.vector.ImageVector

/** Keeps the chain being built through a rotation, as the same JSON a saved chain uses (no password in it). */
private val StepsSaver = Saver<List<BatchStep>, String>(
    save = { steps -> JSONArray().also { array -> steps.forEach { array.put(it.toJson()) } }.toString() },
    restore = { text ->
        runCatching { JSONArray(text) }.getOrNull()?.let { array ->
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(BatchStep::fromJson) }
        }.orEmpty()
    }
)

/**
 * Batch processing (F298): the picked files, the chain of steps (added, removed, reordered and edited here), the
 * ready-made and saved chains, and the password when the chain ends with Protect. The password is held only while this
 * page is open (plain `remember`, never saved state) and is never part of a saved chain.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatchDialog(
    fileNames: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (steps: List<BatchStep>, password: String?) -> Unit,
    /** True when more than [BatchTools.MAX_FILES] were picked and the rest were left out. */
    trimmed: Boolean = false,
    /** Picks more PDFs for this batch; null hides the "Add more" row. */
    onAddFiles: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val store = remember { BatchChainStore(context) }
    var steps by rememberSaveable(stateSaver = StepsSaver) { mutableStateOf(emptyList()) }
    var password by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(store.load()) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var adding by remember { mutableStateOf(false) }
    var chainName by rememberSaveable { mutableStateOf("") }
    var saveNote by remember { mutableStateOf<String?>(null) }
    // The saved chain the user asked to delete, waiting for their yes.
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    fun update(next: List<BatchStep>) { steps = BatchStep.normalise(next) }

    val protects = steps.any { it is BatchStep.Protect }
    val passwordOk = !protects || password.length >= PdfSecurity.MIN_PASSWORD_LENGTH
    val problem = when {
        steps.isEmpty() -> stringResource(R.string.tools_batch_no_steps)
        !passwordOk -> stringResource(R.string.tools_batch_password_hint, PdfSecurity.MIN_PASSWORD_LENGTH)
        else -> null
    }
    val savedText = stringResource(R.string.tools_batch_saved, chainName.trim())
    val fullText = stringResource(R.string.tools_batch_chains_full, BatchChainStore.MAX_CHAINS)

    ToolPage(
        title = stringResource(R.string.tools_card_batch),
        onClose = onDismiss,
        // Steps put together here and not saved as a chain are asked about before they are lost.
        unsaved = steps.isNotEmpty() && saved.none { it.steps == steps },
        actionLabel = pluralStringResource(R.plurals.tools_batch_action_files, fileNames.size, fileNames.size),
        actionIcon = Icons.Default.DynamicFeed,
        onAction = { onConfirm(steps, password.takeIf { protects }) },
        actionEnabled = problem == null && fileNames.isNotEmpty(),
        actionSupport = problem,
        actionSupportIsHint = steps.isEmpty() || password.isEmpty(),
        demoToolId = "batch",
        about = stringResource(R.string.tools_batch_body)
    ) {
        ToolSection(stringResource(R.string.tools_batch_files_title)) {
            ToolHint(pluralStringResource(R.plurals.tools_batch_files_count, fileNames.size, fileNames.size))
            val more = fileNames.size - FILES_SHOWN
            fileNames.take(FILES_SHOWN).forEach { FileNameText(it, Modifier.fillMaxWidth().padding(vertical = 4.dp)) }
            if (more > 0) Text(pluralStringResource(R.plurals.tools_batch_files_more, more, more), style = MaterialTheme.typography.bodyMedium)
            // Nothing more fits once the batch is full.
            if (onAddFiles != null && fileNames.size < BatchTools.MAX_FILES) AddMoreRow(stringResource(R.string.tools_add_more), stringResource(R.string.tools_add_more_pdfs), onAddFiles)
            if (trimmed) ImageToolNotice(stringResource(R.string.tools_batch_too_many, BatchTools.MAX_FILES))
        }

        deleting?.let { name ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text(stringResource(R.string.tools_batch_chain_delete_title, name)) },
                text = { Text(stringResource(R.string.tools_batch_chain_delete_body)) },
                confirmButton = { TextButton(onClick = { store.delete(name); saved = store.load(); deleting = null }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.common_cancel)) } }
            )
        }
        ToolTour("batch", ready = steps.isEmpty())
        ToolSection(stringResource(R.string.tools_batch_chains_title)) {
            FlowRow(Modifier.coachTarget("batch-chains"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ReadyMadeChain.entries.forEach { chain ->
                    AssistChip(
                        onClick = { update(chain.steps); saveNote = null },
                        label = { Text(readyMadeName(chain), maxLines = 3, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.widthIn(max = 280.dp)
                    )
                }
                saved.forEach { chain ->
                    InputChip(
                            shape = androidx.compose.foundation.shape.CircleShape,
                        selected = false,
                        onClick = { update(chain.steps); chainName = chain.name; saveNote = null },
                        label = { Text(chain.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            IconButton(
                                // Asked first: the cross sits right beside the chip that loads the chain (review of F298).
                                onClick = { deleting = chain.name },
                                modifier = Modifier.requiredSize(32.dp)
                            ) {
                                Icon(Icons.Default.Close, stringResource(R.string.tools_batch_chain_delete, chain.name), Modifier.size(18.dp))
                            }
                        },
                        modifier = Modifier.widthIn(max = 280.dp)
                    )
                }
            }
        }

        ToolSection(stringResource(R.string.tools_batch_steps_title)) {
            if (steps.isEmpty()) ToolHint(stringResource(R.string.tools_batch_no_steps))
            steps.forEachIndexed { index, step ->
                val last = index == steps.lastIndex
                val nextIsProtect = steps.getOrNull(index + 1) is BatchStep.Protect
                StepRow(
                    number = index + 1,
                    title = stepTitle(step),
                    summary = stepSummary(step),
                    canMoveUp = index > 0 && step !is BatchStep.Protect,
                    canMoveDown = !last && !nextIsProtect && step !is BatchStep.Protect,
                    editable = step.hasSettings,
                    onMoveUp = { update(steps.toMutableList().apply { add(index - 1, removeAt(index)) }) },
                    onMoveDown = { update(steps.toMutableList().apply { add(index + 1, removeAt(index)) }) },
                    onEdit = { editing = index },
                    onRemove = { update(steps.toMutableList().apply { removeAt(index) }) }
                )
            }
            Box {
                OutlinedButton(onClick = { adding = true }, modifier = Modifier.coachTarget("batch-add")) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.tools_batch_add_step))
                }
                DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                    BatchStep.KINDS.filter { kind -> !(kind is BatchStep.Protect && protects) }.forEach { kind ->
                        DropdownMenuItem(
                            text = { Text(stepTitle(kind)) },
                            onClick = { adding = false; update(steps + kind) }
                        )
                    }
                }
            }
            if (protects) ToolHint(stringResource(R.string.tools_batch_protect_last))
        }

        if (protects) {
            ToolSection(stringResource(R.string.tools_batch_step_protect)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.tools_batch_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag(TAG_PASSWORD)
                )
                ToolHint(stringResource(R.string.tools_batch_password_hint, PdfSecurity.MIN_PASSWORD_LENGTH))
            }
        }

        ToolSection(stringResource(R.string.tools_batch_save_title)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = chainName,
                    onValueChange = { chainName = it.take(MAX_NAME_CHARS); saveNote = null },
                    label = { Text(stringResource(R.string.tools_batch_chain_name)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag(TAG_CHAIN_NAME)
                )
                TextButton(
                    onClick = {
                        val ok = store.save(BatchChain(chainName.trim(), steps))
                        saved = store.load()
                        saveNote = if (ok) savedText else fullText
                    },
                    enabled = chainName.isNotBlank() && steps.isNotEmpty()
                ) { Text(stringResource(R.string.common_save)) }
            }
            saveNote?.let { ToolHint(it) }
        }
    }

    editing?.let { index ->
        val step = steps.getOrNull(index)
        if (step == null || !step.hasSettings) {
            editing = null
        } else {
            StepSettingsDialog(
                step = step,
                onDismiss = { editing = null },
                onDone = { changed ->
                    editing = null
                    update(steps.toMutableList().apply { set(index, changed) })
                }
            )
        }
    }
}

private const val FILES_SHOWN = 4
private const val MAX_NAME_CHARS = 40
internal const val TAG_PASSWORD = "batch_password"
internal const val TAG_CHAIN_NAME = "batch_chain_name"
internal const val TAG_STEP_ROW = "batch_step_row"

private val BatchStep.hasSettings: Boolean
    get() = this is BatchStep.Compress || this is BatchStep.Watermark || this is BatchStep.PageNumbers || this is BatchStep.Rotate

@Composable
private fun readyMadeName(chain: ReadyMadeChain): String = stringResource(
    when (chain) {
        ReadyMadeChain.SHRINK_AND_NUMBER -> R.string.tools_batch_chain_shrink
        ReadyMadeChain.MARK_AS_DRAFT -> R.string.tools_batch_chain_draft
    }
)

/** A step's name, as in the progress line ("File 2 of 5 · Compress") and the skipped-files report. */
internal fun stepTitleRes(step: BatchStep): Int = when (step) {
    is BatchStep.Compress -> R.string.tools_card_compress
    is BatchStep.Watermark -> R.string.tools_tile_watermark
    BatchStep.RemoveWatermark -> R.string.wm_remove_action
    is BatchStep.PageNumbers -> R.string.tools_card_page_numbers
    BatchStep.Greyscale -> R.string.tools_tile_greyscale
    BatchStep.Flatten -> R.string.tools_tile_flatten
    is BatchStep.Rotate -> R.string.tools_batch_step_rotate
    BatchStep.Protect -> R.string.tools_batch_step_protect
}

@Composable
private fun stepTitle(step: BatchStep): String = stringResource(stepTitleRes(step))

private fun CompressionPreset.labelRes(): Int = when (this) {
    CompressionPreset.HIGH -> R.string.tools_compress_preset_high
    CompressionPreset.BALANCED -> R.string.tools_compress_preset_balanced
    CompressionPreset.MAXIMUM -> R.string.tools_compress_preset_maximum
}

private val PageNumberPosition.atTop: Boolean
    get() = this == PageNumberPosition.TOP_LEFT || this == PageNumberPosition.TOP_CENTER || this == PageNumberPosition.TOP_RIGHT

/** 0 left, 1 centre, 2 right. */
private val PageNumberPosition.column: Int
    get() = when (this) {
        PageNumberPosition.TOP_LEFT, PageNumberPosition.BOTTOM_LEFT -> 0
        PageNumberPosition.TOP_CENTER, PageNumberPosition.BOTTOM_CENTER -> 1
        PageNumberPosition.TOP_RIGHT, PageNumberPosition.BOTTOM_RIGHT -> 2
    }

private fun position(top: Boolean, column: Int): PageNumberPosition = when (column) {
    0 -> if (top) PageNumberPosition.TOP_LEFT else PageNumberPosition.BOTTOM_LEFT
    2 -> if (top) PageNumberPosition.TOP_RIGHT else PageNumberPosition.BOTTOM_RIGHT
    else -> if (top) PageNumberPosition.TOP_CENTER else PageNumberPosition.BOTTOM_CENTER
}

private val ALIGN_LABELS = listOf(R.string.pages_numbers_align_left, R.string.pages_numbers_align_centre, R.string.pages_numbers_align_right)

/** The step's settings in one line. */
@Composable
private fun stepSummary(step: BatchStep): String = when (step) {
    is BatchStep.Compress -> stringResource(step.preset.labelRes())
    is BatchStep.Watermark -> stringResource(R.string.tools_batch_sum_watermark, step.text)
    BatchStep.RemoveWatermark -> stringResource(R.string.tools_batch_sum_remove_watermark)
    is BatchStep.PageNumbers -> stringResource(
        R.string.tools_batch_sum_page_numbers,
        PageNumberGeometry.text(step.format, 1, 3, localisedPageOf()),
        stringResource(if (step.position.atTop) R.string.pages_numbers_edge_top else R.string.pages_numbers_edge_bottom),
        stringResource(ALIGN_LABELS[step.position.column])
    )
    BatchStep.Greyscale -> stringResource(R.string.tools_batch_sum_greyscale)
    BatchStep.Flatten -> stringResource(R.string.tools_batch_sum_flatten)
    is BatchStep.Rotate -> stringResource(R.string.tools_batch_sum_rotate, step.degrees)
    BatchStep.Protect -> stringResource(R.string.tools_batch_sum_protect)
}

/** One step of the chain: its number, name and settings in a line, and fixed-size buttons to move, edit or remove it. */
@Composable
private fun StepRow(
    number: Int,
    title: String,
    summary: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    editable: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().testTag(TAG_STEP_ROW)
    ) {
        val buttons = @Composable {
            StepButton(Icons.Default.KeyboardArrowUp, stringResource(R.string.tools_batch_move_up), canMoveUp, onMoveUp)
            StepButton(Icons.Default.KeyboardArrowDown, stringResource(R.string.tools_batch_move_down), canMoveDown, onMoveDown)
            if (editable) StepButton(Icons.Default.Edit, stringResource(R.string.tools_batch_edit_step), true, onEdit)
            StepButton(Icons.Default.Close, stringResource(R.string.tools_batch_remove_step), true, onRemove)
        }
        // Four buttons beside the name leave it a few letters in large text: they then stand under it.
        val under = isLargeText()
        Column {
            Row(Modifier.padding(start = 12.dp, end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$number", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(22.dp))
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                if (!under) buttons()
            }
            if (under) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { buttons() }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.requiredSize(48.dp)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
    }
}

/** The settings of one step, changed on a copy and applied with Done. */
@Composable
private fun StepSettingsDialog(step: BatchStep, onDismiss: () -> Unit, onDone: (BatchStep) -> Unit) {
    var draft by remember(step) { mutableStateOf(step) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stepTitle(step)) },
        confirmButton = {
            TextButton(
                onClick = { onDone(draft) },
                enabled = (draft as? BatchStep.Watermark)?.text?.isNotBlank() ?: true
            ) { Text(stringResource(R.string.common_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val current = draft) {
                    is BatchStep.Compress -> ChoiceGroup {
                        CompressionPreset.entries.forEach { preset ->
                            ChoiceCard(selected = current.preset == preset, title = stringResource(preset.labelRes()), onClick = { draft = current.copy(preset = preset) })
                        }
                    }
                    is BatchStep.Watermark -> OutlinedTextField(
                        value = current.text,
                        onValueChange = { draft = current.copy(text = it.take(BatchStep.MAX_WATERMARK_CHARS)) },
                        label = { Text(stringResource(R.string.tools_batch_watermark_text)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    is BatchStep.PageNumbers -> {
                        Text(stringResource(R.string.tools_page_numbers_format_label), style = MaterialTheme.typography.titleSmall)
                        ChoiceGroup {
                            PageNumberFormat.entries.forEach { format ->
                                ChoiceCard(selected = current.format == format, title = PageNumberGeometry.text(format, 1, 3, localisedPageOf()), onClick = { draft = current.copy(format = format) })
                            }
                        }
                        Text(stringResource(R.string.tools_page_numbers_position_label), style = MaterialTheme.typography.titleSmall)
                        SegmentedChoice(
                            options = listOf(true to stringResource(R.string.pages_numbers_edge_top), false to stringResource(R.string.pages_numbers_edge_bottom)),
                            selected = current.position.atTop,
                            onSelect = { top -> draft = current.copy(position = position(top, current.position.column)) }
                        )
                        SegmentedChoice(
                            options = ALIGN_LABELS.mapIndexed { column, label -> column to stringResource(label) },
                            selected = current.position.column,
                            onSelect = { column -> draft = current.copy(position = position(current.position.atTop, column)) }
                        )
                    }
                    is BatchStep.Rotate -> {
                        Text(stringResource(R.string.tools_batch_rotate_by), style = MaterialTheme.typography.titleSmall)
                        SegmentedChoice(
                            options = BatchStep.ROTATIONS.map { it to "$it°" },
                            selected = current.degrees,
                            onSelect = { draft = current.copy(degrees = it) }
                        )
                    }
                    else -> Unit
                }
            }
        }
    )
}

/** The "Page N of M" words in the app's language, for the previews of the batch page's page-number step (#31). */
@androidx.compose.runtime.Composable
private fun localisedPageOf(): (Int, Int) -> String {
    val resources = androidx.compose.ui.platform.LocalResources.current
    return androidx.compose.runtime.remember(resources) { { page: Int, total: Int -> resources.getString(R.string.pn_page_of, page, total) } }
}
