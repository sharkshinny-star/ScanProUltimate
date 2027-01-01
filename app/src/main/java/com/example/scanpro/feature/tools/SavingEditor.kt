package com.example.scanpro.feature.tools

/** The editors that stay open, hidden, while their Save runs (see savingEditor in PdfToolsScreen). */
internal const val EDITOR_FILL_SCAN = "fill_scan"
internal const val EDITOR_BOOKMARKS = "bookmarks"
/** The one Edit PDF screen (P2-1): text, mark-up and pictures in one session. */
internal const val EDITOR_EDIT_SESSION = "edit_pdf_session"

/** What an editor whose Save was started does next. */
internal enum class SaveOutcome {
    /** The save is running, or its failure is on screen: the editor stays hidden with its work held. */
    WAIT,
    /** The save finished: the editor and its work go. */
    CLOSE,
    /** The save was cancelled or refused with nothing to show: the editor comes back with everything in it. */
    REOPEN
}

internal fun saveOutcome(running: Boolean, hasResult: Boolean, hasFailure: Boolean): SaveOutcome = when {
    running -> SaveOutcome.WAIT
    hasResult -> SaveOutcome.CLOSE
    hasFailure -> SaveOutcome.WAIT
    else -> SaveOutcome.REOPEN
}

/**
 * Settles an editor's save (R104, R107): the work is dropped through [close] only for a finished result; a failed or
 * cancelled save leaves it where it is. Returns true when the editor is no longer waiting (shown again or closed).
 */
internal fun settleEditorSave(outcome: SaveOutcome, close: () -> Unit): Boolean {
    if (outcome == SaveOutcome.CLOSE) close()
    return outcome != SaveOutcome.WAIT
}

// The other pages that hold work while their Save runs, named as in the screen's SaveableStateHolder, which keeps what was
// done on them while they are hidden (see PdfToolsUiState.closeHeld).
internal const val PAGE_WATERMARK = "showWatermarkDialog"
internal const val PAGE_PAGE_NUMBERS = "showPageNumbersDialog"
internal const val PAGE_HEADER_FOOTER = "showHeaderFooterDialog"
internal const val PAGE_CROP_PDF = "showCropPdfDialog"
internal const val PAGE_REDACT = "showRedactDialog"
internal const val PAGE_REDACT_BOXES = "showRedactBoxesEditor"
internal const val PAGE_SPLIT = "showSplitDialog"
internal const val PAGE_ENHANCE = "showEnhanceImagePage"
internal const val PAGE_PASSPORT = "showPassportPage"
internal const val PAGE_COMPRESS_IMAGE = "showCompressImageDialog"
internal const val PAGE_RESIZE_IMAGE = "showResizeImageDialog"
internal const val PAGE_ORGANISE = "showOrganizerSheet"
internal const val PAGE_INSERT = "insertPages"
internal const val PAGE_STRAIGHTEN = "straighten"
internal const val PAGE_MERGE = "merge"
internal const val PAGE_BATCH = "batch"
internal const val PAGE_IMAGES = "imagesToConvert"
internal const val PAGE_CROP_IMAGE = "cropImage"
internal const val PAGE_FILE_INFO = "fileInfo"

/** Every page whose kept state goes when its work was saved, thrown away or belongs to another file. */
internal val WORK_PAGES = listOf(
    PAGE_WATERMARK, PAGE_PAGE_NUMBERS, PAGE_HEADER_FOOTER, PAGE_CROP_PDF, PAGE_REDACT, PAGE_REDACT_BOXES, PAGE_SPLIT, PAGE_ENHANCE, PAGE_PASSPORT,
    PAGE_COMPRESS_IMAGE, PAGE_RESIZE_IMAGE, PAGE_ORGANISE, PAGE_INSERT, PAGE_STRAIGHTEN, PAGE_MERGE, PAGE_BATCH, PAGE_IMAGES,
    PAGE_CROP_IMAGE, PAGE_FILE_INFO
)
