package com.example.scanpro.feature.tools.kept

import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.feature.tools.OutputName

/**
 * The names of files that would give away what a closed locked folder holds (F793). A scan reaches a tool as a PDF saved
 * or shared under the scan's title, with nothing else to tell where it came from, so names are compared with the titles:
 * "Divorce papers.pdf", "Divorce papers (1).pdf" and "Divorce papers signed.pdf" all give away "Divorce papers".
 */
internal class PrivateNames private constructor(private val titles: Set<Title>) {
    /** A scan's title as a file is named after it, and without the words a tool may have put at its end. */
    private data class Title(val whole: String, val stem: String)

    fun gives(name: String?): Boolean {
        if (name == null || titles.isEmpty()) return false
        val raw = name.substringBeforeLast('.', name)
        val base = plain(raw)
        // A tool's result keeps only the start of a long title, and takes a tool's word off a title that ends in one
        // ("Loan papers redacted", compressed, is "Loan papers compressed"): compared without those words too.
        val stem = plain(OutputName.stem(raw))
        return titles.any { title ->
            starts(base, title.whole) || stem == title.stem || (stem.length >= LONG_START && title.whole.startsWith(stem))
        }
    }

    private fun starts(base: String, title: String) =
        base == title || (title.length >= LEAST_START && base.startsWith(title) && !base[title.length].isLetterOrDigit())

    companion object {
        /** A title shorter than this ("ID", "1") starts too many names that have nothing to do with it; it must be the whole name. */
        private const val LEAST_START = 4
        /** A name this long that is the start of a title is that title cut short, not another file's. */
        private const val LONG_START = 40
        val NONE = PrivateNames(emptySet())

        /** Of the [documents] (the recycle bin's too), those in the folders [hidden] now. */
        fun of(documents: List<DocumentSummary>, hidden: Set<String>): PrivateNames =
            PrivateNames(documents.filter { FolderLock.hides(hidden, it.folderName) }.map { Title(plain(it.title), plain(OutputName.stem(it.title))) }.toSet())

        private fun plain(title: String) = fileSafeName(title).lowercase()
    }
}
