package com.example.scanpro.core.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R

/**
 * The file the open editor works on, for the "Save your changes?" question: its [name] with the extension, and whether
 * unfinished work on it [canBeKept] after the app was closed (never for the unlocked copy of a protected PDF).
 */
internal data class EditedFile(val name: String?, val canBeKept: Boolean = true)

internal val LocalEditedFile = compositionLocalOf<EditedFile?> { null }

/**
 * The editors on screen that can hold unsaved work, so a way out that does not go through their own Back (a tool handed
 * over from the viewer, a file from another screen) can ask the same question first.
 */
internal class UnsavedWorkRegistry {
    private val guards = mutableStateListOf<LeaveGuard>()

    /** Every editor on screen, the one on top last. */
    val open: List<LeaveGuard> get() = guards.toList()
    fun isOpen(guard: LeaveGuard): Boolean = guard in guards

    /** The editors holding work that would be lost, the one on top last. */
    val changed: List<LeaveGuard> get() = guards.filter { it.hasChanges() }

    /** Told when a save step (the Save sheet, the review page) was left without saving: a way out waiting for it is off. */
    var onSaveCancelled: () -> Unit = {}
    fun saveCancelled() = onSaveCancelled()

    fun add(guard: LeaveGuard) { guards += guard }
    fun remove(guard: LeaveGuard) { guards -= guard }
}

internal val LocalUnsavedWork = staticCompositionLocalOf<UnsavedWorkRegistry?> { null }

/** Back or Close of an editor: leaves at once when nothing changed, else asks (see [LeaveQuestion]). */
internal class LeaveGuard(private val askingState: MutableState<Boolean>) {
    var hasChanges: () -> Boolean = { false }
    var onLeave: () -> Unit = {}
    /** The editor's own save, or null while it cannot save (nothing left to keep, a value that is not valid yet). */
    var onSave: (() -> Unit)? = null
    var changedPages: () -> Int = { 0 }
    /** Follows [onSave], so that a question already on the screen offers Save as soon as the editor can save. */
    var canSave by mutableStateOf(false)

    var asking: Boolean
        get() = askingState.value
        set(value) { askingState.value = value }

    fun close() { if (hasChanges()) asking = true else onLeave() }
}

/**
 * The guard of one editor: [hasChanges] compares with how the editor opened, so undoing back to the start asks nothing.
 * Pass [LeaveGuard.close] to Back and to the close button, and draw [LeaveQuestion] inside the editor's own window.
 */
@Composable
internal fun rememberLeaveGuard(
    hasChanges: () -> Boolean,
    onLeave: () -> Unit,
    onSave: (() -> Unit)?,
    /** How many pages were changed, when that is known. */
    changedPages: () -> Int = { 0 }
): LeaveGuard {
    val asking = rememberSaveable { mutableStateOf(false) }
    val guard = remember { LeaveGuard(asking).also { it.canSave = onSave != null } }
    SideEffect { guard.canSave = onSave != null }
    guard.hasChanges = hasChanges
    guard.onLeave = onLeave
    guard.onSave = onSave
    guard.changedPages = changedPages
    val registry = LocalUnsavedWork.current
    DisposableEffect(registry, guard) {
        registry?.add(guard)
        onDispose { registry?.remove(guard) }
    }
    return guard
}

/** The question of [guard], while it is asked. */
@Composable
internal fun LeaveQuestion(guard: LeaveGuard) {
    if (!guard.asking) return
    UnsavedChangesSheet(
        body = unsavedBody(guard.changedPages()),
        onSave = if (guard.canSave) ({ guard.asking = false; guard.onSave?.invoke() }) else null,
        onDiscard = { guard.asking = false; guard.onLeave() },
        onKeepEditing = { guard.asking = false }
    )
}

/** One line on what is at stake: the pages changed when known, else the file, and that a protected PDF cannot be kept. */
@Composable
internal fun unsavedBody(changedPages: Int = 0): String {
    val file = LocalEditedFile.current
    val name = file?.name?.takeIf { it.isNotBlank() }
    val line = when {
        name == null -> stringResource(R.string.unsaved_body)
        changedPages > 0 -> pluralStringResource(R.plurals.unsaved_body_pages, changedPages, changedPages, name)
        else -> stringResource(R.string.unsaved_body_file, name)
    }
    return if (file?.canBeKept == false) line + " " + stringResource(R.string.unsaved_not_kept) else line
}

/**
 * Whether an options page was changed since it opened: [now] is everything the person can set, compared as text with what
 * it was at first. The first value is saved, so turning the phone does not make the changes the new start. A new [key]
 * starts again (the page filled its own options in once the file was read).
 */
@Composable
internal fun rememberChangedFromStart(vararg now: Any?, key: Any? = null): Boolean {
    val text = now.joinToString("\u0001")
    val start = rememberSaveable(key) { text }
    return text != start
}
