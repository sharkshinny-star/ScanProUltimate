package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import androidx.annotation.VisibleForTesting
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import com.example.scanpro.core.text.UserFacingException

/**
 * N-up (F173): two, four, six or nine pages drawn on each sheet, for reading drafts and slides on paper. Pages are imported as
 * form objects ([LayerUtility]), so text, vectors and images stay as they are, merely moved and scaled; nothing is
 * rasterised. Each page is placed as it is displayed (its /Rotate applied), scaled to fit its cell and centred, in
 * reading order (left to right, then down).
 */
object PdfNupTools {
    /** Sheet margin and the gap between cells, in points. */
    private const val MARGIN_PT = 18f
    private const val GUTTER_PT = 12f

    /** Pages per sheet the tool offers (F210: 6 and 9 added). */
    val PER_SHEET_CHOICES = listOf(2, 4, 6, 9)

    /** Any whole number from 1 to this can be typed as "Custom" (owner, 2026-12-18). */
    const val CUSTOM_MAX_PER_SHEET = 16

    /**
     * What the sheet holds: [perSheet] pages, laid out [columns] across and [rows] down, or (both null) the automatic
     * grid for [perSheet], whose longer side follows the paper. Build one with [automatic] or [of].
     */
    data class NupGrid(val perSheet: Int, val columns: Int? = null, val rows: Int? = null) {
        val isExplicit: Boolean get() = columns != null && rows != null

        companion object {
            /** The grid the old "pages per sheet" count has always meant. */
            fun automatic(perSheet: Int) = NupGrid(perSheet)

            /** [columns] across by [rows] down (for example 3 x 5), at most [MAX_SIDE] each and [CUSTOM_MAX_PER_SHEET] cells. */
            fun of(columns: Int, rows: Int) = NupGrid(columns * rows, columns, rows)

            /** Null unless [columns] x [rows] is a grid the tool can lay out. */
            fun ofOrNull(columns: Int?, rows: Int?): NupGrid? =
                if (columns == null || rows == null || columns !in 1..MAX_SIDE || rows !in 1..MAX_SIDE || columns * rows !in 1..CUSTOM_MAX_PER_SHEET) null
                else of(columns, rows)
        }
    }

    /** The most columns or rows a typed grid may have. */
    const val MAX_SIDE = 8

    /** Columns and rows of [grid] on a sheet [sheetWidth] by [sheetHeight]; an explicit grid is used as typed. */
    internal fun resolve(grid: NupGrid, sheetWidth: Float, sheetHeight: Float): Pair<Int, Int> =
        if (grid.isExplicit) grid.columns!! to grid.rows!! else grid(grid.perSheet, sheetWidth, sheetHeight)

    /**
     * The sheet for [grid]: the first page's paper, turned to the grid's shape. A typed grid with more columns than rows
     * gets landscape paper and one with more rows portrait (3 across, 5 down is portrait); a square one keeps the paper.
     */
    internal fun sheetSize(grid: NupGrid, firstWidth: Float, firstHeight: Float): Pair<Float, Float> {
        if (!grid.isExplicit) return sheetSize(grid.perSheet, firstWidth, firstHeight)
        val columns = grid.columns!!
        val rows = grid.rows!!
        val long = maxOf(firstWidth, firstHeight)
        val short = minOf(firstWidth, firstHeight)
        return when {
            columns > rows -> long to short
            columns < rows -> short to long
            else -> firstWidth to firstHeight
        }
    }

    /** Longer and shorter number of cells for [perSheet] cells: 2 -> 2 x 1, 6 -> 3 x 2, 9 -> 3 x 3, 12 -> 4 x 3. */
    internal fun squareish(perSheet: Int): Pair<Int, Int> {
        val longer = kotlin.math.ceil(kotlin.math.sqrt(perSheet.toDouble())).toInt().coerceAtLeast(1)
        return longer to ((perSheet + longer - 1) / longer)
    }

    /** A cell on the sheet: lower-left corner and size, in sheet points. */
    internal class Cell(val x: Float, val y: Float, val width: Float, val height: Float)

