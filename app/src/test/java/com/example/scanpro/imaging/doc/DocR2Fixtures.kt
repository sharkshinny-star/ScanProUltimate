package com.example.scanpro.imaging.doc

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureTreeRoot
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import java.io.File

/**
 * Document mode R2 fixtures, made with PDFBox: a two-page article (heading, three paragraphs, a picture, a link; a second
 * page never touched), a full page whose last paragraphs overflow when text is added, and a tagged page whose second
 * paragraph is secret (ActualText around it, /Alt in the structure tree, quoted by another element).
 */
object DocR2Fixtures {
    const val H = 842f
    const val LEFT = 72f
    const val WIDTH = 320f
    const val SIZE = 11f
    const val LEADING = 14f
    val REG: PDFont = PDType1Font.HELVETICA
    val BOLD: PDFont = PDType1Font.HELVETICA_BOLD

    const val P1 = "Alpha begins the report with a short summary of the quarter and the work that went into every part of it before the end"
    const val P2 = "Bravo describes the second part of the year in plain words so that every reader can follow the numbers without any trouble at all"
    const val P3 = "Charlie closes with the plans for next year and a link to the website for more detail"
    const val SECRET = "Zanzibar quokka Pemberton holds the private account number for the merger"
    const val PAGE2 = "Second page text that nobody edits"

    fun wrap(text: String, width: Float = WIDTH, font: PDFont = REG, size: Float = SIZE): List<String> {
        val out = ArrayList<String>()
        var line = ""
        for (w in text.split(' ')) {
            val next = if (line.isEmpty()) w else "$line $w"
            if (font.getStringWidth(next) / 1000f * size > width && line.isNotEmpty()) { out += line; line = w } else line = next
        }
        if (line.isNotEmpty()) out += line
        return out
    }

    private fun PDPageContentStream.line(x: Float, top: Float, s: String, font: PDFont = REG, size: Float = SIZE) {
        beginText(); setFont(font, size); newLineAtOffset(x, H - top); showText(s); endText()
    }

    /** Writes [text] wrapped from baseline [top] (display points); returns the next free baseline after a paragraph gap. */
    private fun PDPageContentStream.paragraph(top: Float, text: String): Float {
        var y = top
        for (l in wrap(text)) { line(LEFT, y, l); y += LEADING }
        return y - LEADING + 30f
    }

    /** First baselines of P1, P2, P3 in [article]. */
    val ARTICLE_BASELINES = FloatArray(3)

    fun article(dir: File): File = PDDocument().let { doc ->
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        var linkRect: PDRectangle? = null
        PDPageContentStream(doc, page).use { cs ->
            cs.line(LEFT, 80f, "Quarterly report", BOLD, 16f)
            var y = 120f
            ARTICLE_BASELINES[0] = y; y = cs.paragraph(y, P1)
            ARTICLE_BASELINES[1] = y; y = cs.paragraph(y, P2)
            // A grey bar (a picture stand-in drawn as a thin rule would be moved too): a rule under P2.
            cs.setLineWidth(1f); cs.moveTo(LEFT, H - (y - 18f)); cs.lineTo(LEFT + 200f, H - (y - 18f)); cs.stroke()
            ARTICLE_BASELINES[2] = y
            val lines = wrap(P3)
            cs.paragraph(y, P3)
            // The link over "website" on P3's line that holds it.
            val k = lines.indexOfFirst { "website" in it }
            val before = lines[k].substringBefore("website")
            val x0 = LEFT + REG.getStringWidth(before) / 1000f * SIZE
            val x1 = x0 + REG.getStringWidth("website") / 1000f * SIZE
            val base = H - (y + k * LEADING)
            linkRect = PDRectangle(x0, base - 3f, x1 - x0, SIZE + 2f)
        }
        page.annotations = listOf(PDAnnotationLink().apply { rectangle = linkRect; action = PDActionURI().apply { uri = "https://example.org" } })
        val second = PDPage(PDRectangle.A4)
        doc.addPage(second)
        PDPageContentStream(doc, second).use { it.line(LEFT, 100f, PAGE2) }
        save(doc, dir, "article.pdf")
    }

    /** A page filled with paragraphs down to about 70 points from the bottom; a second page after it. */
    fun full(dir: File): File = PDDocument().let { doc ->
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = 80f
            var n = 0
            while (y < H - 110f) { y = cs.paragraph(y, "Paragraph ${'A' + n} " + P2); n++ }
            cs.paragraph(y, "Lastly the final words zebra")
        }
        val second = PDPage(PDRectangle.A4)
        doc.addPage(second)
        PDPageContentStream(doc, second).use { it.line(LEFT, 100f, PAGE2) }
        save(doc, dir, "full.pdf")
    }

    /** Three paragraphs; the second in a marked span with ActualText, tagged with /Alt, and quoted by another element. */
    fun tagged(dir: File): File = PDDocument().let { doc ->
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = cs.paragraph(100f, P1)
            val props = COSDictionary().apply {
                setItem(COSName.getPDFName("ActualText"), COSString(SECRET))
                setInt(COSName.getPDFName("MCID"), 0)
            }
            cs.beginMarkedContent(COSName.getPDFName("Span"), com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList.create(props))
            y = cs.paragraph(y, SECRET)
            cs.endMarkedContent()
            cs.paragraph(y, P3)
        }
        // Structure tree: an element owning MCID 0 with /Alt, and another element elsewhere quoting the secret.
        val root = PDStructureTreeRoot()
        doc.documentCatalog.structureTreeRoot = root
        val owner = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.getPDFName("StructElem")); setItem(COSName.S, COSName.P)
            setItem(COSName.getPDFName("Alt"), COSString("Zanzibar quokka summary")); setItem(COSName.K, COSInteger.get(0))
            setItem(COSName.PG, page.cosObject); setItem(COSName.P, root.cosObject)
        }
        val other = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.getPDFName("StructElem")); setItem(COSName.S, COSName.getPDFName("Figure"))
            setItem(COSName.getPDFName("Alt"), COSString("A chart about Pemberton")); setItem(COSName.P, root.cosObject)
        }
        root.cosObject.setItem(COSName.K, COSArray().apply { add(owner); add(other) })
        page.structParents = 0
        val parentTree = COSDictionary().apply { setItem(COSName.NUMS, COSArray().apply { add(COSInteger.get(0)); add(COSArray().apply { add(owner) }) }) }
        root.cosObject.setItem(COSName.getPDFName("ParentTree"), parentTree)
        save(doc, dir, "tagged.pdf")
    }

    private fun save(doc: PDDocument, dir: File, name: String): File {
        val file = File(dir, name)
        doc.save(file)
        doc.close()
        return file
    }
}
