package com.example.scanpro.feature.tools

import com.example.scanpro.core.util.fileSafeName

/**
 * The word a tool adds after the source name on its result: "<name> <past participle>" ("Invoice compressed.pdf"). Kept in
 * one place so the names stay in one style; the engine makes each unique ("Invoice compressed (2).pdf").
 */
internal object ToolOutputNames {
    fun resized(width: Int, height: Int) = "resized ${width}x$height"
    const val WATERMARK_REMOVED = "watermark removed"
    const val PAGE_NUMBERS_REMOVED = "page numbers removed"
    const val GREYSCALED = "greyscaled"
    const val HEADER_FOOTER = "with header and footer"
    const val PDF_A = "archived"

    /** Every suffix, for the test that keeps them in one style. */
    fun all(): List<String> = listOf(
        resized(800, 600), WATERMARK_REMOVED, PAGE_NUMBERS_REMOVED, GREYSCALED, HEADER_FOOTER, PDF_A
    )

    /**
     * The suffix of each tool that turns one PDF into one PDF, by tool id: what its page shows as "Will be saved as".
     * Must match what PdfToolsViewModel passes to its naming for that tool.
     */
    val forTool: Map<String, String> = mapOf(
        "compress" to "compressed", "protect" to "protected", "repair" to "repaired", "unlock" to "unlocked",
        "fill" to "filled", "fill_scan" to "filled", "ocr" to "searchable", "add_scan" to "with scan",
        "stamp_watermark" to "watermarked", "page_numbers" to "numbered", "blank_pages" to "no blank pages",
        "redact" to "redacted", "redact_box" to "redacted", "bookmarks" to "bookmarks", "straighten" to "straightened",
        "sanitise" to "cleaned", "crop_pdf" to "cropped", "invert_pdf" to "inverted", "flatten" to "flattened",
        "greyscale" to GREYSCALED, "header_footer" to HEADER_FOOTER, "pdfa" to PDF_A
    )

    /** Every word a tool (or the viewer) may have added, longest first, so the longest match is taken off. */
    internal val known: List<String> = (forTool.values + all() + listOf(
        "converted", "inserted", "compared", "marked up", "(marked up)"
    )).distinct().sortedByDescending { it.length }
}

/**
 * T22/H25: one name rule for every tool's result. The last tool's word wins and words never stack: "Invoice compressed"
 * protected is "Invoice protected.pdf", not "Invoice compressed protected.pdf". A name already taken gets " (2)". The
 * person's own words (any script) are kept as they are; only a word a tool added, and its " (n)", is taken off.
 */
internal object OutputName {
    private const val MAX = 80
    private val generated = listOf(Regex("""resized \d+x\d+""", RegexOption.IGNORE_CASE), Regex("""\d+-up""", RegexOption.IGNORE_CASE))
    private val counter = Regex("""\s\(\d+\)$""")

    /** [base] without any words tools added at its end (and their " (n)"); [base] itself when nothing would be left. */
    fun stem(base: String): String {
        var s = base.trim()
        while (true) {
            val withoutCounter = s.replace(counter, "").trimEnd()
            val stripped = stripSuffix(withoutCounter) ?: return s
            if (stripped.isBlank()) return s
            s = stripped
        }
    }

    private fun stripSuffix(s: String): String? {
        ToolOutputNames.known.firstOrNull { s.endsWith(" $it", ignoreCase = true) }?.let { return s.dropLast(it.length + 1).trimEnd() }
        generated.forEach { pattern ->
            val match = Regex("""\s(${pattern.pattern})$""", RegexOption.IGNORE_CASE).find(s) ?: return@forEach
            return s.substring(0, match.range.first).trimEnd()
        }
        return null
    }

    /** "<stem> <suffix>.<extension>", safe as a file name and at most 80 characters before the extension. */
    fun of(sourceBase: String, suffix: String, extension: String = "pdf"): String {
        val room = (MAX - suffix.length - 1).coerceAtLeast(1)
        val stem = fileSafeName(stem(sourceBase)).take(room).trim()
        return fileSafeName("$stem $suffix") + ".$extension"
    }

    /** [name], or "name (2).ext" and so on while [taken] says a name is in use. */
    fun unique(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while (taken("$base ($n)$extension")) n++
        return "$base ($n)$extension"
    }
}
