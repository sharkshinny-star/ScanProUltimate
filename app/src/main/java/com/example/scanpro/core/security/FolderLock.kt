package com.example.scanpro.core.security

import com.example.scanpro.core.launchPreferenceWrite
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.scanpro.core.di.ApplicationScope
import com.example.scanpro.data.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.example.scanpro.R
import com.example.scanpro.core.diagnostics.SafeLog
import com.example.scanpro.core.text.UserFacingException
import java.io.IOException

/**
 * Locked folders: their documents stay out of All, Recent and search, and opening the folder or one of its
 * documents asks for the phone's own unlock (fingerprint, face or screen lock). A folder opened that way stays open
 * until the app has been in the background for a while ([relockAll], same timeout as the app lock).
 *
 * This is a privacy screen inside the app, not encryption: the files on the phone are as readable as any other
 * document's, and backups include them. The settings say so.
 */
@Singleton
class FolderLock @Inject constructor(
    private val settings: SettingsStore,
    @ApplicationScope private val scope: CoroutineScope
) {
    /** Locked folder names, lower-cased (folder names are compared ignoring case everywhere in the app). */
    val locked: StateFlow<Set<String>> =
        settings.lockedFolders.map { set -> set.map(::key).toSet() }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    // Until the saved list has loaded, every folder counts as locked, so nothing locked can flash past at start-up.
    private val loaded: StateFlow<Boolean> = settings.lockedFolders.map { true }.stateIn(scope, SharingStarted.Eagerly, false)

    private val unlocked = MutableStateFlow<Set<String>>(emptySet())

    /** Locked folders not opened this session: their documents are hidden. Test with [hides]. */
    val hidden: StateFlow<Set<String>> =
        combine(locked, unlocked, loaded) { l, u, ready -> if (ready) l - u else setOf(ALL) }
            .stateIn(scope, SharingStarted.Eagerly, setOf(ALL))

    fun isLocked(folder: String): Boolean = folder.isNotBlank() && key(folder) in locked.value
    fun isHidden(folder: String): Boolean = hides(hidden.value, folder)

    /** Locks or unlocks [folder] for good. */
    fun setLocked(folder: String, lock: Boolean) {
        if (folder.isBlank()) return
        // A folder locked while it is open stays open until the app is next left; the user is looking at it.
        if (lock) unlocked.value = unlocked.value + key(folder)
        scope.launchPreferenceWrite { settings.setFolderLocked(key(folder), lock) }
    }

    /** Opens [folder] for this session, after the phone's unlock succeeded. */
    fun unlockForSession(folder: String) { unlocked.value = unlocked.value + key(folder) }

    /** Closes every folder opened this session. */
    fun relockAll() { unlocked.value = emptySet() }

    /** Saves a lock change; tests replace it to simulate a full phone. */
    internal var writeLock: suspend (folderKey: String, locked: Boolean) -> Unit = settings::setFolderLocked

    /**
     * Renames a folder and keeps its lock: [moveDocuments] runs only once the new name's lock is saved, and the old
     * name's lock is removed only after the documents have moved, so no failure or stop leaves them under an unlocked
     * name (F293). A lock that cannot be saved, or a lock list that cannot be read, refuses the rename before anything
     * moves. A failure after the new lock is saved leaves both names locked, never neither.
     */
    suspend fun rename(oldName: String, newName: String, moveDocuments: suspend () -> Unit) {
        if (!loaded.value && withTimeoutOrNull(LOAD_WAIT_MS) { loaded.first { it } } == null) {
            throw UserFacingException(R.string.msg_folder_lock_not_saved)
        }
        val wasLocked = isLocked(oldName)
        val oldKey = key(oldName)
        val newKey = key(newName)
        if (wasLocked) {
            // An open folder stays open under its new name; the user is looking at it.
            if (oldKey in unlocked.value) unlocked.value = unlocked.value + newKey
            try {
                writeLock(newKey, true)
            } catch (failed: IOException) {
                throw UserFacingException(R.string.msg_folder_lock_not_saved, cause = failed)
            }
        }
        moveDocuments()
        if (wasLocked && newKey != oldKey) {
            unlocked.value = unlocked.value - oldKey
            // A leftover lock on the old, now empty name is harmless; the rename itself has succeeded.
            try { writeLock(oldKey, false) } catch (failed: IOException) { SafeLog.w("ScanPro", "Old folder lock not removed", failed) }
        }
    }

    companion object {
        fun key(folder: String) = folder.trim().lowercase()

        /** Marks "not loaded yet": every folder is hidden. */
        private const val ALL = "\u0000all"

        /** False while [hidden] (a value of [FolderLock.hidden]) only stands for "the locks have not been read yet". */
        fun isKnown(hidden: Set<String>): Boolean = ALL !in hidden

        /** Longest a rename waits for the lock list's first read before refusing. */
        private const val LOAD_WAIT_MS = 2_000L

        /** True when documents in [folder] are hidden by [hidden] (a value of [FolderLock.hidden]). */
        fun hides(hidden: Set<String>, folder: String): Boolean =
            folder.isNotBlank() && (ALL in hidden || key(folder) in hidden)
    }
}

/**
 * Asks for the phone's own unlock and runs the callback on success. Provided by MainActivity, which owns the
 * system prompt; the default does nothing, for previews.
 */
val LocalDeviceUnlock = staticCompositionLocalOf<(onSuccess: () -> Unit) -> Unit> { { } }

/**
 * Runs [move] into [folder]: at once, or, when it is a locked folder that is closed ([hidden], see FolderLock.hides),
 * only after the phone's own [unlock], which also opens the folder for this session so that Undo can take the document
 * out again. A refused unlock moves nothing.
 */
internal fun moveAfterUnlock(folder: String, hidden: Set<String>, unlock: (onSuccess: () -> Unit) -> Unit, onUnlockFolder: (String) -> Unit, move: () -> Unit) {
    if (FolderLock.hides(hidden, folder)) unlock { onUnlockFolder(folder); move() } else move()
}
