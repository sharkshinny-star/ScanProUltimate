package com.example.scanpro.imaging

import com.example.scanpro.imaging.OfficeToHtml.Kind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeToHtmlTest {
    private val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
        "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
        "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
        "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
        "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\" " +
        "xmlns:wps=\"http://schemas.microsoft.com/office/word/2010/wordprocessingShape\""
    private val pngBytes = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 1, 2, 3)

    private fun zip(vararg parts: Pair<String, Any>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, content) in parts) {
                z.putNextEntry(ZipEntry(name))
                z.write(if (content is ByteArray) content else content.toString().toByteArray())
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun convert(kind: Kind, bytes: ByteArray, title: String = "T") =
        OfficeToHtml.convert(kind, ByteArrayInputStream(bytes), title)

    private fun convert(kind: Kind, text: String) = convert(kind, text.toByteArray())

    private fun docx(body: String): String = convert(
        Kind.DOCX,
        zip(
            "word/document.xml" to "<?xml version=\"1.0\"?><w:document $w><w:body>$body</w:body></w:document>",
            "word/styles.xml" to "<w:styles $w><w:style w:type=\"paragraph\" w:styleId=\"berschrift2\">" +
                "<w:name w:val=\"heading 2\"/></w:style></w:styles>",
            "word/numbering.xml" to "<w:numbering $w>" +
                "<w:abstractNum w:abstractNumId=\"0\"><w:lvl w:ilvl=\"0\"><w:numFmt w:val=\"decimal\"/></w:lvl></w:abstractNum>" +
                "<w:abstractNum w:abstractNumId=\"1\"><w:lvl w:ilvl=\"0\"><w:numFmt w:val=\"bullet\"/></w:lvl></w:abstractNum>" +
                "<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>" +
                "<w:num w:numId=\"2\"><w:abstractNumId w:val=\"1\"/></w:num></w:numbering>",
            "word/_rels/document.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId5\" Type=\"image\" Target=\"media/image1.png\"/>" +
                "<Relationship Id=\"rId6\" Type=\"hyperlink\" Target=\"https://example.com/?a=1&amp;b=2\" TargetMode=\"External\"/>" +
                "</Relationships>",
            "word/media/image1.png" to pngBytes,
        ),
    )

    private fun p(text: String, pPr: String = "", rPr: String = "") =
        "<w:p><w:pPr>$pPr</w:pPr><w:r><w:rPr>$rPr</w:rPr><w:t xml:space=\"preserve\">$text</w:t></w:r></w:p>"

    @Test fun kindDetection() {
        assertEquals(Kind.DOCX, OfficeToHtml.kindOf(null, "Report.DOCX"))
        assertEquals(Kind.XLSX, OfficeToHtml.kindOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", null))
        assertEquals(Kind.CSV, OfficeToHtml.kindOf("text/plain", "data.csv"))
        assertEquals(Kind.TEXT, OfficeToHtml.kindOf("text/plain; charset=utf-8", "notes"))
        assertEquals(Kind.HTML, OfficeToHtml.kindOf(null, "page.mhtml"))
        assertNull(OfficeToHtml.kindOf("application/octet-stream", "x.bin"))
        assertNull(OfficeToHtml.kindOf(null, null))
    }

    @Test fun docxHeadingsFormattingAndAlignment() {
        val html = docx(
            p("Big title", "<w:pStyle w:val=\"Title\"/>") +
                p("Section", "<w:pStyle w:val=\"Heading3\"/>") +
                p("Lokal", "<w:pStyle w:val=\"berschrift2\"/>") +
                p("Bold &lt;b&gt;", "<w:jc w:val=\"center\"/>", "<w:b/><w:i/>") +
                p("Not bold", "", "<w:b w:val=\"0\"/>") +
                "<w:p><w:r><w:t>A</w:t><w:tab/><w:t>B</w:t><w:br/><w:t>C</w:t><w:br w:type=\"page\"/><w:t>D</w:t></w:r></w:p>" +
                "<w:p><w:hyperlink r:id=\"rId6\"><w:r><w:t>link</w:t></w:r></w:hyperlink></w:p>",
        )
        assertTrue(html.startsWith("<!doctype html>"))
        assertTrue(html.contains("<meta charset=\"utf-8\">"))
        assertTrue(html.contains("@page { margin: 16mm; }"))
        assertTrue(html.contains("<h1>Big title</h1>"))
        assertTrue(html.contains("<h3>Section</h3>"))
        assertTrue(html.contains("<h2>Lokal</h2>"))
        assertTrue(html.contains("<p style=\"text-align:center\"><strong><em>Bold &lt;b&gt;</em></strong></p>"))
        assertTrue(html.contains("<p>Not bold</p>"))
        assertTrue(html.contains("<p>A&emsp;B<br>C</p>\n<div class=\"pb\"></div>\n<p>D</p>"))
        assertTrue(html.contains("<span class=\"link\" title=\"https://example.com/?a=1&amp;b=2\">link</span>"))
        assertFalse(html.contains("href="))
        assertFalse(html.contains("<script"))
    }

    @Test fun docxListsTablesAndImages() {
        val num = { id: Int -> "<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"$id\"/></w:numPr>" }
        val drawing = "<w:p><w:r><w:drawing><wp:inline><wp:extent cx=\"952500\" cy=\"476250\"/>" +
            "<a:graphic><a:graphicData><pic:pic><pic:blipFill><a:blip r:embed=\"rId5\"/></pic:blipFill></pic:pic>" +
            "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"
        val tc = { t: String, pr: String -> "<w:tc><w:tcPr>$pr</w:tcPr>${p(t)}</w:tc>" }
        val html = docx(
            p("one", num(1)) + p("two", num(1)) + p("dot", num(2)) +
                "<w:tbl><w:tr>${tc("wide", "<w:gridSpan w:val=\"2\"/>")}</w:tr>" +
                "<w:tr>${tc("x", "")}${tc("y", "")}</w:tr></w:tbl>" + drawing,
        )
        assertTrue(html, html.contains("<ol>\n<li>one</li>\n<li>two</li></ol>\n<ul>\n<li>dot</li></ul>"))
        assertTrue(html.contains("<table class=\"grid\">"))
        assertTrue(html.contains("<td colspan=\"2\"><p>wide</p>\n</td>"))
        assertTrue(html.contains("<td><p>x</p>\n</td><td><p>y</p>\n</td>"))
        val b64 = OfficeToHtml.base64(pngBytes)
        // R94: the picture's data sits once in a style rule; the <img> names it.
        assertTrue(html, html.contains("<img alt=\"\" class=\"m0\" style=\"width:100px;max-width:100%;height:auto\">"))
        assertTrue(html.contains("img.m0{content:url(data:image/png;base64,$b64)}"))
        assertEquals(pngBytes.toList(), OfficeToHtml.unbase64(b64).toList())
    }

    /** F884: Track changes writes text that was moved twice: where it was (left out, as a deletion is) and where it is now. */
    @Test fun docxTextMovedWithTrackChangesStandsAtItsNewPlace() {
        fun run(text: String) = "<w:r><w:t>$text</w:t></w:r>"
        val html = docx(
            "<w:p>${run("First. ")}<w:moveFrom w:id=\"1\">${run("Moved sentence.")}</w:moveFrom></w:p>" +
                "<w:p>${run("Second. ")}<w:moveTo w:id=\"2\">${run("Moved sentence.")}</w:moveTo></w:p>" +
                "<w:moveTo w:id=\"3\"><w:p>${run("A whole moved paragraph.")}</w:p></w:moveTo>"
        )
        assertEquals(1, Regex("Moved sentence").findAll(html).count())
        assertTrue(html, html.indexOf("Moved sentence") > html.indexOf("Second."))
        assertTrue(html, html.contains("A whole moved paragraph."))
    }

    @Test fun docxTextBoxesAndRepeatedPicturesStoredOnce() {
        val drawing = "<w:p><w:r><w:drawing><wp:inline><wp:extent cx=\"952500\" cy=\"476250\"/>" +
            "<a:graphic><a:graphicData><pic:pic><pic:blipFill><a:blip r:embed=\"rId5\"/></pic:blipFill></pic:pic>" +
            "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"
        val box = "<w:p><w:r><w:drawing><wp:anchor><a:graphic><a:graphicData><wps:wsp><wps:txbx><w:txbxContent>" +
            p("Inside the box") + "</w:txbxContent></wps:txbx></wps:wsp></a:graphicData></a:graphic></wp:anchor></w:drawing></w:r></w:p>"
        val html = docx(drawing + drawing + box)
        assertTrue(html, html.contains("<div class=\"textbox\"><p>Inside the box</p>"))
        val b64 = OfficeToHtml.base64(pngBytes)
        assertEquals(1, Regex(Regex.escape("base64,$b64")).findAll(html).count())
        assertEquals(2, Regex("class=\"m0\"").findAll(html).count())
    }

    @Test fun pptxSlideTablesAreKept() {
        val ns = "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" " +
            "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\""
        fun tc(t: String) = "<a:tc><a:txBody><a:p><a:r><a:t>$t</a:t></a:r></a:p></a:txBody></a:tc>"
        val html = convert(
            Kind.PPTX,
            zip(
                "ppt/presentation.xml" to "<p:presentation $ns/>",
                "ppt/slides/slide1.xml" to "<p:sld $ns><p:cSld><p:spTree><p:graphicFrame><p:xfrm><a:off x=\"0\" y=\"0\"/></p:xfrm>" +
                    "<a:graphic><a:graphicData><a:tbl><a:tr>${tc("Quarter")}${tc("Sales")}</a:tr><a:tr>${tc("Q1")}${tc("10 &amp; up")}</a:tr>" +
                    "</a:tbl></a:graphicData></a:graphic></p:graphicFrame></p:spTree></p:cSld></p:sld>",
            ),
        )
        assertTrue(html, html.contains("<tr><td>Quarter</td><td>Sales</td></tr>"))
        assertTrue(html, html.contains("<tr><td>Q1</td><td>10 &amp; up</td></tr>"))
    }

    @Test fun xlsxDatesAndRoundedNumbers() {
        val ns = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
        fun book(pr: String) = zip(
            "xl/workbook.xml" to "<workbook $ns>$pr<sheets><sheet name=\"S\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/styles.xml" to "<styleSheet $ns><numFmts><numFmt numFmtId=\"164\" formatCode=\"&quot;Day&quot; dd/mm/yyyy\"/>" +
                "<numFmt numFmtId=\"165\" formatCode=\"0.00&quot; days&quot;\"/></numFmts>" +
                "<cellStyleXfs><xf numFmtId=\"14\"/></cellStyleXfs>" +
                "<cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/><xf numFmtId=\"164\"/><xf numFmtId=\"165\"/></cellXfs></styleSheet>",
            "xl/worksheets/sheet1.xml" to "<worksheet $ns><sheetData><row r=\"1\">" +
                "<c r=\"A1\" s=\"1\"><v>45292</v></c><c r=\"B1\" s=\"2\"><v>45292</v></c>" +
                "<c r=\"C1\" s=\"3\"><v>45292</v></c><c r=\"D1\"><v>2.9999999999999996</v></c>" +
                "</row></sheetData></worksheet>",
        )
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val day = java.util.Calendar.getInstance(utc).apply { clear(); set(2024, java.util.Calendar.JANUARY, 1) }.time
        val shown = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).apply { timeZone = utc }.format(day)
        val html = convert(Kind.XLSX, book(""))
        // Built-in date style and a custom one with quoted text both read as the date; a "days" number stays a number.
        assertTrue(html, html.contains("<tr><td>$shown</td><td>$shown</td><td>45292</td><td>3</td></tr>"))
        // The 1904 system counts from 1 January 1904: the same day number is four years and a day later.
        val day1904 = java.util.Calendar.getInstance(utc).apply { clear(); set(2028, java.util.Calendar.JANUARY, 2) }.time
        val shown1904 = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).apply { timeZone = utc }.format(day1904)
        assertTrue(convert(Kind.XLSX, book("<workbookPr date1904=\"1\"/>")).contains("<td>$shown1904</td>"))
    }

    @Test fun xlsxSharedStringsNumbersAndWideColumns() {
        val ns = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
        val bytes = zip(
            "xl/workbook.xml" to "<workbook $ns><sheets><sheet name=\"Empty\" sheetId=\"1\" r:id=\"rId2\"/>" +
                "<sheet name=\"Data &amp; more\" sheetId=\"2\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/>" +
                "<Relationship Id=\"rId2\" Target=\"/xl/worksheets/sheet2.xml\"/></Relationships>",
            "xl/sharedStrings.xml" to "<sst $ns><si><t>Name</t></si><si><r><t>Ri</t></r><r><t>ch</t></r></si></sst>",
            "xl/worksheets/sheet1.xml" to "<worksheet $ns><sheetData>" +
                "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"C1\" t=\"s\"><v>1</v></c></row>" +
                "<row r=\"2\"><c r=\"A2\"><v>42.0</v></c><c r=\"B2\"><v>3.25</v></c><c r=\"C2\" t=\"b\"><v>1</v></c></row>" +
                "<row r=\"3\"><c r=\"A3\" t=\"inlineStr\"><is><t>&lt;x&gt;</t></is></c><c r=\"AA3\" t=\"str\"><v>far</v></c></row>" +
                "</sheetData></worksheet>",
            "xl/worksheets/sheet2.xml" to "<worksheet $ns><sheetData><row r=\"1\"><c r=\"A1\" s=\"1\"/></row></sheetData></worksheet>",
        )
        val html = convert(Kind.XLSX, bytes)
        assertFalse(html.contains("<h2>Empty</h2>"))
        assertTrue(html.contains("<h2>Data &amp; more</h2>"))
        assertTrue(html.contains("<tr><td>Name</td><td></td><td>Rich</td>"))
        assertTrue(html.contains("<tr><td>42</td><td>3.25</td><td>TRUE</td>"))
        val row3 = html.substringAfter("<tr><td>&lt;x&gt;</td>").substringBefore("</tr>")
        assertEquals(25, Regex("<td></td>").findAll(row3).count())
        assertTrue(row3.endsWith("<td>far</td>"))
    }

    @Test fun xlsxCellCapAddsNote() {
        val ns = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
        val rows = StringBuilder()
        for (r in 1..2100) {
            rows.append("<row r=\"$r\">")
            for (c in 0 until 10) rows.append("<c r=\"${'A' + c}$r\"><v>$c</v></c>")
            rows.append("</row>")
        }
        val html = convert(
            Kind.XLSX,
            zip(
                "xl/workbook.xml" to "<workbook $ns><sheets><sheet name=\"S\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
                "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
                "xl/worksheets/sheet1.xml" to "<worksheet $ns><sheetData>$rows</sheetData></worksheet>",
            ),
        )
        assertTrue(html.contains("Only the first 20,000 cells are shown"))
        assertTrue(Regex("<td>").findAll(html).count() <= 20_000)
    }

    @Test fun csvQuotingAndSemicolons() {
        val html = convert(Kind.CSV, "name,note\n\"Smith, J\",\"said \"\"hi\"\"\nthen left\"\nx<y,\n")
        assertTrue(html.contains("<thead><tr><th>name</th><th>note</th></tr></thead>"))
        assertTrue(html.contains("<tr><td>Smith, J</td><td>said &quot;hi&quot;\nthen left</td></tr>"))
        assertTrue(html.contains("<tr><td>x&lt;y</td><td></td></tr>"))
        val (rows, _) = OfficeToHtml.parseCsv("a;b;c\n1,5;2;3")
        assertEquals(listOf(listOf("a", "b", "c"), listOf("1,5", "2", "3")), rows)
    }

    @Test fun textIsEscapedAndBomsDetected() {
        val html = convert(Kind.TEXT, "if a < b && c > d </pre><script>x</script>")
        assertTrue(html.contains("<pre>if a &lt; b &amp;&amp; c &gt; d &lt;/pre&gt;&lt;script&gt;x&lt;/script&gt;</pre>"))
        assertTrue(html.contains("white-space: pre-wrap"))
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Grüße".toByteArray(Charsets.UTF_16LE)
        assertTrue(convert(Kind.TEXT, utf16).contains("<pre>Grüße</pre>"))
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "café".toByteArray()
        assertTrue(convert(Kind.TEXT, utf8).contains("<pre>café</pre>"))
        assertTrue(convert(Kind.TEXT, "My <title>").contains("<title>T</title>"))
        assertTrue(convert(Kind.TEXT, "x".toByteArray(), "A & B").contains("<title>A &amp; B</title>"))
    }

    @Test fun htmlScriptsAndHandlersStripped() {
        val html = convert(
            Kind.HTML,
            "<html><head><title>Mine</title><script src=\"x.js\"></script></head><body onload=\"evil()\">" +
                "<p ONCLICK='x()' class=\"k\">Hi</p><a href=\" javascript:alert(1)\">a</a><a href=\"https://e.org\">b</a>" +
                "<iframe src=\"https://e.org\"></iframe><embed src=\"x.swf\"><object data=\"y\">z</object>" +
                "<img src=x onerror=alert(1)><SCRIPT>bad()</SCRIPT></body></html>",
        )
        assertFalse(html.lowercase().contains("<script"))
        assertFalse(html.lowercase().contains("onload"))
        assertFalse(html.lowercase().contains("onclick"))
        assertFalse(html.contains("onerror"))
        assertFalse(html.contains("javascript:"))
        assertFalse(html.contains("<iframe"))
        assertFalse(html.contains("<embed"))
        assertFalse(html.contains("<object"))
        assertTrue(html.contains("<p class=\"k\">Hi</p>"))
        assertTrue(html.contains("<a href=\"https://e.org\">b</a>"))
        assertTrue(html.contains("<title>Mine</title>"))
        assertEquals(1, Regex("<title>").findAll(html).count())
        assertTrue(html.startsWith("<!doctype html>"))
        assertTrue(html.contains("Content-Security-Policy"))
        val malformed = convert(Kind.HTML, "<p>x</p><img src=x onerror=alert(1)//'>")
        assertFalse(Regex("\\son[a-z]+\\s*=", RegexOption.IGNORE_CASE).containsMatchIn(malformed.substringAfter("<body>")))
    }

    @Test fun mhtmlInlinesImages() {
        val b64 = OfficeToHtml.base64(pngBytes)
        val mhtml = "From: <Saved by Blink>\r\nMIME-Version: 1.0\r\n" +
            "Content-Type: multipart/related;\r\n\ttype=\"text/html\";\r\n\tboundary=\"----B\"\r\n\r\n" +
            "------B\r\nContent-Type: text/html; charset=\"utf-8\"\r\nContent-Transfer-Encoding: quoted-printable\r\n" +
            "Content-Location: https://e.org/page\r\n\r\n" +
            "<html><body><p>Caf=C3=A9 long=\r\n line</p><img src=3D\"https://e.org/pic.png\"><img src=3D\"https://e.org/x.js\">" +
            "<script>bad()</script></body></html>\r\n" +
            "------B\r\nContent-Type: image/png\r\nContent-Transfer-Encoding: base64\r\nContent-Location: https://e.org/pic.png\r\n\r\n" +
            b64.chunked(4).joinToString("\r\n") + "\r\n" +
            "------B\r\nContent-Type: text/javascript\r\nContent-Location: https://e.org/x.js\r\n\r\nalert(1)\r\n------B--\r\n"
        val html = convert(Kind.HTML, mhtml)
        assertTrue(html, html.contains("<p>Café long line</p>"))
        assertTrue(html.contains("<img src=\"data:image/png;base64,$b64\">"))
        assertFalse(html.contains("<script"))
        assertFalse(html.contains("alert(1)"))
    }

    @Test fun garbageThrows() {
        for (kind in listOf(Kind.DOCX, Kind.XLSX)) {
            try {
                convert(kind, ByteArray(4096) { (it * 31 + 7).toByte() })
                throw AssertionError("expected OfficeConversionException for $kind")
            } catch (_: OfficeConversionException) {
            }
        }
        try {
            convert(Kind.DOCX, zip("word/document.xml" to "<w:document><unclosed"))
            throw AssertionError("expected OfficeConversionException for malformed XML")
        } catch (_: OfficeConversionException) {
        }
        try {
            convert(Kind.HTML, "MIME-Version: 1.0\r\nContent-Type: multipart/related; boundary=\"q\"\r\n\r\n--q\r\n\r\nno html\r\n--q--")
            throw AssertionError("expected OfficeConversionException for MHTML without HTML")
        } catch (_: OfficeConversionException) {
        }
    }
    @Test
    fun `notes come in the language the caller passes, escaped, and the default stays English`() {
        val notes = OfficeToHtml.Notes(
            imageNotShown = "img",
            workbookEmpty = "wb",
            fileEmpty = "खाली <फ़ाइल>",
            fileTooLong = "long",
            workbookTruncated = { "wb $it" },
            fileTruncated = { "file $it" }
        )
        val localised = OfficeToHtml.convert(Kind.CSV, ByteArrayInputStream(ByteArray(0)), "T", notes)
        assertTrue(localised.contains("खाली &lt;फ़ाइल&gt;"))
        assertFalse(localised.contains("The file has no data."))
        // The next conversion on the same thread is back to the default.
        assertTrue(convert(Kind.CSV, "").contains("The file has no data."))
    }

    private fun numbered(body: String, styles: String = "") = convert(
        Kind.DOCX,
        zip(
            "word/document.xml" to "<w:document $w><w:body>$body</w:body></w:document>",
            "word/styles.xml" to "<w:styles $w>$styles</w:styles>",
            "word/numbering.xml" to "<w:numbering $w><w:abstractNum w:abstractNumId=\"0\">" +
                level(0, "decimal", "%1.", "Heading1") + level(1, "decimal", "%1.%2") + level(2, "lowerLetter", "(%3)") + level(3, "lowerRoman", "%4.") +
                "</w:abstractNum><w:abstractNum w:abstractNumId=\"1\">" + level(0, "decimal", "%1.", start = 5) + "</w:abstractNum>" +
                "<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>" +
                "<w:num w:numId=\"2\"><w:abstractNumId w:val=\"1\"/></w:num>" +
                "<w:num w:numId=\"3\"><w:abstractNumId w:val=\"0\"/><w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"1\"/></w:lvlOverride></w:num>" +
                "</w:numbering>",
        ),
    )

    private fun level(ilvl: Int, format: String, text: String, style: String = "", start: Int = 1) =
        "<w:lvl w:ilvl=\"$ilvl\"><w:start w:val=\"$start\"/><w:numFmt w:val=\"$format\"/>" +
            (if (style.isEmpty()) "" else "<w:pStyle w:val=\"$style\"/>") + "<w:lvlText w:val=\"$text\"/></w:lvl>"

    private fun num(id: Int, ilvl: Int = 0) = "<w:numPr><w:ilvl w:val=\"$ilvl\"/><w:numId w:val=\"$id\"/></w:numPr>"

    /** F926: every list started at 1 again after an ordinary paragraph, whatever Word showed. */
    @Test fun docxListsCountOnAndStartWhereWordStartsThem() {
        val html = numbered(p("one", num(1)) + p("between") + p("two", num(1)) + p("five", num(2)) + p("again", num(3)) + p("more", num(3)))
        assertTrue(html, html.contains("<ol>\n<li>one</li></ol>\n<p>between</p>\n<ol>\n<li value=\"2\">two</li>"))
        assertTrue(html, html.contains("<li value=\"5\">five</li>"))
        assertTrue("a restarted list goes back to 1", html.contains("<li value=\"1\">again</li>\n<li>more</li>"))
    }

    /** F926: "1.2", "(b)" and "iv." printed as 1, 2, 3. */
    @Test fun docxLevelsKeepTheirOwnLabels() {
        val html = numbered(
            p("A", num(1)) + p("A1", num(1, 1)) + p("A2", num(1, 1)) + p("x", num(1, 2)) + p("y", num(1, 2)) + p("r", num(1, 3)) +
                p("B", num(1)) + p("B1", num(1, 1)),
        )
        for (label in listOf(">1.1 A1", ">1.2 A2", ">(a) x", ">(b) y", ">i. r", ">2.1 B1")) assertTrue("$label in $html", html.contains(label))
        assertTrue(html, html.contains("<li>B</li>") || html.contains("<li>B<"))
    }

    /** F926: numbered headings lost their number, and a list kept in a paragraph style was plain text. */
    @Test fun docxNumbersFromStylesReachHeadingsAndLists() {
        val styles = "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:pPr><w:numPr><w:numId w:val=\"1\"/></w:numPr></w:pPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Heading2\"><w:name w:val=\"heading 2\"/><w:basedOn w:val=\"Heading1\"/><w:pPr><w:numPr><w:ilvl w:val=\"1\"/></w:numPr></w:pPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"ListNumber\"><w:name w:val=\"List Number\"/><w:pPr><w:numPr><w:numId w:val=\"2\"/></w:numPr></w:pPr></w:style>"
        fun styled(text: String, style: String, more: String = "") = p(text, "<w:pStyle w:val=\"$style\"/>$more")
        val html = numbered(
            styled("Terms", "Heading1") + styled("Payment", "Heading2") + styled("Delivery", "Heading2") + styled("Liability", "Heading1") +
                styled("Annex", "Heading1", "<w:numPr><w:numId w:val=\"0\"/></w:numPr>") + styled("item", "ListNumber"),
            styles,
        )
        for (h in listOf("<h1>1. Terms</h1>", "<h2>1.1 Payment</h2>", "<h2>1.2 Delivery</h2>", "<h1>2. Liability</h1>", "<h1>Annex</h1>", "<li value=\"5\">item</li>")) {
            assertTrue("$h in $html", html.contains(h))
        }
    }

    private fun workbook(rows: String, styles: String = "", more: String = "") = convert(
        Kind.XLSX,
        zip(
            "xl/workbook.xml" to "<workbook $xl><sheets><sheet name=\"S\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/styles.xml" to "<styleSheet $xl>$styles</styleSheet>",
            "xl/worksheets/sheet1.xml" to "<worksheet $xl><sheetData>$rows</sheetData>$more</worksheet>",
        ),
    )

    private val xl = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
        "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""

    /** F931: one stray cell far to the right made each row that wide, and most of the real rows were left out. */
    @Test fun xlsxAStrayFarCellDoesNotCostTheRows() {
        val rows = (1..500).joinToString("") { r ->
            val far = if (r == 1) "<c r=\"XFD1\" t=\"str\"><v>stray</v></c>" else ""
            "<row r=\"$r\"><c r=\"A$r\"><v>$r</v></c><c r=\"C$r\" t=\"str\"><v>row $r</v></c>$far</row>"
        }
        val html = workbook(rows, more = "<mergeCells><mergeCell ref=\"A2:C2\"/></mergeCells>")
        assertTrue("the last row is there", html.contains("<tr><td>500</td><td>row 500</td><td></td></tr>"))
        assertTrue(html.contains("<td>stray</td>"))
        assertTrue("a merge counts the columns that are drawn", html.contains("<tr><td colspan=\"2\">2</td><td></td></tr>"))
        assertFalse(html.contains("class=\"note\""))
    }

    /** F931: a cell formatted as a per cent showed its stored share, 0.25 for 25%. */
    @Test fun xlsxPerCentCells() {
        val styles = "<numFmts><numFmt numFmtId=\"164\" formatCode=\"0.0#%\"/><numFmt numFmtId=\"165\" formatCode=\"0.0&quot; %&quot;\"/></numFmts>" +
            "<cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"9\"/><xf numFmtId=\"10\"/><xf numFmtId=\"164\"/><xf numFmtId=\"165\"/></cellXfs>"
        val html = workbook(
            "<row r=\"1\"><c r=\"A1\" s=\"1\"><v>0.25</v></c><c r=\"B1\" s=\"2\"><v>0.12345</v></c><c r=\"C1\" s=\"3\"><v>1.5</v></c>" +
                "<c r=\"D1\" s=\"4\"><v>0.25</v></c><c r=\"E1\" s=\"1\"><v>-0.08</v></c></row>",
            styles,
        )
        assertTrue(html, html.contains("<tr><td>25%</td><td>12.35%</td><td>150.0%</td><td>0.25</td><td>-8%</td></tr>"))
    }

    /** F930: placeholders take their place from the layout or master, and content inside a choice is read. */
    @Test fun pptxPlaceholdersFollowTheirLayoutAndChoicesAreRead() {
        val ns = "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
            "xmlns:mc=\"http://schemas.openxmlformats.org/markup-compatibility/2006\""
        fun sp(ph: String, text: String, off: String = "") = "<p:sp><p:nvSpPr><p:nvPr>$ph</p:nvPr></p:nvSpPr><p:spPr>" +
            (if (off.isEmpty()) "" else "<a:xfrm><a:off x=\"0\" y=\"$off\"/></a:xfrm>") + "</p:spPr><p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:txBody></p:sp>"
        fun tree(shapes: String) = "<p:cSld><p:spTree>$shapes</p:spTree></p:cSld>"
        fun rel(target: String) = "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"r1\" Target=\"$target\"/></Relationships>"
        val body = "<p:ph idx=\"1\"/>"
        val title = "<p:ph type=\"title\"/>"
        val slide = "<p:sld $ns>" + tree(
            sp("<p:ph type=\"sldNum\" idx=\"12\"/>", "Page nine") + sp(body, "The body") + sp("", "A box", "700") + sp(title, "The title") +
                "<mc:AlternateContent><mc:Choice Requires=\"p14\"/><mc:Fallback>${sp("", "The fallback", "800")}</mc:Fallback></mc:AlternateContent>",
        ) + "</p:sld>"
        fun deck(vararg more: Pair<String, Any>) = convert(
            Kind.PPTX, zip("ppt/presentation.xml" to "<p:presentation $ns/>", "ppt/slides/slide1.xml" to slide, *more)
        )
        fun inOrder(html: String, vararg texts: String) {
            val at = texts.map { html.indexOf(it) }
            assertTrue("$at in $html", at.all { it >= 0 } && at == at.sorted())
        }
        val html = deck(
            "ppt/slides/_rels/slide1.xml.rels" to rel("../slideLayouts/slideLayout2.xml"),
            "ppt/slideLayouts/slideLayout2.xml" to "<p:sldLayout $ns>" + tree(sp(title, "x") + sp(body, "x", "500") + sp("<p:ph type=\"sldNum\" idx=\"12\"/>", "x")) + "</p:sldLayout>",
            "ppt/slideLayouts/_rels/slideLayout2.xml.rels" to rel("../slideMasters/slideMaster1.xml"),
            "ppt/slideMasters/slideMaster1.xml" to "<p:sldMaster $ns>" + tree(sp(title, "x", "100") + sp("<p:ph type=\"sldNum\" idx=\"4\"/>", "x", "900")) + "</p:sldMaster>",
        )
        inOrder(html, "The title", "The body", "A box", "The fallback", "Page nine")
        // Without a readable layout the title still comes first.
        inOrder(deck(), "The title", "The body")
    }
}
