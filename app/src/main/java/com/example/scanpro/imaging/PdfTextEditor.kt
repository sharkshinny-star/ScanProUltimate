package com.example.scanpro.imaging

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.SetLineJoinStyle
import com.tom_roush.pdfbox.contentstream.operator.state.SetLineWidth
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
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDTransparencyGroup
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import com.example.scanpro.imaging.doc.DocClusters
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.RunStyle
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
        /**
         * Which way the words read on the page as it is shown: 0 across it, 90 up it, 180 upside down, 270 down it; -1 at
         * another angle (F976).
         */
        val turn: Int = 0,
        /**
         * For words in a nested drawing (a form XObject, as most charts are): the page's own instruction that draws it, as
         * [com.example.scanpro.imaging.doc.DocObjects] counts them (F1083). -1 for the page's own words, and for a line with some of both.
         */
        val form: Int = -1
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
        val cutHidden: Boolean = false,
        /** Document mode (F896): of the spans [index] and [joined] only these letters are cut out, the others stay as they are. Empty: all. */
        val parts: List<Part> = emptyList(),
        /** For [runs]: which way the words read from ([x], [y]) on the page as it is shown ([Span.turn]): 90 up it, 180 upside down, 270 down it. */
        val turn: Int = 0
    ) {
        val isNew: Boolean get() = index == NEW
        internal val fontPage: Int get() = if (fontsFrom >= 0) fontsFrom else page
    }

    /** Characters [start] until [end] of an [Edit.text] drawn in [style] (document mode, R2). */
    data class StyledRange(val start: Int, val end: Int, val style: RunStyle)

    /**
     * Words [parts] of [page] that are not edited moved down by [dy] display points (up when negative), their own letters
     * kept exactly (each show-text instruction is written again with a text rise). Generalises [Edit.pushBelow] from the
     * lines under one edit to whole blocks (document mode reflow, R2).
     */
    data class BlockShift(val page: Int, val parts: List<Part>, val dy: Float)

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

        /** [letter] as a picture, when the phone draws it in colours of its own (an emoji) and has no outline of it. */
        fun picture(letter: String): Picture? = null
    }

    /** A letter drawn as a picture, measured in parts of its size: [left] and [bottom] from where it starts on the baseline. */
    class Picture(val bitmap: android.graphics.Bitmap, val left: Float, val bottom: Float, val width: Float, val height: Float)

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
        val spaceBefore: Boolean = false,
        /** Which of the letters drawn for [span] it is (F896); null for all of them. */
        val letters: IntRange? = null
    ) {
        /** The baseline its letters stand on. */
        val baseline: Float get() = bottom - 0.25f * span.fontSize.coerceAtLeast(1f)
        val part: Part get() = Part(span.index, letters)
    }

    /**
     * What a cut or a move takes hold of (document mode, F896): the letters [letters] of span [span] of a page, or all of them.
     * One span often holds words of two columns, or a whole table row, drawn in one go: what happens to one of them must not
     * happen to the others.
     */
    data class Part(val span: Int, val letters: IntRange? = null)

    /**
     * Words on one baseline that read as one phrase (document mode, R1): spans of any style next to one another, joined
     * where the gap is under [JOIN_GAP_EM] of the font size. So a line set word by word, or with a bold word inside it,
     * is one line, while table cells and columns, a wide gap apart, stay separate lines.
     */
    data class TextLine(val page: Int, val runs: List<LineRun>, val baseline: Float) {
        /** The words themselves, without small raised or lowered letters among them ("15th", F897). */
        private val words: List<LineRun> = run {
            val size = runs.maxOfOrNull { it.span.fontSize } ?: 0f
            if (runs.all { it.span.fontSize > SCRIPT_SIZE * size }) runs else runs.filter { abs(it.baseline - baseline) <= 0.1f * size }.ifEmpty { runs }
        }
        // Worked out once (F1040): the passes that look for columns and tables ask for these thousands of times on a crowded page.
        val left: Float = runs.minOf { it.left }
        val top: Float = words.minOf { it.top }
        val right: Float = runs.maxOf { it.right }
        val bottom: Float = words.maxOf { it.bottom }
        val text: String = runs.singleOrNull()?.text ?: buildString { runs.forEachIndexed { i, r -> if (i > 0 && r.spaceBefore) append(' '); append(r.text) } }
        /** The size most of the line's letters are drawn at. */
        val size: Float = runs.singleOrNull()?.span?.fontSize ?: runs.groupBy { it.span.fontSize }.maxByOrNull { (_, rs) -> rs.sumOf { it.text.length } }?.key ?: 12f
        val invisible: Boolean get() = runs.all { it.span.invisible }
        val shaped: Boolean get() = runs.any { it.span.shaped }
        /** True for words that do not read across the page as it is shown (F976). */
        val turned: Boolean get() = runs.any { it.span.turn != 0 }
    }

    /** Gap (in font sizes) under which neighbouring words on one baseline belong to one line. */
    const val JOIN_GAP_EM = 1.0f

    /** Letters up to this part of the size of the words beside them can be raised or lowered ones. */
    const val SCRIPT_SIZE = 0.87f

    /**
     * An upright line drawn on the page, in display points. Words on either side of one that is taller than they are belong to
     * different cells, however close together they stand (F899).
     */
    data class Wall(val x: Float, val top: Float, val bottom: Float) {
        /** True when it stands between words that end at [left] and words that start at [right], letters [size] high on [baseline]. */
        fun parts(left: Float, right: Float, baseline: Float, size: Float): Boolean =
            x > left - 0.15f * size && x < right + 0.15f * size && bottom - top >= 1.1f * size && top <= baseline - 0.6f * size && bottom >= baseline - 0.1f * size
    }

    /** The lines of page [pageIndex] (0-based), top to bottom and left to right on each baseline; none goes through one of [walls]. */
    fun lines(doc: PDDocument, pageIndex: Int, joinGapEm: Float = JOIN_GAP_EM, walls: List<Wall> = emptyList()): List<TextLine> =
        linesOf(pageIndex, analyse(doc, pageIndex), joinGapEm, walls)

    private fun linesOf(pageIndex: Int, analysis: PageAnalysis, joinGapEm: Float = JOIN_GAP_EM, walls: List<Wall> = emptyList()): List<TextLine> {
        val pieces = analysis.spans.map { piecesOf(it, analysis.shape.rotation, joinGapEm, walls) }
        val holes = filledGaps(analysis.spans, pieces.flatten())
        val cut = if (holes.isEmpty()) pieces else pieces.mapIndexed { i, own -> holes[i]?.let { piecesOf(analysis.spans[i], analysis.shape.rotation, joinGapEm, walls, it) } ?: own }
        return joinLines(pageIndex, cut.flatten(), joinGapEm, walls, scripts = true)
    }

    /**
     * Where a run has a gap that raised or lowered letters stand in, by the run's number: the letters after such gaps (F985). "10th and
     * 25th" drawn as "10   and 25" with both "th" put in later read as that line and one more with "th th" above it.
     */
    private fun filledGaps(spans: List<SpanData>, pieces: List<LineRun>): Map<Int, Set<Int>> {
        fun plain(r: LineRun) = !r.span.invisible && !r.span.shaped && r.span.turn == 0
        val biggest = pieces.maxOfOrNull { it.span.fontSize } ?: return emptyMap()
        val small = pieces.filter { plain(it) && it.span.fontSize <= SCRIPT_SIZE * biggest && it.text.length <= SCRIPT_LETTERS }
        if (small.isEmpty()) return emptyMap()
        val sorted = pieces.filter(::plain).sortedBy { it.baseline }
        val out = HashMap<Int, MutableSet<Int>>()
        for (raised in small) {
            val from = sorted.binarySearch { it.baseline.compareTo(raised.baseline - 0.4f * biggest) }.let { if (it < 0) -it - 1 else it }
            for (i in from until sorted.size) {
                val words = sorted[i]
                if (words.baseline > raised.baseline + 0.75f * biggest) break
                if (raised.left <= words.left || raised.right >= words.right || !isScriptOf(raised, words)) continue
                val data = spans[words.span.index]
                val dx = data.span.left - data.positions.first().xDirAdj
                val slack = 0.1f * words.span.fontSize
                val shown = data.positions.indices.filter { !data.positions[it].unicode.isNullOrBlank() }
                val after = shown.indexOfFirst { data.positions[it].xDirAdj + dx >= raised.right - slack }
                val before = shown.getOrNull(after - 1)?.let { data.positions[it] } ?: continue
                if (before.xDirAdj + before.widthDirAdj + dx <= raised.left + slack) out.getOrPut(words.span.index) { HashSet() } += shown[after]
            }
        }
        return out
    }

    /** True when [small] is as much smaller and higher (or lower) than [words] as raised letters are. */
    private fun isScriptOf(small: LineRun, words: LineRun): Boolean {
        val full = words.span.fontSize.coerceAtLeast(1f)
        val size = small.span.fontSize.coerceAtLeast(1f)
        val up = (words.baseline - small.baseline) / full
        return size <= SCRIPT_SIZE * full && size >= 0.4f * full && (up in 0.12f..0.75f || up in -0.4f..-0.05f)
    }

    /** A page's words read once: its [spans], its [lines], and which instructions of its own content draw each run of them. */
    class PageText(val spans: List<Span>, val lines: List<TextLine>, private val drawnBy: Map<Part, Set<Int>>) {
        /** The instructions (by number, as the content's parser counts them) that draw [run]; none for words inside a nested drawing. */
        fun instructions(run: LineRun): Set<Int> = drawnBy[run.part].orEmpty()
    }

    /** [spans] and [lines] of page [pageIndex] in one reading, with the instructions that draw them. */
    fun read(doc: PDDocument, pageIndex: Int, walls: List<Wall> = emptyList()): PageText {
        val analysis = analyse(doc, pageIndex)
        val lines = linesOf(pageIndex, analysis, walls = walls)
        val drawnBy = HashMap<Part, Set<Int>>()
        for (line in lines) for (run in line.runs) drawnBy.getOrPut(run.part) {
            lettersOf(analysis.spans[run.span.index], run.letters).mapNotNullTo(HashSet()) { analysis.glyphOf[it]?.ref?.op }
        }
        return PageText(analysis.spans.map { it.span }, lines, drawnBy)
    }

    /** The letters [letters] of those drawn for [data]; all of them when null. */
    private fun lettersOf(data: SpanData, letters: IntRange?): List<TextPosition> =
        if (letters == null) data.positions else data.positions.subList(letters.first.coerceIn(0, data.positions.size), (letters.last + 1).coerceIn(0, data.positions.size))

    /**
     * The small raised and lowered letters among [pieces] ("15th", "m2", the number of a note), each with the words beside it on
     * whose line it reads (F897). On a baseline of their own they were a line of their own: every letter with "15th" in it was
     * cut into several paragraphs there, and the words moved while those letters stayed behind.
     */
    private fun scriptsOf(pieces: List<LineRun>): Map<LineRun, LineRun> {
        val out = IdentityHashMap<LineRun, LineRun>()
        val biggest = pieces.maxOfOrNull { it.span.fontSize } ?: return out
        if (pieces.all { it.span.fontSize > SCRIPT_SIZE * biggest }) return out
        val sorted = pieces.sortedBy { it.baseline }
        for (small in pieces.filter { !it.span.invisible && !it.span.shaped && it.span.turn == 0 && it.text.length <= SCRIPT_LETTERS }.sortedBy { it.left }) {
            val size = small.span.fontSize.coerceAtLeast(1f)
            val from = sorted.binarySearch { it.baseline.compareTo(small.baseline - 0.4f * biggest) }.let { if (it < 0) -it - 1 else it }
            var words: LineRun? = null
            var nearest = Float.MAX_VALUE
            for (i in from until sorted.size) {
                val other = sorted[i]
                if (other.baseline > small.baseline + 0.75f * biggest) break
                if (other === small || other.span.invisible || other.span.shaped || other.span.turn != 0) continue
                val full = other.span.fontSize.coerceAtLeast(1f)
                val up = (other.baseline - small.baseline) / full
                val behind = small.left - other.right
                val whose = out[other]
                if (whose != null) {
                    // One more of the same: "[1] [2]".
                    if (abs(up) <= 0.15f && abs(full - size) <= 0.15f * size && behind >= -0.2f * size && behind <= size && behind < nearest) { words = whose; nearest = behind }
                    continue
                }
                if (!isScriptOf(small, other)) continue
                val gap = if (behind >= -0.2f * full) behind else other.left - small.right
                if (gap >= -0.2f * full && gap <= 0.3f * full && gap < nearest) { words = other; nearest = gap }
            }
            words?.let { out[small] = it }
        }
        return out
    }

    /** A raised piece longer than this is a small line of its own beside a large one. */
    private const val SCRIPT_LETTERS = 24

    /** [pieces] (from any source: a page's spans, OCR words) made [TextLine]s, as [lines] does. [scripts]: small raised letters join the words beside them. */
    fun joinLines(pageIndex: Int, pieces: List<LineRun>, joinGapEm: Float = JOIN_GAP_EM, walls: List<Wall> = emptyList(), scripts: Boolean = false): List<TextLine> {
        fun baselineOf(r: LineRun) = r.baseline
        val raised = if (scripts) scriptsOf(pieces) else emptyMap()
        // (Words up the page or at an angle are a line each: what is beside them there is not the same line.)
        val (across, turned) = pieces.filter { it !in raised }.partition { it.span.turn == 0 }
        val sorted = across.sortedWith(compareBy({ baselineOf(it) }, { it.left }))
        // Bands of pieces whose baselines agree within a fifth of the size.
        val bands = ArrayList<MutableList<LineRun>>()
        for (piece in sorted) {
            val band = bands.lastOrNull()
            val tolerance = 0.2f * piece.span.fontSize.coerceAtLeast(1f)
            if (band != null && abs(baselineOf(band.first()) - baselineOf(piece)) <= maxOf(tolerance, 1f)) band += piece else bands += mutableListOf(piece)
        }
        if (raised.isNotEmpty()) {
            val bandOf = IdentityHashMap<LineRun, MutableList<LineRun>>()
            for (band in bands) for (piece in band) bandOf[piece] = band
            for ((small, words) in raised) bandOf[words]?.add(small) ?: run { bands += mutableListOf(small) }
        }
        // The baseline of a line's largest letters: a lowered one among them does not move it.
        fun lineOf(runs: List<LineRun>): Float {
            val words = runs.filter { it !in raised }.ifEmpty { runs }
            val size = words.maxOf { it.span.fontSize }
            return words.filter { it.span.fontSize > SCRIPT_SIZE * size }.map { baselineOf(it) }.average().toFloat()
        }
        val out = ArrayList<TextLine>()
        turned.mapTo(out) { TextLine(pageIndex, listOf(it.copy(spaceBefore = false)), baselineOf(it)) }
        for (band in bands) {
            band.sortBy { it.left }
            var current = ArrayList<LineRun>()
            fun flush() {
                if (current.isNotEmpty()) out += TextLine(pageIndex, current, lineOf(current))
                current = ArrayList()
            }
            for (piece in band) {
                val previous = current.lastOrNull()
                if (previous == null) { current += piece.copy(spaceBefore = false); continue }
                val size = maxOf(previous.span.fontSize, piece.span.fontSize).coerceAtLeast(1f)
                val gap = piece.left - previous.right
                val apart = previous.span.invisible != piece.span.invisible || previous.span.shaped || piece.span.shaped ||
                    walls.any { it.parts(previous.right, piece.left, piece.baseline, size) }
                if (apart || gap > joinGapEm * size || gap < -size) { flush(); current += piece.copy(spaceBefore = false); continue }
                val spaced = gap > 0.12f * size && !previous.text.endsWith(' ') && !piece.text.startsWith(' ')
                current += piece.copy(spaceBefore = spaced)
            }
            flush()
        }
        return out.sortedWith(compareBy({ it.top }, { it.left }))
    }

    /** [data]'s span as runs, cut where its letters are more than [gapEm] sizes or one of [walls] apart, and before those of [holes] (only text that reads upright on the page as shown). */
    private fun piecesOf(data: SpanData, rotation: Int, gapEm: Float, walls: List<Wall> = emptyList(), holes: Set<Int> = emptySet()): List<LineRun> {
        val span = data.span
        val whole = listOf(LineRun(span.text, span.left, span.top, span.right, span.bottom, span))
        val starts = data.starts ?: return whole
        val first = data.positions.firstOrNull() ?: return whole
        if (span.shaped || first.dir != rotation.toFloat() || starts.size != data.positions.size) return whole
        val size = span.fontSize.coerceAtLeast(1f)
        val dx = span.left - first.xDirAdj
        val near = walls.filter { it.x > span.left && it.x < span.right && it.top < span.bottom && it.bottom > span.top }
        val out = ArrayList<LineRun>()
        var start = 0
        var pieceLeft = Float.NaN
        var previousEnd = Float.NaN
        // Where the last letter that shows something ends: a space after it is not part of the piece's length.
        var shownEnd = Float.NaN
        // The first letter drawn of the piece being read, by its number.
        var from = 0
        fun emit(end: Int, next: Int) {
            val text = span.text.substring(start, end).trim()
            if (text.isNotEmpty() && !pieceLeft.isNaN()) out += LineRun(text, pieceLeft + dx, span.top, shownEnd + dx, span.bottom, span, letters = from until next)
            from = next
        }
        // Each letter drawn, by where it starts in the text: a joined one ("fi") counts as well. Two of them passed over, as in
        // "fifty", left a gap as wide as they are, and the word was cut in two (F893).
        // What reads as nothing of its own is part of the letter before it, which reaches as far (F897).
        val letters = data.positions.mapIndexedNotNull { k, p -> if (p.unicode.isNullOrEmpty()) null else Triple(starts[k], p, k) }
        fun endOf(k: Int): Float {
            var end = data.positions[k].let { it.xDirAdj + it.widthDirAdj }
            for (j in k + 1..data.positions.lastIndex) { val p = data.positions[j]; if (!p.unicode.isNullOrEmpty()) break; end = maxOf(end, p.xDirAdj + p.widthDirAdj) }
            return end
        }
        // A list marker at the start ("• words", "1. words") is a run of its own, so where the words after it start is known.
        val markerLength = com.example.scanpro.imaging.doc.DocExtractor.listMarker(span.text)?.second?.length ?: 0
        var afterMarker = -1
        if (markerLength in 1 until span.text.length) {
            val end = letters.lastOrNull { (i, _, _) -> i < markerLength && !span.text[i].isWhitespace() }?.second
            val words = letters.firstOrNull { (i, _, _) -> i == markerLength }?.second
            if (end != null && words != null && words.xDirAdj - (end.xDirAdj + end.widthDirAdj) > 0.15f * size) afterMarker = markerLength
        }
        for ((i, p, k) in letters) {
            if (i < afterMarker && span.text[i].isWhitespace()) continue
            if (i == afterMarker) {
                emit(i, k)
                start = i
                pieceLeft = Float.NaN
            } else if (!previousEnd.isNaN() && (k in holes || p.xDirAdj - previousEnd > gapEm * size || 
                // A wall counts from letter to letter: with one in the middle of a row of spaces two cells were one piece (F899).
                !p.unicode.isBlank() && start < i && !shownEnd.isNaN() && near.any { it.parts(shownEnd + dx, p.xDirAdj + dx, whole[0].baseline, size) })) {
                emit(i, k)
                start = i
                pieceLeft = Float.NaN
            }
            val blank = p.unicode.isBlank()
            if (pieceLeft.isNaN() && !blank) pieceLeft = p.xDirAdj
            val end = endOf(k)
            previousEnd = maxOf(if (previousEnd.isNaN() || start == i) end else previousEnd, end)
            if (!blank) shownEnd = previousEnd
        }
        emit(span.text.length, data.positions.size)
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
        val from = rich?.from ?: Sources(doc, unicodeFont, shaper, fonts)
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
        val fontsForRuns: RichFonts by lazy { rich ?: RichFonts(doc, unicodeFont, shaper, fonts) }
        for (page in edits.filter { it.isNew && it.runs.isNotEmpty() }.map { it.fontPage }.toSet()) fontsForRuns.inks(page)
        val shiftsByPage = shifts.groupBy { it.page }
        val editsByPage = edits.groupBy { it.page }
        for (pageIndex in (editsByPage.keys + shiftsByPage.keys).toSortedSet()) {
            val pageEdits = editsByPage[pageIndex].orEmpty()
            val pageShifts = shiftsByPage[pageIndex].orEmpty()
            if (pageIndex !in 0 until doc.numberOfPages) continue
            val report = PdfFormInliner.Report()
            val analysis = inlineForms(doc, doc.getPage(pageIndex), pageIndex, analyse(doc, pageIndex), pageEdits, report)
            // Asked for again: the page may have new resources now, and an object made before keeps the old ones. A font looked up
            // there by the name the page now gives another wrote "Quaratre" for "Contents" on a page made of several (F896).
            val page = doc.getPage(pageIndex)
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
                val choice = if (data == null || edit.text.isEmpty()) null else chooseFont({ page }, data, edit, from)
                // Hidden OCR text: cutting it would change nothing seen, and drawing new words would put them over the
                // photo of the old ones. Left as it was.
                if (data == null || (data.span.invisible && !edit.cutHidden) || (edit.text.isNotEmpty() && choice == null)) { skipped++; continue }
                val joined = edit.joined.filter { it != edit.index }.mapNotNull { analysis.spans.getOrNull(it) }.filterNot { it.span.invisible && !edit.cutHidden }
                val plan = Planned(edit, data, choice, analysis, joined)
                chosen += plan
                val ops = opsOfEdit.getOrPut(edit) { HashSet() }
                plan.lines.mapNotNullTo(dropMarks) { it.shaped?.id }
                for (glyph in plan.cuts.filter { it.data.shaped == null }.flatMap { glyphsOf(analysis, it.data, it.positions) }) {
                    val ref = glyph.ref
                    if (ref == null) { needsCover += edit; continue }
                    removal.getOrPut(ref.op) { HashSet() } += ref.glyph
                    ops += ref.op
                }
            }
            if (chosen.isEmpty() && additions.isEmpty() && pageShifts.isEmpty()) continue
            // Lines pushed down by text that now takes more room, top of the page first so pushes add up.
            val push = HashMap<Part, Float>()
            // Whole blocks moved by document mode's reflow (R2): the same text rise, up or down.
            for (shift in pageShifts) for (part in shift.parts.distinct()) {
                if (part.span in analysis.spans.indices && shift.dy != 0f) push[part] = (push[part] ?: 0f) + shift.dy
            }
            for (plan in chosen.sortedBy { it.data.span.top }) {
                val block = plan.block ?: continue
                // A paragraph already took the room down to its last line: only what reaches past that pushes.
                val extra = block.advance - plan.drawn.size.coerceIn(1f, 400f) * plan.drawn.lineSpacing - plan.height
                if (!plan.edit.pushBelow || extra < 0.5f || !plan.across) continue
                val bottom = plan.lines.last()
                for (below in linesBelow(analysis, bottom, maxOf(plan.box, plan.data.span.right - plan.data.span.left) + plan.data.span.left - bottom.span.left, extra)) {
                    if (below in plan.lines) continue
                    val part = Part(below.span.index)
                    push[part] = (push[part] ?: 0f) + extra
                }
            }
            val edited = chosen.flatMap { plan -> plan.cuts.map { it.data } }.toSet()
            val cutOut = Collections.newSetFromMap(IdentityHashMap<TextPosition, Boolean>()).apply { for (plan in chosen) for (c in plan.cuts) addAll(c.positions) }
            val rises = HashMap<Int, MutableMap<Int, Lift>>()
            val opsOfPushed = HashMap<Part, MutableSet<Int>>()
            for ((part, amount) in push) {
                val data = analysis.spans[part.span]
                val letters = lettersOf(data, part.letters)
                if (data in edited && letters.any { it in cutOut }) continue
                // Words drawn as shapes can't be lowered with a text rise (their shapes are not text): left where they are.
                if (data.shaped != null) continue
                val m = data.positions.first().textMatrix
                val up = hypot(m.shearX, m.scaleY)
                val length = hypot(m.scaleX, m.shearY)
                val firstSize = data.positions.firstNotNullOfOrNull { analysis.glyphOf[it]?.ref }?.let { analysis.ops[it.op]?.fontSize } ?: 0f
                if (up < 1e-6f || length < 1e-6f || firstSize == 0f) continue
                // Down the page, as so much of the text's own way along and up: words that run up the page go back along their line (F976).
                val (zeroX, zeroY) = analysis.shape.toPage(0f, 0f)
                val (downX, downY) = analysis.shape.toPage(0f, amount).let { (x, y) -> x - zeroX to y - zeroY }
                val (ux, uy) = m.scaleX / length to m.shearY / length
                val (vx, vy) = m.shearX / up to m.scaleY / up
                val turn = ux * vy - uy * vx
                if (abs(turn) < 1e-3f) continue
                val along = (downX * vy - downY * vx) / turn
                val across = (ux * downY - uy * downX) / turn
                for (glyph in glyphsOf(analysis, data, letters)) {
                    val ref = glyph.ref ?: continue
                    val size = analysis.ops[ref.op]?.fontSize ?: continue
                    // Text rise is measured in the text's own units: the points wanted, over how far one unit reaches.
                    rises.getOrPut(ref.op) { HashMap() }[ref.glyph] = Lift(
                        across * (if (size < 0f) -1f else 1f) * abs(firstSize) / up, if (abs(along) < 0.005f) 0f else -along * 1000f / length * abs(firstSize) / abs(size)
                    )
                    opsOfPushed.getOrPut(part) { HashSet() } += ref.op
                }
            }
            // Words the edits take off the page, for the tagged PDF's alternative texts that may repeat them (B16).
            // Words written back as new text on the page (document mode re-lays a paragraph as new text) are not gone.
            val gone = goneWords(chosen.flatMap { plan -> plan.cuts.map { it.text } }, chosen.map { it.edit.text } + additions.map { it.text })
            val failed = if (removal.isEmpty() && rises.isEmpty() && dropMarks.isEmpty()) emptySet()
            else rewrite(doc, page, removal, rises, analysis.ops, gone, dropMarks)
            for ((edit, ops) in opsOfEdit) if (ops.any { it in failed }) needsCover += edit
            for ((part, ops) in opsOfPushed) if (part.letters == null && ops.none { it in failed }) moved[pageIndex to part.span] = push.getValue(part)
            // The colour behind each line to cover, read before anything is drawn over the page.
            val toCover = chosen.filter { it.edit in needsCover }.flatMap { it.cuts }
            val coverColours = if (toCover.isEmpty() || background == null) emptyList()
            else runCatching { background.colours(doc, pageIndex, toCover.map { floatArrayOf(it.data.span.left, it.data.span.top, it.data.span.right, it.data.span.bottom) }) }
                .getOrDefault(emptyList())
            val colourOf = toCover.withIndex().associate { (i, line) -> line to (coverColours.getOrNull(i) ?: 0xFFFFFF) }
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                for (plan in chosen) {
                    val (edit, data, choice) = plan
                    if (edit in needsCover) {
                        // Hidden words that could not be cut are not boxed over a photo: the caller is told instead.
                        if (!edit.cutHidden) plan.cuts.forEach { cover(stream, it, colourOf[it] ?: 0xFFFFFF) }
                        covered++
                        coveredEdits += edit
                    }
                    val block = plan.block
                    if (choice == null || block == null) { applied++; continue }
                    val mark = if (choice.shaper != null) newMark() else 0
                    draw(stream, page, analysis.inks, plan, block, push[Part(data.span.index)] ?: 0f, mark)?.let { placed += placedOf(edit, it, analysis.shape, mark, plan.along) }
                    if (plan.clip != null) clipped++
                    applied++
                    if (choice.shaper != null) shaped++
                    if (choice.same) same++ else similar++
                }
                for (addition in additions) {
                    if (addition.runs.isNotEmpty()) {
                        // Document mode: styled runs laid out by DocLayout, each run in its own font (R2).
                        val bounds = runCatching { drawRich(stream, page, analysis.shape, addition, fontsForRuns) }.getOrNull()
                        if (bounds == null) { skipped++; continue }
                        placed += placedOf(addition, bounds, analysis.shape)
                        applied++
                        same++
                        continue
                    }
                    // The nearest line's font stands for "the PDF's font" here, and its colour when none was chosen.
                    val near = analysis.spans.minByOrNull { distance(it.span, addition.x, addition.y) }
                    val choice = near?.let { chooseFont({ page }, it, addition, from) } ?: chooseStandard(null, addition, from)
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
                    drawBlock(stream, page, analysis.inks, block, addition, choice, addition.colour ?: near?.span?.colour ?: 0, ux, uy, vx, vy, ox, oy, spacing, mark)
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
            val lines = (listOf(edit.index) + edit.joined).distinct().mapNotNull { analysis.spans.getOrNull(it) }.filter { it.shaped == null && (!it.span.invisible || edit.cutHidden) }
            for (cut in cutsOf(edit, lines)) for (glyph in glyphsOf(analysis, cut.data, cut.positions)) if (glyph.ref == null && glyph.form >= 0) forms += glyph.form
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
        /** What is cut out of them. */
        val cuts: List<Cut> = cutsOf(edit, lines)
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
            kern = choice?.font?.takeIf { joined.isEmpty() && choice.shaper == null && it.cosObject === data.positions.first().font?.cosObject }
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

    /** The letters of a span ([positions] of them) as drawn: its own and any copy drawn over them (fake bold). */
    private fun glyphsOf(analysis: PageAnalysis, data: SpanData, positions: List<TextPosition> = data.positions): List<Glyph> {
        // A letter of another span is never this span's copy: a footnote "1" right after "Total" (no space, a
        // smaller size) sits within a quarter em of the "l" and was cut out with it, never to be drawn back (F290).
        // Fake-bold copies belong to no span (extraction drops them), so they still go.
        return analysis.copies.filter { data.covers(it, positions) } + positions.mapNotNull { analysis.glyphOf[it] }
    }

    /** What an edit takes off the page of one of its lines: [positions] of the letters drawn for [data], which read [text]. */
    private class Cut(val data: SpanData, val positions: List<TextPosition>, val text: String)

    /** What [edit] takes out of [lines]: all of each, or of some only a few letters ([Edit.parts]). */
    private fun cutsOf(edit: Edit, lines: List<SpanData>): List<Cut> {
        val partsOf = edit.parts.groupBy { it.span }
        return lines.flatMap { line ->
            val parts = partsOf[line.span.index].orEmpty()
            val starts = line.starts
            if (parts.isEmpty() || starts == null || parts.any { it.letters == null }) listOf(Cut(line, line.positions, line.span.text))
            else parts.map { part ->
                val letters = part.letters!!
                val from = starts.getOrElse(letters.first) { 0 }
                Cut(line, lettersOf(line, letters), line.span.text.substring(from, starts.getOrElse(letters.last + 1) { line.span.text.length }.coerceAtLeast(from)).trim())
            }
        }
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
        val shaped: ShapedMark? = null,
        /** Where each of [positions] starts in [Span.text], also one that stands for several characters; null when unknown. */
        val starts: IntArray? = null,
        /** The line drawn round its letters, or null. */
        val rim: Rim? = null
    ) {
        fun reindexed(index: Int) = SpanData(span.copy(index = index), positions, offsetX, offsetY, chars, shaped, starts, rim)

        /** True for a letter drawn where one of [letters], some of this span's, is: a copy over it. */
        fun covers(glyph: Glyph, letters: List<TextPosition>): Boolean {
            val size = span.fontSize.coerceAtLeast(1f)
            val baseline = positions.first().yDirAdj
            return abs(glyph.baseline - baseline) <= size * 0.35f &&
                letters.any { abs(it.xDirAdj - glyph.x) < size * 0.25f }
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

    /**
     * The line drawn round some letters (F984): [width] in parts of their size, in [ink] (null for the words' own colour); without
     * [filled] there is only that line. Programs make letters bolder with one when the font has no bold.
     */
    internal data class Rim(val width: Float, val ink: PageInk.Ink?, val filled: Boolean, val join: Int) {
        /** Only there to make the letters bold. */
        val bolder: Boolean get() = filled && ink == null && width >= 0.01f
    }

    private class PageAnalysis(
        val shape: PageShape,
        val spans: List<SpanData>,
        val glyphs: List<Glyph>,
        val glyphOf: Map<TextPosition, Glyph>,
        val ops: Map<Int, OpState>,
        val inks: PageInk.Inks
    ) {
        /** The letters drawn that are none of a span's: copies over others, which extraction drops. */
        val copies: List<Glyph> by lazy {
            val own = Collections.newSetFromMap(IdentityHashMap<Glyph, Boolean>())
            for (span in spans) for (p in span.positions) glyphOf[p]?.let(own::add)
            glyphs.filter { it !in own }
        }

        private class Look(val fontRef: String, val bold: Boolean, val italic: Boolean, val size: Float, val colour: Int, val rim: Rim?, val letters: Int)
        private val rimmed: List<Look> by lazy {
            if (spans.all { it.rim == null }) emptyList()
            else spans.filter { !it.span.invisible }.map { s -> Look(s.span.fontName, s.span.bold, s.span.italic, s.span.fontSize, s.span.colour, s.rim, s.positions.size) }
        }

        /** The line round the letters of the words here that look as [style] says: of most of them. One that makes them bold is that of any size and colour. */
        fun rimOf(style: RunStyle): Rim? {
            if (style.family.carried || rimmed.isEmpty()) return null
            val alike = rimmed.filter { it.fontRef == style.fontRef && it.bold == style.bold && it.italic == style.italic }
            val own = alike.filter { abs(it.size - style.size) < 0.5f && it.colour == style.colour }
            if (own.isNotEmpty()) return own.groupBy { it.rim }.maxByOrNull { (_, of) -> of.sumOf { it.letters } }?.key
            return alike.firstNotNullOfOrNull { look -> look.rim?.takeIf { it.bolder } }
        }
    }

    private fun analyse(doc: PDDocument, pageIndex: Int): PageAnalysis {
        val reader = Reader()
        reader.startPage = pageIndex + 1
        reader.endPage = pageIndex + 1
        reader.sortByPosition = true
        reader.getText(doc)
        reader.endLine()
        reader.top()
        val page = doc.getPage(pageIndex)
        val shape = PageShape(page.cropBox.lowerLeftX, page.cropBox.lowerLeftY, page.cropBox.width, page.cropBox.height, ((page.rotation % 360) + 360) % 360)
        val marks = Marks(reader.marks, reader.markProperties)
        val spans = mergeShaped(buildSpans(pageIndex, reader.lines, reader.colours, reader.hidden, reader.spacing, shape, marks, reader.rims, reader.glyphOf))
        return PageAnalysis(shape, spans, reader.glyphs, reader.glyphOf, reader.ops, PageInk.Inks(reader.inks))
    }

    /**
     * Text extraction, listening in: which instruction of the page's own content (not of a nested drawing) each letter
     * came from, the text state it was drawn with, its colour, and the letters of each line in reading order.
     */
    private class Reader : PdfWordReader() {
        var depth = 0
        var opIndex = -1
        var glyphInOp = 0
        var current: GlyphRef? = null
        val ops = HashMap<Int, OpState>()
        val glyphs = ArrayList<Glyph>()
        val glyphOf = IdentityHashMap<TextPosition, Glyph>()
        val colours = IdentityHashMap<TextPosition, Int>()
        /** The page's own inks, each with how many letters are in it. */
        val inks = HashMap<PageInk.Ink, Int>()
        /** Each letter's character spacing, word spacing, horizontal scaling (per cent) and font size, as set when drawn. */
        val spacing = IdentityHashMap<TextPosition, FloatArray>()
        /** Letters drawn neither filled nor stroked (rendering mode 3 or 7), or wholly see-through (F977): an OCR layer's hidden words. */
        val hidden: MutableSet<TextPosition> = Collections.newSetFromMap(IdentityHashMap())
        val lines = ArrayList<ArrayList<Pair<TextPosition, Boolean>>>()
        private var line = ArrayList<Pair<TextPosition, Boolean>>()
        private var wordBreak = false
        /** The [SHAPED_TAG] mark each letter was drawn inside (M1), and each mark's property list that says how. */
        val marks = IdentityHashMap<TextPosition, Int>()
        val markProperties = HashMap<Int, COSDictionary>()
        /** The page's own marked content open now: a [SHAPED_TAG] mark's id, or 0 for any other. */
        private val open = ArrayList<Int>()
        /** The line drawn round each letter that has one. */
        val rims = IdentityHashMap<TextPosition, Rim>()
        /** Every letter in the order it is drawn. */
        val order = ArrayList<TextPosition>()
        /** Which codes of each simple font were looked at in [processTextPosition]. */
        private val asked = IdentityHashMap<PDFont, BooleanArray>()
        override val keepsUnnamed: Boolean get() = true

        init {
            // Text extraction leaves the fill colour alone unless asked: without this every line read as black, so an
            // edited line came back black whatever its colour.
            PageInk.listen(this)
            // Nor does it hear how wide the lines are that are drawn round letters (F984).
            addOperator(SetLineWidth())
            addOperator(SetLineJoinStyle())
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
            val mode = graphicsState.textState.renderingMode
            val ink = PageInk.of(graphicsState, lines = mode?.isStroke == true && !mode.isFill)
            colours[text] = ink.rgb
            graphicsState.textState.let { spacing[text] = floatArrayOf(it.characterSpacing, it.wordSpacing, it.horizontalScaling, it.fontSize) }
            if (mode?.isStroke == true && text.font !is PDType3Font) {
                val m = graphicsState.currentTransformationMatrix
                val width = graphicsState.lineWidth * sqrt(abs(m.scaleX * m.scaleY - m.shearX * m.shearY)) / sizeOf(text)
                rims[text] = Rim((width * 1000f).roundToInt() / 1000f, if (mode.isFill) PageInk.of(graphicsState, lines = true).takeIf { it.rgb != ink.rgb } else null, mode.isFill, graphicsState.lineJoin?.ordinal ?: 0)
            }
            order += text
            // A code no table names reads as itself, as in every PDF reader: from now on the font can write it as well (F981).
            val font = text.font
            val code = if (font is PDSimpleFont) text.characterCodes.singleOrNull()?.takeIf { it in 0..255 } else null
            if (code != null && !asked.getOrPut(font) { BooleanArray(256) }[code]) {
                asked.getValue(font)[code] = true
                val letter = text.unicode?.singleOrNull()
                if (letter != null && runCatching { font.toUnicode(code) }.getOrNull() == null) PdfOwnLetters.heard(font, letter.code, code)
            }
            if (mode != null && !mode.isFill && !mode.isStroke || mode?.isStroke != true && ink.opacity == 0f) hidden += text
            else inks[ink] = (inks[ink] ?: 0) + 1
            super.processTextPosition(text)
        }

        /**
         * Hidden words (a scan's text layer) are put in lines of their own (F988): sorted together with the print on their line they cut it
         * apart, a stamp "DRAFT" over them into "DR", "A" and "FT".
         */
        override fun writePage() {
            if (hidden.isNotEmpty()) {
                val apart = charactersByArticle.map { article -> article.filter { it in hidden } }
                if (charactersByArticle.indices.any { apart[it].isNotEmpty() && apart[it].size < charactersByArticle[it].size }) {
                    charactersByArticle.forEach { article -> article.removeAll { it in hidden } }
                    charactersByArticle.addAll(apart.filter { it.isNotEmpty() }.map { it.toMutableList() })
                }
            }
            super.writePage()
        }

        override fun replaced(was: TextPosition, now: TextPosition) {
            glyphOf[was]?.let { glyphOf[now] = it }
            colours[was]?.let { colours[now] = it }
            spacing[was]?.let { spacing[now] = it }
            marks[was]?.let { marks[now] = it }
            rims[was]?.let { rims[now] = it }
            if (was in hidden) hidden += now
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

        /**
         * Text extraction knows a letter drawn twice by a third of its width, which for an "i" is less than the step to its shadow: the word
         * read "openiing". A letter that stands on an equal one, closer than any two letters are written, is a copy too (F988).
         */
        private fun dropNarrowCopies(kept: MutableSet<TextPosition>) {
            val drawn by lazy { IdentityHashMap<TextPosition, Int>().also { m -> order.forEachIndexed { i, p -> m[p] = i } } }
            for (l in lines) {
                var k = 1
                while (k < l.size) {
                    val p = l[k].first
                    val size = sizeOf(p)
                    val under = if (p.unicode.isNullOrBlank() || p.widthDirAdj > 0.4f * size) -1 else (maxOf(0, k - 3) until k).firstOrNull { j ->
                        val q = l[j].first
                        q.unicode == p.unicode && q.dir == p.dir && q.widthDirAdj > 0.15f * size && abs(q.xDirAdj - p.xDirAdj) < 0.12f * size && abs(q.yDirAdj - p.yDirAdj) < 0.2f * size
                    } ?: -1
                    if (under < 0) { k++; continue }
                    // The one drawn first stays, as with the other letters: [top] gives it the look of its copy.
                    val later = if ((drawn[p] ?: 0) > (drawn[l[under].first] ?: 0)) k else under
                    kept -= l[later].first
                    if (later == under) l[k] = p to l[under].second
                    l.removeAt(later)
                }
            }
        }

        /**
         * Words drawn twice in one place (over their own shadow, or over hidden ones) look like the copy on top; text extraction
         * keeps the first and leaves the others out. A changed line came back in the colour of its shadow (F984).
         */
        fun top() {
            val kept = Collections.newSetFromMap(IdentityHashMap<TextPosition, Boolean>())
            for (l in lines) for ((p, _) in l) kept += p
            dropNarrowCopies(kept)
            if (order.size <= kept.size) return
            fun cell(p: TextPosition, dx: Int, dy: Int) = ((p.xDirAdj / CELL).toInt() + dx).toLong() shl 32 or (((p.yDirAdj / CELL).toInt() + dy).toLong() and 0xFFFFFFFFL)
            val near = HashMap<Long, MutableList<TextPosition>>()
            for (p in kept) if (!p.unicode.isNullOrBlank()) near.getOrPut(cell(p, 0, 0)) { ArrayList(4) } += p
            for (copy in order) {
                if (copy in kept || copy in hidden || copy.unicode.isNullOrBlank()) continue
                val size = sizeOf(copy)
                val under = (-1..1).flatMap { dx -> (-1..1).flatMap { dy -> near[cell(copy, dx, dy)].orEmpty() } }
                    .filter { it.unicode == copy.unicode && it.dir == copy.dir && abs(it.xDirAdj - copy.xDirAdj) < size * 0.25f && abs(it.yDirAdj - copy.yDirAdj) < size * 0.35f }
                    .minByOrNull { abs(it.xDirAdj - copy.xDirAdj) + abs(it.yDirAdj - copy.yDirAdj) } ?: continue
                colours[copy]?.let { colours[under] = it }
                rims.remove(under)
                rims[copy]?.let { rims[under] = it }
                hidden -= under
            }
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

        /** Which way text drawn with [m] reads on the shown page ([Span.turn]). */
        fun turnOf(m: Matrix): Int {
            val (ux, uy) = unit(m.scaleX, m.shearY) ?: return 0
            val (ax, ay) = toDisplay(0f, 0f)
            val (bx, by) = toDisplay(ux, uy)
            val dx = bx - ax
            val up = ay - by
            return when {
                abs(up) < 0.05f -> if (dx > 0f) 0 else 180
                abs(dx) < 0.05f -> if (up > 0f) 90 else 270
                else -> -1
            }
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

    /** How large the squares are, in points, that letters are sorted into to find those in one place. */
    private const val CELL = 8f

    private fun buildSpans(
        page: Int, lines: List<List<Pair<TextPosition, Boolean>>>, colours: Map<TextPosition, Int>, hidden: Set<TextPosition>,
        spacing: Map<TextPosition, FloatArray>, shape: PageShape, marks: Marks = Marks(emptyMap(), emptyMap()), rims: Map<TextPosition, Rim> = emptyMap(), glyphOf: Map<TextPosition, Glyph>
    ): List<SpanData> {
        val spans = ArrayList<SpanData>()
        // Two fonts are one when they go by one name and are as heavy and as slanted. Chrome's own have no name but in their
        // description: a bold word among regular ones went into one run with them (F897). Without any name each font is its own.
        val looks = IdentityHashMap<PDFont, Any>()
        fun lookOf(font: PDFont?): Any? = font?.let { f -> looks.getOrPut(f) { nameOf(f).let { if (it.isEmpty()) f.cosObject else Triple(it, isBold(f), isItalic(f)) } } }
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
                var to = run.indexOfLast { !it.unicode.isNullOrBlank() }
                if (from < 0) { run = ArrayList(); spaced.clear(); text.clear(); return }
                // What reads as nothing of its own is part of the letter before it (F897): it goes and moves with it.
                while (to < run.lastIndex && run[to + 1].unicode.isNullOrEmpty()) to++
                val glyphs = run.subList(from, to + 1).toList()
                val trimmed = text.toString().trim()
                // Reading order with plain letters: a Hebrew or Arabic line came out backwards in the edit box and in
                // Find, and was drawn reversed again by the shaper when edited (R94).
                val logical = VisualText.logical(trimmed)
                // Each character of the text and the letter drawn for it (none for a space put in between words, or for
                // a letter that stands for several characters): where the line's own kerning is read from (B5).
                val chars = ArrayList<TextPosition?>()
                val starts = IntArray(glyphs.size)
                val rebuilt = StringBuilder()
                for (k in from..to) {
                    if (k > from && spaced[k]) { rebuilt.append(' '); chars += null }
                    starts[k - from] = rebuilt.length
                    val unicode = run[k].unicode.orEmpty()
                    rebuilt.append(unicode)
                    if (unicode.length == 1) chars += run[k] else repeat(unicode.length) { chars += null }
                }
                val known = logical == trimmed && rebuilt.toString() == trimmed
                spans += makeSpan(page, spans.size, glyphs, logical, colours, hidden, spacing, shape, if (known) chars else null, marks, if (known) starts else null, rims[glyphs.first()],
                    glyphs.map { glyphOf[it]?.form ?: -1 }.distinct().singleOrNull() ?: -1)
                run = ArrayList()
                spaced.clear()
                text.clear()
            }
            for ((position, spaceBefore) in line) {
                val previous = run.lastOrNull()
                if (previous != null) {
                    val size = sizeOf(previous).coerceAtLeast(1f)
                    val gap = position.xDirAdj - (previous.xDirAdj + previous.widthDirAdj)
                    val sameStyle = (previous.font === position.font || lookOf(previous.font) == lookOf(position.font)) && abs(sizeOf(previous) - sizeOf(position)) < 0.5f &&
                        (previous in hidden) == (position in hidden) && marks.of[previous] == marks.of[position]
                    val sameLine = abs(previous.yDirAdj - position.yDirAdj) < size * 0.3f
                    // A word in another colour is a run of its own: the whole line came back in the colour of its first letter (F984). A space has none.
                    val shown = if (position.unicode.isNullOrBlank()) null else run.lastOrNull { !it.unicode.isNullOrBlank() }
                    val sameInk = shown == null || colours[shown] == colours[position] && rims[shown] == rims[position]
                    if (!sameStyle || !sameInk || !sameLine || gap > size * 2f || gap < -size) emit()
                }
                // Programs that justify with gaps put part of the room before the space: a gap beside a space is not one more (F895).
                val space = run.isNotEmpty() && spaceBefore && !position.unicode.isNullOrBlank()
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
        // Of a Type 3 font too: it has units of its own, but its matrix makes its letters one size high (F897).
        val size = hypot(m.shearX, m.scaleY)
        return if (size.isFinite() && size >= 0.05f) (size * 100f).roundToInt() / 100f else (letter.heightDir * 1.4f).coerceAtLeast(1f)
    }

    private fun makeSpan(
        page: Int, index: Int, run: List<TextPosition>, text: String, colours: Map<TextPosition, Int>, hidden: Set<TextPosition>,
        spacing: Map<TextPosition, FloatArray>, shape: PageShape, chars: List<TextPosition?>? = null, marks: Marks = Marks(emptyMap(), emptyMap()),
        starts: IntArray? = null, rim: Rim? = null, form: Int = -1
    ): SpanData {
        val first = run.first()
        val size = sizeOf(first)
        val font = first.font
        val name = baseName(nameOf(font))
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
            bold = mark?.bold ?: (isBold(font) || rim?.bolder == true),
            italic = mark?.italic ?: isItalic(font),
            colour = mark?.colour ?: colours[first] ?: 0,
            invisible = mark == null && run.all { it in hidden },
            charSpacing = if (mark != null) 0f else tc * perUnit,
            wordSpacing = if (mark != null || tw == 0f || !widensSpaces(font?.let(PdfOwnLetters::writable))) 0f else tw * perUnit,
            horizontalScaling = if (mark != null) 100f else tz,
            shaped = mark != null,
            turn = if (mark != null) 0 else shape.turnOf(first.textMatrix),
            form = form
        )
        return SpanData(span, run, shape.x, shape.y, if (mark != null) null else chars, mark, if (mark != null) null else starts, if (mark != null) null else rim)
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
     * letters in [rises] moved by that much ([Lift]: how a line is moved down without touching its font). Each cut letter
     * leaves a gap of its own width, so nothing after it moves. Returns the
     * instructions that could not be rewritten (an unknown font, vertical writing); their letters stay as they were
     * and the caller covers those it meant to cut.
     */
    private fun rewrite(
        doc: PDDocument, page: PDPage, removal: Map<Int, Set<Int>>, rises: Map<Int, Map<Int, Lift>>, ops: Map<Int, OpState>,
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
    private fun withoutGlyphs(operator: Operator, operands: List<Any>, remove: Set<Int>, rise: Map<Int, Lift>, state: OpState): List<Any>? {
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
        var nudged = 0f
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
                            val wanted = rise[glyph]?.rise ?: 0f
                            if (wanted != lifted) {
                                flushArray()
                                out.add(COSFloat(state.rise + wanted))
                                out.add(Operator.getOperator("Ts"))
                                lifted = wanted
                            }
                            val along = rise[glyph]?.along ?: 0f
                            if (along != nudged) { flushString(); pending += along - nudged; nudged = along }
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
        // The pen goes back to where the instructions after this one take it to be.
        if (nudged != 0f) { flushString(); pending -= nudged }
        flushArray()
        if (lifted != 0f) { out.add(COSFloat(state.rise)); out.add(Operator.getOperator("Ts")) }
        return out
    }

    /** How a letter is moved where it is drawn: [rise] of text rise, and [along] its line, as a number of a TJ array. */
    private class Lift(val rise: Float, val along: Float)

    /** A box of the colour behind it ([rgb], 0xRRGGBB) over letters that could not be cut out. */
    private fun cover(stream: PDPageContentStream, cut: Cut, rgb: Int = 0xFFFFFF) {
        val data = cut.data
        val first = cut.positions.firstOrNull() ?: return
        val last = cut.positions.last()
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
        PageInk.plain(stream, rgb)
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
        val fallback: PDFont? = null,
        /** Draws the letters neither font has, in [look] (F896); null when the fonts have them all. */
        internal val drawn: DrawnLetters? = null, internal val look: DrawnLetters.Look? = null,
        /** The same font once more, with other letters of it: Chrome cuts each font in parts of 255 letters (F897). Asked before [fallback]. */
        internal val parts: List<PDFont> = emptyList()
    ) {
        /** True when [font] alone draws every letter. */
        val single: Boolean get() = fallback == null && drawn == null && parts.isEmpty()

        /** Part of a text and the font it is written in: null for letters the phone draws ([drawn]). */
        class Run(val text: String, val font: PDFont?)

        fun width(text: String, size: Float): Float = runCatching {
            if (shaper != null) shaper.width(text, family, bold, italic) * size
            else runs(text).sumOf { r -> (if (r.font == null) drawnWidth(r.text) * size else PdfOwnLetters.stringWidth(r.font, PdfOwnLetters.join(r.font, r.text)) / 1000f * size).toDouble() }.toFloat()
        }.getOrDefault(0f)

        /** How wide letters the phone draws are, for each point of their size. */
        fun drawnWidth(text: String): Float = if (drawn == null || look == null) 0f else drawn.width(text, look)

        private val shown = HashMap<String, PDFont?>()

        /** [text] cut where the font changes: each piece with the font it is drawn in. */
        fun runs(text: String): List<Run> {
            val primary = font ?: return emptyList()
            if (single) return listOf(Run(text, primary))
            val out = ArrayList<Run>()
            val piece = StringBuilder()
            var current: PDFont? = null
            var i = 0
            while (i < text.length) {
                val joined = PdfOwnLetters.joinedAt(primary, text, i)
                // What the phone draws is a whole letter: an emoji of several parts, or one with its accents.
                val length = if (joined > 0) joined else if (drawn == null) Character.charCount(text.codePointAt(i)) else DocClusters.ceiling(text, i + 1) - i
                val f = if (joined > 0) primary else shown.getOrPut(text.substring(i, i + length)) {
                    val letter = text.substring(i, i + length)
                    if (canShow(primary, letter)) primary else parts.firstOrNull { canShow(it, letter) } ?: fallback?.takeIf { drawn == null || canShow(it, letter) }
                }
                if (f !== current && piece.isNotEmpty()) { out += Run(piece.toString(), current); piece.clear() }
                current = f
                piece.append(text, i, i + length)
                i += length
            }
            if (piece.isNotEmpty()) out += Run(piece.toString(), current)
            return out
        }
    }

    /**
     * What words can be written in besides the PDF's own fonts: the fonts the app carries, the phone's [wide] one, and the phone
     * itself ([shaper], [drawn]). Each font is loaded into [doc] once, however many edits use it.
     */
    internal class Sources(private val doc: PDDocument, private val unicodeFont: (PDDocument) -> PDFont?, val shaper: Shaper?, private val fonts: FontSource?) {
        private val loaded = HashMap<Triple<Family, Boolean, Boolean>, PDFont?>()
        val wide: PDFont? by lazy(LazyThreadSafetyMode.NONE) { runCatching { unicodeFont(doc) }.getOrNull() }
        val drawn: DrawnLetters? = shaper?.let { DrawnLetters(doc, it) }

        fun carried(family: Family, bold: Boolean, italic: Boolean): PDFont? =
            if (!family.carried) null else loaded.getOrPut(Triple(family, bold, italic)) { runCatching { fonts?.load(doc, family, bold, italic) }.getOrNull() }
    }

    private fun chooseFont(page: () -> PDPage, data: SpanData, edit: Edit, from: Sources): FontChoice? {
        val text = edit.text
        // Words drawn as shapes earlier have no font of their own: their invisible text's is a blank one (M1).
        val original = if (data.shaped != null) null else data.positions.first().font?.let(PdfOwnLetters::writable)
        if (from.shaper != null && needsShaping(text)) return chooseStandard(original, edit, from)
        if (edit.family == Family.ORIGINAL && original != null) {
            val asIs = edit.bold == data.span.bold && edit.italic == data.span.italic
            if (asIs && canShow(original, text)) return FontChoice(original, same = true, synthBold = false, synthItalic = false)
            val family = familyKey(nameOf(original))
            val resources = page().resources
            val siblings = if (family.isEmpty()) emptyList() else resources?.fontNames?.asSequence().orEmpty()
                .mapNotNull { name -> runCatching { resources.getFont(name) }.getOrNull() }
                .filter { font -> familyKey(nameOf(font)) == family && isBold(font) == edit.bold && isItalic(font) == edit.italic }
                .map(PdfOwnLetters::writable).toList()
            val sibling = siblings.filter { canShow(it, text) }.let { able -> able.firstOrNull { able.size < 2 || PdfOwnLetters.reads(it, text) } ?: able.firstOrNull() }
            if (sibling != null) return FontChoice(sibling, same = true, synthBold = false, synthItalic = false)
            // The PDF's font lacks some of the letters (a cut-down copy, say): it keeps the ones it has and only the
            // others are drawn in a stand-in, so one new letter does not change the whole line's font (B5).
            val letters = ArrayList<String>()
            var i = 0
            while (i < text.length) {
                val length = PdfOwnLetters.joinedAt(original, text, i).takeIf { it > 0 } ?: Character.charCount(text.codePointAt(i))
                text.substring(i, i + length).let { if (it != "\n") letters += it }
                i += length
            }
            val own = (if (asIs) listOf(original) else emptyList()) + siblings.filter { it !== original }
            fun shows(font: PDFont) = letters.count { it.isNotBlank() && canShow(font, it) }
            val first = (if (asIs && shows(original) > 0) original else own.maxByOrNull(::shows))?.takeIf { shows(it) > 0 }
            if (first != null) {
                // Other cut-down copies of the same font on the page may have just the letters it lacks.
                val missing = letters.filterNot { canShow(first, it) }
                val parts = own.filter { f -> f !== first && missing.any { canShow(f, it) } }
                val left = missing.filterNot { letter -> parts.any { canShow(it, letter) } }
                if (left.isEmpty()) return FontChoice(first, same = true, synthBold = false, synthItalic = false, parts = parts)
                val other = if (asIs) chooseStandard(original, edit.copy(text = left.joinToString("")), from, siblings) else null
                if (other?.font != null && other.shaper == null && !other.synthBold && !other.synthItalic) {
                    // Letters none has are drawn by the phone, named as this font is so the line reads as one.
                    return FontChoice(
                        first, same = false, synthBold = false, synthItalic = false, fallback = other.font, drawn = other.drawn,
                        look = other.look?.copy(name = baseName(nameOf(original))), parts = parts
                    )
                }
            }
        }
        return chooseStandard(original, edit, from)
    }

    /**
     * The carried font asked for when it has the letters; else a standard font of the family asked for (or like
     * [original]); else the phone's wide font. A font that was asked for by name counts as the same font: only a
     * stand-in for the PDF's own is a similar one. When no single font has every letter, the one with the most of them is
     * written with, another for those it lacks, and the phone draws the rest (F896); [others] are more fonts to take then.
     */
    private fun chooseStandard(original: PDFont?, edit: Edit, from: Sources, others: List<PDFont> = emptyList()): FontChoice? {
        val text = edit.text
        val family = when {
            edit.family == Family.ORIGINAL -> guessFamily(original)
            edit.family == Family.GELASIO || edit.family == Family.TINOS || edit.family == Family.CALADEA -> Family.SERIF
            edit.family.carried -> Family.SANS
            else -> edit.family
        }
        if (from.shaper != null && needsShaping(text)) {
            return FontChoice(null, same = false, synthBold = false, synthItalic = false, shaper = from.shaper, family = family, bold = edit.bold, italic = edit.italic, drawn = from.drawn)
        }
        val carried = from.carried(edit.family, edit.bold, edit.italic)
        if (carried != null && canShow(carried, text)) return FontChoice(carried, same = true, synthBold = false, synthItalic = false)
        val standard = standardFont(family, edit.bold, edit.italic)
        if (canShow(standard, text)) return FontChoice(standard, same = edit.family == family, synthBold = false, synthItalic = false)
        val wide = from.wide
        if (wide != null && canShow(wide, text)) return FontChoice(wide, same = false, synthBold = edit.bold, synthItalic = edit.italic)
        if (from.drawn == null) return null
        val letters = DrawnLetters.clusters(text).filter { it.isNotBlank() }.toSet()
        val first = carried ?: standard
        val left = letters.filterNot { canShow(first, it) }
        val second = (others + standard + listOfNotNull(wide)).filter { it !== first }.map { f -> f to left.count { canShow(f, it) } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
        return FontChoice(
            first, same = false, synthBold = false, synthItalic = false, fallback = second, drawn = from.drawn,
            look = DrawnLetters.Look(family, edit.bold, edit.italic, baseName(first.name))
        )
    }

    /** Draws [plan]'s new words where the old ones were, [pushed] points lower when a line above made it move. */
    private fun draw(stream: PDPageContentStream, page: PDPage, inks: PageInk.Inks, plan: Planned, block: Block, pushed: Float, markId: Int = 0): FloatArray? {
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
            stream, page, inks, block, edit, plan.choice!!, edit.colour ?: plan.data.span.colour, ux, uy, vx, vy,
            startX + (movedX - zeroX) - vx * pushed,
            startY + (movedY - zeroY) - vy * pushed,
            plan.spacing, markId, plan.clip, plan.data.rim?.takeIf { edit.bold == plan.data.span.bold && !(it.bolder && isBold(plan.choice.font)) }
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
    private val LINE_END_HYPHENS = setOf('-', LineEndHyphen.SOFT)

    /**
     * The texts of a paragraph's [lines] (top first) as one text: joined by a space, blank ones left out. A word split
     * at a line's end is made whole, as in PDF to Word: "exam-", "ple" is "example" (R236 b), while "well-", "known" and
     * "10-", "12" keep their hyphen ([LineEndHyphen], which looks the word up in the [page]'s text).
     */
    internal fun joinWords(lines: List<String>, page: Sequence<String> = emptySequence()): String {
        val out = StringBuilder()
        val hyphens = LineEndHyphen(page + lines.asSequence())
        var previous = ""
        for (line in lines.map { it.trim() }) {
            // Asked of the line just above, not the text so far: a line taken out between them parts the words.
            when (hyphens.between(previous, line)) {
                LineEndHyphen.Join.SPLIT_WORD -> out.setLength(out.length - 1)
                LineEndHyphen.Join.COMPOUND -> Unit
                LineEndHyphen.Join.SPACE -> if (out.isNotEmpty() && line.isNotEmpty()) out.append(' ')
            }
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
            text = joinWords(lines.map { changed(it)?.text ?: it.text }, spans.asSequence().map { it.text }),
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

    /**
     * Whether word spacing (Tw) widens the spaces of [font]. It acts on letter number 32 of a font of one byte a letter, whatever
     * that letter is: a cut-down copy numbers its letters in its own way, and in a PDF from LibreOffice 32 was "F", so the room
     * of a justified line went behind every "F" and none of it between the words (F895).
     */
    private fun widensSpaces(font: PDFont?): Boolean = font != null && font !is PDType0Font &&
        runCatching { font.encode(" ").let { it.size == 1 && it[0].toInt() == 32 } }.getOrDefault(false)

    /** How long [text] is drawn with [choice] at [size] and [spacing], in points along the line. */
    private fun measure(choice: FontChoice, text: String, size: Float, spacing: Spacing): Float {
        if (text.isEmpty()) return 0f
        if (choice.shaper != null) return choice.width(text, size)
        var total = 0f
        val kern = spacing.kern?.takeIf { it.text == text }
        var index = 0
        for (part in choice.runs(text)) {
            val run = part.text
            val font = part.font
            if (font == null) total += choice.drawnWidth(run) * size + spacing.char * DrawnLetters.clusters(run).size
            else for (written in parts(run, font, kern, index)) {
                if (written !is String) continue
                total += runCatching { PdfOwnLetters.stringWidth(font, written) / 1000f * size }.getOrDefault(0f) + spacing.char * written.codePointCount(0, written.length)
            }
            if (spacing.word != 0f && widensSpaces(font) && widensSpaces(choice.font)) total += spacing.word * run.count { it == ' ' }
            index += run.length
        }
        val kerned = kern?.after?.sum() ?: 0f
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
            val glyph = runCatching { PdfOwnLetters.stringWidth(font, old[o].toString()) / 1000f }.getOrNull() ?: return
            val word = if (old[o] == ' ' && data.span.wordSpacing != 0f && widensSpaces(font)) data.span.wordSpacing else 0f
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
        for (part in choice.runs(text)) {
            val font = part.font
            if (font == null) {
                if (choice.look != null) choice.drawn?.show(stream, part.text, choice.look, size)
                current[0] = null
            } else {
                if (font !== current[0]) { stream.setFont(font, size); current[0] = font }
                val parts = parts(part.text, font, kern, index)
                // Letters the PDF's tables do not name read as others, or as none, in every other program: it says beside them what they are (F981).
                val said = if (PdfOwnLetters.reads(font, part.text)) null else PdfOwnLetters.named(part.text).toByteArray(Charsets.UTF_16BE).joinToString("") { "%02X".format(it) }
                @Suppress("DEPRECATION") if (said != null) stream.appendRawCommands("/Span <</ActualText <FEFF$said>>> BDC\n")
                if (parts.size == 1) stream.showText(parts[0] as String) else stream.showTextWithPositioning(parts.toTypedArray())
                @Suppress("DEPRECATION") if (said != null) stream.appendRawCommands("EMC\n")
            }
            index += part.text.length
        }
    }

    /**
     * [run], whose first letter is number [index] of the row, as [font] is to write it: its letters, joined where the font has a
     * joined shape for them ([PdfOwnLetters.join]), with the numbers of [kern] between them. Letters with a number between them stay apart.
     */
    private fun parts(run: String, font: PDFont, kern: Kern?, index: Int): List<Any> {
        val out = ArrayList<Any>()
        var from = 0
        if (kern != null) for (k in run.indices) {
            val number = kern.after[index + k]
            if (number != 0f) { out += PdfOwnLetters.join(font, run.substring(from, k + 1)); out += number; from = k + 1 }
        }
        if (from < run.length || out.isEmpty()) out += PdfOwnLetters.join(font, run.substring(from))
        return out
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
     * How letters [size] high of [rgb] are drawn when not just filled: with the line round them the page's have ([rim]), or with one
     * that makes them [bolder]. Null for just filled. To be asked before the text starts: PDFBox refuses some settings inside it.
     */
    private fun outlined(stream: PDPageContentStream, page: PDPage, inks: PageInk.Inks, rgb: Int, size: Float, rim: Rim?, bolder: Boolean): RenderingMode? {
        if (rim == null && !bolder) return null
        if (rim?.ink != null) inks.use(stream, page, rim.ink, lines = true) else inks.use(stream, page, rgb, lines = true)
        stream.setLineWidth(size * maxOf(rim?.width ?: 0f, if (bolder) 0.035f else 0f))
        if (rim != null) stream.setLineJoinStyle(rim.join)
        return if (rim?.filled == false) RenderingMode.STROKE else RenderingMode.FILL_STROKE
    }

    /**
     * Draws [block] from the point ([ox], [oy]), its lines running along ([ux], [uy]) with up ([vx], [vy]): marker
     * colour behind, list markers, the words (or their outlines), then underline and strike-through. Returns the box
     * it takes in the page's own coordinates (min x, min y, max x, max y), or null when nothing was drawn.
     */
    private fun drawBlock(
        stream: PDPageContentStream, page: PDPage, inks: PageInk.Inks, block: Block, edit: Edit, choice: FontChoice, rgb: Int,
        ux: Float, uy: Float, vx: Float, vy: Float, ox: Float, oy: Float, spacing: Spacing, markId: Int = 0, clip: FloatArray? = null, rim: Rim? = null
    ): FloatArray? {
        val size = block.size
        val full = edit.size.coerceIn(1f, 400f)
        val rows = block.rows.filter { it.text.isNotBlank() }
        if (rows.isEmpty()) return null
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
            PageInk.plain(stream, marker)
            for (row in rows) quad(row.along, row.along + row.width, block.raise - size * 0.24f, block.raise + size * 0.9f, row.down, fill = true)
        }
        inks.use(stream, page, rgb)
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
        if (choice.shaper != null) {
            for (row in rows) for ((piece, at) in pieces(row)) {
                shapes(stream, choice, piece) { x, y -> px(at + x * size, block.raise + y * size, row.down) to py(at + x * size, block.raise + y * size, row.down) }
            }
        } else {
            val mode = outlined(stream, page, inks, rgb, size, rim, choice.synthBold)
            stream.beginText()
            stream.setFont(choice.font, size)
            if (mode != null) stream.setRenderingMode(mode)
            // The line's own spacing and scaling (B3): set once, kept until the graphics state is restored.
            if (set.char != 0f) stream.setCharacterSpacing(set.char)
            if (set.word != 0f && widensSpaces(choice.font)) stream.setWordSpacing(set.word)
            if (set.scale != 1f) stream.setHorizontalScaling(set.scale * 100f)
            val current = arrayOf<PDFont?>(choice.font)
            for (row in rows) for ((piece, at) in pieces(row)) {
                if (piece.isEmpty()) continue
                stream.setTextMatrix(Matrix(ux, uy, vx + ux * lean, vy + uy * lean, px(at, block.raise, row.down), py(at, block.raise, row.down)))
                show(stream, choice, piece, size, set.kern?.takeIf { it.text == piece }, current)
            }
            if (mode != null) stream.setRenderingMode(RenderingMode.FILL)
            stream.endText()
        }
        if (edit.underline) for (row in rows) quad(row.along, row.along + row.width, block.raise - size * 0.14f, block.raise - size * 0.08f, row.down, fill = true)
        if (edit.strike) for (row in rows) quad(row.along, row.along + row.width, block.raise + size * 0.25f, block.raise + size * 0.31f, row.down, fill = true)
        stream.restoreGraphicsState()
        @Suppress("DEPRECATION") if (marked) stream.appendRawCommands("EMC\n")
        return bounds
    }

    /**
     * Fills the outlines of [text] ([FontChoice.shaper]); [at] gives the page's point for one so far along the baseline and so
     * far above it, in parts of the size. An emoji among the words has none: it is drawn as the phone's picture of it.
     */
    private fun shapes(stream: PDPageContentStream, choice: FontChoice, text: String, at: (Float, Float) -> Pair<Float, Float>) {
        val shaper = choice.shaper ?: return
        var any = false
        for (contour in runCatching { shaper.outline(text, choice.family, choice.bold, choice.italic) }.getOrDefault(emptyList())) {
            if (contour.size < 6) continue
            for (i in contour.indices step 2) {
                val (x, y) = at(contour[i], contour[i + 1])
                if (i == 0) stream.moveTo(x, y) else stream.lineTo(x, y)
            }
            stream.closePath()
            any = true
        }
        if (any) stream.fill()
        if (choice.drawn == null || text.none { it.code >= 0x2190 }) return
        fun width(s: String) = if (s.isEmpty()) 0f else runCatching { shaper.width(s, choice.family, choice.bold, choice.italic) }.getOrDefault(0f)
        val backwards = ShapedTextLayer.isRightToLeft(text)
        var from = 0
        for (letter in DrawnLetters.clusters(text)) {
            val to = from + letter.length
            val drawn = if (letter.none { it.code >= 0x2190 }) null else runCatching { choice.drawn.picture(letter) }.getOrNull()
            if (drawn != null) {
                val (image, p) = drawn
                val x = p.left + if (backwards) width(text) - width(text.substring(0, to)) else width(text.substring(0, from))
                val (x0, y0) = at(x, p.bottom)
                val (x1, y1) = at(x + p.width, p.bottom)
                val (x2, y2) = at(x, p.bottom + p.height)
                stream.drawImage(image, Matrix(x1 - x0, y1 - y0, x2 - x0, y2 - y0, x0, y0))
            }
            from = to
        }
    }

    // ---- Document mode (R2): styled runs ------------------------------------------------------------------------

    /**
     * The fonts styled runs ([Edit.runs], [RunStyle]) are drawn in, chosen as for any edit ([chooseFont]: the PDF's own
     * font named by [RunStyle.fontRef] when it has the letters, its other weight, a carried font, a standard one, the
     * phone's wide font, the phone for what none has; a shaper for Indian scripts) and kept, so measuring for layout and drawing agree. Fonts are
     * looked up on the page they come from before anything is cut; [prepare] the text first so one choice covers all of it.
     */
    class RichFonts(
        private val doc: PDDocument, unicodeFont: (PDDocument) -> PDFont? = { null }, private val shaper: Shaper? = null, fonts: FontSource? = null
    ) {
        private data class Key(val page: Int, val fontRef: String, val family: Family, val bold: Boolean, val italic: Boolean, val shaped: Boolean)
        private val analyses = HashMap<Int, PageAnalysis?>()
        private val wanted = HashMap<Key, StringBuilder>()
        private val chosen = HashMap<Key, FontChoice?>()
        internal val from = Sources(doc, unicodeFont, shaper, fonts)

        private fun keyOf(page: Int, style: RunStyle, text: String) =
            Key(page, style.fontRef, style.family, style.bold, style.italic, shaper != null && needsShaping(text))

        /**
         * Forgets which text was noted, for the same unchanged document asked about again: the pages read and the fonts
         * loaded stay, so asking after each change does not read the whole page again (F953).
         */
        fun again(): RichFonts { wanted.clear(); chosen.clear(); return this }

        /** For each page that words of another went on to ([DocFlow]), that other page: a font it does not have is taken from there. */
        private var lender: Map<Int, Int> = emptyMap()
        fun borrow(from: Map<Int, Int>): RichFonts { lender = HashMap(from); return this }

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
            if (c.shaper != null || c.drawn != null) return true
            val font = c.font ?: return false
            if (canShow(font, text)) return true
            if (c.single) return false
            var i = 0
            while (i < text.length) {
                val n = Character.charCount(text.codePointAt(i))
                val letter = text.substring(i, i + n)
                if (!canShow(font, letter) && c.parts.none { canShow(it, letter) } && c.fallback?.let { canShow(it, letter) } != true) return false
                i += n
            }
            return true
        }

        private fun analysisOf(page: Int): PageAnalysis? = analyses.getOrPut(page) { runCatching { analyse(doc, page) }.getOrNull() }

        /** The inks page [page] is written in (F978). As its fonts, to be asked for before anything is cut out of it. */
        internal fun inks(page: Int): PageInk.Inks = (if (page in 0 until doc.numberOfPages) analysisOf(page)?.inks else null) ?: PageInk.Inks()

        /** The line round the letters of words in [style] on page [page] ([Rim]), or null. */
        internal fun rim(page: Int, style: RunStyle): Rim? = if (page in 0 until doc.numberOfPages) analysisOf(page)?.rimOf(style) else null

        /** Reads page [page] now, when it was not read before: what its fonts draw is known only then ([PdfOwnLetters.unnamed]). */
        fun read(page: Int) { if (page in 0 until doc.numberOfPages) analysisOf(page) }

        private fun compute(page: Int, style: RunStyle, text: String): FontChoice? {
            val plain = text.replace('\n', ' ')
            val family = if (style.family == Family.ORIGINAL) Family.SANS else style.family
            val edit = Edit(page, 0, plain, family = family, bold = style.bold, italic = style.italic, size = style.size)
            if (shaper != null && needsShaping(plain)) return chooseStandard(null, edit, from)
            if (page !in 0 until doc.numberOfPages) return chooseStandard(null, edit, from)
            val analysis = analysisOf(page)
            val candidates = if (style.fontRef.isEmpty() || style.family.carried) emptyList()
            else analysis?.spans.orEmpty().filter { !it.span.invisible && it.shaped == null && it.span.fontName == style.fontRef }
                // Letters the phone drew here before are called as the font of the words around them is: that font comes first.
                .sortedBy { it.positions.first().font is PDType3Font }
            // Of several cut-down copies of the font the one that has the letters, and names them so that other programs find the words (F981).
            val alike = candidates.filter { it.span.bold == style.bold && it.span.italic == style.italic }.distinctBy { System.identityHashCode(it.positions.first().font?.cosObject) }
            val able = if (alike.size < 2) alike else alike.filter { d -> d.positions.first().font?.let { canShow(PdfOwnLetters.writable(it), plain) } == true }
            val data = able.firstOrNull { able.size < 2 || PdfOwnLetters.reads(PdfOwnLetters.writable(it.positions.first().font), plain) } ?: able.firstOrNull() ?: alike.firstOrNull() ?: candidates.firstOrNull()
            val other = lender[page]
            if (other != null && style.fontRef.isNotEmpty() && !style.family.carried && data?.positions?.first()?.font.let { it == null || !canShow(PdfOwnLetters.writable(it), plain) }) {
                val theirs = compute(other, style, text)
                if (theirs?.same == true && theirs.single) return theirs
                if (data == null) return theirs
            }
            return if (data != null) chooseFont({ doc.getPage(page) }, data, edit.copy(family = Family.ORIGINAL), from) else chooseStandard(null, edit, from)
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
     * justified lines with Tw (or a number behind each space where the font does not take it), list marker, marker colour,
     * underline and strike-through per run. Returns its box in the page's own coordinates, or null when nothing was drawn.
     */
    private fun drawRich(stream: PDPageContentStream, page: PDPage, shape: PageShape, edit: Edit, rich: RichFonts): FloatArray? {
        val fontPage = edit.fontPage
        val inks = rich.inks(fontPage)
        val scale = scaleOf(edit.scaling)
        val measure = rich.measure(fontPage, edit.letterSpacing, scale)
        val left = edit.x + edit.dx
        val right = if (edit.width > 0f) left + edit.width else Float.POSITIVE_INFINITY
        var baseline = edit.y + edit.dy
        val top = baseline
        // Words are laid out across; those that read another way are turned about the place they start at.
        val (ux, uy, vx, vy) = shape.upright().let { (a, b, c, d) ->
            when (edit.turn) { 90 -> floatArrayOf(c, d, -a, -b); 180 -> floatArrayOf(-a, -b, -c, -d); 270 -> floatArrayOf(-c, -d, a, b); else -> floatArrayOf(a, b, c, d) }
        }
        fun at(x: Float, y: Float): Pair<Float, Float> {
            val along = x - left
            val down = y - top
            return when (edit.turn) {
                90 -> shape.toPage(left + down, top - along)
                180 -> shape.toPage(left - along, top - down)
                270 -> shape.toPage(left - down, top + along)
                else -> shape.toPage(x, y)
            }
        }
        val bounds = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        // A display box (x from a to b, y from top to bottom) filled, or only counted into the bounds.
        fun box(a: Float, b: Float, top: Float, bottom: Float, fill: Boolean) {
            val corners = listOf(at(a, top), at(b, top), at(b, bottom), at(a, bottom))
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
                val y = line.baseline - DocLayout.rise(style, line.size)
                val ws = if (piece.start < 0) 0f else line.wordSpacing
                val choice = rich.choice(fontPage, style, piece.text) ?: continue
                box(piece.x, piece.right, y - size * 0.9f, y + size * 0.25f, fill = false)
                stream.saveGraphicsState()
                style.highlight?.let { marker ->
                    PageInk.plain(stream, marker)
                    box(piece.x, piece.right, y - size * 0.9f, y + size * 0.24f, fill = true)
                }
                inks.use(stream, page, style.colour)
                if (choice.shaper != null) shapes(stream, choice, piece.text) { along, up -> at(piece.x + along * size, y - up * size) }
                else {
                    val mode = outlined(stream, page, inks, style.colour, size, rich.rim(fontPage, style)?.takeIf { !(it.bolder && isBold(choice.font)) }, choice.synthBold)
                    val lean = if (choice.synthItalic) 0.21f else 0f
                    stream.beginText()
                    stream.setFont(choice.font!!, size)
                    if (mode != null) stream.setRenderingMode(mode)
                    if (edit.letterSpacing != 0f) stream.setCharacterSpacing(edit.letterSpacing)
                    if (scale != 1f) stream.setHorizontalScaling(scale * 100f)
                    val current = arrayOf<PDFont?>(choice.font)
                    // Tw stretches a justified line where it widens the font's spaces (and there is no stand-in); else a number behind each space.
                    val byTw = ws != 0f && choice.single && widensSpaces(choice.font)
                    if (byTw) stream.setWordSpacing(ws / scale)
                    val room = if (ws == 0f || byTw) null else
                        Kern(piece.text, FloatArray(piece.text.length) { if (piece.text[it] == ' ') -ws * 1000f / (size * scale) else 0f })
                    val (px, py) = at(piece.x, y)
                    stream.setTextMatrix(Matrix(ux, uy, vx + ux * lean, vy + uy * lean, px, py))
                    show(stream, choice, piece.text, size, room, current)
                    stream.endText()
                }
                inks.use(stream, page, style.colour)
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

    /**
     * True when [font] can draw every character of [text]: it encodes them, an embedded font has their glyphs, and one that is
     * only named in the PDF has room for them ([PdfOwnLetters.hasRoom]).
     */
    internal fun canShow(font: PDFont, text: String): Boolean = runCatching {
        // Line breaks are places to start a new line, not letters to draw.
        val bytes = font.encode(PdfOwnLetters.join(font, text.replace("\n", "")))
        val inFile = font.isEmbedded
        val input = ByteArrayInputStream(bytes)
        while (input.available() > 0) {
            val code = font.readCode(input)
            if (!(if (inFile) PdfOwnLetters.drawn(font, code) else PdfOwnLetters.hasRoom(font, code))) return@runCatching false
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
    private val WEIGHT_WORDS = Regex("(?i)(bold|black|heavy|semibold|demibold|demi(?!light)|extrabold|ultrabold|medium|light|thin|regular|book|roman|italic|oblique|it|mt|ps)")

    /** The font's name without the six-letter subset tag ("ABCDEF+Arial-BoldMT" gives "Arial-BoldMT"). */
    internal fun baseName(name: String?): String = name.orEmpty().substringAfter('+', name.orEmpty())

    /** The family part of a font name, for finding its other weights: "Arial-BoldMT" and "ArialMT" both give "arial". */
    internal fun familyKey(name: String?): String =
        baseName(name).split('-', ',', '_', ' ').first().replace(WEIGHT_WORDS, "").lowercase()

    /** The name [font] goes by: a font whose letters are drawings (Type 3, as Chrome makes them) has it only in its description. */
    internal fun nameOf(font: PDFont?): String =
        font?.let { f -> runCatching { f.name }.getOrNull()?.takeIf(String::isNotBlank) ?: runCatching { f.fontDescriptor?.fontName }.getOrNull() }.orEmpty()

    internal fun isBold(font: PDFont?): Boolean {
        if (font == null) return false
        val descriptor = font.fontDescriptor
        if (descriptor != null && (descriptor.isForceBold || descriptor.fontWeight >= 600f)) return true
        val name = baseName(nameOf(font)).lowercase()
        return listOf("bold", "black", "heavy", "semibold", "demibold").any { it in name } || "demi" in name && "demilight" !in name
    }

    internal fun isItalic(font: PDFont?): Boolean {
        if (font == null) return false
        val descriptor = font.fontDescriptor
        if (descriptor != null && (descriptor.isItalic || abs(descriptor.italicAngle) > 0.5f)) return true
        val name = baseName(nameOf(font)).lowercase()
        return "italic" in name || "oblique" in name
    }

    /** A standard family that looks like [font]: serif for Times-like names, monospaced for Courier-like ones. */
    internal fun guessFamily(font: PDFont?): Family =
        familyOfName(nameOf(font), font?.fontDescriptor?.isFixedPitch == true, font?.fontDescriptor?.isSerif == true)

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
