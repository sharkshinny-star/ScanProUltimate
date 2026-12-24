package com.example.scanpro.feature.tools.kept

import com.example.scanpro.data.DocumentSummary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which file names give away a scan of a closed locked folder (F793). */
class PrivateNamesTest {
    private fun scan(title: String, folder: String) =
        DocumentSummary(id = title, title = title, createdAt = 0, updatedAt = 0, pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 0, folderName = folder)

    private val scans = listOf(scan("Divorce papers", "Private"), scan("ID", "private"), scan("A/B: test", "Private"), scan("Report", "Work"))
    private val closed = PrivateNames.of(scans, setOf("private"))

    @Test fun `a file named after a hidden scan is private, also as a copy or a tool's result`() {
        for (name in listOf("Divorce papers.pdf", "divorce PAPERS.PDF", "Divorce papers (1).pdf", "Divorce papers signed.pdf", "Divorce papers_ID.pdf", "ID.pdf", "Divorce papers"))
            assertTrue(name, closed.gives(name))
        assertTrue("as the file is called when saved", closed.gives("A_B_ test.pdf"))
    }

    @Test fun `other names are shown`() {
        for (name in listOf("Report.pdf", "Divorce papersmith.pdf", "ID card of Ravi.pdf", "Papers.pdf", null)) assertFalse("$name", closed.gives(name))
    }

    @Test fun `a tool's result is private too when it kept only part of the title`() {
        val long = "Settlement between the two families about the house in Vijayawada and its garden"
        val names = PrivateNames.of(listOf(scan(long, "Private"), scan("Loan papers redacted", "Private")), setOf("private"))
        // As the tools name their results: the title's start, then the tool's word.
        assertTrue(names.gives(com.example.scanpro.feature.tools.OutputName.of(long, "compressed")))
        assertTrue(names.gives(com.example.scanpro.feature.tools.OutputName.of("Loan papers redacted", "compressed")))
        assertTrue(names.gives("Loan papers compressed (2).pdf"))
        assertFalse(names.gives("Settlement.pdf"))
        assertFalse(names.gives("Loan offer compressed.pdf"))
    }

    @Test fun `an open folder hides nothing`() = assertFalse(PrivateNames.of(scans, emptySet()).gives("Divorce papers.pdf"))
}
