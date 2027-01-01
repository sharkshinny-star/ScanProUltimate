package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.DocxExporter
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/**
 * PDF to Word on the document model: real paragraphs (not a line each, not text boxes) with their fonts, sizes, weights,
 * colours, underlines, alignment, indents and spacing; headings as Word headings; bullets and numbers as Word lists;
 * tables as Word tables with merged cells; images inline where they stood; hyperlinks; the running header and footer
 * in Word's header and footer (page numbers as fields); a page break between PDF pages, each page's size and margins
 * from the PDF. Columns flow into one column in reading order. Hand-written WordprocessingML, as [DocxExporter].
 */
internal object DocxWriter {
    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    private class Media(val id: String, val name: String, val data: ByteArray, val mime: String)

    private class Ctx {
        val media = ArrayList<Media>()
        val links = LinkedHashMap<String, String>() // uri → rId
        var nextRel = 10
        var drawingId = 1
        /** Numbered lists: abstractNum id → (format, text, start). */
        val numbered = ArrayList<Triple<String, String, Int>>()
        fun rel(): String = "rId${nextRel++}"
        fun link(uri: String) = links.getOrPut(uri) { rel() }
    }

    fun write(model: DocModel, output: OutputStream) {
        val ctx = Ctx()
        val document = documentXml(model, ctx)
        val firstWithRunning = model.pages.firstOrNull { p -> p.textBlocks.any { it.kind == BlockKind.HEADER_FOOTER } }
        val header = firstWithRunning?.textBlocks?.firstOrNull { it.kind == BlockKind.HEADER_FOOTER && it.atTop }
        val footer = firstWithRunning?.textBlocks?.firstOrNull { it.kind == BlockKind.HEADER_FOOTER && !it.atTop }
        val headerXml = header?.let { part("hdr", it, ctx) }
        val footerXml = footer?.let { part("ftr", it, ctx) }
        val body = document.replace(SECT_MARK, sectionRefs(headerXml != null, footerXml != null))
        ZipOutputStream(output).use { zip ->
            zip.part("[Content_Types].xml", contentTypes(ctx, headerXml != null, footerXml != null))
            zip.part("_rels/.rels", ROOT_RELS)
            zip.part("word/_rels/document.xml.rels", documentRels(ctx, headerXml != null, footerXml != null))
            zip.part("word/styles.xml", STYLES)
            zip.part("word/numbering.xml", numberingXml(ctx))
            zip.part("word/settings.xml", SETTINGS)
            zip.part("word/document.xml", body)
            headerXml?.let { zip.part("word/header1.xml", it) }
            footerXml?.let { zip.part("word/footer1.xml", it) }
            ctx.media.forEach { m -> zip.putNextEntry(ZipEntry("word/media/${m.name}")); zip.write(m.data); zip.closeEntry() }
        }
    }

    private const val SECT_MARK = "<!--SECT-->"

    private fun sectionRefs(header: Boolean, footer: Boolean) =
        (if (header) """<w:headerReference w:type="default" r:id="rId3"/>""" else "") + (if (footer) """<w:footerReference w:type="default" r:id="rId4"/>""" else "")

    // ---- Body ----

    private fun twips(pt: Float) = (pt * 20f).roundToInt()

    private fun documentXml(model: DocModel, ctx: Ctx): String = buildString {
        append(XML_PROLOG)
        append("""<w:document xmlns:w="$W" xmlns:r="$R" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
        append("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><w:body>""")
        val pages = model.pages.ifEmpty { listOf(DocPage.empty(0, 595f, 842f)) }
        val bodySize = model.pages.flatMap { p -> p.textBlocks.flatMap { b -> b.paragraphs.flatMap { it.runs } } }
            .groupBy { it.style.size }.maxByOrNull { (_, rs) -> rs.sumOf { it.text.length } }?.key ?: 11f
        pages.forEachIndexed { index, page ->
            val content = StringBuilder()
            pageContent(page, ctx, content, bodySize)
            if (content.isEmpty()) content.append("<w:p/>")
            val last = index == pages.lastIndex
            if (!last) {
                // The page's section ends in its last paragraph: next page, its own size and margins.
                append(content)
                append("""<w:p><w:pPr>""").append(sectPr(page, nextPage = true)).append("</w:pPr></w:p>")
            } else {
                append(content)
                append(sectPr(page, nextPage = false))
            }
        }
        append("</w:body></w:document>")
    }

