package com.example.scanpro.imaging

import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.core.text.UserFacingException
import android.net.Uri
import java.io.File
import androidx.annotation.StringRes
import com.example.scanpro.R

// Results, options and page-stamp geometry of the PDF tools, moved unchanged from PdfToolsEngine.kt (P2-7).

data class PdfToolResult(
    val outputFile: File,
    val pageCount: Int,
    val originalSizeBytes: Long,
    val outputSizeBytes: Long,
    val message: String,
    /** True only for the compress tools: the result card then shows the saving ('80% smaller'). Other tools show just [message]. */
    val comparesSize: Boolean = false,
    /**
     * The part of [message] that warns the person (a change left out, old words still in the file). Edit PDF keeps it for
     * each mode it writes, so a copy saved after switching modes still carries what an earlier mode's engine said.
     */
    val warnings: String = "",
    /**
     * Several finished files that stay separate (Split PDF's "Separate PDF files"); empty for every other result. [outputFile]
     * is then the first of them, so code that only knows one file still has something to open. The result card lists these.
     */
    val parts: List<File> = emptyList(),
    /** The result's words when they are worth copying by themselves (Translate PDF); empty for every other result. */
    val copyableText: String = "",
)

/** How Split PDF hands over two or more parts: one ZIP file, or each part as its own PDF. */
enum class SplitOutput { ZIP, SEPARATE }

/**
 * How Merge orders the pages. By default each file follows the one before it. With [interleave] the files take turns,
 * one page each (front and back scans from a one-sided feeder: front 1, back 1, front 2, back 2, ...); a file that runs
 * out of pages first leaves the others' extra pages at the end. [reverseSecond] reads the second file last page first,
 * for backs scanned with the stack turned over.
 */
data class MergeOptions(
    val interleave: Boolean = false,
    val reverseSecond: Boolean = false,
    /** Pages left out, per file index (0-based pages): dropped before the order is worked out (T12). */
    val excluded: Map<Int, Set<Int>> = emptyMap(),
    /** Clockwise turns (90, 180, 270) added to a page, per file index and 0-based page (T12). */
    val rotations: Map<Int, Map<Int, Int>> = emptyMap(),
    /** The paper every page is put on, scaled to fit and centred ([PdfPageFit]); AUTO keeps each page's own size. */
    val pageSize: PdfPageSize = PdfPageSize.AUTO
) {
    companion object {
        /**
         * The merged order as (file index, page index) pairs for files of [pageCounts] pages. Pure, so it is unit-tested
         * without PDFs. [MergeOptions.reverseSecond] only applies with [MergeOptions.interleave]. [MergeOptions.excluded]
         * pages are gone before the files take turns or the second file is reversed.
         */
        fun pageOrder(pageCounts: List<Int>, options: MergeOptions): List<Pair<Int, Int>> {
            val sequences = pageCounts.mapIndexed { file, count ->
                val skip = options.excluded[file].orEmpty()
                val pages = (0 until count.coerceAtLeast(0)).filter { it !in skip }.map { file to it }
                if (options.interleave && options.reverseSecond && file == 1) pages.asReversed() else pages
            }
            if (!options.interleave) return sequences.flatten()
            val longest = sequences.maxOfOrNull { it.size } ?: 0
            return buildList {
                for (step in 0 until longest) sequences.forEach { pages -> if (step < pages.size) add(pages[step]) }
            }
        }
    }
}

enum class SplitMode(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    SINGLE_PAGES(R.string.tools_split_mode_single, R.string.tools_split_mode_single_desc),
    PAGE_RANGES(R.string.tools_split_mode_ranges, R.string.tools_split_mode_ranges_desc),
    EVERY_N_PAGES(R.string.tools_split_mode_chunks, R.string.tools_split_mode_chunks_desc),
    /** One PDF per chapter, from the bookmarks (E9). */
    BY_BOOKMARKS(R.string.tools_split_mode_bookmarks, R.string.tools_split_mode_bookmarks_desc),
    /** Parts that each stay under a size, for attachment limits (E9). */
    BY_SIZE(R.string.tools_split_mode_size, R.string.tools_split_mode_size_desc)
}

data class PageSpec(
    val originalIndex: Int,
    val rotationDegrees: Int = 0,
)

enum class ImageExportFormat(val extension: String) {
    JPEG("jpg"),
    PNG("png"),
    WEBP("webp")
}

/** How a PDF is protected, as far as opening and editing it goes. */
enum class PdfProtection { NONE, PASSWORD_REQUIRED, RESTRICTED_ONLY }

