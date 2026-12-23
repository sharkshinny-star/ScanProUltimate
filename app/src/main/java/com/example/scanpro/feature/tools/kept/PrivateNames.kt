package com.example.scanpro.feature.tools.kept

import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.data.DocumentSummary

/**
 * The names of files that would give away what a closed locked folder holds (F793). A scan reaches a tool as a PDF saved
 * or shared under the scan's title, with nothing else to tell where it came from, so names are compared with the titles:
 * "Divorce papers.pdf", "Divorce papers (1).pdf" and "Divorce papers signed.pdf" all give away "Divorce papers".
 */
internal class PrivateNames private constructor(private val titles: Set<String>) {
    fun gives(name: String?): Boolean {
        if (name == null || titles.isEmpty()) return false
        val base = plain(name.substringBeforeLast('.', name))
        return titles.any { base == it || (it.length >= LEAST_START && base.startsWith(it) && !base[it.length].isLetterOrDigit()) }
    }

    companion object {
        /** A title shorter than this ("ID", "1") starts too many names that have nothing to do with it; it must be the whole name. */
        private const val LEAST_START = 4
        val NONE = PrivateNames(emptySet())

        /** Of the [documents] (the recycle bin's too), those in the folders [hidden] now. */
        fun of(documents: List<DocumentSummary>, hidden: Set<String>): PrivateNames =
            PrivateNames(documents.filter { FolderLock.hides(hidden, it.folderName) }.map { plain(it.title) }.toSet())

        private fun plain(title: String) = fileSafeName(title).lowercase()
    }
}
