package com.example.scanpro.work

import android.content.Context
import com.example.scanpro.data.TrashClock
import com.example.scanpro.feature.feedback.FeedbackAttachment
import com.example.scanpro.imaging.ThumbnailStore
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.sessionPhotos
import java.io.File

/**
 * Removes leftovers in the cache folder. Several features write decrypted or imported copies of the
 * user's PDFs there while they work; they delete them when done, but a crash or a killed process can
 * leave them behind, and they should not sit on the device.
 */
object CacheCleaner {
    private val TEMP_PREFIXES = listOf(
        "view_", "search_temp_", "pdf_import_", "pdf_unlocked_", "import_", "restore_", "merge_in_",
        "split_in", "extract_in", "rotate_in", "organize_in", "protect_in", "unlock_in", "count_",
        "thumb_", "markup_", "inspect_", "pdf2img_in", "img2pdf_", "raster_", "temp_in_",
        "ocr_in_", "ocr_page_", "form_read_", "form_fill_", "backup_", "sign_",
        "tool_input", "pdftext_", "insert_base_", "insert_extra_",
        "wm_in_", "num_in_", "txt_in_", "resize_in_", "crop_in_", "crop_staged_", "precrop_", "conv_in_",
        "compress_img_", "repair_", "pdf2ppt_", "PDFBox",
        "blank_in_", "blank_rm_", "pdfedit_", "grey_in_", "flatten_in_", "ximg_in_", "invert_in_",
        "staged_", "info_in_", "info_out_", "open_in_", "pdf_jpeg_", "sign_src_", "sign_work_", "sign_stamps",
        // F210 (security audit S8): a redaction killed mid-way left its unredacted input here.
        "redact_in_", "redactb_in_", "hf_in_", "nup_in_", "img_preview_", "compress_in_", "estimate_",
        // F296-F306 tools and later (review of F298): copies of the user's PDFs, some of them unlocked.
        "add_image_in_", "annot_in_", "annot_read_", "annot_work_", "bm_head_", "bm_in_", "bm_read_",
        "compare_a_", "compare_b_", "compress_est_", "fillscan_in_", "fillscan_work_", "flatten_look_", "meta_",
        "num_rm_", "pdfa_in_", "redact_find_", "sanitise_in_", "sanitise_scan_", "split_bm_", "stamp_scan_",
        "straighten_in_", "straighten_scan_", "survey_", "wm_rm_", "batch_work",
        // F555: copies a run killed mid-way left behind that no sweep matched (Enhance, Image to text, Add scan).
        "enhance_in_", "passport_in_", "img2text_in_", "img2text_page_", "add_scan_",
        // Review m1 (2026-12-19): rendered scan pages, header and footer plan copies, and other copies and previews of the
        // user's pages that a killed run left behind. Not "restored_" (a Trash restore's staged copy, user data) nor
        // "bookmarks-edit" (a live editor's spill file).
        "scan_jpg_", "hf_plan_", "signature_check", "edit_sign_in_", "translate_", "review_", "pn_preview_",
        "nup_preview_", "ocr-preview", "name-preview",
        // Review m6 (2026-12-22): the copy whose restrictions are read before sharing.
        "share_limits_",
        // What a file being replaced by Save to device held, when the app was killed during the save.
        com.example.scanpro.core.ui.REPLACED_FILE_PREFIX,
        // F787: the copy Crop reads its printing marks from.
        "crop_marks_",
        // F928: the copies Page numbers and the covered-pages check read.
        "num_plan_", "page_cover_"
    )
    private const val SESSION_MAX_AGE_MS = 24L * 60 * 60 * 1000
    // A scan whose import never finished is kept this long, so it can still be saved from "Unsaved scans".
    private const val PENDING_SESSION_MAX_AGE_MS = KEPT_SCAN_MAX_AGE_MS
    private const val TEMP_MAX_AGE_MS = 60L * 60 * 1000
    /**
     * R288: the Images to PDF order screen writes this file in its staging folder, so a folder its killed process left
     * stays a day (restorable) instead of an hour. Only that prefix honours it: an Edit PDF session folder can hold an
     * unlocked copy of a protected PDF and stays at an hour whatever it contains.
     */
    const val RESTORABLE_MARKER = ".restorable"
    private const val RESTORABLE_PREFIX = "img2pdf_order_"
    private const val RESTORABLE_MAX_AGE_MS = 24L * 60 * 60 * 1000
    private const val EXPORT_MAX_AGE_MS = 24L * 60 * 60 * 1000
    private const val DOCUMENT_TEMP_MAX_AGE_MS = 24L * 60 * 60 * 1000

