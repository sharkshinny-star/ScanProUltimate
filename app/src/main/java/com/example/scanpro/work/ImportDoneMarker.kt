package com.example.scanpro.work

import java.io.File

/**
 * A small file in a scan's session folder saying "this scan was saved as document X". Written right after the save and
 * before the folder is cleaned up: if the process dies in between, WorkManager re-runs the job and sees the marker, so
 * it finishes the cleanup instead of importing the same photos a second time.
 */
internal object ImportDoneMarker {
    const val FILE_NAME = ".import_done"

    /** Best effort; a folder that is already gone is not an error. */
    fun write(sessionDir: File, documentId: String) {
        if (!sessionDir.isDirectory) return
        runCatching { File(sessionDir, FILE_NAME).writeText(documentId) }
    }

    /** The saved document's id, or null when there is no marker or it is empty or unreadable (then the import proceeds). */
    fun read(sessionDir: File): String? {
        val file = File(sessionDir, FILE_NAME)
        if (!file.isFile) return null
        val id = runCatching { file.readText() }.getOrNull()?.trim().orEmpty()
        return id.takeIf { it.isNotEmpty() && it.none { c -> c.isISOControl() || c == '�' } }
    }
}
