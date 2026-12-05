package com.example.scanpro.imaging

import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.UserFacingPluralException
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.util.formatBytes
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import androidx.annotation.StringRes
import com.example.scanpro.R

private const val ERR_SPLIT_CANCELLED = "Split operation cancelled"

data class PdfToolResult(
    val outputFile: File,
    val pageCount: Int,
    val originalSizeBytes: Long,
    val outputSizeBytes: Long,
    val message: String,
    /** True only for the compress tools: the result card then shows the saving ('80% smaller'). Other tools show just [message]. */
    val comparesSize: Boolean = false,
)

/**
 * How Merge orders the pages. By default each file follows the one before it. With [interleave] the files take turns,
 * one page each (front and back scans from a one-sided feeder: front 1, back 1, front 2, back 2, ...); a file that runs
 * out of pages first leaves the others' extra pages at the end. [reverseSecond] reads the second file last page first,
 * for backs scanned with the stack turned over.
 */
data class MergeOptions(val interleave: Boolean = false, val reverseSecond: Boolean = false) {
    companion object {
        /**
         * The merged order as (file index, page index) pairs for files of [pageCounts] pages. Pure, so it is unit-tested
         * without PDFs. [MergeOptions.reverseSecond] only applies with [MergeOptions.interleave].
         */
        fun pageOrder(pageCounts: List<Int>, options: MergeOptions): List<Pair<Int, Int>> {
            val sequences = pageCounts.mapIndexed { file, count ->
                val pages = (0 until count.coerceAtLeast(0)).map { file to it }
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
    val tiled: Boolean = false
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

    /** The text written for page [page] of [total] (both from 1). The words are the same in every language: the PDF font has Latin letters only. */
    fun text(format: PageNumberFormat, page: Int, total: Int): String = when (format) {
        PageNumberFormat.PAGE_N_OF_M -> "Page $page of $total"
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

object PdfToolsEngine {

    /**
     * Tells whether a PDF needs a password to open (PASSWORD_REQUIRED), opens freely but has editing or
     * copying restrictions (RESTRICTED_ONLY), or has no protection at all (NONE).
     */
    suspend fun inspectProtection(context: Context, inputUri: Uri): PdfProtection = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, inputUri, "inspect_${UUID.randomUUID()}.pdf")
        try {
            PdfSecurity.protection(tempFile)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Where tool results go: under cache/exports/, the only cache folder the FileProvider shares,
     * and which DocumentRepository clears of anything older than a day.
     */
    fun outputLocation(context: Context, name: String): File {
        val dir = File(context.cacheDir, "exports").also { it.mkdirs() }
        // A second run on the same file gets " (2)", not a silently replaced result.
        return uniqueFile(dir, name)
    }

    /** [name] in [dir], or "name (2).ext" and so on when a file of that name is already there. */
    fun uniqueFile(dir: File, name: String): File {
        val plain = File(dir, name)
        if (!plain.exists()) return plain
        val base = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var n = 2
        while (File(dir, "$base ($n)$extension").exists()) n++
        return File(dir, "$base ($n)$extension")
    }

    /**
     * True when [uri] can't be opened without its password. The system renderer answers in milliseconds for a file it
     * can open; anything else (a protected file, or a provider that gives no seekable file) is settled by PDFBox, whose
     * answer does not depend on the Android version. A file neither can read is left to the tool, which explains it.
     */
    suspend fun needsOpenPassword(context: Context, uri: Uri): Boolean = withContext(BackgroundWork.tools) {
        val opens = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { PdfRenderer(it).close(); true }
        }.getOrNull() == true
        !opens && runCatching { inspectProtection(context, uri) == PdfProtection.PASSWORD_REQUIRED }.getOrDefault(false)
    }

    /**
     * Writes [uri] without its protection to [destination], opened with [password]. False when the password is wrong;
     * nothing is left behind then.
     */
    suspend fun decryptCopy(context: Context, uri: Uri, password: String, destination: File): Boolean = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, uri, "open_in_${UUID.randomUUID()}.pdf")
        try {
            PdfSecurity.unlock(tempFile, destination, password)
            true
        } catch (wrong: InvalidPasswordException) {
            destination.delete()
            false
        } catch (error: Throwable) {
            destination.delete()
            throw error
        } finally {
            tempFile.delete()
        }
    }

    /** The picked file's own name without its extension, safe for a file name, or [fallback]. */
    fun sourceBaseName(context: Context, uri: Uri, fallback: String = "PDF"): String {
        val shown = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val base = shown.orEmpty().substringAfterLast('/').substringBeforeLast('.').trim()
        return com.example.scanpro.data.fileSafeName(base.ifBlank { fallback })
    }

    /**
     * Merges [inputUris] in order. A file that needs a password to open is opened with its entry in [passwords]; when
     * it has none, or that one is wrong, the merge stops with [MergePasswordNeededException] so the user can be asked.
     * The merged PDF itself has no password. [options] can interleave the files' pages instead (front and back scans).
     */
    suspend fun mergePdfs(
        context: Context,
        inputUris: List<Uri>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        passwords: Map<Uri, String> = emptyMap(),
        options: MergeOptions = MergeOptions()
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(inputUris.size >= 2, R.string.tools_err_merge_two)
        outputFile.parentFile?.mkdirs()

        val mergedDoc = PDDocument()
        // Pages added from a source document still read from it when the merged file is saved, so the
        // sources (and the files behind them) must stay open until after the save. Closing each one as
        // soon as its pages were copied is what produced "COSStream has been closed".
        val sources = mutableListOf<PDDocument>()
        val tempFiles = mutableListOf<File>()
        var totalPagesMerged = 0
        var originalSizeSum = 0L

        try {
            inputUris.forEachIndexed { index, uri ->
                if (!coroutineContext.isActive) throw InterruptedException("Merge operation cancelled")
                onProgress(index + 1, inputUris.size, AppStrings.get(R.string.tools_progress_merging, index + 1, inputUris.size))

                val tempFile = copyUriToTemp(context, uri, "merge_in_${UUID.randomUUID()}.pdf")
                tempFiles += tempFile
                originalSizeSum += tempFile.length()
                val password = passwords[uri]
                val doc = try {
                    openPdf(tempFile, password.orEmpty())
                } catch (locked: InvalidPasswordException) {
                    throw MergePasswordNeededException(index, uri, wrongPassword = password != null, cause = locked)
                } catch (error: IllegalArgumentException) {
                    throw UserFacingException(R.string.tools_err_file_reason, index + 1, error.message.orEmpty(), cause = error)
                } catch (error: Exception) {
                    throw UserFacingException(R.string.tools_err_file_unreadable, index + 1, cause = error)
                }
                sources += doc
            }
            // Every file is open before a page is added, so the files can also take turns (MergeOptions.interleave).
            for ((file, page) in MergeOptions.pageOrder(sources.map { it.numberOfPages }, options)) {
                mergedDoc.addImportedPage(sources[file].getPage(page))
                totalPagesMerged++
            }
            // Each file's bookmarks and form come along (R94); best effort, a damaged outline never stops a merge. Pages
            // are matched by identity, so a bookmark still finds its page when the files' pages are interleaved.
            sources.forEach { doc ->
                runCatching { PdfStructureCarry.appendOutline(mergedDoc, doc) }
                runCatching { PdfStructureCarry.appendForm(mergedDoc, doc) }
            }
            userRequire(totalPagesMerged > 0, R.string.tools_err_merge_no_pages)

            onProgress(inputUris.size, inputUris.size, AppStrings.get(R.string.tools_progress_saving_merged))
            outputFile.deleteIfFails { mergedDoc.save(outputFile) }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPagesMerged,
                originalSizeBytes = originalSizeSum,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_merged, totalPagesMerged, inputUris.size, totalPagesMerged)
            )
        } finally {
            runCatching { mergedDoc.close() }
            sources.forEach { runCatching { it.close() } }
            tempFiles.forEach { it.delete() }
        }
    }

