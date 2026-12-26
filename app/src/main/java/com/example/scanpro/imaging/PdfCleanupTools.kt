package com.example.scanpro.imaging

import com.example.scanpro.core.concurrent.BackgroundWork
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import java.util.Collections
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.IdentityHashMap
import java.util.UUID
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import java.security.MessageDigest

/**
 * Four offline clean-up tools on one PDF, each writing a new copy (the original is never changed):
 * remove blank pages, greyscale, flatten, and extract images. The page drawing goes through Android's PdfRenderer; the
 * decisions and the PDF writing are separate functions that the JVM tests drive with drawn bitmaps.
 */
object PdfCleanupTools {
    /** Long side, in pixels, that a page is drawn at to judge whether it is blank: enough for [BlankPage], and fast. */
    const val BLANK_RENDER_SIDE = 240

    /** Greyscale pages are redrawn at this resolution: sharp for reading and printing, without bloating the file. */
    const val GREYSCALE_DPI = 150

    /** JPEG quality of a greyscale page: text stays crisp at [GREYSCALE_DPI]. */
    const val GREYSCALE_JPEG_QUALITY = 82

    /** The most a page that is one scan is redrawn at: its own resolution, but not more than this. */
    internal const val RECOLOUR_MAX_DPI = 300f

    /** The longest side a greyscale page is drawn at, so a poster-sized page cannot run out of memory. */
    internal const val GREYSCALE_MAX_SIDE = 3500

    /** Images smaller than this on either side are icons, bullets or one-pixel spacers, not pictures worth saving. */
    const val MIN_IMAGE_SIDE = 16

    /** 0-based indices of the pages that look blank, and how many pages the PDF has. */
    data class BlankScan(val pageCount: Int, val blankPages: List<Int>)

    /** What [flattenDocument] did: form fields drawn into the pages, annotations drawn in, notes it could not draw. */
    data class FlattenCount(val fields: Int, val annotations: Int)

    // ---- Remove blank pages -------------------------------------------------------------------------------------

    /**
     * The pages that are blank: no text, no annotation (other than a link), and a drawn page [BlankPage] calls blank.
     * Deliberately cautious, like [BlankPage]: a page with any real content must never be removed.
     */
    internal suspend fun blankPages(
        pageCount: Int,
        hasContent: (Int) -> Boolean,
        luma: (Int) -> ByteArray?,
        onPage: (Int) -> Unit = {},
        strictness: BlankPage.Strictness = BlankPage.Strictness.NORMAL
    ): List<Int> {
        val blank = mutableListOf<Int>()
        for (i in 0 until pageCount) {
            if (!currentCoroutineContext().isActive) throw InterruptedException("Blank page check cancelled")
            onPage(i)
            if (hasContent(i)) continue
            val pixels = luma(i) ?: continue
            if (BlankPage.isBlank(pixels, strictness)) blank += i
        }
        return blank
    }

    /** True when the page has text or an annotation a reader would see (a link alone is not content). */
    internal fun pageHasContent(doc: PDDocument, index: Int, stripper: PDFTextStripper): Boolean {
        val page = doc.getPage(index)
        val annotations = runCatching { page.annotations }.getOrDefault(emptyList())
        if (annotations.any { it !is PDAnnotationLink && it !is PDAnnotationPopup && !it.isHidden && !it.isNoView }) return true
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        return runCatching { stripper.getText(doc).isNotBlank() }.getOrDefault(true)
    }

