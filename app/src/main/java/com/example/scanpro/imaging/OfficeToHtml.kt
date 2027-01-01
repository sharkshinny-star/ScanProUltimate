package com.example.scanpro.imaging

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.SAXParserFactory
import org.w3c.dom.Element
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.TreeMap
import java.util.TreeSet
import kotlin.math.floor
import kotlin.math.min

/** The single error type [OfficeToHtml.convert] throws for corrupt, unsupported or unexpected input. */
class OfficeConversionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Converts office documents (DOCX, XLSX), plain text, CSV and HTML/MHTML into one self-contained, print-friendly
 * HTML document: inline CSS, images as data: URIs, no scripts and a Content-Security-Policy that blocks every
 * external load. Pure Kotlin/JDK (no Android classes) so it runs in JVM unit tests.
 */
object OfficeToHtml {
    enum class Kind { DOCX, XLSX, PPTX, TEXT, CSV, HTML }

    private const val MAX_ENTRY_BYTES = 50L * 1024 * 1024
    private const val MAX_ZIP_TOTAL_BYTES = 200L * 1024 * 1024
    /** Everything unpacked while reading one file, kept or skipped (code-scanning #3). */
    internal const val MAX_ZIP_SCANNED_BYTES = 1L * 1024 * 1024 * 1024
    internal const val MAX_ZIP_ENTRIES = 20_000
    private const val MAX_TEXT_BYTES = 20 * 1024 * 1024
    private const val MAX_HTML_BYTES = 50 * 1024 * 1024
    private const val MAX_CELLS = 20_000
    private const val EMU_PER_PX = 9525.0 // 914400 EMU per inch / 96 dpi
    private const val HTML_TABLE_CLOSE = "</table>\n"
    private const val NOTE_OPEN = "<p class=\"note\">"
    private const val NOTE_CLOSE = "</p>"
    private const val HEADER_CONTENT_TYPE = "content-type"

    /** Which converter a file needs, from its MIME type or file name; null when unsupported. */
    fun kindOf(mimeType: String?, fileName: String?): Kind? {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase()
        val byExt = when (ext) {
            "docx", "docm", "dotx" -> Kind.DOCX
            "xlsx", "xlsm", "xltx" -> Kind.XLSX
            "pptx", "pptm", "ppsx", "potx" -> Kind.PPTX
            "txt", "text", "log", "md" -> Kind.TEXT
            "csv" -> Kind.CSV
            "htm", "html", "xhtml", "mht", "mhtml" -> Kind.HTML
            else -> null
        }
        if (byExt != null) return byExt
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
        return when (mime) {
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-word.document.macroenabled.12" -> Kind.DOCX
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel.sheet.macroenabled.12" -> Kind.XLSX
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
            "application/vnd.ms-powerpoint.presentation.macroenabled.12" -> Kind.PPTX
            "text/csv", "text/comma-separated-values", "application/csv" -> Kind.CSV
            "text/html", "application/xhtml+xml", "multipart/related", "message/rfc822",
            "application/x-mimearchive" -> Kind.HTML
            else -> if (mime == "text/plain" || mime == "text/markdown") Kind.TEXT else null
        }
    }

    /**
     * The few sentences the converter writes into the page itself. The caller passes them in the user's language;
     * [ENGLISH][Notes.ENGLISH] is the default (used by the unit tests).
     */
    class Notes(
        val imageNotShown: String,
        val workbookEmpty: String,
        val fileEmpty: String,
        val fileTooLong: String,
        /** Takes the cell limit already formatted, for example "20,000". */
        val workbookTruncated: (cells: String) -> String,
        val fileTruncated: (cells: String) -> String,
        /** Takes the slide limit, for example "500". */
        val slidesTruncated: (slides: String) -> String = { "Only the first $it slides are shown; the rest were not converted." }
    ) {
        companion object {
            val ENGLISH = Notes(
                imageNotShown = "[Image not shown]",
                workbookEmpty = "The workbook has no data.",
                fileEmpty = "The file has no data.",
                fileTooLong = "The file was too long; only the first 20 MB are shown.",
                workbookTruncated = { "Only the first $it cells are shown; the rest of the workbook was not converted." },
                fileTruncated = { "The file was too large; only the first $it cells are shown." }
            )
        }
    }

    /** The notes for the conversion running on this thread; conversions never share a thread at the same time. */
    private val activeNotes = object : ThreadLocal<Notes>() {
        override fun initialValue(): Notes = Notes.ENGLISH
    }

    private fun currentNotes(): Notes = activeNotes.get() ?: Notes.ENGLISH

    private fun note(text: String): String = esc(text)

    /** A complete, self-contained HTML document (inline CSS, images as data: URIs, no scripts, no external links loaded). */
    fun convert(kind: Kind, input: InputStream, title: String, notes: Notes = Notes.ENGLISH): String {
        val previous = activeNotes.get()
        activeNotes.set(notes)
        try {
            return convertChecked(kind, input, title)
        } finally {
            activeNotes.set(previous)
        }
    }

    private fun convertChecked(kind: Kind, input: InputStream, title: String): String = try {
        when (kind) {
            Kind.DOCX -> Docx.convert(input, title)
            Kind.XLSX -> Xlsx.convert(input, title)
            Kind.PPTX -> Pptx.convert(input, title)
            Kind.TEXT -> textToHtml(input, title)
            Kind.CSV -> csvToHtml(input, title)
            Kind.HTML -> Html.convert(input, title)
        }
    } catch (e: OfficeConversionException) {
        throw e
    } catch (e: StackOverflowError) {
        throw OfficeConversionException("The file is too complex to convert", e)
    } catch (e: OutOfMemoryError) {
        throw OfficeConversionException("The file is too large to convert", e)
    } catch (e: Exception) {
        throw OfficeConversionException("The file could not be read (${e.javaClass.simpleName})", e)
    }

    // ---------------------------------------------------------------- shared helpers

    private const val CSP = "default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:; " +
        "form-action 'none'; base-uri 'none'"

    private const val CSS = "@page { margin: 16mm; }\n" +
        "body { font-family: sans-serif; font-size: 11pt; line-height: 1.35; color: #000; background: #fff; " +
        "margin: 0; padding: 8px; overflow-wrap: break-word; }\n" +
        "@media print { body { padding: 0; } }\n" +
        "table { border-collapse: collapse; page-break-inside: auto; }\n" +
        "table.grid { margin: 6pt 0; }\n" +
        "div.textbox { border: 1px solid #bbb; padding: 4pt 6pt; margin: 4pt 0; }\n" +
        "table.grid td, table.grid th { border: 1px solid #888; padding: 2pt 4pt; vertical-align: top; }\n" +
        "table.grid th { background: #eee; text-align: left; }\n" +
        "tr { page-break-inside: avoid; }\n" +
        "img { max-width: 100%; height: auto; }\n" +
        "p { margin: 0 0 6pt; }\n" +
        "pre { white-space: pre-wrap; font-family: monospace; font-size: 10pt; margin: 0; }\n" +
        ".pb { page-break-after: always; break-after: page; height: 0; }\n" +
        ".link { color: #1a4fa0; text-decoration: underline; }\n" +
        ".note { color: #555; font-style: italic; margin-top: 12pt; }\n" +
        ".slide-no { color: #777; font-size: 9pt; margin: 0 0 8pt; }\n" +
        "h2.slide-title { font-size: 18pt; margin: 0 0 10pt; }\n"

    private fun headTags(title: String): String =
        "<meta charset=\"utf-8\">\n<meta http-equiv=\"Content-Security-Policy\" content=\"$CSP\">\n" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n" +
            "<title>${esc(title)}</title>\n<style>\n$CSS</style>\n"

    private fun page(title: String, body: CharSequence, media: MediaSheet? = null): String =
        "<!doctype html>\n<html><head>\n${headTags(title)}${media?.styleTag().orEmpty()}</head>\n<body>\n$body\n</body></html>\n"

    /**
     * Each picture's data once, as a style rule, however often it is used (R94): a deck with the same 2 MB logo on
     * 500 slides held 500 copies of it as text (about 1.3 GB) and failed as too large. An <img> with no src takes its
     * picture from the rule's content:url(), which Chromium (and so the WebView that prints the page) draws.
     */
    private class MediaSheet {
        private val classes = HashMap<String, String>()
        private val css = StringBuilder()

        fun img(part: String, mime: String, bytes: ByteArray, style: String = ""): String {
            val cls = classes[part] ?: "m${classes.size}".also { name ->
                classes[part] = name
                css.append("img.").append(name).append("{content:url(").append(dataUri(mime, bytes)).append(")}\n")
            }
            return "<img alt=\"\" class=\"$cls\"$style>"
        }

        fun styleTag(): String = if (css.isEmpty()) "" else "<style>\n$css</style>\n"
    }

    internal fun esc(s: String): String {
        val sb = StringBuilder(s.length + 16)
        escInto(sb, s)
        return sb.toString()
    }

