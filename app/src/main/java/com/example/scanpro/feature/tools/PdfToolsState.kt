package com.example.scanpro.feature.tools

import android.net.Uri
import com.example.scanpro.imaging.FormField
import com.example.scanpro.imaging.FormFieldRules
import com.example.scanpro.core.designsystem.scenes.PROCESSING_LOOP_MS
import com.example.scanpro.imaging.MergeOptions
import com.example.scanpro.imaging.PdfSignatureCheck
import com.example.scanpro.imaging.metadata.FileMetadata

/** A form being filled in: its fields as read from the file, and what the user has typed or picked so far. */
data class FormSession(val uri: Uri, val fields: List<FormField>, val values: Map<String, String>) {
    val changes: Map<String, String> get() = FormFieldRules.changes(fields, values)
}

/** What the Tools screen shows while and after a tool runs. */
data class ToolProgress(
    val title: String,
    val subtitle: String? = null,
    val current: Int = 0,
    val total: Int = 0,
    /** 0 while the tool works. Once it has finished: how long, in milliseconds, the card stays to play its finish. */
    val finishMillis: Int = 0
)

/**
 * How long the progress card stays once a tool has finished. Many tools take a fraction of a second, and the card
 * used to flash by; the owner asked that the animation be seen. So the card is on screen for at least
 * [MIN_VISIBLE_MS] in all, and even a long task keeps it for [FINISH_MS] at the end, while the ring closes and the tick
 * is drawn. Nothing is held when the phone's animations are turned off.
 */
internal object ToolFinish {
    const val MIN_VISIBLE_MS = PROCESSING_LOOP_MS
    const val FINISH_MS = 700L

    fun holdMillis(visibleForMillis: Long, animationsOn: Boolean): Long =
        if (!animationsOn) 0L else maxOf(MIN_VISIBLE_MS - visibleForMillis.coerceAtLeast(0L), FINISH_MS)
}

/**
 * A PDF in a merge that needs its password: file [index] of [uris], shown as [fileName]. [wrongPassword] is true when
 * the last password typed for it did not work. [attempt] numbers the questions, so each one opens a fresh dialog.
 */
data class MergePasswordRequest(
    val uris: List<Uri>,
    val index: Int,
    val fileName: String,
    val wrongPassword: Boolean,
    val attempt: Int,
    /** The page order chosen for the merge, so the run after the password keeps it. */
    val options: MergeOptions = MergeOptions(),
)

/** A single-file tool ready to open [uri]: the screen shows that tool's options. */
data class ToolTarget(val tool: String, val uri: Uri)

/** Remove blank pages: the 0-based [blankPages] of [uri]'s [pageCount] pages, waiting for the user's yes. */
data class BlankPagesFound(val uri: Uri, val pageCount: Int, val blankPages: List<Int>)

/** A file open in File info and metadata, with what was read from it. */
/**
 * The file open in File info. For a PDF, [signatures] holds its digital signature checks (F537; empty when unsigned,
 * null when not a PDF or not checked) and [signaturesLocked] says the PDF is protected, so they were not checked.
 */
data class FileInfoSession(
    val uri: Uri,
    val meta: FileMetadata,
    val signatures: List<PdfSignatureCheck.Result>? = null,
    val signaturesLocked: Boolean = false,
    /** R258: the password just tried did not open the PDF. */
    val signaturesWrongPassword: Boolean = false,
    /** The check itself failed (unreadable copy, damaged file): said in the section, never shown as "no signatures". */
    val signaturesUnchecked: Boolean = false,
)

/** Where unlocked working copies of protected PDFs live while a tool uses them; swept at start-up. */
const val WORKING_COPY_DIR = "tool_input"