data class WatermarkConfig(
    val text: String,
    val isDiagonal: Boolean = true,
    val colorRgb: Int = 0x666666,
    val opacityPercent: Int = 25,
    val fontSizePt: Float = 48f,
    val pageRange: String = "",
    /** Counter-clockwise angle as the page is seen; when null it is 45 degrees if [isDiagonal], otherwise 0. */
    val angleDegrees: Float? = null,
    /** Where the text is centred, as a fraction of the page as seen: 0,0 is the top-left corner and 1,1 the bottom-right. */
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    /** Repeat the text across the whole page, in rows turned to [angleDegrees], instead of one stamp. */
    val tiled: Boolean = false,
    /**
     * Take out, on the pages being marked, the watermark an earlier run labelled before drawing this one, so fixing a typo
     * or the colour does not leave both marks overlapping. Only labelled marks go; other pages keep theirs.
     */
    val replaceExisting: Boolean = false,
    /** Draw the mark under the page's own content instead of over it. */
    val behind: Boolean = false
) {
    val effectiveAngle: Float get() = angleDegrees ?: if (isDiagonal) 45f else 0f
}

/**
 * Where a watermark goes on a page. Everything here is worked out in the page as it is *seen* (top-left origin, after
 * the page's own /Rotate), then mapped back into the page's stored coordinates, so a page turned on its side gets an
 * upright watermark in the right place.
 */
internal object WatermarkGeometry {
    /** One piece of text: its centre in page coordinates, and the angle to draw it at in page coordinates (radians, anticlockwise). */
    class Stamp(val x: Float, val y: Float, val angleRad: Double)

    /** [seenX]/[seenY] are in points from the top-left of the page as seen; [width]/[height] are the stored page box. */
    fun toPage(seenX: Float, seenY: Float, width: Float, height: Float, rotation: Int): Pair<Float, Float> = when (((rotation % 360) + 360) % 360) {
        90 -> seenY to seenX
        180 -> (width - seenX) to seenY
        270 -> (width - seenY) to (height - seenX)
        else -> seenX to (height - seenY)
    }

    fun seenSize(width: Float, height: Float, rotation: Int): Pair<Float, Float> =
        if (((rotation % 360) + 360) % 360 % 180 == 90) height to width else width to height

    /** The stamps for one page: one in the chosen spot, or a staggered grid across the page when [tiled]. */
    fun stamps(config: WatermarkConfig, textWidth: Float, fontSize: Float, width: Float, height: Float, rotation: Int): List<Stamp> {
        val (seenW, seenH) = seenSize(width, height, rotation)
        val seenAngle = Math.toRadians(config.effectiveAngle.toDouble())
        val pageAngle = seenAngle + Math.toRadians((((rotation % 360) + 360) % 360).toDouble())
        val cx = config.centerX.coerceIn(0f, 1f) * seenW
        val cy = config.centerY.coerceIn(0f, 1f) * seenH
        if (!config.tiled) {
            val (px, py) = toPage(cx, cy, width, height, rotation)
            return listOf(Stamp(px, py, pageAngle))
        }
        // Rows run along the text's own direction, so a diagonal mark tiles diagonally.
        val stepAlong = textWidth * 1.35f + fontSize
        val stepAcross = fontSize * 3.4f
        val reach = Math.hypot(seenW.toDouble(), seenH.toDouble()).toFloat()
        val cos = Math.cos(seenAngle).toFloat()
        val sin = Math.sin(seenAngle).toFloat()
        val out = ArrayList<Stamp>()
        val rows = (reach / stepAcross).toInt() + 1
        val cols = (reach / stepAlong).toInt() + 1
        for (j in -rows..rows) {
            val stagger = if (j % 2 != 0) stepAlong / 2f else 0f
            for (i in -cols..cols) {
                val along = i * stepAlong + stagger
                val across = j * stepAcross
                // Seen coordinates have y pointing down, so an anticlockwise angle flips the sine term.
                val sx = cx + along * cos + across * sin
                val sy = cy - along * sin + across * cos
                if (sx < -textWidth || sx > seenW + textWidth || sy < -fontSize * 2 || sy > seenH + fontSize * 2) continue
                val (px, py) = toPage(sx, sy, width, height, rotation)
                out.add(Stamp(px, py, pageAngle))
            }
        }
        return out
    }
}

/**
 * Where a page number goes. Like [WatermarkGeometry], the spot is chosen on the page as it is *seen* (after /Rotate), so
 * "bottom centre" is the bottom edge the reader sees and the number reads upright, then mapped to stored coordinates.
 */
