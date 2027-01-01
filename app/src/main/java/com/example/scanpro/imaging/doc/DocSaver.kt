package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextEditor.BlockShift
import kotlin.math.abs
import com.example.scanpro.imaging.PdfTextEditor.Edit
import com.example.scanpro.imaging.PdfTextEditor.LineRun
import com.example.scanpro.imaging.PdfTextEditor.StyledRange
import com.example.scanpro.imaging.ShapedTextLayer
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/**
 * Document mode's save (plan §4, R2): the blocks the user changed ([TextBlock.dirty]) are cut out of the page (their
 * letters taken out of the content, never covered) and laid out again by [DocLayout] in the PDF's own fonts; the text
 * below them in the same column band moves down when they grew and up when they shrank ([BlockShift]: the same letters,
 * raised or lowered), with the pictures and rules among it (`cm`); a drawing, filled box, form field or clip in the way
 * stops the flow and is reported. What is pushed past the bottom margin continues on a page inserted after (same size,
 * running heads and feet copied). Links move with their text; one in an edited block stays only if its words do.
 * Afterwards the words that left the document are scrubbed from alternative texts and the structure tree.
 *
 * Untouched pages are not rewritten. The caller saves the whole document ([saveTo]), never incrementally, so nothing
 * cut survives in an older revision.
 */
internal object DocSaver {
    data class Options(
        val unicodeFont: (PDDocument) -> PDFont? = { null },
        val shaper: PdfTextEditor.Shaper? = null,
        val fonts: PdfTextEditor.FontSource? = null,
        val background: PdfTextEditor.Background? = null,
        /** Also clear bookmark titles, document details and other notes that quote removed words (R3; the save step's switch). */
        val scrubMentions: Boolean = true,
        /** Reads and writes the JPEG of a scanned page whose OCR text is edited (R6); null: such pages can't be edited. */
        val scanCodec: DocScanPatch.Codec? = DocScanPatch.AndroidCodec,
        /** Makes the image of a picture put in place of another. */
        val imageSource: DocImages.Source = DocImages.AndroidSource
    )

    /** The RichFonts the save measures and draws [doc]'s changed text with, for [options]; the screen makes the same (R5). */
    fun richFonts(doc: PDDocument, options: Options) = PdfTextEditor.RichFonts(doc, options.unicodeFont, options.shaper, options.fonts)

    /**
     * The [DocLayout.TextShaper] the save lays [page]'s changed blocks out with (R5): every run is noted first, so each
     * style's font is chosen for all its text (the PDF's font, a standard one, the shaper for Indian scripts), then the
     * runs are measured shaped. The screen calls this with the same [rich] fonts for the same page, so its line breaks
     * are the save's.
     */
    fun shaperFor(rich: PdfTextEditor.RichFonts, page: DocPage): DocLayout.TextShaper {
        for (b in page.textBlocks) {
            if (!b.dirty && b.kind != BlockKind.SHAPED) continue
            for (p in b.paragraphs) {
                p.runs.forEach { rich.prepare(page.index, it.style, it.text) }
                p.runs.firstOrNull()?.let { rich.prepare(page.index, p.markerStyle ?: it.style, DocLayout.markerText(p).ifEmpty { "•" }) }
            }
        }
        return rich.measure(page.index)
    }

    /** Which of [b]'s paragraphs stay as they are on the page (the user did not change them), given the [original] page. */
    fun keeps(b: TextBlock, original: DocPage?): (DocParagraph) -> Boolean {
        val keepable = if (b.dirty) extractedBlock(b, original)?.paragraphs.orEmpty() else emptyList()
        return { p -> keepable.any { p.unchangedFrom(it) } }
    }

    /** [b] as it was extracted from the page, or null for a new block (and for a table's cell, which is always laid again). */
    fun extractedBlock(b: TextBlock, original: DocPage?): TextBlock? = original?.blocks?.firstOrNull { it.id == b.id } as? TextBlock

    /** Why text below an edit did not move with it. */
    enum class StopReason {
        DRAWING, FILLED_BOX, FORM_FIELD, CLIP, NESTED_DRAWING, SCANNED_TEXT, TABLE_OVERFLOW,
        /** A curved or slanted drawing lies across the table's cells, so its rows keep their height (the changed cell is still saved). */
        TABLE_SHAPE
    }

    data class FlowStop(val page: Int, val blockId: Int, val reason: StopReason)

    data class Report(
        val edited: Int,
        /** Blocks moved up or down on their page. */
        val shifted: Int,
        /** Pages inserted for text that no longer fits, as indices in the saved document. */
        val newPages: List<Int>,
        val stops: List<FlowStop>,
        /** Blocks left out: hidden OCR text not on a scan, or a scan that could not be changed (see [scanFailed]). */
        val skipped: List<Int>,
        val linksKept: Int,
        val linksDropped: Int,
        /** Notes and markup on edited text, taken off. */
        val annotationsDropped: Int,
        /** Alternative texts and structure entries taken out because they held words no longer in the document. */
        val scrubbed: Int,
        val outcome: PdfTextEditor.Outcome?,
        /** Bookmarks, document details and notes that quote removed words: cleared when [Options.scrubMentions], else left (R3). */
        val mentions: Int = 0,
        /** Scanned pages (R6): OCR blocks retyped; ones too long for their lines (left as they were); ones that could not be changed. */
        val scanEdited: Int = 0,
        val scanTooLong: List<FlowStop> = emptyList(),
        val scanFailed: List<FlowStop> = emptyList(),
        /** How far down each block that moved now is, by page and block id: where a screen showing the saved page finds it. */
        val moved: Map<Int, Map<Int, Float>> = emptyMap(),
        /** Pictures moved, resized, replaced or deleted; and the pages with one that could not be changed. */
        val imagesChanged: Int = 0,
        val imagesFailed: List<Int> = emptyList(),
        /** How far down each picture that moved with the text now is, by page and picture id: as [moved] for blocks. One placed by hand never is. */
        val movedImages: Map<Int, Map<Int, Float>> = emptyMap(),
        /** The pages with a picture that was taken off or replaced, but whose hidden words (the scan's OCR text) could not be cut: they stay in the file. */
        val hiddenWordsLeft: List<Int> = emptyList(),
        /** Where the text of each block's column goes on to a page inserted after its own, by page and block id ([moved] is before that). */
        val jumps: Map<Int, Map<Int, List<PageJump>>> = emptyMap()
    )

    /** Lines [from] points down (and lower) are [offset] further down, on the page inserted number [sheet] (from 0) after their own. */
    data class PageJump(val from: Float, val sheet: Int, val offset: Float)

    /** A line (or anything moved whole) of a column, as if the page had no end; only one that [moves] can start a new page. */
    class FlowPart(val top: Float, val bottom: Float, val moves: Boolean)

    /** Where a column of [parts] (top first) goes on to new pages: the first part past [floor] starts one at [pageTop], and so on. */
    fun pageJumps(parts: List<FlowPart>, floor: Float, pageTop: Float): List<PageJump> {
        val first = parts.indexOfFirst { it.moves && it.bottom > floor + 0.5f }
        if (first < 0) return emptyList()
        val out = arrayListOf(PageJump(parts[first].top, 0, pageTop - parts[first].top))
        for (p in parts.drop(first)) {
            val offset = out.last().offset
            if (p.bottom + offset > floor + 0.5f && p.top + offset > pageTop + 0.5f) out += PageJump(p.top, out.size, pageTop - p.top)
        }
        return out
    }

