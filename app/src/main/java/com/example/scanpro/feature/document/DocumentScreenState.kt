package com.example.scanpro.feature.document

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.scanpro.model.AnnotationType

/**
 * Which of the document screen's dialogs and sheets are open (C3, 2026-12-12). Each flag was its own
 * `rememberSaveable` with no inputs in `DocumentDetailScreen`; they are saved together now, still with no inputs, so
 * they survive a turn of the phone and process death exactly as before. [reOcrConfirm] was a plain `remember` and is
 * still not saved.
 */
@Stable
internal class DocumentDialogs {
    // A tap on a page shows the finished page; the crop editor (which shows the original photo) opens from there.
    var previewOpen by mutableStateOf(false)
    // The rest of the per-page tools, from a long press on a page.
    var pageSheetOpen by mutableStateOf(false)
    var cropOpen by mutableStateOf(false)
    var adjustmentsOpen by mutableStateOf(false)
    var signatureOpen by mutableStateOf(false)
    var penOpen by mutableStateOf(false)
    var annotationTextOpen by mutableStateOf(false)
    var markupOpen by mutableStateOf(false)
    // The type of a new highlight or redaction the editor was opened for (E05); null when it edits what is there.
    var markupNew by mutableStateOf<String?>(null)
    var watermarkOpen by mutableStateOf(false)
    var editTextOpen by mutableStateOf(false)
    var eraserOpen by mutableStateOf(false)
    var bookSplitOpen by mutableStateOf(false)
    var ocrEditOpen by mutableStateOf(false)
    var deletePageOpen by mutableStateOf(false)

    // The document's own dialogs and sheets.
    var menuOpen by mutableStateOf(false)
    var renameOpen by mutableStateOf(false)
    var tagsOpen by mutableStateOf(false)
    var folderOpen by mutableStateOf(false)
    var detailsOpen by mutableStateOf(false)
    var pdfSettingsOpen by mutableStateOf(false)
    // Every way of getting the document out of the app, from the share icon in the top bar.
    var exportOpen by mutableStateOf(false)
    var sharePdfOpen by mutableStateOf(false)
    var passwordOpen by mutableStateOf(false)
    var backupPasswordOpen by mutableStateOf(false)
    var splitAllOpen by mutableStateOf(false)
    var mergeOpen by mutableStateOf(false)
    var deleteDocumentOpen by mutableStateOf(false)
    // The action waiting for "replace your corrections?" to be answered. Not saved, as before (it was a plain
    // remember): a lambda cannot go into saved state, so after the activity is recreated the question is gone.
    var reOcrConfirm by mutableStateOf<(() -> Unit)?>(null)

    /** Opens the mark-up editor with a new band of [type] selected, to be moved onto the right words (E05). */
    fun openNewMarkup(type: AnnotationType) {
        markupNew = type.name
        markupOpen = true
    }

    /** Closes the mark-up editor, whether it was cancelled or applied, and forgets the new band it was opened for. */
    fun closeMarkup() {
        markupOpen = false
        markupNew = null
    }

    /** Closes every dialog and sheet. */
    fun closeAll() {
        previewOpen = false
        pageSheetOpen = false
        cropOpen = false
        adjustmentsOpen = false
        signatureOpen = false
        penOpen = false
        annotationTextOpen = false
        closeMarkup()
        watermarkOpen = false
        editTextOpen = false
        eraserOpen = false
        bookSplitOpen = false
        ocrEditOpen = false
        deletePageOpen = false
        menuOpen = false
        renameOpen = false
        tagsOpen = false
        folderOpen = false
        detailsOpen = false
        pdfSettingsOpen = false
        exportOpen = false
        sharePdfOpen = false
        passwordOpen = false
        backupPasswordOpen = false
        splitAllOpen = false
        mergeOpen = false
        deleteDocumentOpen = false
        reOcrConfirm = null
    }