    /** Sheets needed for [pages] pages at [perSheet] a sheet: the last one may be part empty. */
    fun sheetCount(pages: Int, perSheet: Int): Int = if (pages <= 0 || perSheet <= 0) 0 else (pages + perSheet - 1) / perSheet

    /**
     * The sheet for pages whose first one is [firstWidth] by [firstHeight] as seen: the same paper, turned sideways for
     * 2 and 6 a sheet (an odd number of rows and columns would otherwise squash the pages), kept as it is for 4 and 9.
     */
    internal fun sheetSize(perSheet: Int, firstWidth: Float, firstHeight: Float): Pair<Float, Float> =
        squareish(perSheet).let { (longer, shorter) -> if (longer != shorter) firstHeight to firstWidth else firstWidth to firstHeight }

    /**
     * Columns and rows: the longer side of the sheet gets more of them. A landscape page used to be put two side by
     * side on a landscape sheet, each at under half its size; on a portrait sheet, one above the other, it is two
     * thirds bigger.
     */
    internal fun grid(perSheet: Int, sheetWidth: Float, sheetHeight: Float): Pair<Int, Int> {
        val wide = sheetWidth > sheetHeight
        require(perSheet in 1..CUSTOM_MAX_PER_SHEET) { "perSheet must be 1 to $CUSTOM_MAX_PER_SHEET" }
        val (longer, shorter) = squareish(perSheet)
        return if (wide) longer to shorter else shorter to longer
    }

    /**
     * The cells of one sheet in reading order: left to right, then down (so the first row is the TOP row, although
     * PDF y runs up). The margin and gutter shrink on small paper so a receipt-sized sheet still has room for pages.
     */
    internal fun cells(perSheet: Int, sheetWidth: Float, sheetHeight: Float): List<Cell> =
        cells(NupGrid.automatic(perSheet), sheetWidth, sheetHeight)

    internal fun cells(grid: NupGrid, sheetWidth: Float, sheetHeight: Float): List<Cell> {
        val (columns, rows) = resolve(grid, sheetWidth, sheetHeight)
        val short = minOf(sheetWidth, sheetHeight)
        val margin = minOf(MARGIN_PT, short * 0.04f)
        val gutter = minOf(GUTTER_PT, short * 0.025f)
        val cellW = (sheetWidth - 2 * margin - (columns - 1) * gutter) / columns
        val cellH = (sheetHeight - 2 * margin - (rows - 1) * gutter) / rows
        return buildList {
            for (row in 0 until rows) {
                for (column in 0 until columns) {
                    val x = margin + column * (cellW + gutter)
                    val y = sheetHeight - margin - cellH - row * (cellH + gutter)
                    add(Cell(x, y, cellW, cellH))
                }
            }
        }
    }

    /** How much a page [pageWidth] by [pageHeight] (as seen) shrinks to fit [cell]: 0.5 is half size. */
    internal fun fitScale(cell: Cell, pageWidth: Float, pageHeight: Float): Float =
        if (pageWidth <= 0f || pageHeight <= 0f) 0f else min(cell.width / pageWidth, cell.height / pageHeight)

    /**
     * The matrix (a, b, c, d, e, f) that maps content in [box]'s coordinates to how the page is SEEN after
     * [rotation]: the seen picture stands upright with its lower-left corner at the origin, [seenSize] big.
     * The inverse of the mapping `PdfCropTools.displayRectToUserSpace` uses, with y measured up instead of down.
     */
    internal fun seenMatrix(box: PDRectangle, rotation: Int): FloatArray {
        val x0 = box.lowerLeftX
        val y0 = box.lowerLeftY
        return when (((rotation % 360) + 360) % 360) {
            90 -> floatArrayOf(0f, -1f, 1f, 0f, -y0, box.width + x0)
            180 -> floatArrayOf(-1f, 0f, 0f, -1f, box.width + x0, box.height + y0)
            270 -> floatArrayOf(0f, 1f, -1f, 0f, box.height + y0, -x0)
            else -> floatArrayOf(1f, 0f, 0f, 1f, -x0, -y0)
        }
    }

