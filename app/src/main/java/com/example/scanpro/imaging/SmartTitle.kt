package com.example.scanpro.imaging

import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.intelligence.DocumentIntelligenceEngine
import com.example.scanpro.intelligence.DocumentKind
import com.example.scanpro.model.ScanMode

/**
 * Names a new scan from what it says, the way "Receipt – Starbucks – 12 Mar 2026" reads in a file list:
 * the kind of document, who it is from (or its subject), and its date. Every part is taken word for word
 * from the recognised text; when nothing useful is found, [fromOcr] returns the fallback.
 */
object SmartTitle {
    private const val SEPARATOR = " – "
    private const val MAX_LENGTH = 72

    /**
     * The smart title of a new scan, or null when automatic titles are off, the text gives none, or it was scanned as an ID
     * card: whatever could be read off a card is the holder's, so it is named by its mode and the day it was scanned.
     */
    fun forScan(text: String, mode: ScanMode, autoTitle: Boolean): String? =
        if (!autoTitle || mode == ScanMode.ID_CARD) null else fromOcr(text, "").takeIf { it.isNotBlank() }

    private val birthLabel = Regex("(?i)(?<![\\p{L}\\p{N}])(?:date\\s+of\\s+birth|year\\s+of\\s+birth|birth\\s*date|born|d\\.?\\s?o\\.?\\s?b)(?![\\p{L}\\p{N}])")
    /** An Aadhaar number as cards print it, in three groups of four; its check digit is verified. */
    private val aadhaarNumber = Regex("(?<!\\d)(?<!\\d )[2-9]\\d{3} \\d{4} \\d{4}(?! ?\\d)")

    private fun holdsAadhaarNumber(text: String): Boolean =
        aadhaarNumber.findAll(text).any { SensitiveDataFinder.verhoeffValid(it.value.filter(Char::isDigit)) }

    fun fromOcr(text: String, fallback: String): String {
        val lines = text.lineSequence()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length in 3..80 }
            .filterNot { it.matches(Regex("(?i)^page\\s+\\d+.*")) }
            .toList()
        if (lines.isEmpty()) return fallback

        val insights = DocumentIntelligenceEngine.analyze(text)
        val lower = text.lowercase()
        // ID documents are named by type only: a name, number or birth date in a file list would expose them.
        if (insights.kind == DocumentKind.IDENTITY || (insights.kind == DocumentKind.GENERAL && holdsAadhaarNumber(text))) {
            return when {
                "passport" in lower -> "ID – Passport"
                "driving licence" in lower || "driver license" in lower || "driving license" in lower -> "ID – Driving licence"
                "aadhaar" in lower -> "ID – Aadhaar"
                else -> "ID document"
            }
        }
        val kind = when {
            "resume" in lower || "curriculum vitae" in lower -> "Resume"
            insights.kind == DocumentKind.GENERAL && "statement" in lower -> "Statement"
            insights.kind == DocumentKind.GENERAL -> null
            else -> insights.kind.label
        }

        val subject = when (insights.kind) {
            DocumentKind.LETTER -> lines.firstNotNullOfOrNull { line ->
                Regex("(?i)^(?:subject|re)\\s*[:-]\\s*(.+)").find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.length >= 3 }
            } ?: nameLine(lines, kind)
            else -> nameLine(lines, kind)
        }
        // With a birth date on the page there is no telling which date it is: a file name never carries one.
        val date = if (birthLabel.containsMatchIn(text)) null else insights.dates.firstOrNull()?.replace('/', '-')

        val parts = listOfNotNull(kind, subject?.let(::tidy), date).distinct()
        // A kind alone ("Invoice") says too little; fall back to the first line, as before.
        val title = when {
            parts.size >= 2 -> parts.joinToString(SEPARATOR)
            // A first line that is only punctuation tidies to nothing: the kind alone, not "Invoice –".
            kind != null -> tidy(lines.first()).let { first -> if (first.isBlank()) kind else "$kind$SEPARATOR$first" }
            else -> tidy(lines.first())
        }
        return shorten(title).ifBlank { fallback }
    }

    /** The issuer line, looked for only in the lines that survived the filters above. */
    private fun nameLine(lines: List<String>, kind: String?): String? =
        DocumentIntelligenceEngine.issuer(lines.joinToString("\n"), kind)

    private fun tidy(value: String) = value.trim().trim(':', '-', '–', '|', '.', ',').trim()

    private fun shorten(value: String): String {
        if (value.length <= MAX_LENGTH) return value.trim()
        val cut = value.takeWhole(MAX_LENGTH)
        val space = cut.lastIndexOf(' ')
        return (if (space > MAX_LENGTH / 2) cut.take(space) else cut).trim().trimEnd('–', '-').trim()
    }
}
