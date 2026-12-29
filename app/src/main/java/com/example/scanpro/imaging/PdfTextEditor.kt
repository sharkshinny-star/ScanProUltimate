package com.example.scanpro.imaging

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorN
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorSpace
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceCMYKColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceGrayColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceRGBColor
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDTransparencyGroup
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.RunStyle
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Edit PDF text (F193): change the words on a PDF's pages and keep its look.
 *
 * The page is read the way text extraction reads it, and its letters are gathered into [Span]s: runs on one line in one
 * font and size. An edit really takes the old letters out of the page (they are cut from the page's own drawing
 * instructions, with a matching gap left so everything after them stays where it was), so the old words can no longer
 * be found, copied or uncovered. The new words are then written in the same place, size, colour and slant:
 *  - in the PDF's own font when it holds every letter needed (fonts in PDFs are often cut down to the letters the page
 *    used, so a new letter may be missing);
 *  - else in another weight of that font already on the page (the bold one, say, when bold was asked for);
 *  - else in the closest standard font (sans, serif or monospaced, bold and italic as asked);
 *  - else in a font from the phone that covers the script.
 * Letters drawn inside a nested drawing (a form XObject) are cut out too: the drawing is first drawn into the page's own
 * content ([PdfFormInliner]). Where that can't be done (a transparency group, say) they are covered with a box of the
 * colour behind them, and the outcome says so. Words this app drew as shapes earlier are marked ([SHAPED_TAG]) and edit
 * like any other line.
 *
 * Pure PDFBox and Kotlin, no Android, so it is unit tested on the desktop JVM.
 */
internal object PdfTextEditor {
    /**
     * The font asked for: the PDF's own, a standard PDF font (sans, serif, monospaced: nothing is embedded for these),
     * or one of the fonts the app carries, which is embedded in the PDF (only the letters used).
     */
    enum class Family {
        ORIGINAL, SANS, SERIF, MONO, ROBOTO, INTER, GELASIO, MONTSERRAT,
        ARIMO, TINOS, CARLITO, CALADEA, OPEN_SANS, POPPINS, DANCING_SCRIPT;

        /** True for a font the app carries as a file. */
        val carried: Boolean get() = this != ORIGINAL && this != SANS && this != SERIF && this != MONO
    }

    /** Gives a carried font ([Family.carried]) for a document, in the weight and slant asked for; null if it has none. */
    fun interface FontSource {
        fun load(doc: PDDocument, family: Family, bold: Boolean, italic: Boolean): PDFont?
    }

    /**
     * Where the new words sit in the place the old ones had: starting where they started, centred on it, or ending
     * where they ended (a column of amounts stays lined up on the right). For new text: starting at, centred on or
     * ending at the point tapped. With wrapping, within the width the lines are broken to.
     */
    enum class Align { LEFT, CENTRE, RIGHT, JUSTIFY }

    /** A marker before each paragraph of the text: a dot, its number, or an empty tick box. */
    enum class ListStyle { NONE, BULLET, NUMBER, CHECK }

    /** Small text set below the line (the 2 in H2O) or above it (the 2 in m2). */
    enum class Script { NONE, SUB, SUPER }

    /**
     * Text on one line in one font and size. [left], [top], [right] and [bottom] are display points from the page's
     * top-left corner (text extraction's adjusted coordinates, as the Redact tool uses); [colour] is 0xRRGGBB.
     */
    data class Span(
        val page: Int,
        val index: Int,
        val text: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val fontName: String,
        val fontSize: Float,
        val bold: Boolean,
        val italic: Boolean,
        val colour: Int,
        /**
         * Text drawn invisibly (rendering mode 3 or 7): the hidden layer OCR puts over a scanned photo so its words can
         * be found and copied. The words seen are pixels of the photo, so this text can't be edited: [apply] skips it.
         */
        val invisible: Boolean = false,
        /**
         * The line's own character spacing (Tc) and word spacing (Tw), in points, and its horizontal scaling (Tz), in
         * per cent. New words in place of the line's are set with the same, so a tracked heading, a justified line or
         * condensed table text keeps its width behaviour (B3).
         */
        val charSpacing: Float = 0f,
        val wordSpacing: Float = 0f,
        val horizontalScaling: Float = 100f,
        /**
         * Words this app drew earlier as shapes (Tamil, Hindi, Arabic: see [Shaper]) with their invisible text over them
         * (M1). Both are marked in the page's content ([SHAPED_TAG]), so they are edited and deleted as one line: the
         * shapes and the invisible words go together. Its rows are one span, [text] holding a line break between them.
         */
        val shaped: Boolean = false,
    )

    /**
     * Replace span [index] on [page] with [text] (empty removes it). [colour] null keeps the span's own (0xRRGGBB).
     * An [index] of [NEW] adds [text] as new words starting at [x], [y]: the baseline's left end in display points from
     * the shown page's top-left; Same as PDF then means the font of the nearest text on the page.
     */
    data class Edit(
        val page: Int,
        val index: Int,
        val text: String,
        val family: Family = Family.ORIGINAL,
        val bold: Boolean,
        val italic: Boolean,
        val size: Float,
        val colour: Int? = null,
        val x: Float = 0f,
        val y: Float = 0f,
        val align: Align = Align.LEFT,
        /**
         * Break a line too long for its place onto further lines below, at spaces: up to the next text on the same
         * line (the next column or table cell) or else the right edge of the page's text (never narrower than the old
         * words were). A line break typed in [text] always starts a new line. Off, a changed line that would run into
         * the next column is set smaller to fit, down to half its size, and only then broken there (B4).
         */
        val wrap: Boolean = false,
        /** Moved from where it would sit by this much, in display points: right and down are positive. */
        val dx: Float = 0f,
        val dy: Float = 0f,
        val underline: Boolean = false,
        val strike: Boolean = false,
        /** A marker colour behind the words (0xRRGGBB), or none. */
        val highlight: Int? = null,
        /** Baseline to baseline, in font sizes, when the text takes more than one line. */
        val lineSpacing: Float = LINE_SPACING,
        /**
         * Extra room after every letter, in points (negative brings them closer). For a line already on the page it is
         * added to the line's own character spacing ([Span.charSpacing]), whose word spacing and horizontal scaling are
         * kept too; 0 keeps the line's spacing as it was.
         */
        val letterSpacing: Float = 0f,
        /**
         * When the new text of a line takes more room downwards than the one line it had, the lines of text below it in
         * the same column move down to make room, as far as the first gap that takes it up (pictures and ruled lines
         * are not moved, and nothing is pushed off the page).
         */
        val pushBelow: Boolean = true,
        val list: ListStyle = ListStyle.NONE,
        val script: Script = Script.NONE,
        /** Room kept clear at the start and end of each line, in points. */
        val indentLeft: Float = 0f,
        val indentRight: Float = 0f,
        /** Room above the first line and below each paragraph (a typed line break ends one), in points. */
        val spaceBefore: Float = 0f,
        val spaceAfter: Float = 0f,
        /** Tells pieces of added text on one page apart; 0 for a changed line. */
        val id: Int = 0,
        /**
         * The other lines of a paragraph this edit replaces as one block (span indices on [page], see [paragraphOf]):
         * their words are cut out too, [text] is laid out again at the paragraph's width from [index]'s place, and
         * the lines below the paragraph move down when it now takes more room (never up). Empty for one line.
         */
        val joined: List<Int> = emptyList(),
        /**
         * Document mode (R2): the styles of [text] by range, so one edit mixes bold, italic, colour and size (each range
         * gets its own Tf and rg). Only for new text ([NEW]): it is laid out by [com.example.scanpro.imaging.doc.DocLayout]
         * from ([x], [y]) (the first line's left end on its baseline), at [width] when that is over 0, else on one line.
         * Empty: the edit's own style throughout, as before.
         */
        val runs: List<StyledRange> = emptyList(),
        /** For new text: the width to break lines at and to align in (0: as before, up to the next text or the page's text edge). */
        val width: Float = 0f,
        /** For [runs]: the first line's extra indent (negative hangs), and the list marker as printed ("•", "3."). */
        val firstIndent: Float = 0f,
        val marker: String = "",
        /** For [runs]: extra room at each space in points (a justified line set one line per edit), and Tz in per cent. */
        val wordSpacing: Float = 0f,
        val scaling: Float = 100f,
        /** For [runs]: stretch the last line too (a justified paragraph cut where it continues on the next page). */
        val justifyLast: Boolean = false,
        /** For [runs]: the page whose fonts the run styles name ([RunStyle.fontRef]); -1 for [page] itself. */
        val fontsFrom: Int = -1,
        /**
         * Document mode on a scan (R6): cut hidden OCR words ([Span.invisible]) too, with an empty [text]. They are taken
         * out of the content like any other letters (never covered: a box would hide the photo); the caller writes the
         * new words and paints the photo's old ink out itself ([com.example.scanpro.imaging.doc.DocScanPatch]).
         */
        val cutHidden: Boolean = false
    ) {
        val isNew: Boolean get() = index == NEW
    }

    /** Characters [start] until [end] of an [Edit.text] drawn in [style] (document mode, R2). */
    data class StyledRange(val start: Int, val end: Int, val style: RunStyle)

    /**
     * Lines [spans] (indices on [page]) that are not edited moved down by [dy] display points (up when negative), their
     * own letters kept exactly (each show-text instruction is written again with a text rise). Generalises
     * [Edit.pushBelow] from the lines under one edit to whole blocks (document mode reflow, R2).
     */
    data class BlockShift(val page: Int, val spans: List<Int>, val dy: Float)

    /** The [Edit.index] of new text added to a page. */
    const val NEW = -1

    /**
     * [sameFont]: edits written in the PDF's own font (or its other weight); [similarFont]: in a substitute; [skipped]:
     * edits left out and their line left as it was (no font on the phone can draw the new text, or the line is gone).
     */
    data class Outcome(
        val applied: Int,
        val sameFont: Int,
        val similarFont: Int,
        val covered: Int,
        val skipped: Int = 0,
        /** Where each edit's words now are, for an editor to mark and to open again. */
        val placed: List<Placed> = emptyList(),
        /** Lines that were not edited but moved down to make room: page and span index to the points moved. */
        val moved: Map<Pair<Int, Int>, Float> = emptyMap(),
        /** Edits drawn as shapes by a [Shaper] (they look right but are no longer text in the PDF). */
        val shaped: Int = 0,
        /** The edits whose old words could not be cut out and are covered with a box instead (they stay in the file). */
        val coveredEdits: List<Edit> = emptyList(),
        /** Edits too long for their column even at half size, cut off at its edge ([fit], m2). */
        val clipped: Int = 0,
        /**
         * Other pages (0-based) that draw a drawing whose words an edit cut on its own page: the old words stay in the file
         * there (M2). [sharedElsewhere]: still in the file through something else that uses the drawing.
         */
        val sharedPages: Set<Int> = emptySet(),
        val sharedElsewhere: Boolean = false,
        /** For each page edited, the names (in its resources) of the drawings drawn into its own content. */
        val drawnIn: Map<Int, Set<String>> = emptyMap()
    )

    /** The box of [edit]'s words as drawn, in display points from the shown page's top-left. */
    data class Placed(
        val edit: Edit, val left: Float, val top: Float, val right: Float, val bottom: Float,
        /** For words drawn as shapes: the number that marks them in the page's content ([SHAPED_TAG]), else 0. */
        val mark: Int = 0,
        /** For words that do not read across the shown page (a line up the side, say): how they read ([Along]), else null. */
        val along: Along? = null
    )