    internal fun seenSize(box: PDRectangle, rotation: Int): Pair<Float, Float> =
        WatermarkGeometry.seenSize(box.width, box.height, rotation)

    /** [perSheet] pages a sheet in the automatic grid. */
    suspend fun nup(
        context: Context,
        inputUri: Uri,
        perSheet: Int,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = nup(context, inputUri, NupGrid.automatic(perSheet), outputFile, onProgress, password)

    suspend fun nup(
        context: Context,
        inputUri: Uri,
        grid: NupGrid,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val perSheet = grid.perSheet
        require(perSheet in 1..CUSTOM_MAX_PER_SHEET) { "perSheet must be 1 to $CUSTOM_MAX_PER_SHEET" }
        require(!grid.isExplicit || grid.columns!! * grid.rows!! == perSheet) { "perSheet must be columns x rows" }
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "nup_in_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.openPdf(temp, password).use { source ->
                val total = source.numberOfPages
                userRequire(total > 1, R.string.tools_nup_err_one_page)
                // Filled fields, signatures, stamps and highlights are annotations, which a page imported as a form
                // leaves behind: drawn into the page content of this in-memory copy first, they stay on the sheet.
                // A field whose answer cannot be drawn is refused with the reason (B05): left out, the answer vanished
                // from the sheet. Any other failure keeps the best-effort behaviour.
                try {
                    PdfCleanupTools.flattenDocument(source)
                } catch (refused: UserFacingException) {
                    throw refused
                } catch (_: Exception) {
                }
                // The sheet is the first page's paper: the same way up for 4 and 9, turned sideways for 2 and 6, so
                // two portrait pages sit next to each other on a landscape sheet and two landscape pages one above the
                // other on a portrait one.
                val first = source.getPage(0)
                val (firstW, firstH) = seenSize(first.cropBox, first.rotation)
                val (sheetW, sheetH) = sheetSize(grid, firstW, firstH)
                val sheets = sheetCount(total, perSheet)
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { out ->
                    val layer = LayerUtility(out)
                    val slots = cells(grid, sheetW, sheetH)
                    for (sheet in 0 until sheets) {
                        if (!coroutineContext.isActive) throw InterruptedException("N-up cancelled")
                        val page = PDPage(PDRectangle(sheetW, sheetH))
                        out.addPage(page)
                        PDPageContentStream(out, page).use { cs ->
                            for (slot in 0 until perSheet) {
                                val index = sheet * perSheet + slot
                                if (index >= total) break
                                onProgress(index + 1, total, AppStrings.get(R.string.tools_new_progress_page, index + 1, total))
                                val form = layer.importPageAsForm(source, index)
                                // LayerUtility already gives the form a /Matrix that turns it by /Rotate and moves the
                                // crop box to 0,0; seenMatrix below does both, so with it kept a turned page came out
                                // upside down and squashed and a cropped one shifted off its cell.
                                form.cosObject.removeItem(COSName.MATRIX)
                                val sourcePage = source.getPage(index)
                                // The form's own box, so whatever origin LayerUtility kept is mapped, not assumed.
                                val seen = seenMatrix(form.bBox, sourcePage.rotation)
                                val (seenW, seenH) = seenSize(form.bBox, sourcePage.rotation)
                                val cell = slots[slot]
                                val scale = fitScale(cell, seenW, seenH)
                                val tx = cell.x + (cell.width - seenW * scale) / 2
                                val ty = cell.y + (cell.height - seenH * scale) / 2
                                cs.saveGraphicsState()
                                cs.transform(Matrix(
                                    seen[0] * scale, seen[1] * scale, seen[2] * scale, seen[3] * scale,
                                    seen[4] * scale + tx, seen[5] * scale + ty
                                ))
                                cs.drawForm(form)
                                cs.restoreGraphicsState()
                            }
                        }
                    }
                    outputFile.parentFile?.mkdirs()
                    out.save(outputFile)
                }
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = sheets,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.get(
                        R.string.tools_nup_done,
                        AppStrings.plural(R.plurals.tools_nup_pages, total, total),
                        AppStrings.plural(R.plurals.tools_nup_sheets, sheets, sheets)
                    )
                )
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            temp.delete()
        }
    }
}

