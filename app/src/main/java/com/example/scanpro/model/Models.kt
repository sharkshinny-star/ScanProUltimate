package com.example.scanpro.model

import androidx.annotation.StringRes
import com.example.scanpro.R
import java.io.File

import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot

enum class PageFilter(@StringRes val labelRes: Int) {
    ORIGINAL(R.string.data_filter_original),
    AUTO(R.string.data_filter_auto),
    COLOR(R.string.data_filter_color),
    GRAY(R.string.data_filter_gray),
    BW(R.string.data_filter_bw),
    WHITEBOARD(R.string.data_filter_whiteboard)
}

/** W8-B: which pen colour "Remove pen ink" lifts off the page; black and dark-grey print is never touched. */
enum class PenInk { NONE, BLUE, RED, BOTH }

/** Settings › Scanning › Check pages before saving (R26): when the camera's Done opens the review. */
enum class ReviewMode(@StringRes val labelRes: Int) {
    ALWAYS(R.string.data_review_mode_always),
    /** Only when a page needs a look: no outline found, or blurred, glare or too dark. */
    WHEN_NEEDED(R.string.data_review_mode_when_needed),
    NEVER(R.string.data_review_mode_never)
}

/** The value of "Check pages before saving" until the person chooses one (owner's decision, 2026-12-17: Always, both engines). */
val DEFAULT_REVIEW_MODE = ReviewMode.ALWAYS

/**
 * The longest side of a page picture in an exported PDF. For A4 (11.7 in): High about 290 dpi, Balanced about 240 and
 * Small about 120. Raised 2026-11-18 from 3200 and 2200 (about 270 and 190 dpi): Balanced was softer than other scanner
 * apps' default PDFs (owner's report). The stored setting (Settings › PDF quality) defaults to High (`SettingsStore.pdfQuality`);
 * the PDF tools, a document row without a value and a backup without one still fall back to Balanced.
 */
enum class PdfQuality(@StringRes val labelRes: Int, val maxImageDimension: Int) {
    HIGH(R.string.data_pdf_quality_high, 3400),
    BALANCED(R.string.data_pdf_quality_balanced, 2800),
    SMALL(R.string.data_pdf_quality_small, 1400)
}

enum class PdfPageSize(@StringRes val labelRes: Int) {
    AUTO(R.string.data_page_size_auto),
    A4(R.string.data_page_size_a4),
    LETTER(R.string.data_page_size_letter),
    LEGAL(R.string.data_page_size_legal)
}

enum class ThemeMode(@StringRes val labelRes: Int) {
    LIGHT(R.string.data_theme_light),
    DARK(R.string.data_theme_dark),
    SYSTEM(R.string.data_theme_system),
}

/**
 * Primary scanning engine: Google ML Kit Document Scanner (official AI deep-learning model)
 * or ScanPro Native Camera (CameraX + OpenCV).
 */
enum class ScannerEngine(@StringRes val labelRes: Int, @StringRes val subtitleRes: Int) {
    GOOGLE_ML_KIT(R.string.settings_scanner_engine_mlkit, R.string.settings_scanner_engine_mlkit_desc),
    SCANPRO_NATIVE(R.string.settings_scanner_engine_native, R.string.settings_scanner_engine_native_desc),
}

/**
 * The app's colour theme: the Material scheme and the brand gradient. [INDIGO] is the original ScanPro look.
 * Ignored while wallpaper colours (dynamic colour) are on. Stored by name, so entries must not be renamed.
 */
enum class AccentPalette(@StringRes val labelRes: Int) {
    INDIGO(R.string.data_palette_indigo),
    OCEAN(R.string.data_palette_ocean),
    EMERALD(R.string.data_palette_emerald),
    SUNSET(R.string.data_palette_sunset),
    BERRY(R.string.data_palette_berry)
}

enum class ScanMode(@StringRes val labelRes: Int) {
    DOCUMENT(R.string.data_scan_mode_document),
    RECEIPT(R.string.data_scan_mode_receipt),
    WHITEBOARD(R.string.data_scan_mode_whiteboard),
    ID_CARD(R.string.data_scan_mode_id_card),
    BOOK(R.string.data_scan_mode_book),
    TEXT(R.string.data_scan_mode_text)
}

/**
 * F513: the modes the camera offers. Receipt and Whiteboard were Document with another hint and starting filter, so they
 * are no longer separate camera modes (as in Google's scanner): Document finds the page, and Whiteboard stays one tap
 * away in the review's filter strip. The enum values stay, so documents and settings saved with them still read.
 */