    /**
     * Words that read along the page as if it were turned by [rotation] (0, 90, 180 or 270, as a page's /Rotate) rather
     * than as it is shown: their box ([left], [top], [right], [bottom]) as display points of the page so turned, where
     * they read across (m9).
     */
    data class Along(val rotation: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /**
     * The marked-content tag around words drawn as shapes and around their invisible text (M1), with an /Id property
     * that ties the two together. The shapes' property list also holds how they were drawn: /Size, /Colour, /Bold,
     * /Italic and /X, /Y (the first row's start on its baseline, in the page's own coordinates). Never the words.
     */
    const val SHAPED_TAG = "ScanProShaped"

    /**
     * Draws scripts whose letters join and reorder (Hindi, Kannada, Malayalam, Tamil, Telugu, Arabic and others), which
     * PDFBox cannot set properly: the phone shapes the words and hands back their outlines. Sizes are for text of size 1.
     */
    interface Shaper {
        fun width(text: String, family: Family, bold: Boolean, italic: Boolean): Float

        /** Closed outlines as x0, y0, x1, y1…: x along the baseline from the start of [text], y upwards. */
        fun outline(text: String, family: Family, bold: Boolean, italic: Boolean): List<FloatArray>
    }

    /** True when [text] holds letters of a script that needs a [Shaper] to look right. */
    fun needsShaping(text: String): Boolean = text.any { it.code in 0x0590..0x109F || it.code in 0x1780..0x17FF }

    /** Every span on page [pageIndex] (0-based), in reading order. */
    fun spans(doc: PDDocument, pageIndex: Int): List<Span> = analyse(doc, pageIndex).spans.map { it.span }

    /**
     * A piece of a [TextLine]: one span, or the part of one between wide gaps (a table's cells drawn in one go), with
     * its own box in display points. [spaceBefore] says a space reads between it and the run before.
     */
    data class LineRun(
        val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val span: Span,
        val spaceBefore: Boolean = false
    ) {
        /** The baseline its letters stand on. */
        val baseline: Float get() = bottom - 0.25f * span.fontSize.coerceAtLeast(1f)
    }

    /**
     * Words on one baseline that read as one phrase (document mode, R1): spans of any style next to one another, joined
     * where the gap is under [JOIN_GAP_EM] of the font size. So a line set word by word, or with a bold word inside it,
     * is one line, while table cells and columns, a wide gap apart, stay separate lines.
     */
    data class TextLine(val page: Int, val runs: List<LineRun>, val baseline: Float) {
        val left: Float get() = runs.minOf { it.left }
        val top: Float get() = runs.minOf { it.top }
        val right: Float get() = runs.maxOf { it.right }
        val bottom: Float get() = runs.maxOf { it.bottom }
        val text: String get() = buildString { runs.forEachIndexed { i, r -> if (i > 0 && r.spaceBefore) append(' '); append(r.text) } }
        /** The size most of the line's letters are drawn at. */
        val size: Float get() = runs.groupBy { it.span.fontSize }.maxByOrNull { (_, rs) -> rs.sumOf { it.text.length } }?.key ?: 12f
        val invisible: Boolean get() = runs.all { it.span.invisible }
        val shaped: Boolean get() = runs.any { it.span.shaped }
    }

    /** Gap (in font sizes) under which neighbouring words on one baseline belong to one line. */
    const val JOIN_GAP_EM = 1.0f

    /** The lines of page [pageIndex] (0-based), top to bottom and left to right on each baseline. */
    fun lines(doc: PDDocument, pageIndex: Int, joinGapEm: Float = JOIN_GAP_EM): List<TextLine> {
        val analysis = analyse(doc, pageIndex)
        return joinLines(pageIndex, analysis.spans.flatMap { piecesOf(it, analysis.shape.rotation, joinGapEm) }, joinGapEm)
    }

    /** [pieces] (from any source: a page's spans, OCR words) made [TextLine]s, as [lines] does. */
    fun joinLines(pageIndex: Int, pieces: List<LineRun>, joinGapEm: Float = JOIN_GAP_EM): List<TextLine> {
        fun baselineOf(r: LineRun) = r.baseline
        val sorted = pieces.sortedWith(compareBy({ baselineOf(it) }, { it.left }))
        // Bands of pieces whose baselines agree within a fifth of the size.
        val bands = ArrayList<MutableList<LineRun>>()
        for (piece in sorted) {
            val band = bands.lastOrNull()
            val tolerance = 0.2f * piece.span.fontSize.coerceAtLeast(1f)
            if (band != null && abs(baselineOf(band.first()) - baselineOf(piece)) <= maxOf(tolerance, 1f)) band += piece else bands += mutableListOf(piece)
        }
        val out = ArrayList<TextLine>()
        for (band in bands) {
            band.sortBy { it.left }
            var current = ArrayList<LineRun>()
            fun flush() {
                if (current.isNotEmpty()) out += TextLine(pageIndex, current, current.map { baselineOf(it) }.average().toFloat())
                current = ArrayList()
            }
            for (piece in band) {
                val previous = current.lastOrNull()
                if (previous == null) { current += piece.copy(spaceBefore = false); continue }
                val size = maxOf(previous.span.fontSize, piece.span.fontSize).coerceAtLeast(1f)
                val gap = piece.left - previous.right
                val apart = previous.span.invisible != piece.span.invisible || previous.span.shaped || piece.span.shaped
                if (apart || gap > joinGapEm * size || gap < -size) { flush(); current += piece.copy(spaceBefore = false); continue }
                val spaced = gap > 0.12f * size && !previous.text.endsWith(' ') && !piece.text.startsWith(' ')
                current += piece.copy(spaceBefore = spaced)
            }
            flush()
        }
        return out.sortedWith(compareBy({ it.top }, { it.left }))
    }

    /** [data]'s span as runs, cut where its letters are more than [gapEm] sizes apart (only text that reads upright on the page as shown). */
    private fun piecesOf(data: SpanData, rotation: Int, gapEm: Float): List<LineRun> {
        val span = data.span
        val whole = listOf(LineRun(span.text, span.left, span.top, span.right, span.bottom, span))
        val chars = data.chars ?: return whole
        val first = data.positions.firstOrNull() ?: return whole
        if (span.shaped || first.dir != rotation.toFloat() || chars.size != span.text.length) return whole
        val size = span.fontSize.coerceAtLeast(1f)
        val dx = span.left - first.xDirAdj
        val out = ArrayList<LineRun>()
        var start = 0
        var pieceLeft = Float.NaN
        var previousEnd = Float.NaN
        fun emit(end: Int) {
            val text = span.text.substring(start, end).trim()
            if (text.isNotEmpty() && !pieceLeft.isNaN()) out += LineRun(text, pieceLeft + dx, span.top, previousEnd + dx, span.bottom, span)
        }
        // A list marker at the start ("• words", "1. words") is a run of its own, so where the words after it start is known.
        val markerLength = com.example.scanpro.imaging.doc.DocExtractor.listMarker(span.text)?.second?.length ?: 0
        var afterMarker = -1
        if (markerLength in 1 until chars.size) {
            val end = (markerLength - 1 downTo 0).firstOrNull { !span.text[it].isWhitespace() && chars[it] != null }?.let { chars[it] }
            val words = chars[markerLength]
            if (end != null && words != null && words.xDirAdj - (end.xDirAdj + end.widthDirAdj) > 0.15f * size) afterMarker = markerLength
        }
        for (i in chars.indices) {
            val p = chars[i] ?: continue
            if (i < afterMarker && span.text[i].isWhitespace()) continue
            if (i == afterMarker) {
                emit(i)
                start = i
                pieceLeft = Float.NaN
            } else if (!previousEnd.isNaN() && p.xDirAdj - previousEnd > gapEm * size) {
                emit(i)
                start = i
                pieceLeft = Float.NaN
            }
            if (pieceLeft.isNaN()) pieceLeft = p.xDirAdj
            previousEnd = maxOf(if (previousEnd.isNaN() || start == i) p.xDirAdj + p.widthDirAdj else previousEnd, p.xDirAdj + p.widthDirAdj)
        }
        emit(span.text.length)
        if (out.size <= 1) return whole
        // The span's own box is wider than its letters (it spans their outer corners); keep its outer edges.
        out[0] = out[0].copy(left = span.left)
        out[out.lastIndex] = out.last().copy(right = span.right)
        return out
    }

    /**
     * The colour behind boxes on a page, for the box drawn over words that can't be cut out (W2-A): a white box on a
     * coloured header showed where the words were. [boxes] are display points (left, top, right, bottom); the answer
     * has one 0xRRGGBB colour per box, or null where it can't tell (then white is used).
     */
    fun interface Background {
        fun colours(doc: PDDocument, pageIndex: Int, boxes: List<FloatArray>): List<Int?>
    }

    /**
     * Applies [edits] to [doc] in place. Edits naming a span that is no longer there are skipped. [unicodeFont] gives a
     * font for text no standard font can show (null when there is none). On a page with edits, the nested drawings
     * (form XObjects) that hold letters to cut are first drawn into the page's own content ([PdfFormInliner]), so those
     * letters are cut out too; where that can't be done they are covered with a box of [background]'s colour.
     */
    fun apply(
        doc: PDDocument, edits: List<Edit>, unicodeFont: (PDDocument) -> PDFont? = { null }, shaper: Shaper? = null, fonts: FontSource? = null,
        background: Background? = null, shifts: List<BlockShift> = emptyList(), rich: RichFonts? = null
    ): Outcome {
        // Each carried font is loaded into the document once, however many edits use it.
        val loaded = HashMap<Triple<Family, Boolean, Boolean>, PDFont?>()
        val carried: (Family, Boolean, Boolean) -> PDFont? = { family, bold, italic ->
            if (fonts == null || !family.carried) null
            else loaded.getOrPut(Triple(family, bold, italic)) { runCatching { fonts.load(doc, family, bold, italic) }.getOrNull() }
        }
        var applied = 0
        var same = 0
        var similar = 0
        var covered = 0
        var skipped = 0
        var shaped = 0
        var clipped = 0
        val coveredEdits = ArrayList<Edit>()
        val placed = ArrayList<Placed>()
        val moved = HashMap<Pair<Int, Int>, Float>()
        val sharedPages = HashSet<Int>()
        var sharedElsewhere = false
        val drawnIn = HashMap<Int, Set<String>>()
        val inlined = ArrayList<Pair<PDPage, PdfFormInliner.Report>>()
        var unicode: PDFont? = null
        var unicodeLoaded = false
        val unicodeOnce: () -> PDFont? = {
            if (!unicodeLoaded) { unicode = runCatching { unicodeFont(doc) }.getOrNull(); unicodeLoaded = true }
            unicode
        }
        val fontsForRuns: RichFonts by lazy { rich ?: RichFonts(doc, unicodeFont, shaper, fonts) }
        val shiftsByPage = shifts.groupBy { it.page }
        for (pageIndex in (edits.map { it.page } + shiftsByPage.keys).toSortedSet()) {
            val pageEdits = edits.filter { it.page == pageIndex }
            val pageShifts = shiftsByPage[pageIndex].orEmpty()
            if (pageIndex !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(pageIndex)
            val report = PdfFormInliner.Report()
            val analysis = inlineForms(doc, page, pageIndex, analyse(doc, pageIndex), pageEdits, report)
            if (report.forms.isNotEmpty()) { drawnIn[pageIndex] = report.names.toSet(); inlined += page to report }
            val removal = HashMap<Int, MutableSet<Int>>()
            val opsOfEdit = HashMap<Edit, MutableSet<Int>>()
            val needsCover = HashSet<Edit>()
            // Words drawn as shapes earlier that the edits replace or delete: their marked shapes and invisible text go (M1).
            val dropMarks = HashSet<Int>()
            val chosen = ArrayList<Planned>()
            val additions = pageEdits.filter { it.isNew && it.text.isNotBlank() }
            // A line that is part of a paragraph edited as one block belongs to that edit, not to one of its own.
            val inBlocks = pageEdits.filterNot { it.isNew }.flatMap { it.joined }.toSet()
            for (edit in pageEdits.filterNot { it.isNew || (it.joined.isEmpty() && it.index in inBlocks) }.distinctBy { it.index }) {
                val data = analysis.spans.getOrNull(edit.index)
                // The font is chosen before anything is cut: a line whose new text no font can draw is left as it was,
                // rather than cut out and not written back.
                val choice = if (data == null || edit.text.isEmpty()) null else chooseFont(page, data, edit, unicodeOnce, shaper, carried)
                // Hidden OCR text: cutting it would change nothing seen, and drawing new words would put them over the
                // photo of the old ones. Left as it was.
                if (data == null || (data.span.invisible && !edit.cutHidden) || (edit.text.isNotEmpty() && choice == null)) { skipped++; continue }
                val joined = edit.joined.filter { it != edit.index }.mapNotNull { analysis.spans.getOrNull(it) }.filterNot { it.span.invisible && !edit.cutHidden }
                val plan = Planned(edit, data, choice, analysis, joined)
                chosen += plan
                val ops = opsOfEdit.getOrPut(edit) { HashSet() }
                plan.lines.mapNotNullTo(dropMarks) { it.shaped?.id }
                for (glyph in plan.lines.filter { it.shaped == null }.flatMap { glyphsOf(analysis, it) }) {
                    val ref = glyph.ref
                    if (ref == null) { needsCover += edit; continue }
                    removal.getOrPut(ref.op) { HashSet() } += ref.glyph
                    ops += ref.op
                }
            }
            if (chosen.isEmpty() && additions.isEmpty() && pageShifts.isEmpty()) continue
            // Lines pushed down by text that now takes more room, top of the page first so pushes add up.
            val push = HashMap<Int, Float>()
            // Whole blocks moved by document mode's reflow (R2): the same text rise, up or down.
            for (shift in pageShifts) for (index in shift.spans.distinct()) {
                if (index in analysis.spans.indices && shift.dy != 0f) push[index] = (push[index] ?: 0f) + shift.dy
            }
            for (plan in chosen.sortedBy { it.data.span.top }) {
                val block = plan.block ?: continue
                // A paragraph already took the room down to its last line: only what reaches past that pushes.
                val extra = block.advance - plan.drawn.size.coerceIn(1f, 400f) * plan.drawn.lineSpacing - plan.height
                if (!plan.edit.pushBelow || extra < 0.5f || !plan.across) continue
                val bottom = plan.lines.last()
                for (below in linesBelow(analysis, bottom, maxOf(plan.box, plan.data.span.right - plan.data.span.left) + plan.data.span.left - bottom.span.left, extra)) {
                    if (below in plan.lines) continue
                    push[below.span.index] = (push[below.span.index] ?: 0f) + extra
                }
            }
            val edited = chosen.flatMap { plan -> plan.lines.map { it.span.index } }.toSet()
            val rises = HashMap<Int, MutableMap<Int, Float>>()
            val opsOfPushed = HashMap<Int, MutableSet<Int>>()
            for ((index, amount) in push) {
                if (index in edited) continue
                val data = analysis.spans[index]
                // Words drawn as shapes can't be lowered with a text rise (their shapes are not text): left where they are.
                if (data.shaped != null) continue
                val m = data.positions.first().textMatrix
                val up = hypot(m.shearX, m.scaleY)
                val firstSize = data.positions.firstNotNullOfOrNull { analysis.glyphOf[it]?.ref }?.let { analysis.ops[it.op]?.fontSize } ?: 0f
                if (up < 1e-6f || firstSize == 0f) continue
                for (glyph in glyphsOf(analysis, data)) {
                    val ref = glyph.ref ?: continue
                    val size = analysis.ops[ref.op]?.fontSize ?: continue
                    // Text rise is measured in the text's own units: the points wanted, over how far one unit reaches.
                    rises.getOrPut(ref.op) { HashMap() }[ref.glyph] = -amount * (if (size < 0f) -1f else 1f) * abs(firstSize) / up
                    opsOfPushed.getOrPut(index) { HashSet() } += ref.op
                }
            }
            // Words the edits take off the page, for the tagged PDF's alternative texts that may repeat them (B16).
            // Words written back as new text on the page (document mode re-lays a paragraph as new text) are not gone.
            val gone = goneWords(chosen.flatMap { plan -> plan.lines.map { it.span.text } }, chosen.map { it.edit.text } + additions.map { it.text })
            val failed = if (removal.isEmpty() && rises.isEmpty() && dropMarks.isEmpty()) emptySet()
            else rewrite(doc, page, removal, rises, analysis.ops, gone, dropMarks)
            for ((edit, ops) in opsOfEdit) if (ops.any { it in failed }) needsCover += edit
            for ((index, ops) in opsOfPushed) if (ops.none { it in failed }) moved[pageIndex to index] = push.getValue(index)
            // The colour behind each line to cover, read before anything is drawn over the page.
            val toCover = chosen.filter { it.edit in needsCover }.flatMap { it.lines }
            val coverColours = if (toCover.isEmpty() || background == null) emptyList()
            else runCatching { background.colours(doc, pageIndex, toCover.map { floatArrayOf(it.span.left, it.span.top, it.span.right, it.span.bottom) }) }
                .getOrDefault(emptyList())
            val colourOf = toCover.withIndex().associate { (i, line) -> line to (coverColours.getOrNull(i) ?: 0xFFFFFF) }
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                for (plan in chosen) {
                    val (edit, data, choice) = plan
                    if (edit in needsCover) {
                        // Hidden words that could not be cut are not boxed over a photo: the caller is told instead.
                        if (!edit.cutHidden) plan.lines.forEach { cover(stream, it, colourOf[it] ?: 0xFFFFFF) }
                        covered++
                        coveredEdits += edit
                    }
                    val block = plan.block
                    if (choice == null || block == null) { applied++; continue }
                    val mark = if (choice.shaper != null) newMark() else 0
                    draw(stream, plan, block, push[data.span.index] ?: 0f, mark)?.let { placed += placedOf(edit, it, analysis.shape, mark, plan.along) }
                    if (plan.clip != null) clipped++
                    applied++
                    if (choice.shaper != null) shaped++
                    if (choice.same) same++ else similar++
                }
                for (addition in additions) {
                    if (addition.runs.isNotEmpty()) {
                        // Document mode: styled runs laid out by DocLayout, each run in its own font (R2).
                        val bounds = runCatching { drawRich(stream, analysis.shape, addition, fontsForRuns) }.getOrNull()
                        if (bounds == null) { skipped++; continue }
                        placed += placedOf(addition, bounds, analysis.shape)
                        applied++
                        same++
                        continue
                    }
                    // The nearest line's font stands for "the PDF's font" here, and its colour when none was chosen.
                    val near = analysis.spans.minByOrNull { distance(it.span, addition.x, addition.y) }
                    val choice = near?.let { chooseFont(page, it, addition, unicodeOnce, shaper, carried) }
                        ?: chooseStandard(null, addition, unicodeOnce, shaper, carried)
                    if (choice == null) { skipped++; continue }
                    val (ux, uy, vx, vy) = analysis.shape.upright()
                    val (ox, oy) = analysis.shape.toPage(addition.x + addition.dx, addition.y + addition.dy)
                    // Wrapping stops before the next text on the line tapped (a column or cell), else at the page's text edge.
                    val wrapWidth = if (addition.width > 0f) addition.width
                    else if (!addition.wrap) null
                    else nextAfter(analysis, addition)?.let { (it - addition.x).coerceAtLeast(addition.size * 2f) }
                        ?: (rightEdge(analysis) - addition.x).coerceAtLeast(MIN_WRAP_WIDTH)
                    val spacing = Spacing(addition.letterSpacing, 0f, 1f)
                    val block = plan(addition, choice, box = wrapWidth ?: 0f, wrapWidth = wrapWidth, spacing = spacing)
                    val mark = if (choice.shaper != null) newMark() else 0
                    drawBlock(stream, block, addition, choice, addition.colour ?: near?.span?.colour ?: 0, ux, uy, vx, vy, ox, oy, spacing, mark)
                        ?.let { placed += placedOf(addition, it, analysis.shape, mark) }
                    applied++
                    if (choice.shaper != null) shaped++
                    if (choice.same) same++ else similar++
                }
            }
        }
        // Once every page is done (another page edited may have drawn in the same form): forms drawn in leave the file
        // unless something still draws them (M2).
        for ((page, report) in inlined) runCatching { PdfFormInliner.forget(doc, page, report) }.getOrNull()?.let { shared ->
            sharedPages += shared.pages
            sharedElsewhere = sharedElsewhere || shared.elsewhere
        }
        return Outcome(applied, same, similar, covered, skipped, placed, moved, shaped, coveredEdits, clipped, sharedPages, sharedElsewhere, drawnIn)
    }

    /**
     * [analysis] of [page] after the nested drawings holding letters that [edits] cut were drawn into the page's own
     * content (W2-A), read again; or [analysis] itself when there are none, or drawing them in failed or would change
     * what the page's lines read (then the page is put back exactly as it was and those letters are covered).
     */
    private fun inlineForms(doc: PDDocument, page: PDPage, pageIndex: Int, analysis: PageAnalysis, edits: List<Edit>, report: PdfFormInliner.Report): PageAnalysis {
        val forms = HashSet<Int>()
        for (edit in edits) {
            if (edit.isNew) continue
            val lines = (listOf(edit.index) + edit.joined).mapNotNull { analysis.spans.getOrNull(it) }.filter { it.shaped == null && (!it.span.invisible || edit.cutHidden) }
            for (line in lines) for (glyph in glyphsOf(analysis, line)) if (glyph.ref == null && glyph.form >= 0) forms += glyph.form
        }
        if (forms.isEmpty()) return analysis
        val before = PdfFormInliner.Snapshot(page)
        val trial = PdfFormInliner.Report()
        val drawn = runCatching { PdfFormInliner.inline(doc, page, forms, trial) }.getOrDefault(0)
        if (drawn == 0) { before.restore(); return analysis }
        val again = runCatching { analyse(doc, pageIndex) }.getOrNull()
        val same = again != null && again.spans.size == analysis.spans.size && again.spans.zip(analysis.spans).all { (a, b) ->
            a.span.text == b.span.text && abs(a.span.left - b.span.left) < 0.5f && abs(a.span.top - b.span.top) < 0.5f
        }
        if (again == null || !same) { before.restore(); return analysis }
        // Kept: what was drawn in is reported, for tidying shared resources and telling the user (M2).
        report.names += trial.names
        report.forms += trial.forms
        report.withText += trial.withText
        return again
    }

    /** One edit of a line already on the page, with its font and the lines its new words make. */
    private class Planned(val edit: Edit, val data: SpanData, val choice: FontChoice?, analysis: PageAnalysis, joined: List<SpanData> = emptyList()) {
        operator fun component1() = edit
        operator fun component2() = data
        operator fun component3() = choice
        private val first = data.positions.first()
        private val last = data.positions.last()
        val matrix: Matrix = first.textMatrix
        val along = unit(matrix.scaleX, matrix.shearY)
        val up = unit(matrix.shearX, matrix.scaleY)
        /** How long the old words were along their baseline: the place the new ones are aligned in. */
        val old: Float = if (data.shaped != null) shapedLength(data) else along?.let { (ux, uy) ->
            ((last.textMatrix.translateX - matrix.translateX) * ux + (last.textMatrix.translateY - matrix.translateY) * uy + last.widthDirAdj).coerceAtLeast(0f)
        } ?: 0f
        /** True when the line reads across the page as shown (not up the side or at an angle). */
        val across: Boolean = along?.let { (ux, uy) ->
            val (ax, ay) = analysis.shape.toDisplay(0f, 0f)
            val (bx, by) = analysis.shape.toDisplay(ux, uy)
            bx - ax > 0.99f && abs(by - ay) < 0.1f
        } ?: false
        /** The lines the edit replaces, top first: its own and, for a paragraph, the rest of it. */
        val lines: List<SpanData> = (listOf(data) + joined).distinct().sortedBy { it.span.top }
        /** How far the paragraph's last line sits below its first, in display points (0 for one line). */
        val height: Float = if (across) (lines.last().span.top - data.span.top).coerceAtLeast(0f) else 0f
        /**
         * How far along the line the next text to its right on the same line starts (the next column or table cell),
         * less a little room; never less than [old]. Null when there is none, for a paragraph, for a line moved by
         * hand, and for a line that does not read across the page (B4).
         */
        val limit: Float? = if (!across || joined.isNotEmpty() || edit.dx != 0f || edit.dy != 0f) null else neighbour(analysis, data, lines)
        /**
         * For a right-aligned or centred edit, which grows to the left too: how far along the line (negative, from its
         * left end) the text before it on the same line ends, plus a little room (m1). Null as for [limit], and for an
         * edit that starts at the line's left end.
         */
        val leftLimit: Float? = if (!across || joined.isNotEmpty() || edit.dx != 0f || edit.dy != 0f || (edit.align != Align.RIGHT && edit.align != Align.CENTRE)) null
        else neighbour(analysis, data, lines, right = false)
        // Wrapping goes up to the next text on the same line, or else the right edge of the page's text; a line at an
        // angle keeps to the length it had. A paragraph wraps at its own width, so it stays in its column.
        val wrapWidth: Float? = if (joined.isNotEmpty()) {
            if (across) maxOf(lines.maxOf { it.span.right } - data.span.left, MIN_WRAP_WIDTH) else maxOf(old, MIN_WRAP_WIDTH)
        } else if (!edit.wrap) null
        else if (limit != null) maxOf(old, limit)
        else if (across) maxOf(old, rightEdge(analysis) - data.span.left, MIN_WRAP_WIDTH) else maxOf(old, MIN_WRAP_WIDTH)
        val box: Float = wrapWidth ?: old
        val shape = analysis.shape
        /** The line's own spacing and scaling, with the letter spacing asked for on top (B3). */
        val spacing = Spacing(
            data.span.charSpacing + edit.letterSpacing, data.span.wordSpacing, scaleOf(data.span.horizontalScaling),
            // The line's own kerning for the letters kept, when they are drawn in its own font (one line only, B5).
            kern = choice?.font?.takeIf { joined.isEmpty() && choice.shaper == null && it === data.positions.first().font }
                ?.let { kernOf(data, edit.text, it) }
        )
        private val fitted: Fitted? =
            if (choice == null || along == null || up == null) null else fit(edit, choice, box, wrapWidth, spacing, limit, leftLimit)
        /** [edit] as drawn: smaller when its words were made to fit before the next column ([fit]). */
        val drawn: Edit = fitted?.edit ?: edit
        val block: Block? = fitted?.block
        /** Where along the line the words are cut off ([fit], m2), or null. */
        val clip: FloatArray? = fitted?.clip
    }

    /** An edit as [fit] made it fit: its size, its lines, and where along the line it is cut off (from, to) if it is. */
    private class Fitted(val edit: Edit, val block: Block, val clip: FloatArray? = null)

    /** How long words drawn as shapes earlier reach along their line (M1): their invisible text's extent. */
    private fun shapedLength(data: SpanData): Float {
        val m = data.positions.first().textMatrix
        val (ux, uy) = unit(m.scaleX, m.shearY) ?: return 0f
        var low = Float.MAX_VALUE
        var high = -Float.MAX_VALUE
        for (p in data.positions) {
            val at = p.textMatrix.translateX * ux + p.textMatrix.translateY * uy
            low = minOf(low, at)
            high = maxOf(high, at + p.widthDirAdj)
        }
        return if (high > low) high - low else 0f
    }

    /**
     * A line's horizontal scaling (Tz, per cent) as a factor. Zero, negative (mirrored or hidden-text tricks) or not a
     * number counts as 100 % (m3): carried over, it made the new words 5 % wide.
     */
    internal fun scaleOf(horizontalScaling: Float): Float =
        if (!horizontalScaling.isFinite() || horizontalScaling <= 0f) 1f else (horizontalScaling / 100f).coerceIn(0.05f, 10f)

    /**
     * Where the next text to the right of [data] on its line starts, as a length along the line from its left end less
     * a little room ([Planned.limit]); or, not [right], where the text before it ends plus that room (a negative length,
     * [Planned.leftLimit]). Only text well clear of the line counts (at least 0.8 of a font size, as a column or table
     * cell is): the next words of the same sentence in another font are not a column.
     */
    private fun neighbour(analysis: PageAnalysis, data: SpanData, lines: List<SpanData>, right: Boolean = true): Float? {
        val span = data.span
        val size = span.fontSize.coerceAtLeast(1f)
        val height = span.bottom - span.top
        val beside = analysis.spans.filter { other ->
            val o = other.span
            other !in lines && !o.invisible && (if (right) o.left >= span.right + size * 0.8f else o.right <= span.left - size * 0.8f) &&
                minOf(o.bottom, span.bottom) - maxOf(o.top, span.top) > 0.5f * minOf(height, o.bottom - o.top)
        }
        if (!right) return (beside.maxOfOrNull { it.span.right } ?: return null) + size * 0.3f - span.left
        val next = beside.minOfOrNull { it.span.left } ?: return null
        return next - size * 0.3f - span.left
    }

    /**
     * [edit] laid out, and made to fit between the columns beside it when it would run into one ([limit] on the right,
     * B4; [leftLimit] on the left for a right-aligned or centred edit, m1). With wrapping on the lines already break
     * at the right one. With wrapping off the words are made smaller until they fit on the one line, down to half their
     * size. Text still too long at half size (m2):
     *  - with [Edit.pushBelow] on (the default) it stays one line at half size and is cut off where the next column
     *    starts, and the outcome says so ([Outcome.clipped]). Breaking it onto further lines pushed the rows below down
     *    in one column only, which broke a table's rows apart; shrinking further made it unreadable;
     *  - with it off, nothing below moves anyway, so it breaks onto further lines before the next column as before
     *    (cut off as above when the trouble is on the left).
     * Wrapping at full size was not chosen either: it pushes the rows below down in one column only, too.
     */
    private fun fit(
        edit: Edit, choice: FontChoice, box: Float, wrapWidth: Float?, spacing: Spacing, limit: Float?, leftLimit: Float? = null
    ): Fitted {
        val block = plan(edit, choice, box, wrapWidth, spacing)
        if ((limit == null && leftLimit == null) || wrapWidth != null) return Fitted(edit, block)
        // How many times too long the words are for the room between the limits (1 or less: they fit). The point that
        // stays put as they shrink is their start, middle or end, by alignment.
        fun over(b: Block): Float {
            val rows = b.rows.filter { it.text.isNotBlank() }
            if (rows.isEmpty()) return 0f
            val start = rows.minOf { it.along }
            val end = rows.maxOf { it.along + it.width }
            val anchor = when (edit.align) { Align.CENTRE -> (start + end) / 2f; Align.RIGHT -> end; else -> start }
            var ratio = 0f
            if (limit != null && end > limit + 0.01f) ratio = maxOf(ratio, if (limit - anchor > 0.01f) (end - anchor) / (limit - anchor) else Float.MAX_VALUE)
            if (leftLimit != null && start < leftLimit - 0.01f) {
                ratio = maxOf(ratio, if (anchor - leftLimit > 0.01f) (anchor - start) / (anchor - leftLimit) else Float.MAX_VALUE)
            }
            return ratio
        }
        if (over(block) <= 1f) return Fitted(edit, block)
        val floor = edit.size * MIN_FIT
        var size = edit.size
        var current = block
        repeat(8) {
            val ratio = over(current)
            if (ratio <= 1f) return Fitted(edit.copy(size = size), current)
            if (size <= floor) return@repeat
            size = maxOf(floor, size / ratio.coerceAtMost(100f) * 0.998f)
            current = plan(edit.copy(size = size), choice, box, null, spacing)
        }
        if (over(current) <= 1f) return Fitted(edit.copy(size = size), current)
        val smallest = edit.copy(size = floor)
        if (!edit.pushBelow && limit != null && leftLimit == null) return Fitted(smallest, plan(smallest, choice, maxOf(box, limit), limit, spacing))
        return Fitted(smallest, plan(smallest, choice, box, null, spacing), floatArrayOf(leftLimit ?: -CLIP_FAR, limit ?: CLIP_FAR))
    }

    /** A clip edge that cuts nothing off on its side ([fit]). */
    private const val CLIP_FAR = 100_000f

    /** The letters of a span as drawn: its own and any copy drawn over them (fake bold). */
    private fun glyphsOf(analysis: PageAnalysis, data: SpanData): List<Glyph> {
        // A letter of another span is never this span's copy: a footnote "1" right after "Total" (no space, a
        // smaller size) sits within a quarter em of the "l" and was cut out with it, never to be drawn back (F290).
        // Fake-bold copies belong to no span (extraction drops them), so they still go.
        val others = Collections.newSetFromMap(IdentityHashMap<Glyph, Boolean>())
        for (other in analysis.spans) if (other !== data) other.positions.forEach { p -> analysis.glyphOf[p]?.let(others::add) }
        return (analysis.glyphs.filter { it !in others && data.covers(it) } + data.positions.mapNotNull { analysis.glyphOf[it] }).distinct()
    }

    /**
     * The lines under [data] that have to move down by [extra] points: those below it that share its column
     * ([width] from its left end) and read the same way, row by row, until a gap between rows that takes the extra up
     * or a row that would leave the page.
     */
    private fun linesBelow(analysis: PageAnalysis, data: SpanData, width: Float, extra: Float): List<SpanData> {
        val span = data.span
        val shown = if (analysis.shape.rotation == 90 || analysis.shape.rotation == 270) analysis.shape.width else analysis.shape.height
        val m = data.positions.first().textMatrix
        val direction = unit(m.scaleX, m.shearY) ?: return emptyList()
        val below = analysis.spans.filter { other ->
            if (other === data) return@filter false
            val o = other.positions.first().textMatrix
            val d = unit(o.scaleX, o.shearY) ?: return@filter false
            d.first * direction.first + d.second * direction.second > 0.99f &&
                other.span.top >= span.top + (span.bottom - span.top) * 0.5f &&
                other.span.right > span.left - 1f && other.span.left < span.left + width + 1f
        }.sortedBy { it.span.top }
        val out = ArrayList<SpanData>()
        var previousBottom = span.bottom
        var i = 0
        while (i < below.size) {
            val top = below[i].span.top
            var j = i
            while (j < below.size && below[j].span.top - top < below[i].span.fontSize * 0.5f) j++
            val row = below.subList(i, j)
            if (top - previousBottom >= extra) break
            if (row.maxOf { it.span.bottom } + extra > shown - 6f) break
            out += row
            previousBottom = row.maxOf { it.span.bottom }
            i = j
        }
        return out
    }

    /** [bounds] (min x, min y, max x, max y in the page's own coordinates) as a box on the shown page. */
    private fun placedOf(edit: Edit, bounds: FloatArray, shape: PageShape, mark: Int = 0, direction: Pair<Float, Float>? = null): Placed {
        val (ax, ay) = shape.toDisplay(bounds[0] - shape.x, bounds[1] - shape.y)
        val (bx, by) = shape.toDisplay(bounds[2] - shape.x, bounds[3] - shape.y)
        // A line that reads up, down or backwards on the shown page: its box as it reads (m9). One at an angle has none.
        val turn = direction?.let { (ux, uy) ->
            when {
                abs(ux - 1f) < 0.02f && abs(uy) < 0.02f -> 0
                abs(uy - 1f) < 0.02f && abs(ux) < 0.02f -> 90
                abs(ux + 1f) < 0.02f && abs(uy) < 0.02f -> 180
                abs(uy + 1f) < 0.02f && abs(ux) < 0.02f -> 270
                else -> null
            }
        }
        val along = if (turn == null || turn == shape.rotation) null else {
            val turned = PageShape(shape.x, shape.y, shape.width, shape.height, turn)
            val (cx, cy) = turned.toDisplay(bounds[0] - shape.x, bounds[1] - shape.y)
            val (dx, dy) = turned.toDisplay(bounds[2] - shape.x, bounds[3] - shape.y)
            Along(turn, minOf(cx, dx), minOf(cy, dy), maxOf(cx, dx), maxOf(cy, dy))
        }
        return Placed(edit, minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by), mark, along)
    }

