package com.example.scanpro.navigation

import android.net.Uri
import com.example.scanpro.model.ScanMode

/** Route strings for every screen, kept in one place so screens never build routes by hand. */
object ScanProDestinations {
    const val HOME = "home"
    const val FILES = "documents"
    const val TOOLS = "tools"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    /** Not a route of its own: opens [SETTINGS] on its Backup page (the scheduled backup notice). */
    const val SETTINGS_BACKUP = "settings_backup"
    const val CAMERA = "camera"
    /** Camera opened straight into one mode: a [com.example.scanpro.model.ScanMode] name, or [CAMERA_QR]. */
    const val CAMERA_MODE_ARG = "mode"
    /** A scanner session folder whose pages were never saved: the camera opens on them (Continue, or Undo after Discard). */
    const val CAMERA_RESUME_ARG = "resume"
    /** Camera opened to shoot one page of a saved document again: "documentId/pageId/position". */
    const val CAMERA_RETAKE_ARG = "retake"
    /** Camera opened from a folder in Files: new scans are filed there unless the review screen says otherwise. */
    const val CAMERA_FOLDER_ARG = "folder"
    /** Camera opened from a saved document to add pages to it: the document's id. */
    const val CAMERA_APPEND_ARG = "append"
    /** Camera opened on photos another app sent (F482): they go straight to the review; "true" or empty. */
    const val CAMERA_INCOMING_ARG = "incoming"
    /**
     * Camera opened by a tool (Add scan to PDF): its pages are handed back to the screen that opened it, under
     * [TOOLS_SCAN_RESULT_KEY] in that screen's saved state, instead of being saved as a document. [CAMERA_RETURN_TOOLS] or empty.
     */
    const val CAMERA_RETURN_ARG = "returnTo"
    const val CAMERA_RETURN_TOOLS = "tools"
    /** The saved-state key under which the Tools screen receives pages scanned for it (a Bundle, see ToolScanPages). */
    const val TOOLS_SCAN_RESULT_KEY = "tools_scan_pages"
    /** The saved-state key under which the Tools screen receives a PDF to open in one tool (a Bundle, see ToolOpenRequest). */
    const val TOOLS_OPEN_REQUEST_KEY = "tools_open_request"
    /** The saved-state key under which the Tools screen keeps where a handed-over file came from (a Bundle, see ToolsOrigin). */
    const val TOOLS_ORIGIN_KEY = "tools_origin"
    const val CAMERA_ROUTE = "camera?$CAMERA_MODE_ARG={$CAMERA_MODE_ARG}&$CAMERA_RETAKE_ARG={$CAMERA_RETAKE_ARG}&$CAMERA_FOLDER_ARG={$CAMERA_FOLDER_ARG}&$CAMERA_APPEND_ARG={$CAMERA_APPEND_ARG}&$CAMERA_INCOMING_ARG={$CAMERA_INCOMING_ARG}&$CAMERA_RETURN_ARG={$CAMERA_RETURN_ARG}&$CAMERA_RESUME_ARG={$CAMERA_RESUME_ARG}"
    const val CAMERA_QR = "QR"
    fun camera(mode: String) = "camera?$CAMERA_MODE_ARG=${Uri.encode(mode)}"
    fun cameraResume(sessionId: String) = "camera?$CAMERA_RESUME_ARG=${Uri.encode(sessionId)}"
    fun cameraAppend(documentId: String) = "camera?$CAMERA_APPEND_ARG=$documentId"
    /** The review for photos another app sent, in Document mode whatever the default mode is (ID card keeps one or two). */
    fun cameraIncoming() = "camera?$CAMERA_MODE_ARG=${ScanMode.DOCUMENT.name}&$CAMERA_INCOMING_ARG=true"
    /** [CAMERA_INCOMING_ARG] for pages the Google AI Scanner returned: reviewed as "Check pages before saving" says. */
    const val CAMERA_INCOMING_GOOGLE = "google"
    /** The review for the Google AI Scanner's pages, saved into [folder] (null or blank: none). */
    fun cameraGoogleReview(folder: String?) = "camera?$CAMERA_MODE_ARG=${ScanMode.DOCUMENT.name}&$CAMERA_INCOMING_ARG=$CAMERA_INCOMING_GOOGLE" +
        (folder?.takeIf { it.isNotBlank() }?.let { "&$CAMERA_FOLDER_ARG=${Uri.encode(it)}" } ?: "")
    /** The camera in Document mode for a tool: its pages come back to the Tools screen rather than being saved. */
    fun cameraForTools() = "camera?$CAMERA_MODE_ARG=${ScanMode.DOCUMENT.name}&$CAMERA_RETURN_ARG=$CAMERA_RETURN_TOOLS"
    /** Whether a [CAMERA_RETURN_ARG] value asks for the pages to go back to the Tools screen. */
    fun returnsToTools(value: String?): Boolean = value == CAMERA_RETURN_TOOLS
    fun cameraInFolder(folder: String) = if (folder.isBlank()) CAMERA else "camera?$CAMERA_FOLDER_ARG=${Uri.encode(folder)}"
    /** Shoots one saved page again: in Document mode, as one photo is one page there (Book cuts a photo in two, QR takes none). */
    fun cameraRetake(documentId: String, pageId: String, position: Int) =
        "camera?$CAMERA_MODE_ARG=${ScanMode.DOCUMENT.name}&$CAMERA_RETAKE_ARG=$documentId/$pageId/$position"