val CAMERA_SCAN_MODES: List<ScanMode> = listOf(ScanMode.DOCUMENT, ScanMode.ID_CARD, ScanMode.BOOK, ScanMode.TEXT)

/** The camera mode for a mode saved before F513 (a shortcut, the default-mode setting): Receipt and Whiteboard open Document. */
val ScanMode.cameraMode: ScanMode get() = if (this in CAMERA_SCAN_MODES) this else ScanMode.DOCUMENT

/** The look a new scan starts with in each mode; the review screen's filter strip can change it per page. */
val ScanMode.defaultFilter: PageFilter
    get() = when (this) {
        ScanMode.WHITEBOARD -> PageFilter.WHITEBOARD
        // ID cards keep their real colours: they are often checked against the original.
        ScanMode.ID_CARD -> PageFilter.ORIGINAL
        else -> PageFilter.AUTO
    }

/**
 * The text-recognition script to start with for a language code ("hi", "zh-CN"): Hindi, Marathi, Nepali and Sanskrit are
 * written in Devanagari. ML Kit has no model for Tamil, Telugu, Kannada or Malayalam script, so those, like English,
 * start on Latin.
 */
fun ocrScriptForLanguage(language: String): OcrScript = when (language.lowercase().substringBefore('-').substringBefore('_')) {
    "hi", "mr", "ne", "sa" -> OcrScript.DEVANAGARI
    "zh" -> OcrScript.CHINESE
    "ja" -> OcrScript.JAPANESE
    "ko" -> OcrScript.KOREAN
    else -> OcrScript.LATIN
}

enum class OcrScript(@StringRes val labelRes: Int) {
    LATIN(R.string.data_ocr_script_latin),
    DEVANAGARI(R.string.data_ocr_script_devanagari),
    CHINESE(R.string.data_ocr_script_chinese),
    JAPANESE(R.string.data_ocr_script_japanese),
    KOREAN(R.string.data_ocr_script_korean)
}

enum class AnnotationType {
    TEXT,
    HIGHLIGHT,
    REDACT,
    SIGNATURE,
    /** Brush strokes painted out and filled in from the paper around them (stains, pen marks, handwriting). */
    ERASE,
    /** Freehand pen: [PageAnnotation.strokes] drawn in [PageAnnotation.color], [PageAnnotation.brushSize] wide. */
    INK
}

data class NormalizedPoint(
    val x: Float,
    val y: Float
) {
    fun clamped() = copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f))
}

data class CropQuad(
    val topLeft: NormalizedPoint = NormalizedPoint(0f, 0f),
    val topRight: NormalizedPoint = NormalizedPoint(1f, 0f),
    val bottomRight: NormalizedPoint = NormalizedPoint(1f, 1f),
    val bottomLeft: NormalizedPoint = NormalizedPoint(0f, 1f),
    /**
     * For a curved page: how far the middle of the top edge bends away from the straight line between the top
     * corners, as a fraction of the image width (x) and height (y). Null for a straight edge.
     */
    val topBow: NormalizedPoint? = null,
    /** The same for the bottom edge. */
    val bottomBow: NormalizedPoint? = null,
    /** The same for the left and right edges, for a page photographed sideways. */
    val leftBow: NormalizedPoint? = null,
    val rightBow: NormalizedPoint? = null,
    /**
     * True for an outline saved before pages got their real proportions (or kept with marks that depend on them): the page is
     * drawn with the mean lengths of the outline's sides, as it was, so nothing on it changes size or place.
     */
    val asSeen: Boolean = false
) {
    /** True when any edge is bent enough to be flattened rather than just straightened. */
    val isCurved: Boolean
        get() = listOfNotNull(topBow, bottomBow, leftBow, rightBow).any { abs(it.x) > 0.002f || abs(it.y) > 0.002f }

    /** The same outline with every edge straight. */
    fun straightened() = copy(topBow = null, bottomBow = null, leftBow = null, rightBow = null)

    fun isIdentity(epsilon: Float = 0.002f): Boolean {
        val d = DEFAULT
        return !isCurved && abs(topLeft.x - d.topLeft.x) < epsilon &&
            abs(topLeft.y - d.topLeft.y) < epsilon &&
            abs(topRight.x - d.topRight.x) < epsilon &&
            abs(topRight.y - d.topRight.y) < epsilon &&
            abs(bottomRight.x - d.bottomRight.x) < epsilon &&
            abs(bottomRight.y - d.bottomRight.y) < epsilon &&
            abs(bottomLeft.x - d.bottomLeft.x) < epsilon &&
            abs(bottomLeft.y - d.bottomLeft.y) < epsilon
    }

    /** True when this quad represents the uncropped default bounds of the entire frame. */
    val isDefault: Boolean get() = isIdentity()

    /**
     * Cyclically rotates this quadrilateral's corners (0, 90, 180, or 270 degrees) to best match the corner
     * phase of [target]. This eliminates corner flickering/jumping between consecutive frames.
     */
    fun alignTo(target: CropQuad): CropQuad {
        fun dist(a: CropQuad, b: CropQuad): Float {
            fun d(p: NormalizedPoint, q: NormalizedPoint) = hypot(p.x - q.x, p.y - q.y)
            return d(a.topLeft, b.topLeft) + d(a.topRight, b.topRight) + d(a.bottomRight, b.bottomRight) + d(a.bottomLeft, b.bottomLeft)
        }
        val rotations = listOf(
            this,
            CropQuad(topRight, bottomRight, bottomLeft, topLeft, topBow = rightBow, rightBow = bottomBow, bottomBow = leftBow, leftBow = topBow, asSeen = asSeen),
            CropQuad(bottomRight, bottomLeft, topLeft, topRight, topBow = bottomBow, rightBow = leftBow, bottomBow = topBow, leftBow = rightBow, asSeen = asSeen),
            CropQuad(bottomLeft, topLeft, topRight, bottomRight, topBow = leftBow, rightBow = topBow, bottomBow = rightBow, leftBow = bottomBow, asSeen = asSeen),
        )
        return rotations.minByOrNull { dist(it, target) } ?: this
    }

    companion object {
        val DEFAULT = CropQuad()
    }
}