    /** How far down the column text of [page] may reach, and where it starts on a new page. */
    fun flowLimits(page: DocPage, margin: Float): Pair<Float, Float> {
        val footerTop = page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER && !it.atTop }.minOfOrNull { it.region.top }
        return minOf(page.height - margin, (footerTop ?: Float.MAX_VALUE) - 4f) to
            (page.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }.minOfOrNull { it.region.top } ?: margin)
    }

    /** Loads [input], saves [model]'s changes into it and writes it whole to [output] (never an incremental update). */
    fun saveTo(input: File, model: DocModel, output: File, options: Options = Options(), original: DocModel? = null, margin: Float? = null): Report =
        PDDocument.load(input).use { doc ->
            if (doc.isEncrypted) doc.isAllSecurityToBeRemoved = true
            val report = save(doc, model, options, original, margin)
            output.outputStream().use { doc.save(it) }
            report
        }

    // ---- planning ----------------------------------------------------------------------------------------------

    /** A piece of the flow: one line of text (re-laid or as it is) or one table or picture or rule, moved as a whole. */
    private class Unit(
        val owner: Any, val top: Float, val bottom: Float,
        val laid: DocLayout.Line? = null, val para: DocLayout.Para? = null,
        var runs: List<Pair<LineRun, Float>> = emptyList(), val obj: DocObjects.PageObject? = null,
        /** Where it is drawn: [dy] below where it was (for a re-laid line: below where it was laid). */
        var dy: Float = 0f,
        /** -1: on its page; else the continuation page it goes to. */
        var cont: Int = -1
    )

    private class PagePlan(val page: DocPage) {
        val cut = HashSet<Int>()
        val units = ArrayList<Unit>()
        val shifts = HashMap<Int, Float>()
        val objectMoves = HashMap<DocObjects.PageObject, Float>()
        val objectRemoves = HashSet<DocObjects.PageObject>()
        val objectOwner = HashMap<DocObjects.PageObject, Any>()
        val dirty = HashSet<Int>()
        val laid = HashMap<Int, DocLayout.Laid>()
        var continuations = 0
        /** Where each block's column goes on to a page inserted after, by block id. */
        val jumps = HashMap<Int, List<PageJump>>()
        var source: PDPage? = null
        var byBlock: Map<Int, List<Pair<LineRun, Float>>> = emptyMap()
        val shiftOf = HashMap<Any, Float>()
        val contOf = HashMap<Any, Pair<Int, Float>>()
        /** Tables with a changed cell (R7), and for each how far a point at a given y moves (rows grow, the rest follows). */
        val dirtyTables = HashSet<Int>()
        val tableMove = HashMap<Int, (Float) -> Float>()
        val runShift = HashMap<LineRun, Float>()
        /** Words of changed cells: cut, never drawn again as the table's other words are. */
        val cellWords = HashSet<LineRun>()
        /** The table's rules and shading in their new places, drawn where the old ones were taken out. */
        val redraw = ArrayList<Pair<DocRect, Int>>()
        /** The page's pictures as the page content draws them now, with their ids in the model. */
        var pictures: Map<DocObjects.PageObject, Int> = emptyMap()
    }

    /**
     * Saves [model]'s changed blocks into [doc] (in place; the caller writes it whole). [original] is the model as
     * extracted from [doc] before any change (extracted again when null): paragraphs equal to one of it are kept as
     * they are on the page.
     */
    fun save(doc: PDDocument, model: DocModel, options: Options = Options(), original: DocModel? = null, givenMargin: Float? = null): Report {
        val before = original ?: DocExtractor.extract(doc)
        val rich = richFonts(doc, options)
        val stops = ArrayList<FlowStop>()
        val skipped = ArrayList<Int>()
        val margin = givenMargin ?: bottomMargin(model)
        val plans = ArrayList<PagePlan>()
        val cutTexts = ArrayList<String>()
        // 0. Pictures the person moved, resized, replaced or deleted: first, so the text is planned on the page as it
        // then is. A picture taken off or replaced leaves the page's resources too ([DocImages]), and the page's stored
        // thumbnail, which still shows it, goes with it.
        var imagesChanged = 0
        var picturesGone = 0
        val imagesFailed = ArrayList<Int>()
        // Where pictures were taken off or replaced: the hidden words recognised in them go too (steps 2 and 4c).
        val removedPictures = ArrayList<RemovedPictures>()
        val hiddenWordsLeft = ArrayList<Int>()
        for (page in model.pages) {
            if (page.index !in 0 until doc.numberOfPages) continue
            val was = before.pages.firstOrNull { it.index == page.index }?.images.orEmpty().associateBy { it.id }
            val changed = page.images.filter { was[it.id] != null && was[it.id] != it }
            if (changed.isEmpty()) continue
            val result = runCatching { DocImages.apply(doc, page.index, changed, options.imageSource) }.getOrElse { DocImages.Result(0, changed.map { it.id }) }
            imagesChanged += result.changed
            if (result.failed.isNotEmpty()) imagesFailed += page.index
            if (result.changed > 0) dropStalePictures(doc.getPage(page.index))
            // A picture taken off or replaced: what was written about it (its alternative text) goes with it, here,
            // since the scrub of removed words knows only of words cut out of the text.
            if (result.marked.isNotEmpty()) runCatching { DocImages.unlabel(doc, doc.getPage(page.index), result.marked) }
            picturesGone += result.gone
            val gone = changed.filter { (it.deleted || it.replacement != null) && it.id !in result.failed }.map { it.id }.toSet()
            if (gone.isNotEmpty()) removedPictures += RemovedPictures(
                page.index, doc.getPage(page.index), was.values.filter { it.id in gone }.map { it.rect }, was.values.filter { it.id !in gone }.map { it.rect }
            )
        }
        // Page pictures kept in the document's XMP details show the pages as they were.
        if (picturesGone > 0) DocImages.dropXmpThumbnails(doc)
        // Scanned pages: their edited OCR blocks are patched into the photo after the rest (R6); the page objects are
        // kept because continuation pages inserted before them renumber the pages.
        val scans = model.pages.filter { p -> p.index in 0 until doc.numberOfPages && p.textBlocks.any { it.dirty && it.kind == BlockKind.OCR } }
            .map { it to doc.getPage(it.index) }
        for (page in model.pages) {
            if (page.editBlocks.none { it.dirty && it.kind != BlockKind.OCR } || page.index !in 0 until doc.numberOfPages) continue
            plans += plan(doc, page, before.pages.firstOrNull { it.index == page.index }, rich, margin, stops, skipped, cutTexts)
        }
        if (plans.isEmpty() && scans.isEmpty() && removedPictures.isEmpty()) return Report(0, 0, emptyList(), stops, skipped, 0, 0, 0, 0, null, imagesChanged = imagesChanged, imagesFailed = imagesFailed)

        // 1. Pictures and rules: moved, or taken out for a continuation page (before the text, whose rewrite renumbers).
        val copies = HashMap<DocObjects.PageObject, List<Any>>()
        for (plan in plans) copies += DocObjects.rewrite(doc, plan.page.index, plan.objectMoves, plan.objectRemoves, plan.redraw)

        // 2. The text on the edited pages themselves.
        val edits = ArrayList<Edit>()
        val shifts = ArrayList<BlockShift>()
        val hiddenCuts = HashMap<PagePlan, DocScanPatch.HiddenCut>()
        for (plan in plans) {
            val i = plan.page.index
            // The hidden words over a picture taken off or replaced, which would still be found and copied: cut with the
            // rest, while they are where the picture was, and not drawn again with the text they stand among.
            removedPictures.firstOrNull { it.index == i }?.let { hiddenOver(it, doc, i) }?.let { hidden ->
                hiddenCuts[plan] = hidden
                edits += hidden.edit
                cutTexts += hidden.runs.map { it.text }
                for (u in plan.units) if (u.runs.isNotEmpty()) u.runs = u.runs.filter { it.first !in hidden.runs }
            }
            val spans = PdfTextEditor.spans(doc, i)
            val visible = plan.cut.filter { it in spans.indices && !spans[it].invisible }.sorted()
            if (visible.isNotEmpty()) edits += Edit(i, visible.first(), "", bold = false, italic = false, size = 10f, pushBelow = false, joined = visible)
            for (u in plan.units.filter { it.cont < 0 }) edits += drawEdits(u, i, i, u.dy, rich)
            plan.shifts.filter { it.value != 0f && it.key !in plan.cut }.forEach { (span, dy) -> shifts += BlockShift(i, listOf(span), dy) }
        }
        val outcome = PdfTextEditor.apply(doc, edits, options.unicodeFont, options.shaper, options.fonts, options.background, shifts, rich)
        val placed = ArrayList(outcome.placed)
        for ((plan, hidden) in hiddenCuts) {
            if (hidden.edit in outcome.coveredEdits) { hiddenWordsLeft += plan.page.index; continue }
            // The other hidden words cut with them: back, as far down as the text they stand among went.
            val keep = hidden.keep.map { (run, baseline) -> run to baseline + (plan.shifts[run.span.index] ?: 0f) }
            if (keep.isNotEmpty()) runCatching { DocScanPatch.writeHidden(doc, doc.getPage(plan.page.index), keep, options.unicodeFont) }
        }

        for (plan in plans) plan.source = doc.getPage(plan.page.index)
        // 3. Continuation pages, last page first so the earlier indices hold.
        val newPageObjects = HashMap<PagePlan, List<PDPage>>()
        for (plan in plans.sortedByDescending { it.page.index }) {
            if (plan.continuations == 0) continue
            val source = doc.getPage(plan.page.index)
            var after = source
            val made = ArrayList<PDPage>()
            repeat(plan.continuations) {
                val page = PDPage(source.mediaBox)
                page.cropBox = source.cropBox
                page.rotation = source.rotation
                page.resources = PDResources()
                doc.pages.insertAfter(page, after)
                after = page
                made += page
            }
            newPageObjects[plan] = made
            for ((k, page) in made.withIndex()) {
                val objects = plan.units.filter { it.cont == k && it.obj != null }
                if (objects.isEmpty()) continue
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                    for (u in objects) {
                        val tokens = copies[u.obj!!] ?: continue
                        DocObjects.drawCopy(source, page, u.obj, tokens, u.dy)?.let { @Suppress("DEPRECATION") stream.appendRawCommands(it) }
                    }
                }
            }
        }
        val more = ArrayList<Edit>()
        val newPages = ArrayList<Int>()
        for ((plan, made) in newPageObjects) {
            for ((k, page) in made.withIndex()) {
                val index = doc.pages.indexOf(page)
                newPages += index
                for (u in plan.units.filter { it.cont == k && it.obj == null }) more += drawEdits(u, index, plan.page.index, u.dy, rich)
                // The running heads and feet, as they are on the page continued.
                for (b in plan.page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER }) {
                    // A changed one in its new words (F914).
                    if (b.id in plan.dirty) for (u in plan.units.filter { it.owner === b && it.cont < 0 }) more += drawEdits(u, index, plan.page.index, u.dy, rich)
                    for (r in runsOf(plan, b)) if (r.first.span.index !in plan.cut || b.id !in plan.dirty) more += runEdit(r.first, r.first.baseline, index, plan.page.index)
                }
            }
        }
        if (more.isNotEmpty()) {
            val second = PdfTextEditor.apply(doc, more, options.unicodeFont, options.shaper, options.fonts, null, emptyList(), rich)
            placed += second.placed
        }
        options.shaper?.let { shaper -> runCatching { ShapedTextLayer.append(doc, placed.filter { it.mark != 0 }, shaper) } }

        // 4. Links and notes.
        var kept = 0
        var dropped = 0
        var notes = 0
        for (plan in plans) {
            val counts = annotations(doc, plan, newPageObjects[plan].orEmpty())
            kept += counts[0]; dropped += counts[1]; notes += counts[2]
        }

        // An edited page's stored thumbnail and applications' private copies still show the old words: out with them.
        for (plan in plans) (listOfNotNull(plan.source) + newPageObjects[plan].orEmpty()).forEach(::dropStalePictures)

        // 4b. Scanned pages: old ink painted out of the photo, hidden words cut, new words written (R6).
        var scanEdited = 0
        val scanTooLong = ArrayList<FlowStop>()
        val scanFailed = ArrayList<FlowStop>()
        val scanPages = ArrayList<Int>()
        for ((page, pdPage) in scans) {
            val index = doc.pages.indexOf(pdPage)
            if (index < 0) continue
            val blocks = page.textBlocks.filter { it.dirty && it.kind == BlockKind.OCR }
            if (page.kind != PageKind.SCANNED) {
                blocks.forEach { skipped += it.id; scanFailed += FlowStop(page.index, it.id, StopReason.SCANNED_TEXT) }
                continue
            }
            val family = if (options.fonts != null) PdfTextEditor.Family.ROBOTO else PdfTextEditor.Family.SANS
            val result = runCatching {
                DocScanPatch.patch(doc, index, blocks, before.pages.firstOrNull { it.index == page.index }, richFonts(doc, options), options, family)
            }.getOrElse { DocScanPatch.Result(emptyList(), emptyList(), blocks.map { it.id }, emptyList()) }
            scanEdited += result.edited.size
            if (result.edited.isNotEmpty()) { scanPages += index; dropStalePictures(doc.getPage(index)) }
            cutTexts += result.cutTexts
            result.tooLong.forEach { skipped += it; scanTooLong += FlowStop(page.index, it, StopReason.SCANNED_TEXT) }
            result.failed.forEach { skipped += it; scanFailed += FlowStop(page.index, it, StopReason.SCANNED_TEXT) }
        }

        // 4c. The hidden words over a picture taken off or replaced on the other pages.
        for (removed in removedPictures) {
            if (plans.any { it.page.index == removed.index }) continue
            val index = doc.pages.indexOf(removed.page)
            if (index < 0) continue
            val cut = runCatching {
                val hidden = hiddenOver(removed, doc, index) ?: return@runCatching true
                DocScanPatch.cutHidden(doc, hidden, options.unicodeFont).also { if (it) { cutTexts += hidden.runs.map { r -> r.text }; scanPages += index } }
            }.getOrDefault(false)
            if (!cut) hiddenWordsLeft += removed.index
        }

        // 5. Words that left the document: out of alternative texts and the structure tree too.
        val finalText = if (cutTexts.isEmpty()) "" else runCatching { PDFTextStripper().getText(doc) }.getOrDefault("")
        val gone = PdfTextEditor.goneWords(cutTexts, listOf(finalText))
        val scrubbed = DocScrub.scrub(doc, gone, plans.map { it.page.index } + scanPages)
        val mentions = DocScrub.mentions(doc, gone, options.scrubMentions)

        val shifted = plans.sumOf { p -> p.shiftOf.count { (k, v) -> v != 0f && k !in p.contOf } }
        return Report(
            plans.sumOf { it.dirty.size } + scanEdited, shifted, newPages.sorted(), stops, skipped, kept, dropped, notes, scrubbed, outcome, mentions,
            scanEdited, scanTooLong, scanFailed,
            plans.associate { p ->
                p.page.index to p.shiftOf.entries.mapNotNull { (k, v) -> if (k is DocBlock && v != 0f) k.id to v else null }.toMap()
            },
            imagesChanged, imagesFailed,
            plans.associate { p ->
                p.page.index to p.objectMoves.entries.mapNotNull { (o, dy) -> p.pictures[o]?.takeIf { dy != 0f && o !in p.objectRemoves }?.let { it to dy } }.toMap()
            },
            hiddenWordsLeft,
            plans.associate { it.page.index to it.jumps }
        )
    }

    /**
     * The pictures taken off or replaced on [page] (page [index] of the model): where they were ([gone]), and where the
     * page's other pictures were ([kept]). Hidden words do not move with a picture, so these are the places before the save.
     */
    private class RemovedPictures(val index: Int, val page: PDPage, val gone: List<DocRect>, val kept: List<DocRect>)

    /** The hidden words over the pictures [removed], now page [index] of [doc], but not those over another picture too; null when there are none. */
    private fun hiddenOver(removed: RemovedPictures, doc: PDDocument, index: Int): DocScanPatch.HiddenCut? {
        val lines = PdfTextEditor.lines(doc, index)
        val runs = lines.flatMap { it.runs }.filter { run ->
            val x = (run.left + run.right) / 2f
            val y = (run.top + run.bottom) / 2f
            run.span.invisible && removed.gone.any { it.contains(x, y) } && removed.kept.none { it.contains(x, y) }
        }.toSet()
        return if (runs.isEmpty()) null else DocScanPatch.HiddenCut(index, lines, runs)
    }

    /** Takes [page]'s thumbnail (/Thumb) and private application data (/PieceInfo) off: both can hold the page as it was. */
    private fun dropStalePictures(page: PDPage) {
        page.cosObject.removeItem(COSName.getPDFName("Thumb"))
        page.cosObject.removeItem(COSName.getPDFName("PieceInfo"))
    }

    /** The bottom margin: the smallest the document keeps below its body text, 24 to 72 points. */
    fun bottomMargin(model: DocModel): Float {
        val margins = model.pages.mapNotNull { p ->
            p.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }.maxOfOrNull { it.region.bottom }?.let { p.height - it }
        }
        return (margins.minOrNull() ?: 72f).coerceIn(24f, 72f)
    }

    private fun bandOf(b: DocBlock): DocRect = when (b) {
        is TextBlock -> b.band ?: b.region
        is DocTable -> b.band ?: b.region
    }

    private fun spansOf(b: DocBlock): List<Int> = when (b) {
        is TextBlock -> b.sourceSpans
        is DocTable -> b.sourceSpans
    }

    /** The runs of the page's lines that belong to [block], each with its line's baseline. */
    private fun runsOf(plan: PagePlan, block: DocBlock): List<Pair<LineRun, Float>> = plan.byBlock[block.id].orEmpty()

    private fun plan(
        doc: PDDocument, page: DocPage, original: DocPage?, rich: PdfTextEditor.RichFonts, margin: Float,
        stops: MutableList<FlowStop>, skipped: MutableList<Int>, cutTexts: MutableList<String>
    ): PagePlan {
        val plan = PagePlan(page)
        val i = page.index
        val spans = PdfTextEditor.spans(doc, i)
        val lines = runCatching { PdfTextEditor.lines(doc, i) }.getOrDefault(emptyList())
        // Each run of the page's lines to the block it belongs to.
        val byBlock = HashMap<Int, MutableList<Pair<LineRun, Float>>>()
        for (line in lines) for (run in line.runs) {
            val cx = (run.left + run.right) / 2f
            val cy = (run.top + run.bottom) / 2f
            val owners = page.blocks.filter { run.span.index in spansOf(it) }
            val owner = owners.firstOrNull { it.region.contains(cx, cy, 2f) } ?: owners.firstOrNull() ?: continue
            byBlock.getOrPut(owner.id) { ArrayList() } += run to line.baseline
        }
        plan.byBlock = byBlock
        val scanned = DocObjects.scan(doc, i)
        plan.pictures = picturesOf(page, scanned)
        // A picture the person has placed stays where they put it: it is no part of the flow.
        val byHand = page.images.filter { p -> p.placedByHand(original?.images?.firstOrNull { it.id == p.id }) }.map { it.id }.toSet()
        val objects = scanned.filter { plan.pictures[it] !in byHand }
        val widgets = page.fixed.filterIsInstance<FixedItem.Widget>()

        // Lay out the changed blocks with the PDF's fonts.
        val measure = shaperFor(rich, page)
        val dirty = page.textBlocks.filter { it.dirty }
        for (b in dirty) {
            if (b.kind == BlockKind.OCR) continue
            plan.dirty += b.id
        }
        for (t in page.tables) if (t.cellBlocks.any { it.dirty }) plan.dirtyTables += t.id
        // Spans shared with a block that is not re-laid: its runs are drawn again where they are.
        val height = page.height
        val (pageFloor, pageTop) = flowLimits(page, margin)

        val body = page.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }
        // A changed running head or foot is outside the column's flow: laid again on its own, where it is (F914).
        val running = page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER && it.id in plan.dirty }
        val bands = body.groupBy { bandOf(it) }.toList() + running.map { it.region to listOf<DocBlock>(it) }
        // A line across the column (a heading's rule), or a picture, with no other column's text beside it: it may reach
        // further than the words do and still belongs to this column.
        fun across(o: DocObjects.PageObject, mine: Collection<DocBlock>): Boolean =
            (o.kind == DocObjects.Kind.IMAGE || o.thin && o.rect.width >= o.rect.height) && body.none { other ->
                other !in mine && other.region.left < o.rect.right && other.region.right > o.rect.left &&
                    other.region.top - 12f < o.rect.bottom && other.region.bottom + 12f > o.rect.top
            }
        // Objects inside a block belong to it.
        fun ownerOf(o: DocObjects.PageObject): DocBlock? = (body + running).firstOrNull { b ->
            o.rect.top >= b.region.top - 3f && o.rect.bottom <= b.region.bottom + 3f && (
                o.rect.left >= b.region.left - 2f && o.rect.right <= b.region.right + 2f ||
                    b is TextBlock && o.kind == DocObjects.Kind.PATH && o.rect.left < b.region.right && o.rect.right > b.region.left && across(o, listOf(b))
                )
        }
        for (o in objects) ownerOf(o)?.let { plan.objectOwner[o] = it }
        for ((band, blocks) in bands) {
            val firstDirty = blocks.filter { (it is TextBlock && it.id in plan.dirty) || (it is DocTable && it.id in plan.dirtyTables) }.minByOrNull { it.region.top } ?: continue
            val zoneTop = firstDirty.region.top
            val sorted = blocks.sortedBy { it.region.top }
            // Floor: the bottom margin, or the first thing below the band that is not in it.
            // Text added by a tap, and a running head or foot, stays where it was put: only the page's own foot stops it
            // (F916), and nothing round it moves.
            val apart = blocks.all { it is TextBlock && (it.inPlace || it.kind == BlockKind.HEADER_FOOTER || original != null && extractedBlock(it, original) == null) }
            val below = (page.blocks - blocks.toSet()).filter { it.region.top >= band.bottom - 1f && it.region.left < band.right && it.region.right > band.left }
            val floor = if (apart) height else minOf(pageFloor, (below.minOfOrNull { it.region.top } ?: Float.MAX_VALUE) - 2f)
            // Free objects in the band (not inside a block) below the first change, and what stops the flow.
            val inBand = if (apart) emptyList() else objects.filter { o ->
                plan.objectOwner[o] == null && o.rect.top >= zoneTop - 1f && o.rect.top < floor && o.rect.left < band.right && o.rect.right > band.left
            }
            class Entry(val top: Float, val block: DocBlock? = null, val obj: DocObjects.PageObject? = null, val stop: StopReason? = null)
            val entries = ArrayList<Entry>()
            sorted.filter { it.region.top >= zoneTop - 0.5f }.forEach { entries += Entry(it.region.top, block = it) }
            for (o in inBand) {
                val inside = o.rect.left >= band.left - 2f && o.rect.right <= band.right + 2f || across(o, blocks)
                val reason = when {
                    !inside -> StopReason.DRAWING
                    o.kind == DocObjects.Kind.FORM -> StopReason.NESTED_DRAWING
                    o.kind == DocObjects.Kind.CLIP -> StopReason.CLIP
                    o.kind == DocObjects.Kind.SHADING -> StopReason.DRAWING
                    o.kind == DocObjects.Kind.PATH && !o.thin && o.fill != null -> StopReason.FILLED_BOX
                    else -> null
                }
                entries += Entry(o.rect.top, obj = o, stop = reason)
            }
            if (!apart) for (w in widgets) if (w.rect.top >= zoneTop && w.rect.top < floor && w.rect.left < band.right && w.rect.right > band.left) entries += Entry(w.rect.top, stop = StopReason.FORM_FIELD)
            entries.sortWith(compareBy({ it.top }, { if (it.block != null) 0 else 1 }))

            var d = 0f
            var stopped = false
            val flow = ArrayList<Unit>()
            for ((k, e) in entries.withIndex()) {
                val b = e.block
                if (e.stop != null || (b is TextBlock && b.kind == BlockKind.OCR && b.id !in plan.dirty)) {
                    if (d != 0f && !stopped) {
                        // What is below it stays where it is. That is only worth a note when the text above now runs into it.
                        val foot = flow.maxOfOrNull { it.bottom + it.dy } ?: Float.MAX_VALUE
                        if (d > 0f && foot > e.top - 1f) stops += FlowStop(i, (b ?: firstDirty).id, e.stop ?: StopReason.SCANNED_TEXT)
                        stopped = true
                    }
                    continue
                }
                val dy = if (stopped) 0f else d
                when {
                    e.obj != null -> {
                        if (dy != 0f) flow += Unit(e.obj, e.obj.rect.top, e.obj.rect.bottom, obj = e.obj, dy = dy)
                    }
                    b is DocTable && b.id in plan.dirtyTables -> {
                        val growth = planTable(plan, page, b, if (stopped) 0f else dy, byBlock[b.id].orEmpty(), objects, measure, floor, stops, flow, stopped)
                        if (growth == null) stopped = true else if (!stopped) d += growth
                    }
                    b is TextBlock && (b.id in plan.dirty || (b.kind == BlockKind.SHAPED && dy != 0f)) -> {
                        // Paragraphs the user did not change stay as they are (moved with a rise); the rest are re-laid.
                        val orig = extractedBlock(b, original)
                        val laid = DocLayout.block(b, measure, dy, orig, keeps(b, original))
                        plan.laid[b.id] = laid
                        plan.dirty += b.id
                        plan.shiftOf[b] = dy
                        // The block's runs by the original paragraph they are in: the one with a line nearest their baseline.
                        val origParas = (orig?.paragraphs ?: b.paragraphs).filter { it.baseline.isFinite() }.sortedBy { it.baseline }
                        fun paraAt(y: Float): DocParagraph? = origParas.minByOrNull { p -> linesOf(p).minOf { abs(it.baseline - y) } }
                        val runs = byBlock[b.id].orEmpty()
                        val laidOf = java.util.IdentityHashMap<DocParagraph, DocLayout.Para>()
                        for (o in origParas) laid.paragraphs.firstOrNull { it.paragraph.samePlace(o) }?.let { laidOf[o] = it }
                        // A changed item keeps its own bullet or number, only moved, when it was drawn apart from the words.
                        val ownMarker = java.util.IdentityHashMap<DocLayout.Para, List<Pair<LineRun, Float>>>()
                        for ((o, para) in laidOf) {
                            val mark = if (para.kept || para.marker == null) emptyList() else markerRuns(o, runs.filter { paraAt(it.second) === o })
                            if (mark.isNotEmpty() && para.paragraph.list == o.list && para.paragraph.listMarker == o.listMarker) ownMarker[para] = mark
                        }
                        val markerSpans = ownMarker.values.flatten().map { it.first.span.index }.toSet()
                        for ((r, baseline) in runs) if (paraAt(baseline)?.let { laidOf[it]?.kept } != true && r.span.index !in markerSpans) plan.cut += r.span.index
                        if (orig == null) plan.cut += b.sourceSpans
                        for (para in laid.paragraphs) {
                            if (para.kept) {
                                runs.filter { r -> paraAt(r.second)?.let { laidOf[it] === para } == true }.groupBy { it.second }.toSortedMap().forEach { (_, rs) ->
                                    flow += Unit(b, rs.minOf { it.first.top }, rs.maxOf { it.first.bottom }, runs = rs, dy = para.shift)
                                }
                                continue
                            }
                            val mark = ownMarker[para]
                            val drawn = if (mark == null) para else para.copy(marker = null)
                            for (line in drawn.lines) flow += Unit(b, line.top, line.bottom, laid = line, para = drawn)
                            if (mark != null) {
                                // As high as the line it is on, and after it, so the two always go to the same page.
                                val line = para.lines.first()
                                val shift = line.baseline - para.paragraph.baseline
                                flow += Unit(b, line.top - shift, line.bottom - shift, runs = mark, dy = shift)
                            }
                        }
                        // Things drawn inside the block: underlines of re-laid words go with them; the rest move with the
                        // line they are on, a rule with its heading, anything else with the paragraph nearest to it.
                        for (o in objects.filter { plan.objectOwner[it] === b }) {
                            if (underlines(o, origParas.filter { laidOf[it]?.kept != true }) || dotOf(o, origParas)?.let { it !in laidOf } == true) { plan.objectRemoves += o; continue }
                            val shift = objectShift(o, origParas, laidOf) ?: (dy + laid.delta)
                            if (shift != 0f) flow += Unit(o, o.rect.top, o.rect.bottom, obj = o, dy = shift)
                        }
                        if (!stopped && b.dirty) {
                            d += if (laid.paragraphs.isEmpty() || b.paragraphs.all { it.text.isBlank() }) {
                                val next = entries.drop(k + 1).firstOrNull { it.block != null }
                                -((next?.top ?: b.region.bottom) - b.region.top)
                            } else laid.delta
                        }
                    }
                    b != null -> {
                        plan.shiftOf[b] = dy
                        if (dy == 0f) continue
                        val runs = byBlock[b.id].orEmpty()
                        if (b is DocTable) flow += Unit(b, b.region.top, b.region.bottom, runs = runs, dy = dy)
                        else runs.groupBy { it.second }.toSortedMap().forEach { (_, rs) ->
                            flow += Unit(b, rs.minOf { it.first.top }, rs.maxOf { it.first.bottom }, runs = rs, dy = dy)
                        }
                        objects.filter { plan.objectOwner[it] === b }.forEach { flow += Unit(it, it.rect.top, it.rect.bottom, obj = it, dy = dy) }
                    }
                }
            }
            // Overflow: what would pass the floor goes to continuation pages, in order.
            flow.sortBy { it.top + it.dy }
            val parts = flow.map { u -> FlowPart(u.top + u.dy, u.bottom + u.dy, u.laid != null || u.dy > 0f) }
            val jumps = pageJumps(parts, floor, pageTop)
            if (jumps.isNotEmpty()) {
                for ((u, part) in flow.zip(parts)) {
                    val jump = jumps.lastOrNull { part.top >= it.from } ?: continue
                    u.cont = jump.sheet
                    u.dy += jump.offset
                    plan.contOf[u.owner] = jump.sheet to u.dy
                }
                plan.continuations = maxOf(plan.continuations, jumps.size)
                for (b in blocks) { plan.jumps[b.id] = jumps; if (b is DocTable) for (c in b.cellBlocks) plan.jumps[c.id] = jumps }
            }
            // What stays moves in place; what goes is cut and drawn again there.
            for (u in flow) {
                val obj = u.obj
                if (obj != null) {
                    if (u.cont >= 0) plan.objectRemoves += obj else plan.objectMoves[obj] = u.dy
                    continue
                }
                if (u.laid != null) continue
                if (u.cont >= 0) {
                    u.runs.forEach { (r, _) -> plan.cut += r.span.index }
                } else u.runs.forEach { (r, _) -> plan.shifts[r.span.index] = u.dy }
            }
            plan.units += flow.filter { it.laid != null || it.cont >= 0 }
        }
        // A span cut for one block but holding words of another that stays: those words are drawn again where they are.
        val covered = plan.units.flatMap { u -> u.runs.map { it.first } }.toSet()
        for (b in body + page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER }) {
            if (b.id in plan.dirty) continue
            for ((r, baseline) in byBlock[b.id].orEmpty()) {
                if (r.span.index !in plan.cut || r in covered || r in plan.cellWords) continue
                plan.units += Unit(b, r.top, r.bottom, runs = listOf(r to baseline), dy = plan.runShift[r] ?: plan.shiftOf[b] ?: 0f)
            }
        }
        // Every style drawn later is chosen now, while the page still holds its fonts.
        for (u in plan.units) {
            for ((r, _) in u.runs) rich.measure(i).width(r.text, styleOf(r.span))
            u.laid?.pieces?.forEach { measure.width(it.text, it.style) }
            u.para?.marker?.let { measure.width(it.text, it.style) }
        }
        for (b in page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER }) for ((r, _) in byBlock[b.id].orEmpty()) rich.measure(i).width(r.text, styleOf(r.span))
        plan.cut.forEach { s -> spans.getOrNull(s)?.let { cutTexts += it.text } }
        return plan
    }

    /**
     * Which picture of [page]'s model each of [objects] is, by its box: the numbers no longer agree once a picture is
     * taken off. Both are in drawing order, so pictures in one and the same box are told apart too.
     */
    private fun picturesOf(page: DocPage, objects: List<DocObjects.PageObject>): Map<DocObjects.PageObject, Int> {
        val left = objects.filter { it.kind == DocObjects.Kind.IMAGE }.toMutableList()
        fun near(a: DocRect, b: DocRect) =
            abs(a.left - b.left) <= 0.6f && abs(a.top - b.top) <= 0.6f && abs(a.right - b.right) <= 0.6f && abs(a.bottom - b.bottom) <= 0.6f
        val out = HashMap<DocObjects.PageObject, Int>()
        for (p in page.images) {
            if (p.deleted || p.id < 0) continue
            val o = left.firstOrNull { near(it.rect, p.rect) } ?: continue
            left -= o
            out[o] = p.id
        }
        return out
    }

    /** Where [p]'s lines are on the page (one line at its baseline when only that is known). */
    private fun linesOf(p: DocParagraph): List<LinePlace> = p.places.ifEmpty { listOf(LinePlace(0, p.region.left, p.region.right, p.baseline)) }

    /**
     * The runs of [runs] (those of list item [p]) that draw its marker and nothing else: none when the marker is in one
     * piece of text with the item's words, which is then cut and written again as a whole.
     */
    private fun markerRuns(p: DocParagraph, runs: List<Pair<LineRun, Float>>): List<Pair<LineRun, Float>> {
        val words = p.places.firstOrNull()?.left ?: return emptyList()
        if (p.listMarker.isEmpty()) return emptyList()
        val mark = runs.filter { (r, _) -> r.right <= words + 0.5f && abs(r.baseline - p.baseline) <= 0.6f * DocLayout.firstSize(p) }
        val spans = mark.map { it.first.span.index }.toSet()
        val alone = runs.none { (r, _) -> r.span.index in spans && mark.none { it.first === r } }
        return if (alone && mark.sortedBy { it.first.left }.joinToString("") { it.first.text.trim() } == p.listMarker) mark else emptyList()
    }

    /** The list item of [paragraphs] whose bullet [o] is, when it is one drawn as a shape: a small filled mark just before the item's words. */
    private fun dotOf(o: DocObjects.PageObject, paragraphs: List<DocParagraph>): DocParagraph? {
        if (o.kind != DocObjects.Kind.PATH || o.rect.width > 9f || o.rect.height > 9f) return null
        return paragraphs.firstOrNull { p ->
            val line = p.places.firstOrNull() ?: return@firstOrNull false
            val size = DocLayout.firstSize(p)
            o.rect.right <= line.left + 0.5f && o.rect.left > line.left - 3f * size && o.rect.centreY < line.baseline + 0.1f * size && o.rect.centreY > line.baseline - size
        }
    }

    /** True when [o] is a line under or through words of one of [paragraphs] (their underline, drawn again with them), not a rule of the page. */
    private fun underlines(o: DocObjects.PageObject, paragraphs: List<DocParagraph>): Boolean {
        if (!o.thin || o.rect.width < o.rect.height) return false
        return paragraphs.any { p ->
            val size = DocLayout.firstSize(p)
            val decorated = p.runs.any { it.style.underline || it.style.strike }
            linesOf(p).any { l ->
                o.rect.centreY >= l.baseline - 0.5f * size && o.rect.centreY <= l.baseline + 0.4f * size &&
                    o.rect.left >= l.left - size && o.rect.right <= l.right + size && (decorated || o.rect.width < (l.right - l.left) * 0.98f)
            }
        }
    }

    /**
     * How far [o], drawn among [paragraphs] (as extracted, top first), moves with them: with the line it is on; else with
     * the heading above it, or whichever neighbour is nearer. [laidOf] has the paragraphs still there; null when none is.
     */
    private fun objectShift(o: DocObjects.PageObject, paragraphs: List<DocParagraph>, laidOf: Map<DocParagraph, DocLayout.Para>): Float? {
        fun first(p: DocParagraph) = laidOf[p]?.let { it.firstBaseline - p.baseline }
        fun last(p: DocParagraph) = laidOf[p]?.let { it.lastBaseline - (p.lastBaseline.takeIf { b -> b.isFinite() } ?: p.baseline) }
        val y = o.rect.centreY
        val on = paragraphs.filter { p -> val s = DocLayout.firstSize(p); linesOf(p).any { y >= it.baseline - s && y <= it.baseline + 0.25f * s } }
            .minByOrNull { p -> linesOf(p).minOf { abs(it.baseline - 0.35f * DocLayout.firstSize(p) - y) } }
        on?.let(::first)?.let { return it }
        val above = paragraphs.lastOrNull { it.lastBaseline <= y }
        val below = paragraphs.firstOrNull { it.baseline > y }
        val up = above?.let(::last)
        val down = below?.let(::first)
        if (up != null && down != null) {
            val toAbove = o.rect.top - above.lastBaseline - 0.25f * DocLayout.firstSize(above)
            val toBelow = below.baseline - 0.8f * DocLayout.firstSize(below) - o.rect.bottom
            return if (above.headingLevel > 0 || toAbove <= toBelow) up else down
        }
        return up ?: down ?: paragraphs.firstOrNull { it.baseline > y && it in laidOf }?.let(::first) ?: paragraphs.lastOrNull { it.baseline <= y && it in laidOf }?.let(::last)
    }

    /**
     * A table with a changed cell (R7): cells that grew make their row taller; each row, its rules and shading and the
     * cells' words move down by the rows above them that grew, and everything below the table moves down by the total
     * (the caller adds it to the flow). The table's drawn rules and fills are taken out of the content and drawn again at
     * their new places. Returns how far the table grew, or null when it would run past the page bottom: then its rows keep
     * their height, the table does not move and the flow below stops ([StopReason.TABLE_OVERFLOW]). A table with a curved
     * or slanted drawing across its cells keeps its rows' heights too ([StopReason.TABLE_SHAPE]) and moves as a whole.
     * Either way the changed cells are cut and written again, so words taken out of a cell never stay in the file.
     */
    private fun planTable(
        plan: PagePlan, page: DocPage, t: DocTable, dyIn: Float, runs: List<Pair<LineRun, Float>>, objects: List<DocObjects.PageObject>,
        measure: DocLayout.TextShaper, floor: Float, stops: MutableList<FlowStop>, flow: MutableList<Unit>, frozen: Boolean
    ): Float? {
        val rows = t.rows
        // A table without rules has no line under a row to keep clear of: a row is as tall as its lowest line of words.
        val pad = if (t.ruled) DocTables.CELL_PAD else 0f
        // Only paths that are positively rules or shading are taken out and redrawn. Any other drawing in a cell is kept
        // and moves with its row; a curve or slanted line that is not inside one cell (rules mixed with other drawing in
        // one path) cannot be told apart, so the table's rows keep their heights and its drawings move as they are.
        val mineAll = objects.filter { plan.objectOwner[it] === t }
        fun inOneCell(r: DocRect) = t.cells.any { c ->
            r.left >= t.colEdges[c.col] && r.right <= t.colEdges[c.col + c.colSpan] && r.top >= t.rowEdges[c.row] && r.bottom <= t.rowEdges[c.row + c.rowSpan]
        }
        val rigid = mineAll.any { it.kind == DocObjects.Kind.PATH && !it.simple && !inOneCell(it.rect) }
        fun cellRect(c: DocCell) = DocRect(t.colEdges[c.col], t.rowEdges[c.row], t.colEdges[c.col + c.colSpan], t.rowEdges[c.row + c.rowSpan])
        val blockOf = t.cellBlocks.associateBy { it.id }
        val grow = FloatArray(rows)
        // Without rules: the last baseline each row has now (its cells' as they were found), which a changed cell may reach.
        val rowLast = if (t.ruled) null else FloatArray(rows) { r ->
            t.cells.filter { it.row == r }.mapNotNull { c -> blockOf[c.blockId]?.lastBaseline?.takeIf { it.isFinite() } }.maxOrNull() ?: Float.NaN
        }
        val needs = t.cells.mapNotNull { c ->
            val b = blockOf[c.blockId]?.takeIf { it.dirty } ?: return@mapNotNull null
            val laid = DocLayout.block(b, measure, 0f) { false }
            val need = when {
                b.paragraphs.all { it.text.isBlank() } || laid.lines.isEmpty() -> 0f
                rowLast != null && rowLast[c.row].isFinite() -> t.rowEdges[c.row + 1] - t.rowEdges[c.row] + (laid.lines.maxOf { it.baseline } - rowLast[c.row])
                else -> laid.bottom + pad - t.rowEdges[c.row]
            }
            c to need
        }.sortedBy { it.first.row + it.first.rowSpan }
        for ((c, need) in needs) {
            val last = c.row + c.rowSpan - 1
            val have = (c.row..last).sumOf { (t.rowEdges[it + 1] - t.rowEdges[it] + grow[it]).toDouble() }.toFloat()
            if (need > have + 0.01f) grow[last] += need - have
        }
        var total = grow.sum()
        var dy = dyIn
        var overflowed = false
        if (rigid && total > 0f) {
            stops += FlowStop(page.index, t.id, StopReason.TABLE_SHAPE)
            grow.fill(0f); total = 0f
        }
        if ((frozen && total > 0f) || (t.region.bottom + dy + total > floor + 0.5f && (total > 0f || dy > 0f))) {
            stops += FlowStop(page.index, t.id, StopReason.TABLE_OVERFLOW)
            grow.fill(0f); total = 0f; dy = 0f; overflowed = true
        }
        val cum = FloatArray(rows + 1)
        for (r in 0 until rows) cum[r + 1] = cum[r] + grow[r]
        fun move(y: Float): Float = when {
            y <= t.rowEdges.first() -> y + dy
            y >= t.rowEdges.last() -> y + dy + total
            else -> {
                val k = (0 until rows).first { y < t.rowEdges[it + 1] }
                val h = (t.rowEdges[k + 1] - t.rowEdges[k]).coerceAtLeast(0.01f)
                y + dy + cum[k] + grow[k] * (y - t.rowEdges[k]) / h
            }
        }
        plan.tableMove[t.id] = ::move
        plan.shiftOf[t] = dy
        fun rowDy(row: Int) = dy + cum[row]
        // The words: a changed cell is laid again in its (wider or taller) room, the others move with their row.
        val dirtyCells = ArrayList<DocRect>()
        fun cellOfRun(run: LineRun): DocCell? {
            val cx = (run.left + run.right) / 2f; val cy = (run.top + run.bottom) / 2f
            return t.cells.firstOrNull { c -> cellRect(c).contains(cx, cy, 0.5f) }
                ?: t.cells.minByOrNull { c -> val r = cellRect(c); abs(r.centreX - cx) + abs(r.centreY - cy) }
        }
        val byCell = runs.groupBy { cellOfRun(it.first) }
        for (c in t.cells) {
            val b = blockOf[c.blockId]
            if (b != null && b.dirty) {
                dirtyCells += cellRect(c)
                val laid = DocLayout.block(b, measure, rowDy(c.row)) { false }
                plan.laid[b.id] = laid
                plan.dirty += b.id
                plan.shiftOf[b] = rowDy(c.row)
                for ((r, _) in byCell[c].orEmpty()) { plan.cut += r.span.index; plan.cellWords += r }
                for (para in laid.paragraphs) for (line in para.lines) flow += Unit(b, line.top, line.bottom, laid = line, para = para)
            } else {
                val shift = rowDy(c.row)
                val cellRuns = byCell[c].orEmpty()
                for ((r, _) in cellRuns) plan.runShift[r] = shift
                if (shift != 0f) cellRuns.groupBy { it.second }.toSortedMap().forEach { (_, rs) ->
                    flow += Unit(t, rs.minOf { it.first.top }, rs.maxOf { it.first.bottom }, runs = rs, dy = shift)
                }
            }
        }
        // The drawn things: rules and shading out of the content and drawn again; pictures move with their row.
        val mine = mineAll
        val paths = mine.filter { it.kind == DocObjects.Kind.PATH && it.simple }
        if (!rigid && paths.isNotEmpty() && (total != 0f || dy != 0f)) {
            plan.objectRemoves += paths
            val region = DocRect(t.region.left - 2f, t.region.top - 2f, t.region.right + 2f, t.region.bottom + 2f)
            fun inside(r: DocRect) = r.left >= region.left && r.right <= region.right && r.top >= region.top && r.bottom <= region.bottom
            for (f in page.fixed.filterIsInstance<FixedItem.Fill>().filter { inside(it.rect) }) {
                plan.redraw += DocRect(f.rect.left, move(f.rect.top), f.rect.right, move(f.rect.bottom)) to f.colour
            }
            for (f in page.fixed.filterIsInstance<FixedItem.Rule>().filter { inside(it.rect) }) {
                // An underline inside a changed cell goes with the words it was under.
                val inner = f.horizontal && dirtyCells.any { c -> f.rect.left > c.left + 2f && f.rect.right < c.right - 2f && f.rect.top > c.top + 2f && f.rect.bottom < c.bottom - 2f }
                if (inner) continue
                val r = f.rect
                plan.redraw += if (f.horizontal) {
                    val c = move(r.centreY)
                    DocRect(r.left, c - r.height / 2f, r.right, c + r.height / 2f) to f.colour
                } else DocRect(r.left, move(r.top), r.right, move(r.bottom)) to f.colour
            }
        }
        for (o in mine) {
            if (o.kind != DocObjects.Kind.IMAGE && !(o.kind == DocObjects.Kind.PATH && (rigid || !o.simple))) continue
            val row = (0 until rows).lastOrNull { t.rowEdges[it] <= o.rect.centreY }?.coerceAtLeast(0) ?: 0
            val shift = dy + cum[row]
            if (shift != 0f) flow += Unit(o, o.rect.top, o.rect.bottom, obj = o, dy = shift)
        }
        return if (overflowed) null else total
    }

    private fun styleOf(span: PdfTextEditor.Span) = RunStyle(
        fontRef = span.fontName, family = PdfTextEditor.familyOfName(span.fontName), size = span.fontSize,
        bold = span.bold, italic = span.italic, colour = span.colour and 0xFFFFFF
    )

    /** A run of a line as it is, drawn again at its place [dy] lower on page [page] in its own font (from [fontsFrom]). */
    private fun runEdit(run: LineRun, baseline: Float, page: Int, fontsFrom: Int, dy: Float = 0f): Edit {
        val s = run.span
        return Edit(
            page, PdfTextEditor.NEW, run.text, bold = s.bold, italic = s.italic, size = s.fontSize, colour = s.colour and 0xFFFFFF,
            x = run.left, y = baseline + dy, runs = listOf(StyledRange(0, run.text.length, styleOf(s))),
            letterSpacing = s.charSpacing, wordSpacing = s.wordSpacing, scaling = s.horizontalScaling, fontsFrom = fontsFrom
        )
    }

    /** The edits that draw [u] on page [page] (fonts from [fontsFrom]), [dy] below where it was laid or found. */
    private fun drawEdits(u: Unit, page: Int, fontsFrom: Int, dy: Float, rich: PdfTextEditor.RichFonts): List<Edit> {
        val line = u.laid
        if (line == null) return u.runs.map { (r, _) -> runEdit(r, r.baseline, page, fontsFrom, dy) }
        val out = ArrayList<Edit>()
        val para = u.para!!
        val marker = para.marker
        if (marker != null && line === para.lines.first()) out += Edit(
            page, PdfTextEditor.NEW, marker.text, bold = marker.style.bold, italic = marker.style.italic, size = marker.style.size,
            colour = marker.style.colour, x = marker.x, y = line.baseline + dy, runs = listOf(StyledRange(0, marker.text.length, marker.style)), fontsFrom = fontsFrom
        )
        val text = line.text
        if (text.isBlank()) return out
        val first = line.pieces.first().style
        if (line.pieces.any { rich.shaped(fontsFrom, it.style, it.text) }) {
            // Indian scripts: drawn as shapes with their text invisible over them, marked so they stay editable (M1).
            fun shapes(words: String, style: RunStyle, x: Float) = Edit(
                page, PdfTextEditor.NEW, words, family = if (style.family == PdfTextEditor.Family.ORIGINAL) PdfTextEditor.Family.SANS else style.family,
                bold = style.bold, italic = style.italic, size = style.size, colour = style.colour, x = x, y = line.baseline + dy,
                underline = style.underline, strike = style.strike, highlight = style.highlight, lineSpacing = para.paragraph.lineSpacing
            )
            // Shapes are drawn in one style: a line in several is drawn a piece at a time, each in its own (F918).
            if (line.pieces.all { it.style.copy(fontRef = "") == first.copy(fontRef = "") }) out += shapes(text, first, line.left)
            else for (p in line.pieces) when {
                p.text.isBlank() -> kotlin.Unit
                rich.shaped(fontsFrom, p.style, p.text) -> out += shapes(p.text, p.style, p.x)
                else -> out += Edit(
                    page, PdfTextEditor.NEW, p.text, bold = p.style.bold, italic = p.style.italic, size = p.style.size, colour = p.style.colour,
                    x = p.x, y = line.baseline + dy, runs = listOf(StyledRange(0, p.text.length, p.style)), fontsFrom = fontsFrom
                )
            }
            return out
        }
        // The words between two tabs are one edit, each where the layout put it.
        val groups = ArrayList<MutableList<DocLayout.Piece>>().apply { add(ArrayList()) }
        for (p in line.pieces) if (p.text == "\t") groups += ArrayList<DocLayout.Piece>() else groups.last() += p
        for (group in groups) {
            if (group.all { it.text.isBlank() }) continue
            val style = group.first().style
            var at = 0
            val ranges = group.map { p -> StyledRange(at, at + p.text.length, p.style).also { at += p.text.length } }
            out += Edit(
                page, PdfTextEditor.NEW, group.joinToString("") { it.text }, bold = style.bold, italic = style.italic, size = line.size, colour = style.colour,
                x = group.first().x, y = line.baseline + dy, runs = ranges, wordSpacing = line.wordSpacing, fontsFrom = fontsFrom
            )
        }
        return out
    }

    // ---- links and notes ---------------------------------------------------------------------------------------

    private fun displayRect(page: PDPage, r: PDRectangle): DocRect {
        val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360
        fun point(x: Float, y: Float): Pair<Float, Float> {
            val rx = x - box.lowerLeftX
            val ry = y - box.lowerLeftY
            return when (rotation) {
                90 -> ry to rx
                180 -> (box.width - rx) to ry
                270 -> (box.height - ry) to (box.width - rx)
                else -> rx to (box.height - ry)
            }
        }
        val (ax, ay) = point(r.lowerLeftX, r.lowerLeftY)
        val (bx, by) = point(r.upperRightX, r.upperRightY)
        return DocRect(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by))
    }

    private fun pageRect(page: PDPage, d: DocRect): PDRectangle {
        val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360
        fun point(dx: Float, dy: Float): Pair<Float, Float> {
            val (rx, ry) = when (rotation) {
                90 -> dy to dx
                180 -> (box.width - dx) to dy
                270 -> (box.width - dy) to (box.height - dx)
                else -> dx to (box.height - dy)
            }
            return (box.lowerLeftX + rx) to (box.lowerLeftY + ry)
        }
        val (ax, ay) = point(d.left, d.top)
        val (bx, by) = point(d.right, d.bottom)
        return PDRectangle(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx) - minOf(ax, bx), maxOf(ay, by) - minOf(ay, by))
    }

    /** Moves, keeps or drops the annotations of [plan]'s page. Returns links kept, links dropped, notes dropped. */
    private fun annotations(doc: PDDocument, plan: PagePlan, made: List<PDPage>): IntArray {
        val page = plan.source ?: return intArrayOf(0, 0, 0)
        val annots = runCatching { page.annotations }.getOrNull() ?: return intArrayOf(0, 0, 0)
        val keep = ArrayList<PDAnnotation>()
        val moved = HashMap<Int, MutableList<PDAnnotation>>()
        var kept = 0; var dropped = 0; var notes = 0
        val gone = ArrayList<PDAnnotation>()
        val blocks = plan.page.blocks
        for (a in annots) {
            val r = a.rectangle
            if (r == null || a is PDAnnotationWidget) { keep += a; continue }
            val rect = displayRect(page, r)
            var owner = blocks.firstOrNull { it.region.contains(rect.centreX, rect.centreY, 1.5f) }
            if (owner == null) { keep += a; continue }
            // In a table: a changed cell's link follows its words; any other moves with its row (R7).
            var tableDy: Float? = null
            if (owner is DocTable && owner.id in plan.dirtyTables) {
                val cell = owner.cells.firstOrNull { c -> rect.centreX in owner.colEdges[c.col]..owner.colEdges[c.col + c.colSpan] && rect.centreY in owner.rowEdges[c.row]..owner.rowEdges[c.row + c.rowSpan] }
                val cellBlock = owner.cellBlocks.firstOrNull { it.id == cell?.blockId }
                if (cellBlock != null && cellBlock.id in plan.dirty) owner = cellBlock
                else plan.tableMove[owner.id]?.let { move -> tableDy = move(rect.centreY) - rect.centreY }
            }
            val laid = plan.laid[owner.id]
            val keptPara = laid?.paragraphs?.firstOrNull { it.kept && it.paragraph.region.contains(rect.centreX, rect.centreY, 1.5f) }
            if (keptPara != null) {
                // In a paragraph left as it was: moves with it, to a continuation page too.
                val u = plan.units.firstOrNull { u ->
                    u.owner === owner && u.cont >= 0 && u.runs.any { (r, _) -> rect.centreX in r.left - 1f..r.right + 1f && rect.centreY in r.top - 1f..r.bottom + 1f }
                }
                if (u != null && u.cont < made.size) {
                    a.rectangle = pageRect(made[u.cont], DocRect(rect.left, rect.top + u.dy, rect.right, rect.bottom + u.dy))
                    a.cosObject.removeItem(COSName.getPDFName("QuadPoints"))
                    moved.getOrPut(u.cont) { ArrayList() } += a
                } else {
                    if (keptPara.shift != 0f) {
                        a.rectangle = pageRect(page, DocRect(rect.left, rect.top + keptPara.shift, rect.right, rect.bottom + keptPara.shift))
                        shiftQuads(page, a, keptPara.shift)
                    }
                    keep += a
                }
                if (a is PDAnnotationLink) kept++
                continue
            }
            if (owner.id in plan.dirty && laid != null && owner is TextBlock && owner.dirty) {
                if (a !is PDAnnotationLink) { notes++; gone += a; continue }
                val uri = (a.action as? PDActionURI)?.uri
                val hit = plan.units.filter { it.owner === owner && it.laid != null }.firstNotNullOfOrNull { u ->
                    val pieces = u.laid!!.pieces.filter { uri != null && it.link == uri }
                    if (pieces.isEmpty()) null else u to DocRect(pieces.minOf { it.x }, u.laid.top + u.dy, pieces.maxOf { it.right }, u.laid.bottom + u.dy)
                }
                if (hit == null) { dropped++; gone += a; continue }
                val (u, box) = hit
                a.cosObject.removeItem(COSName.getPDFName("QuadPoints"))
                if (u.cont >= 0 && u.cont < made.size) {
                    a.rectangle = pageRect(made[u.cont], box)
                    moved.getOrPut(u.cont) { ArrayList() } += a
                } else { a.rectangle = pageRect(page, box); keep += a }
                kept++
                continue
            }
            val cont = plan.contOf[owner]
            val dy = cont?.second ?: tableDy ?: plan.shiftOf[owner] ?: 0f
            if (cont != null && cont.first < made.size) {
                a.rectangle = pageRect(made[cont.first], DocRect(rect.left, rect.top + dy, rect.right, rect.bottom + dy))
                a.cosObject.removeItem(COSName.getPDFName("QuadPoints"))
                moved.getOrPut(cont.first) { ArrayList() } += a
            } else {
                if (dy != 0f) {
                    a.rectangle = pageRect(page, DocRect(rect.left, rect.top + dy, rect.right, rect.bottom + dy))
                    shiftQuads(page, a, dy)
                }
                keep += a
            }
            if (a is PDAnnotationLink) kept++
        }
        if (gone.isNotEmpty()) {
            // A note or link taken off goes with its pop-up and replies, and is emptied: nothing of it stays in the file
            // behind another reference to it (a pop-up's /Parent, a reply's /IRT, the structure tree's /OBJR).
            val dead = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
            gone.forEach { dead += it.cosObject }
            val irt = COSName.getPDFName("IRT")
            fun orphan(a: PDAnnotation): Boolean {
                val d = a.cosObject
                if (a is PDAnnotationWidget) return false
                val to = d.getDictionaryObject(irt) ?: d.getDictionaryObject(COSName.PARENT).takeIf { d.getNameAsString(COSName.SUBTYPE) == "Popup" }
                return to != null && to in dead
            }
            val lists = listOf<MutableList<PDAnnotation>>(keep) + moved.values
            var more = true
            while (more) {
                more = false
                for (list in lists) {
                    val it = list.iterator()
                    while (it.hasNext()) { val a = it.next(); if (orphan(a)) { dead += a.cosObject; it.remove(); notes++; more = true } }
                }
            }
            for (d in dead) (d as com.tom_roush.pdfbox.cos.COSDictionary).let { dict -> dict.keySet().toList().forEach(dict::removeItem) }
        }
        page.annotations = keep
        for ((k, list) in moved) {
            val target = made[k]
            list.forEach { it.page = target }
            target.annotations = target.annotations + list
        }
        return intArrayOf(kept, dropped, notes)
    }

    private fun shiftQuads(page: PDPage, a: PDAnnotation, dy: Float) {
        val quads = a.cosObject.getDictionaryObject(COSName.getPDFName("QuadPoints")) as? COSArray ?: return
        val rotation = ((page.rotation % 360) + 360) % 360
        if (rotation != 0) { a.cosObject.removeItem(COSName.getPDFName("QuadPoints")); return }
        for (k in 1 until quads.size() step 2) {
            val v = (quads.getObject(k) as? com.tom_roush.pdfbox.cos.COSNumber)?.floatValue() ?: continue
            quads.set(k, COSFloat(v - dy))
        }
    }
}