    private fun sectPr(page: DocPage, nextPage: Boolean): String {
        val body = page.blocks.filterNot { it is TextBlock && it.kind == BlockKind.HEADER_FOOTER }.map { it.region } +
            page.fixed.filterIsInstance<FixedItem.Image>().filter { !isBackdrop(page, it) }.map { it.rect }
        val clamp = { v: Float -> v.coerceIn(18f, 144f) }
        val left = clamp(body.minOfOrNull { it.left } ?: 72f)
        val right = clamp(page.width - (body.maxOfOrNull { it.right } ?: (page.width - 72f)))
        val top = clamp(body.minOfOrNull { it.top } ?: 72f)
        val bottom = clamp(page.height - (body.maxOfOrNull { it.bottom } ?: (page.height - 72f)))
        val header = page.textBlocks.firstOrNull { it.kind == BlockKind.HEADER_FOOTER && it.atTop }?.region?.top?.coerceIn(9f, top) ?: (top / 2f)
        val footer = page.textBlocks.firstOrNull { it.kind == BlockKind.HEADER_FOOTER && !it.atTop }?.region?.let { page.height - it.bottom }?.coerceIn(9f, bottom) ?: (bottom / 2f)
        val orient = if (page.width > page.height) """ w:orient="landscape"""" else ""
        return """<w:sectPr>$SECT_MARK""" + (if (nextPage) """<w:type w:val="nextPage"/>""" else "") +
            """<w:pgSz w:w="${twips(page.width)}" w:h="${twips(page.height)}"$orient/>""" +
            """<w:pgMar w:top="${twips(top)}" w:right="${twips(right)}" w:bottom="${twips(bottom)}" w:left="${twips(left)}" w:header="${twips(header)}" w:footer="${twips(footer)}" w:gutter="0"/></w:sectPr>"""
    }

    /** A scan's page-sized picture under its OCR text: the text is the content, the picture is left out. */
    private fun isBackdrop(page: DocPage, image: FixedItem.Image) =
        page.hasText && image.rect.width * image.rect.height >= page.width * page.height * 0.6f

    private fun pageContent(page: DocPage, ctx: Ctx, out: StringBuilder, bodySize: Float) {
        val images = page.fixed.filterIsInstance<FixedItem.Image>().filter { it.data != null && !isBackdrop(page, it) }.sortedBy { it.rect.top }.toMutableList()
        val left = (page.blocks.map { it.region.left } + images.map { it.rect.left }).minOrNull() ?: 72f
        val blocks = page.blocks.filterNot { it is TextBlock && it.kind == BlockKind.HEADER_FOOTER }
        var listInstance: Int? = null
        var lastNumberedKey: String? = null
        for (block in blocks) {
            // Images that stand above this block (and across from it) come first, in their place.
            val due = images.filter { it.rect.top <= block.region.top && it.rect.left < block.region.right && it.rect.right > block.region.left - 1f }
            due.forEach { image(page, it, ctx, out); images.remove(it) }
            when (block) {
                is TextBlock -> for (p in block.paragraphs) {
                    var numId: Int? = null
                    if (p.list == ListStyle.NUMBER) {
                        val (fmt, text, start) = numberFormat(p.listMarker)
                        val key = "$fmt|$text"
                        // A new list starts where the first item is 1 (or a), or the format changes.
                        if (listInstance == null || key != lastNumberedKey || (p.listLevel == 0 && isRestart(p))) {
                            ctx.numbered += Triple(fmt, text, start)
                            listInstance = ctx.numbered.size + 1 // numId 1 is bullets
                            lastNumberedKey = key
                        }
                        numId = listInstance
                    } else if (p.list == ListStyle.BULLET || p.list == ListStyle.CHECK) numId = 1
                    else { listInstance = null; lastNumberedKey = null }
                    paragraph(p, ctx, out, left, numId, bodySize)
                }
                is DocTable -> { listInstance = null; table(block, ctx, out, page) }
            }
        }
        images.forEach { image(page, it, ctx, out) }
    }

    private fun isRestart(p: DocParagraph) = p.listMarker.trim('(', ')', '.').let { it == "1" || it == "a" || it == "A" || it == "i" || it == "I" }