    /** 8-bit brightness of every pixel of [bitmap], as [BlankPage] reads it. */
    internal fun luma(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val row = IntArray(width)
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) out[y * width + x] = greyLevel(row[x]).toByte()
        }
        return out
    }

    /** Rec. 601 brightness of an ARGB colour, 0 to 255 (fixed point, no floating maths per pixel). */
    internal fun greyLevel(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114 + 500) / 1000
    }

    suspend fun findBlankPages(
        context: Context,
        inputUri: Uri,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        strictness: BlankPage.Strictness = BlankPage.Strictness.NORMAL
    ): BlankScan = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "blank_in_${UUID.randomUUID()}.pdf")
        var bitmap: Bitmap? = null
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val total = doc.numberOfPages
                userRequire(total > 0, R.string.tools_err_no_pages)
                val stripper = PDFTextStripper()
                ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfToolsEngine.openRenderer(pfd, temp).use { renderer ->
                        val blank = blankPages(
                            pageCount = minOf(total, renderer.pageCount),
                            hasContent = { pageHasContent(doc, it, stripper) },
                            luma = { index ->
                                renderer.openPage(index).use { page ->
                                    val scale = BLANK_RENDER_SIDE.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                                    val canvas = bitmap?.takeIf { it.width == w && it.height == h }
                                        ?: createBitmap(w, h).also { bitmap?.recycle(); bitmap = it }
                                    canvas.eraseColor(Color.WHITE)
                                    page.render(canvas, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    luma(canvas)
                                }
                            },
                            onPage = { onProgress(it + 1, total, AppStrings.get(R.string.tools_new_progress_page, it + 1, total)) },
                            strictness = strictness
                        )
                        BlankScan(total, blank)
                    }
                }
            }
        } finally {
            bitmap?.recycle()
            temp.delete()
        }
    }

    /** Writes [inputUri] without the 0-based [pages] to [outputFile]. At least one page must stay. */
    suspend fun removePages(
        context: Context,
        inputUri: Uri,
        pages: Set<Int>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "blank_rm_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val total = doc.numberOfPages
                val removing = pages.filter { it in 0 until total }.sortedDescending()
                userRequire(removing.size < total, R.string.tools_blank_err_all)
                removing.forEachIndexed { step, index ->
                    if (!currentCoroutineContext().isActive) throw InterruptedException("Remove pages cancelled")
                    onProgress(step + 1, removing.size, AppStrings.get(R.string.tools_blank_progress_removing))
                    doc.removePage(index)
                }
                // A link on a kept page that pointed at a removed one still held it (and through its /Parent the old
                // page tree) in the file, so removing pages hardly made it smaller (F210). Cut such links, as Split does.
                with(PdfToolsEngine) { doc.dropLinksToMissingPages() }
                pruneOutline(doc)
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = doc.numberOfPages,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.plural(R.plurals.tools_blank_done, removing.size, removing.size)
                )
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            temp.delete()
        }
    }

    /**
     * Bookmarks after pages were removed (A05): a bookmark whose page is gone is dropped, or, when bookmarks under it
     * still lead to kept pages, opens the first of those (the rule Split and Organise follow). It was left pointing at
     * nothing, so tapping it did nothing.
     */
    internal fun pruneOutline(doc: PDDocument) {
        val outline = runCatching { doc.documentCatalog.documentOutline }.getOrNull() ?: return
        val kept: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        doc.pages.forEach { kept += it.cosObject }
        fun copy(src: PDOutlineItem, depth: Int): PDOutlineItem? {
            if (depth > 32) return null
            val children = runCatching { src.children().toList() }.getOrDefault(emptyList()).mapNotNull { copy(it, depth + 1) }
            val page = runCatching { src.findDestinationPage(doc) }.getOrNull()?.takeIf { it.cosObject in kept }
            if (page == null && children.isEmpty()) return null
            val item = PDOutlineItem()
            item.title = src.title ?: ""
            runCatching { item.textColor = src.textColor }
            item.isBold = src.isBold
            item.isItalic = src.isItalic
            if (page != null) {
                // The bookmark's own place on its page is kept; only the page slot is checked.
                val own = runCatching { src.destination as? PDPageDestination }.getOrNull()
                item.destination = own ?: PDPageFitDestination().apply { this.page = page }
            } else {
                item.destination = children.first().destination
            }
            children.forEach(item::addLast)
            if (src.isNodeOpen) item.openNode()
            return item
        }
        val items = runCatching { outline.children().toList() }.getOrDefault(emptyList()).mapNotNull { copy(it, 0) }
        doc.documentCatalog.documentOutline = if (items.isEmpty()) null else PDDocumentOutline().also { fresh -> items.forEach(fresh::addLast) }
    }

    // ---- Greyscale and Invert, in place (#16) ----------------------------------------------------------------------

    /**
     * Greyscale and Invert used to redraw every page as a 150 dpi picture: a 300 dpi scan lost half its resolution and
     * the text layer of an OCR'd scan was thrown away. A page that is only a picture (with invisible text over it, or
     * nothing else) is now changed where it is: its image is recoloured at its own resolution and everything else on
     * the page, text included, stays. Pages with anything else on them (typed text, drawings, stamps) cannot be
     * recoloured that way and are redrawn as pictures as before.
     */
    internal enum class Recolour { GREY, INVERT }

    /** Largest picture (in pixels) recoloured in place: bigger ones are redrawn by the capped picture route instead. */
    private const val RECOLOUR_MAX_PIXELS = 20_000_000L

    /** Operators a "picture page" may use: positioning, clipping paths that paint nothing, invisible text and marked content. */
    private val SCAN_PAGE_OPERATORS = setOf(
        "q", "Q", "cm", "gs", "Do", "BT", "ET", "Tf", "Tr", "Td", "TD", "Tm", "T*", "Tc", "Tw", "Tz", "TL", "Ts",
        "Tj", "TJ", "'", "\"", "BMC", "BDC", "EMC", "MP", "DP", "re", "m", "l", "c", "v", "y", "h", "W", "W*", "n"
    )
    private val TEXT_SHOWING = setOf("Tj", "TJ", "'", "\"")

    /**
     * The names of the images [page] draws when it is a picture page, or null when it has anything else on it. A page
     * with nothing on it at all is a picture page with no images. Images must be plain (no mask, no soft mask, not a
     * stencil) and of a size that can be decoded whole.
     */
    internal fun pictureOnlyPage(page: PDPage): List<String>? {
        val annotations = runCatching { page.annotations }.getOrNull() ?: return null
        if (annotations.any { it !is PDAnnotationLink && it !is PDAnnotationPopup && !it.isHidden && !it.isNoView }) return null
        val tokens = try {
            PDFStreamParser(page).also { it.parse() }.tokens
        } catch (_: Exception) {
            return null
        }
        val resources = page.resources
        val names = ArrayList<String>()
        val renderModes = ArrayDeque<Int>()
        var renderMode = 0
        var last: Any? = null
        for (token in tokens) {
            if (token !is Operator) {
                last = token
                continue
            }
            val op = token.name
            if (op !in SCAN_PAGE_OPERATORS) return null
            when (op) {
                "q" -> renderModes.addLast(renderMode)
                "Q" -> renderMode = renderModes.removeLastOrNull() ?: renderMode
                "Tr" -> renderMode = (last as? COSNumber)?.intValue() ?: return null
                "Do" -> {
                    val name = (last as? COSName)?.name ?: return null
                    val image = runCatching { resources?.getXObject(COSName.getPDFName(name)) }.getOrNull() as? PDImageXObject ?: return null
                    val dict = image.cosObject
                    if (image.isStencil || dict.containsKey(COSName.SMASK) || dict.containsKey(COSName.MASK)) return null
                    if (image.width.toLong() * image.height > RECOLOUR_MAX_PIXELS) return null
                    names += name
                }
                in TEXT_SHOWING -> if (renderMode != 3) return null
            }
            last = null
        }
        if (names.isNotEmpty()) {
            // A picture that is not the page's shape is a photo on a page of something else, not a scan.
            val box = page.mediaBox
            val longest = maxOf(box.width, box.height)
            val shortest = minOf(box.width, box.height)
            if (shortest <= 0f) return null
            val covers = names.any { name ->
                val image = runCatching { resources?.getXObject(COSName.getPDFName(name)) }.getOrNull() as? PDImageXObject ?: return@any false
                val il = maxOf(image.width, image.height).toFloat()
                val isn = minOf(image.width, image.height).toFloat().coerceAtLeast(1f)
                kotlin.math.abs(il / isn - longest / shortest) <= 0.08f * (longest / shortest)
            }
            if (!covers) return null
        }
        return names
    }

    /** Whether the image's colour space (read from its dictionary, which PDFBox-Android reports as RGB for CMYK and ICC) is one grey channel. */
    private fun isGreyImage(image: PDImageXObject): Boolean {
        val space = image.cosObject.getDictionaryObject(COSName.COLORSPACE, COSName.CS)
        return when {
            space == COSName.DEVICEGRAY || space == COSName.getPDFName("G") -> true
            space is COSArray && space.size() >= 1 && (space.getObject(0) as? COSName)?.name == "CalGray" -> true
            space is COSArray && space.size() == 2 && space.getObject(0) == COSName.ICCBASED ->
                (space.getObject(1) as? com.tom_roush.pdfbox.cos.COSStream)?.getInt(COSName.N) == 1
            else -> false
        }
    }

    /**
     * Recolours the picture pages of [source] where they are and saves the result to [outputFile]. Returns the page count, or null, with
     * nothing written, when any page is not a picture page or a picture cannot be decoded: the caller then redraws
     * the pages as pictures. Document information, bookmarks, links and text all stay.
     */
    internal suspend fun recolourPicturePages(
        source: File,
        outputFile: File,
        mode: Recolour,
        onPage: (index: Int, total: Int) -> Unit = { _, _ -> }
    ): Int? {
        return try {
            PdfToolsEngine.loadPdf(source).use { doc ->
                val total = doc.numberOfPages
                if (total == 0) return null
                val perPage = ArrayList<List<String>>(total)
                for (page in doc.pages) perPage += pictureOnlyPage(page) ?: return null
                // Nothing to recolour in place (blank pages only): the redraw path handles it, as before.
                if (perPage.all { it.isEmpty() }) return null
                val replacement = IdentityHashMap<COSBase, PDImageXObject>()
                val finished = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
                for ((index, page) in doc.pages.withIndex()) {
                    if (!currentCoroutineContext().isActive) throw InterruptedException("Recolour cancelled")
                    onPage(index, total)
                    val resources = page.resources
                    for (name in perPage[index]) {
                        if (resources == null) break
                        val key = COSName.getPDFName(name)
                        val image = resources.getXObject(key) as? PDImageXObject ?: continue
                        val cos = image.cosObject
                        // A picture another page already swapped for its recoloured copy gets that copy here too, even
                        // when this page has resources of its own (review batch 3, m2); one changed in place is done.
                        val already = replacement[cos]
                        if (already != null) {
                            resources.put(key, already)
                            continue
                        }
                        if (cos in finished) continue
                        finished += cos
                        val grey = isGreyImage(image)
                        when {
                            mode == Recolour.GREY && grey -> Unit // already grey, kept exactly as it is
                            mode == Recolour.INVERT && grey -> {
                                // One grey channel: reversing the decode array inverts it without decoding the picture.
                                val decode = cos.getDictionaryObject(COSName.DECODE) as? COSArray
                                val reversed = COSArray()
                                if (decode != null && decode.size() == 2) {
                                    reversed.add(decode.get(1)); reversed.add(decode.get(0))
                                } else {
                                    reversed.add(COSInteger.ONE); reversed.add(COSInteger.ZERO)
                                }
                                cos.setItem(COSName.DECODE, reversed)
                            }
                            else -> {
                                val decoded = runCatching { image.getImage() }.getOrNull() ?: return null
                                // Decoded pictures cannot be written to: recolour a mutable copy.
                                val bitmap = if (decoded.isMutable) decoded else {
                                    decoded.copy(Bitmap.Config.ARGB_8888, true).also { decoded.recycle() } ?: return null
                                }
                                try {
                                    if (mode == Recolour.GREY) toGreyscale(bitmap) else toInvertedColors(bitmap)
                                    // Opaque: a bitmap that claims an alpha channel would be saved with a soft mask of its own.
                                    bitmap.setHasAlpha(false)
                                    val made = JPEGFactory.createFromImage(doc, bitmap, GREYSCALE_JPEG_QUALITY / 100f)
                                    replacement[cos] = made
                                    finished += made.cosObject
                                    resources.put(key, made)
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                        }
                    }
                    if (mode == Recolour.INVERT) {
                        // Paper the picture does not cover turns black with the rest, as it does when the page is redrawn.
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, false).use { content ->
                            val box = page.mediaBox
                            content.saveGraphicsState()
                            content.setNonStrokingColor(0f)
                            content.addRect(box.lowerLeftX, box.lowerLeftY, box.width, box.height)
                            content.fill()
                            content.restoreGraphicsState()
                        }
                    }
                }
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
                total
            }
        } catch (cancelled: InterruptedException) {
            outputFile.delete()
            throw cancelled
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            outputFile.delete()
            throw cancelled
        } catch (error: UserFacingException) {
            outputFile.delete()
            throw error
        } catch (_: Exception) {
            outputFile.delete()
            null
        } catch (_: OutOfMemoryError) {
            outputFile.delete()
            null
        }
    }

    /** The resolution a page is redrawn at: its scan's own, between 72 and [RECOLOUR_MAX_DPI], or [GREYSCALE_DPI] for a page that is not one picture. */
    internal fun redrawDpi(pxPerPt: Float?): Float =
        if (pxPerPt == null || pxPerPt <= 0f) GREYSCALE_DPI.toFloat() else (pxPerPt * 72f).coerceIn(72f, RECOLOUR_MAX_DPI)

    // ---- Greyscale ------------------------------------------------------------------------------------------------

    /** Turns [bitmap] grey in place, row by row so a large page needs no second full-size buffer. */
    internal fun toGreyscale(bitmap: Bitmap) {
        val width = bitmap.width
        val row = IntArray(width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                val v = greyLevel(row[x])
                row[x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
    }

    /**
     * Builds a PDF of [pageCount] greyscale page images into [outputFile]. [pageSize] gives each page's size in points
     * and [draw] draws a page onto a white bitmap of the size asked; both come from the renderer, or from a test.
     */
    internal suspend fun writeGreyscale(
        pageCount: Int,
        pageSize: (Int) -> Pair<Float, Float>,
        draw: (index: Int, target: Bitmap) -> Unit,
        outputFile: File,
        onPage: (Int) -> Unit = {},
        /** Pixels per inch a page is redrawn at ([GREYSCALE_DPI] unless the caller knows the page's own scan resolution). */
        dpiFor: (Int) -> Float = { GREYSCALE_DPI.toFloat() }
    ) {
        var bitmap: Bitmap? = null
        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { out ->
                val buffer = ByteArrayOutputStream()
                for (i in 0 until pageCount) {
                    if (!currentCoroutineContext().isActive) throw InterruptedException("Greyscale cancelled")
                    onPage(i)
                    val (widthPt, heightPt) = pageSize(i)
                    val scale = minOf(dpiFor(i) / 72f, GREYSCALE_MAX_SIDE / maxOf(widthPt, heightPt).coerceAtLeast(1f))
                    val w = (widthPt * scale).toInt().coerceAtLeast(1)
                    val h = (heightPt * scale).toInt().coerceAtLeast(1)
                    val canvas = bitmap?.takeIf { it.width == w && it.height == h }
                        ?: createBitmap(w, h).also { bitmap?.recycle(); bitmap = it }
                    canvas.eraseColor(Color.WHITE)
                    draw(i, canvas)
                    toGreyscale(canvas)
                    buffer.reset()
                    canvas.compress(Bitmap.CompressFormat.JPEG, GREYSCALE_JPEG_QUALITY, buffer)
                    val image = JPEGFactory.createFromByteArray(out, buffer.toByteArray())
                    val page = PDPage(PDRectangle(widthPt, heightPt))
                    out.addPage(page)
                    PDPageContentStream(out, page).use { it.drawImage(image, 0f, 0f, widthPt, heightPt) }
                }
                outputFile.parentFile?.mkdirs()
                out.save(outputFile)
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            bitmap?.recycle()
        }
    }

    /** [pages] (0-based) limits the change to those pages; the others stay exactly as they are. Null is every page. */
    suspend fun greyscale(
        context: Context,
        inputUri: Uri,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        pages: Set<Int>? = null
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "grey_in_${UUID.randomUUID()}.pdf")
        // Android's renderer draws no form values or annotations: the pages are drawn from a copy with them flattened in.
        val flatCopy = PdfToolsEngine.renderableCopy(temp)
        val source = flatCopy ?: temp
        try {
            if (pages != null) return@withContext recolourChosen(temp, source, outputFile, Recolour.GREY, pages, onProgress)
            // Pages that are only a scan are recoloured where they are: resolution and text layer stay (#16).
            val inPlacePages = recolourPicturePages(source, outputFile, Recolour.GREY) { i, n ->
                onProgress(i + 1, n, AppStrings.get(R.string.tools_new_progress_page, i + 1, n))
            }
            if (inPlacePages != null) {
                return@withContext PdfToolResult(
                    outputFile = outputFile,
                    pageCount = inPlacePages,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.plural(R.plurals.tools_grey_done, inPlacePages, inPlacePages)
                )
            }
            val native = CompressPdfEngine.nativePxPerPt(source)
            val total = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfToolsEngine.openRenderer(pfd, source).use { renderer ->
                    val total = renderer.pageCount
                    userRequire(total > 0, R.string.tools_err_no_pages)
                    // The renderer opens one page at a time: the open page is drawn and closed before the next.
                    var open: PdfRenderer.Page? = null
                    fun page(i: Int): PdfRenderer.Page = open?.takeIf { it.index == i } ?: run { open?.close(); open = null; renderer.openPage(i).also { open = it } }
                    try {
                        writeGreyscale(
                            pageCount = total,
                            pageSize = { i -> page(i).let { it.width.toFloat() to it.height.toFloat() } },
                            draw = { i, target -> page(i).render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) },
                            outputFile = outputFile,
                            onPage = { onProgress(it + 1, total, AppStrings.get(R.string.tools_new_progress_page, it + 1, total)) },
                            dpiFor = { redrawDpi(native.getOrNull(it)) }
                        )
                    } finally {
                        open?.close()
                    }
                    total
                }
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = total,
                originalSizeBytes = temp.length(),
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_grey_done, total, total) + " " + AppStrings.get(R.string.tools_recolour_text_lost)
            )
        } finally {
            temp.delete()
            flatCopy?.delete()
        }
    }


    /**
     * Greyscale or Invert for [pages] only: each chosen page is redrawn as a picture, in place in a copy of [original],
     * so every other page, the bookmarks and the links to them stay as they were. [source] is the copy the renderer
     * draws (forms and comments flattened in); a chosen page loses its text, links and comments, like the whole-file tool.
     */
    private suspend fun recolourChosen(
        original: File,
        source: File,
        outputFile: File,
        mode: Recolour,
        pages: Set<Int>,
        onProgress: (current: Int, total: Int, label: String) -> Unit
    ): PdfToolResult {
        val native = CompressPdfEngine.nativePxPerPt(source)
        return PdfToolsEngine.loadPdf(original).use { doc ->
            ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfToolsEngine.openRenderer(pfd, source).use { renderer ->
                    val chosen = pages.filter { it in 0 until minOf(doc.numberOfPages, renderer.pageCount) }.sorted()
                    userRequire(chosen.isNotEmpty(), R.string.tools_err_no_pages)
                    var open: PdfRenderer.Page? = null
                    fun page(i: Int): PdfRenderer.Page = open?.takeIf { it.index == i } ?: run { open?.close(); open = null; renderer.openPage(i).also { open = it } }
                    try {
                        recolourChosenPages(
                            doc, chosen, mode,
                            pageSize = { i -> page(i).let { it.width.toFloat() to it.height.toFloat() } },
                            draw = { i, target -> page(i).render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) },
                            onPage = { step -> onProgress(step + 1, chosen.size, AppStrings.get(R.string.tools_new_progress_page, chosen[step] + 1, doc.numberOfPages)) },
                            dpiFor = { redrawDpi(native.getOrNull(it)) }
                        )
                    } finally {
                        open?.close()
                    }
                    outputFile.parentFile?.mkdirs()
                    outputFile.deleteIfFails { doc.save(outputFile) }
                    val plural = if (mode == Recolour.GREY) R.plurals.tools_grey_done else R.plurals.tools_invert_done
                    PdfToolResult(
                        outputFile = outputFile,
                        pageCount = doc.numberOfPages,
                        originalSizeBytes = original.length(),
                        outputSizeBytes = outputFile.length(),
                        message = AppStrings.plural(plural, chosen.size, chosen.size) + " " + AppStrings.get(R.string.tools_recolour_text_lost)
                    )
                }
            }
        }
    }

    /**
     * Redraws the pages [chosen] (0-based, ascending) of [doc] as one recoloured JPEG each, replacing the page's content,
     * resources, size and annotations in the same page object (so outline entries and links to it keep working). Pages
     * not in [chosen] are not touched. [draw] paints a page onto a white bitmap; both it and [pageSize] come from the
     * renderer, or from a test.
     */
    internal suspend fun recolourChosenPages(
        doc: PDDocument,
        chosen: List<Int>,
        mode: Recolour,
        pageSize: (Int) -> Pair<Float, Float>,
        draw: (index: Int, target: Bitmap) -> Unit,
        onPage: (step: Int) -> Unit = {},
        dpiFor: (Int) -> Float = { GREYSCALE_DPI.toFloat() }
    ) {
        var bitmap: Bitmap? = null
        try {
            val buffer = ByteArrayOutputStream()
            chosen.forEachIndexed { step, i ->
                if (!currentCoroutineContext().isActive) throw InterruptedException("Recolour cancelled")
                onPage(step)
                val (widthPt, heightPt) = pageSize(i)
                val scale = minOf(dpiFor(i) / 72f, GREYSCALE_MAX_SIDE / maxOf(widthPt, heightPt).coerceAtLeast(1f))
                val w = (widthPt * scale).toInt().coerceAtLeast(1)
                val h = (heightPt * scale).toInt().coerceAtLeast(1)
                val canvas = bitmap?.takeIf { it.width == w && it.height == h }
                    ?: createBitmap(w, h).also { bitmap?.recycle(); bitmap = it }
                canvas.eraseColor(Color.WHITE)
                draw(i, canvas)
                if (mode == Recolour.GREY) toGreyscale(canvas) else toInvertedColors(canvas)
                buffer.reset()
                canvas.compress(Bitmap.CompressFormat.JPEG, GREYSCALE_JPEG_QUALITY, buffer)
                val image = JPEGFactory.createFromByteArray(doc, buffer.toByteArray())
                val page = doc.getPage(i)
                val dict = page.cosObject
                for (key in listOf(COSName.ANNOTS, COSName.CROP_BOX, COSName.ROTATE, COSName.getPDFName("B"), COSName.getPDFName("Group"))) dict.removeItem(key)
                page.mediaBox = PDRectangle(widthPt, heightPt)
                // Set, not only removed: a crop box or turn on the page tree would otherwise apply to the upright picture.
                page.cropBox = page.mediaBox
                page.rotation = 0
                page.resources = PDResources()
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, true).use { it.drawImage(image, 0f, 0f, widthPt, heightPt) }
            }
        } finally {
            bitmap?.recycle()
        }
    }

    // ---- Invert colours (dark PDF for night reading) ----------------------------------------------------------------------------

    /** Inverts the colours of [bitmap] in place (white paper becomes black). */
    internal fun toInvertedColors(bitmap: Bitmap) {
        val width = bitmap.width
        val row = IntArray(width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                val p = row[x]
                val a = (p shr 24) and 0xFF
                val r = 255 - ((p shr 16) and 0xFF)
                val g = 255 - ((p shr 8) and 0xFF)
                val b = 255 - (p and 0xFF)
                row[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
    }

    internal suspend fun writeInvertedColors(
        pageCount: Int,
        pageSize: (Int) -> Pair<Float, Float>,
        draw: (index: Int, target: Bitmap) -> Unit,
        outputFile: File,
        onPage: (Int) -> Unit = {},
        /** Pixels per inch a page is redrawn at ([GREYSCALE_DPI] unless the caller knows the page's own scan resolution). */
        dpiFor: (Int) -> Float = { GREYSCALE_DPI.toFloat() }
    ) {
        var bitmap: Bitmap? = null
        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { out ->
                val buffer = ByteArrayOutputStream()
                for (i in 0 until pageCount) {
                    if (!currentCoroutineContext().isActive) throw InterruptedException("Invert colours cancelled")
                    onPage(i)
                    val (widthPt, heightPt) = pageSize(i)
                    val scale = minOf(dpiFor(i) / 72f, GREYSCALE_MAX_SIDE / maxOf(widthPt, heightPt).coerceAtLeast(1f))
                    val w = (widthPt * scale).toInt().coerceAtLeast(1)
                    val h = (heightPt * scale).toInt().coerceAtLeast(1)
                    val canvas = bitmap?.takeIf { it.width == w && it.height == h }
                        ?: createBitmap(w, h).also { bitmap?.recycle(); bitmap = it }
                    canvas.eraseColor(Color.WHITE)
                    draw(i, canvas)
                    toInvertedColors(canvas)
                    buffer.reset()
                    canvas.compress(Bitmap.CompressFormat.JPEG, GREYSCALE_JPEG_QUALITY, buffer)
                    val image = JPEGFactory.createFromByteArray(out, buffer.toByteArray())
                    val page = PDPage(PDRectangle(widthPt, heightPt))
                    out.addPage(page)
                    PDPageContentStream(out, page).use { it.drawImage(image, 0f, 0f, widthPt, heightPt) }
                }
                outputFile.parentFile?.mkdirs()
                out.save(outputFile)
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            bitmap?.recycle()
        }
    }

    /** [pages] (0-based) limits the change to those pages; the others stay exactly as they are. Null is every page. */
    suspend fun invertColors(
        context: Context,
        inputUri: Uri,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        pages: Set<Int>? = null
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "invert_in_${UUID.randomUUID()}.pdf")
        // Android's renderer draws no form values or annotations: the pages are drawn from a copy with them flattened in.
        val flatCopy = PdfToolsEngine.renderableCopy(temp)
        val source = flatCopy ?: temp
        try {
            if (pages != null) return@withContext recolourChosen(temp, source, outputFile, Recolour.INVERT, pages, onProgress)
            val inPlacePages = recolourPicturePages(source, outputFile, Recolour.INVERT) { i, n ->
                onProgress(i + 1, n, AppStrings.get(R.string.tools_new_progress_page, i + 1, n))
            }
            if (inPlacePages != null) {
                return@withContext PdfToolResult(
                    outputFile = outputFile,
                    pageCount = inPlacePages,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.plural(R.plurals.tools_invert_done, inPlacePages, inPlacePages)
                )
            }
            val native = CompressPdfEngine.nativePxPerPt(source)
            val total = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfToolsEngine.openRenderer(pfd, source).use { renderer ->
                    val total = renderer.pageCount
                    userRequire(total > 0, R.string.tools_err_no_pages)
                    var open: PdfRenderer.Page? = null
                    fun page(i: Int): PdfRenderer.Page = open?.takeIf { it.index == i } ?: run { open?.close(); open = null; renderer.openPage(i).also { open = it } }
                    try {
                        writeInvertedColors(
                            pageCount = total,
                            pageSize = { i -> page(i).let { it.width.toFloat() to it.height.toFloat() } },
                            draw = { i, target -> page(i).render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) },
                            outputFile = outputFile,
                            onPage = { onProgress(it + 1, total, AppStrings.get(R.string.tools_new_progress_page, it + 1, total)) },
                            dpiFor = { redrawDpi(native.getOrNull(it)) }
                        )
                    } finally {
                        open?.close()
                    }
                    total
                }
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = total,
                originalSizeBytes = temp.length(),
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_invert_done, total, total) + " " + AppStrings.get(R.string.tools_recolour_text_lost)
            )
        } finally {
            temp.delete()
            flatCopy?.delete()
        }
    }

    // ---- Flatten --------------------------------------------------------------------------------------------------

    /**
     * Draws the form fields and the visible annotations into the page content and removes them, so nothing can be
     * edited or deleted any more. Links stay (they are not content), popups go with their notes, and an annotation
     * without an appearance of its own is left as it is rather than lost.
     */
    internal fun flattenDocument(doc: PDDocument, pages: Set<Int>? = null): FlattenCount {
        var fields = 0
        val form = doc.documentCatalog.acroForm
        // Widgets of fields that stay on other pages: drawn in with the comments but not counted as comments.
        val sharedWidgets = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        // With [pages] (0-based) only the fields and comments on those pages are drawn in; the rest stay as they are.
        val onChosen: Set<COSBase>? = pages?.let { chosen ->
            val found = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
            for ((index, page) in doc.pages.withIndex()) {
                if (index !in chosen) continue
                runCatching { page.annotations }.getOrNull()?.forEach { found += it.cosObject }
            }
            found
        }
        fun chosenField(field: PDField): Boolean = onChosen == null || field.widgets.any { it.cosObject in onChosen }
        if (form != null) {
            val picked = runCatching { form.fieldTree.filterIsInstance<PDTerminalField>().filter { it.widgets.isNotEmpty() && chosenField(it) } }.getOrDefault(emptyList())
            fields = picked.size
            // Flattening draws each field's appearance, so every appearance must be current first, and a value that
            // cannot be drawn stops the flatten before anything is removed (B05).
            prepareFormForFlatten(form, alreadyDrawn = { !chosenField(it) })
            if (onChosen == null) {
                picked.forEach(PdfFormEngine::untagDrawnLook)
                keepFieldLayers(doc, picked)
                form.flatten()
            } else {
                // PDFBox flattens every widget of a field it is given, on every page, and then drops the field. A field
                // that also shows on pages not chosen (a name repeated on each page) keeps those widgets and its value:
                // only its widgets on the chosen pages are drawn in, by the comment loop below, and taken off it here.
                val (whole, shared) = picked.partition { field -> field.widgets.all { it.cosObject in onChosen } }
                whole.forEach(PdfFormEngine::untagDrawnLook)
                keepFieldLayers(doc, whole)
                form.flatten(whole, false)
                for (field in shared) {
                    val (here, elsewhere) = field.widgets.partition { it.cosObject in onChosen }
                    here.forEach { sharedWidgets += it.cosObject }
                    PdfFormEngine.untagDrawnLook(here, staying = elsewhere)
                    field.widgets = elsewhere
                }
            }
            // No fields are left: drop the form (and any XFA with it), so readers do not offer to fill it.
            if (form.fields.isEmpty()) doc.documentCatalog.acroForm = null
        }
        var annotations = 0
        for ((pageIndex, page) in doc.pages.withIndex()) {
            if (pages != null && pageIndex !in pages) continue
            val all = runCatching { page.annotations }.getOrNull() ?: continue
            if (all.isEmpty()) continue
            val keep = mutableListOf<PDAnnotation>()
            val draw = mutableListOf<PDAnnotation>()
            for (annotation in all) {
                when {
                    annotation is PDAnnotationLink -> keep += annotation
                    annotation is PDAnnotationPopup -> Unit
                    annotation.isHidden || annotation.isNoView -> Unit
                    annotation.normalAppearanceStream != null && annotation.rectangle != null -> draw += annotation
                    // A widget whose field is gone is an orphan; anything else without a look is kept, not lost.
                    annotation is PDAnnotationWidget && form == null -> keep += annotation
                    annotation is PDAnnotationWidget -> Unit
                    else -> keep += annotation
                }
            }
            if (draw.isNotEmpty()) {
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    for (annotation in draw) {
                        val transform = appearanceTransform(annotation) ?: continue
                        // Its layer is set on the comment, not on its look: drawn without it, a stamp in a layer that
                        // is off became visible (pdfout-12).
                        val layer = annotation.cosObject.getCOSDictionary(COSName.OC)
                        if (layer != null) cs.beginMarkedContent(COSName.OC, PDPropertyList.create(layer))
                        cs.saveGraphicsState()
                        cs.transform(transform)
                        cs.drawForm(annotation.normalAppearanceStream)
                        cs.restoreGraphicsState()
                        if (layer != null) cs.endMarkedContent()
                        if (annotation.cosObject !in sharedWidgets) annotations++
                    }
                }
            }
            page.annotations = keep
        }
        return FlattenCount(fields, annotations)
    }

    /**
     * A field shown only while a layer is on (`/OC` on its widget) gets a look of its own that names the layer: PDFBox
     * draws the look into the page without the widget, so a field in a layer that is off became visible.
     */
    private fun keepFieldLayers(doc: PDDocument, fields: List<PDTerminalField>) {
        for (widget in fields.flatMap { it.widgets }) {
            val layer = widget.cosObject.getCOSDictionary(COSName.OC) ?: continue
            val look = runCatching { widget.normalAppearanceStream }.getOrNull()?.cosObject ?: continue
            // A copy: another widget, in no layer or another one, may share the look.
            val own = doc.document.createCOSStream()
            own.addAll(look)
            look.createRawInputStream().use { from -> own.createRawOutputStream().use { from.copyTo(it) } }
            own.setItem(COSName.OC, layer)
            widget.appearance = PDAppearanceDictionary().apply { cosObject.setItem(COSName.N, own) }
        }
    }

    /**
     * Rebuilds each form field's look on its own before a flatten, and stops with a message when a field that holds a
     * value cannot be drawn (B05). PDFBox's flatten draws whatever look a field has and then removes the field: with
     * the look missing or half-built (a value in letters the form's font lacks, from a form another app filled with
     * NeedAppearances set) the answer vanished from the copy while the tool reported success. Rebuilding all fields in
     * one call also let the first failure leave every later field with a stale look. Nothing is flattened or removed
     * here; only the looks of fields that could be rebuilt are renewed.
     */
    internal fun prepareFormForFlatten(form: PDAcroForm, alreadyDrawn: (PDTerminalField) -> Boolean = { false }) {
        var lost = false
        for (field in form.fieldTree) {
            if (field !is PDTerminalField || field.widgets.isEmpty()) continue
            // A value Fill forms drew as a picture (Indian script) already has its look; rebuilding it would lose it.
            if (alreadyDrawn(field) || PdfFormEngine.isDrawnLookCurrent(field)) continue
            // A picture of an older answer: PDFBox would draw the present value on top of it.
            PdfFormEngine.dropDrawnLook(field)
            val rebuilt = try {
                form.refreshAppearances(listOf<PDField>(field))
                true
            } catch (_: Exception) {
                false
            }
            if (holdsValue(field) && (!rebuilt || !hasVisibleLook(field))) lost = true
        }
        if (lost) userError(R.string.tools_form_err_flatten_font)
    }

    private fun holdsValue(field: PDTerminalField): Boolean {
        val value = runCatching { field.valueAsString }.getOrNull().orEmpty()
        return if (field is PDButton) value.isNotEmpty() && value != COSName.Off.name else value.isNotBlank()
    }

    /** True when a widget the reader can see has a look to draw (a field with every widget hidden shows nothing anyway). */
    private fun hasVisibleLook(field: PDTerminalField): Boolean {
        val visible = field.widgets.filter { !it.isHidden && !it.isNoView }
        return visible.isEmpty() || visible.any { runCatching { it.normalAppearanceStream }.getOrNull() != null }
    }

    /**
     * The matrix that places an annotation's appearance on its rectangle (PDF 32000-1, 12.5.5): the appearance box,
     * after the appearance's own matrix, is scaled and moved onto the annotation's rectangle. Null for an empty box.
     */
    internal fun appearanceTransform(annotation: PDAnnotation): Matrix? {
        val appearance = annotation.normalAppearanceStream ?: return null
        val rect = annotation.rectangle ?: return null
        val box = appearance.bBox ?: return null
        val m = appearance.matrix
        val corners = listOf(
            box.lowerLeftX to box.lowerLeftY, box.upperRightX to box.lowerLeftY,
            box.lowerLeftX to box.upperRightY, box.upperRightX to box.upperRightY
        ).map { (x, y) -> m.transformPoint(x, y) }
        val minX = corners.minOf { it.x }
        val minY = corners.minOf { it.y }
        val width = corners.maxOf { it.x } - minX
        val height = corners.maxOf { it.y } - minY
        if (width <= 0f || height <= 0f || rect.width <= 0f || rect.height <= 0f) return null
        val sx = rect.width / width
        val sy = rect.height / height
        return Matrix(sx, 0f, 0f, sy, rect.lowerLeftX - minX * sx, rect.lowerLeftY - minY * sy)
    }

    /**
     * What Flatten would do, worked out without changing anything: the form fields and the comments or stamps that
     * would be drawn into the pages, the links that stay, and where the first page's fields and comments are (display
     * points from its top-left corner) so the tool page can mark them. The same choices as [flattenDocument].
     */
    class FlattenPreview(val fields: Int, val annotations: Int, val links: Int, val firstPageAreas: List<RectF>, val perPage: List<Int> = emptyList())

    internal fun flattenPreview(doc: PDDocument): FlattenPreview {
        val form = doc.documentCatalog.acroForm
        val fields = if (form == null) 0 else runCatching { form.fieldTree.count { it.widgets.isNotEmpty() } }.getOrDefault(0)
        var annotations = 0
        var links = 0
        val areas = ArrayList<RectF>()
        val perPage = ArrayList<Int>()
        for ((index, page) in doc.pages.withIndex()) {
            perPage += 0
            val all = runCatching { page.annotations }.getOrNull() ?: continue
            for (annotation in all) {
                val drawn = when {
                    annotation is PDAnnotationLink -> { links++; false }
                    annotation is PDAnnotationPopup -> false
                    annotation.isHidden || annotation.isNoView -> false
                    annotation is PDAnnotationWidget && form != null -> true
                    annotation.normalAppearanceStream != null && annotation.rectangle != null -> { annotations++; true }
                    else -> false
                }
                if (drawn) perPage[index] = perPage[index] + 1
                if (!drawn || index != 0) continue
                val r = annotation.rectangle ?: continue
                val crop = page.cropBox
                areas += PdfCropTools.userRectToDisplay(
                    r.lowerLeftX - crop.lowerLeftX, r.lowerLeftY - crop.lowerLeftY,
                    r.upperRightX - crop.lowerLeftX, r.upperRightY - crop.lowerLeftY,
                    page.rotation, crop.width, crop.height
                )
            }
        }
        return FlattenPreview(fields, annotations, links, areas, perPage)
    }

    /** [flattenPreview] for a picked file: copied aside, read and removed again. */
    suspend fun previewFlatten(context: Context, inputUri: Uri): FlattenPreview = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "flatten_look_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { flattenPreview(it) }
        } finally {
            temp.delete()
        }
    }

    /** [pages] (0-based) limits Flatten to those pages; null is every page. */
    suspend fun flatten(
        context: Context,
        inputUri: Uri,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        pages: Set<Int>? = null
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "flatten_in_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                onProgress(0, 0, AppStrings.get(R.string.tools_flatten_progress))
                val count = try {
                    flattenDocument(doc, pages)
                } catch (refused: UserFacingException) {
                    throw refused
                } catch (error: Exception) {
                    userError(R.string.tools_flatten_err_failed, cause = error)
                }
                userRequire(count.fields + count.annotations > 0, R.string.tools_flatten_nothing)
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = doc.numberOfPages,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.get(R.string.tools_flatten_done, count.fields, count.annotations)
                )
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            temp.delete()
        }
    }

    // ---- Extract images -------------------------------------------------------------------------------------------

    /** Every image drawn on [page], inside forms too, each once (an image reused on many pages is one object). */
    internal fun pageImages(page: PDPage, seen: MutableSet<COSBase>, out: MutableList<PDImageXObject>) {
        collect(page.resources ?: return, seen, IdentityHashMap(), out)
    }

    private fun collect(resources: PDResources, seen: MutableSet<COSBase>, forms: IdentityHashMap<COSBase, Unit>, out: MutableList<PDImageXObject>) {
        for (name in resources.xObjectNames) {
            val xObject = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
            when (xObject) {
                is PDImageXObject -> if (seen.add(xObject.cosObject)) out += xObject
                is PDFormXObject -> {
                    // A form that draws itself would loop forever; each form is looked into once.
                    if (forms.put(xObject.cosObject, Unit) == null) xObject.resources?.let { collect(it, seen, forms, out) }
                }
            }
        }
    }

    /**
     * Saves [image] into [dir] as "<base> image NNN": a JPEG exactly as stored (no quality lost), anything else as
     * PNG. Null when the image is too small to be a picture or is in a format this phone cannot decode.
     */
    internal fun saveImage(image: PDImageXObject, dir: File, base: String, number: Int): File? {
        if (image.width < MIN_IMAGE_SIDE || image.height < MIN_IMAGE_SIDE) return null
        val stem = "$base image ${number.toString().padStart(3, '0')}"
        val filters = image.cosObject.filters
        val onlyJpeg = filters == COSName.DCT_DECODE ||
            (filters is COSArray && filters.size() == 1 && filters.getObject(0) == COSName.DCT_DECODE)
        val cmyk = runCatching { image.colorSpace.numberOfComponents == 4 }.getOrDefault(false)
        // A JPEG with a transparency mask (a logo, a signature) is decoded with its mask and saved as PNG: copied as
        // stored, its see-through parts came out as a black or white box (F211).
        if (onlyJpeg && !cmyk && !PdfImageSurvey.hasTransparency(image)) {
            val file = File(dir, "$stem.jpg")
            file.deleteIfFails { image.cosObject.createRawInputStream().use { input -> FileOutputStream(file).buffered().use { input.copyTo(it) } } }
            return file
        }
        val bitmap = runCatching { image.image }.getOrNull() ?: return null
        val file = File(dir, "$stem.png")
        try {
            file.deleteIfFails { FileOutputStream(file).buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    private fun digestOf(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** One saved picture and the 1-based page it was first found on. */
    class ExtractedImage(val file: File, val page: Int)

    suspend fun extractImages(
        context: Context,
        inputUri: Uri,
        outputDir: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** Told how many pictures could not be decoded on this phone (JPEG 2000, JBIG2), so the result can say so. */
        onSkipped: (count: Int) -> Unit = {}
    ): List<File> = extractImagesWithPages(context, inputUri, outputDir, onProgress, onSkipped).map { it.file }

    /** [extractImages], each picture with its page, so the picker can say where a picture came from. */
    suspend fun extractImagesWithPages(
        context: Context,
        inputUri: Uri,
        outputDir: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        onSkipped: (count: Int) -> Unit = {}
    ): List<ExtractedImage> = withContext(BackgroundWork.tools) {
        outputDir.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "ximg_in_${UUID.randomUUID()}.pdf")
        val base = PdfToolsEngine.sourceBaseName(context, inputUri)
        val savedSoFar = mutableListOf<ExtractedImage>()
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val total = doc.numberOfPages
                val seen = HashSet<COSBase>()
                val files = savedSoFar
                // The same picture embedded twice as separate objects (a logo on every page of a merged PDF) is saved
                // once: identical bytes, identical file.
                val digests = HashSet<String>()
                var skipped = 0
                for (i in 0 until total) {
                    if (!currentCoroutineContext().isActive) throw InterruptedException("Extract images cancelled")
                    onProgress(i + 1, total, AppStrings.get(R.string.tools_new_progress_page, i + 1, total))
                    val images = mutableListOf<PDImageXObject>()
                    runCatching { pageImages(doc.getPage(i), seen, images) }
                    for (image in images) {
                        val tiny = runCatching { image.width < MIN_IMAGE_SIDE || image.height < MIN_IMAGE_SIDE }.getOrDefault(true)
                        // One unreadable image must not cost the others, but it is counted, not passed over in silence.
                        val saved = runCatching { saveImage(image, outputDir, base, files.size + 1) }.getOrNull()
                        if (saved == null) {
                            if (!tiny) skipped++
                            continue
                        }
                        if (digests.add(digestOf(saved))) files += ExtractedImage(saved, i + 1) else saved.delete()
                    }
                }
                if (skipped > 0) onSkipped(skipped)
                userRequire(files.isNotEmpty(), R.string.tools_ximg_err_none)
                files
            }
        } catch (error: Throwable) {
            // Cancelled or failed: the pictures saved so far are not left in the output folder.
            savedSoFar.forEach { it.file.delete() }
            throw error
        } finally {
            temp.delete()
        }
    }
}