    private fun escInto(sb: StringBuilder, s: CharSequence) {
        for (c in s) when (c) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            '\'' -> sb.append("&#39;")
            else -> if (c < ' ' && c != '\n' && c != '\t' && c != '\r') Unit else sb.append(c)
        }
    }

    /** Reads at most [limit] bytes; the flag says whether the input was longer. */
    private fun readCapped(input: InputStream, limit: Int): Pair<ByteArray, Boolean> {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < limit) {
            val n = input.read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) return out.toByteArray() to false
            out.write(buf, 0, n)
        }
        return out.toByteArray() to (input.read() >= 0)
    }

    /** Decodes using a BOM when present, else strict UTF-8, else Windows-1252. */
    private fun decodeText(bytes: ByteArray, declared: Charset? = null): String {
        fun b(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
        if (b(0) == 0xEF && b(1) == 0xBB && b(2) == 0xBF) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (b(0) == 0xFE && b(1) == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        if (b(0) == 0xFF && b(1) == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (declared != null && declared != Charsets.UTF_8) return String(bytes, declared)
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, charsetOr("windows-1252", Charsets.ISO_8859_1)!!)
        }
    }

    private fun charsetOr(name: String?, fallback: Charset?): Charset? =
        try { if (name.isNullOrBlank()) fallback else Charset.forName(name.trim()) } catch (_: Exception) { fallback }

    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /** java.util.Base64 needs API 26; minSdk is 24. */
    internal fun base64(data: ByteArray): String {
        val sb = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i + 2 < data.size) {
            val n = (data[i].toInt() and 0xFF shl 16) or (data[i + 1].toInt() and 0xFF shl 8) or (data[i + 2].toInt() and 0xFF)
            sb.append(B64[n ushr 18]).append(B64[n ushr 12 and 63]).append(B64[n ushr 6 and 63]).append(B64[n and 63])
            i += 3
        }
        val rem = data.size - i
        if (rem > 0) {
            val n = (data[i].toInt() and 0xFF shl 16) or (if (rem == 2) data[i + 1].toInt() and 0xFF shl 8 else 0)
            sb.append(B64[n ushr 18]).append(B64[n ushr 12 and 63])
            sb.append(if (rem == 2) B64[n ushr 6 and 63] else '=').append('=')
        }
        return sb.toString()
    }

    internal fun unbase64(s: CharSequence): ByteArray {
        val out = ByteArrayOutputStream(s.length * 3 / 4)
        var acc = 0
        var bits = 0
        for (c in s) {
            val v = B64.indexOf(c).takeIf { it >= 0 } ?: when (c) { '-' -> 62; '_' -> 63; else -> -1 }
            if (v < 0) { if (c == '=') break else continue }
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) { bits -= 8; out.write(acc ushr bits and 0xFF) }
        }
        return out.toByteArray()
    }

    private fun imageMime(name: String, bytes: ByteArray): String? {
        fun b(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
        return when {
            b(0) == 0x89 && b(1) == 'P'.code && b(2) == 'N'.code -> "image/png"
            b(0) == 0xFF && b(1) == 0xD8 -> "image/jpeg"
            b(0) == 'G'.code && b(1) == 'I'.code && b(2) == 'F'.code -> "image/gif"
            b(0) == 'B'.code && b(1) == 'M'.code -> "image/bmp"
            b(0) == 'R'.code && b(8) == 'W'.code && b(9) == 'E'.code && b(10) == 'B'.code -> "image/webp"
            else -> when (name.substringAfterLast('.', "").lowercase()) {
                "png" -> "image/png"
                "jpg", "jpeg", "jpe" -> "image/jpeg"
                "gif" -> "image/gif"
                "bmp" -> "image/bmp"
                "webp" -> "image/webp"
                "svg" -> "image/svg+xml"
                else -> null // EMF/WMF/TIFF: a WebView can't show them
            }
        }
    }

    private fun dataUri(mime: String, bytes: ByteArray) = "data:$mime;base64,${base64(bytes)}"

    // ---------------------------------------------------------------- ZIP + XML

    /** Streams the ZIP and keeps only entries [want] accepts, skipping any over 50 MB uncompressed. */
    internal fun readZip(
        input: InputStream,
        label: String,
        maxScanned: Long = MAX_ZIP_SCANNED_BYTES,
        maxEntries: Int = MAX_ZIP_ENTRIES,
        want: (String) -> Boolean
    ): Map<String, ByteArray> {
        val result = HashMap<String, ByteArray>()
        var total = 0L
        var sawEntry = false
        var entries = 0
        var scanned = 0L
        val zip = ZipInputStream(input)
        val buf = ByteArray(64 * 1024)
        while (true) {
            val entry = zip.nextEntry ?: break
            sawEntry = true
            val name = entry.name.trimStart('/')
            if (++entries > maxEntries) throw OfficeConversionException("This $label file has too many parts")
            if (entry.isDirectory || !want(name) || entry.size > MAX_ENTRY_BYTES) {
                // Skipped parts are still unpacked to reach the next one, so they count against the scan limit
                // (code-scanning #3): a crafted file can't make the import unpack gigabytes it never keeps.
                while (true) {
                    val n = zip.read(buf)
                    if (n < 0) break
                    scanned += n
                    if (scanned > maxScanned) throw OfficeConversionException("This $label file is too large to open")
                }
                continue
            }
            val out = ByteArrayOutputStream(if (entry.size in 1..MAX_ENTRY_BYTES) entry.size.toInt() else 8192)
            var tooBig = false
            while (true) {
                val n = zip.read(buf)
                if (n < 0) break
                scanned += n
                if (scanned > maxScanned) throw OfficeConversionException("This $label file is too large to open")
                if (out.size() + n > MAX_ENTRY_BYTES || total + out.size() + n > MAX_ZIP_TOTAL_BYTES) { tooBig = true; break }
                out.write(buf, 0, n)
            }
            if (!tooBig) { result[name] = out.toByteArray(); total += out.size() }
        }
        if (!sawEntry) throw OfficeConversionException("This is not a valid $label file")
        return result
    }

    /**
     * Office parts never declare a DOCTYPE. Android's parsers ignore the features below that would refuse one (the
     * setFeature calls throw and are skipped), and they expand internal entities, so a crafted part could nest
     * entities until the phone runs out of memory (F290): such a part is refused before parsing.
     */
    private fun refuseDoctype(bytes: ByteArray) {
        // A UTF-16 or UTF-32 part hides the ASCII markers below, so only UTF-8 (or plain ASCII) parts are accepted.
        val b = bytes
        val wide = b.size >= 2 && ((b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) || (b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) ||
            (b[0] == 0.toByte() && b[1] == '<'.code.toByte()) || (b[0] == '<'.code.toByte() && b[1] == 0.toByte()))
        if (wide) throw OfficeConversionException("This file has an unsupported structure")
        // The whole part is scanned (the reader already caps its size), not only its first 64 KB.
        val head = String(bytes, Charsets.ISO_8859_1)
        if (head.contains("<!DOCTYPE", ignoreCase = true) || head.contains("<!ENTITY", ignoreCase = true)) {
            throw OfficeConversionException("This file has an unsupported structure")
        }
    }

    private fun newDom(bytes: ByteArray): org.w3c.dom.Document {
        refuseDoctype(bytes)
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        f.isExpandEntityReferences = false
        for ((k, v) in listOf(
            "http://apache.org/xml/features/disallow-doctype-decl" to true,
            "http://xml.org/sax/features/external-general-entities" to false,
            "http://xml.org/sax/features/external-parameter-entities" to false,
            "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false,
        )) try { f.setFeature(k, v) } catch (_: Exception) { }
        return f.newDocumentBuilder().parse(InputSource(bytes.inputStream()))
    }

    private fun sax(bytes: ByteArray, handler: DefaultHandler) {
        refuseDoctype(bytes)
        val f = SAXParserFactory.newInstance()
        f.isNamespaceAware = true
        for ((k, v) in listOf(
            "http://apache.org/xml/features/disallow-doctype-decl" to true,
            "http://xml.org/sax/features/external-general-entities" to false,
            "http://xml.org/sax/features/external-parameter-entities" to false,
        )) try { f.setFeature(k, v) } catch (_: Exception) { }
        try {
            f.newSAXParser().parse(InputSource(bytes.inputStream()), handler)
        } catch (_: StopParsing) {
        }
    }

    private class StopParsing : RuntimeException() {
        override fun fillInStackTrace(): Throwable = this
    }

    private fun Element.children(): List<Element> {
        val out = ArrayList<Element>()
        var n = firstChild
        while (n != null) { if (n is Element) out.add(n); n = n.nextSibling }
        return out
    }

    private val Element.local: String get() = localName ?: tagName.substringAfter(':')

    private fun Element.child(name: String): Element? = children().firstOrNull { it.local == name }

    /** Attribute by local name, whatever its namespace prefix. */
    private fun Element.attr(name: String): String? {
        val attrs = attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if ((a.localName ?: a.nodeName.substringAfter(':')) == name) return a.nodeValue
        }
        return null
    }

    private fun Element.firstDescendant(name: String): Element? {
        for (c in children()) {
            if (c.local == name) return c
            c.firstDescendant(name)?.let { return it }
        }
        return null
    }

    private fun Attributes.byLocal(name: String): String? {
        for (i in 0 until length) if ((getLocalName(i).ifEmpty { getQName(i).substringAfter(':') }) == name) return getValue(i)
        return null
    }

    /** OPC relationships: Id → resolved part name (or raw target when external). */
    private fun readRels(bytes: ByteArray?, baseDir: String): Map<String, Pair<String, Boolean>> {
        if (bytes == null) return emptyMap()
        val out = HashMap<String, Pair<String, Boolean>>()
        for (r in newDom(bytes).documentElement.children()) {
            if (r.local != "Relationship") continue
            val id = r.attr("Id") ?: continue
            val target = r.attr("Target") ?: continue
            val external = r.attr("TargetMode").equals("External", ignoreCase = true)
            out[id] = (if (external) target else resolvePart(baseDir, target)) to external
        }
        return out
    }

    private fun resolvePart(baseDir: String, target: String): String {
        val raw = if (target.startsWith("/")) target.substring(1) else baseDir + target
        val parts = ArrayList<String>()
        for (p in raw.split('/')) when (p) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
            else -> parts.add(p)
        }
        return parts.joinToString("/")
    }

    // ---------------------------------------------------------------- PPTX

    /**
     * PowerPoint (iLovePDF's PowerPoint to PDF): one printed page per slide, in the presentation's slide order. Text
     * boxes become paragraphs (title placeholders become headings) and pictures become images, in reading order (top
     * to bottom, then left to right). Themes, backgrounds, charts and animations are not drawn: the PDF carries the
     * slides' content, readable and searchable, not their design.
     */
    private object Pptx {
        private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        private const val MAX_SLIDES = 500

        fun convert(input: InputStream, title: String): String {
            val zip = readZip(input, "PowerPoint") {
                it == "ppt/presentation.xml" || it == "ppt/_rels/presentation.xml.rels" ||
                    it.startsWith("ppt/slides/") || it.startsWith("ppt/media/") ||
                    ((it.startsWith("ppt/slideLayouts/") || it.startsWith("ppt/slideMasters/")) && (it.endsWith(".xml") || it.endsWith(".rels")))
            }
            val presentation = zip["ppt/presentation.xml"] ?: throw OfficeConversionException("This is not a valid PowerPoint file")
            val rels = readRels(zip["ppt/_rels/presentation.xml.rels"], "ppt/")
            // Slide order is the presentation's list, not the file names (a moved slide keeps its old name).
            val listed = newDom(presentation).documentElement.firstDescendant("sldIdLst")?.children().orEmpty()
                .mapNotNull { slideId -> slideId.getAttributeNS(REL_NS, "id").takeIf { it.isNotEmpty() }?.let { rels[it]?.first } }
                .filter { zip.containsKey(it) }
            val all = listed.ifEmpty {
                zip.keys.filter { Regex("ppt/slides/slide\\d+\\.xml").matches(it) }
                    .sortedBy { it.substringAfter("slide").substringBefore(".xml").toIntOrNull() ?: 0 }
            }
            // Slides past the limit used to be dropped without a word (F211): the PDF now says so on its last page.
            val slides = all.take(MAX_SLIDES)
            if (slides.isEmpty()) return page(title, "$NOTE_OPEN${note(currentNotes().fileEmpty)}$NOTE_CLOSE")

            val sb = StringBuilder()
            val media = MediaSheet()
            val layouts = HashMap<String, Placeholders>()
            slides.forEachIndexed { index, path ->
                if (index > 0) sb.append("<div class=\"pb\"></div>\n")
                sb.append("<section class=\"slide\">\n<p class=\"slide-no\">").append(index + 1).append(" / ").append(slides.size).append("</p>\n")
                val slideRels = readRels(zip["ppt/slides/_rels/${path.substringAfterLast('/')}.rels"], "ppt/slides/")
                val tree = zip[path]?.let { newDom(it).documentElement.firstDescendant("spTree") }
                val layout = slideRels.values.firstOrNull { it.first.startsWith("ppt/slideLayouts/") }?.first
                    ?.let { layouts.getOrPut(it) { layoutPlaceholders(zip, it) } }
                if (tree != null) items(tree, layout).sortedWith(compareBy({ it.y }, { it.x })).forEach { item ->
                    when (item) {
                        is Item.Text -> item.paragraphs.forEach { para ->
                            if (item.title) sb.append("<h2 class=\"slide-title\">").append(esc(para)).append("</h2>\n")
                            else sb.append("<p>").append(esc(para).replace("\n", "<br>")).append("</p>\n")
                        }
                        is Item.Picture -> {
                            val part = slideRels[item.relId]?.takeIf { !it.second }?.first
                            val bytes = part?.let { zip[it] }
                            val mime = if (part != null && bytes != null) imageMime(part, bytes) else null
                            if (bytes != null && mime != null) sb.append("<p>").append(media.img(part, mime, bytes)).append("</p>\n")
                            else sb.append("<p class=\"note\">").append(note(currentNotes().imageNotShown)).append("</p>\n")
                        }
                        // Slide tables were dropped without a word (R94).
                        is Item.Table -> {
                            sb.append("<table class=\"grid\">\n")
                            item.rows.forEach { row ->
                                sb.append("<tr>")
                                row.forEach { cell -> sb.append("<td>").append(esc(cell).replace("\n", "<br>")).append("</td>") }
                                sb.append("</tr>\n")
                            }
                            sb.append("</table>\n")
                        }
                    }
                }
                sb.append("</section>\n")
            }
            if (all.size > slides.size) {
                sb.append(NOTE_OPEN).append(note(currentNotes().slidesTruncated(MAX_SLIDES.toString()))).append("$NOTE_CLOSE\n")
            }
            return page(title, sb, media)
        }

        private sealed class Item(val x: Long, val y: Long) {
            class Text(x: Long, y: Long, val title: Boolean, val paragraphs: List<String>) : Item(x, y)
            class Picture(x: Long, y: Long, val relId: String) : Item(x, y)
            class Table(x: Long, y: Long, val rows: List<List<String>>) : Item(x, y)
        }

        /** Where a layout, and the master behind it, put their placeholders: by number and by kind (F930). */
        private class Placeholders(val byIdx: Map<String, Pair<Long, Long>>, val byType: Map<String, Pair<Long, Long>>)

        private fun kind(type: String?): String = when (type) {
            "ctrTitle" -> "title"
            null, "obj", "subTitle" -> "body"
            else -> type
        }

        private fun ownPosition(shape: Element): Pair<Long, Long>? {
            val off = shape.firstDescendant("off") ?: return null
            return (off.attr("x")?.toLongOrNull() ?: 0L) to (off.attr("y")?.toLongOrNull() ?: 0L)
        }

        private fun layoutPlaceholders(zip: Map<String, ByteArray>, path: String): Placeholders {
            fun placeholders(part: String): List<Element> = zip[part]?.let { bytes ->
                runCatching { newDom(bytes).documentElement.firstDescendant("spTree")?.children() }.getOrNull()
            }.orEmpty().filter { it.local == "sp" && it.firstDescendant("ph") != null }
            val rels = zip["ppt/slideLayouts/_rels/${path.substringAfterLast('/')}.rels"]
            val master = runCatching { readRels(rels, "ppt/slideLayouts/") }.getOrDefault(emptyMap())
                .values.firstOrNull { it.first.startsWith("ppt/slideMasters/") }?.first
            val byType = HashMap<String, Pair<Long, Long>>()
            val byIdx = HashMap<String, Pair<Long, Long>>()
            if (master != null) for (shape in placeholders(master)) {
                byType[kind(shape.firstDescendant("ph")?.attr("type"))] = ownPosition(shape) ?: continue
            }
            for (shape in placeholders(path)) {
                val ph = shape.firstDescendant("ph") ?: continue
                val type = kind(ph.attr("type"))
                val at = ownPosition(shape) ?: byType[type] ?: continue
                ph.attr("idx")?.let { byIdx[it] = at }
                if (type != "body") byType[type] = at
            }
            return Placeholders(byIdx, byType)
        }

        /** Text boxes and pictures anywhere in the shape tree, groups included. */
        private fun items(tree: Element, layout: Placeholders?): List<Item> {
            val out = ArrayList<Item>()
            // F930: a placeholder without a position of its own sits where its layout puts it; it used to count as the
            // top-left corner, so the body came before the title. When the layout does not say either, a title goes first
            // and anything else stays after what comes before it in the file.
            fun position(shape: Element): Pair<Long, Long> {
                ownPosition(shape)?.let { return it }
                val ph = shape.firstDescendant("ph")
                val type = ph?.let { kind(it.attr("type")) }
                return ph?.attr("idx")?.let { layout?.byIdx?.get(it) }
                    ?: type?.let { layout?.byType?.get(it) }
                    ?: if (type == "title") 0L to Long.MIN_VALUE else out.lastOrNull()?.let { it.x to it.y } ?: (0L to 0L)
            }
            fun walk(parent: Element) {
                for (child in parent.children()) when (child.local) {
                    "sp" -> {
                        val body = child.child("txBody") ?: continue
                        val paragraphs = body.children().filter { it.local == "p" }.map { paragraph(it) }.filter { it.isNotBlank() }
                        if (paragraphs.isEmpty()) continue
                        val type = child.firstDescendant("ph")?.attr("type")
                        val (x, y) = position(child)
                        out += Item.Text(x, y, type == "title" || type == "ctrTitle", paragraphs)
                    }
                    "pic" -> {
                        val rel = child.firstDescendant("blip")?.getAttributeNS(REL_NS, "embed")?.takeIf { it.isNotEmpty() } ?: continue
                        val (x, y) = position(child)
                        out += Item.Picture(x, y, rel)
                    }
                    "grpSp" -> walk(child)
                    // F930: newer content sits in a choice, with an older form (often a picture) as the fallback.
                    "AlternateContent" -> {
                        val before = out.size
                        child.child("Choice")?.let { walk(it) }
                        if (out.size == before) child.child("Fallback")?.let { walk(it) }
                    }
                    "graphicFrame" -> {
                        val tbl = child.firstDescendant("tbl") ?: continue
                        val rows = tbl.children().filter { it.local == "tr" }.map { tr ->
                            tr.children().filter { it.local == "tc" && it.attr("hMerge") != "1" && it.attr("vMerge") != "1" }.map { tc ->
                                tc.child("txBody")?.children().orEmpty().filter { it.local == "p" }.map { paragraph(it) }
                                    .filter { it.isNotBlank() }.joinToString("\n")
                            }
                        }.filter { row -> row.any { it.isNotBlank() } }
                        if (rows.isEmpty()) continue
                        val (x, y) = position(child)
                        out += Item.Table(x, y, rows)
                    }
                }
            }
            walk(tree)
            return out
        }

        /** One paragraph's text: its runs and fields in order, line breaks kept. */
        private fun paragraph(p: Element): String = buildString {
            for (part in p.children()) when (part.local) {
                "r", "fld" -> append(part.child("t")?.textContent.orEmpty())
                "br" -> append('\n')
            }
        }.trim()
    }

    // ---------------------------------------------------------------- DOCX

    private object Docx {
        fun convert(input: InputStream, title: String): String {
            val zip = readZip(input, "Word") {
                it == "word/document.xml" || it == "word/styles.xml" || it == "word/numbering.xml" ||
                    it == "word/_rels/document.xml.rels" || it.startsWith("word/media/") || it == "[Content_Types].xml"
            }
            val docBytes = zip["word/document.xml"] ?: throw OfficeConversionException("This is not a valid Word document")
            val ctx = Ctx(
                media = MediaSheet(),
                zip = zip,
                rels = readRels(zip["word/_rels/document.xml.rels"], "word/"),
                styles = readStyles(zip["word/styles.xml"]),
                numbering = readNumbering(zip["word/numbering.xml"]),
                styleNumbers = readStyleNumbers(zip["word/styles.xml"]),
            )
            val body = newDom(docBytes).documentElement.child("body")
                ?: throw OfficeConversionException("The Word document has no body")
            val sb = StringBuilder()
            ctx.blocks(body, sb)
            return page(title, sb, ctx.media)
        }

        /** Heading level per style id (0 = not a heading). */
        private fun readStyles(bytes: ByteArray?): Map<String, Int> {
            if (bytes == null) return emptyMap()
            val out = HashMap<String, Int>()
            for (s in newDom(bytes).documentElement.children()) {
                if (s.local != "style" || s.attr("type") != "paragraph") continue
                val id = s.attr("styleId") ?: continue
                val name = s.child("name")?.attr("val").orEmpty()
                var level = headingLevel(name)
                if (level == 0) {
                    s.child("pPr")?.child("outlineLvl")?.attr("val")?.toIntOrNull()?.let { if (it in 0..5) level = it + 1 }
                }
                if (level > 0) out[id] = level
            }
            return out
        }

        fun headingLevel(name: String): Int {
            val n = name.lowercase().replace(" ", "")
            if (n == "title") return 1
            val m = Regex("^heading([1-9])$").find(n) ?: return 0
            return minOf(6, m.groupValues[1].toInt())
        }

        /** One level of a list: how its number is written ([format]), the text round it ("%1.%2)") and where it starts. */
        private class ListLevel(val format: String, val text: String?, val start: Int, val style: String?) {
            val ordered: Boolean get() = format != "bullet" && format != "none"
        }

        /** A list in use: lists made from the same [family] count on together, unless [restarts] says otherwise. */
        private class ListNumbers(val family: String, val levels: Map<Int, ListLevel>, val restarts: Map<Int, Int>)

        private fun readLevel(l: Element) = ListLevel(
            format = l.child("numFmt")?.attr("val") ?: "bullet",
            text = l.child("lvlText")?.attr("val"),
            start = l.child("start")?.attr("val")?.toIntOrNull() ?: 1,
            style = l.child("pStyle")?.attr("val"),
        )

        private fun readNumbering(bytes: ByteArray?): Map<String, ListNumbers> {
            if (bytes == null) return emptyMap()
            val root = newDom(bytes).documentElement
            val abstract = HashMap<String, Map<Int, ListLevel>>()
            val out = HashMap<String, ListNumbers>()
            for (e in root.children()) if (e.local == "abstractNum") {
                val levels = HashMap<Int, ListLevel>()
                for (l in e.children()) if (l.local == "lvl") levels[l.attr("ilvl")?.toIntOrNull() ?: continue] = readLevel(l)
                abstract[e.attr("abstractNumId") ?: continue] = levels
            }
            for (e in root.children()) if (e.local == "num") {
                val id = e.attr("numId") ?: continue
                val family = e.child("abstractNumId")?.attr("val") ?: continue
                val levels = HashMap(abstract[family].orEmpty())
                val restarts = HashMap<Int, Int>()
                for (o in e.children()) if (o.local == "lvlOverride") {
                    val ilvl = o.attr("ilvl")?.toIntOrNull() ?: continue
                    o.child("lvl")?.let { levels[ilvl] = readLevel(it) }
                    o.child("startOverride")?.attr("val")?.toIntOrNull()?.let { restarts[ilvl] = it }
                }
                out[id] = ListNumbers(family, levels, restarts)
            }
            return out
        }

        /** Paragraph style id → its list and, when it says, the level in it; a style takes both from the one it is based on. */
        private fun readStyleNumbers(bytes: ByteArray?): Map<String, Pair<String, Int?>> {
            if (bytes == null) return emptyMap()
            val own = HashMap<String, Pair<String?, Int?>>()
            val basedOn = HashMap<String, String>()
            for (s in newDom(bytes).documentElement.children()) {
                if (s.local != "style" || s.attr("type") != "paragraph") continue
                val id = s.attr("styleId") ?: continue
                s.child("basedOn")?.attr("val")?.let { basedOn[id] = it }
                val numPr = s.child("pPr")?.child("numPr") ?: continue
                own[id] = numPr.child("numId")?.attr("val") to numPr.child("ilvl")?.attr("val")?.toIntOrNull()
            }
            val out = HashMap<String, Pair<String, Int?>>()
            for (id in own.keys + basedOn.keys) {
                var at: String? = id
                var ilvl: Int? = null
                val seen = HashSet<String>()
                while (at != null && seen.add(at)) {
                    val (num, level) = own[at] ?: (null to null)
                    ilvl = ilvl ?: level
                    if (num != null) { out[id] = num to ilvl; break }
                    at = basedOn[at]
                }
            }
            return out
        }

        /** [value] written in a Word number format; a format not known here is written in plain digits. */
        private fun numberText(value: Int, format: String): String = when (format) {
            "none" -> ""
            "decimalZero" -> value.toString().padStart(2, '0')
            "lowerLetter", "upperLetter" -> if (value !in 1..780) value.toString() else {
                // After z come aa, bb, cc, as Word counts.
                val letters = ('a' + (value - 1) % 26).toString().repeat((value - 1) / 26 + 1)
                if (format == "upperLetter") letters.uppercase(Locale.ROOT) else letters
            }
            "lowerRoman", "upperRoman" -> if (value !in 1..3999) value.toString() else {
                var rest = value
                val roman = buildString {
                    for ((worth, sign) in ROMAN) while (rest >= worth) { append(sign); rest -= worth }
                }
                if (format == "lowerRoman") roman.lowercase(Locale.ROOT) else roman
            }
            else -> value.toString()
        }

        private val ROMAN = listOf(
            1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
            10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
        )

        private class Ctx(
            val media: MediaSheet,
            val zip: Map<String, ByteArray>,
            val rels: Map<String, Pair<String, Boolean>>,
            val styles: Map<String, Int>,
            val numbering: Map<String, ListNumbers>,
            val styleNumbers: Map<String, Pair<String, Int?>>,
        ) {
            /** The last number used at each level of a list family; null where it has not started (F926). */
            private val counters = HashMap<String, Array<Int?>>()
            private val restarted = HashSet<String>()

            /** Counts [level] of the list [numId] on by one and returns its new number. */
            private fun nextNumber(numId: String, list: ListNumbers, level: Int): Int {
                val counts = counters.getOrPut(list.family) { arrayOfNulls(9) }
                // A list told to start again does so once, at its first paragraph.
                if (list.restarts.isNotEmpty() && restarted.add(numId)) list.restarts.keys.forEach { if (it in 0..8) counts[it] = null }
                val value = counts[level]?.plus(1) ?: list.restarts[level] ?: list.levels[level]?.start ?: 1
                counts[level] = value
                for (deeper in level + 1..8) counts[deeper] = null
                return value
            }

            /** What Word prints before the paragraph, such as "2.1." or "(b)". */
            private fun label(list: ListNumbers, level: Int): String {
                val counts = counters[list.family] ?: return ""
                val text = list.levels[level]?.text ?: "%${level + 1}."
                return LEVEL_MARK.replace(text) { mark ->
                    val at = mark.groupValues[1].toInt() - 1
                    val part = list.levels[at]
                    numberText(counts[at] ?: list.restarts[at] ?: part?.start ?: 1, part?.format ?: "decimal")
                }.trim()
            }

            fun blocks(container: Element, out: StringBuilder) {
                val lists = ArrayList<String>()
                // The number the page would give the next item of the list open at each depth.
                val expected = IntArray(10)
                fun closeTo(depth: Int) {
                    while (lists.size > depth) out.append("</li></").append(lists.removeAt(lists.size - 1)).append(">\n")
                }
                fun walk(parent: Element) {
                    for (e in parent.children()) when (e.local) {
                        "p" -> paragraph(e, out, lists, expected, ::closeTo)
                        "tbl" -> { closeTo(0); table(e, out) }
                        "sdt" -> e.child("sdtContent")?.let { walk(it) }
                        // moveTo: where text moved with Track changes stands now ("moveFrom", its old place, is left out as a deletion is).
                        "customXml", "ins", "moveTo", "smartTag" -> walk(e)
                        "AlternateContent" -> (e.child("Choice") ?: e.child("Fallback"))?.let { walk(it) }
                        else -> Unit
                    }
                }
                walk(container)
                closeTo(0)
            }

            private fun paragraph(p: Element, out: StringBuilder, lists: ArrayList<String>, expected: IntArray, closeTo: (Int) -> Unit) {
                val pPr = p.child("pPr")
                val styleId = pPr?.child("pStyle")?.attr("val")
                val level = styleId?.let { styles[it] ?: headingLevel(it) } ?: 0
                val align = when (pPr?.child("jc")?.attr("val")) {
                    "center" -> "center"
                    "right", "end" -> "right"
                    "both", "distribute", "lowKashida", "mediumKashida", "highKashida", "thaiDistribute" -> "justify"
                    else -> null
                }
                val numPr = pPr?.child("numPr")
                // F926: the numbers were lost on numbered headings and on lists kept in a style, and every list started at 1
                // again after an ordinary paragraph, so "see clause 7" pointed at nothing.
                val fromStyle = styleId?.let { styleNumbers[it] }
                val numId = (numPr?.child("numId")?.attr("val") ?: fromStyle?.first)?.takeIf { it != "0" }
                val list = numId?.let { numbering[it] }
                val ilvl = (
                    numPr?.child("ilvl")?.attr("val")?.toIntOrNull() ?: fromStyle?.second
                        ?: list?.levels?.entries?.firstOrNull { styleId != null && it.value.style == styleId }?.key ?: 0
                ).coerceIn(0, 8)
                val ordered = list?.levels?.get(ilvl)?.ordered == true
                // A bullet counts too: numbers below it start again.
                val number = if (numId != null && list != null) nextNumber(numId, list, ilvl) else 0
                val label = if (list != null && ordered) label(list, ilvl) else ""
                val isList = level == 0 && numId != null
                val tag = if (level > 0) "h$level" else if (isList) "li" else "p"
                val attrs = if (align != null) " style=\"text-align:$align\"" else ""

                if (pPr?.child("pageBreakBefore")?.let { on(it) } == true) {
                    closeTo(0); out.append("<div class=\"pb\"></div>\n")
                }
                val pieces = ArrayList<StringBuilder>().apply { add(StringBuilder()) }
                inline(p, pieces)

                if (isList) {
                    val lt = if (ordered) "ol" else "ul"
                    closeTo(ilvl + 1)
                    if (lists.size == ilvl + 1 && lists[ilvl] != lt) closeTo(ilvl)
                    if (lists.size == ilvl + 1) out.append("</li>\n")
                    while (lists.size < ilvl + 1) {
                        out.append('<').append(lt).append(">\n")
                        lists.add(lt)
                        expected[lists.size - 1] = 1
                        if (lists.size < ilvl + 1) out.append("<li style=\"list-style:none\">")
                    }
                    // "1.", "2." are the page's own numbers; any other label ("2.1", "(b)", "iv.") is written out.
                    val plain = !ordered || label == "$number."
                    val styles = listOfNotNull("text-align:$align".takeIf { align != null }, "list-style:none".takeIf { !plain })
                    out.append("<li")
                    if (ordered && plain && number != expected[ilvl]) out.append(" value=\"").append(number).append('"')
                    if (ordered) expected[ilvl] = number + 1
                    if (styles.isNotEmpty()) out.append(" style=\"").append(styles.joinToString(";")).append('"')
                    out.append('>')
                    if (!plain && label.isNotEmpty()) out.append(esc(label)).append(' ')
                    pieces.forEachIndexed { i, s ->
                        if (i > 0) out.append("<div class=\"pb\"></div>")
                        out.append(s)
                    }
                    return
                }
                closeTo(0)
                pieces.forEachIndexed { i, s ->
                    if (i > 0) out.append("<div class=\"pb\"></div>\n")
                    if (s.isEmpty() && i > 0) return@forEachIndexed
                    out.append('<').append(tag).append(attrs).append('>')
                    if (i == 0 && label.isNotEmpty()) out.append(esc(label)).append(' ')
                    if (s.isBlank()) out.append("&nbsp;") else out.append(s)
                    out.append("</").append(tag).append(">\n")
                }
            }

            private fun on(e: Element): Boolean = when (e.attr("val")?.lowercase()) {
                null, "true", "1", "on" -> true
                else -> false
            }

            /** Paragraph content; a page break starts a new piece. */
            private fun inline(parent: Element, pieces: ArrayList<StringBuilder>) {
                for (e in parent.children()) {
                    val cur = pieces.last()
                    when (e.local) {
                        "r" -> run(e, pieces)
                        "hyperlink" -> {
                            val href = e.attr("id")?.let { rels[it]?.first } ?: e.attr("anchor")?.let { "#$it" }
                            val inner = ArrayList<StringBuilder>().apply { add(StringBuilder()) }
                            inline(e, inner)
                            cur.append("<span class=\"link\"")
                            if (href != null) cur.append(" title=\"").append(esc(href)).append('"')
                            cur.append('>').append(inner.joinToString("")).append("</span>")
                        }
                        "ins", "moveTo", "smartTag", "customXml", "fldSimple", "bdo", "dir" -> inline(e, pieces)
                        "sdt" -> e.child("sdtContent")?.let { inline(it, pieces) }
                        "AlternateContent" -> (e.child("Choice") ?: e.child("Fallback"))?.let { inline(it, pieces) }
                        else -> Unit // del, moveFrom, bookmarks, proofing marks, comments …
                    }
                }
            }

            private fun run(r: Element, pieces: ArrayList<StringBuilder>) {
                val rPr = r.child("rPr")
                fun flag(name: String) = rPr?.child(name)?.let { on(it) } ?: false
                val bold = flag("b")
                val italic = flag("i")
                val underline = rPr?.child("u")?.attr("val").let { it != null && it != "none" }
                val strike = flag("strike") || flag("dstrike")
                val va = rPr?.child("vertAlign")?.attr("val")
                val open = StringBuilder()
                val close = StringBuilder()
                fun wrap(t: String) { open.append('<').append(t).append('>'); close.insert(0, "</$t>") }
                if (bold) wrap("strong")
                if (italic) wrap("em")
                if (underline) wrap("u")
                if (strike) wrap("s")
                if (va == "superscript") wrap("sup") else if (va == "subscript") wrap("sub")

                var buf = StringBuilder()
                fun flush() {
                    if (buf.isNotEmpty()) pieces.last().append(open).append(buf).append(close)
                    buf = StringBuilder()
                }
                for (c in r.children()) when (c.local) {
                    "t" -> escInto(buf, c.textContent)
                    "tab", "ptab" -> buf.append("&emsp;")
                    "br" -> if (c.attr("type") == "page") { flush(); pieces.add(StringBuilder()) } else buf.append("<br>")
                    "cr" -> buf.append("<br>")
                    "noBreakHyphen" -> buf.append('-')
                    "drawing", "pict", "object" -> { flush(); image(c)?.let { pieces.last().append(it) }; textBox(c)?.let { pieces.last().append(it) } }
                    "AlternateContent" -> {
                        flush()
                        val alt = c.child("Choice") ?: c.child("Fallback")
                        alt?.let { a -> a.children().firstOrNull { it.local == "drawing" || it.local == "pict" } }?.let { holder ->
                            image(holder)?.let { pieces.last().append(it) }
                            textBox(holder)?.let { pieces.last().append(it) }
                        }
                    }
                    else -> Unit
                }
                flush()
            }

            /** The text inside a text box or a shape with text (R94: it vanished, only pictures were read from drawings). */
            private fun textBox(holder: Element): String? {
                val content = holder.firstDescendant("txbxContent") ?: return null
                val inner = StringBuilder()
                blocks(content, inner)
                return if (inner.isBlank()) null else "<div class=\"textbox\">$inner</div>"
            }

            private fun image(holder: Element): String? {
                val blip = holder.firstDescendant("blip")
                val relId = blip?.attr("embed") ?: holder.firstDescendant("imagedata")?.attr("id") ?: return null
                val (part, external) = rels[relId] ?: return null
                if (external) return null
                val bytes = zip[part] ?: return null
                val mime = imageMime(part, bytes) ?: return "<span class=\"note\">${note(currentNotes().imageNotShown)}</span>"
                val cx = holder.firstDescendant("extent")?.attr("cx")?.toLongOrNull()
                val width = cx?.let { (it / EMU_PER_PX).toInt() }?.takeIf { it > 0 }
                val style = if (width != null) " style=\"width:${width}px;max-width:100%;height:auto\"" else ""
                return media.img(part, mime, bytes, style)
            }

            private companion object {
                val LEVEL_MARK = Regex("%([1-9])")
            }

            private class Cell(val html: String, val colspan: Int, var rowspan: Int, val col: Int)

            private fun table(tbl: Element, out: StringBuilder) {
                val rows = ArrayList<List<Cell>>()
                val openMerges = HashMap<Int, Cell>()
                for (tr in tbl.children()) {
                    if (tr.local != "tr") continue
                    val cells = ArrayList<Cell>()
                    var col = tr.child("trPr")?.child("gridBefore")?.attr("val")?.toIntOrNull() ?: 0
                    for (tc in tcs(tr)) {
                        val tcPr = tc.child("tcPr")
                        val span = (tcPr?.child("gridSpan")?.attr("val")?.toIntOrNull() ?: 1).coerceIn(1, 1000)
                        val vMerge = tcPr?.child("vMerge")
                        if (vMerge != null && vMerge.attr("val") != "restart" && openMerges[col] != null) {
                            openMerges[col]!!.rowspan++
                        } else {
                            val sb = StringBuilder()
                            blocks(tc, sb)
                            val cell = Cell(sb.toString(), span, 1, col)
                            cells.add(cell)
                            if (vMerge != null) openMerges[col] = cell else openMerges.remove(col)
                        }
                        col += span
                    }
                    rows.add(cells)
                }
                out.append("<table class=\"grid\">\n")
                for (row in rows) {
                    out.append("<tr>")
                    for (c in row) {
                        out.append("<td")
                        if (c.colspan > 1) out.append(" colspan=\"").append(c.colspan).append('"')
                        if (c.rowspan > 1) out.append(" rowspan=\"").append(c.rowspan).append('"')
                        out.append('>').append(c.html).append("</td>")
                    }
                    out.append("</tr>\n")
                }
                out.append(HTML_TABLE_CLOSE)
            }

            private fun tcs(tr: Element): List<Element> = tr.children().flatMap {
                when (it.local) {
                    "tc" -> listOf(it)
                    "sdt" -> it.child("sdtContent")?.let { c -> tcs(c) } ?: emptyList()
                    "customXml" -> tcs(it)
                    else -> emptyList()
                }
            }
        }
    }

    // ---------------------------------------------------------------- XLSX

    private object Xlsx {
        fun convert(input: InputStream, title: String): String {
            val zip = readZip(input, "Excel") {
                it == "xl/workbook.xml" || it == "xl/_rels/workbook.xml.rels" || it == "xl/sharedStrings.xml" ||
                    it == "xl/styles.xml" || it.startsWith("xl/worksheets/")
            }
            val wb = zip["xl/workbook.xml"] ?: throw OfficeConversionException("This is not a valid Excel workbook")
            val rels = readRels(zip["xl/_rels/workbook.xml.rels"], "xl/")
            val shared = sharedStrings(zip["xl/sharedStrings.xml"])
            // Which cell styles show a date or a time (R94: dates printed as day numbers such as 45292).
            val formats = runCatching { cellFormats(zip["xl/styles.xml"]) }.getOrDefault(Formats(emptyMap(), emptyMap()))
            val wbDom = newDom(wb).documentElement
            val date1904 = wbDom.child("workbookPr")?.attr("date1904")?.let { it == "1" || it == "true" } == true
            val sb = StringBuilder()
            var budget = MAX_CELLS
            var truncated = false
            val sheetsEl = wbDom.child("sheets")
            for (s in sheetsEl?.children().orEmpty()) {
                if (s.local != "sheet") continue
                if (s.attr("state")?.let { it == "hidden" || it == "veryHidden" } == true) continue
                val part = rels[s.attr("id") ?: continue]?.first ?: continue
                val bytes = zip[part] ?: continue
                if (budget <= 0) { truncated = true; break }
                val sheet = readSheet(bytes, shared, budget, formats, date1904)
                if (sheet.cells.isEmpty()) { truncated = truncated || sheet.truncated; continue }
                val used = render(s.attr("name") ?: "Sheet", sheet, budget, sb)
                budget -= used.first
                truncated = truncated || sheet.truncated || used.second
            }
            if (truncated) {
                val cells = String.format(Locale.ROOT, "%,d", MAX_CELLS)
                sb.append(NOTE_OPEN).append(note(currentNotes().workbookTruncated(cells))).append("$NOTE_CLOSE\n")
            }
            if (sb.isEmpty()) sb.append(NOTE_OPEN).append(note(currentNotes().workbookEmpty)).append(NOTE_CLOSE)
            return page(title, sb)
        }

        private fun sharedStrings(bytes: ByteArray?): List<String> {
            if (bytes == null) return emptyList()
            val out = ArrayList<String>()
            sax(bytes, object : DefaultHandler() {
                var cur: StringBuilder? = null
                var inT = false
                var phonetic = 0
                override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                    when (local.ifEmpty { q.substringAfter(':') }) {
                        "si" -> cur = StringBuilder()
                        "rPh" -> phonetic++
                        "t" -> inT = phonetic == 0
                    }
                }
                override fun endElement(uri: String, local: String, q: String) {
                    when (local.ifEmpty { q.substringAfter(':') }) {
                        "si" -> { out.add(cur?.toString().orEmpty()); cur = null }
                        "rPh" -> phonetic--
                        "t" -> inT = false
                    }
                }
                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inT) cur?.appendRange(ch, start, start + length)
                }
            })
            return out
        }

        class Sheet(val cells: Map<Int, Map<Int, String>>, val merges: List<IntArray>, val truncated: Boolean)

        /** Column letters of a cell reference ("AA7") → 0-based index; -1 when absent. */
        fun columnIndex(ref: String): Int {
            var n = 0
            var seen = false
            for (c in ref) {
                val u = c.uppercaseChar()
                if (u in 'A'..'Z') { n = n * 26 + (u - 'A' + 1); seen = true; if (n > 1_000_000) return -1 } else break
            }
            return if (seen) n - 1 else -1
        }

        private fun rowIndex(ref: String): Int = ref.dropWhile { it.isLetter() }.toIntOrNull()?.minus(1) ?: -1

        private fun readSheet(bytes: ByteArray, shared: List<String>, budget: Int, formats: Formats, date1904: Boolean): Sheet {
            val cells = TreeMap<Int, TreeMap<Int, String>>()
            val merges = ArrayList<IntArray>()
            var count = 0
            var truncated = false
            sax(bytes, object : DefaultHandler() {
                var row = -1
                var col = -1
                var type: String? = null
                var style = 0
                var text: StringBuilder? = null
                var value: String? = null
                var inline = StringBuilder()
                var inIs = false
                var phonetic = 0
                override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                    when (local.ifEmpty { q.substringAfter(':') }) {
                        "row" -> { row = a.byLocal("r")?.toIntOrNull()?.minus(1) ?: (row + 1); col = -1 }
                        "c" -> {
                            val ref = a.byLocal("r")
                            col = ref?.let { columnIndex(it) }?.takeIf { it >= 0 } ?: (col + 1)
                            if (ref != null) rowIndex(ref).takeIf { it >= 0 }?.let { row = it }
                            type = a.byLocal("t"); value = null; inline = StringBuilder(); inIs = false
                            style = a.byLocal("s")?.toIntOrNull() ?: 0
                        }
                        "v" -> text = StringBuilder()
                        "is" -> inIs = true
                        "rPh" -> phonetic++
                        "t" -> if (inIs && phonetic == 0) text = StringBuilder()
                        "mergeCell" -> a.byLocal("ref")?.let { ref ->
                            val parts = ref.split(':')
                            if (parts.size == 2) {
                                val r0 = rowIndex(parts[0]); val c0 = columnIndex(parts[0])
                                val r1 = rowIndex(parts[1]); val c1 = columnIndex(parts[1])
                                if (r0 >= 0 && c0 >= 0 && r1 >= r0 && c1 >= c0) merges.add(intArrayOf(r0, c0, r1, c1))
                            }
                        }
                    }
                }
                override fun endElement(uri: String, local: String, q: String) {
                    when (local.ifEmpty { q.substringAfter(':') }) {
                        "v" -> { value = text?.toString(); text = null }
                        "t" -> if (inIs && text != null) { inline.append(text); text = null }
                        "rPh" -> phonetic--
                        "c" -> {
                            val shown = when (type) {
                                "s" -> value?.trim()?.toIntOrNull()?.let { shared.getOrNull(it) }
                                "inlineStr" -> inline.toString()
                                "b" -> when (value?.trim()) { "1" -> "TRUE"; "0" -> "FALSE"; else -> value }
                                "str", "e", "d" -> value
                                else -> value?.trim()?.let { raw ->
                                    formats.dates[style]?.let { kind -> excelDate(raw, kind, date1904) }
                                        ?: formats.percents[style]?.let { decimals -> percent(raw, decimals) }
                                        ?: plainNumber(raw)
                                }
                            }
                            if (!shown.isNullOrEmpty() && row >= 0 && col >= 0) {
                                if (count >= budget) { truncated = true; throw StopParsing() }
                                cells.getOrPut(row) { TreeMap() }[col] = shown
                                count++
                            }
                        }
                    }
                }
                override fun characters(ch: CharArray, start: Int, length: Int) {
                    text?.appendRange(ch, start, start + length)
                }
            })
            return Sheet(cells, merges, truncated)
        }

        /**
         * A stored number as a person would write it: rounded to 15 significant digits, as Excel shows it, so a
         * formula's 2.9999999999999996 reads 3 and 1E-3 reads 0.001. Text that is not a number is left alone.
         */
        internal fun plainNumber(raw: String): String {
            val number = raw.toBigDecimalOrNull() ?: return raw
            return runCatching {
                number.round(MathContext(15)).stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }
            }.getOrDefault(raw)
        }

        enum class DateKind { DATE, TIME, DATE_TIME }

        /** Cell style index → what kind of date it shows, and → the decimals of a per cent (fewest to most). */
        private class Formats(val dates: Map<Int, DateKind>, val percents: Map<Int, IntRange>)

        /** Reads the number formats of the cell styles in styles.xml. */
        private fun cellFormats(bytes: ByteArray?): Formats {
            if (bytes == null) return Formats(emptyMap(), emptyMap())
            val custom = HashMap<Int, String>()
            val xfs = ArrayList<Int>()
            sax(bytes, object : DefaultHandler() {
                var inCellXfs = false
                override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                    when (local.ifEmpty { q.substringAfter(':') }) {
                        "numFmt" -> a.byLocal("numFmtId")?.toIntOrNull()?.let { id -> custom[id] = a.byLocal("formatCode").orEmpty() }
                        "cellXfs" -> inCellXfs = true
                        "xf" -> if (inCellXfs) xfs += a.byLocal("numFmtId")?.toIntOrNull() ?: 0
                    }
                }
                override fun endElement(uri: String, local: String, q: String) {
                    if (local.ifEmpty { q.substringAfter(':') } == "cellXfs") inCellXfs = false
                }
            })
            val out = HashMap<Int, DateKind>()
            val percents = HashMap<Int, IntRange>()
            xfs.forEachIndexed { index, fmt ->
                dateKind(fmt, custom[fmt])?.let { out[index] = it } ?: percentDecimals(fmt, custom[fmt])?.let { percents[index] = it }
            }
            return Formats(out, percents)
        }

        /** The format's codes alone: without quoted text, escaped characters and [colour] or [$-locale] parts. */
        private fun bareCode(code: String): String = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\\\."), "")
            .replace(Regex("\\[(?![hms]+\\])[^\\]]*\\]", RegexOption.IGNORE_CASE), "").lowercase()

        /** F931: the fewest and most decimals a per cent format shows ("0.0#%" is 1 to 2); null for any other format. */
        internal fun percentDecimals(numFmtId: Int, code: String?): IntRange? {
            val bare = when (numFmtId) {
                9 -> "0%"
                10 -> "0.00%"
                else -> bareCode(code ?: return null).substringBefore(';')
            }
            if ('%' !in bare) return null
            val decimals = bare.substringAfter('.', "").takeWhile { it == '0' || it == '#' || it == '?' }
            return decimals.count { it == '0' }..decimals.length
        }

        /** 0.256 as "25.6%": the stored share times a hundred, rounded as the cell shows it. */
        internal fun percent(raw: String, decimals: IntRange): String? {
            var number = raw.toBigDecimalOrNull()?.movePointRight(2)?.setScale(decimals.last, RoundingMode.HALF_UP) ?: return null
            while (number.scale() > decimals.first && number.unscaledValue().mod(BigInteger.TEN).signum() == 0) number = number.setScale(number.scale() - 1)
            return number.toPlainString() + "%"
        }

        /** Built-in formats 14 to 22 and 45 to 47 are dates and times; a custom one is when it has y, d, h or s codes. */
        internal fun dateKind(numFmtId: Int, code: String?): DateKind? {
            when (numFmtId) {
                in 14..17 -> return DateKind.DATE
                in 18..21, in 45..47 -> return DateKind.TIME
                22 -> return DateKind.DATE_TIME
            }
            if (code == null) return null
            val bare = bareCode(code)
            val date = bare.any { it == 'y' || it == 'd' }
            val time = bare.any { it == 'h' || it == 's' }
            return when {
                date && time -> DateKind.DATE_TIME
                date -> DateKind.DATE
                time -> DateKind.TIME
                else -> null
            }
        }

        /** An Excel day number as a date or time in the phone's own short format; null when [raw] is not a number. */
        internal fun excelDate(raw: String, kind: DateKind, date1904: Boolean): String? {
            val serial = raw.toDoubleOrNull() ?: return null
            if (serial < 0 || serial > 2_958_465) return null // after 9999-12-31
            var days = floor(serial).toLong()
            var seconds = Math.round((serial - days) * 86_400.0)
            if (seconds >= 86_400) { days++; seconds -= 86_400 }
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT)
            cal.clear()
            // 1900 system: day 1 is 1900-01-01 and Excel counts a 29 February 1900 that never was, so counting from
            // 1899-12-30 gives the right date from March 1900 on. 1904 system: day 0 is 1904-01-01.
            if (date1904) cal.set(1904, Calendar.JANUARY, 1) else cal.set(1899, Calendar.DECEMBER, 30)
            cal.add(Calendar.DAY_OF_MONTH, days.toInt())
            cal.add(Calendar.SECOND, seconds.toInt())
            val locale = Locale.getDefault()
            val format = when (kind) {
                DateKind.DATE -> DateFormat.getDateInstance(DateFormat.SHORT, locale)
                DateKind.TIME -> DateFormat.getTimeInstance(DateFormat.SHORT, locale)
                DateKind.DATE_TIME -> DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
            }
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(cal.time)
        }

        /** Returns (cells rendered, truncated). */
        private fun render(name: String, sheet: Sheet, budget: Int, sb: StringBuilder): Pair<Int, Boolean> {
            val rows = sheet.cells.keys
            val minRow = rows.first()
            val maxRow = rows.last()
            val minCol = sheet.cells.values.minOf { it.keys.first() }
            val maxCol = sheet.cells.values.maxOf { it.keys.last() }
            // F931: one stray value far to the right or far down made every row that wide, and the empty cells used up the
            // limit, so real rows were dropped. When the whole block is too big, only the rows and columns that hold
            // something are drawn; a sheet that fits keeps its empty ones.
            val sparse = (maxRow - minRow + 1L) * (maxCol - minCol + 1L) > budget
            val rowList = TreeSet<Int>().apply { if (sparse) addAll(rows) else addAll(minRow..maxRow) }
            val colList = TreeSet<Int>().apply { if (sparse) sheet.cells.values.forEach { addAll(it.keys) } else addAll(minCol..maxCol) }
            val width = colList.size
            val covered = HashSet<Long>()
            val spans = HashMap<Long, IntArray>()
            fun key(r: Int, c: Int) = r.toLong() shl 32 or c.toLong()
            for (m in sheet.merges) {
                val r0 = maxOf(m[0], minRow); val c0 = maxOf(m[1], minCol)
                val r1 = minOf(m[2], maxRow); val c1 = minOf(m[3], maxCol)
                if (r0 != m[0] || c0 != m[1] || r1 < r0 || c1 < c0) continue
                if ((r1 - r0 + 1).toLong() * (c1 - c0 + 1) > MAX_CELLS) continue
                if (r0 !in rowList || c0 !in colList) continue
                spans[key(r0, c0)] = intArrayOf(rowList.subSet(r0, r1 + 1).size, colList.subSet(c0, c1 + 1).size)
                for (r in r0..r1) for (c in c0..c1) if (r != r0 || c != c0) covered.add(key(r, c))
                // Each merge was capped, their number was not: thousands of merges over a sparse sheet filled memory.
                if (covered.size > MAX_CELLS) break
            }
            sb.append("<h2>").append(esc(name)).append("</h2>\n<table class=\"grid\">\n")
            var used = 0
            var truncated = false
            for (r in rowList) {
                if (used + width > budget) { truncated = true; break }
                val row = sheet.cells[r]
                sb.append("<tr>")
                for (c in colList) {
                    if (key(r, c) in covered) continue
                    sb.append("<td")
                    spans[key(r, c)]?.let {
                        if (it[0] > 1) sb.append(" rowspan=\"").append(it[0]).append('"')
                        if (it[1] > 1) sb.append(" colspan=\"").append(it[1]).append('"')
                    }
                    sb.append('>')
                    row?.get(c)?.let { escInto(sb, it) }
                    sb.append("</td>")
                }
                sb.append("</tr>\n")
                used += width
            }
            sb.append(HTML_TABLE_CLOSE)
            return used to truncated
        }
    }

    // ---------------------------------------------------------------- TEXT and CSV

    private fun textToHtml(input: InputStream, title: String): String {
        val (bytes, more) = readCapped(input, MAX_TEXT_BYTES)
        val sb = StringBuilder("<pre>")
        escInto(sb, decodeText(bytes))
        sb.append("</pre>")
        if (more) sb.append("\n$NOTE_OPEN").append(note(currentNotes().fileTooLong)).append(NOTE_CLOSE)
        return page(title, sb)
    }

    internal fun parseCsv(text: String, maxCells: Int = Int.MAX_VALUE): Pair<List<List<String>>, Boolean> {
        val firstLine = text.substringBefore('\n')
        val commas = firstLine.count { it == ',' }
        val semis = firstLine.count { it == ';' }
        val tabs = firstLine.count { it == '\t' }
        val sep = when {
            tabs > commas && tabs > semis -> '\t'
            semis > commas -> ';'
            else -> ','
        }
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var count = 0
        var i = if (text.startsWith('\uFEFF')) 1 else 0
        var quoted = false
        var fieldStarted = false
        fun endField() { row.add(field.toString()); field.setLength(0); fieldStarted = false; count++ }
        fun endRow() {
            endField()
            if (!(row.size == 1 && row[0].isEmpty())) rows.add(row)
            row = ArrayList()
        }
        while (i < text.length) {
            if (count >= maxCells) return rows to true
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { field.append('"'); i++ } else quoted = false
                } else field.append(c)
            } else when (c) {
                '"' -> if (field.isEmpty() && !fieldStarted) { quoted = true; fieldStarted = true } else field.append(c)
                sep -> endField()
                '\r' -> { endRow(); if (i + 1 < text.length && text[i + 1] == '\n') i++ }
                '\n' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty() || fieldStarted) endRow()
        return rows to false
    }

    private fun csvToHtml(input: InputStream, title: String): String {
        val (bytes, more) = readCapped(input, MAX_TEXT_BYTES)
        val (rows, capped) = parseCsv(decodeText(bytes), MAX_CELLS)
        val width = rows.maxOfOrNull { it.size } ?: 0
        // F787: one very wide row must not pad every short row to its width; past this many, short rows end early.
        var padding = MAX_CELLS
        val sb = StringBuilder()
        if (rows.isEmpty()) sb.append("<p class=\"note\">").append(note(currentNotes().fileEmpty)).append("</p>")
        else {
            sb.append("<table class=\"grid\">\n")
            rows.forEachIndexed { r, row ->
                val cell = if (r == 0) "th" else "td"
                if (r == 0) sb.append("<thead>")
                if (r == 1) sb.append("<tbody>")
                sb.append("<tr>")
                val missing = min(width - row.size, padding)
                padding -= missing
                for (c in 0 until row.size + missing) {
                    sb.append('<').append(cell).append('>')
                    row.getOrNull(c)?.let { escInto(sb, it) }
                    sb.append("</").append(cell).append('>')
                }
                sb.append("</tr>")
                if (r == 0) sb.append("</thead>")
                sb.append('\n')
            }
            if (rows.size > 1) sb.append("</tbody>")
            sb.append(HTML_TABLE_CLOSE)
        }
        if (capped || more) {
            val cells = String.format(Locale.ROOT, "%,d", MAX_CELLS)
            sb.append(NOTE_OPEN).append(note(currentNotes().fileTruncated(cells))).append(NOTE_CLOSE)
        }
        return page(title, sb)
    }

    // ---------------------------------------------------------------- HTML and MHTML

    private object Html {
        private val OPT = setOf(RegexOption.IGNORE_CASE)
        private val dangerousBlocks = listOf("script", "iframe", "object", "embed", "applet", "frameset", "frame", "noscript", "template")
            .map { Regex("<$it\\b(?:\"[^\"]*\"|'[^']*'|[^'\">]++)*+>[\\s\\S]*?</$it\\s*>", OPT) }
        private val dangerousTags = Regex(
            "</?(?:script|iframe|object|embed|applet|frameset|frame|base|link|portal)\\b(?:\"[^\"]*\"|'[^']*'|[^'\">]++)*+>", OPT,
        )
        private val unclosedScript = Regex("<script\\b[\\s\\S]*$", OPT)
        private val metaTag = Regex("<meta\\b(?:\"[^\"]*\"|'[^']*'|[^'\">]++)*+>", OPT)
        private val doctype = Regex("<!doctype[^>]*>", OPT)
        private val tag = Regex("<([a-zA-Z][a-zA-Z0-9:_-]*)((?:\"[^\"]*\"|'[^']*'|[^'\">]++)*+)>")
        private val attr = Regex("([^\\s\"'>/=]+)(\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s\"'>]+))?")
        private val looseTag = Regex("<[a-zA-Z][^>]*+>")
        private val looseOn = Regex("([\\s/\"'])on[a-zA-Z_-]+\\s*=", OPT)
        private val urlAttrs = setOf("href", "src", "action", "formaction", "xlink:href", "background", "poster", "data", "srcdoc", "lowsrc", "dynsrc")
        private val headOpen = Regex("<head\\b[^>]*>", OPT)
        private val htmlOpen = Regex("<html\\b[^>]*>", OPT)
        private val titleTag = Regex("<title\\b", OPT)

        fun convert(input: InputStream, title: String): String {
            val (bytes, _) = readCapped(input, MAX_HTML_BYTES)
            val latin = String(bytes, 0, minOf(bytes.size, 8192), Charsets.ISO_8859_1)
            val html = if (isMhtml(latin)) Mhtml.html(String(bytes, Charsets.ISO_8859_1))
            else {
                val declared = Regex("<meta[^>]+charset\\s*=\\s*[\"']?([A-Za-z0-9_.:-]+)", OPT).find(latin)?.groupValues?.get(1)
                decodeText(bytes, charsetOr(declared, null))
            }
            return wrap(sanitise(html), title)
        }

        private fun isMhtml(head: String): Boolean {
            val headers = head.substringBefore("\r\n\r\n").substringBefore("\n\n")
            return !headers.trimStart().startsWith("<") &&
                Regex("^content-type:\\s*multipart/related", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)).containsMatchIn(headers)
        }

        fun sanitise(src: String): String {
            var s = src.replace(Regex("<!--[\\s\\S]*?-->"), "")
            for (r in dangerousBlocks) s = r.replace(s, "")
            s = dangerousTags.replace(s, "")
            s = unclosedScript.replace(s, "")
            s = metaTag.replace(s) { m ->
                val t = m.value.lowercase()
                if ("http-equiv" in t || "charset" in t) "" else m.value
            }
            s = doctype.replace(s, "")
            s = tag.replace(s) { m -> cleanTag(m.groupValues[1], m.groupValues[2]) }
            // Fallback for malformed tags the strict pattern could not parse (e.g. an unbalanced quote).
            return looseTag.replace(s) { m -> looseOn.replace(m.value, "$1data-x-on=") }
        }

        private fun cleanTag(name: String, attrs: String): String {
            val sb = StringBuilder("<").append(name)
            for (a in attr.findAll(attrs)) {
                val an = a.groupValues[1].lowercase()
                if (an.startsWith("on") || an == "/" || an == "formaction" || an == "srcdoc") continue
                val rawVal = a.groupValues[2].substringAfter('=', "").trim().trim('"', '\'')
                if (an in urlAttrs || an == "style") {
                    val v = decodeEntities(rawVal).filter { it > ' ' }.lowercase()
                    if (Regex("(javascript|vbscript|livescript|data:text/html|expression\\()").containsMatchIn(v) &&
                        !(an == "src" && v.startsWith("data:image/"))
                    ) continue
                }
                sb.append(' ').append(a.value.trim())
            }
            if (attrs.trimEnd().endsWith("/")) sb.append(" /")
            return sb.append('>').toString()
        }

        private fun decodeEntities(s: String): String =
            Regex("&#(x[0-9a-fA-F]+|[0-9]+);?|&(colon|tab|newline);", OPT).replace(s) { m ->
                val g = m.groupValues[1]
                when {
                    g.isEmpty() -> when (m.groupValues[2].lowercase()) { "colon" -> ":"; else -> "" }
                    g[0] == 'x' || g[0] == 'X' -> g.substring(1).toIntOrNull(16)?.let { String(Character.toChars(it.coerceIn(0, 0x10FFFF))) } ?: ""
                    else -> g.toIntOrNull()?.let { String(Character.toChars(it.coerceIn(0, 0x10FFFF))) } ?: ""
                }
            }

        private fun wrap(html: String, title: String): String {
            val headExtra = headTags(title).let { if (titleTag.containsMatchIn(html)) it.replace(Regex("<title>[\\s\\S]*?</title>\n"), "") else it }
            headOpen.find(html)?.let { m ->
                return "<!doctype html>\n" + html.substring(0, m.range.last + 1) + "\n" + headExtra + html.substring(m.range.last + 1)
            }
            htmlOpen.find(html)?.let { m ->
                return "<!doctype html>\n" + html.substring(0, m.range.last + 1) + "\n<head>\n" + headExtra + "</head>" +
                    html.substring(m.range.last + 1)
            }
            return "<!doctype html>\n<html><head>\n$headExtra</head>\n<body>\n$html\n</body></html>\n"
        }
    }

    private object Mhtml {
        private class Part(val headers: Map<String, String>, val body: String)

        fun html(raw: String): String {
            val (headers, body) = splitHeaders(raw)
            val boundary = param(headers[HEADER_CONTENT_TYPE].orEmpty(), "boundary")
                ?: throw OfficeConversionException("The web archive has no MIME boundary")
            val parts = body.split("--$boundary").drop(1).filterNot { it.startsWith("--") }.map {
                val (h, b) = splitHeaders(it.removePrefix("\r\n").removePrefix("\n"))
                Part(h, b)
            }
            val htmlPart = parts.firstOrNull { it.headers[HEADER_CONTENT_TYPE].orEmpty().lowercase().startsWith("text/html") }
                ?: throw OfficeConversionException("The web archive has no HTML page")
            val charset = charsetOr(param(htmlPart.headers[HEADER_CONTENT_TYPE].orEmpty(), "charset"), null)
            var html = decodeText(decode(htmlPart), charset)

            val replacements = HashMap<String, String>()
            for (p in parts) {
                if (p === htmlPart) continue
                val ct = p.headers[HEADER_CONTENT_TYPE].orEmpty().substringBefore(';').trim().lowercase()
                if (!ct.startsWith("image/") || ct.contains("svg")) continue
                val uri = dataUri(ct, decode(p))
                p.headers["content-location"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    replacements[it] = uri
                    replacements[it.replace("&", "&amp;")] = uri
                }
                p.headers["content-id"]?.trim()?.removeSurrounding("<", ">")?.takeIf { it.isNotEmpty() }?.let {
                    replacements["cid:$it"] = uri
                }
            }
            if (replacements.isNotEmpty()) {
                val pattern = Regex(replacements.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) })
                html = pattern.replace(html) { replacements[it.value] ?: it.value }
            }
            return html
        }

        private fun splitHeaders(s: String): Pair<Map<String, String>, String> {
            val idx = Regex("\r?\n\r?\n").find(s) ?: return emptyMap<String, String>() to s
            val headerText = s.substring(0, idx.range.first).replace(Regex("\r?\n[ \t]+"), " ")
            val map = HashMap<String, String>()
            for (line in headerText.lines()) {
                val c = line.indexOf(':')
                if (c > 0) map.putIfAbsent(line.substring(0, c).trim().lowercase(), line.substring(c + 1).trim())
            }
            return map to s.substring(idx.range.last + 1)
        }

        private fun param(header: String, name: String): String? =
            Regex("(?:^|;)\\s*$name\\s*=\\s*(\"([^\"]*)\"|[^;\\s]+)", RegexOption.IGNORE_CASE).find(header)?.let {
                it.groupValues[2].ifEmpty { it.groupValues[1] }
            }

        /** Part body (held as ISO-8859-1 so chars = bytes) → raw bytes. */
        private fun decode(p: Part): ByteArray = when (p.headers["content-transfer-encoding"]?.trim()?.lowercase()) {
            "base64" -> unbase64(p.body)
            "quoted-printable" -> {
                val out = ByteArrayOutputStream(p.body.length)
                val s = p.body
                var i = 0
                while (i < s.length) {
                    val c = s[i]
                    if (c == '=') {
                        when {
                            s.startsWith("=\r\n", i) -> { i += 3; continue }
                            s.startsWith("=\n", i) -> { i += 2; continue }
                            i + 2 < s.length && s.substring(i + 1, i + 3).toIntOrNull(16) != null -> {
                                out.write(s.substring(i + 1, i + 3).toInt(16)); i += 3; continue
                            }
                        }
                    }
                    out.write(c.code and 0xFF)
                    i++
                }
                out.toByteArray()
            }
            else -> p.body.toByteArray(Charsets.ISO_8859_1)
        }
    }
}
