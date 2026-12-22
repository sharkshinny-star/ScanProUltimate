package com.example.scanpro.feature.tools

import com.example.scanpro.core.ui.AppBottomSheet
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FileNameField
import com.example.scanpro.data.DEFAULT_TRASH_RETENTION_DAYS

/** Where a save goes (plan A3). */
internal enum class SaveTarget { NEW_FILE, REPLACE_ORIGINAL }

/** For a form only: whether the answers stay editable fields or are drawn into the page. */
internal enum class FormSaveMode { KEEP_FILLABLE, LOCK_ANSWERS }

/**
 * What the person chose in a [SaveSheet]. [fileName] is the name without its extension (used for [SaveTarget.NEW_FILE]);
 * [folder] is null when no folder was offered or none was chosen; [formMode] is null unless the sheet showed form options.
 */
internal data class SaveRequest(val target: SaveTarget, val fileName: String, val folder: String?, val formMode: FormSaveMode?)

internal const val SAVE_SHEET_NEW_TAG = "save-sheet-new"
internal const val SAVE_SHEET_REPLACE_TAG = "save-sheet-replace"
internal const val SAVE_SHEET_SAVE_TAG = "save-sheet-save"
internal const val SAVE_SHEET_FOLDER_TAG = "save-sheet-folder"

/** The last choices of a [SaveSheet], one set per tool family ("viewer_markup", "edit_pdf", "form"). */
internal object SaveSheetMemory {
    private const val FILE = "save_sheet"
    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun target(context: Context, family: String): SaveTarget =
        if (prefs(context).getString("target_$family", null) == SaveTarget.REPLACE_ORIGINAL.name) SaveTarget.REPLACE_ORIGINAL else SaveTarget.NEW_FILE

    fun formMode(context: Context, family: String): FormSaveMode =
        if (prefs(context).getString("form_$family", null) == FormSaveMode.LOCK_ANSWERS.name) FormSaveMode.LOCK_ANSWERS else FormSaveMode.KEEP_FILLABLE

    fun remember(context: Context, family: String, request: SaveRequest) {
        prefs(context).edit().putString("target_$family", request.target.name).apply {
            request.formMode?.let { putString("form_$family", it.name) }
        }.apply()
    }
}

/**
 * The one "How do you want to save?" sheet (plan A3): two big cards, "Save as a new file" (the default, with the name
 * and, when [folders] is not empty, a folder chip) and "Replace the original" (only when [canReplace]: the app's own
 * documents and files that may be written to; it says the old version stays in the Recycle bin). The last choice is
 * remembered per [family]. With [formOptions] a third row asks "Keep fillable" / "Lock the answers into the page"
 * (remembered too). [notes] explain why Replace is missing (a signed or protected PDF); [extraContent] sits above Save.
 * Swiping down, tapping outside or Back calls [onDismiss] and saves nothing.
 */
@Composable
internal fun SaveSheet(
    family: String,
    suggestedName: String,
    canReplace: Boolean,
    onSave: (SaveRequest) -> Unit,
    onDismiss: () -> Unit,
    extension: String = ".pdf",
    retentionDays: Int = DEFAULT_TRASH_RETENTION_DAYS,
    folders: List<String> = emptyList(),
    initialFolder: String? = null,
    formOptions: Boolean = false,
    notes: List<String> = emptyList(),
    extraContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    // Always whole: Save stays at the sheet's foot, on screen.
    AppBottomSheet(onDismissRequest = onDismiss, fullHeightOnly = true) {
        SaveSheetContent(family, suggestedName, canReplace, onSave, extension, retentionDays, folders, initialFolder, formOptions, notes, extraContent)
    }
}

