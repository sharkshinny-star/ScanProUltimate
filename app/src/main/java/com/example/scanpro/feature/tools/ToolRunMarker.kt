package com.example.scanpro.feature.tools

import android.content.Context
import java.io.File
import java.util.UUID

/**
 * Remembers on disk that a PDF tool is running, so that a run ended together with the whole process (Android's "Active
 * apps > Stop", a phone maker's battery manager, a crash) can be mentioned at the next start: no callback or `finally`
 * runs in that case. One small file per run holds only the tool's progress title, never a file name. The files live in
 * the no-backup folder, so they are not carried over to another phone.
 */
internal class ToolRunMarker(private val folder: File, private val processId: String = PROCESS_ID) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, FOLDER))

    /** Notes that the tool titled [label] has started. A phone with no space left still gets to run its tool. */
    fun begin(label: String): File {
        val run = File(folder, "$processId$SEPARATOR${UUID.randomUUID()}")
        runCatching {
            folder.mkdirs()
            run.writeText(label)
        }
        return run
    }

    /** The run [begin] returned has ended, however it ended. */
    fun end(run: File) {
        run.delete()
    }

    /** The title of a tool whose process ended before it did, or null. Each such run is reported once. */
    fun recover(): String? = folder.listFiles().orEmpty()
        .filterNot { it.name.startsWith("$processId$SEPARATOR") }
        .sortedByDescending { it.lastModified() }
        .mapNotNull { run ->
            val label = runCatching { run.readText() }.getOrNull()
            // Only what could be removed is reported, so a message can never come back at every start.
            label?.takeIf { run.delete() && it.isNotBlank() }
        }
        .firstOrNull()

    companion object {
        const val FOLDER = "tool_runs"
        private const val SEPARATOR = "_"

        /** Different at every start of the app; a system process id can be given out again. */
        private val PROCESS_ID = UUID.randomUUID().toString()
    }
}