    /**
     * The mode the camera opens in: the one its link names ([named]), else the one [chosen] in Settings. Opened for the pages of
     * a scan ([forPages]: Add page, a scan picked up again) it does not start in the code reader, which takes no pages (F886).
     */
    fun cameraStartMode(named: String?, chosen: String, forPages: Boolean): String =
        named?.takeIf { it.isNotEmpty() } ?: if (forPages && chosen == CAMERA_QR) ScanMode.DOCUMENT.name else chosen

    /** The parts of a [CAMERA_RETAKE_ARG] value, or null when it is empty or malformed. */
    fun parseRetake(value: String?): RetakeTarget? {
        val parts = value.orEmpty().split('/')
        if (parts.size != 3 || parts[0].isBlank() || parts[1].isBlank()) return null
        return RetakeTarget(parts[0], parts[1], parts[2].toIntOrNull() ?: 0)
    }
    const val TRASH = "trash"
    /** Codes scanned in QR mode, kept on the device. */
    const val QR_HISTORY = "qr_history"
    /** Makes a QR code from typed details. */
    const val QR_GENERATOR = "qr_generator"
    /** Camera scans whose import failed, kept so they can be saved again or discarded. */
    const val KEPT_SCANS = "kept_scans"

    /**
     * "Saving your scan": where Save in the review hands over to (U29). It shows the work of ImportScanWorker and, when the
     * PDF exists, gives way to the new document with the Scan saved sheet. [SAVING_PAGES_ARG] is the page count;
     * [SAVING_SESSION_ARG] the scanner session folder's name, which tags the work.
     */
    const val SAVING_PAGES_ARG = "pages"
    const val SAVING_SESSION_ARG = "session"
    const val SAVING_SCAN_ROUTE = "saving_scan?$SAVING_PAGES_ARG={$SAVING_PAGES_ARG}&$SAVING_SESSION_ARG={$SAVING_SESSION_ARG}"
    fun savingScan(pages: Int, session: String) = "saving_scan?$SAVING_PAGES_ARG=$pages&$SAVING_SESSION_ARG=${Uri.encode(session)}"

    const val DOCUMENT_ID_ARG = "documentId"
    const val DOCUMENT = "detail/{$DOCUMENT_ID_ARG}"
    fun document(id: String) = "detail/$id"

    const val PDF_URI_ARG = "uri"
    const val PDF_TITLE_ARG = "title"
    /** True when the PDF came from another app (ACTION_VIEW) and is not in the library: the viewer offers "Add to library". */
    const val PDF_EXTERNAL_ARG = "external"
    const val PDF_VIEWER = "pdf_viewer?$PDF_URI_ARG={$PDF_URI_ARG}&$PDF_TITLE_ARG={$PDF_TITLE_ARG}&$PDF_EXTERNAL_ARG={$PDF_EXTERNAL_ARG}"
    fun pdfViewer(uri: Uri, title: String, external: Boolean = false) =
        "pdf_viewer?$PDF_URI_ARG=${Uri.encode(uri.toString())}&$PDF_TITLE_ARG=${Uri.encode(title)}&$PDF_EXTERNAL_ARG=$external"

    // Files > On this phone and Files > Made with tools are segments of the Files tab (FilesSegmentRequest); the old
    // full-screen routes for them are gone (R3-m9).

    /** Tabs shown in the bottom bar. Search is opened from the top bar instead of being a tab. */
    val topLevel = listOf(HOME, FILES, TOOLS, SETTINGS)
}

/** A saved page the camera is about to replace. */
data class RetakeTarget(val documentId: String, val pageId: String, val position: Int)