    /** Word's numbering format, level text and start number for a printed marker ("3.", "(b)", "iv)"). */
    internal fun numberFormat(marker: String): Triple<String, String, Int> {
        val core = marker.trim().trim('(', ')', '.')
        val text = when {
            marker.trim().startsWith("(") -> "(%1)"
            marker.trim().endsWith(")") -> "%1)"
            else -> "%1."
        }
        val roman = Regex("^[ivxlcdm]+$")
        return when {
            core.all { it.isDigit() || it == '.' } -> Triple("decimal", text, core.substringBefore('.').toIntOrNull() ?: 1)
            core.length > 1 && roman.matches(core) -> Triple("lowerRoman", text, romanValue(core))
            core.length > 1 && roman.matches(core.lowercase()) -> Triple("upperRoman", text, romanValue(core.lowercase()))
            core.length == 1 && core[0].isLowerCase() -> Triple("lowerLetter", text, core[0] - 'a' + 1)
            core.length == 1 && core[0].isUpperCase() -> Triple("upperLetter", text, core[0] - 'A' + 1)
            else -> Triple("decimal", text, 1)
        }
    }

    private fun romanValue(s: String): Int {
        val v = mapOf('i' to 1, 'v' to 5, 'x' to 10, 'l' to 50, 'c' to 100, 'd' to 500, 'm' to 1000)
        var total = 0
        for (i in s.indices) { val a = v[s[i]] ?: 0; val b = if (i + 1 < s.length) v[s[i + 1]] ?: 0 else 0; total += if (a < b) -a else a }
        return total.coerceAtLeast(1)
    }