    // ---- reading the page ---------------------------------------------------------------------------------------

    /** Glyph [glyph] (0-based, across all its strings) of the [op]-th instruction of the page's own content. */
    private data class GlyphRef(val op: Int, val glyph: Int)

    /** A drawn letter: where it is (display points, baseline) and, when it is in the page's own content, its [ref]. */
    private class Glyph(
        val ref: GlyphRef?, val x: Float, val baseline: Float,
        /** For a letter drawn inside a nested drawing: the page's own instruction (its `Do`) that drew it, else -1. */
        val form: Int = -1
    )

    /** The text state a show-text instruction ran with, to work out each letter's advance when cutting it out. */
    private class OpState(val font: PDFont?, val fontSize: Float, val charSpacing: Float, val wordSpacing: Float, val rise: Float)

    /**
     * [offsetX] and [offsetY]: the crop box's lower-left corner. Text extraction gives each letter's matrix relative to
     * it, so it is added back to draw in the page's own coordinates.
     */
    private class SpanData(
        val span: Span, val positions: List<TextPosition>, val offsetX: Float, val offsetY: Float,
        /** The letter drawn for each character of [Span.text] (null where none is its own), or null when unknown. */
        val chars: List<TextPosition?>? = null,
        /** For words this app drew as shapes earlier: their mark (M1). */
        val shaped: ShapedMark? = null
    ) {
        fun reindexed(index: Int) = SpanData(span.copy(index = index), positions, offsetX, offsetY, chars, shaped)

        /** True for a letter on this span's line and inside its extent: the span's own, or a copy drawn over it. */
        fun covers(glyph: Glyph): Boolean {
            val size = span.fontSize.coerceAtLeast(1f)
            val baseline = positions.first().yDirAdj
            return abs(glyph.baseline - baseline) <= size * 0.35f &&
                positions.any { abs(it.xDirAdj - glyph.x) < size * 0.25f }
        }
    }

    /**
     * The [SHAPED_TAG] mark [id] around words drawn as shapes and their invisible text, and what its property list says
     * of how they were drawn (null where it says nothing): [x], [y] is the first row's start on its baseline, in the
     * page's own coordinates.
     */
    private class ShapedMark(
        val id: Int, val size: Float?, val colour: Int?, val bold: Boolean, val italic: Boolean, val x: Float?, val y: Float?
    ) {
        companion object {
            fun of(id: Int, properties: COSDictionary?): ShapedMark {
                fun number(key: String) = (properties?.getDictionaryObject(COSName.getPDFName(key)) as? COSNumber)?.floatValue()?.takeIf { it.isFinite() }
                fun flag(key: String) = properties?.getBoolean(COSName.getPDFName(key), false) == true
                return ShapedMark(id, number("Size")?.takeIf { it > 0f }, number("Colour")?.toInt(), flag("Bold"), flag("Italic"), number("X"), number("Y"))
            }
        }
    }

    /** The [SHAPED_TAG] mark's id that a BDC instruction with [operands] opens, or 0 when it opens another. */
    private fun shapedMark(operands: List<Any?>): Int {
        if ((operands.getOrNull(0) as? COSName)?.name != SHAPED_TAG) return 0
        val id = (operands.getOrNull(1) as? COSDictionary)?.getDictionaryObject(COSName.getPDFName("Id")) as? COSNumber
        return id?.intValue() ?: 0
    }

    private class PageAnalysis(
        val shape: PageShape,
        val spans: List<SpanData>,
        val glyphs: List<Glyph>,
        val glyphOf: Map<TextPosition, Glyph>,
        val ops: Map<Int, OpState>
    )

    private fun analyse(doc: PDDocument, pageIndex: Int): PageAnalysis {
        val reader = Reader()
        reader.startPage = pageIndex + 1
        reader.endPage = pageIndex + 1
        reader.sortByPosition = true
        reader.getText(doc)
        reader.endLine()
        val page = doc.getPage(pageIndex)
        val shape = PageShape(page.cropBox.lowerLeftX, page.cropBox.lowerLeftY, page.cropBox.width, page.cropBox.height, ((page.rotation % 360) + 360) % 360)
        val marks = Marks(reader.marks, reader.markProperties)
        val spans = mergeShaped(buildSpans(pageIndex, reader.lines, reader.colours, reader.hidden, reader.spacing, shape, marks))
        return PageAnalysis(shape, spans, reader.glyphs, reader.glyphOf, reader.ops)
    }

