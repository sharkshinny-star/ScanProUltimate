package com.example.scanpro.imaging.doc

import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * Document-mode fixtures (plan §6, R1), made with PDFBox on each run rather than committed as binaries: a two-column
 * resume, an invoice with a ruled table, a ruleless aligned table, a letter, a form, a per-word-positioned PDF, a scanned
 * page with a hidden OCR layer, and a three-page report with a running header and footer.
 */
object DocFixtures {
    private const val H = 842f
    private val REG = PDType1Font.HELVETICA
    private val BOLD = PDType1Font.HELVETICA_BOLD

    private class Pen(val doc: PDDocument, val cs: PDPageContentStream) {
        fun text(x: Float, top: Float, s: String, font: PDFont = REG, size: Float = 10f, wordSpacing: Float = 0f, invisible: Boolean = false) {
            cs.beginText()
            if (invisible) cs.setRenderingMode(RenderingMode.NEITHER)
            if (wordSpacing != 0f) cs.setWordSpacing(wordSpacing)
            cs.setFont(font, size)
            cs.newLineAtOffset(x, H - top)
            cs.showText(s)
            cs.endText()
            if (invisible) cs.setRenderingMode(RenderingMode.FILL)
            if (wordSpacing != 0f) cs.setWordSpacing(0f)
        }
        fun hline(x0: Float, x1: Float, top: Float, width: Float = 0.8f) { cs.setLineWidth(width); cs.moveTo(x0, H - top); cs.lineTo(x1, H - top); cs.stroke() }
        fun vline(x: Float, top0: Float, top1: Float) { cs.setLineWidth(0.8f); cs.moveTo(x, H - top0); cs.lineTo(x, H - top1); cs.stroke() }
        fun width(s: String, font: PDFont = REG, size: Float = 10f) = font.getStringWidth(s) / 1000f * size
    }

    private fun page(doc: PDDocument, draw: Pen.(PDPage) -> Unit): PDPage {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { Pen(doc, it).draw(page) }
        return page
    }

    private fun wrap(text: String, width: Float, font: PDFont = REG, size: Float = 10f): List<String> {
        val out = ArrayList<String>()
        var line = ""
        for (w in text.split(' ')) {
            val next = if (line.isEmpty()) w else "$line $w"
            if (font.getStringWidth(next) / 1000f * size > width && line.isNotEmpty()) { out += line; line = w } else line = next
        }
        if (line.isNotEmpty()) out += line
        return out
    }

    private fun save(doc: PDDocument, dir: File, name: String): File {
        val file = File(dir, name)
        doc.save(file)
        doc.close()
        return file
    }

    const val LOREM = "Led the migration of a large payments application to a modern architecture while keeping every release on time " +
        "and mentoring four junior engineers through their first production launches across several teams"

