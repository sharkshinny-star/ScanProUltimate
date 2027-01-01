package com.example.scanpro.imaging

import com.example.scanpro.core.text.userRequire
import com.example.scanpro.R
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes tables as an Excel workbook (.xlsx), one sheet per page. Like the Word export it is a zip of a few XML
 * parts, so no library is needed; Excel, Google Sheets, WPS and LibreOffice all open it. Plain numbers are
 * stored as numbers so they can be added up; anything else (amounts with a currency sign, dates) stays text.
 */
object XlsxExporter {
    /** [widths] are the columns' widths in letters; Excel's own width when empty. */
    data class Sheet(val name: String, val rows: List<List<String>>, val widths: List<Float> = emptyList())

    fun export(sheets: List<Sheet>, destination: File) {
        destination.parentFile?.mkdirs()
        destination.outputStream().use { write(sheets, it) }
    }

    fun write(sheets: List<Sheet>, output: OutputStream) {
        userRequire(sheets.isNotEmpty(), R.string.export_err_nothing)
        val names = uniqueNames(sheets.map { it.name })
        ZipOutputStream(output).use { zip ->
            zip.part("[Content_Types].xml", contentTypes(sheets.size))
            zip.part("_rels/.rels", ROOT_RELS)
            zip.part("xl/workbook.xml", workbook(names))
            zip.part("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            zip.part("xl/styles.xml", STYLES)
            sheets.forEachIndexed { index, sheet -> zip.part("xl/worksheets/sheet${index + 1}.xml", sheetXml(sheet.rows, sheet.widths)) }
        }
    }

    internal fun sheetXml(rows: List<List<String>>, widths: List<Float> = emptyList()): String = buildString {
        append(XML_PROLOG)
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (widths.isNotEmpty()) {
            append("<cols>")
            widths.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="${"%.1f".format(java.util.Locale.ROOT, w.coerceIn(3f, 60f))}" customWidth="1"/>""") }
            append("</cols>")
        }
        append("<sheetData>")
        rows.forEachIndexed { r, row ->
            append("""<row r="${r + 1}">""")
            row.forEachIndexed { c, value ->
                val text = value.trim()
                if (text.isEmpty()) return@forEachIndexed
                val ref = columnName(c) + (r + 1)
                val number = numberOrNull(text)
                if (number != null) append("""<c r="$ref"><v>$number</v></c>""")
                else append("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">""").append(DocxExporter.escape(text)).append("</t></is></c>")
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    /** 0 → A, 25 → Z, 26 → AA. */
    internal fun columnName(index: Int): String {
        var n = index + 1
        val out = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            out.insert(0, 'A' + rem)
            n = (n - 1) / 26
        }
        return out.toString()
    }

    /**
     * "1,234.50" → "1234.50", Indian grouping "1,23,456.78" → "123456.78", accounting negative "(1,234.00)" → "-1234.00"
     * (only with a separator or decimal part, so "(1)" and "(2023)" stay text);
     * text that isn't a plain number (or has a leading zero like a code) → null.
     */
    internal fun numberOrNull(text: String): String? {
        val bracketed = text.length > 2 && text.startsWith("(") && text.endsWith(")")
        val body = if (bracketed) text.substring(1, text.length - 1) else text
        // A bare bracketed whole number is a clause or item marker ("(1)") or a year ("(2023)"), not a negative amount.
        if (bracketed && (body.startsWith("-") || (',' !in body && '.' !in body))) return null
        if (!NUMBER.matches(body)) return null
        val digits = body.replace(",", "")
        if (digits.trimStart('-').let { it.length > 1 && it.startsWith("0") && !it.startsWith("0.") }) return null
        if (digits.count { it.isDigit() } > 15) return null
        return if (bracketed) "-$digits" else digits
    }

    /** Excel sheet names: at most 31 characters, none of []:*?/\ and no two the same. */
    internal fun uniqueNames(names: List<String>): List<String> {
        val used = mutableSetOf<String>()
        return names.mapIndexed { index, raw ->
            val base = raw.replace(Regex("[\\[\\]:*?/\\\\]"), " ").trim().take(31).ifEmpty { "Sheet ${index + 1}" }
            var name = base
            var n = 2
            while (!used.add(name.lowercase())) name = base.take(27) + " (${n++})"
            name
        }
    }

    private fun workbook(names: List<String>) = buildString {
        append(XML_PROLOG)
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        names.forEachIndexed { index, name ->
            append("""<sheet name="${DocxExporter.escape(name)}" sheetId="${index + 1}" r:id="rId${index + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRels(count: Int) = buildString {
        append(XML_PROLOG)
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..count) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${count + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun contentTypes(count: Int) = buildString {
        append(XML_PROLOG)
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..count) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun ZipOutputStream.part(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private val NUMBER = Regex("^-?(\\d{1,3}(,\\d{3})+|\\d{1,2}(,\\d{2})+,\\d{3}|\\d+)(\\.\\d+)?$")

    private const val XML_PROLOG = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""

    private const val ROOT_RELS = """$XML_PROLOG<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

    private const val STYLES = """$XML_PROLOG<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs></styleSheet>"""
}
