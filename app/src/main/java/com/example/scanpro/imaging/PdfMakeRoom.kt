package com.example.scanpro.imaging

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlin.math.max
import kotlin.math.min

/** What a header, footer or page number does when the page already has content where it would go. */
enum class RoomMode {
    /** Shrink the page content by up to 10 %, otherwise add a strip to the page. */
    AUTO,

    /** Shrink the page content (up to 30 %) and only add a strip when that is not enough. */
    SHRINK,

    /** Always add a strip to the page; the content stays at 100 %. */
    MARGIN,

    /** Print over whatever is there (the behaviour before "make room"). */
    OVERLAY
}

/** What was done to the pages to make room: content [scale] (1 = none) and a strip [extendTopPt]/[extendBottomPt] added to the page as seen. */
data class RoomPlan(val scale: Float = 1f, val extendTopPt: Float = 0f, val extendBottomPt: Float = 0f) {
    val shrinks: Boolean get() = scale < 0.9995f
    val extends: Boolean get() = extendTopPt > 0.01f || extendBottomPt > 0.01f
    val any: Boolean get() = shrinks || extends
    /** The strip added, in points (the larger of top and bottom), for the notice. */
    val extendPt: Float get() = max(extendTopPt, extendBottomPt)
}

/** A run of existing text on a page as seen: [top] and [bottom] in points down from the top edge. */
internal class SeenBox(val top: Float, val bottom: Float)

/** Where a header/footer/number will sit on one page: [seenHeight] and, for each edge in use, the distance from that edge to the far side of the stamp (plus its lower side [lo]). */
internal class PageRoomInput(val seenHeight: Float, val text: List<SeenBox>, val topZone: Zone?, val bottomZone: Zone?)

/** The stamp occupies [lo]..[hi] points in from its page edge. */
internal class Zone(val lo: Float, val hi: Float)

/**
 * "Make room" for header, footer and page-number text (see [RoomMode]). The existing content is only moved when its
 * text would collide with the new line; everything is worked out in the page as seen, so /Rotate is respected.
 */
internal object PdfMakeRoom {
    /** Clear space kept between the old content and the new line. */
    const val GAP_PT = 4f
    const val AUTO_FLOOR = 0.9f
    const val SHRINK_FLOOR = 0.7f
    /** The annotation flag for "not shown and not printed" (bit 2 of `/F`). */
    private const val HIDDEN_FLAG = 1 shl 1

    /** The zone a line of [fontSize] whose baseline is [margin] from the edge uses. */
    fun zone(margin: Float, fontSize: Float): Zone = Zone((margin - 0.25f * fontSize).coerceAtLeast(0f), margin + fontSize)

