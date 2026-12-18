package com.example.scanpro.feature.document

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.SignaturePlacement
import com.example.scanpro.model.WatermarkStyle

/**
 * Every callback of [DocumentDetailScreen], grouped so the screen takes one parameter for them (F612, C3).
 * Same names, types and defaults the screen had as separate parameters; data parameters stay on the screen.
 */
@Immutable
internal class DocumentActions(
    val onBack: () -> Unit,
    val onRename: (String) -> Unit,
    val onTags: (String) -> Unit,
    val onFolder: (String) -> Unit,
    val onToggleFavorite: () -> Unit,
    val onPdfQuality: (PdfQuality) -> Unit,
    val onEstimatePdfSizes: (Set<String>) -> Unit = {},
    val onSharePdfSelection: (Set<String>, PdfQuality, Long?) -> Unit = { _, _, _ -> },
    val onPdfPageSize: (PdfPageSize) -> Unit,
    val onSearchablePdf: (Boolean) -> Unit,
    val onPageNumbers: (Boolean) -> Unit,
    val onScanMode: (ScanMode) -> Unit,
    val onApplyFilter: (String, PageFilter) -> Unit,
    val onApplyFilterToAll: (PageFilter) -> Unit = {},
    val onRotate: (String) -> Unit,
    val onCrop: (String, CropQuad) -> Unit,
    val onAdjustments: (String, PageAdjustments, Boolean) -> Unit,
    val onResetPage: (String) -> Unit,
    val onMove: (String, Int) -> Unit,
    val onDuplicatePage: (String) -> Unit,
    val onExtractPage: (String) -> Unit,
    val onSplitBook: (String, Float) -> Unit,
    val onDeletePage: (String) -> Unit,
    val onExportPng: () -> Unit = {},
    val onDuplicateDocument: () -> Unit = {},
    val onRetakePage: (String, Int) -> Unit = { _, _ -> },
    /** Add page › Scan with camera; null offers photos only. */
    val onAddPagesWithCamera: (() -> Unit)? = null,
    val onScanAnother: (() -> Unit)? = null,
    val onSign: (String, Bitmap, Boolean, SignaturePlacement?) -> Unit,
    val onSignSaved: (String, java.io.File, SignaturePlacement?) -> Unit = { _, _, _ -> },
    val onDeleteSignature: (java.io.File) -> Unit = {},
    val onTextAnnotation: (String, String) -> Unit,
    /** Text placed on the page (S3): page, text and where it goes. Null falls back to [onTextAnnotation]'s fixed spot. */
    val onPlaceText: ((String, String, com.example.scanpro.model.TextPlacement) -> Unit)? = null,
    val onHighlight: (String) -> Unit,
    val onRedact: (String) -> Unit,
    val onUndoAnnotation: (String) -> Unit,
    val onWatermark: (WatermarkStyle) -> Unit,
    val onLoadMarkupBase: suspend (String) -> java.io.File,
    val onApplyMarkup: (String, List<PageAnnotation>) -> Unit,
    val onAppendImages: (List<Uri>) -> Unit,
    val onMergeWith: (String) -> Unit,
    /** S9: merge another document's pages in front of this one's. */
    val onMergeAtStart: (String) -> Unit = {},
    val onReOcr: () -> Unit,
    val onStop: () -> Unit = {},
    val onUpdateOcrText: (String, String) -> Unit,
    val onOcrScript: (OcrScript) -> Unit,
    val onExportIdCopy: () -> Unit,
    /** S18/D4: with this, ID copy opens the preview with privacy options and shares what it shows. */
    val onShareIdCopy: ((com.example.scanpro.imaging.IdShare.Request) -> Unit)? = null,
    /** D4: a side page's words for "Hide numbers". */
    val onFindIdWords: (suspend (com.example.scanpro.model.ScanPage) -> List<com.example.scanpro.model.OcrWord>)? = null,
    val onExportLongImage: () -> Unit,
    val onExportOcrTextFile: () -> Unit,
    val onExportWord: () -> Unit = {},
    val onExportExcel: () -> Unit = {},
    val onReplaceText: (String, TextEdit) -> Unit = { _, _ -> },
    val onErase: (String, Map<Float, List<List<NormalizedPoint>>>) -> Unit = { _, _ -> },
    val onSplitDocument: () -> Unit,
    val onExportProtectedPdf: (String) -> Unit,
    val onExportEncryptedBackup: (String) -> Unit,
    /**
     * Runs onReady with a current PDF (page edits rebuild it lazily), or onFailed if that isn't possible. onReady gets
     * the context of the screen showing when the PDF is ready, which after a turn of the phone is not the one that
     * asked (R95); print, share and open use it rather than a context captured at the tap.
     */
    val onWithFreshPdf: (onFailed: () -> Unit, onReady: (ScanDocument, Context) -> Unit) -> Unit,
    /** Saves the current PDF to a destination the picker created; deletes it again if saving fails. */
    val onSavePdfTo: (Uri) -> Unit,
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onDismissScanSaved: () -> Unit = {},
    /** Audit row 24: the Tools tab with every PDF tool; null hides "More tools". */
    val onOpenTools: (() -> Unit)? = null,
    val onDeleteDocument: () -> Unit
)