    private fun paragraph(p: DocParagraph, ctx: Ctx, out: StringBuilder, pageLeft: Float, numId: Int?, bodySize: Float, links: Boolean = true) {
        out.append("<w:p><w:pPr>")
        when {
            p.headingLevel in 1..3 -> out.append("""<w:pStyle w:val="Heading${p.headingLevel}"/>""")
            numId != null -> out.append("""<w:pStyle w:val="ListParagraph"/>""")
        }
        if (numId != null) out.append("""<w:numPr><w:ilvl w:val="${p.listLevel.coerceIn(0, 3)}"/><w:numId w:val="$numId"/></w:numPr>""")
        val line = (p.lineSpacing / 1.2f * 240f).roundToInt().coerceIn(240, 720)
        out.append("""<w:spacing w:before="${twips(p.spaceBefore)}" w:after="0" w:line="$line" w:lineRule="auto"/>""")
        if (numId == null) {
            val leftTw = twips(p.indentLeft.coerceIn(0f, 300f))
            val first = p.firstIndent
            val firstAttr = if (first >= 0f) """ w:firstLine="${twips(first.coerceAtMost(144f))}"""" else """ w:hanging="${twips((-first).coerceAtMost(144f))}""""
            if (leftTw > 0 || first != 0f) out.append("""<w:ind w:left="$leftTw"$firstAttr/>""")
        }
        val jc = when (p.align) { DocAlign.LEFT -> null; DocAlign.CENTRE -> "center"; DocAlign.RIGHT -> "right"; DocAlign.JUSTIFY -> "both" }
        jc?.let { out.append("""<w:jc w:val="$it"/>""") }
        out.append("</w:pPr>")
        var openLink: String? = null
        for ((i, run) in p.runs.withIndex()) {
            val link = if (links) run.link else null
            if (link != openLink) {
                if (openLink != null) out.append("</w:hyperlink>")
                if (link != null) out.append("""<w:hyperlink r:id="${ctx.link(link)}" w:history="1">""")
                openLink = link
            }
            run(run, out, link != null, sizeBeside(p.runs, i))
        }
        if (openLink != null) out.append("</w:hyperlink>")
        out.append("</w:p>")
    }

    /** The font name Word knows for a PDF font name ("ArialMT,Bold" → "Arial", "Helvetica" → "Arial"). */
    internal fun wordFont(name: String): String? {
        // Chrome names one setting of a variable font "Inter_26.25opsz_700wght".
        val base = name.substringAfter('+').replace(Regex("_[0-9.]+[a-zA-Z]{4}(_.*)?$"), "").split(',', '-').first().removeSuffix("MT").removeSuffix("PS").removeSuffix("PSMT").trim()
        if (base.isEmpty()) return null
        val lower = base.lowercase()
        return when {
            lower.startsWith("helvetica") || lower.startsWith("arial") -> "Arial"
            lower.startsWith("times") -> "Times New Roman"
            lower.startsWith("courier") -> "Courier New"
            lower.startsWith("symbol") || lower.startsWith("zapf") || lower.startsWith("wingding") -> null
            else -> base.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
        }
    }

    /** The size Word is given for run [i]: for raised and lowered letters that of the words beside them, as Word makes them smaller itself (F897). */
    private fun sizeBeside(runs: List<DocRun>, i: Int): Float {
        if (runs[i].style.script == PdfTextEditor.Script.NONE) return runs[i].style.size
        val words = (i - 1 downTo 0).firstOrNull { runs[it].style.script == PdfTextEditor.Script.NONE } ?: (i + 1..runs.lastIndex).firstOrNull { runs[it].style.script == PdfTextEditor.Script.NONE }
        return words?.let { runs[it].style.size } ?: (runs[i].style.size / 0.65f)
    }

    private fun run(run: DocRun, out: StringBuilder, hyperlink: Boolean, size: Float = run.style.size) {
        if (run.text.isEmpty()) return
        val s = run.style
        out.append("<w:r><w:rPr>")
        if (hyperlink) out.append("""<w:rStyle w:val="Hyperlink"/>""")
        wordFont(s.fontRef)?.let { f -> val e = DocxExporter.escape(f); out.append("""<w:rFonts w:ascii="$e" w:hAnsi="$e"/>""") }
        if (s.bold) out.append("<w:b/><w:bCs/>")
        if (s.italic) out.append("<w:i/><w:iCs/>")
        if (s.strike) out.append("<w:strike/>")
        if (s.colour != 0 && !hyperlink) out.append("""<w:color w:val="${"%06X".format(s.colour and 0xFFFFFF)}"/>""")
        val half = (size * 2f).roundToInt().coerceIn(2, 3276)
        out.append("""<w:sz w:val="$half"/><w:szCs w:val="$half"/>""")
        if (s.underline || hyperlink) out.append("""<w:u w:val="single"/>""")
        when (s.script) {
            PdfTextEditor.Script.SUPER -> out.append("""<w:vertAlign w:val="superscript"/>""")
            PdfTextEditor.Script.SUB -> out.append("""<w:vertAlign w:val="subscript"/>""")
            PdfTextEditor.Script.NONE -> Unit
        }
        DocxExporter.complexScriptLanguage(run.text)?.let { out.append("""<w:lang w:bidi="$it"/>""") }
        out.append("</w:rPr>")
        run.text.split('\t').forEachIndexed { i, piece ->
            if (i > 0) out.append("<w:tab/>")
            if (piece.isNotEmpty()) out.append("""<w:t xml:space="preserve">""").append(DocxExporter.escape(piece)).append("</w:t>")
        }
        out.append("</w:r>")
    }

    private fun table(t: DocTable, ctx: Ctx, out: StringBuilder, page: DocPage) {
        val widths = t.colEdges.zipWithNext { a, b -> twips((b - a).coerceAtLeast(12f)) }
        val border = if (t.ruled) "single" else "none"
        out.append("<w:tbl><w:tblPr>")
        out.append("""<w:tblStyle w:val="TableGrid"/><w:tblW w:w="${widths.sum()}" w:type="dxa"/>""")
        out.append("<w:tblBorders>")
        for (side in listOf("top", "left", "bottom", "right", "insideH", "insideV")) out.append("""<w:$side w:val="$border" w:sz="4" w:space="0" w:color="auto"/>""")
        out.append("""</w:tblBorders><w:tblLayout w:type="fixed"/><w:tblLook w:val="04A0" w:firstRow="1" w:lastRow="0" w:firstColumn="0" w:lastColumn="0" w:noHBand="0" w:noVBand="1"/></w:tblPr>""")
        out.append("<w:tblGrid>")
        widths.forEach { out.append("""<w:gridCol w:w="$it"/>""") }
        out.append("</w:tblGrid>")
        // Which merged cell covers each grid position.
        val owner = HashMap<Pair<Int, Int>, DocCell>()
        t.cells.forEach { c -> for (r in c.row until c.row + c.rowSpan) for (k in c.col until c.col + c.colSpan) owner[r to k] = c }
        for (r in 0 until t.rows) {
            out.append("<w:tr>")
            if (r == 0) out.append("<w:trPr><w:tblHeader/></w:trPr>")
            var c = 0
            while (c < t.cols) {
                val cell = owner[r to c]
                val span = cell?.colSpan ?: 1
                val width = (c until (c + span).coerceAtMost(t.cols)).sumOf { widths[it] }
                out.append("""<w:tc><w:tcPr><w:tcW w:w="$width" w:type="dxa"/>""")
                if (span > 1) out.append("""<w:gridSpan w:val="$span"/>""")
                when {
                    cell != null && cell.rowSpan > 1 && cell.row == r -> out.append("""<w:vMerge w:val="restart"/>""")
                    cell != null && cell.row != r -> out.append("<w:vMerge/>")
                }
                out.append("</w:tcPr>")
                if (cell != null && cell.row == r && cell.text.isNotEmpty()) {
                    val style = if (r == 0) cell.style.copy(bold = true) else cell.style
                    val para = DocParagraph(listOf(DocRun(cell.text, style, cell.link)), t.region, align = cell.align, lineSpacing = 1.2f)
                    paragraph(para, ctx, out, 0f, null, 11f)
                } else out.append("<w:p/>")
                out.append("</w:tc>")
                c += span
            }
            out.append("</w:tr>")
        }
        out.append("</w:tbl>")
        // Word needs a paragraph between two tables, and one after a table at a page's end reads better.
        out.append("""<w:p><w:pPr><w:spacing w:before="0" w:after="0"/></w:pPr></w:p>""")
    }

    private fun image(page: DocPage, image: FixedItem.Image, ctx: Ctx, out: StringBuilder) {
        val data = image.data ?: return
        val mime = image.mime ?: return
        val ext = if (mime == "image/jpeg") "jpeg" else "png"
        val id = ctx.rel()
        val name = "image${ctx.media.size + 1}.$ext"
        ctx.media += Media(id, name, data, mime)
        // Fit the page's printable width at most (6.5 in), keeping the shape.
        val maxWidth = (page.width - 72f).coerceAtLeast(72f)
        val scale = if (image.rect.width > maxWidth) maxWidth / image.rect.width else 1f
        val cx = (image.rect.width * scale * 12700f).roundToInt()
        val cy = (image.rect.height * scale * 12700f).roundToInt()
        val centred = kotlin.math.abs(image.rect.centreX - page.width / 2f) < page.width * 0.05f
        val did = ctx.drawingId++
        out.append("<w:p><w:pPr>").append(if (centred) """<w:jc w:val="center"/>""" else "").append("</w:pPr><w:r><w:drawing>")
        out.append("""<wp:inline distT="0" distB="0" distL="0" distR="0"><wp:extent cx="$cx" cy="$cy"/><wp:docPr id="$did" name="Picture $did"/>""")
        out.append("""<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic>""")
        out.append("""<pic:nvPicPr><pic:cNvPr id="$did" name="$name"/><pic:cNvPicPr/></pic:nvPicPr>""")
        out.append("""<pic:blipFill><a:blip r:embed="$id"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""")
        out.append("""<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""")
        out.append("</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
    }

    // ---- Header and footer ----

    private val PAGE_OF = Regex("^(.*?)(\\d{1,4})(\\s*(?:of|/)\\s*)(\\d{1,4})(.*)$", RegexOption.IGNORE_CASE)
    private val PAGE_ONLY = Regex("^(\\D*?)(\\d{1,4})(\\D*)$")

    private fun part(tag: String, block: TextBlock, ctx: Ctx): String = buildString {
        append(XML_PROLOG)
        append("""<w:$tag xmlns:w="$W" xmlns:r="$R">""")
        for (p in block.paragraphs) {
            val style = p.runs.firstOrNull()?.style ?: RunStyle.PLAIN
            val text = p.text
            val pageOf = PAGE_OF.matchEntire(text.trim())
            val pageOnly = PAGE_ONLY.matchEntire(text.trim())
            if (pageOf != null || (pageOnly != null && text.trim().length <= 12)) {
                append("<w:p><w:pPr>")
                when (p.align) { DocAlign.CENTRE -> append("""<w:jc w:val="center"/>"""); DocAlign.RIGHT -> append("""<w:jc w:val="right"/>"""); else -> Unit }
                append("</w:pPr>")
                if (pageOf != null) {
                    literal(pageOf.groupValues[1], style); field("PAGE", pageOf.groupValues[2], style)
                    literal(pageOf.groupValues[3], style); field("NUMPAGES", pageOf.groupValues[4], style); literal(pageOf.groupValues[5], style)
                } else if (pageOnly != null) {
                    literal(pageOnly.groupValues[1], style); field("PAGE", pageOnly.groupValues[2], style); literal(pageOnly.groupValues[3], style)
                }
                append("</w:p>")
            } else {
                val sb = StringBuilder()
                paragraph(p.copy(runs = p.runs.map { it.copy(link = null) }, spaceBefore = 0f, indentLeft = 0f, firstIndent = 0f), ctx, sb, 0f, null, 11f, links = false)
                append(sb)
            }
        }
        append("</w:$tag>")
    }

    private fun StringBuilder.literal(text: String, style: RunStyle) {
        if (text.isEmpty()) return
        val sb = StringBuilder()
        run(DocRun(text, style), sb, false)
        append(sb)
    }

    private fun StringBuilder.field(code: String, shown: String, style: RunStyle) {
        val half = (style.size * 2f).roundToInt().coerceIn(2, 3276)
        val rPr = """<w:rPr><w:sz w:val="$half"/></w:rPr>"""
        append("""<w:r>$rPr<w:fldChar w:fldCharType="begin"/></w:r><w:r>$rPr<w:instrText xml:space="preserve"> $code </w:instrText></w:r>""")
        append("""<w:r>$rPr<w:fldChar w:fldCharType="separate"/></w:r><w:r>$rPr<w:t>$shown</w:t></w:r><w:r>$rPr<w:fldChar w:fldCharType="end"/></w:r>""")
    }

    // ---- Package parts ----

    private fun numberingXml(ctx: Ctx): String = buildString {
        append(XML_PROLOG)
        append("""<w:numbering xmlns:w="$W">""")
        append("""<w:abstractNum w:abstractNumId="0"><w:multiLevelType w:val="hybridMultilevel"/>""")
        listOf("•", "◦", "▪", "•").forEachIndexed { lvl, mark ->
            append("""<w:lvl w:ilvl="$lvl"><w:start w:val="1"/><w:numFmt w:val="bullet"/><w:lvlText w:val="$mark"/><w:lvlJc w:val="left"/>""")
            append("""<w:pPr><w:ind w:left="${720 * (lvl + 1)}" w:hanging="360"/></w:pPr></w:lvl>""")
        }
        append("</w:abstractNum>")
        ctx.numbered.forEachIndexed { i, (fmt, text, start) ->
            append("""<w:abstractNum w:abstractNumId="${i + 1}"><w:multiLevelType w:val="hybridMultilevel"/>""")
            for (lvl in 0..3) {
                val f = if (lvl == 0) fmt else listOf("lowerLetter", "lowerRoman", "decimal")[(lvl - 1) % 3]
                val t = if (lvl == 0) text else "%${lvl + 1}."
                val s = if (lvl == 0) start else 1
                append("""<w:lvl w:ilvl="$lvl"><w:start w:val="$s"/><w:numFmt w:val="$f"/><w:lvlText w:val="${DocxExporter.escape(t.replace("%1", "%${lvl + 1}"))}"/><w:lvlJc w:val="left"/>""")
                append("""<w:pPr><w:ind w:left="${720 * (lvl + 1)}" w:hanging="360"/></w:pPr></w:lvl>""")
            }
            append("</w:abstractNum>")
        }
        append("""<w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>""")
        ctx.numbered.indices.forEach { i -> append("""<w:num w:numId="${i + 2}"><w:abstractNumId w:val="${i + 1}"/></w:num>""") }
        append("</w:numbering>")
    }

    private fun contentTypes(ctx: Ctx, header: Boolean, footer: Boolean) = buildString {
        append(XML_PROLOG)
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>""")
        if (ctx.media.any { it.mime == "image/jpeg" }) append("""<Default Extension="jpeg" ContentType="image/jpeg"/>""")
        if (ctx.media.any { it.mime == "image/png" }) append("""<Default Extension="png" ContentType="image/png"/>""")
        append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
        append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
        append("""<Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>""")
        append("""<Override PartName="/word/settings.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml"/>""")
        if (header) append("""<Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>""")
        if (footer) append("""<Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>""")
        append("</Types>")
    }