/**
 * Header and footer text (F173): a line of text along the top and/or bottom edge of every page, placed on the page as
 * seen (like page numbers and watermarks), appended to the content so everything else stays untouched. `{page}` and
 * `{total}` in either text become the page number and the page count.
 */
object PdfHeaderFooterTools {
    /** Dark grey, like the drawn text's 0.25 grey. */
    private const val PICTURE_COLOUR = 0xFF404040.toInt()

    enum class Align { LEFT, CENTER, RIGHT }

    data class HeaderFooterConfig(
        val headerText: String = "",
        val footerText: String = "",
        val align: Align = Align.CENTER,
        val fontSizePt: Float = 10f,
        val marginPt: Float = 24f,
        val skipFirstPage: Boolean = false,
        /** What to do when the page already has text where the header or footer goes (see [RoomMode]). */
        val roomMode: RoomMode = RoomMode.AUTO
    ) {
        val hasAny: Boolean get() = headerText.isNotBlank() || footerText.isNotBlank()
    }

    /**
     * The text size and margin on a page seen [seenWidth] × [seenHeight] points: the chosen ones (for A4) grown or shrunk
     * with the page (A03). The tool and the screen's preview both use this, so they cannot show different sizes.
     */
    internal fun sizeAndMargin(config: HeaderFooterConfig, seenWidth: Float, seenHeight: Float): Pair<Float, Float> =
        PageTextSize.scaled(config.fontSizePt.coerceIn(7f, 24f), seenWidth, seenHeight) to
            PageTextSize.scaled(config.marginPt.coerceIn(12f, 100f), seenWidth, seenHeight)

    /** The smallest size a header or footer is shrunk to so that it fits between the page's side margins. */
    internal const val MIN_FONT_SIZE_PT = 5f

    /** [fontSize], or smaller so that a line [widthAtSize] wide at [fontSize] fits in [available] points. */
    internal fun fittedFontSize(fontSize: Float, widthAtSize: Float, available: Float): Float =
        if (widthAtSize <= 0f || widthAtSize <= available) fontSize
        else (fontSize * available / widthAtSize).coerceIn(MIN_FONT_SIZE_PT, fontSize)

    internal fun substitute(text: String, page: Int, total: Int, date: String = "", name: String = ""): String =
        text.replace("{page}", page.toString()).replace("{total}", total.toString())
            .replace("{date}", date).replace("{name}", name)