    fun resume(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            text(200f, 60f, "Asha Verma", BOLD, 24f)
            var top = 120f
            text(50f, top, "SKILLS", BOLD, 12f)
            text(300f, top, "EXPERIENCE", BOLD, 12f)
            top += 18f
            val left = listOf("Kotlin", "Android", "Compose", "SQL", "Git", "Testing", "Leadership", "Mentoring")
            val right = wrap(LOREM, 245f) + wrap("Second role summary: built offline-first document tools used by many people every single day on phones", 245f)
            for (i in 0 until maxOf(left.size, right.size)) {
                left.getOrNull(i)?.let { text(50f, top, it) }
                right.getOrNull(i)?.let { text(300f, top, it) }
                top += 12f
            }
        }
        doc
    }.let { save(it, dir, "resume.pdf") }

    fun invoice(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            text(50f, 60f, "Invoice INV-204", BOLD, 18f)
            text(50f, 90f, "Billed to Sharma Traders, Pune")
            val xs = listOf(50f, 250f, 330f, 430f, 545f)
            val ys = listOf(120f, 140f, 160f, 180f, 200f, 220f)
            val rows = listOf(
                listOf("Item", "Qty", "Rate", "Amount"),
                listOf("Steel rods", "10", "1,200.00", "12,000.00"),
                listOf("Cement bags", "50", "380.50", "19,025.00"),
                listOf("Paint tins", "4", "1,02,345.17", "4,09,380.68"),
            )
            ys.forEach { hline(xs.first(), xs.last(), it) }
            // The last row (Total) spans the first three columns: no inner verticals there.
            xs.forEach { x -> vline(x, ys.first(), ys[4]) }
            vline(xs.first(), ys[4], ys[5]); vline(xs[3], ys[4], ys[5]); vline(xs.last(), ys[4], ys[5])
            rows.forEachIndexed { r, row -> row.forEachIndexed { c, s -> text(xs[c] + 4f, ys[r] + 14f, s, if (r == 0) BOLD else REG) } }
            text(xs[0] + 4f, ys[4] + 14f, "Total", BOLD)
            text(xs[3] + 4f, ys[4] + 14f, "4,40,405.68", BOLD)
            text(50f, 260f, "Thank you for your business.")
        }
        doc
    }.let { save(it, dir, "invoice.pdf") }

    val RULELESS_ROWS = listOf(
        listOf("Date", "Description", "Debit", "Balance"),
        listOf("01/04/2025", "Opening", "0.00", "5,000.00"),
        listOf("03/04/2025", "Grocery store", "1,250.00", "3,750.00"),
        listOf("07/04/2025", "Electricity", "940.00", "2,810.00"),
        listOf("12/04/2025", "Salary credit", "0.00", "52,810.00"),
    )

    fun ruleless(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            text(50f, 60f, "Account statement", BOLD, 16f)
            text(50f, 90f, "This statement lists every transaction in April.")
            val xs = listOf(50f, 150f, 330f, 450f)
            RULELESS_ROWS.forEachIndexed { r, row -> row.forEachIndexed { c, s -> text(xs[c], 130f + r * 16f, s, if (r == 0) BOLD else REG) } }
            text(50f, 230f, "Closing balance is shown in the last row above.")
        }
        doc
    }.let { save(it, dir, "ruleless.pdf") }

    const val BODY1 = "We are pleased to confirm your appointment as a senior engineer. Your joining date is the first of next month and " +
        "your manager will meet you at the reception on the ground floor at nine in the morning. Lunch is arranged with your new team " +
        "and the afternoon is set aside for your laptop, building pass and an introduction to the tools we use."
    const val BODY2 = "Please bring the documents listed below. If anything is unclear, write to us and we will reply within two working days."

    fun letter(dir: File, jpeg: ByteArray? = jpeg()): File = PDDocument().let { doc ->
        page(doc) { page ->
            if (jpeg != null) {
                val image = PDImageXObject(doc, ByteArrayInputStream(jpeg), COSName.DCT_DECODE, 40, 20, 8, PDDeviceRGB.INSTANCE)
                cs.drawImage(image, 50f, H - 70f, 80f, 40f)
            }
            text(400f, 60f, "12 March 2025")
            text(50f, 100f, "Mr R. Iyer")
            text(50f, 112f, "14 Lake Road")
            text(50f, 124f, "Chennai 600001")
            text(50f, 160f, "Dear Mr Iyer,")
            var top = 184f
            val lines = wrap(BODY1, 480f)
            lines.forEachIndexed { i, l ->
                // Justified: every line but the last stretched to the right edge at 530.
                val spaces = l.count { it == ' ' }
                val ws = if (i < lines.lastIndex && spaces > 0) (480f - width(l)) / spaces else 0f
                text(50f, top, l, wordSpacing = ws); top += 12f
            }
            top += 12f
            // A word split across two lines with a hyphen.
            text(50f, top, "Your contract covers salary, leave, notice period, probation, travel and the confidenti-"); top += 12f
            text(50f, top, "ality terms agreed at interview."); top += 24f
            wrap(BODY2, 480f).forEach { text(50f, top, it); top += 12f }
            top += 12f
            listOf("Identity proof", "Degree certificates", "Two photographs").forEach { text(60f, top, "\u2022"); text(72f, top, it); top += 14f }
            top += 10f
            listOf("Sign the offer", "Return it by Friday").forEachIndexed { i, s -> text(60f, top, "${i + 1}."); text(76f, top, s); top += 14f }
            top += 14f
            text(50f, top, "Read more at")
            val url = "https://example.org/join"
            val x = 50f + width("Read more at ") + 2f
            text(x, top, url)
            hline(x, x + width(url), top + 1.5f, 0.6f)
            val link = PDAnnotationLink().apply {
                rectangle = PDRectangle(x, H - top - 3f, width(url), 13f)
                action = PDActionURI().apply { uri = url }
            }
            page.annotations.add(link)
            text(50f, top + 40f, "Yours sincerely,")
            text(50f, top + 70f, "Meera Nair", BOLD)
        }
        doc
    }.let { save(it, dir, "letter.pdf") }

    fun form(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            text(50f, 60f, "Membership form", BOLD, 16f)
            var top = 110f
            listOf("Full name", "Address", "Phone", "Email").forEach { label ->
                text(50f, top, "$label:")
                hline(150f, 500f, top + 2f)
                top += 30f
            }
            text(50f, top + 10f, "Sign and return this form to the club office.")
        }
        doc
    }.let { save(it, dir, "form.pdf") }

    val PER_WORD_LINES: List<String> get() = wrap(LOREM, 300f, size = 11f)

    fun perWord(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            PER_WORD_LINES.forEachIndexed { i, line ->
                var x = 60f
                line.split(' ').forEach { w -> text(x, 100f + i * 14f, w, size = 11f); x += width("$w ", size = 11f) }
            }
        }
        doc
    }.let { save(it, dir, "perword.pdf") }

    const val SCANNED_TEXT = "Scanned receipt total paid in cash"

    fun scanned(dir: File, jpeg: ByteArray? = jpeg(200, 280)): File = PDDocument().let { doc ->
        page(doc) {
            if (jpeg != null) cs.drawImage(PDImageXObject(doc, ByteArrayInputStream(jpeg), COSName.DCT_DECODE, 200, 280, 8, PDDeviceRGB.INSTANCE), 0f, 0f, 595f, 842f)
            text(80f, 200f, SCANNED_TEXT, size = 14f, invisible = true)
            text(80f, 230f, "Thank you visit again", size = 14f, invisible = true)
        }
        doc
    }.let { save(it, dir, "scanned.pdf") }

    /** A scanned form with its words recognised (hidden), filled in with printed text between them. */
    fun typedOnAScan(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            text(80f, 200f, "Name", size = 12f, invisible = true)
            text(80f, 215f, "Ravi Kumar", size = 12f)
            text(80f, 230f, "Address", size = 12f, invisible = true)
            text(80f, 245f, "12 Hill Road", size = 12f)
            text(80f, 260f, "Mysuru", size = 12f)
            text(80f, 275f, "Signature", size = 12f, invisible = true)
        }
        doc
    }.let { save(it, dir, "typed.pdf") }

    /** Printed text with the same words recognised over it, a little lower than they are printed. */
    fun recognisedAgain(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            var top = 100f
            wrap(LOREM, 480f).forEach { text(50f, top, it); text(50f, top + 3f, it, invisible = true); top += 12f }
        }
        doc
    }.let { save(it, dir, "twice.pdf") }

    /** Two printed lines, each with the words a recognition read from it a little lower, and hidden words with no print under them. */
    fun printReadAgain(dir: File): File = PDDocument().let { doc ->
        page(doc) {
            listOf("Invoice for Ravi Kumar", "Total due in May").forEachIndexed { k, line ->
                text(80f, 200f + 60f * k, line, size = 12f)
                text(80f, 204.5f + 60f * k, line, size = 12f, invisible = true)
            }
            text(80f, 500f, "Stamp of the office", size = 12f, invisible = true)
        }
        doc
    }.let { save(it, dir, "readagain.pdf") }

    fun report(dir: File): File = PDDocument().let { doc ->
        for (n in 1..3) page(doc) {
            text(50f, 30f, "ACME Ltd - Quarterly report", size = 9f)
            text(260f, 820f, "Page $n of 3", size = 9f)
            var top = 100f
            wrap("Section $n. " + LOREM, 480f).forEach { text(50f, top, it); top += 12f }
        }
        doc
    }.let { save(it, dir, "report.pdf") }

    /** A small JPEG made with the JDK's encoder (null where the JVM has none). */
    fun jpeg(width: Int = 40, height: Int = 20): ByteArray? = runCatching {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, if ((x / 5 + y / 5) % 2 == 0) 0xCC3333 else 0xEEEEEE)
        ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** Roboto from the app's own fonts, which has the rupee sign (null if the file can't be found from here). */
    fun roboto(doc: PDDocument): PDFont? = listOf("src/main/res/font/roboto_regular.ttf", "app/src/main/res/font/roboto_regular.ttf")
        .map(::File).firstOrNull { it.exists() }?.let { PDType0Font.load(doc, it) }
}