    /**
     * Leftovers of writes that were killed part-way, which sit inside document folders (`documents/<id>/` and its
     * `rendered/` and `source/` folders) where their own clean-up never ran: the PDF export's `.<name>.<uuid>.part` and
     * `.pdf_jpeg_<uuid>`, a PDF rebuild's `document.pdf.partial` and `.staged`, and a page picture's `<name>.jpg.tmp_<uuid>`.
     * Only these shapes, never a page picture or the PDF itself.
     */
    private val DOCUMENT_TEMP_NAMES = listOf(
        Regex("""\..+\.[0-9a-fA-F-]{36}\.part"""),
        Regex("""\.pdf_jpeg_.+"""),
        Regex(""".+\.pdf\.(partial|staged)"""),
        Regex(""".+\.(jpg|jpeg|png|webp)\.tmp_[0-9a-fA-F-]{36}"""),
    )

    /**
     * Sweeps one folder of scanner sessions. A session held by a screen or a hand-over right now is never touched. One
     * waiting for its import, or holding photos that were never saved (a killed app or a crash: listed under "Unsaved
     * scans" as not finished), is kept [PENDING_SESSION_MAX_AGE_MS] (30 days) however many there are: the screen promises
     * 30 days, so no count cap deletes one silently (R-debate item 7); a folder with no photo goes after a day.
     *
     * With [clockJumped] (the phone clock was changed, see [TrashClock]) an over-age session with photos is not that old:
     * its 30 days start again at [now]. Skipping it would not be enough, as the jump can't be seen after a restart.
     */
    internal fun sweepSessions(
        root: File,
        now: Long,
        clockJumped: Boolean = false,
        held: (String) -> Boolean = ScanSessionClaims::isHeld
    ) {
        val sessions = root.listFiles().orEmpty().filter { it.isDirectory && !held(it.name) }
        sessions.forEach { session ->
            val pending = File(session, SESSION_PENDING_IMPORT).exists()
            val hasPhotos = pending || sessionPhotos(session).isNotEmpty()
            val maxAge = if (hasPhotos) PENDING_SESSION_MAX_AGE_MS else SESSION_MAX_AGE_MS
            if (now - session.lastModified() > maxAge) {
                if (hasPhotos && clockJumped) session.setLastModified(now) else session.deleteRecursively()
            }
        }
    }

    fun purge(context: Context, now: Long = System.currentTimeMillis()) {
        purgeFolders(context.cacheDir, context.filesDir, now, clockJumped = TrashClock.jumpedAhead(context, wall = now))
        ThumbnailStore.trim(context)
    }

    /** Removes write leftovers older than a day from every document folder under [documents] (see [DOCUMENT_TEMP_NAMES]). */
    internal fun sweepDocumentTemps(documents: File, now: Long) {
        fun isLeftover(file: File) =
            DOCUMENT_TEMP_NAMES.any { it.matches(file.name) } && now - file.lastModified() > DOCUMENT_TEMP_MAX_AGE_MS
        documents.listFiles { it.isDirectory }.orEmpty().forEach { folder ->
            folder.listFiles().orEmpty().forEach { entry ->
                if (isLeftover(entry)) {
                    entry.deleteRecursively()
                } else if (entry.isDirectory && !entry.name.startsWith(".")) {
                    entry.listFiles().orEmpty().filter(::isLeftover).forEach { it.deleteRecursively() }
                }
            }
        }
    }