internal object PageNumberGeometry {
    /**
     * The start of the number's baseline in page coordinates, relative to the visible box's lower-left corner, and the
     * text angle (radians, anticlockwise). [width]/[height] are the stored visible box.
     */
    fun place(
        position: PageNumberPosition,
        textWidth: Float,
        fontSize: Float,
        margin: Float,
        width: Float,
        height: Float,
        rotation: Int
    ): WatermarkGeometry.Stamp {
        val (seenW, seenH) = WatermarkGeometry.seenSize(width, height, rotation)
        val seenX = when (position) {
            PageNumberPosition.BOTTOM_LEFT, PageNumberPosition.TOP_LEFT -> margin
            PageNumberPosition.BOTTOM_CENTER, PageNumberPosition.TOP_CENTER -> (seenW - textWidth) / 2f
            PageNumberPosition.BOTTOM_RIGHT, PageNumberPosition.TOP_RIGHT -> seenW - margin - textWidth
        }
        // Seen y points down; this is the baseline.
        val seenY = when (position) {
            PageNumberPosition.BOTTOM_LEFT, PageNumberPosition.BOTTOM_CENTER, PageNumberPosition.BOTTOM_RIGHT -> seenH - margin
            PageNumberPosition.TOP_LEFT, PageNumberPosition.TOP_CENTER, PageNumberPosition.TOP_RIGHT -> margin + fontSize
        }
        val (px, py) = WatermarkGeometry.toPage(seenX, seenY, width, height, rotation)
        return WatermarkGeometry.Stamp(px, py, Math.toRadians((((rotation % 360) + 360) % 360).toDouble()))
    }

    /**
     * How much the number and its margin grow or shrink with the page (F210): 11 pt with a half-inch margin suits A4
     * and Letter, but on a page made from a 3000-pixel photo (3000 pt wide) it was a speck, and on a receipt-sized
     * page "Page 10 of 120" ran off the edge. Scaled by the page's shorter side against A4's, within 0.5 to 5 times.
     */
    fun sizeScale(seenWidth: Float, seenHeight: Float): Float =
        (minOf(seenWidth, seenHeight) / A4_SHORT_SIDE_PT).coerceIn(0.5f, 5f)

    /** The font size that keeps a number [widthPerPoint] wide per point of font size inside [seenWidth] between its margins. */
    fun fittedFontSize(fontSize: Float, widthPerPoint: Float, margin: Float, seenWidth: Float): Float {
        val room = seenWidth - 2f * margin
        if (widthPerPoint <= 0f || room <= 0f) return fontSize
        return minOf(fontSize, room / widthPerPoint)
    }

    /**
     * The number and the total written on page [index] (0-based) of [pageCount] (A08). With the cover skipped and not
     * counted, the second page is "1 of N-1"; counted (the default, as before), it is "2 of N".
     */
    fun numberFor(index: Int, pageCount: Int, skipFirst: Boolean, countCover: Boolean): Pair<Int, Int> {
        val offset = if (skipFirst && !countCover) 1 else 0
        return (index + 1 - offset) to (pageCount - offset).coerceAtLeast(1)
    }

    /**
     * The text written for page [page] of [total] (both from 1). The "Page N of M" words come from [pageOf] (the app's
     * language, from its strings; #31), English when it is null. The PDF fonts have Latin letters only, so the engine
     * draws any other script as a picture (see PdfToolsEngine.addPageNumbers).
     */
    fun text(format: PageNumberFormat, page: Int, total: Int, pageOf: ((Int, Int) -> String)? = null): String = when (format) {
        PageNumberFormat.PAGE_N_OF_M -> pageOf?.invoke(page, total) ?: "Page $page of $total"
        PageNumberFormat.N_SLASH_M -> "$page / $total"
        PageNumberFormat.DASH -> "- $page -"
        PageNumberFormat.SIMPLE -> "$page"
    }

    private const val A4_SHORT_SIDE_PT = 595f
}

/**
 * Text that is sized for an A4 page (watermark, header and footer; page numbers since F210): grown or shrunk with the
 * page as seen, then kept inside it (A03, B08). A 60 pt watermark was a speck on a page made from a phone photo (3000 pt
 * wide) and "CONFIDENTIAL" at 120 pt ran off both sides of A4. One helper, so the screens' previews and the PDF agree.
 */
internal object PageTextSize {
    /** [basePt], chosen for A4, on a page seen [seenWidth] × [seenHeight] points (the page-number scale, 0.5 to 5 times). */
    fun scaled(basePt: Float, seenWidth: Float, seenHeight: Float): Float = basePt * PageNumberGeometry.sizeScale(seenWidth, seenHeight)

    /**
     * [size], or smaller, so that one line [widthPerPoint] wide per point of size (and about one size tall), turned
     * [angleDegrees], fits inside [share] of the page seen [seenWidth] × [seenHeight].
     */
    fun fitted(size: Float, widthPerPoint: Float, angleDegrees: Float, seenWidth: Float, seenHeight: Float, share: Float = 0.9f): Float {
        if (widthPerPoint <= 0f || seenWidth <= 0f || seenHeight <= 0f) return size
        val r = Math.toRadians(angleDegrees.toDouble())
        val c = Math.abs(Math.cos(r)).toFloat()
        val s = Math.abs(Math.sin(r)).toFloat()
        val perWidth = widthPerPoint * c + s
        val perHeight = widthPerPoint * s + c
        return minOf(size, share * seenWidth / perWidth, share * seenHeight / perHeight)
    }
}