    suspend fun splitPdf(
        context: Context,
        inputUri: Uri,
        mode: SplitMode,
        customRangesText: String = "",
        everyNPages: Int = 1,
        outputDir: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** The largest a part may be, for [SplitMode.BY_SIZE]. */
        maxPartBytes: Long = 0L
    ): List<File> = withContext(BackgroundWork.tools) {
        outputDir.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "split_in_${UUID.randomUUID()}.pdf")
        val outputFiles = mutableListOf<File>()
        val base = sourceBaseName(context, inputUri)

        try {
            loadPdf(tempFile).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)
                userRequire(totalPages > 1, R.string.tools_split_single_page_desc)

                when (mode) {
                    SplitMode.SINGLE_PAGES -> {
                        for (i in 0 until totalPages) {
                            if (!coroutineContext.isActive) throw InterruptedException(ERR_SPLIT_CANCELLED)
                            onProgress(i + 1, totalPages, AppStrings.get(R.string.tools_progress_splitting_page, i + 1, totalPages))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_page, base, (i + 1).toString().padStart(3, '0')) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            PDDocument().use { singleDoc ->
                                singleDoc.addImportedPage(doc.getPage(i))
                                // Bookmarks only: one form's fields are shared by every part, and each part's clean-up
                                // would trim them for the next.
                                runCatching { PdfStructureCarry.appendOutline(singleDoc, doc) }
                                singleDoc.dropLinksToMissingPages()
                                singleDoc.save(outFile)
                            }
                        }
                    }
                    SplitMode.EVERY_N_PAGES -> {
                        val chunkSize = everyNPages.coerceAtLeast(1)
                        var chunkIndex = 1
                        var pageIndex = 0
                        while (pageIndex < totalPages) {
                            if (!coroutineContext.isActive) throw InterruptedException(ERR_SPLIT_CANCELLED)
                            val end = (pageIndex + chunkSize).coerceAtMost(totalPages)
                            onProgress(chunkIndex, ((totalPages + chunkSize) - 1) / chunkSize, AppStrings.get(R.string.tools_progress_splitting_chunk, chunkIndex))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_part, base, chunkIndex, pageIndex + 1, end) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            PDDocument().use { chunkDoc ->
                                for (i in pageIndex until end) chunkDoc.addImportedPage(doc.getPage(i))
                                runCatching { PdfStructureCarry.appendOutline(chunkDoc, doc) }
                                chunkDoc.dropLinksToMissingPages()
                                chunkDoc.save(outFile)
                            }
                            chunkIndex++
                            pageIndex = end
                        }
                    }
                    SplitMode.BY_BOOKMARKS -> {
                        val parts = PdfSplitPlans.bookmarkParts(PdfBookmarkTools.read(doc).bookmarks, totalPages)
                        userRequire(parts.isNotEmpty(), R.string.tools_split_no_bookmarks)
                        val digits = parts.size.toString().length.coerceAtLeast(2)
                        parts.forEachIndexed { idx, part ->
                            if (!coroutineContext.isActive) throw InterruptedException("Split operation cancelled")
                            onProgress(idx + 1, parts.size, AppStrings.get(R.string.tools_progress_extracting_range, idx + 1, parts.size))
                            val title = part.title?.let { com.example.scanpro.data.fileSafeName(it).take(60).trim() }
                            val number = (idx + 1).toString().padStart(digits, '0')
                            val outFile = File(outputDir, if (title != null) "$base $number $title.pdf" else AppStrings.get(R.string.tools_split_name_chapter, base, number, part.pages.first, part.pages.last) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            writePart(doc, part.pages, outFile)
                        }
                    }
                    SplitMode.BY_SIZE -> {
                        userRequire(maxPartBytes > 0L, R.string.tools_split_enter_size)
                        val planned = PdfSplitPlans.planBySize(doc, maxPartBytes) { coroutineContext.isActive }
                        // The plan is an estimate: a part that still comes out too large is cut in two until it fits
                        // or holds a single page.
                        val pending = ArrayDeque(planned)
                        var written = 0
                        while (pending.isNotEmpty()) {
                            if (!coroutineContext.isActive) throw InterruptedException("Split operation cancelled")
                            val range = pending.removeFirst()
                            written++
                            onProgress(written, written + pending.size, AppStrings.get(R.string.tools_progress_splitting_chunk, written))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_part, base, written, range.first, range.last) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            writePart(doc, range, outFile)
                            if (outFile.length() > maxPartBytes && range.first < range.last) {
                                outFile.delete()
                                outputFiles.remove(outFile)
                                written--
                                val middle = (range.first + range.last) / 2
                                pending.addFirst((middle + 1)..range.last)
                                pending.addFirst(range.first..middle)
                            }
                        }
                    }
                    SplitMode.PAGE_RANGES -> {
                        val ranges = parsePageRanges(customRangesText, totalPages)
                        userRequire(ranges.isNotEmpty(), R.string.tools_err_no_ranges)
                        // Pages are shared with the source, and a part's link clean-up edits them in place (R104). A range
                        // that holds a page an earlier part already used is cut from a fresh load of the file instead.
                        val used = HashSet<Int>()
                        ranges.forEachIndexed { idx, range ->
                            if (!coroutineContext.isActive) throw InterruptedException(ERR_SPLIT_CANCELLED)
                            val overlaps = range.any { it in used }
                            used.addAll(range)
                            onProgress(idx + 1, ranges.size, AppStrings.get(R.string.tools_progress_extracting_range, idx + 1, ranges.size))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_range, base, idx + 1, range.first, range.last) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            val source = if (overlaps) loadPdf(tempFile) else doc
                            try {
                                PDDocument().use { rangeDoc ->
                                    for (pageNum in range) {
                                        if ((pageNum in 1..totalPages)) rangeDoc.addImportedPage(source.getPage(pageNum - 1))
                                    }
                                    runCatching { PdfStructureCarry.appendOutline(rangeDoc, source) }
                                    rangeDoc.dropLinksToMissingPages()
                                    rangeDoc.save(outFile)
                                }
                            } finally {
                                if (overlaps) runCatching { source.close() }
                            }
                        }
                    }
                }
            }
            return@withContext outputFiles
        } catch (error: Throwable) {
            // Failed or cancelled: no part of a half-finished split is left in the output folder.
            outputFiles.forEach { it.delete() }
            throw error
        } finally {
            tempFile.delete()
        }
    }

    /** Saves pages [pages] (from 1) of [doc] as [outFile], with the bookmarks that point into them. */
    private fun writePart(doc: PDDocument, pages: IntRange, outFile: File) {
        PDDocument().use { partDoc ->
            for (pageNum in pages) partDoc.addImportedPage(doc.getPage(pageNum - 1))
            runCatching { PdfStructureCarry.appendOutline(partDoc, doc) }
            partDoc.dropLinksToMissingPages()
            partDoc.save(outFile)
        }
    }

    suspend fun extractPages(
        context: Context,
        inputUri: Uri,
        selectedPageIndices: List<Int>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** Quarter turns chosen on the Extract screen, by 0-based page index (A01: "Rotate all" turned only the thumbnails). */
        rotations: Map<Int, Int> = emptyMap()
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(selectedPageIndices.isNotEmpty(), R.string.tools_err_extract_none)
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "extract_in_${UUID.randomUUID()}.pdf")

        try {
            val originalSize = tempFile.length()
            var added = 0
            PDDocument().use { extractedDoc -> loadPdf(tempFile).use { doc ->
                userRequire(doc.numberOfPages > 1, R.string.tools_extract_single_page_desc)
                selectedPageIndices.forEachIndexed { index, pageIdx ->
                    if (!coroutineContext.isActive) throw InterruptedException("Extract operation cancelled")
                    onProgress(index + 1, selectedPageIndices.size, AppStrings.get(R.string.tools_progress_extracting_page, index + 1, selectedPageIndices.size))
                    if (pageIdx in 0 until doc.numberOfPages) {
                        val page = doc.getPage(pageIdx)
                        val turn = rotations[pageIdx] ?: 0
                        if (turn != 0) page.rotation = Math.floorMod(page.rotation + turn, 360)
                        extractedDoc.addImportedPage(page)
                        added++
                    }
                }
                // Pages chosen from a different file (or one that changed) must not produce an empty PDF.
                userRequire(added > 0, R.string.tools_err_extract_none)
                runCatching { PdfStructureCarry.appendOutline(extractedDoc, doc) }
                runCatching { PdfStructureCarry.appendForm(extractedDoc, doc) }
                extractedDoc.dropLinksToMissingPages()
                outputFile.deleteIfFails { extractedDoc.save(outputFile) }
            } }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = added,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_extracted, added, added)
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun rotatePages(
        context: Context,
        inputUri: Uri,
        rotationsMap: Map<Int, Int>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "rotate_in_${UUID.randomUUID()}.pdf")

        try {
            val originalSize = tempFile.length()
            var totalPages = 0
            loadPdf(tempFile).use { doc ->
                totalPages = doc.numberOfPages
                for (i in 0 until totalPages) {
                    if (!coroutineContext.isActive) throw InterruptedException("Rotation operation cancelled")
                    onProgress(i + 1, totalPages, AppStrings.get(R.string.tools_progress_rotating, i + 1, totalPages))
                    val addDegrees = rotationsMap[i] ?: 0
                    if (addDegrees != 0) {
                        val page = doc.getPage(i)
                        page.rotation = Math.floorMod(page.rotation + addDegrees, 360)
                    }
                }
                outputFile.deleteIfFails { doc.save(outputFile) }
            }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.get(R.string.tools_result_rotated)
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun organizePages(
        context: Context,
        inputUri: Uri,
        pageSpecs: List<PageSpec>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(pageSpecs.isNotEmpty(), R.string.tools_err_keep_one_page)
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "organize_in_${UUID.randomUUID()}.pdf")

        try {
            val originalSize = tempFile.length()
            var added = 0
            PDDocument().use { newDoc -> loadPdf(tempFile).use { doc ->
                userRequire(doc.numberOfPages > 1, R.string.tools_organize_single_page_desc)
                pageSpecs.forEachIndexed { index, spec ->
                    if (!coroutineContext.isActive) throw InterruptedException("Organize operation cancelled")
                    onProgress(index + 1, pageSpecs.size, AppStrings.get(R.string.tools_progress_processing_page, index + 1, pageSpecs.size))
                    if (spec.originalIndex in 0 until doc.numberOfPages) {
                        val page = doc.getPage(spec.originalIndex)
                        if (spec.rotationDegrees != 0) {
                            page.rotation = Math.floorMod(page.rotation + spec.rotationDegrees, 360)
                        }
                        newDoc.addImportedPage(page)
                        added++
                    }
                }
                userRequire(added > 0, R.string.tools_err_keep_one_page)
                runCatching { PdfStructureCarry.appendOutline(newDoc, doc) }
                runCatching { PdfStructureCarry.appendForm(newDoc, doc) }
                newDoc.dropLinksToMissingPages()
                outputFile.deleteIfFails { newDoc.save(outputFile) }
            } }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = added,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_organized, added, added)
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun imagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        pageSize: PdfPageSize = PdfPageSize.AUTO,
        quality: PdfQuality = PdfQuality.BALANCED,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** The white border around each picture, in points. */
        margin: Float = PdfExporter.MARGIN
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(imageUris.isNotEmpty(), R.string.tools_err_no_images)
        outputFile.parentFile?.mkdirs()

        val tempDir = File(context.cacheDir, "img2pdf_${UUID.randomUUID()}").apply { mkdirs() }
        val pages = mutableListOf<ScanPage>()
        var originalSize = 0L

        try {
            imageUris.forEachIndexed { index, uri ->
                if (!coroutineContext.isActive) throw InterruptedException("Images to PDF operation cancelled")
                onProgress(index + 1, imageUris.size, AppStrings.get(R.string.tools_progress_loading_image, index + 1, imageUris.size))
                // If the URI is already a local file (e.g. from the ordering staging folder), use it directly
                // to avoid duplicating hundreds of megabytes of image bytes on disk.
                val localFile = if (uri.scheme == "file") uri.path?.let(::File)?.takeIf { it.exists() && it.isFile } else null
                val imgFile = localFile ?: File(tempDir, "img_$index").also { target ->
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).buffered(COPY_BUFFER).use { output -> input.copyTo(output, COPY_BUFFER) }
                    } ?: userError(R.string.tools_err_image_unreadable, index + 1)
                }
                // Only the header is read here: a file that is not a picture is named before any page is drawn.
                ImageProcessor.imageAspect(imgFile.absolutePath) ?: userError(R.string.tools_err_image_undecodable, index + 1)
                originalSize += imgFile.length()

                pages.add(
                    ScanPage(
                        id = "img2pdf-$index",
                        documentId = "img2pdf",
                        position = index,
                        sourcePath = imgFile.absolutePath,
                        imagePath = imgFile.absolutePath
                    )
                )
            }

            val creating = AppStrings.get(R.string.tools_progress_creating_pdf)
            var current = 0
            PdfExporter.export(
                pages = pages,
                destination = outputFile,
                quality = quality,
                pageSize = pageSize,
                searchable = false,
                pageNumbers = false,
                // Only the header was checked above: a picture whose pixels can't be read is still named as a picture.
                decode = { path, max -> PdfExporter.decodePicture(path, max) ?: userError(R.string.tools_err_image_undecodable, current) },
                beforePage = { number, total ->
                    current = number
                    // Decoding is the slow part, so Cancel is honoured between pages here too.
                    if (!coroutineContext.isActive) throw InterruptedException("Images to PDF operation cancelled")
                    onProgress(number, total, creating)
                },
                margin = margin
            )

            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = imageUris.size,
                // What the user picked, not a copy made along the way.
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_images_to_pdf, imageUris.size, imageUris.size)
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    suspend fun pdfToImages(
        context: Context,
        inputUri: Uri,
        format: ImageExportFormat = ImageExportFormat.JPEG,
        outputDir: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** 1-based pages to export; null for every page. */
        pages: List<Int>? = null,
        /** Render scale over the PDF's 72 dpi: 2 is about 150 dpi, 2.5 is sharp on screen, 4 is print quality. */
        scale: Float = 2.5f
    ): List<File> = withContext(BackgroundWork.tools) {
        outputDir.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "pdf2img_in_${UUID.randomUUID()}.pdf")
        val imageFiles = mutableListOf<File>()
        val base = sourceBaseName(context, inputUri)
        // Pages of one PDF are mostly the same size: one bitmap is drawn over again instead of a new one per page.
        var bitmap: Bitmap? = null

        try {
            // Android's own renderer goes first: it draws files PDFBox cannot parse at all (Repair's last resort depends
            // on that). PDFBox is asked only when the renderer refuses, to tell a password from a broken file; asking it
            // first meant parsing every PDF twice.
            try {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    openRenderer(pfd, tempFile).use { renderer ->
                        val totalPages = renderer.pageCount
                        val chosen = PdfToImagesMath.chosenPages(pages, totalPages)
                        userRequire(chosen.isNotEmpty(), R.string.tools_err_pages_missing)
                        chosen.forEachIndexed { step, pageNumber ->
                            val i = pageNumber - 1
                            if (!coroutineContext.isActive) throw InterruptedException("PDF to images operation cancelled")
                            onProgress(step + 1, chosen.size, AppStrings.get(R.string.tools_progress_exporting_page, pageNumber, format.extension.uppercase()))

                            renderer.openPage(i).use { page ->
                                // Capped so a poster-sized page can't run out of memory; the tool page shows the same sizes.
                                val (width, height) = PdfToImagesMath.pixelSize(page.width, page.height, scale)
                                val canvas = bitmap?.takeIf { it.width == width && it.height == height }
                                    ?: createBitmap(width, height).also { bitmap?.recycle(); bitmap = it }
                                // PdfRenderer draws onto what is there: transparent pixels turn black in a JPEG, and a
                                // reused bitmap still holds the previous page.
                                canvas.eraseColor(Color.WHITE)
                                page.render(canvas, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val imgFile = File(outputDir, PdfToImagesMath.fileName(base, i + 1, totalPages, format.extension))
                                imageFiles.add(imgFile) // listed before it is written, so a failed run removes it too
                                FileOutputStream(imgFile).buffered().use { out ->
                                    if (format == ImageExportFormat.JPEG) {
                                        canvas.compress(Bitmap.CompressFormat.JPEG, PdfToImagesMath.JPEG_QUALITY, out)
                                    } else if (format == ImageExportFormat.PNG) {
                                        canvas.compress(Bitmap.CompressFormat.PNG, 100, out)
                                    } else {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                            canvas.compress(Bitmap.CompressFormat.WEBP_LOSSY, PdfToImagesMath.WEBP_QUALITY, out)
                                        } else {
                                            @Suppress("DEPRECATION")
                                            canvas.compress(Bitmap.CompressFormat.WEBP, PdfToImagesMath.WEBP_QUALITY, out)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (securityEx: SecurityException) {
                userError(R.string.tools_err_password_protected, cause = securityEx)
            }
            return@withContext imageFiles
        } catch (error: Throwable) {
            imageFiles.forEach { it.delete() }
            throw error
        } finally {
            bitmap?.recycle()
            tempFile.delete()
        }
    }

    suspend fun protectPdf(
        context: Context,
        inputUri: Uri,
        password: String,
        outputFile: File
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, inputUri, "protect_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            if (PdfSecurity.protection(tempFile) == PdfProtection.PASSWORD_REQUIRED) {
                userError(R.string.tools_err_already_protected)
            }
            // The page count comes back from the write itself: reopening and parsing the finished file just to count
            // its pages used to cost a second full read of a large PDF (F172).
            val pageCount = outputFile.deleteIfFails { PdfSecurity.protect(tempFile, outputFile, password) }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = pageCount,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.get(R.string.tools_result_protected)
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun unlockPdf(
        context: Context,
        inputUri: Uri,
        password: String,
        outputFile: File
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, inputUri, "unlock_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            val before = PdfSecurity.protection(tempFile)
            val pageCount = outputFile.deleteIfFails { PdfSecurity.unlock(tempFile, outputFile, password) }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = pageCount,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = if (before == PdfProtection.PASSWORD_REQUIRED) AppStrings.get(R.string.tools_result_password_removed)
                else AppStrings.get(R.string.tools_result_restrictions_removed)
            )
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Adds a page taken from another document. Resources, page size, crop box and rotation may be
     * inherited from the source's page tree, which does not travel with the page, so they are copied
     * onto the page itself first. Without this such pages come out blank or the wrong size.
     */
    internal fun PDDocument.addImportedPage(page: PDPage) {
        page.resources = page.resources
        page.mediaBox = page.mediaBox
        page.cropBox = page.cropBox
        page.rotation = page.rotation
        addPage(page)
    }

    /**
     * Pages are added to a new document as they are, links and all. A link (or a form widget's /P) on a kept page that
     * points at a page left out pulled that page, and through its /Parent the whole source page tree, into the output:
     * a one-page Split or Extract came out nearly as large as the original. Such references are cut, as PDFBox's own
     * Splitter does; links between pages that are both kept still work.
     */
    internal fun PDDocument.dropLinksToMissingPages() {
        val kept = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<com.tom_roush.pdfbox.cos.COSBase, Boolean>())
        pages.forEach { kept.add(it.cosObject) }
        pages.forEach { page ->
            val annotations = runCatching { page.annotations }.getOrNull() ?: return@forEach
            annotations.forEach { annotation ->
                if (annotation is com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink) {
                    val destination = runCatching { annotation.destination }.getOrNull()
                        ?: (runCatching { annotation.action }.getOrNull() as? com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo)
                            ?.let { runCatching { it.destination }.getOrNull() }
                    if (destination is com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination) {
                        val target = destination.cosObject.getObject(0)
                        if (target is com.tom_roush.pdfbox.cos.COSDictionary && target !in kept) destination.setPage(null)
                    }
                }
                val owner = annotation.cosObject.getDictionaryObject(com.tom_roush.pdfbox.cos.COSName.P)
                if (owner != null && owner !in kept) annotation.cosObject.removeItem(com.tom_roush.pdfbox.cos.COSName.P)
            }
        }
        sweepForeignPages(kept)
    }

    /**
     * Cuts every other way a left-out page stays reachable (F290). A form widget's /Parent field lists the widgets on
     * every other page, each with its /P page and that page's /Parent tree, so a one-page Split of a form came out with
     * every page in it; bookmarks, named destinations and /OpenAction kept removed pages in a Remove pages result.
     * Walking everything reachable from the trailer: a page not in [kept] is cut (a destination's page slot is set to
     * null, as above), an annotation that belongs to such a page is dropped, and a widget's field is cut when the
     * output has no form (a new document from Split, Extract or Organise) so its appearance is what shows.
     */
    private fun PDDocument.sweepForeignPages(kept: Set<com.tom_roush.pdfbox.cos.COSBase>) {
        val n = com.tom_roush.pdfbox.cos.COSName.P
        val noForm = documentCatalog.cosObject.getDictionaryObject(com.tom_roush.pdfbox.cos.COSName.ACRO_FORM) == null
        fun deref(v: com.tom_roush.pdfbox.cos.COSBase?) = if (v is com.tom_roush.pdfbox.cos.COSObject) v.getObject() else v
        fun foreignPage(v: com.tom_roush.pdfbox.cos.COSBase?) =
            v is com.tom_roush.pdfbox.cos.COSDictionary && v.getCOSName(com.tom_roush.pdfbox.cos.COSName.TYPE) == com.tom_roush.pdfbox.cos.COSName.PAGE && v !in kept
        fun foreign(v: com.tom_roush.pdfbox.cos.COSBase?) =
            foreignPage(v) || (v is com.tom_roush.pdfbox.cos.COSDictionary && v.containsKey(com.tom_roush.pdfbox.cos.COSName.SUBTYPE) && foreignPage(deref(v.getItem(n))))
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<com.tom_roush.pdfbox.cos.COSBase, Boolean>())
        val stack = ArrayDeque<com.tom_roush.pdfbox.cos.COSBase>()
        stack.addLast(document.trailer)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (!seen.add(node)) continue
            when (node) {
                is com.tom_roush.pdfbox.cos.COSDictionary -> {
                    val widget = node.getCOSName(com.tom_roush.pdfbox.cos.COSName.SUBTYPE)?.name == "Widget"
                    for (key in ArrayList(node.keySet())) {
                        val value = deref(node.getItem(key)) ?: continue
                        when {
                            foreign(value) -> node.removeItem(key)
                            widget && noForm && key == com.tom_roush.pdfbox.cos.COSName.PARENT -> node.removeItem(key)
                            value is com.tom_roush.pdfbox.cos.COSDictionary || value is com.tom_roush.pdfbox.cos.COSArray -> stack.addLast(value)
                        }
                    }
                }
                is com.tom_roush.pdfbox.cos.COSArray -> for (k in node.size() - 1 downTo 0) {
                    val value = deref(node.get(k)) ?: continue
                    when {
                        // A destination is [page /XYZ ...]: its page slot is emptied, not removed, so it stays well formed.
                        foreignPage(value) && k == 0 -> node.set(0, com.tom_roush.pdfbox.cos.COSNull.NULL)
                        foreign(value) -> node.remove(k)
                        value is com.tom_roush.pdfbox.cos.COSDictionary || value is com.tom_roush.pdfbox.cos.COSArray -> stack.addLast(value)
                    }
                }
                else -> Unit
            }
        }
    }

    /** One file is returned as it is; several are bundled into a single zip so they can be shared together. */
    suspend fun bundleOutputs(context: Context, files: List<File>, name: String): File = withContext(BackgroundWork.tools) {
        if (files.size == 1) {
            val single = files.first()
            val exportsDir = outputLocation(context, single.name).parentFile
            if (exportsDir != null && single.parentFile != exportsDir) {
                val moved = outputLocation(context, single.name)
                if (single.renameTo(moved)) {
                    single.parentFile?.delete()
                    return@withContext moved
                }
                single.copyTo(moved, overwrite = true)
                single.delete()
                single.parentFile?.delete()
                return@withContext moved
            }
            return@withContext single
        }
        val zip = outputLocation(context, "$name.zip")
        // Cancelled or failed while zipping: no half-written zip is left in the output folder (F290).
        zip.deleteIfFails { ZipOutputStream(FileOutputStream(zip).buffered()).use { out ->
            // JPEG, PNG, WebP and PDF are compressed already: deflating them again cost time at the very end of a
            // long run (the progress sat at 100%) and saved almost nothing.
            out.setLevel(java.util.zip.Deflater.NO_COMPRESSION)
            files.forEach { file ->
                currentCoroutineContext().ensureActive()
                out.putNextEntry(ZipEntry(file.name))
                file.inputStream().buffered(COPY_BUFFER).use { it.copyTo(out, COPY_BUFFER) }
                out.closeEntry()
            }
        } }
        // The zip is the result; keeping the loose pages beside it would use the space twice.
        files.forEach { it.delete() }
        files.firstOrNull()?.parentFile?.takeIf { it != zip.parentFile }?.delete()
        zip
    }

    /** Opens a PDF, turning "wrong password" on a protected file into a message that says what to do. */
    internal fun loadPdf(file: File): PDDocument = try {
        openPdf(file)
    } catch (error: InvalidPasswordException) {
        throw UserFacingException(R.string.tools_err_password_protected, cause = error)
    }

    /**
     * Applies a text watermark across selected pages of a PDF document with custom angle, colour, opacity and size.
     */
    suspend fun watermarkPdf(
        context: Context,
        inputUri: Uri,
        config: WatermarkConfig,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(config.text.isNotBlank(), R.string.tools_err_watermark)
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "wm_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            // use {}: a failure part-way (cancel, a glyph the font lacks) must still close the document.
            val (totalPages, watermarkedCount) = openPdf(tempFile, password).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)

                val targetRanges = if (config.pageRange.isBlank()) listOf(1..totalPages)
                else parsePageRanges(config.pageRange, totalPages)
                val targetPages = targetRanges.flatMap { it.toList() }.map { it - 1 }.toSet()

                val font = PDType1Font.HELVETICA_BOLD
                // The size chosen for A4; each page gets it grown or shrunk to its own size (B08).
                val baseSize = config.fontSizePt.coerceIn(12f, 120f)
                // Helvetica writes Latin text only; anything else (an Indian script, emoji) is drawn as a picture (F139),
                // made once per size used, so a large page gets a sharp picture rather than a stretched one.
                val picturesNeeded = !PdfTextImage.canEncode(font, config.text)
                val pictures = HashMap<Int, PdfTextImage.Stamp>()
                fun pictureAt(size: Float) = pictures.getOrPut(size.roundToInt().coerceAtLeast(1)) {
                    PdfTextImage.create(doc, config.text, size.roundToInt().coerceAtLeast(1).toFloat(), (config.colorRgb and 0xFFFFFF) or (0xFF shl 24))
                }
                val widthPerPoint = if (picturesNeeded) pictureAt(baseSize).width / baseSize.roundToInt().coerceAtLeast(1)
                else font.getStringWidth(config.text) / 1000f
                val alpha = (config.opacityPercent.coerceIn(5, 100) / 100f)
                val r = Color.red(config.colorRgb) / 255f
                val g = Color.green(config.colorRgb) / 255f
                val b = Color.blue(config.colorRgb) / 255f

                val gState = PDExtendedGraphicsState().apply {
                    nonStrokingAlphaConstant = alpha
                }

                var watermarkedCount = 0
                val label = AppStrings.get(R.string.tools_progress_watermarking)
                for (i in 0 until totalPages) {
                    if (!coroutineContext.isActive) throw InterruptedException("Watermark cancelled")
                    onProgress(i + 1, totalPages, label)

                    if (i in targetPages) {
                        val page = doc.getPage(i)
                        val rotation = page.rotation
                        // The visible box (crop box) is what the reader sees; it need not start at 0,0 on scanned PDFs.
                        val visible = page.cropBox
                        val (seenW, seenH) = WatermarkGeometry.seenSize(visible.width, visible.height, rotation)
                        // Grown with the page, and a single mark kept on it; a tiled mark runs over the edges by design.
                        val grown = PageTextSize.scaled(baseSize, seenW, seenH)
                        val fontSize = if (config.tiled) grown else PageTextSize.fitted(grown, widthPerPoint, config.effectiveAngle, seenW, seenH)
                        val pictureStamp = if (picturesNeeded) pictureAt(fontSize) else null
                        val textWidth = pictureStamp?.width ?: (widthPerPoint * fontSize)
                        val stamps = WatermarkGeometry.stamps(config, textWidth, fontSize, visible.width, visible.height, rotation)
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            // Labelled as a watermark (F295), so Remove watermark can take it out exactly later.
                            with(PdfStampTools) { cs.beginStamp(watermark = true) }
                            cs.saveGraphicsState()
                            cs.setGraphicsStateParameters(gState)
                            cs.setNonStrokingColor(r, g, b)
                            stamps.forEach { stamp ->
                                if (pictureStamp != null) {
                                    // Opacity comes from the graphics state, which applies to pictures as it does to text.
                                    cs.drawImage(
                                        pictureStamp.image,
                                        PdfTextImage.placement(pictureStamp, visible.lowerLeftX + stamp.x, visible.lowerLeftY + stamp.y, stamp.angleRad)
                                    )
                                    return@forEach
                                }
                                val cos = Math.cos(stamp.angleRad).toFloat()
                                val sin = Math.sin(stamp.angleRad).toFloat()
                                // Half the cap height of Helvetica, so the text is centred on the point rather than sitting on it.
                                val halfCap = fontSize * 0.36f
                                val tx = visible.lowerLeftX + stamp.x - (textWidth / 2f * cos) + (halfCap * sin)
                                val ty = visible.lowerLeftY + stamp.y - (textWidth / 2f * sin) - (halfCap * cos)
                                cs.beginText()
                                cs.setFont(font, fontSize)
                                cs.setTextMatrix(Matrix(cos, sin, -sin, cos, tx, ty))
                                cs.showText(config.text)
                                cs.endText()
                            }
                            cs.restoreGraphicsState()
                            cs.endMarkedContent()
                        }
                        watermarkedCount++
                    }
                }

                outputFile.deleteIfFails { doc.save(outputFile) }
                totalPages to watermarkedCount
            }

            val outputSize = outputFile.length()
            val msg = AppStrings.plural(R.plurals.tools_watermark_success, watermarkedCount, watermarkedCount)
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputSize,
                message = msg
            )
        } finally {
            tempFile.delete()
        }
    }

    /** Smallest and largest page-number size offered (points, on an A4 page). */
    const val MIN_PAGE_NUMBER_PT = 6f
    const val MAX_PAGE_NUMBER_PT = 36f
    /** The underline sits this far below the baseline and is this thick, as fractions of the font size. */
    internal const val UNDERLINE_DROP = 0.14f
    internal const val UNDERLINE_THICKNESS = 0.06f

    /**
     * The font page numbers are written in (F242): a standard PDF font for Sans (Helvetica), Serif (Times) and Mono
     * (Courier), or one the app carries, embedded (only the letters used). Helvetica if a carried font cannot be read.
     */
    private fun pageNumberFont(context: Context, doc: PDDocument, config: PageNumbersConfig): com.tom_roush.pdfbox.pdmodel.font.PDFont {
        val b = config.bold
        val i = config.italic
        fun standard(regular: PDType1Font, bold: PDType1Font, italic: PDType1Font, boldItalic: PDType1Font) =
            if (b && i) boldItalic else if (b) bold else if (i) italic else regular
        val helvetica = standard(PDType1Font.HELVETICA, PDType1Font.HELVETICA_BOLD, PDType1Font.HELVETICA_OBLIQUE, PDType1Font.HELVETICA_BOLD_OBLIQUE)
        return when (config.font) {
            PageNumberFont.SERIF -> standard(PDType1Font.TIMES_ROMAN, PDType1Font.TIMES_BOLD, PDType1Font.TIMES_ITALIC, PDType1Font.TIMES_BOLD_ITALIC)
            PageNumberFont.MONO -> standard(PDType1Font.COURIER, PDType1Font.COURIER_BOLD, PDType1Font.COURIER_OBLIQUE, PDType1Font.COURIER_BOLD_OBLIQUE)
            PageNumberFont.SANS -> helvetica
            else -> runCatching { CarriedFonts(context).load(doc, config.font.editorFamily, b, i) }.getOrNull() ?: helvetica
        }
    }

    /**
     * Adds page numbers to pages of a PDF document with position and formatting controls.
     */
    suspend fun addPageNumbers(
        context: Context,
        inputUri: Uri,
        config: PageNumbersConfig,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "num_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            val (totalPages, numberedCount) = openPdf(tempFile, password).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)

                // Numbers already on the pages go first when the user chose to replace them (F295).
                if (config.replaceExisting) {
                    PdfStampTools.scanPageNumbers(doc)?.let { PdfStampTools.removePageNumbers(doc, it) }
                }
                val font = pageNumberFont(context, doc, config)
                val baseFontSize = config.fontSizePt.coerceIn(MIN_PAGE_NUMBER_PT, MAX_PAGE_NUMBER_PT)
                val red = ((config.colourArgb shr 16) and 0xFF) / 255f
                val green = ((config.colourArgb shr 8) and 0xFF) / 255f
                val blue = (config.colourArgb and 0xFF) / 255f
                val baseMargin = config.marginPt.coerceIn(12f, 100f)

                var numberedCount = 0
                val label = AppStrings.get(R.string.tools_progress_page_numbers)

                for (i in 0 until totalPages) {
                    if (!coroutineContext.isActive) throw InterruptedException("Page numbers cancelled")
                    onProgress(i + 1, totalPages, label)

                    if (config.skipFirstPage && i == 0) continue

                    val page = doc.getPage(i)
                    // The visible box: it need not start at 0,0 and can be smaller than the media box on cropped PDFs.
                    val box = page.cropBox

                    val (pageNum, shownTotal) = PageNumberGeometry.numberFor(i, totalPages, config.skipFirstPage, config.countCover)
                    val text = config.bates?.label(numberedCount) ?: PageNumberGeometry.text(config.format, pageNum, shownTotal)

                    // Sized to the page as seen (F210), and never wider than the page between its margins.
                    val (seenW, seenH) = WatermarkGeometry.seenSize(box.width, box.height, page.rotation)
                    val grow = PageNumberGeometry.sizeScale(seenW, seenH)
                    val margin = baseMargin * grow
                    val widthPerPoint = font.getStringWidth(text) / 1000f
                    val fontSize = PageNumberGeometry.fittedFontSize(baseFontSize * grow, widthPerPoint, margin, seenW)
                    val textWidth = widthPerPoint * fontSize

                    // Placed on the page as seen, so a page turned with /Rotate gets an upright number on the edge the reader sees.
                    val spot = PageNumberGeometry.place(config.position, textWidth, fontSize, margin, box.width, box.height, page.rotation)
                    val cos = Math.cos(spot.angleRad).toFloat()
                    val sin = Math.sin(spot.angleRad).toFloat()

                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        // Labelled as a page number (F295), so a later run can find and replace it exactly.
                        with(PdfStampTools) { cs.beginStamp(watermark = false) }
                        // Drawn in a frame turned and moved to the number's spot, so the underline turns with it.
                        cs.saveGraphicsState()
                        cs.transform(Matrix(cos, sin, -sin, cos, box.lowerLeftX + spot.x, box.lowerLeftY + spot.y))
                        cs.setNonStrokingColor(red, green, blue)
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.newLineAtOffset(0f, 0f)
                        cs.showText(text)
                        cs.endText()
                        if (config.underline) {
                            val y = -fontSize * UNDERLINE_DROP
                            cs.setStrokingColor(red, green, blue)
                            cs.setLineWidth(fontSize * UNDERLINE_THICKNESS)
                            cs.moveTo(0f, y)
                            cs.lineTo(textWidth, y)
                            cs.stroke()
                        }
                        cs.restoreGraphicsState()
                        cs.endMarkedContent()
                    }
                    numberedCount++
                }

                outputFile.deleteIfFails { doc.save(outputFile) }
                totalPages to numberedCount
            }

            val outputSize = outputFile.length()
            val bates = config.bates
            val msg = if (bates != null && numberedCount > 0) AppStrings.get(R.string.pn_bates_success, bates.label(0), bates.label(numberedCount - 1))
            else AppStrings.plural(R.plurals.tools_page_numbers_success, numberedCount, numberedCount)
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputSize,
                message = msg
            )
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Extracts all selectable text from a PDF document into a UTF-8 text file.
     */
    suspend fun extractText(
        context: Context,
        inputUri: Uri,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "txt_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            onProgress(1, 2, AppStrings.get(R.string.tools_progress_extracting_text))

            val (totalPages, text, wordCount) = openPdf(tempFile, password).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)

                val stripper = PDFTextStripper()
                val text = stripper.getText(doc).trim()
                val wordCount = if (text.isBlank()) 0 else text.split("\\s+".toRegex()).count { it.isNotBlank() }
                Triple(totalPages, text, wordCount)
            }
            outputFile.deleteIfFails { outputFile.writeText(text, Charsets.UTF_8) }
            val outputSize = outputFile.length()

            onProgress(2, 2, AppStrings.get(R.string.tools_progress_extracting_text))
            val msg = if (wordCount > 0) {
                AppStrings.plural(R.plurals.tools_pdf2text_success, totalPages, AppStrings.plural(R.plurals.tools_pdf2text_words, wordCount, wordCount), totalPages, formatBytes(context, outputSize))
            } else {
                AppStrings.get(R.string.tools_pdf2text_empty_warning)
            }

            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputSize,
                message = msg
            )
        } finally {
            tempFile.delete()
        }
    }

    /** Opens a PDF with [password] ("" when there is none); a missing or wrong one throws [InvalidPasswordException]. */
    internal fun openPdf(file: File, password: String = ""): PDDocument =
        // Streams go to a scratch file rather than the heap, so a 200-page scan doesn't take 200 pages of memory.
        // The scratch file is capped (F215): a small file built to inflate without end (a "decompression bomb") now
        // fails with an error at the cap instead of filling the phone's storage.
        PDDocument.load(file, password, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly(scratchLimit(file.length()))).editable()

    /**
     * The most scratch storage a PDF of [fileBytes] may use while a tool works on it: eight times its own size, and
     * never less than [MIN_SCRATCH_BYTES], so an honest file (even a small one of tightly packed scans) is never
     * refused.
     */
    internal fun scratchLimit(fileBytes: Long): Long = maxOf(MIN_SCRATCH_BYTES, fileBytes.coerceAtLeast(0L) * 8L)

    internal const val MIN_SCRATCH_BYTES = 1024L * 1024L * 1024L

    /**
     * A PDF that opens without a password can still carry an owner-password encryption dictionary (print or copy
     * restrictions). PDFBox refuses to save such a document as it is, so every tool that edits one in place
     * (rotate, fill form, make searchable, compress) would fail at the very end. Dropping the dictionary writes
     * the file unrestricted, as the Unlock tool does.
     */
    internal fun PDDocument.editable(): PDDocument = apply { if (isEncrypted) isAllSecurityToBeRemoved = true }

    /**
     * Opens [pfd] in the system renderer. Its error for a protected file differs between Android versions (and it may
     * not open the file at all), so on any failure PDFBox tells a password from a broken file.
     */
    internal fun openRenderer(pfd: ParcelFileDescriptor, file: File): PdfRenderer = try {
        PdfRenderer(pfd)
    } catch (refused: Throwable) {
        if (runCatching { PdfSecurity.protection(file) }.getOrNull() == PdfProtection.PASSWORD_REQUIRED) {
            userError(R.string.tools_err_password_protected, cause = refused)
        }
        throw refused
    }

    /** Larger than the 8 KB default: picked PDFs are often tens of megabytes from a cloud provider. */
    private const val COPY_BUFFER = 64 * 1024

    /** Largest file a tool copies in to work on, so a huge (or endless) source can't fill the phone (code-scanning #5). */
    internal const val MAX_TOOL_INPUT_BYTES = 1L * 1024 * 1024 * 1024

    internal fun copyUriToTemp(context: Context, uri: Uri, fileName: String, maxBytes: Long = MAX_TOOL_INPUT_BYTES): File {
        val tempFile = File(context.cacheDir, fileName)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).buffered(COPY_BUFFER).use { output -> copyCapped(input, output, maxBytes) }
            } ?: userError(R.string.tools_err_unreadable_location)
        } catch (error: Throwable) {
            // A copy that failed half way must not leave part of the user's file behind in the cache.
            tempFile.delete()
            throw error
        }
        return tempFile
    }

    /** Copies [input] to [output], stopping with the "too large" message once more than [maxBytes] have been read. */
    internal fun copyCapped(input: java.io.InputStream, output: java.io.OutputStream, maxBytes: Long) {
        val buffer = ByteArray(COPY_BUFFER)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) userError(R.string.err_file_too_large_to_open, (maxBytes / (1024 * 1024)).toInt())
            output.write(buffer, 0, n)
        }
    }

    private fun parsePageRanges(rangeStr: String, maxPages: Int): List<IntRange> =
        PageRanges.parse(rangeStr, maxPages).getOrElse {
            // PageRanges explains what is wrong in the user's language; anything else gets the general message.
            if (it is UserFacingException || it is UserFacingPluralException) throw it
            userError(R.string.tools_err_invalid_ranges, cause = it)
        }
}