    /**
     * Text extraction, listening in: which instruction of the page's own content (not of a nested drawing) each letter
     * came from, the text state it was drawn with, its colour, and the letters of each line in reading order.
     */
    private class Reader : PDFTextStripper() {
        var depth = 0
        var opIndex = -1
        var glyphInOp = 0
        var current: GlyphRef? = null
        val ops = HashMap<Int, OpState>()
        val glyphs = ArrayList<Glyph>()
        val glyphOf = IdentityHashMap<TextPosition, Glyph>()
        val colours = IdentityHashMap<TextPosition, Int>()
        /** Each letter's character spacing, word spacing, horizontal scaling (per cent) and font size, as set when drawn. */
        val spacing = IdentityHashMap<TextPosition, FloatArray>()
        /** Letters drawn neither filled nor stroked (rendering mode 3 or 7): an OCR layer's hidden words. */
        val hidden: MutableSet<TextPosition> = Collections.newSetFromMap(IdentityHashMap())
        val lines = ArrayList<List<Pair<TextPosition, Boolean>>>()
        private var line = ArrayList<Pair<TextPosition, Boolean>>()
        private var wordBreak = false
        /** The [SHAPED_TAG] mark each letter was drawn inside (M1), and each mark's property list that says how. */
        val marks = IdentityHashMap<TextPosition, Int>()
        val markProperties = HashMap<Int, COSDictionary>()
        /** The page's own marked content open now: a [SHAPED_TAG] mark's id, or 0 for any other. */
        private val open = ArrayList<Int>()

        init {
            // Text extraction leaves the fill colour alone unless asked: without these every line read as black, so an
            // edited line came back black whatever its colour.
            addOperator(SetNonStrokingColorSpace())
            addOperator(SetNonStrokingColor())
            addOperator(SetNonStrokingColorN())
            addOperator(SetNonStrokingDeviceRGBColor())
            addOperator(SetNonStrokingDeviceGrayColor())
            addOperator(SetNonStrokingDeviceCMYKColor())
        }

        /**
         * PDFBox runs T*, TD, ' and " by calling processOperator again for the operators they stand for (TL and Td,
         * T* and Tj, Tw and Tc); those calls come back through here. Counted as instructions of their own, they put
         * every later index out of step with [rewrite]'s count of the stream's tokens, so an edit after the first T*
         * cut letters out of a different instruction (F290). Only the outermost call counts. [operands] is null when
         * ' asks for its T*: a non-null parameter threw there, and the page read as having no text.
         */
        private var nested = 0

        override fun processOperator(operator: Operator, operands: MutableList<COSBase>?) {
            if (depth == 0 && nested == 0) {
                opIndex++
                glyphInOp = 0
                if (operator.name in SHOW_TEXT) {
                    val state = graphicsState.textState
                    ops[opIndex] = OpState(state.font, state.fontSize, state.characterSpacing, state.wordSpacing, state.rise)
                }
                when (operator.name) {
                    "BDC" -> {
                        val id = shapedMark(operands.orEmpty())
                        if (id != 0) (operands?.getOrNull(1) as? COSDictionary)?.takeIf { it.containsKey(COSName.getPDFName("Size")) }?.let { markProperties[id] = it }
                        open += id
                    }
                    "BMC" -> open += 0
                    "EMC" -> if (open.isNotEmpty()) open.removeAt(open.lastIndex)
                }
            }
            nested++
            try {
                super.processOperator(operator, operands)
            } finally {
                nested--
            }
        }

        override fun showForm(form: PDFormXObject) {
            depth++
            try { super.showForm(form) } finally { depth-- }
        }

        override fun showTransparencyGroup(form: PDTransparencyGroup) {
            depth++
            try { super.showTransparencyGroup(form) } finally { depth-- }
        }

        override fun showGlyph(textRenderingMatrix: Matrix, font: PDFont, code: Int, unicode: String?, displacement: Vector) {
            current = if (depth == 0) GlyphRef(opIndex, glyphInOp++) else null
            try {
                super.showGlyph(textRenderingMatrix, font, code, unicode, displacement)
            } finally {
                current = null
            }
        }

        override fun processTextPosition(text: TextPosition) {
            if (depth == 0) open.lastOrNull { it != 0 }?.let { marks[text] = it }
            val glyph = Glyph(current, text.xDirAdj, text.yDirAdj, if (depth > 0) opIndex else -1)
            glyphs += glyph
            glyphOf[text] = glyph
            colours[text] = runCatching { graphicsState.nonStrokingColor.toRGB() }.getOrDefault(0)
            graphicsState.textState.let { spacing[text] = floatArrayOf(it.characterSpacing, it.wordSpacing, it.horizontalScaling, it.fontSize) }
            val mode = graphicsState.textState.renderingMode
            if (mode != null && !mode.isFill && !mode.isStroke) hidden += text
            super.processTextPosition(text)
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            textPositions.forEachIndexed { i, position -> line += position to (i == 0 && wordBreak) }
            wordBreak = false
        }

        override fun writeWordSeparator() { wordBreak = true }
        override fun writeLineSeparator() = endLine()
        override fun writeParagraphSeparator() = endLine()

        fun endLine() {
            if (line.isNotEmpty()) lines += line
            line = ArrayList()
            wordBreak = false
        }
    }

    /**
     * Spans from each line's letters: a new span starts where the font or size changes, the line steps up or down, or
     * a gap is wider than about two spaces. A word break inside a span becomes a space.
     */
    /** The crop box (lower-left corner and size, in the page's own coordinates) and the page's turn for display. */
    private class PageShape(val x: Float, val y: Float, val width: Float, val height: Float, val rotation: Int) {
        /** A point relative to the crop box's lower-left corner, as display points from the shown page's top-left. */
        fun toDisplay(x: Float, y: Float): Pair<Float, Float> = when (rotation) {
            90 -> y to x
            180 -> (width - x) to y
            270 -> (height - y) to (width - x)
            else -> x to (height - y)
        }

        /** The other way: a display point to the page's own coordinates (crop box corner added back). */
        fun toPage(displayX: Float, displayY: Float): Pair<Float, Float> {
            val (rx, ry) = when (rotation) {
                90 -> displayY to displayX
                180 -> (width - displayX) to displayY
                270 -> (width - displayY) to (height - displayX)
                else -> displayX to (height - displayY)
            }
            return (x + rx) to (y + ry)
        }

        /** Rightwards and upwards on the shown page, as directions in the page's own coordinates. */
        fun upright(): FloatArray = when (rotation) {
            90 -> floatArrayOf(0f, 1f, -1f, 0f)
            180 -> floatArrayOf(-1f, 0f, 0f, -1f)
            270 -> floatArrayOf(0f, -1f, 1f, 0f)
            else -> floatArrayOf(1f, 0f, 0f, 1f)
        }
    }

    /** How far a display point is from a span's box (0 inside it). */
    private fun distance(span: Span, x: Float, y: Float): Float {
        val dx = maxOf(span.left - x, 0f, x - span.right)
        val dy = maxOf(span.top - y, 0f, y - span.bottom)
        return hypot(dx, dy)
    }

    private fun buildSpans(
        page: Int, lines: List<List<Pair<TextPosition, Boolean>>>, colours: Map<TextPosition, Int>, hidden: Set<TextPosition>,
        spacing: Map<TextPosition, FloatArray>, shape: PageShape, marks: Marks = Marks(emptyMap(), emptyMap())
    ): List<SpanData> {
        val spans = ArrayList<SpanData>()
        for (line in lines) {
            var run = ArrayList<TextPosition>()
            // Whether a space was put into the text before each letter of the run.
            val spaced = ArrayList<Boolean>()
            val text = StringBuilder()
            fun emit() {
                if (run.isEmpty() || text.isBlank()) { run = ArrayList(); spaced.clear(); text.clear(); return }
                // The text is trimmed, so the glyphs must be too: a space glyph left at either end of the run would move
                // the new text's start by a space and make a right-aligned edit measure against the wrong length.
                val from = run.indexOfFirst { !it.unicode.isNullOrBlank() }
                val to = run.indexOfLast { !it.unicode.isNullOrBlank() }
                if (from < 0) { run = ArrayList(); spaced.clear(); text.clear(); return }
                val glyphs = run.subList(from, to + 1).toList()
                val trimmed = text.toString().trim()
                // Reading order with plain letters: a Hebrew or Arabic line came out backwards in the edit box and in
                // Find, and was drawn reversed again by the shaper when edited (R94).
                val logical = VisualText.logical(trimmed)
                // Each character of the text and the letter drawn for it (none for a space put in between words, or for
                // a letter that stands for several characters): where the line's own kerning is read from (B5).
                val chars = ArrayList<TextPosition?>()
                val rebuilt = StringBuilder()
                for (k in from..to) {
                    if (k > from && spaced[k]) { rebuilt.append(' '); chars += null }
                    val unicode = run[k].unicode.orEmpty()
                    rebuilt.append(unicode)
                    if (unicode.length == 1) chars += run[k] else repeat(unicode.length) { chars += null }
                }
                val mapped = if (logical == trimmed && rebuilt.toString() == trimmed) chars else null
                spans += makeSpan(page, spans.size, glyphs, logical, colours, hidden, spacing, shape, mapped, marks)
                run = ArrayList()
                spaced.clear()
                text.clear()
            }
            for ((position, spaceBefore) in line) {
                val previous = run.lastOrNull()
                if (previous != null) {
                    val size = sizeOf(previous).coerceAtLeast(1f)
                    val gap = position.xDirAdj - (previous.xDirAdj + previous.widthDirAdj)
                    val sameStyle = previous.font?.name == position.font?.name && abs(sizeOf(previous) - sizeOf(position)) < 0.5f &&
                        (previous in hidden) == (position in hidden) && marks.of[previous] == marks.of[position]
                    val sameLine = abs(previous.yDirAdj - position.yDirAdj) < size * 0.3f
                    if (!sameStyle || !sameLine || gap > size * 2f || gap < -size) emit()
                }
                val space = run.isNotEmpty() && spaceBefore
                if (space) text.append(' ')
                spaced += space
                run += position
                text.append(position.unicode.orEmpty())
            }
            emit()
        }
        return spans
    }

    /**
     * How large [letter] is on the page, in points: the "up" side of its rendering matrix, which holds the font size, the
     * text's own matrix and the page's scaling (F948). PDFBox's fontSizeInPt leaves the page's scaling out and drops the
     * fraction: a PDF printed by Chrome, whose pages are drawn at 0.75 or less, read as 14 pt where its letters are 10.5,
     * and a line that was touched came back a third larger, on the screen and in the saved file.
     */
    internal fun sizeOf(letter: TextPosition): Float {
        val m = letter.textMatrix
        val up = hypot(m.shearX, m.scaleY)
        // A Type 3 font has units of its own: 1/1000 of the size is only the usual one.
        val unit = (letter.font as? PDType3Font)?.let { f -> runCatching { abs(f.fontMatrix.scaleY) * 1000f }.getOrNull() }?.takeIf { it.isFinite() && it > 0f } ?: 1f
        val size = up * unit
        return if (size.isFinite() && size >= 0.05f) (size * 100f).roundToInt() / 100f else (letter.heightDir * 1.4f).coerceAtLeast(1f)
    }

    private fun makeSpan(
        page: Int, index: Int, run: List<TextPosition>, text: String, colours: Map<TextPosition, Int>, hidden: Set<TextPosition>,
        spacing: Map<TextPosition, FloatArray>, shape: PageShape, chars: List<TextPosition?>? = null, marks: Marks = Marks(emptyMap(), emptyMap())
    ): SpanData {
        val first = run.first()
        val size = sizeOf(first)
        val font = first.font
        val name = baseName(font?.name)
        // Character and word spacing are in the text's own units: in points they are that much times how far one unit
        // reaches along the line (the letter's matrix holds font size and horizontal scaling too, taken back out).
        val (tc, tw, tz, tfs) = spacing[first] ?: floatArrayOf(0f, 0f, 100f, 0f)
        val scaleAlong = abs(tfs * tz / 100f)
        val perUnit = if (scaleAlong < 1e-6f) 1f else hypot(first.textMatrix.scaleX, first.textMatrix.shearY) / scaleAlong
        // The box as the page is shown: each letter's corners (from its baseline origin, along and across the text),
        // turned with the page. Text-direction coordinates would put it in the wrong place on a turned page.
        val xs = ArrayList<Float>(run.size * 4)
        val ys = ArrayList<Float>(run.size * 4)
        for (position in run) {
            val m = position.textMatrix
            val (ux, uy) = unit(m.scaleX, m.shearY) ?: (1f to 0f)
            val (vx, vy) = unit(m.shearX, m.scaleY) ?: (0f to 1f)
            val advance = position.widthDirAdj
            for ((along, across) in listOf(0f to -0.25f, advance to -0.25f, 0f to 0.9f, advance to 0.9f)) {
                val (dx, dy) = shape.toDisplay(m.translateX + ux * along + vx * across * size, m.translateY + uy * along + vy * across * size)
                xs += dx
                ys += dy
            }
        }
        // Words drawn as shapes earlier (M1): the invisible text over them stands for them, with the size, colour and
        // weight the shapes were drawn with. Not hidden OCR text: they edit and delete like any other line.
        val mark = marks.of[first]?.let { ShapedMark.of(it, marks.properties[it]) }
        val span = Span(
            page = page,
            index = index,
            text = text,
            left = xs.min(),
            top = ys.min(),
            right = xs.max(),
            bottom = ys.max(),
            fontName = name,
            fontSize = mark?.size ?: size,
            bold = mark?.bold ?: isBold(font),
            italic = mark?.italic ?: isItalic(font),
            colour = mark?.colour ?: colours[first] ?: 0,
            invisible = mark == null && run.all { it in hidden },
            charSpacing = if (mark != null) 0f else tc * perUnit,
            wordSpacing = if (mark != null) 0f else tw * perUnit,
            horizontalScaling = if (mark != null) 100f else tz,
            shaped = mark != null
        )
        return SpanData(span, run, shape.x, shape.y, if (mark != null) null else chars, mark)
    }

    /** Which [SHAPED_TAG] mark each letter is inside ([of]), and each mark's property list. */
    private class Marks(val of: Map<TextPosition, Int>, val properties: Map<Int, COSDictionary>)

    /**
     * [spans] with the rows of each piece of words drawn as shapes ([SpanData.shaped]) made one span, where its first row
     * was: its rows' words joined by line breaks (a space between pieces of one row), its box round them all. The
     * spans are numbered again in order.
     */
    private fun mergeShaped(spans: List<SpanData>): List<SpanData> {
        if (spans.none { it.shaped != null }) return spans
        val groups = spans.filter { it.shaped != null }.groupBy { it.shaped!!.id }
        val out = ArrayList<SpanData>(spans.size)
        val done = HashSet<Int>()
        for (data in spans) {
            val mark = data.shaped
            if (mark == null) { out += data.reindexed(out.size); continue }
            if (!done.add(mark.id)) continue
            val group = groups.getValue(mark.id).sortedWith(compareBy<SpanData> { it.span.top }.thenBy { it.span.left })
            if (group.size == 1) { out += data.reindexed(out.size); continue }
            val text = StringBuilder()
            var rowTop = group.first().span.top
            for ((i, piece) in group.withIndex()) {
                if (i > 0) {
                    val newRow = piece.span.top - rowTop > piece.span.fontSize.coerceAtLeast(1f) * 0.5f
                    text.append(if (newRow) '\n' else ' ')
                    if (newRow) rowTop = piece.span.top
                }
                text.append(piece.span.text)
            }
            val first = group.first()
            val span = first.span.copy(
                index = out.size, text = text.toString(),
                left = group.minOf { it.span.left }, top = group.minOf { it.span.top },
                right = group.maxOf { it.span.right }, bottom = group.maxOf { it.span.bottom }
            )
            out += SpanData(span, group.flatMap { it.positions }, first.offsetX, first.offsetY, null, mark)
        }
        return out
    }

    // ---- cutting the old letters out ----------------------------------------------------------------------------

