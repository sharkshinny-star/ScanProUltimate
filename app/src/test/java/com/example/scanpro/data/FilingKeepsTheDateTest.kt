package com.example.scanpro.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * F888: filing and tagging are not edits, no more than a star is. They used to give the document a new modified time, so in a
 * list sorted by it a swipe into a folder moved it to the top, and Undo did not bring it back to its place.
 */
class FilingKeepsTheDateTest : RepositoryTestBase() {
    @Test fun filingTaggingAndTheirUndoKeepTheModifiedTime() = runBlocking {
        val doc = newDocument(1)
        fun date() = load(doc.id)!!.updatedAt
        val before = date()
        repository.setFolder(doc.id, "Bills")
        assertEquals("filed", before, date())
        repository.setFolder(doc.id, "")
        assertEquals("taken out again", before, date())
        repository.setTags(doc.id, "tax")
        assertEquals("tagged", before, date())
        repository.setFolder(doc.id, "Bills")
        repository.renameFolder("Bills", "Invoices")
        assertEquals("Invoices", load(doc.id)!!.folderName)
        assertEquals("the folder renamed", before, date())
        val removed = repository.deleteFolder("Invoices")
        assertEquals("the folder removed", before, date())
        repository.returnToFolder(removed, "Invoices")
        assertEquals("Invoices", load(doc.id)!!.folderName)
        assertEquals("and put back", before, date())
        repository.rename(doc.id, "Another name")
        assertNotEquals("a new name is an edit", before, date())
    }

    /** An open document reads itself again when its stamp changed, which the modified time no longer tells for these. */
    @Test fun anOpenDocumentStillHearsOfItsNewFolderAndTags() = runBlocking {
        val doc = newDocument(1)
        val at = listOf(
            repository.activeStamp(doc.id),
            repository.run { setFolder(doc.id, "Bills"); activeStamp(doc.id) },
            repository.run { setTags(doc.id, "tax"); activeStamp(doc.id) },
            repository.run { setFavorite(doc.id, true); activeStamp(doc.id) }
        )
        assertEquals("each one is another", at.size, at.toSet().size)
        assertEquals("and stays until the next change", at.last(), repository.activeStamp(doc.id))
    }

    @Test fun aFolderTypedInAnotherCaseIsTheOneThatIsThere() = runBlocking {
        val first = newDocument(1)
        val second = newDocument(1)
        repository.setFolder(first.id, "Bills")
        repository.setFolder(second.id, "bills")
        assertEquals("Bills", load(second.id)!!.folderName)
        // Also when its only documents are in the recycle bin: they come back to a folder written one way.
        repository.setFolder(second.id, "")
        repository.moveToTrash(first.id)
        repository.setFolder(second.id, "BILLS")
        assertEquals("Bills", load(second.id)!!.folderName)
    }
}