data class PageAdjustments(
    /** -1.0 (darker) .. +1.0 (brighter). */
    val brightness: Float = 0f,
    /** 0.6 .. 1.6, with 1.0 neutral. */
    val contrast: Float = 1f,
    /** 0.0 .. 2.0, with 1.0 neutral. */
    val saturation: Float = 1f,
    /** Evens out shadows and uneven lighting on the paper. */
    val removeShadows: Boolean = false,
    /** Paints over fingers holding the page at its edges. */
    val removeFingers: Boolean = false,
    /**
     * The "Enhance" image tool's extra pass only. Pages never use it any more (the review's Enhance switch and the Settings
     * default were removed, owner 2026-12-18); old saved pages that hold true still load, with the pass read as off.
     */
    val enhance: Boolean = false,
    /** W8-B: blue and/or red pen marks lifted off the print and filled with paper colour. Off by default. */
    val penInk: PenInk = PenInk.NONE
) {
    fun normalized() = copy(
        brightness = brightness.coerceIn(-1f, 1f),
        contrast = contrast.coerceIn(0.6f, 1.6f),
        saturation = saturation.coerceIn(0f, 2f)
    )

    /** True when brightness, contrast and saturation are untouched (the clean-up switches are separate). */
    fun isTonallyNeutral(epsilon: Float = 0.001f): Boolean =
        abs(brightness) < epsilon &&
            abs(contrast - 1f) < epsilon &&
            abs(saturation - 1f) < epsilon

    fun isNeutral(epsilon: Float = 0.001f): Boolean = isTonallyNeutral(epsilon) && !removeShadows && !removeFingers && penInk == PenInk.NONE

    companion object {
        val DEFAULT = PageAdjustments()
    }
}

data class PageAnnotation(
    val id: String = UUID.randomUUID().toString(),
    val type: AnnotationType,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDegrees: Float = 0f,
    val text: String = "",
    val assetPath: String = "",
    val opacity: Float = 1f,
    /** ARGB colour of a TEXT annotation; the alpha comes from [opacity]. */
    val color: Int = DEFAULT_TEXT_COLOR,
    /**
     * For a TEXT annotation that replaces words on the page: the paper colour painted over the box before the new
     * text is drawn. Null draws the text straight onto the page.
     */
    val background: Int? = null,
    /**
     * For ERASE and INK: the strokes, each a list of points given as fractions of this annotation's box, so moving
     * or resizing the box carries them along.
     */
    val strokes: List<List<NormalizedPoint>> = emptyList(),
    /** For ERASE and INK: the brush or pen width as a fraction of the page width. */
    val brushSize: Float = 0f
) {
    /** True when this hides what was printed underneath, so the page's text has to be read again. */
    val hidesContent: Boolean
        get() = type == AnnotationType.REDACT || type == AnnotationType.ERASE || (type == AnnotationType.TEXT && background != null)

    /** ARGB of a HIGHLIGHT as it is drawn: its own light colour, or yellow for one made before colours could be chosen (F1017). */
    val highlightArgb: Int
        get() = ((opacity.coerceIn(0.05f, 1f) * 120).toInt() shl 24) or ((if (color == DEFAULT_TEXT_COLOR) HIGHLIGHT_YELLOW else color) and 0xFFFFFF)

    companion object {
        const val DEFAULT_TEXT_COLOR: Int = 0xFF141414.toInt()
        const val HIGHLIGHT_YELLOW: Int = 0xFFFFEB3B.toInt()
    }
}