    companion object {
        /** Keys of the saved map; a flag missing from it (state saved by an older build) restores as closed. */
        private const val PREVIEW = "preview"
        private const val PAGE_SHEET = "pageSheet"
        private const val CROP = "crop"
        private const val ADJUSTMENTS = "adjustments"
        private const val SIGNATURE = "signature"
        private const val PEN = "pen"
        private const val ANNOTATION_TEXT = "annotationText"
        private const val MARKUP = "markup"
        private const val MARKUP_NEW = "markupNew"
        private const val WATERMARK = "watermark"
        private const val EDIT_TEXT = "editText"
        private const val ERASER = "eraser"
        private const val BOOK_SPLIT = "bookSplit"
        private const val OCR_EDIT = "ocrEdit"
        private const val DELETE_PAGE = "deletePage"
        private const val MENU = "menu"
        private const val RENAME = "rename"
        private const val TAGS = "tags"
        private const val FOLDER = "folder"
        private const val DETAILS = "details"
        private const val PDF_SETTINGS = "pdfSettings"
        private const val EXPORT = "export"
        private const val SHARE_PDF = "sharePdf"
        private const val PASSWORD = "password"
        private const val BACKUP_PASSWORD = "backupPassword"
        private const val SPLIT_ALL = "splitAll"
        private const val MERGE = "merge"
        private const val DELETE_DOCUMENT = "deleteDocument"

        val Saver: Saver<DocumentDialogs, Any> = mapSaver(
            save = { d ->
                mapOf(
                    PREVIEW to d.previewOpen,
                    PAGE_SHEET to d.pageSheetOpen,
                    CROP to d.cropOpen,
                    ADJUSTMENTS to d.adjustmentsOpen,
                    SIGNATURE to d.signatureOpen,
                    PEN to d.penOpen,
                    ANNOTATION_TEXT to d.annotationTextOpen,
                    MARKUP to d.markupOpen,
                    MARKUP_NEW to d.markupNew,
                    WATERMARK to d.watermarkOpen,
                    EDIT_TEXT to d.editTextOpen,
                    ERASER to d.eraserOpen,
                    BOOK_SPLIT to d.bookSplitOpen,
                    OCR_EDIT to d.ocrEditOpen,
                    DELETE_PAGE to d.deletePageOpen,
                    MENU to d.menuOpen,
                    RENAME to d.renameOpen,
                    TAGS to d.tagsOpen,
                    FOLDER to d.folderOpen,
                    DETAILS to d.detailsOpen,
                    PDF_SETTINGS to d.pdfSettingsOpen,
                    EXPORT to d.exportOpen,
                    SHARE_PDF to d.sharePdfOpen,
                    PASSWORD to d.passwordOpen,
                    BACKUP_PASSWORD to d.backupPasswordOpen,
                    SPLIT_ALL to d.splitAllOpen,
                    MERGE to d.mergeOpen,
                    DELETE_DOCUMENT to d.deleteDocumentOpen
                )
            },
            restore = { map ->
                fun flag(key: String) = map[key] as? Boolean ?: false
                DocumentDialogs().apply {
                    previewOpen = flag(PREVIEW)
                    pageSheetOpen = flag(PAGE_SHEET)
                    cropOpen = flag(CROP)
                    adjustmentsOpen = flag(ADJUSTMENTS)
                    signatureOpen = flag(SIGNATURE)
                    penOpen = flag(PEN)
                    annotationTextOpen = flag(ANNOTATION_TEXT)
                    markupOpen = flag(MARKUP)
                    markupNew = map[MARKUP_NEW] as? String
                    watermarkOpen = flag(WATERMARK)
                    editTextOpen = flag(EDIT_TEXT)
                    eraserOpen = flag(ERASER)
                    bookSplitOpen = flag(BOOK_SPLIT)
                    ocrEditOpen = flag(OCR_EDIT)
                    deletePageOpen = flag(DELETE_PAGE)
                    menuOpen = flag(MENU)
                    renameOpen = flag(RENAME)
                    tagsOpen = flag(TAGS)
                    folderOpen = flag(FOLDER)
                    detailsOpen = flag(DETAILS)
                    pdfSettingsOpen = flag(PDF_SETTINGS)
                    exportOpen = flag(EXPORT)
                    sharePdfOpen = flag(SHARE_PDF)
                    passwordOpen = flag(PASSWORD)
                    backupPasswordOpen = flag(BACKUP_PASSWORD)
                    splitAllOpen = flag(SPLIT_ALL)
                    mergeOpen = flag(MERGE)
                    deleteDocumentOpen = flag(DELETE_DOCUMENT)
                }
            }
        )
    }
}

/**
 * The document screen's UI state (C3): the page the chip row and per-page tools act on, and [dialogs]. Plain state,
 * no Android or view-model types, so its transitions can be tested without a screen.
 *
 * The selected page and the dialogs are remembered separately, as they were before: the selection is keyed by the
 * document (another document starts on its first page), the dialogs are not.
 */
@Stable
internal class DocumentScreenState(selection: MutableState<String?>, val dialogs: DocumentDialogs) {
    // The page the chip row and the per-page tools act on: the last page tapped or long-pressed, page 1 at first.
    var selectedPageId by selection

    /** A tap on a page: select it and show the finished page. */
    fun openPreview(pageId: String) {
        selectedPageId = pageId
        dialogs.previewOpen = true
    }

    /** A long press on a page, or Edit page in the bottom bar: select it and open its tools. */
    fun openPageOptions(pageId: String) {
        selectedPageId = pageId
        dialogs.pageSheetOpen = true
    }

    /** Edit on a page's recognised text in the Text tab. */
    fun openOcrEdit(pageId: String) {
        selectedPageId = pageId
        dialogs.ocrEditOpen = true
    }
}

/**
 * Remembers the document screen's UI state. [initialPageId] is read only when the selection is first made for
 * [documentId] (and not after a restore), as the `rememberSaveable` initialiser it replaces was.
 */
@Composable
internal fun rememberDocumentScreenState(documentId: String, initialPageId: () -> String?): DocumentScreenState {
    val selection = rememberSaveable(documentId) { mutableStateOf(initialPageId()) }
    val dialogs = rememberSaveable(saver = DocumentDialogs.Saver) { DocumentDialogs() }
    return remember(selection, dialogs) { DocumentScreenState(selection, dialogs) }
}
