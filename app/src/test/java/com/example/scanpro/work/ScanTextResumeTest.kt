package com.example.scanpro.work

import com.example.scanpro.data.TextPending
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Documents saved with their text still to read are found again at app start, so a closed app never leaves them unread. */
class ScanTextResumeTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun onlyFoldersWithTheNoteAreFound() {
        val root = temp.newFolder("documents")
        File(root, "doc-b").mkdirs()
        TextPending.write(File(root, "doc-a").apply { mkdirs() }, TextPending("Scan 17 Dec", rename = true, autoTitle = true))
        TextPending.write(File(root, "doc-c").apply { mkdirs() }, TextPending("Lease", rename = false, autoTitle = false))
        File(root, TextPending.NAME).writeText("{}")
        assertEquals(listOf("doc-a", "doc-c"), ScanTextWorker.pendingDocumentIds(root))
    }

    @Test fun aMissingRootFindsNothing() = assertEquals(emptyList<String>(), ScanTextWorker.pendingDocumentIds(File(temp.root, "absent")))
}