    private fun documentRels(ctx: Ctx, header: Boolean, footer: Boolean) = buildString {
        append(XML_PROLOG)
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="$REL/styles" Target="styles.xml"/>""")
        append("""<Relationship Id="rId2" Type="$REL/numbering" Target="numbering.xml"/>""")
        if (header) append("""<Relationship Id="rId3" Type="$REL/header" Target="header1.xml"/>""")
        if (footer) append("""<Relationship Id="rId4" Type="$REL/footer" Target="footer1.xml"/>""")
        append("""<Relationship Id="rId5" Type="$REL/settings" Target="settings.xml"/>""")
        ctx.media.forEach { append("""<Relationship Id="${it.id}" Type="$REL/image" Target="media/${it.name}"/>""") }
        ctx.links.forEach { (uri, id) -> append("""<Relationship Id="$id" Type="$REL/hyperlink" Target="${DocxExporter.escape(uri)}" TargetMode="External"/>""") }
        append("</Relationships>")
    }

    private fun ZipOutputStream.part(name: String, content: String) {
        putNextEntry(ZipEntry(name)); write(content.toByteArray(Charsets.UTF_8)); closeEntry()
    }

    private const val XML_PROLOG = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
    private const val ROOT_RELS = """$XML_PROLOG<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""
    private const val SETTINGS = """$XML_PROLOG<w:settings xmlns:w="$W"><w:defaultTabStop w:val="720"/><w:compat><w:compatSetting w:name="compatibilityMode" w:uri="http://schemas.microsoft.com/office/word" w:val="15"/></w:compat></w:settings>"""

    private fun heading(level: Int, size: Int) =
        """<w:style w:type="paragraph" w:styleId="Heading$level"><w:name w:val="heading $level"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:uiPriority w:val="9"/><w:qFormat/>""" +
            """<w:pPr><w:keepNext/><w:outlineLvl w:val="${level - 1}"/></w:pPr><w:rPr><w:b/><w:bCs/><w:sz w:val="$size"/><w:szCs w:val="$size"/></w:rPr></w:style>"""

    private val STYLES = XML_PROLOG +
        """<w:styles xmlns:w="$W"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Calibri" w:cs="Nirmala UI"/>""" +
        """<w:sz w:val="22"/><w:szCs w:val="22"/><w:lang w:val="en-GB" w:eastAsia="en-GB" w:bidi="hi-IN"/></w:rPr></w:rPrDefault>""" +
        """<w:pPrDefault><w:pPr><w:spacing w:after="0" w:line="240" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>""" +
        """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>""" +
        heading(1, 36) + heading(2, 30) + heading(3, 26) +
        """<w:style w:type="paragraph" w:styleId="ListParagraph"><w:name w:val="List Paragraph"/><w:basedOn w:val="Normal"/><w:uiPriority w:val="34"/><w:qFormat/></w:style>""" +
        """<w:style w:type="character" w:default="1" w:styleId="DefaultParagraphFont"><w:name w:val="Default Paragraph Font"/><w:uiPriority w:val="1"/><w:semiHidden/></w:style>""" +
        """<w:style w:type="character" w:styleId="Hyperlink"><w:name w:val="Hyperlink"/><w:basedOn w:val="DefaultParagraphFont"/><w:rPr><w:color w:val="0563C1"/><w:u w:val="single"/></w:rPr></w:style>""" +
        """<w:style w:type="table" w:default="1" w:styleId="TableNormal"><w:name w:val="Normal Table"/><w:semiHidden/><w:tblPr><w:tblInd w:w="0" w:type="dxa"/>""" +
        """<w:tblCellMar><w:top w:w="0" w:type="dxa"/><w:left w:w="108" w:type="dxa"/><w:bottom w:w="0" w:type="dxa"/><w:right w:w="108" w:type="dxa"/></w:tblCellMar></w:tblPr></w:style>""" +
        """<w:style w:type="table" w:styleId="TableGrid"><w:name w:val="Table Grid"/><w:basedOn w:val="TableNormal"/><w:tblPr><w:tblBorders>""" +
        """<w:top w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:left w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:bottom w:val="single" w:sz="4" w:space="0" w:color="auto"/>""" +
        """<w:right w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:insideH w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:insideV w:val="single" w:sz="4" w:space="0" w:color="auto"/>""" +
        """</w:tblBorders></w:tblPr></w:style></w:styles>"""
}
