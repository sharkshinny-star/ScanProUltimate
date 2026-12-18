package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.DocxExporter
import com.example.scanpro.imaging.XlsxExporter
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * PDF to Excel on the document model: every table on its own sheet (or all stacked on one, a blank row between), cells
 * typed ([CellValue]: numbers with their currency format, dates as dates), the header row bold and frozen, columns sized
 * to their text, merged cells kept. Text outside tables goes, one paragraph a row, on an "Other text" sheet unless
 * [Options.tablesOnly]. Hand-written SpreadsheetML, as [XlsxExporter].
 */
internal object DocXlsxWriter {
    data class Options(val stacked: Boolean = false, val tablesOnly: Boolean = false, val tableName: (Int) -> String = { "Table $it" }, val otherText: String = "Other text", val stackedName: String = "Tables")

    private class Sheet(val name: String, val rows: List<List<CellValue>>, val headerRows: Set<Int>, val merges: List<String>, val freeze: Boolean)

    /** How many sheets [write] makes for [model]. */
    fun sheetCount(model: DocModel, options: Options): Int = sheets(model, options).size

    fun write(model: DocModel, output: OutputStream, options: Options = Options()) {
        val sheets = sheets(model, options)
        val names = XlsxExporter.uniqueNames(sheets.map { it.name })
        ZipOutputStream(output).use { zip ->
            zip.part("[Content_Types].xml", contentTypes(sheets.size))
            zip.part("_rels/.rels", ROOT_RELS)
            zip.part("xl/workbook.xml", workbook(names))
            zip.part("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            zip.part("xl/styles.xml", STYLES)
            sheets.forEachIndexed { i, sheet -> zip.part("xl/worksheets/sheet${i + 1}.xml", sheetXml(sheet)) }
        }
    }

    private fun sheets(model: DocModel, options: Options): List<Sheet> {
        val tables = model.pages.flatMap { it.tables }
        val out = ArrayList<Sheet>()
        if (options.stacked && tables.isNotEmpty()) {
            val rows = ArrayList<List<CellValue>>()
            val headers = HashSet<Int>()
            val merges = ArrayList<String>()
            tables.forEachIndexed { i, t ->
                if (i > 0) rows += emptyList<CellValue>()
                headers += rows.size
                merges += mergesOf(t, rows.size)
                rows += tableRows(t)
            }
            out += Sheet(options.stackedName, rows, headers, merges, freeze = false)
        } else tables.forEachIndexed { i, t -> out += Sheet(options.tableName(i + 1), tableRows(t), setOf(0), mergesOf(t, 0), freeze = t.rows > 1) }
        if (!options.tablesOnly || out.isEmpty()) {
            val other = model.pages.flatMap { p ->
                p.textBlocks.filter { it.kind != BlockKind.HEADER_FOOTER }.flatMap { b -> b.paragraphs }.map { para ->
                    val marker = if (para.listMarker.isNotEmpty()) para.listMarker + " " else ""
                    listOf(CellValue.Text((marker + para.text).replace('\t', ' ').trim()))
                }.filter { (it[0] as CellValue.Text).text.isNotEmpty() }
            }
            if (other.isNotEmpty() || out.isEmpty()) out += Sheet(options.otherText, other, emptySet(), emptyList(), freeze = false)
        }
        return out
    }

    private fun tableRows(t: DocTable): List<List<CellValue>> = List(t.rows) { r ->
        List(t.cols) { c ->
            val text = t.cell(r, c)?.text.orEmpty()
            // The header row reads as labels, even "2024".
            if (r == 0) CellValue.Text(text) else CellValue.of(text)
        }
    }

    private fun mergesOf(t: DocTable, rowOffset: Int): List<String> = t.cells.filter { it.rowSpan > 1 || it.colSpan > 1 }.map { c ->
        XlsxExporter.columnName(c.col) + (c.row + rowOffset + 1) + ":" + XlsxExporter.columnName(c.col + c.colSpan - 1) + (c.row + c.rowSpan + rowOffset)
    }

    internal fun styleOf(value: CellValue, header: Boolean): Int = when {
        header -> 1
        value is CellValue.Date -> 4
        value is CellValue.Number -> when (value.format) {
            CellValue.NumberFormat.GENERAL -> 0
            CellValue.NumberFormat.GROUPED -> 2
            CellValue.NumberFormat.RUPEE -> 3
            CellValue.NumberFormat.PERCENT -> 5
            CellValue.NumberFormat.DOLLAR -> 6
            CellValue.NumberFormat.POUND -> 7
            CellValue.NumberFormat.EURO -> 8
        }
        else -> 0
    }

    private fun sheetXml(sheet: Sheet): String = buildString {
        append(XML_PROLOG)
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        append("""<sheetViews><sheetView workbookViewId="0">""")
        if (sheet.freeze) append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/><selection pane="bottomLeft" activeCell="A2" sqref="A2"/>""")
        append("</sheetView></sheetViews>")
        val cols = sheet.rows.maxOfOrNull { it.size } ?: 0
        if (cols > 0) {
            append("<cols>")
            for (c in 0 until cols) {
                val chars = sheet.rows.maxOf { row ->
                    when (val v = row.getOrNull(c)) {
                        is CellValue.Text -> v.text.length
                        is CellValue.Number -> 14
                        is CellValue.Date -> 11
                        null -> 0
                    }
                }
                val width = (chars + 2).coerceIn(6, 60)
                append("""<col min="${c + 1}" max="${c + 1}" width="$width" customWidth="1"/>""")
            }
            append("</cols>")
        }
        append("<sheetData>")
        sheet.rows.forEachIndexed { r, row ->
            append("""<row r="${r + 1}">""")
            row.forEachIndexed { c, value ->
                val ref = XlsxExporter.columnName(c) + (r + 1)
                val style = styleOf(value, r in sheet.headerRows)
                val s = if (style != 0) """ s="$style"""" else ""
                when (value) {
                    is CellValue.Number -> append("""<c r="$ref"$s><v>${plain(value.value)}</v></c>""")
                    is CellValue.Date -> append("""<c r="$ref"$s><v>${value.serial}</v></c>""")
                    is CellValue.Text -> if (value.text.isNotEmpty() || style != 0) {
                        append("""<c r="$ref"$s t="inlineStr"><is><t xml:space="preserve">""").append(DocxExporter.escape(value.text)).append("</t></is></c>")
                    }
                }
            }
            append("</row>")
        }
        append("</sheetData>")
        if (sheet.merges.isNotEmpty()) {
            append("""<mergeCells count="${sheet.merges.size}">""")
            sheet.merges.forEach { append("""<mergeCell ref="$it"/>""") }
            append("</mergeCells>")
        }
        append("</worksheet>")
    }

    /** A number as Excel stores it: no exponent, no trailing ".0". */
    internal fun plain(value: Double): String {
        val s = java.math.BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
        return if (s == "-0") "0" else s
    }

    private fun workbook(names: List<String>) = buildString {
        append(XML_PROLOG)
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        names.forEachIndexed { i, name -> append("""<sheet name="${DocxExporter.escape(name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""") }
        append("</sheets></workbook>")
    }

    private fun workbookRels(count: Int) = buildString {
        append(XML_PROLOG)
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..count) append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        append("""<Relationship Id="rId${count + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun contentTypes(count: Int) = buildString {
        append(XML_PROLOG)
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..count) append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("</Types>")
    }

    private fun ZipOutputStream.part(name: String, content: String) {
        putNextEntry(ZipEntry(name)); write(content.toByteArray(Charsets.UTF_8)); closeEntry()
    }

    private const val XML_PROLOG = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
    private const val ROOT_RELS = """$XML_PROLOG<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

    /** Cell styles: 0 plain, 1 bold header, 2 #,##0.00, 3 rupees, 4 date, 5 per cent, 6 dollars, 7 pounds, 8 euros. */
    private const val STYLES = XML_PROLOG +
        """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
        """<numFmts count="5"><numFmt numFmtId="164" formatCode="[$₹-4009]\ #,##0.00"/><numFmt numFmtId="165" formatCode="dd/mm/yyyy"/>""" +
        """<numFmt numFmtId="166" formatCode="[$$-409]#,##0.00"/><numFmt numFmtId="167" formatCode="[$£-809]#,##0.00"/><numFmt numFmtId="168" formatCode="[$€-2]\ #,##0.00"/></numFmts>""" +
        """<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>""" +
        """<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>""" +
        """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
        """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
        """<cellXfs count="9"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
        """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
        """<xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
        """<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
        """<xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
        """<xf numFmtId="10" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
        """<xf numFmtId="166" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
        """<xf numFmtId="167" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
        """<xf numFmtId="168" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs>""" +
        """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
}