enum class PageNumberPosition {
    BOTTOM_CENTER, BOTTOM_RIGHT, BOTTOM_LEFT, TOP_CENTER, TOP_RIGHT, TOP_LEFT
}

/**
 * The fonts page numbers can be written in. SANS, SERIF and MONO are the PDF standard fonts Helvetica (Arial's twin),
 * Times (Times New Roman's) and Courier, which every reader has; the others are carried by the app and embedded.
 * Its own list, not Edit PDF's, because [PageNumbersConfig] is public and Edit PDF's editor is not.
 */
enum class PageNumberFont { SANS, SERIF, MONO, ROBOTO, INTER, MONTSERRAT, GELASIO }

/** The matching font of Edit PDF's editor, which has the files and the on-screen look of each. */
internal val PageNumberFont.editorFamily: PdfTextEditor.Family
    get() = when (this) {
        PageNumberFont.SANS -> PdfTextEditor.Family.SANS
        PageNumberFont.SERIF -> PdfTextEditor.Family.SERIF
        PageNumberFont.MONO -> PdfTextEditor.Family.MONO
        PageNumberFont.ROBOTO -> PdfTextEditor.Family.ROBOTO
        PageNumberFont.INTER -> PdfTextEditor.Family.INTER
        PageNumberFont.MONTSERRAT -> PdfTextEditor.Family.MONTSERRAT
        PageNumberFont.GELASIO -> PdfTextEditor.Family.GELASIO
    }

enum class PageNumberFormat {
    PAGE_N_OF_M,
    N_SLASH_M,
    DASH,
    SIMPLE
}

data class PageNumbersConfig(
    val position: PageNumberPosition = PageNumberPosition.BOTTOM_CENTER,
    val format: PageNumberFormat = PageNumberFormat.PAGE_N_OF_M,
    val skipFirstPage: Boolean = false,
    /** With [skipFirstPage]: whether the cover still counts, so the second page is 2 (true) or 1 (false) (A08). */
    val countCover: Boolean = true,
    val marginPt: Float = 36f,
    /** On an A4 page; larger pages get it larger (see PageNumberGeometry.sizeScale). */
    val fontSizePt: Float = 11f,
    /** 0xAARRGGBB; the dark grey numbers always had by default. Transparency is ignored. */
    val colourArgb: Int = DEFAULT_PAGE_NUMBER_COLOUR,
    val font: PageNumberFont = PageNumberFont.SANS,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    /** Take out the page numbers the PDF already has before adding these (F295). */
    val replaceExisting: Boolean = false,
    /** Bates numbers (N11) in place of [format]: every numbered page gets the next number of the run. */
    val bates: BatesConfig? = null,
    /** Writes the "Page N of M" format in the app's language; the caller passes it in because the engine runs off the UI thread. Null is English. */
    val pageOf: ((Int, Int) -> String)? = null,
    /** What to do when the page already has text where the number goes (see [RoomMode]); the Top or Bottom positions only. */
    val roomMode: RoomMode = RoomMode.AUTO,
)

/**
 * Bates numbering (N11), the running stamp of legal papers: [prefix], the number from [start] with leading zeros to
 * [digits] places, then [suffix] ("ACME000001", "ACME000002", ...). The PDF standard fonts write Latin letters only,
 * so the prefix and suffix keep only the characters [clean] allows.
 */
data class BatesConfig(val prefix: String = "", val start: Int = 1, val digits: Int = 6, val suffix: String = "") {
    /** The stamp of the [index]th numbered page, from 0. */
    fun label(index: Int): String =
        clean(prefix) + (start.coerceAtLeast(0).toLong() + index).toString().padStart(digits.coerceIn(MIN_DIGITS, MAX_DIGITS), '0') + clean(suffix)

    companion object {
        const val MIN_DIGITS = 1
        const val MAX_DIGITS = 10
        const val MAX_AFFIX = 20

        /** Latin letters, digits, spaces and - _ . / # ( ): what every PDF reader's standard fonts can show. */
        fun clean(text: String): String =
            text.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in " -_./#()" }.take(MAX_AFFIX)
    }
}

const val DEFAULT_PAGE_NUMBER_COLOUR: Int = 0xFF333333.toInt()

/**
 * Merge reached file [index] (0-based), [uri], which needs a password to open: none was given for it, or
 * [wrongPassword] is true because the one given did not work. The Tools screen asks for it and merges again.
 * Anywhere else it reads as the usual "unlock it first" message.
 */
class MergePasswordNeededException(val index: Int, val uri: Uri, val wrongPassword: Boolean, cause: Throwable? = null) :
    UserFacingException(R.string.tools_err_password_protected, cause = cause)