    /**
     * Rewrites the page's content without the letters in [removal] (instruction index to glyph indexes), and with the
     * letters in [rises] lifted by that much text rise (negative lowers them: how a line is moved down without
     * touching its font). Each cut letter leaves a gap of its own width, so nothing after it moves. Returns the
     * instructions that could not be rewritten (an unknown font, vertical writing); their letters stay as they were
     * and the caller covers those it meant to cut.
     */
    private fun rewrite(
        doc: PDDocument, page: PDPage, removal: Map<Int, Set<Int>>, rises: Map<Int, Map<Int, Float>>, ops: Map<Int, OpState>,
        gone: Set<String> = emptySet(), dropMarks: Set<Int> = emptySet()
    ): Set<Int> {
        // Marked content open at each instruction (BDC ... EMC: its property list, or null for BMC), and those around a
        // letter cut out: their /ActualText, /Alt and /E would still hold the old words (B16).
        val open = ArrayList<COSDictionary?>()
        val cutInside = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens
        val out = ArrayList<Any>(tokens.size + removal.size * 4)
        val operands = ArrayList<Any>()
        val failed = HashSet<Int>()
        var opIndex = -1
        // Inside a [SHAPED_TAG] mark being dropped: how many marked contents deep (0 when not dropping).
        var dropping = 0
        for (token in tokens) {
            if (token is Operator && dropping > 0) {
                opIndex++
                when (token.name) { "BDC", "BMC" -> dropping++; "EMC" -> dropping-- }
                operands.clear()
                continue
            }
            if (token is Operator && token.name == "BDC" && dropMarks.isNotEmpty() && shapedMark(operands).let { it != 0 && it in dropMarks }) {
                opIndex++
                dropping = 1
                operands.clear()
                continue
            }
            if (token is Operator) {
                opIndex++
                val remove = removal[opIndex]
                val rise = rises[opIndex]
                val state = ops[opIndex]
                val touched = remove != null || rise != null
                val replaced = if (touched && state != null) {
                    runCatching { withoutGlyphs(token, operands, remove.orEmpty(), rise.orEmpty(), state) }.getOrNull()
                } else null
                if (touched && replaced == null) failed += opIndex
                when (token.name) {
                    "BDC" -> open += when (val properties = operands.getOrNull(1)) {
                        is COSDictionary -> properties
                        is COSName -> runCatching { page.resources?.getProperties(properties)?.cosObject }.getOrNull()
                        else -> null
                    }
                    "BMC" -> open += null
                    "EMC" -> if (open.isNotEmpty()) open.removeAt(open.lastIndex)
                }
                if (!remove.isNullOrEmpty()) open.forEach { it?.let(cutInside::add) }
                if (replaced != null) out.addAll(replaced) else { out.addAll(operands); out.add(token) }
                operands.clear()
            } else {
                operands += token
            }
        }
        out.addAll(operands)
        // Nothing could be cut: leave the page's content exactly as it was.
        if (dropMarks.isEmpty() && failed.containsAll(removal.keys + rises.keys)) return failed
        // Before the content is written: the property lists written into it are among those changed.
        if (cutInside.isNotEmpty()) runCatching { dropAlternatives(doc, page, cutInside, gone) }
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(out) }
        page.setContents(stream)
        return failed
    }

    /** The words of [text] as compared for [dropAlternatives]: split at anything not a letter or digit, small letters. */
    /**
     * The words of a text: letters, digits and the marks that belong to them. Vowel signs and viramas (\p{M}) are part
     * of a word, so a Hindi or Tamil word is not broken into one-letter pieces (m-a).
     */
    private fun words(text: String): List<String> = text.lowercase().split(WORD_BREAK).filter { it.isNotEmpty() }

    private val WORD_BREAK = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    /** The words of the lines [cut] that the texts [written] in their place no longer have (B16). */
    internal fun goneWords(cut: List<String>, written: List<String>): Set<String> =
        cut.flatMap(::words).toSet() - words(written.joinToString(" ")).toSet()

    private val ALTERNATIVES = listOf("ActualText", "Alt", "E").map { COSName.getPDFName(it) }

    /**
     * A tagged PDF's alternative texts that could still hold words just cut out (B16): the /ActualText, /Alt and /E of
     * the marked content around the cut letters ([cutInside], in the content or the page's /Properties) and of the
     * structure elements that own it (by MCID, through the structure tree's parent tree), which describe those very
     * letters, are taken out; those of the elements above them only when they hold one of the words [gone]. Readers
     * then read the letters themselves, old and new. The new words are not tagged (they are added at the end).
     */
    private fun dropAlternatives(doc: PDDocument, page: PDPage, cutInside: Set<COSDictionary>, gone: Set<String>) {
        val ids = HashSet<Int>()
        for (properties in cutInside) {
            ALTERNATIVES.forEach(properties::removeItem)
            (properties.getDictionaryObject(COSName.getPDFName("MCID")) as? COSNumber)?.let { ids += it.intValue() }
        }
        val root = doc.documentCatalog.structureTreeRoot ?: return
        val key = page.structParents
        if (ids.isEmpty() || key < 0) return
        val tree = root.cosObject.getDictionaryObject(COSName.getPDFName("ParentTree")) as? COSDictionary ?: return
        val owners = numberTreeValue(tree, key, 0) as? COSArray ?: return
        val seen = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        for (id in ids) {
            var element = (if (id in 0 until owners.size()) owners.getObject(id) else null) as? COSDictionary
            var own = true
            while (element != null && element !== root.cosObject && seen.add(element) && seen.size < 10_000) {
                for (name in ALTERNATIVES) {
                    val value = (element.getDictionaryObject(name) as? COSString)?.string ?: continue
                    if (own || mentions(value, gone)) element.removeItem(name)
                }
                own = false
                element = element.getDictionaryObject(COSName.P) as? COSDictionary
            }
        }
    }

    /**
     * Whether an alternative text [value] of an element above the cut letters holds one of the words [gone] (m4): a
     * whole word, or, with everything but letters and digits taken out of both, a gone word of three or more characters
     * inside it (so "confi-" and "dential" across a line break, or "4111 1111" written "41111111", still count). Chinese,
     * Japanese and Korean have no spaces, so a whole line is one "word": there any two of its characters in a row count.
     */
    internal fun mentions(value: String, gone: Set<String>): Boolean {
        if (gone.isEmpty()) return false
        if (words(value).any { it in gone }) return true
        val squeezed = squeeze(value)
        for (word in gone) {
            val w = squeeze(word)
            if (w.length >= 3 && squeezed.contains(w)) return true
            for (i in 0 until w.length - 1) {
                if (isCjk(w[i]) && isCjk(w[i + 1]) && squeezed.contains(w.substring(i, i + 2))) return true
            }
        }
        return false
    }

    /** [text] with everything but letters and digits taken out, in small letters. */
    private fun squeeze(text: String): String = text.lowercase().filter { it.isLetterOrDigit() || Character.getType(it).toByte() in MARKS }

    private val MARKS = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK)

    private fun isCjk(c: Char): Boolean = when (Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL -> true
        else -> false
    }

    /** The value for [key] in the number tree [node] (its /Nums, or the kid whose /Limits hold the key). */
    private fun numberTreeValue(node: COSDictionary, key: Int, depth: Int): COSBase? {
        if (depth > 32) return null
        (node.getDictionaryObject(COSName.NUMS) as? COSArray)?.let { nums ->
            var i = 0
            while (i + 1 < nums.size()) {
                if ((nums.getObject(i) as? COSNumber)?.intValue() == key) return nums.getObject(i + 1)
                i += 2
            }
        }
        val kids = node.getDictionaryObject(COSName.KIDS) as? COSArray ?: return null
        for (k in 0 until kids.size()) {
            val kid = kids.getObject(k) as? COSDictionary ?: continue
            val limits = kid.getDictionaryObject(COSName.LIMITS) as? COSArray
            if (limits != null && limits.size() >= 2) {
                val low = (limits.getObject(0) as? COSNumber)?.intValue() ?: continue
                val high = (limits.getObject(1) as? COSNumber)?.intValue() ?: continue
                if (key < low || key > high) continue
            }
            numberTreeValue(kid, key, depth + 1)?.let { return it }
        }
        return null
    }

    /**
     * One show-text instruction rewritten as TJ without the glyphs in [remove]; null when it can't be (vertical
     * writing, a font that can't be read). In a TJ array a number n moves the pen back by n/1000 of the font size, so a
     * cut glyph becomes -(its width x 1000 + (character spacing + word spacing) x 1000 / font size).
     */
    private fun withoutGlyphs(operator: Operator, operands: List<Any>, remove: Set<Int>, rise: Map<Int, Float>, state: OpState): List<Any>? {
        val font = state.font ?: return null
        if (font.isVertical || state.fontSize == 0f) return null
        val prefix = ArrayList<Any>()
        var charSpacing = state.charSpacing
        var wordSpacing = state.wordSpacing
        val elements: List<COSBase> = when (operator.name) {
            "Tj" -> listOf(operands.lastOrNull() as? COSString ?: return null)
            "'" -> {
                prefix.add(Operator.getOperator("T*"))
                listOf(operands.lastOrNull() as? COSString ?: return null)
            }
            "\"" -> {
                if (operands.size < 3) return null
                val aw = operands[0] as? COSNumber ?: return null
                val ac = operands[1] as? COSNumber ?: return null
                wordSpacing = aw.floatValue()
                charSpacing = ac.floatValue()
                prefix.addAll(listOf(aw, Operator.getOperator("Tw"), ac, Operator.getOperator("Tc"), Operator.getOperator("T*")))
                listOf(operands[2] as? COSString ?: return null)
            }
            "TJ" -> (operands.lastOrNull() as? COSArray)?.toList() ?: return null
            else -> return null
        }
        // The letters go out as one TJ, or as several with a text rise set between them where some are lifted.
        val out = ArrayList<Any>(prefix)
        var array = COSArray()
        var lifted = 0f
        var pending = 0f
        val buffer = ByteArrayOutputStream()
        fun flushNumber() {
            if (pending != 0f) array.add(COSFloat(pending))
            pending = 0f
        }
        fun flushString() {
            if (buffer.size() > 0) {
                array.add(COSString(buffer.toByteArray()))
                buffer.reset()
            }
        }
        fun flushArray() {
            flushString()
            flushNumber()
            if (array.size() > 0) { out.add(array); out.add(Operator.getOperator("TJ")) }
            array = COSArray()
        }
        var glyph = 0
        for (element in elements) {
            when (element) {
                is COSString -> {
                    val bytes = element.bytes
                    val input = ByteArrayInputStream(bytes)
                    while (input.available() > 0) {
                        val before = input.available()
                        val code = font.readCode(input)
                        val length = before - input.available()
                        val start = bytes.size - before
                        if (glyph in remove) {
                            flushString()
                            val width = font.getDisplacement(code).x
                            val space = if (length == 1 && code == 32) wordSpacing else 0f
                            pending -= width * 1000f + (charSpacing + space) * 1000f / state.fontSize
                        } else {
                            val wanted = rise[glyph] ?: 0f
                            if (wanted != lifted) {
                                flushArray()
                                out.add(COSFloat(state.rise + wanted))
                                out.add(Operator.getOperator("Ts"))
                                lifted = wanted
                            }
                            flushNumber()
                            buffer.write(bytes, start, length)
                        }
                        glyph++
                    }
                }
                is COSNumber -> {
                    flushString()
                    pending += element.floatValue()
                }
                else -> return null
            }
        }
        flushArray()
        if (lifted != 0f) { out.add(COSFloat(state.rise)); out.add(Operator.getOperator("Ts")) }
        return out
    }

    /** A box of the colour behind it ([rgb], 0xRRGGBB) over a span whose letters could not be cut out. */
    private fun cover(stream: PDPageContentStream, data: SpanData, rgb: Int = 0xFFFFFF) {
        val first = data.positions.first()
        val last = data.positions.last()
        val m = first.textMatrix
        val (ux, uy) = unit(m.scaleX, m.shearY) ?: return
        val (vx, vy) = unit(m.shearX, m.scaleY) ?: return
        val size = data.span.fontSize
        val length = hypot(last.textMatrix.translateX - m.translateX, last.textMatrix.translateY - m.translateY) + last.widthDirAdj
        val x0 = data.offsetX + m.translateX - ux * size * 0.05f - vx * size * 0.3f
        val y0 = data.offsetY + m.translateY - uy * size * 0.05f - vy * size * 0.3f
        val along = length + size * 0.1f
        val up = size * 1.3f
        stream.saveGraphicsState()
        stream.setNonStrokingColor(PDColor(floatArrayOf(((rgb shr 16) and 0xFF) / 255f, ((rgb shr 8) and 0xFF) / 255f, (rgb and 0xFF) / 255f), PDDeviceRGB.INSTANCE))
        stream.moveTo(x0, y0)
        stream.lineTo(x0 + ux * along, y0 + uy * along)
        stream.lineTo(x0 + ux * along + vx * up, y0 + uy * along + vy * up)
        stream.lineTo(x0 + vx * up, y0 + vy * up)
        stream.closePath()
        stream.fill()
        stream.restoreGraphicsState()
    }

    // ---- writing the new words ----------------------------------------------------------------------------------

    /**
     * The font to write with; [synthBold] and [synthItalic] mean the font lacks the weight or slant and it is drawn on.
     * With a [shaper] the words are drawn as its outlines instead and [font] is not used.
     */
    class FontChoice internal constructor(
        val font: PDFont?, val same: Boolean, val synthBold: Boolean, val synthItalic: Boolean,
        val shaper: Shaper? = null, val family: Family = Family.SANS, val bold: Boolean = false, val italic: Boolean = false,
        /**
         * The font for the characters [font] cannot draw, or null when it draws them all. With it the line is set in
         * runs: the PDF's own font wherever it can, so one new letter it lacks does not change the whole line (B5).
         */
        val fallback: PDFont? = null
    ) {
        fun width(text: String, size: Float): Float = runCatching {
            if (shaper != null) shaper.width(text, family, bold, italic) * size
            else runs(text).sumOf { (run, f) -> (f.getStringWidth(run) / 1000f * size).toDouble() }.toFloat()
        }.getOrDefault(0f)

        private val shows = HashMap<Int, Boolean>()

        /** [text] cut where the font changes: each piece with the font it is drawn in. */
        fun runs(text: String): List<Pair<String, PDFont>> {
            val primary = font ?: return emptyList()
            val other = fallback ?: return listOf(text to primary)
            val out = ArrayList<Pair<String, PDFont>>()
            val piece = StringBuilder()
            var current: PDFont? = null
            var i = 0
            while (i < text.length) {
                val point = text.codePointAt(i)
                val length = Character.charCount(point)
                val f = if (shows.getOrPut(point) { canShow(primary, text.substring(i, i + length)) }) primary else other
                if (f !== current && piece.isNotEmpty()) { out += piece.toString() to current!!; piece.clear() }
                current = f
                piece.append(text, i, i + length)
                i += length
            }
            if (piece.isNotEmpty()) out += piece.toString() to current!!
            return out
        }
    }

    private fun chooseFont(
        page: PDPage, data: SpanData, edit: Edit, unicode: () -> PDFont?, shaper: Shaper?, carried: (Family, Boolean, Boolean) -> PDFont?
    ): FontChoice? {
        val text = edit.text
        // Words drawn as shapes earlier have no font of their own: their invisible text's is a blank one (M1).
        val original = if (data.shaped != null) null else data.positions.first().font?.let(PdfOwnLetters::writable)
        if (shaper != null && needsShaping(text)) return chooseStandard(original, edit, unicode, shaper, carried)
        if (edit.family == Family.ORIGINAL && original != null) {
            if (edit.bold == data.span.bold && edit.italic == data.span.italic && canShow(original, text)) {
                return FontChoice(original, same = true, synthBold = false, synthItalic = false)
            }
            val family = familyKey(original.name)
            val resources = page.resources
            val siblings = resources?.fontNames?.asSequence().orEmpty()
                .mapNotNull { name -> runCatching { resources.getFont(name) }.getOrNull() }
                .filter { font -> familyKey(font.name) == family && isBold(font) == edit.bold && isItalic(font) == edit.italic }
                .map(PdfOwnLetters::writable)
            val sibling = siblings.firstOrNull { canShow(it, text) }
            if (sibling != null) return FontChoice(sibling, same = true, synthBold = false, synthItalic = false)
            // The PDF's font lacks some of the letters (a cut-down copy, say): it keeps the ones it has and only the
            // others are drawn in a stand-in, so one new letter does not change the whole line's font (B5).
            if (edit.bold == data.span.bold && edit.italic == data.span.italic) {
                val missing = StringBuilder()
                var kept = false
                var i = 0
                while (i < text.length) {
                    val length = Character.charCount(text.codePointAt(i))
                    val letter = text.substring(i, i + length)
                    if (letter != "\n") {
                        if (canShow(original, letter)) { if (letter.isNotBlank()) kept = true } else missing.append(letter)
                    }
                    i += length
                }
                if (kept && missing.isNotEmpty()) {
                    // Another cut-down copy of the same font on the page may have just those letters.
                    siblings.firstOrNull { canShow(it, missing.toString()) }?.let { return FontChoice(original, same = true, synthBold = false, synthItalic = false, fallback = it) }
                    val other = chooseStandard(original, edit.copy(text = missing.toString()), unicode, shaper, carried)
                    if (other?.font != null && other.shaper == null && !other.synthBold && !other.synthItalic) {
                        return FontChoice(original, same = false, synthBold = false, synthItalic = false, fallback = other.font)
                    }
                }
            }
        }
        return chooseStandard(original, edit, unicode, shaper, carried)
    }

    /**
     * The carried font asked for when it has the letters; else a standard font of the family asked for (or like
     * [original]); else the phone's wide font. A font that was asked for by name counts as the same font: only a
     * stand-in for the PDF's own is a similar one.
     */
    private fun chooseStandard(
        original: PDFont?, edit: Edit, unicode: () -> PDFont?, shaper: Shaper?, carried: (Family, Boolean, Boolean) -> PDFont?
    ): FontChoice? {
        val text = edit.text
        val family = when {
            edit.family == Family.ORIGINAL -> guessFamily(original)
            edit.family == Family.GELASIO || edit.family == Family.TINOS || edit.family == Family.CALADEA -> Family.SERIF
            edit.family.carried -> Family.SANS
            else -> edit.family
        }
        if (shaper != null && needsShaping(text)) {
            return FontChoice(null, same = false, synthBold = false, synthItalic = false, shaper = shaper, family = family, bold = edit.bold, italic = edit.italic)
        }
        carried(edit.family, edit.bold, edit.italic)?.takeIf { canShow(it, text) }?.let {
            return FontChoice(it, same = true, synthBold = false, synthItalic = false)
        }
        val standard = standardFont(family, edit.bold, edit.italic)
        if (canShow(standard, text)) return FontChoice(standard, same = edit.family == family, synthBold = false, synthItalic = false)
        val wide = unicode() ?: return null
        if (!canShow(wide, text)) return null
        return FontChoice(wide, same = false, synthBold = edit.bold, synthItalic = edit.italic)
    }

    /** Draws [plan]'s new words where the old ones were, [pushed] points lower when a line above made it move. */
    private fun draw(stream: PDPageContentStream, plan: Planned, block: Block, pushed: Float, markId: Int = 0): FloatArray? {
        val (ux, uy) = plan.along ?: return null
        val (vx, vy) = plan.up ?: return null
        val edit = plan.drawn
        val m = plan.matrix
        // A move asked for, from display points to the page's own directions.
        val (zeroX, zeroY) = plan.shape.toPage(0f, 0f)
        val (movedX, movedY) = plan.shape.toPage(edit.dx, edit.dy)
        // Words drawn as shapes earlier start where their shapes did, as their mark says (M1).
        val mark = plan.data.shaped
        val startX = if (mark?.x != null && mark.y != null) mark.x else plan.data.offsetX + m.translateX
        val startY = if (mark?.x != null && mark.y != null) mark.y else plan.data.offsetY + m.translateY
        return drawBlock(
            stream, block, edit, plan.choice!!, edit.colour ?: plan.data.span.colour, ux, uy, vx, vy,
            startX + (movedX - zeroX) - vx * pushed,
            startY + (movedY - zeroY) - vy * pushed,
            plan.spacing, markId, plan.clip
        )
    }

    /** Baseline to baseline, in font sizes, for text that runs onto further lines, unless an edit says otherwise. */
    const val LINE_SPACING = 1.2f

    /**
     * [text] with every [query] in it replaced by [replacement], or null when it holds none. The query is taken as
     * plain text (not a pattern); capital and small letters count as the same unless [matchCase].
     */
    fun replaceIn(text: String, query: String, replacement: String, matchCase: Boolean): String? {
        if (query.isEmpty()) return null
        val pattern = Regex(Regex.escape(query), if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE))
        if (!pattern.containsMatchIn(text)) return null
        return pattern.replace(text, Regex.escapeReplacement(replacement))
    }

    /** A line of the PDF as an edit that changes nothing: what an editor's controls start from. */
    fun unchanged(span: Span): Edit = Edit(span.page, span.index, span.text, bold = span.bold, italic = span.italic, size = span.fontSize)

    /**
     * The lines of the paragraph [index] is in, top first (span indices of [spans], one page's): the lines above and
     * below it in one column that share its font, size, weight and slant, start at the same left edge and follow one
     * another 1 to 1.6 font sizes apart. So two columns never join (their left edges differ), nor does a heading with
     * the text under it (another size or weight). Just [index] when it stands alone; empty when there is no such line.
     * One style for the whole paragraph: a word in bold inside it is a line of its own font and ends the paragraph.
     * List items, address lines and one-word table cells set like that are not one paragraph (R236 a, [endsBefore]).
     * Known limits: a line whose next word would not have fitted after it still joins the next one (the line after the
     * longest line of an address), and so do table cells of several words that fill their column.
     */
    fun paragraphOf(spans: List<Span>, index: Int): List<Int> {
        val start = spans.firstOrNull { it.index == index } ?: return emptyList()
        // Hidden OCR text, and words drawn as shapes (one span already, rows and all), stand alone.
        if (start.invisible || start.shaped) return listOf(index)
        fun alike(a: Span, b: Span) = !b.invisible && !b.shaped && a.page == b.page && a.fontName == b.fontName && abs(a.fontSize - b.fontSize) < 0.1f &&
            a.bold == b.bold && a.italic == b.italic && abs(a.left - b.left) <= maxOf(1.5f, a.fontSize * 0.15f)
        // The next line of the paragraph down (step 1) or up (-1) from [line], or null where it ends.
        fun next(line: Span, step: Int): Span? = spans.filter { other ->
            val gap = (other.top - line.top) * step
            other !== line && alike(line, other) && gap >= line.fontSize * 0.95f && gap <= line.fontSize * 1.65f
        }.minByOrNull { abs(it.top - line.top) }
        val chain = ArrayList<Span>()
        chain += start
        var line: Span? = next(start, -1)
        while (line != null && line !in chain) { chain.add(0, line); line = next(line, -1) }
        line = next(start, 1)
        while (line != null && line !in chain) { chain += line; line = next(line, 1) }
        // The column's right edge as far as these lines tell, then only the lines around [index] nothing ends between.
        val right = chain.maxOf { it.right }
        var from = chain.indexOf(start)
        var to = from
        while (from > 0 && !endsBefore(spans, chain[from - 1], chain[from], right)) from--
        while (to < chain.lastIndex && !endsBefore(spans, chain[to], chain[to + 1], right)) to++
        return chain.subList(from, to + 1).map { it.index }
    }

    /**
     * Whether a paragraph ends between line [a] and the line [b] under it, though they are set alike: [b] is a list item
     * (its marker in its words, or drawn apart to their left), [a] was broken early (the first word of [b] would have
     * fitted before [right], the column's edge), or both are one word with other text on their rows (table cells).
     */
    private fun endsBefore(spans: List<Span>, a: Span, b: Span, right: Float): Boolean {
        fun besides(line: Span) = spans.filter { o ->
            o !== line && !o.invisible && o.page == line.page &&
                minOf(o.bottom, line.bottom) - maxOf(o.top, line.top) > 0.5f * minOf(line.bottom - line.top, o.bottom - o.top)
        }
        val above = a.text.trim()
        val below = b.text.trim()
        val size = b.fontSize
        if (com.example.scanpro.imaging.doc.DocExtractor.listMarker(below) != null) return true
        if (besides(b).any { it.right <= b.left + 1f && b.left - it.right <= 4f * size && com.example.scanpro.imaging.doc.DocExtractor.MARK_ALONE.matches(it.text.trim()) }) return true
        val firstWord = (b.right - b.left) * below.substringBefore(' ').length / below.length.coerceAtLeast(1)
        if (above.lastOrNull() !in LINE_END_HYPHENS && a.right + 0.3f * size + 1.25f * firstWord < right - 1f) return true
        fun cell(line: Span, text: String) = text.none { it.isWhitespace() } && besides(line).isNotEmpty()
        return cell(a, above) && cell(b, below)
    }

    /** What a line ends with when a word is split over its end: a hyphen, or a soft hyphen (U+00AD). */
    private val LINE_END_HYPHENS = setOf('-', '\u00AD')

    /**
     * The texts of a paragraph's [lines] (top first) as one text: joined by a space, blank ones left out. A word split
     * at a line's end (a letter and a hyphen, then a small letter) is made whole, as in PDF to Word: "exam-", "ple"
     * is "example" (R236 b). "10-", "12" and "Smith-", "Jones" keep theirs. Known limit: "well-", "known" loses it.
     */
    internal fun joinWords(lines: List<String>): String {
        val out = StringBuilder()
        var previous = ""
        for (line in lines.map { it.trim() }) {
            // Asked of the line just above, not the text so far: a line taken out between them parts the words.
            val split = previous.lastOrNull() in LINE_END_HYPHENS && previous.getOrNull(previous.length - 2)?.isLetter() == true &&
                line.firstOrNull()?.isLowerCase() == true
            if (split) out.setLength(out.length - 1) else if (out.isNotEmpty() && line.isNotEmpty()) out.append(' ')
            out.append(line)
            previous = line
        }
        return out.toString()
    }

    /**
     * The paragraph [index] is in ([paragraphOf]) as one edit that changes nothing yet: its lines' words joined by
     * spaces (a word split by a hyphen made whole, [joinWords]), wrapping at the paragraph's width, with the paragraph's own line spacing. Its [Edit.text] can then be
     * changed as a whole (empty removes the paragraph; a typed line break starts a new one below it).
     * Changes already made to its lines ([edits]) are carried over: each line reads as it was changed to (a removed line
     * adds no words), and the block keeps the first line's own change (weight, size, colour, position), so nothing
     * done before is lost when the paragraph is changed as one.
     */
    fun paragraph(spans: List<Span>, index: Int, edits: List<Edit> = emptyList()): Edit? {
        val lines = paragraphOf(spans, index).mapNotNull { i -> spans.firstOrNull { it.index == i } }
        val first = lines.firstOrNull() ?: return null
        fun changed(span: Span) = edits.lastOrNull { !it.isNew && it.page == span.page && it.index == span.index }
        val spacing = if (lines.size < 2) LINE_SPACING else ((lines.last().top - first.top) / (lines.size - 1) / first.fontSize.coerceAtLeast(1f))
        return (changed(first) ?: unchanged(first)).copy(
            text = joinWords(lines.map { changed(it)?.text ?: it.text }),
            wrap = true, lineSpacing = spacing, joined = lines.drop(1).map { it.index }
        )
    }

    /**
     * [edits] with [next] standing for its line or its piece of added text, in the place the earlier change to it had
     * (at the end when there was none). The change is taken out instead when it leaves nothing to do: added text with
     * no words, or a line that reads exactly as the PDF has it ([original]; null for added text). Asking for what is
     * already there gives a list equal to [edits], so an editor can tell that nothing changed.
     */
    fun withEdit(edits: List<Edit>, next: Edit, original: Edit?): List<Edit> {
        fun same(edit: Edit) = edit.page == next.page && edit.index == next.index && edit.id == next.id
        if ((next.isNew && next.text.isBlank()) || (original != null && next == original)) return edits.filterNot { same(it) }
        val out = ArrayList<Edit>(edits.size + 1)
        var put = false
        for (edit in edits) {
            if (!same(edit)) out += edit
            else if (!put) { out += next; put = true }
        }
        if (!put) out += next
        return out
    }

    /**
     * Find and replace over a whole PDF: [edits] with every [query] replaced in the lines [found] (those whose text in
     * the PDF holds it, on any page, and any line already changed, which is searched as it now reads) and in the other
     * words typed in this session (added text, or a changed line not among [found]). Also how many lines changed. A
     * line of [found] that ends up reading as the PDF has it is no longer a change, and added text left with no words
     * is taken out. A line joined into a paragraph edited as one block is searched, changed and counted in that block
     * only: an edit of its own would be ignored by [apply] (R236 b).
     */
    fun replaceAll(edits: List<Edit>, found: List<Span>, query: String, replacement: String, matchCase: Boolean): Pair<List<Edit>, Int> {
        var next = edits
        var count = 0
        val handled = HashSet<Pair<Int, Int>>()
        val inBlocks = edits.filterNot { it.isNew }.flatMapTo(HashSet()) { block -> block.joined.filter { it != block.index }.map { block.page to it } }
        for (span in found) {
            if (span.invisible) continue // hidden OCR text over a photo can't be edited
            if (span.page to span.index in inBlocks) continue
            handled += span.page to span.index
            val existing = next.lastOrNull { !it.isNew && it.page == span.page && it.index == span.index }
            val replaced = replaceIn(existing?.text ?: span.text, query, replacement, matchCase) ?: continue
            val original = unchanged(span)
            next = withEdit(next, (existing ?: original).copy(text = replaced), original)
            count++
        }
        val out = ArrayList<Edit>(next.size)
        for (edit in next) {
            val done = !edit.isNew && (edit.page to edit.index).let { it in handled || (it in inBlocks && edit.joined.isEmpty()) }
            val replaced = if (done) null else replaceIn(edit.text, query, replacement, matchCase)
            if (replaced == null) { out += edit; continue }
            count++
            if (edit.isNew && replaced.isBlank()) continue
            out += edit.copy(text = replaced)
        }
        return out to count
    }

    /**
     * How many of the lines [found] by a search Replace all leaves as they are because they can't be changed: hidden OCR
     * text over a scanned photo. An editor says so rather than leaving them out without a word (M1).
     */
    fun unchangeable(found: List<Span>): Int = found.count { it.invisible }

    /** Lines are never broken narrower than this (points): a sliver beside the page edge would give a word a line. */
    private const val MIN_WRAP_WIDTH = 60f

    /** Words made to fit before the next column are never made smaller than this share of their size ([fit]). */
    private const val MIN_FIT = 0.5f

    /** Where the first text to the right of new text [addition]'s start on its line begins, less a little room. */
    private fun nextAfter(analysis: PageAnalysis, addition: Edit): Float? {
        val size = addition.size.coerceAtLeast(1f)
        return analysis.spans.filter { !it.span.invisible && it.span.left > addition.x + 1f && addition.y >= it.span.top && addition.y <= it.span.bottom }
            .minOfOrNull { it.span.left }?.let { it - size * 0.3f }
    }

    /**
     * The right edge of the page's text, in display points: as far right as any line reaches, or the page's width less
     * the margin its text keeps on the left when the lines are all short; never past the page.
     */
    private fun rightEdge(analysis: PageAnalysis): Float {
        val shape = analysis.shape
        val shown = if (shape.rotation == 90 || shape.rotation == 270) shape.height else shape.width
        val left = (analysis.spans.minOfOrNull { it.span.left } ?: 36f).coerceIn(minOf(18f, shown / 3f), shown / 3f)
        val reached = analysis.spans.maxOfOrNull { it.span.right } ?: 0f
        return maxOf(reached, shown - left).coerceAtMost(shown - 12f)
    }

    /**
     * [text] as the lines to draw: a new line at each line break in it and, when [wrapWidth] is given, at a space
     * wherever the next word would pass it. A word longer than a whole line is broken where it fills one.
     */
    internal fun layout(text: String, wrapWidth: Float?, width: (String) -> Float): List<String> {
        val lines = ArrayList<String>()
        var offset = 0
        for (paragraph in text.split('\n')) {
            val from = offset
            offset += paragraph.length + 1
            if (wrapWidth == null || width(paragraph) <= wrapWidth) { lines += paragraph; continue }
            layoutRanges(text, from, from + paragraph.length, { wrapWidth }) { a, b -> width(text.substring(a, b)) }.forEach { lines += text.substring(it.first, it.last + 1) }
        }
        return lines
    }

    /**
     * The lines one paragraph (characters [from] until [to] of [text], no line breaks in it) breaks into, as ranges of
     * [text]: at a space wherever the next word would pass the line's width ([wrapWidth] by line number from 0, null
     * for no limit), and a word longer than a whole line where it fills one. [width] measures characters a until b, so
     * runs in other styles measure in their own fonts (document mode, R2). The space a line breaks at belongs to no
     * line; an empty paragraph is one empty range.
     */
    internal fun layoutRanges(text: String, from: Int, to: Int, wrapWidth: (Int) -> Float?, width: (Int, Int) -> Float): List<IntRange> {
        val lines = ArrayList<IntRange>()
        var lineStart = from
        var lineEnd = from
        var empty = true
        var at = from
        while (at <= to) {
            var wordEnd = at
            while (wordEnd < to && text[wordEnd] != ' ') wordEnd++
            val limit = wrapWidth(lines.size)
            if (empty || limit == null || width(lineStart, wordEnd) <= limit) {
                lineEnd = wordEnd
                empty = false
            } else {
                lines += lineStart until lineEnd
                lineStart = at
                lineEnd = wordEnd
            }
            // A word longer than a whole line is broken where it fills one.
            while (true) {
                val room = wrapWidth(lines.size) ?: break
                if (lineEnd - lineStart <= 1 || width(lineStart, lineEnd) <= room) break
                var cut = lineEnd - 1
                while (cut > lineStart + 1 && width(lineStart, cut) > room) cut--
                // Never between the two halves of one character (an emoji, a rare Chinese letter): half of one
                // cannot be drawn, and writing it failed the whole save.
                if (text[cut].isLowSurrogate() && text[cut - 1].isHighSurrogate()) { if (cut > lineStart + 1) cut-- else cut++ }
                if (cut >= lineEnd) break
                lines += lineStart until cut
                lineStart = cut
            }
            at = wordEnd + 1
        }
        lines += lineStart until lineEnd
        return lines
    }

    /** One line as it will be drawn: [along] and [down] from the block's starting point, in points. */
    private class Row(
        val text: String, val along: Float, val down: Float, val width: Float,
        /** Extra room at each space, for a line stretched to both edges. */
        val gap: Float,
        /** The paragraph's number (from 1) on its first line, for a list marker; 0 on the other lines. */
        val marker: Int
    )

    /**
     * Character spacing ([char]) and word spacing ([word]) in points, and horizontal scaling ([scale], 1 = as drawn), as
     * the PDF sets them (Tc, Tw, Tz): every letter's advance gains [char], a space's [word] too (only in a font of one
     * byte a letter, as PDF readers apply it), and the whole is then scaled along the line by [scale].
     */
    private class Spacing(val char: Float, val word: Float, val scale: Float, val kern: Kern? = null) {
        companion object { val NONE = Spacing(0f, 0f, 1f) }
    }

    /**
     * The line's own kerning, kept for the characters not changed (B5): [after] holds, for each character of [text],
     * the TJ adjustment to put after it (thousandths of the font size; positive brings the next letter closer), 0 for
     * none. Used only when a whole row reads exactly [text].
     */
    private class Kern(val text: String, val after: FloatArray)

    /** How long [text] is drawn with [choice] at [size] and [spacing], in points along the line. */
    private fun measure(choice: FontChoice, text: String, size: Float, spacing: Spacing): Float {
        if (text.isEmpty()) return 0f
        if (choice.shaper != null) return choice.width(text, size)
        var total = 0f
        for ((run, font) in choice.runs(text)) {
            val natural = runCatching { font.getStringWidth(run) / 1000f * size }.getOrDefault(0f)
            val letters = run.codePointCount(0, run.length)
            val spaces = if (spacing.word != 0f && font !is PDType0Font) run.count { it == ' ' } else 0
            total += natural + spacing.char * letters + spacing.word * spaces
        }
        val kerned = spacing.kern?.takeIf { it.text == text }?.after?.sum() ?: 0f
        return (total - kerned / 1000f * size) * spacing.scale
    }

    /**
     * The TJ adjustments that keep [data]'s own kerning between the letters [text] keeps from it: the characters the old
     * and new text start and end with alike, drawn in the line's own [font]. Between two such neighbours the gap the
     * PDF left (its TJ numbers, or each letter placed apart) is measured against the gap the font alone gives, and the
     * difference is put back. Null when there is nothing to keep.
     */
    private fun kernOf(data: SpanData, text: String, font: PDFont): Kern? {
        val chars = data.chars ?: return null
        val old = data.span.text
        if (chars.size != old.length || text.isEmpty()) return null
        var head = 0
        while (head < old.length && head < text.length && old[head] == text[head]) head++
        var tail = 0
        while (tail < old.length - head && tail < text.length - head && old[old.length - 1 - tail] == text[text.length - 1 - tail]) tail++
        val after = FloatArray(text.length)
        var any = false
        val scale = scaleOf(data.span.horizontalScaling)
        fun keep(o: Int, n: Int) {
            val a = chars[o] ?: return
            val b = chars[o + 1] ?: return
            val m = a.textMatrix
            val along = hypot(m.scaleX, m.shearY)
            val up = hypot(m.shearX, m.scaleY)
            if (up < 1e-6f) return
            val glyph = runCatching { font.getStringWidth(old[o].toString()) / 1000f }.getOrNull() ?: return
            val word = if (old[o] == ' ' && font !is PDType0Font) data.span.wordSpacing else 0f
            val natural = glyph * along + (data.span.charSpacing + word) * scale
            val extra = (b.xDirAdj - a.xDirAdj) - natural
            // More than a font size apart is not kerning (the next word placed on its own): left as the font sets it.
            if (abs(extra) > up) return
            val number = -extra * 1000f / (up * scale)
            if (abs(number) >= 0.05f) { after[n] = number; any = true }
        }
        for (i in 0 until head - 1) keep(i, i)
        for (t in 0 until tail - 1) keep(old.length - tail + t, text.length - tail + t)
        return if (any) Kern(text, after) else null
    }

    /** Shows [text] from the current point: in runs where the font changes ([current] tracks the font set), kerned by [kern]. */
    private fun show(stream: PDPageContentStream, choice: FontChoice, text: String, size: Float, kern: Kern?, current: Array<PDFont?>) {
        var index = 0
        for ((run, font) in choice.runs(text)) {
            if (font !== current[0]) { stream.setFont(font, size); current[0] = font }
            val parts = ArrayList<Any>()
            if (kern != null) {
                val piece = StringBuilder()
                for (k in run.indices) {
                    piece.append(run[k])
                    val number = kern.after[index + k]
                    if (number != 0f) { parts += piece.toString(); piece.clear(); parts += number }
                }
                if (piece.isNotEmpty()) parts += piece.toString()
            }
            if (parts.size <= 1) stream.showText(run) else stream.showTextWithPositioning(parts.toTypedArray())
            index += run.length
        }
    }

    /** An edit's lines, the size they are drawn at, and how far down the block reaches in all ([advance]). */
    private class Block(val rows: List<Row>, val size: Float, val raise: Float, val advance: Float)

    /**
     * Lays [edit]'s text out from its starting point: a line is placed in [box] (a length along the baseline) by the
     * edit's alignment, after its indents and the room a list marker takes; lines are broken at [wrapWidth] when given.
     */
    private fun plan(edit: Edit, choice: FontChoice, box: Float, wrapWidth: Float?, spacing: Spacing): Block {
        val full = edit.size.coerceIn(1f, 400f)
        val size = if (edit.script == Script.NONE) full else full * 0.62f
        val raise = when (edit.script) { Script.SUPER -> full * 0.36f; Script.SUB -> -full * 0.14f; Script.NONE -> 0f }
        val set = if (choice.shaper == null) spacing else Spacing.NONE
        val width: (String) -> Float = { s -> measure(choice, s, size, set) }
        val hang = if (edit.list == ListStyle.NONE) 0f else full * 1.5f
        val start = edit.indentLeft.coerceAtLeast(0f) + hang
        val inner = wrapWidth?.let { (it - start - edit.indentRight.coerceAtLeast(0f)).coerceAtLeast(MIN_WRAP_WIDTH / 2f) }
        val room = inner ?: (box - start - edit.indentRight.coerceAtLeast(0f)).coerceAtLeast(0f)
        val rows = ArrayList<Row>()
        var down = edit.spaceBefore.coerceAtLeast(0f)
        var number = 0
        for (paragraph in edit.text.split('\n')) {
            val lines = layout(paragraph, inner, width)
            if (paragraph.isNotBlank()) number++
            lines.forEachIndexed { i, line ->
                val w = width(line)
                val spaces = line.count { it == ' ' }
                val stretch = edit.align == Align.JUSTIFY && inner != null && i < lines.lastIndex && spaces > 0 && w < room
                val shift = when (edit.align) {
                    Align.LEFT, Align.JUSTIFY -> 0f
                    Align.CENTRE -> (room - w) / 2f
                    Align.RIGHT -> room - w
                }
                rows += Row(line, start + shift, down, if (stretch) room else w, if (stretch) (room - w) / spaces else 0f, if (i == 0 && paragraph.isNotBlank()) number else 0)
                down += full * edit.lineSpacing.coerceIn(0.8f, 4f)
            }
            down += edit.spaceAfter.coerceAtLeast(0f)
        }
        return Block(rows, size, raise, down)
    }

    /**
     * Draws [block] from the point ([ox], [oy]), its lines running along ([ux], [uy]) with up ([vx], [vy]): marker
     * colour behind, list markers, the words (or their outlines), then underline and strike-through. Returns the box
     * it takes in the page's own coordinates (min x, min y, max x, max y), or null when nothing was drawn.
     */
    private fun drawBlock(
        stream: PDPageContentStream, block: Block, edit: Edit, choice: FontChoice, rgb: Int,
        ux: Float, uy: Float, vx: Float, vy: Float, ox: Float, oy: Float, spacing: Spacing, markId: Int = 0, clip: FloatArray? = null
    ): FloatArray? {
        val size = block.size
        val full = edit.size.coerceIn(1f, 400f)
        val rows = block.rows.filter { it.text.isNotBlank() }
        if (rows.isEmpty()) return null
        fun colourOf(value: Int) = PDColor(
            floatArrayOf(((value shr 16) and 0xFF) / 255f, ((value shr 8) and 0xFF) / 255f, (value and 0xFF) / 255f),
            PDDeviceRGB.INSTANCE
        )
        val colour = colourOf(rgb)
        // A point [along] the baseline and [up] from it, for the row [down] from the start.
        fun px(along: Float, up: Float, down: Float) = ox + ux * along + vx * (up - down)
        fun py(along: Float, up: Float, down: Float) = oy + uy * along + vy * (up - down)
        val bounds = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        fun quad(a0: Float, a1: Float, u0: Float, u1: Float, down: Float, fill: Boolean) {
            val xs = floatArrayOf(px(a0, u0, down), px(a1, u0, down), px(a1, u1, down), px(a0, u1, down))
            val ys = floatArrayOf(py(a0, u0, down), py(a1, u0, down), py(a1, u1, down), py(a0, u1, down))
            if (!fill) {
                bounds[0] = minOf(bounds[0], xs.min()); bounds[1] = minOf(bounds[1], ys.min())
                bounds[2] = maxOf(bounds[2], xs.max()); bounds[3] = maxOf(bounds[3], ys.max())
                return
            }
            stream.moveTo(xs[0], ys[0])
            for (i in 1..3) stream.lineTo(xs[i], ys[i])
            stream.closePath()
            stream.fill()
        }
        val set = if (choice.shaper == null) spacing else Spacing.NONE
        val width: (String) -> Float = { s -> measure(choice, s, size, set) }
        // Each row as the pieces shown one after another: the whole line, or its words when it is stretched.
        fun pieces(row: Row): List<Pair<String, Float>> {
            if (row.gap == 0f) return listOf(row.text to row.along)
            var at = row.along
            return row.text.split(' ').map { word -> (word to at).also { at += width("$word ") + row.gap } }
        }
        val markerStart = edit.indentLeft.coerceAtLeast(0f)
        // Words drawn as shapes are marked, with how they were drawn, so a later session can edit or delete them (M1).
        val marked = choice.shaper != null && markId != 0
        if (marked) {
            val first = rows.first()
            val properties = "/Id $markId /Size ${pdfNumber(full)} /Colour ${rgb and 0xFFFFFF} /Bold ${edit.bold} /Italic ${edit.italic}" +
                " /X ${pdfNumber(px(first.along, 0f, first.down))} /Y ${pdfNumber(py(first.along, 0f, first.down))}"
            @Suppress("DEPRECATION") stream.appendRawCommands("/$SHAPED_TAG <<$properties>> BDC\n")
        }
        stream.saveGraphicsState()
        // Words too long for their column even at half size are cut off at its edges (m2): nothing is drawn past them.
        val clipFrom = clip?.get(0) ?: -Float.MAX_VALUE
        val clipTo = clip?.get(1) ?: Float.MAX_VALUE
        if (clip != null) {
            val low = -(block.advance + full * 2f)
            val high = full * 3f
            stream.moveTo(px(clipFrom, low, 0f), py(clipFrom, low, 0f))
            stream.lineTo(px(clipTo, low, 0f), py(clipTo, low, 0f))
            stream.lineTo(px(clipTo, high, 0f), py(clipTo, high, 0f))
            stream.lineTo(px(clipFrom, high, 0f), py(clipFrom, high, 0f))
            stream.closePath()
            stream.clip()
        }
        for (row in rows) {
            val from = if (row.marker > 0 && edit.list != ListStyle.NONE) markerStart else row.along
            quad(maxOf(from, clipFrom), minOf(row.along + row.width, clipTo), block.raise - full * 0.25f, block.raise + full * 0.9f, row.down, fill = false)
        }
        edit.highlight?.let { marker ->
            stream.setNonStrokingColor(colourOf(marker))
            for (row in rows) quad(row.along, row.along + row.width, block.raise - size * 0.24f, block.raise + size * 0.9f, row.down, fill = true)
        }
        stream.setNonStrokingColor(colour)
        if (edit.list == ListStyle.BULLET || edit.list == ListStyle.CHECK) {
            for (row in rows.filter { it.marker > 0 }) {
                if (edit.list == ListStyle.BULLET) {
                    // A round dot: four curves about its centre, a third of the way up the letters.
                    val r = full * 0.15f
                    val k = r * 0.5523f
                    val ca = markerStart + full * 0.45f
                    val cu = full * 0.33f
                    fun to(a: Float, u: Float) = px(ca + a, cu + u, row.down) to py(ca + a, cu + u, row.down)
                    fun curve(a1: Float, u1: Float, a2: Float, u2: Float, a3: Float, u3: Float) {
                        val (x1, y1) = to(a1, u1); val (x2, y2) = to(a2, u2); val (x3, y3) = to(a3, u3)
                        stream.curveTo(x1, y1, x2, y2, x3, y3)
                    }
                    to(r, 0f).let { (x, y) -> stream.moveTo(x, y) }
                    curve(r, k, k, r, 0f, r)
                    curve(-k, r, -r, k, -r, 0f)
                    curve(-r, -k, -k, -r, 0f, -r)
                    curve(k, -r, r, -k, r, 0f)
                    stream.closePath()
                    stream.fill()
                } else {
                    // An empty tick box: a square with a smaller one taken out of it.
                    val a0 = markerStart + full * 0.15f
                    val side = full * 0.62f
                    val line = full * 0.06f
                    val xs = floatArrayOf(a0, a0 + side, a0 + side, a0)
                    val us = floatArrayOf(0f, 0f, side, side)
                    for (inset in listOf(0f, line)) {
                        val sx = floatArrayOf(xs[0] + inset, xs[1] - inset, xs[2] - inset, xs[3] + inset)
                        val su = floatArrayOf(us[0] + inset, us[1] + inset, us[2] - inset, us[3] - inset)
                        stream.moveTo(px(sx[0], su[0], row.down), py(sx[0], su[0], row.down))
                        for (i in 1..3) stream.lineTo(px(sx[i], su[i], row.down), py(sx[i], su[i], row.down))
                        stream.closePath()
                    }
                    stream.fillEvenOdd()
                }
            }
        }
        // A slant drawn on for an italic the font doesn't have: the up direction leans forward by about 12 degrees.
        val lean = if (choice.synthItalic) 0.21f else 0f
        if (edit.list == ListStyle.NUMBER) {
            val numbers = choice.font?.takeIf { canShow(it, "0123456789.") } ?: standardFont(Family.SANS, bold = edit.bold, italic = false)
            stream.beginText()
            stream.setFont(numbers, full)
            for (row in rows.filter { it.marker > 0 }) {
                stream.setTextMatrix(Matrix(ux, uy, vx, vy, px(markerStart, 0f, row.down), py(markerStart, 0f, row.down)))
                stream.showText("${row.marker}.")
            }
            stream.endText()
        }
        val shaper = choice.shaper
        if (shaper != null) {
            for (row in rows) for ((piece, at) in pieces(row)) {
                val contours = runCatching { shaper.outline(piece, choice.family, choice.bold, choice.italic) }.getOrDefault(emptyList())
                var any = false
                for (contour in contours) {
                    if (contour.size < 6) continue
                    for (i in contour.indices step 2) {
                        val x = px(at + contour[i] * size, block.raise + contour[i + 1] * size, row.down)
                        val y = py(at + contour[i] * size, block.raise + contour[i + 1] * size, row.down)
                        if (i == 0) stream.moveTo(x, y) else stream.lineTo(x, y)
                    }
                    stream.closePath()
                    any = true
                }
                if (any) stream.fill()
            }
        } else {
            // Colours and line width before the text object: PDFBox refuses some graphics settings inside one.
            if (choice.synthBold) {
                stream.setStrokingColor(colour)
                stream.setLineWidth(size * 0.035f)
            }
            stream.beginText()
            stream.setFont(choice.font, size)
            if (choice.synthBold) stream.setRenderingMode(RenderingMode.FILL_STROKE)
            // The line's own spacing and scaling (B3): set once, kept until the graphics state is restored.
            if (set.char != 0f) stream.setCharacterSpacing(set.char)
            if (set.word != 0f) stream.setWordSpacing(set.word)
            if (set.scale != 1f) stream.setHorizontalScaling(set.scale * 100f)
            val current = arrayOf<PDFont?>(choice.font)
            for (row in rows) for ((piece, at) in pieces(row)) {
                if (piece.isEmpty()) continue
                stream.setTextMatrix(Matrix(ux, uy, vx + ux * lean, vy + uy * lean, px(at, block.raise, row.down), py(at, block.raise, row.down)))
                show(stream, choice, piece, size, set.kern?.takeIf { it.text == piece }, current)
            }
            if (choice.synthBold) stream.setRenderingMode(RenderingMode.FILL)
            stream.endText()
        }
        if (edit.underline) for (row in rows) quad(row.along, row.along + row.width, block.raise - size * 0.14f, block.raise - size * 0.08f, row.down, fill = true)
        if (edit.strike) for (row in rows) quad(row.along, row.along + row.width, block.raise + size * 0.25f, block.raise + size * 0.31f, row.down, fill = true)
        stream.restoreGraphicsState()
        @Suppress("DEPRECATION") if (marked) stream.appendRawCommands("EMC\n")
        return bounds
    }

    // ---- Document mode (R2): styled runs ------------------------------------------------------------------------

    /**
     * The fonts styled runs ([Edit.runs], [RunStyle]) are drawn in, chosen as for any edit ([chooseFont]: the PDF's own
     * font named by [RunStyle.fontRef] when it has the letters, its other weight, a carried font, a standard one, the
     * phone's wide font; a shaper for Indian scripts) and kept, so measuring for layout and drawing agree. Fonts are
     * looked up on the page they come from before anything is cut; [prepare] the text first so one choice covers all of it.
     */
    class RichFonts(
        private val doc: PDDocument, private val unicodeFont: (PDDocument) -> PDFont? = { null }, private val shaper: Shaper? = null,
        private val fonts: FontSource? = null
    ) {
        private data class Key(val page: Int, val fontRef: String, val family: Family, val bold: Boolean, val italic: Boolean, val shaped: Boolean)
        private val analyses = HashMap<Int, PageAnalysis?>()
        private val wanted = HashMap<Key, StringBuilder>()
        private val chosen = HashMap<Key, FontChoice?>()
        private val loaded = HashMap<Triple<Family, Boolean, Boolean>, PDFont?>()
        private var unicode: PDFont? = null
        private var unicodeLoaded = false
        private val unicodeOnce: () -> PDFont? = {
            if (!unicodeLoaded) { unicode = runCatching { unicodeFont(doc) }.getOrNull(); unicodeLoaded = true }
            unicode
        }
        private val carried: (Family, Boolean, Boolean) -> PDFont? = { family, bold, italic ->
            if (fonts == null || !family.carried) null
            else loaded.getOrPut(Triple(family, bold, italic)) { runCatching { fonts!!.load(doc, family, bold, italic) }.getOrNull() }
        }

        private fun keyOf(page: Int, style: RunStyle, text: String) =
            Key(page, style.fontRef, style.family, style.bold, style.italic, shaper != null && needsShaping(text))

        /**
         * Forgets which text was noted, for the same unchanged document asked about again: the pages read and the fonts
         * loaded stay, so asking after each change does not read the whole page again (F953).
         */
        fun again(): RichFonts { wanted.clear(); chosen.clear(); return this }

        /** Notes that [text] will be drawn in [style] with fonts from [page] (before the first [measure]). */
        fun prepare(page: Int, style: RunStyle, text: String) {
            if (text.isEmpty()) return
            wanted.getOrPut(keyOf(page, style, text)) { StringBuilder() }.append(text)
        }

        /** Measures runs with fonts from [page], with [charSpacing] points after each letter and [scale] (Tz as a factor). */
        fun measure(page: Int, charSpacing: Float = 0f, scale: Float = 1f): DocLayout.TextShaper = DocLayout.TextShaper { text, style ->
            if (text.isEmpty()) 0f
            else choice(page, style, text)?.let { measure(it, text, style.size.coerceIn(1f, 400f), Spacing(charSpacing, 0f, scale)) } ?: 0f
        }

        /** True when the run would be drawn as shapes ([Shaper]). */
        fun shaped(page: Int, style: RunStyle, text: String): Boolean = choice(page, style, text)?.shaper != null

        fun choice(page: Int, style: RunStyle, text: String): FontChoice? {
            val key = keyOf(page, style, text)
            if (key in chosen) {
                val c = chosen[key]
                if (c != null && covers(c, text)) return c
                return compute(page, style, text)
            }
            val all = (wanted[key]?.toString().orEmpty() + text)
            val c = compute(page, style, all)
            chosen[key] = c
            return if (c != null && covers(c, text)) c else compute(page, style, text)
        }

        private fun covers(c: FontChoice, text: String): Boolean {
            if (c.shaper != null) return true
            val font = c.font ?: return false
            if (canShow(font, text)) return true
            val other = c.fallback ?: return false
            var i = 0
            while (i < text.length) {
                val n = Character.charCount(text.codePointAt(i))
                val letter = text.substring(i, i + n)
                if (!canShow(font, letter) && !canShow(other, letter)) return false
                i += n
            }
            return true
        }

        private fun compute(page: Int, style: RunStyle, text: String): FontChoice? {
            val plain = text.replace('\n', ' ')
            val family = if (style.family == Family.ORIGINAL) Family.SANS else style.family
            val edit = Edit(page, 0, plain, family = family, bold = style.bold, italic = style.italic, size = style.size)
            if (shaper != null && needsShaping(plain)) return chooseStandard(null, edit, unicodeOnce, shaper, carried)
            if (page !in 0 until doc.numberOfPages) return chooseStandard(null, edit, unicodeOnce, shaper, carried)
            val analysis = analyses.getOrPut(page) { runCatching { analyse(doc, page) }.getOrNull() }
            val candidates = if (style.fontRef.isEmpty() || style.family.carried) emptyList()
            else analysis?.spans.orEmpty().filter { !it.span.invisible && it.shaped == null && it.span.fontName == style.fontRef }
            val data = candidates.firstOrNull { it.span.bold == style.bold && it.span.italic == style.italic } ?: candidates.firstOrNull()
            return if (data != null) chooseFont(doc.getPage(page), data, edit.copy(family = Family.ORIGINAL), unicodeOnce, shaper, carried)
            else chooseStandard(null, edit, unicodeOnce, shaper, carried)
        }
    }

    /** [edit]'s text as paragraphs of styled runs ([Edit.runs]), with the edit's paragraph settings. */
    private fun richParagraphs(edit: Edit): List<com.example.scanpro.imaging.doc.DocParagraph> {
        val out = ArrayList<com.example.scanpro.imaging.doc.DocParagraph>()
        var from = 0
        val align = when (edit.align) {
            Align.LEFT -> com.example.scanpro.imaging.doc.DocAlign.LEFT
            Align.CENTRE -> com.example.scanpro.imaging.doc.DocAlign.CENTRE
            Align.RIGHT -> com.example.scanpro.imaging.doc.DocAlign.RIGHT
            Align.JUSTIFY -> com.example.scanpro.imaging.doc.DocAlign.JUSTIFY
        }
        val base = edit.runs.firstOrNull()?.style ?: RunStyle("", edit.family, edit.size, edit.bold, edit.italic, edit.colour ?: 0)
        for ((k, paragraph) in edit.text.split('\n').withIndex()) {
            val to = from + paragraph.length
            val runs = edit.runs.mapNotNull { r ->
                val a = maxOf(r.start, from)
                val b = minOf(r.end, to)
                if (b > a) com.example.scanpro.imaging.doc.DocRun(edit.text.substring(a, b), r.style) else null
            }.ifEmpty { listOf(com.example.scanpro.imaging.doc.DocRun(paragraph, base)) }
            out += com.example.scanpro.imaging.doc.DocParagraph(
                runs = runs, region = com.example.scanpro.imaging.doc.DocRect(0f, 0f, 0f, 0f), align = align,
                indentLeft = edit.indentLeft, indentRight = edit.indentRight, firstIndent = if (k == 0) edit.firstIndent else 0f,
                spaceBefore = edit.spaceBefore, spaceAfter = edit.spaceAfter, lineSpacing = edit.lineSpacing,
                list = if (k == 0) edit.list else ListStyle.NONE, listMarker = if (k == 0) edit.marker else ""
            )
            from = to + 1
        }
        return out
    }

    /**
     * Draws a new edit with styled runs ([Edit.runs]) laid out by [DocLayout]: each run in its own font, size and colour,
     * justified lines with Tw (or word by word in a font of two bytes a letter), list marker, marker colour, underline
     * and strike-through per run. Returns its box in the page's own coordinates, or null when nothing was drawn.
     */
    private fun drawRich(stream: PDPageContentStream, shape: PageShape, edit: Edit, rich: RichFonts): FloatArray? {
        val fontPage = if (edit.fontsFrom >= 0) edit.fontsFrom else edit.page
        val scale = scaleOf(edit.scaling)
        val measure = rich.measure(fontPage, edit.letterSpacing, scale)
        val left = edit.x + edit.dx
        val right = if (edit.width > 0f) left + edit.width else Float.POSITIVE_INFINITY
        var baseline = edit.y + edit.dy
        val (ux, uy, vx, vy) = shape.upright()
        val bounds = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        fun colourOf(value: Int) = PDColor(
            floatArrayOf(((value shr 16) and 0xFF) / 255f, ((value shr 8) and 0xFF) / 255f, (value and 0xFF) / 255f), PDDeviceRGB.INSTANCE
        )
        // A display box (x from a to b, y from top to bottom) filled, or only counted into the bounds.
        fun box(a: Float, b: Float, top: Float, bottom: Float, fill: Boolean) {
            val corners = listOf(shape.toPage(a, top), shape.toPage(b, top), shape.toPage(b, bottom), shape.toPage(a, bottom))
            if (!fill) {
                for ((x, y) in corners) { bounds[0] = minOf(bounds[0], x); bounds[1] = minOf(bounds[1], y); bounds[2] = maxOf(bounds[2], x); bounds[3] = maxOf(bounds[3], y) }
                return
            }
            val xs = corners.map { it.first }; val ys = corners.map { it.second }
            if (xs.distinct().size <= 2 && ys.distinct().size <= 2) {
                // Axis-aligned on the page: a real rectangle ("re"), which Document mode's extractor reads back as an underline or a fill.
                stream.addRect(xs.min(), ys.min(), xs.max() - xs.min(), ys.max() - ys.min())
            } else {
                stream.moveTo(corners[0].first, corners[0].second)
                for (i in 1..3) stream.lineTo(corners[i].first, corners[i].second)
                stream.closePath()
            }
            stream.fill()
        }
        var any = false
        val paragraphs = richParagraphs(edit)
        for ((k, p) in paragraphs.withIndex()) {
            if (k > 0) baseline += p.spaceBefore + DocLayout.step(p, DocLayout.firstSize(p))
            val laid = DocLayout.paragraph(p, left, right, baseline, measure, edit.wordSpacing, edit.justifyLast && k == paragraphs.lastIndex)
            baseline = laid.lastBaseline + p.spaceAfter
            val items = laid.lines.flatMap { line -> line.pieces.map { line to it } } + listOfNotNull(laid.marker?.let { laid.lines.first() to it })
            for ((line, piece) in items) {
                if (piece.text.isEmpty()) continue
                val style = piece.style
                val size = style.size.coerceIn(1f, 400f)
                val rise = when (style.script) { Script.SUPER -> line.size * 0.33f; Script.SUB -> -line.size * 0.14f; Script.NONE -> 0f }
                val y = line.baseline - rise
                val ws = if (piece.start < 0) 0f else line.wordSpacing
                val choice = rich.choice(fontPage, style, piece.text) ?: continue
                box(piece.x, piece.right, y - size * 0.9f, y + size * 0.25f, fill = false)
                stream.saveGraphicsState()
                style.highlight?.let { marker ->
                    stream.setNonStrokingColor(colourOf(marker))
                    box(piece.x, piece.right, y - size * 0.9f, y + size * 0.24f, fill = true)
                }
                stream.setNonStrokingColor(colourOf(style.colour))
                val shapes = choice.shaper
                if (shapes != null) {
                    val contours = runCatching { shapes.outline(piece.text, choice.family, choice.bold, choice.italic) }.getOrDefault(emptyList())
                    var drawn = false
                    for (contour in contours) {
                        if (contour.size < 6) continue
                        for (i in contour.indices step 2) {
                            val (px, py) = shape.toPage(piece.x + contour[i] * size, y - contour[i + 1] * size)
                            if (i == 0) stream.moveTo(px, py) else stream.lineTo(px, py)
                        }
                        stream.closePath()
                        drawn = true
                    }
                    if (drawn) stream.fill()
                } else {
                    if (choice.synthBold) { stream.setStrokingColor(colourOf(style.colour)); stream.setLineWidth(size * 0.035f) }
                    val lean = if (choice.synthItalic) 0.21f else 0f
                    stream.beginText()
                    stream.setFont(choice.font!!, size)
                    if (choice.synthBold) stream.setRenderingMode(RenderingMode.FILL_STROKE)
                    if (edit.letterSpacing != 0f) stream.setCharacterSpacing(edit.letterSpacing)
                    if (scale != 1f) stream.setHorizontalScaling(scale * 100f)
                    val current = arrayOf<PDFont?>(choice.font)
                    // Tw stretches a justified line where the font takes it (one byte a letter, no stand-in); else word by word.
                    val byTw = ws != 0f && choice.fallback == null && choice.font !is PDType0Font
                    val parts: List<Pair<String, Float>> = if (ws == 0f || byTw) listOf(piece.text to piece.x) else {
                        var at = piece.x
                        piece.text.split(' ').map { word -> (word to at).also { at += measure.width("$word ", style) + ws } }
                    }
                    if (byTw) stream.setWordSpacing(ws / scale)
                    for ((text, x) in parts) {
                        if (text.isEmpty()) continue
                        val (px, py) = shape.toPage(x, y)
                        stream.setTextMatrix(Matrix(ux, uy, vx + ux * lean, vy + uy * lean, px, py))
                        show(stream, choice, text, size, null, current)
                    }
                    stream.endText()
                }
                stream.setNonStrokingColor(colourOf(style.colour))
                if (style.underline) box(piece.x, piece.right, y + size * 0.08f, y + size * 0.14f, fill = true)
                if (style.strike) box(piece.x, piece.right, y - size * 0.31f, y - size * 0.25f, fill = true)
                stream.restoreGraphicsState()
                any = true
            }
        }
        return if (any) bounds else null
    }

    /** [value] as a PDF number: plain decimals, never an exponent. */
    private fun pdfNumber(value: Float): String =
        if (!value.isFinite()) "0" else java.math.BigDecimal(value.toDouble()).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    /** A new number to mark words drawn as shapes with ([SHAPED_TAG]). */
    private fun newMark(): Int = kotlin.random.Random.nextInt(1, Int.MAX_VALUE)

    private fun unit(x: Float, y: Float): Pair<Float, Float>? {
        val length = hypot(x, y)
        return if (length < 1e-6f) null else (x / length) to (y / length)
    }

    /** True when [font] can draw every character of [text]: it encodes them, and an embedded font has their glyphs. */
    internal fun canShow(font: PDFont, text: String): Boolean = runCatching {
        if (font is PDType3Font) return@runCatching false
        // Line breaks are places to start a new line, not letters to draw.
        val bytes = font.encode(text.replace("\n", ""))
        if (font.isEmbedded) {
            val input = ByteArrayInputStream(bytes)
            while (input.available() > 0) if (!PdfOwnLetters.drawn(font, font.readCode(input))) return@runCatching false
        }
        true
    }.getOrDefault(false)

    private fun standardFont(family: Family, bold: Boolean, italic: Boolean): PDFont = when (family) {
        Family.SERIF -> when {
            bold && italic -> PDType1Font.TIMES_BOLD_ITALIC
            bold -> PDType1Font.TIMES_BOLD
            italic -> PDType1Font.TIMES_ITALIC
            else -> PDType1Font.TIMES_ROMAN
        }
        Family.MONO -> when {
            bold && italic -> PDType1Font.COURIER_BOLD_OBLIQUE
            bold -> PDType1Font.COURIER_BOLD
            italic -> PDType1Font.COURIER_OBLIQUE
            else -> PDType1Font.COURIER
        }
        else -> when {
            bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
            bold -> PDType1Font.HELVETICA_BOLD
            italic -> PDType1Font.HELVETICA_OBLIQUE
            else -> PDType1Font.HELVETICA
        }
    }

    // ---- font names ---------------------------------------------------------------------------------------------

    private val SHOW_TEXT = setOf("Tj", "TJ", "'", "\"")
    private val WEIGHT_WORDS = Regex("(?i)(bold|black|heavy|semibold|demibold|extrabold|ultrabold|medium|light|thin|regular|book|roman|italic|oblique|it|mt|ps)")

    /** The font's name without the six-letter subset tag ("ABCDEF+Arial-BoldMT" gives "Arial-BoldMT"). */
    internal fun baseName(name: String?): String = name.orEmpty().substringAfter('+', name.orEmpty())

    /** The family part of a font name, for finding its other weights: "Arial-BoldMT" and "ArialMT" both give "arial". */
    internal fun familyKey(name: String?): String =
        baseName(name).split('-', ',', '_', ' ').first().replace(WEIGHT_WORDS, "").lowercase()

    internal fun isBold(font: PDFont?): Boolean {
        if (font == null) return false
        val descriptor = font.fontDescriptor
        if (descriptor != null && (descriptor.isForceBold || descriptor.fontWeight >= 600f)) return true
        val name = baseName(font.name).lowercase()
        return listOf("bold", "black", "heavy", "semibold", "demibold").any { it in name }
    }

    internal fun isItalic(font: PDFont?): Boolean {
        if (font == null) return false
        val descriptor = font.fontDescriptor
        if (descriptor != null && (descriptor.isItalic || abs(descriptor.italicAngle) > 0.5f)) return true
        val name = baseName(font.name).lowercase()
        return "italic" in name || "oblique" in name
    }

    /** A standard family that looks like [font]: serif for Times-like names, monospaced for Courier-like ones. */
    internal fun guessFamily(font: PDFont?): Family =
        familyOfName(font?.name, font?.fontDescriptor?.isFixedPitch == true, font?.fontDescriptor?.isSerif == true)

    /** [guessFamily] from a font's name (and what its descriptor says, when known): for a preview that has no font object. */
    internal fun familyOfName(fontName: String?, fixedPitch: Boolean = false, serif: Boolean = false): Family {
        val name = baseName(fontName).lowercase()
        return when {
            listOf("courier", "mono", "consol", "menlo", "typewriter").any { it in name } || fixedPitch -> Family.MONO
            listOf("times", "serif", "roman", "georgia", "garamond", "cambria", "book", "minion", "palatino").any { it in name && "sans" !in name } ||
                serif -> Family.SERIF
            else -> Family.SANS
        }
    }
}

/** The unicode font helper as the app uses it: a phone font that covers more than Western text, or none. */
internal fun phoneUnicodeFont(document: PDDocument): PDFont? =
    PdfTextLayer.loadFont(document).takeIf { it is PDType0Font }