    /** Existing text boxes of page [index] (0-based), in points down from the top of the page as seen. Empty if unreadable. */
    fun textBoxes(doc: PDDocument, index: Int): List<SeenBox> = runCatching {
        val out = ArrayList<SeenBox>()
        val page = doc.getPage(index)
        val turn = ((page.rotation % 360) + 360) % 360
        val box = page.cropBox
        /** How far down the page as seen the point ([x], [y]) of the page (from the corner of its crop box) is. */
        fun down(x: Float, y: Float) = when (turn) { 90 -> x; 180 -> y; 270 -> box.width - x; else -> box.height - y }
        val stripper = object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) {
                val s = text.unicode
                if (s.isNullOrBlank()) return
                val h = text.heightDir.takeIf { it > 0f } ?: PdfTextEditor.sizeOf(text)
                // From the letter's own corners, not yDirAdj: that is measured across the text's reading direction, so a stamp
                // that runs up the side of the page counted as text at its top or bottom edge.
                val (alongX, alongY) = when (text.dir) { 90f -> 0f to 1f; 180f -> -1f to 0f; 270f -> 0f to -1f; else -> 1f to 0f }
                val downs = listOf(0f, text.widthDirAdj).flatMap { along ->
                    listOf(-0.2f * h, h).map { up ->
                        down(text.textMatrix.translateX + alongX * along - alongY * up, text.textMatrix.translateY + alongY * along + alongX * up)
                    }
                }
                out.add(SeenBox(downs.min(), downs.max()))
            }
        }
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        stripper.getText(doc)
        out
    }.getOrDefault(emptyList())

    /** Distances (near, far) from an edge, for the top or bottom edge. */
    private fun near(b: SeenBox, top: Boolean, h: Float) = if (top) b.top else h - b.bottom
    private fun far(b: SeenBox, top: Boolean, h: Float) = if (top) b.bottom else h - b.top

    /**
     * Whether some text on [page] overlaps [zone] at one edge, and the distance of the text nearest that edge (among the
     * text that reaches into the zone). Text wholly outside the page as seen (a crop hid it) does not count, and of
     * text the edge cuts through only the part inside does: [apply] keeps the rest hidden.
     */
    private fun nearest(page: PageRoomInput, top: Boolean, zone: Zone): Float? {
        val h = page.seenHeight
        val reaching = page.text.filter { far(it, top, h) > 0f && near(it, top, h) < zone.hi + GAP_PT }
        val collides = reaching.any { far(it, top, h) > zone.lo - GAP_PT }
        return if (collides) reaching.minOf { near(it, top, h) }.coerceAtLeast(0f) else null
    }

    /** The plan for the whole document: one scale or strip for every page, however few collide. */
    fun plan(mode: RoomMode, pages: List<PageRoomInput>): RoomPlan {
        if (mode == RoomMode.OVERLAY) return RoomPlan()
        var scale = 1f
        var extTop = 0f
        var extBottom = 0f
        for (p in pages) {
            for (top in listOf(true, false)) {
                val zone = (if (top) p.topZone else p.bottomZone) ?: continue
                val n = nearest(p, top, zone) ?: continue
                val clearAt = zone.hi + GAP_PT
                val half = p.seenHeight / 2f
                // New nearest distance after scaling about the centre: half - (half - n) * s >= clearAt.
                val s = if (half - n <= 0f) 1f else ((half - clearAt) / (half - n)).coerceAtLeast(0f)
                scale = min(scale, s)
                val need = clearAt - n
                if (top) extTop = max(extTop, need) else extBottom = max(extBottom, need)
            }
        }
        if (extTop <= 0f && extBottom <= 0f) return RoomPlan()
        val floor = when (mode) {
            RoomMode.AUTO -> AUTO_FLOOR
            RoomMode.SHRINK -> SHRINK_FLOOR
            else -> 2f
        }
        return if (scale >= floor) RoomPlan(scale = scale.coerceAtMost(1f))
        else RoomPlan(extendTopPt = extTop, extendBottomPt = extBottom)
    }

    /** Applies [plan] to [page] in [doc]: scales the content and its annotations about the visible centre, or grows the page boxes. */
    fun apply(doc: PDDocument, page: PDPage, plan: RoomPlan) {
        if (plan.any) hideCroppedOffAnnotations(page)
        if (plan.shrinks) shrink(doc, page, plan.scale)
        if (plan.extends) extend(doc, page, plan)
    }

    /**
     * Sets the hidden flag on every note, link and form field that lies wholly outside the visible page: the clip in
     * [wrap] does not reach annotations, so they would come into view in the room that is made (or in the new margin of
     * [PdfPageFit]). Call it while the page still has its old box. Nothing is deleted and
     * a field keeps its answer. A pop-up window often lies beside the page, so it is only hidden along with its note.
     */
    internal fun hideCroppedOffAnnotations(page: PDPage) {
        val box = page.cropBox
        fun outside(annotation: COSDictionary): Boolean {
            val rect = (annotation.getDictionaryObject(COSName.RECT) as? COSArray)
                ?.takeIf { list -> list.size() >= 4 && (0 until 4).all { list.getObject(it) is COSNumber } }
                ?.let(::PDRectangle) ?: return false
            return rect.upperRightX <= box.lowerLeftX || rect.lowerLeftX >= box.upperRightX ||
                rect.upperRightY <= box.lowerLeftY || rect.lowerLeftY >= box.upperRightY
        }
        val list = page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray ?: return
        for (i in 0 until list.size()) {
            val annotation = list.getObject(i) as? COSDictionary ?: continue
            if (annotation.getNameAsString(COSName.SUBTYPE) == PDAnnotationPopup.SUB_TYPE || !outside(annotation)) continue
            annotation.setFlag(COSName.F, HIDDEN_FLAG, true)
            (annotation.getDictionaryObject(PDAnnotationPopup.SUB_TYPE) as? COSDictionary)
                ?.takeIf(::outside)?.setFlag(COSName.F, HIDDEN_FLAG, true)
        }
    }

    /**
     * Wraps the content of [page] in `q <move> <clip to the page as it was> … Q`. The clip is there because what the old
     * page hid outside its edge (Crop pages only hides it) must not come into view in the room that is made. As in
     * [PdfPageFit], a spare Q in the page's own content comes back to the moved and clipped state, not out of it.
     */
    private fun wrap(doc: PDDocument, page: PDPage, move: String) {
        val box = page.cropBox
        val (unopened, open) = PdfPageFit.stackBalanceOrNone(page)
        val before = "q\n" + move +
            listOf(box.lowerLeftX, box.lowerLeftY, box.width, box.height).joinToString(" ", transform = PdfPageFit::num) + " re W n\n" +
            "q\n".repeat(unopened)
        val after = "\n" + "Q\n".repeat(open + 1)
        fun stream(text: String) = PDStream(doc, text.toByteArray(Charsets.US_ASCII).inputStream())
        val streams = ArrayList<PDStream>()
        streams.add(stream(before))
        page.contentStreams.forEach { streams.add(it) }
        streams.add(stream(after))
        page.setContents(streams)
    }

    private fun shrink(doc: PDDocument, page: PDPage, s: Float) {
        val box = page.cropBox
        val cx = (box.lowerLeftX + box.upperRightX) / 2f
        val cy = (box.lowerLeftY + box.upperRightY) / 2f
        val e = cx * (1 - s)
        val f = cy * (1 - s)
        wrap(doc, page, listOf(s, 0f, 0f, s, e, f).joinToString(" ", transform = PdfPageFit::num) + " cm\n")
        for (annot in page.annotations) {
            annot.rectangle?.let {
                annot.rectangle = PDRectangle(
                    e + it.lowerLeftX * s, f + it.lowerLeftY * s,
                    (it.upperRightX - it.lowerLeftX) * s, (it.upperRightY - it.lowerLeftY) * s
                )
            }
            val quads = annot.cosObject.getDictionaryObject(COSName.getPDFName("QuadPoints")) as? COSArray
            if (quads != null) for (i in 0 until quads.size()) {
                val v = (quads.getObject(i) as? COSNumber)?.floatValue() ?: continue
                quads.set(i, com.tom_roush.pdfbox.cos.COSFloat(if (i % 2 == 0) e + v * s else f + v * s))
            }
        }
    }

    private fun extend(doc: PDDocument, page: PDPage, plan: RoomPlan) {
        wrap(doc, page, move = "")
        val rot = ((page.rotation % 360) + 360) % 360
        val crop = page.cropBox
        var llx = crop.lowerLeftX; var lly = crop.lowerLeftY; var urx = crop.upperRightX; var ury = crop.upperRightY
        val t = plan.extendTopPt
        val b = plan.extendBottomPt
        when (rot) {
            90 -> { llx -= t; urx += b }
            180 -> { lly -= t; ury += b }
            270 -> { urx += t; llx -= b }
            else -> { ury += t; lly -= b }
        }
        val grown = PDRectangle(llx, lly, urx - llx, ury - lly)
        val media = page.mediaBox
        page.mediaBox = PDRectangle(
            min(media.lowerLeftX, llx), min(media.lowerLeftY, lly),
            max(media.upperRightX, urx) - min(media.lowerLeftX, llx), max(media.upperRightY, ury) - min(media.lowerLeftY, lly)
        )
        page.cropBox = grown
    }
}