    /** Today's date in the phone's format, for `{date}`. */
    internal fun todayText(): String = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date())

    /**
     * What [prepareRoom] works out: the plan for the document and, per stamped page, the text size and margin chosen for the
     * page as it was. [othersKept]: a page has a header or footer that is not known to be this tool's, which stays.
     */
    internal class RoomPrep(val plan: RoomPlan, val sizes: Map<Int, Pair<Float, Float>>, val othersKept: Boolean)

    /**
     * Takes out this tool's earlier lines from the pages to be stamped, then finds out whether the text already on them
     * collides with the new header or footer, and what [PdfMakeRoom] would do about it. Nothing is moved here.
     * [checkCancelled] is called before each page and throws to stop: reading the text of a long PDF takes a while.
     */
    internal fun prepareRoom(doc: PDDocument, config: HeaderFooterConfig, checkCancelled: () -> Unit = {}): RoomPrep {
        val sizes = HashMap<Int, Pair<Float, Float>>()
        val inputs = ArrayList<PageRoomInput>()
        var othersKept = false
        for (i in 0 until doc.numberOfPages) {
            checkCancelled()
            if (config.skipFirstPage && i == 0) continue
            val page = doc.getPage(i)
            if (PdfStampTools.removeEdgeStamps(doc, page, header = config.headerText.isNotBlank(), footer = config.footerText.isNotBlank())) othersKept = true
            val box = page.cropBox
            val (seenW, seenH) = WatermarkGeometry.seenSize(box.width, box.height, page.rotation)
            val (fontSize, margin) = sizeAndMargin(config, seenW, seenH)
            sizes[i] = fontSize to margin
            if (config.roomMode == RoomMode.OVERLAY) continue
            val zone = PdfMakeRoom.zone(margin, fontSize)
            inputs.add(
                PageRoomInput(
                    seenH, PdfMakeRoom.textBoxes(doc, i),
                    if (config.headerText.isNotBlank()) zone else null,
                    if (config.footerText.isNotBlank()) zone else null
                )
            )
        }
        return RoomPrep(PdfMakeRoom.plan(config.roomMode, inputs), sizes, othersKept)
    }

    /** How many times [planRoom] has read a PDF, so a test can see that typing does not read it again. */
    @VisibleForTesting
    internal val planRoomReads = AtomicInteger()

    /**
     * The plan the PDF at [inputUri] would get (read only), for the screen's notice and preview. Null if it cannot be
     * copied or read (storage nearly full, damaged file): the screen works without it, and the tool itself says why.
     */
    suspend fun planRoom(context: Context, inputUri: Uri, config: HeaderFooterConfig, password: String = ""): RoomPlan? = withContext(BackgroundWork.tools) {
        if (!config.hasAny || config.roomMode == RoomMode.OVERLAY) return@withContext RoomPlan()
        planRoomReads.incrementAndGet()
        var temp: File? = null
        try {
            temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "hf_plan_${UUID.randomUUID()}.pdf")
            PdfToolsEngine.openPdf(temp, password).use { doc -> prepareRoom(doc, config) { ensureActive() }.plan }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        } finally {
            temp?.delete()
        }
    }

    /** Where the text's baseline starts, in page coordinates, upright for the reader whatever the page's /Rotate. */
    internal fun edgeStamp(
        top: Boolean,
        align: Align,
        textWidth: Float,
        fontSize: Float,
        margin: Float,
        width: Float,
        height: Float,
        rotation: Int
    ): WatermarkGeometry.Stamp {
        val (seenW, seenH) = WatermarkGeometry.seenSize(width, height, rotation)
        val seenX = when (align) {
            Align.LEFT -> margin
            Align.CENTER -> (seenW - textWidth) / 2f
            Align.RIGHT -> seenW - margin - textWidth
        }
        // Seen y runs down from the top; this is the text baseline.
        val seenY = if (top) margin + fontSize else seenH - margin
        val (px, py) = WatermarkGeometry.toPage(seenX, seenY, width, height, rotation)
        return WatermarkGeometry.Stamp(px, py, Math.toRadians((((rotation % 360) + 360) % 360).toDouble()))
    }

    suspend fun headerFooter(
        context: Context,
        inputUri: Uri,
        config: HeaderFooterConfig,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "hf_in_${UUID.randomUUID()}.pdf")
        try {
            val stamped: Int
            val total: Int
            val longPages: Int
            val roomPlan: RoomPlan
            val othersKept: Boolean
            val dateText = todayText()
            val nameText = PdfToolsEngine.sourceBaseName(context, inputUri, "")
            PdfToolsEngine.openPdf(temp, password).use { doc ->
                total = doc.numberOfPages
                userRequire(total > 0, R.string.tools_err_no_pages)
                // Text already where the lines go is moved out of the way first ("make room"), the same for every page.
                val prep = prepareRoom(doc, config) { ensureActive() }
                roomPlan = prep.plan
                othersKept = prep.othersKept
                if (roomPlan.any) for (i in 0 until total) if (!(config.skipFirstPage && i == 0)) PdfMakeRoom.apply(doc, doc.getPage(i), roomPlan)
                val font = PDType1Font.HELVETICA
                // Size and margin are chosen for A4; each page gets them grown or shrunk to its own size (A03).
                var count = 0
                var tooLong = 0
                // One picture per distinct line and size, shared by every page that shows it (as the Watermark tool
                // does), so a fixed non-Latin footer is embedded once rather than once a page. Keyed by the exact
                // size bits so the shared picture's width matches the size it is placed with.
                val pictures = HashMap<Pair<String, Int>, PdfTextImage.Stamp>()
                for (i in 0 until total) {
                    if (!coroutineContext.isActive) throw InterruptedException("Header and footer cancelled")
                    onProgress(i + 1, total, AppStrings.get(R.string.tools_new_progress_page, i + 1, total))
                    if (config.skipFirstPage && i == 0) continue
                    val page = doc.getPage(i)
                    val box = page.cropBox
                    val (seenWidth, _) = WatermarkGeometry.seenSize(box.width, box.height, page.rotation)
                    // Chosen for the page as it was, before a strip was added to it.
                    val (fontSize, margin) = prep.sizes.getValue(i)
                    var overflows = false
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setNonStrokingColor(0.25f, 0.25f, 0.25f)
                        for (top in listOf(true, false)) {
                            val raw = if (top) config.headerText else config.footerText
                            if (raw.isBlank()) continue
                            val text = substitute(raw.trim(), i + 1, total, dateText, nameText)
                            // Text Helvetica cannot write (Hindi, Tamil, ...) goes on as a picture of the text, the
                            // way the Watermark tool does. Pages with the same words share one picture; {page}
                            // makes the words, and so the picture, differ from page to page.
                            val encodable = PdfTextImage.canEncode(font, text)
                            val widthAtSize = if (encodable) (font.getStringWidth(text) / 1000f) * fontSize else PdfTextImage.widthPt(text, fontSize, bold = false)
                            // A line longer than the page is between its margins gets smaller rather than running off the edge.
                            val size = fittedFontSize(fontSize, widthAtSize, seenWidth - 2f * margin)
                            // Still too long at the smallest size: said in the result (A06).
                            if (widthAtSize * size / fontSize > seenWidth - 2f * margin + 0.5f) overflows = true
                            val picture = if (encodable) null else pictures.getOrPut(text to size.toBits()) {
                                PdfTextImage.create(doc, text, size, PICTURE_COLOUR, bold = false)
                            }
                            val textWidth = picture?.width ?: ((font.getStringWidth(text) / 1000f) * size)
                            val spot = edgeStamp(top, config.align, textWidth, size, margin, box.width, box.height, page.rotation)
                            val cos = Math.cos(spot.angleRad).toFloat()
                            val sin = Math.sin(spot.angleRad).toFloat()
                            with(PdfStampTools) { cs.beginEdgeStamp(top) }
                            if (picture == null) {
                                cs.beginText()
                                cs.setFont(font, size)
                                cs.setTextMatrix(Matrix(cos, sin, -sin, cos, box.lowerLeftX + spot.x, box.lowerLeftY + spot.y))
                                cs.showText(text)
                                cs.endText()
                            } else {
                                // The picture is placed by its centre: half a width along the baseline and half a cap
                                // height up from it (the inverse of the Watermark tool's centre-to-baseline shift).
                                val halfCap = size * 0.36f
                                val cx = box.lowerLeftX + spot.x + (textWidth / 2f * cos) - (halfCap * sin)
                                val cy = box.lowerLeftY + spot.y + (textWidth / 2f * sin) + (halfCap * cos)
                                cs.drawImage(picture.image, PdfTextImage.placement(picture, cx, cy, spot.angleRad))
                            }
                            cs.endMarkedContent()
                        }
                    }
                    count++
                    if (overflows) tooLong++
                }
                stamped = count
                longPages = tooLong
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = total,
                originalSizeBytes = temp.length(),
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_hf_done, stamped, stamped) +
                    (if (othersKept) " " + AppStrings.get(R.string.tools_hf_others_kept) else "") +
                    (if (longPages > 0) " " + AppStrings.plural(R.plurals.tools_hf_too_long, longPages, longPages) else "") +
                    (if (roomPlan.shrinks) " " + AppStrings.get(R.string.tools_room_shrunk, ((1f - roomPlan.scale) * 100f).toInt().coerceAtLeast(1))
                    else if (roomPlan.extends) " " + AppStrings.get(R.string.tools_room_extended, Math.ceil(roomPlan.extendPt.toDouble()).toInt()) else "")
            )
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            temp.delete()
        }
    }
}
