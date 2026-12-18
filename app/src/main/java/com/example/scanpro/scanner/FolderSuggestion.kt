package com.example.scanpro.scanner

import com.example.scanpro.model.ScanMode

/**
 * W5-B: which EXISTING folder a new scan probably belongs in, worked out from where earlier scans went. It only ever
 * names a folder from [suggest]'s `folders` (the ones a scan can be saved into: locked folders that are still closed
 * are left out by the caller), so it can never invent a folder, and what is found in a folder that is not offered is
 * ignored altogether. Pure Kotlin: nothing is read here, nothing is written, and the person still taps to accept.
 */
object FolderSuggestion {
    enum class Reason {
        /** The new scan's name shares words with documents already in that folder ("Invoice Airtel" with "Airtel bill"). */
        SIMILAR_NAME,
        /** Most scans of this kind (receipts, ID cards) were saved in that folder. */
        SAME_KIND
    }

    data class Suggestion(val folder: String, val reason: Reason)

    /** An earlier document: the folder it is in (blank for none), its title and the kind it was scanned as. */
    data class Sample(val folder: String, val title: String, val mode: ScanMode)

    /** A kind (receipts...) is suggested a folder only after at least this many earlier scans of it went there... */
    const val MIN_KIND_COUNT = 3
    /** ...and when at least this share of all the scans of that kind went there (the rest are in no folder, or elsewhere). */
    const val MIN_KIND_SHARE = 0.5

    /**
     * The folder for a new scan of [mode] named [name] (typed, or the automatic title; blank when unknown), or null for
     * no suggestion. Null as well when a folder is already [current]ly chosen, when nothing is convincing, and when two
     * folders are equally likely by name (the kind is tried next, then nothing).
     */
    fun suggest(mode: ScanMode, name: String, samples: List<Sample>, folders: List<String>, current: String = ""): Suggestion? {
        if (current.isNotBlank() || folders.isEmpty()) return null
        val offered = folders.filter { it.isNotBlank() }.associateBy { key(it) }
        // What is in a folder that is not offered (locked, or gone) must not steer or leak anything.
        val usable = samples.mapNotNull { s ->
            when {
                s.folder.isBlank() -> s to ""
                else -> offered[key(s.folder)]?.let { s to it }
            }
        }
        byName(name, usable)?.let { return Suggestion(it, Reason.SIMILAR_NAME) }
        if (mode != ScanMode.DOCUMENT) byKind(mode, usable)?.let { return Suggestion(it, Reason.SAME_KIND) }
        return null
    }

    private fun byName(name: String, usable: List<Pair<Sample, String>>): String? {
        val wanted = tokens(name)
        if (wanted.isEmpty()) return null
        val score = HashMap<String, Int>()
        for ((sample, folder) in usable) {
            if (folder.isEmpty()) continue
            val shared = tokens(sample.title).intersect(wanted)
            // One long shared word (a shop, a company) or two short ones: a single short word is too often chance.
            if (shared.size >= 2 || shared.any { it.codePointCount(0, it.length) >= 4 }) score[folder] = (score[folder] ?: 0) + shared.size
        }
        val ranked = score.entries.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        return best.key.takeIf { ranked.size == 1 || ranked[1].value < best.value }
    }

    private fun byKind(mode: ScanMode, usable: List<Pair<Sample, String>>): String? {
        val ofKind = usable.filter { it.first.mode == mode }
        val best = ofKind.filter { it.second.isNotEmpty() }.groupingBy { it.second }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        val top = best.firstOrNull() ?: return null
        if (top.value < MIN_KIND_COUNT) return null
        if (best.size > 1 && best[1].value == top.value) return null
        return top.key.takeIf { top.value.toDouble() / ofKind.size >= MIN_KIND_SHARE }
    }

    private fun key(folder: String) = folder.trim().lowercase()

    /** Words that name nothing: what every automatic title and every month carries. */
    private val GENERIC = setOf(
        "scan", "scans", "scanned", "document", "documents", "doc", "page", "pages", "copy", "new", "untitled", "image", "photo", "pdf",
        "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
        "january", "february", "march", "april", "june", "july", "august", "september", "october", "november", "december",
        "mon", "tue", "wed", "thu", "fri", "sat", "sun", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"
    )

    /** The words of [text] worth comparing: letters and digits, at least three characters, not only digits, not [GENERIC]. */
    internal fun tokens(text: String): Set<String> =
        text.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{Nd}]+"))
            .filter { it.codePointCount(0, it.length) >= 3 && !it.all(Char::isDigit) && it !in GENERIC }
            .toSet()
}