/**
 * The same mark-up after the page turns a quarter clockwise (coordinates are fractions of the page). The box
 * moves with the page, and the content inside it turns too, so text, watermarks and signatures stay aligned
 * with what is printed instead of staying upright inside a box that is now on its side.
 */
fun PageAnnotation.rotatedClockwise(
    /** Width divided by height of the page before the turn, so an eraser brush (a fraction of the width) keeps its size. */
    pageAspect: Float = 1f
) = copy(
    x = 1f - (y + height), y = x, width = height, height = width,
    rotationDegrees = ((rotationDegrees + 90f) % 360f + 360f) % 360f,
    brushSize = brushSize * pageAspect,
    // Eraser strokes are fractions of the box, so they turn with it.
    strokes = strokes.map { stroke -> stroke.map { NormalizedPoint(1f - it.y, it.x) } }
)

enum class WatermarkSize(@StringRes val labelRes: Int, val height: Float) {
    SMALL(R.string.data_watermark_size_small, 0.07f),
    MEDIUM(R.string.data_watermark_size_medium, 0.12f),
    LARGE(R.string.data_watermark_size_large, 0.18f)
}

enum class WatermarkPosition(@StringRes val labelRes: Int) {
    DIAGONAL(R.string.data_watermark_position_diagonal),
    CENTER(R.string.data_watermark_position_center),
    BOTTOM(R.string.data_watermark_position_bottom)
}

/** How "Watermark all pages" stamps its text. */
data class WatermarkStyle(
    val text: String,
    val size: WatermarkSize = WatermarkSize.MEDIUM,
    val position: WatermarkPosition = WatermarkPosition.DIAGONAL,
    val color: Int = PageAnnotation.DEFAULT_TEXT_COLOR,
    val opacity: Float = 0.35f
)

/** A recognised word and where it sits on the rendered page, as fractions of the page width and height. */
data class OcrWord(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

data class ScanPage(
    val id: String,
    val documentId: String,
    val position: Int,
    val sourcePath: String,
    val imagePath: String,
    val ocrText: String = "",
    /** True once the user has corrected [ocrText] by hand; later edits to the page must keep it. */
    val ocrEdited: Boolean = false,
    /**
     * Word positions for [ocrText] on the rendered page. Empty when unknown: for an [ocrEdited] page that means the
     * correction could not be mapped onto the old words (R186), so the text is not positioned. A box of no width marks a
     * word the user added: it says which line and place the word belongs to, not where it is on the picture.
     */
    val ocrWords: List<OcrWord> = emptyList(),
    /**
     * Counts the times this page's image was redrawn (R185). A slow step that read the page earlier (a text
     * recognition, a re-read) saves its result only while this still matches what it started from.
     */
    val imageRevision: Int = 0,
    val filter: PageFilter = PageFilter.ORIGINAL,
    val rotationDegrees: Int = 0,
    val crop: CropQuad = CropQuad.DEFAULT,
    val adjustments: PageAdjustments = PageAdjustments.DEFAULT,
    val annotations: List<PageAnnotation> = emptyList()
)

data class ScanDocument(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pdfPath: String,
    val pages: List<ScanPage>,
    val sizeBytes: Long,
    val isFavorite: Boolean = false,
    val tags: List<String> = emptyList(),
    val folderName: String = "",
    val pdfQuality: PdfQuality = PdfQuality.HIGH,
    val pdfPageSize: PdfPageSize = PdfPageSize.A4,
    val searchablePdf: Boolean = true,
    val pageNumbers: Boolean = false,
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val ocrScript: OcrScript = OcrScript.LATIN,
    val isTrashed: Boolean = false,
    val trashedAt: Long = 0L
) {
    val pageCount: Int get() = pages.size
    val ocrText: String get() = pages.joinToString("\n\n") { it.ocrText }.trim()
}

/** Marker left beside a document's PDF when page edits have made it out of date. */
val ScanDocument.stalePdfMarker: File get() = File("$pdfPath.stale")

/** True when the PDF exists and reflects the latest page edits. */
fun ScanDocument.hasCurrentPdf(): Boolean = File(pdfPath).isFile && !stalePdfMarker.exists()