    /**
     * B2: a restore killed mid-copy leaves `.restoring_<uuid>` in the tool results folder; the list and the backup leave
     * hidden names out, so it took space for good. Only this exact name shape, and only once a day old (a restore
     * that is running right now has just written it).
     */
    private val RESTORING_PARTIAL = Regex("""\.restoring_[0-9a-fA-F-]{36}""")

    internal fun sweepToolResultPartials(toolResults: File, now: Long) {
        toolResults.listFiles { f -> f.isFile && RESTORING_PARTIAL.matches(f.name) }.orEmpty().forEach {
            if (now - it.lastModified() > DOCUMENT_TEMP_MAX_AGE_MS) it.delete()
        }
    }

    /**
     * Files an open tool still reads, whatever their age: the unlocked copy of a protected PDF behind a page left open for over
     * an hour (F884). Forgotten with the process, so a copy left by a killed app is swept as before.
     */
    private val inUse = java.util.concurrent.ConcurrentHashMap.newKeySet<File>()
    fun hold(file: File) { inUse += file.absoluteFile }
    fun release(file: File) { inUse -= file.absoluteFile }

    /** The sweep itself, on plain folders so it can be tested without a device. */
    internal fun purgeFolders(cache: File, files: File, now: Long, clockJumped: Boolean = false) {
        cache.listFiles()?.forEach { file ->
            val isTemp = TEMP_PREFIXES.any { file.name.startsWith(it) }
            val keepForRestore = file.name.startsWith(RESTORABLE_PREFIX) && File(file, RESTORABLE_MARKER).exists()
            val maxAge = if (keepForRestore) RESTORABLE_MAX_AGE_MS else TEMP_MAX_AGE_MS
            val held = inUse.any { it.startsWith(file.absoluteFile) }
            if (isTemp && !held && now - file.lastModified() > maxAge) file.deleteRecursively()
        }
        // Extract images preview folders live under ximg_preview/<uuid>; expire each session independently.
        File(cache, "ximg_preview").takeIf { it.isDirectory }?.let { ximgDir ->
            ximgDir.listFiles()?.forEach { child ->
                if (now - child.lastModified() > TEMP_MAX_AGE_MS) child.deleteRecursively()
            }
            if (ximgDir.listFiles().isNullOrEmpty()) ximgDir.delete()
        }
        sweepDocumentTemps(File(files, "documents"), now)
        sweepToolResultPartials(File(files, com.example.scanpro.data.ToolResultsStore.DIR), now)
        // Scanner sessions nobody came back to (the scanner itself cleans them only when it is opened again).
        // Sessions moved from the cache to the app's files; the cache folder only holds ones from older versions.
        listOf(File(cache, SESSION_ROOT), File(files, SESSION_ROOT)).forEach { root -> sweepSessions(root, now, clockJumped) }
        // Results of the PDF tools (including unlocked copies) are shareable for a day, then go.
        File(cache, "exports").listFiles()?.forEach { file ->
            // Folders many results share go item by item; a screenshot an unsent feedback draft still shows stays.
            val feedback = file.name == FeedbackAttachment.DIR
            if ((feedback || file.name == "shared_parts") && file.isDirectory) {
                file.listFiles()?.forEach { part ->
                    if (feedback && FeedbackAttachment.isHeld(part.name)) return@forEach
                    if (now - part.lastModified() > EXPORT_MAX_AGE_MS) part.deleteRecursively()
                }
                if (file.listFiles().isNullOrEmpty()) file.delete()
            } else {
                val isTemp = file.name.startsWith("temp_in_")
                if (now - file.lastModified() > (if (isTemp) TEMP_MAX_AGE_MS else EXPORT_MAX_AGE_MS)) file.deleteRecursively()
            }
        }
    }
}