/** The sheet's contents without the window, for layout tests. On a short screen the choices scroll above Save. */
@Composable
internal fun SaveSheetContent(
    family: String,
    suggestedName: String,
    canReplace: Boolean,
    onSave: (SaveRequest) -> Unit,
    extension: String = ".pdf",
    retentionDays: Int = DEFAULT_TRASH_RETENTION_DAYS,
    folders: List<String> = emptyList(),
    initialFolder: String? = null,
    formOptions: Boolean = false,
    notes: List<String> = emptyList(),
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val remembered = remember(family) { SaveSheetMemory.target(context, family) }
    var target by rememberSaveable(family, canReplace) {
        mutableStateOf(if (canReplace && remembered == SaveTarget.REPLACE_ORIGINAL) SaveTarget.REPLACE_ORIGINAL else SaveTarget.NEW_FILE)
    }
    var formMode by rememberSaveable(family) { mutableStateOf(SaveSheetMemory.formMode(context, family)) }
    var name by rememberSaveable(suggestedName, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(suggestedName, TextRange(suggestedName.length)))
    }
    var folder by rememberSaveable { mutableStateOf(initialFolder?.takeIf { it in folders }) }
    val canSave = target == SaveTarget.REPLACE_ORIGINAL || name.text.isNotBlank()
    val save = {
        if (canSave) {
            val request = SaveRequest(target, name.text.trim(), folder.takeIf { folders.isNotEmpty() }, if (formOptions) formMode else null)
            SaveSheetMemory.remember(context, family, request)
            onSave(request)
        }
    }

    Column(
        modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // The choices scroll; Save is under them, always on screen.
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).moreBelowFade(scroll, MaterialTheme.colorScheme.surfaceContainerLow).verticalScroll(scroll).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.save_sheet_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Column(Modifier.fillMaxWidth().widthIn(max = 560.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SaveCard(
                    title = stringResource(R.string.save_sheet_new),
                    body = stringResource(R.string.save_sheet_new_body),
                    selected = target == SaveTarget.NEW_FILE,
                    tag = SAVE_SHEET_NEW_TAG
                ) { target = SaveTarget.NEW_FILE }
                if (target == SaveTarget.NEW_FILE) {
                    FileNameField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(R.string.save_sheet_name_label),
                        extension = extension,
                        onDone = save
                    )
                    if (folders.isNotEmpty()) FolderChip(folders, folder) { folder = it }
                }
                if (canReplace) {
                    SaveCard(
                        title = stringResource(R.string.save_sheet_replace),
                        body = pluralStringResource(R.plurals.save_sheet_replace_body, retentionDays, retentionDays),
                        selected = target == SaveTarget.REPLACE_ORIGINAL,
                        tag = SAVE_SHEET_REPLACE_TAG
                    ) { target = SaveTarget.REPLACE_ORIGINAL }
                }
            }
            notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (formOptions) {
                Text(stringResource(R.string.save_sheet_form_title), style = MaterialTheme.typography.titleSmall)
                ChoiceCards(
                    options = listOf(
                        ChoiceOption(FormSaveMode.KEEP_FILLABLE, stringResource(R.string.save_sheet_keep_fillable), stringResource(R.string.save_sheet_keep_fillable_body)),
                        ChoiceOption(FormSaveMode.LOCK_ANSWERS, stringResource(R.string.save_sheet_lock_answers), stringResource(R.string.save_sheet_lock_answers_body))
                    ),
                    selected = formMode,
                    onSelect = { formMode = it }
                )
            }
            extraContent?.invoke(this)
        }
        Button(
            onClick = save,
            enabled = canSave,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(SAVE_SHEET_SAVE_TAG)
        ) { Text(stringResource(R.string.common_save), fontWeight = FontWeight.SemiBold, maxLines = 1) }
    }
}

@Composable
private fun SaveCard(title: String, body: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    ChoiceSurface(selected, enabled = true, onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag(tag)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A bounded chip naming the folder the new file goes to; tapping it lists the folders ("No folder" first). */
@Composable
private fun FolderChip(folders: List<String>, folder: String?, onFolder: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.wrapContentSize()) {
        AssistChip(
            onClick = { open = true },
            label = {
                Text(
                    folder?.let { stringResource(R.string.save_sheet_folder, it) } ?: stringResource(R.string.save_sheet_no_folder),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier.widthIn(max = 320.dp).heightIn(min = 48.dp).testTag(SAVE_SHEET_FOLDER_TAG)
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.save_sheet_no_folder)) }, onClick = { open = false; onFolder(null) })
            folders.forEach { name ->
                DropdownMenuItem(text = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) }, onClick = { open = false; onFolder(name) })
            }
        }
    }
}
