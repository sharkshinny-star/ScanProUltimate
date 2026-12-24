package com.example.scanpro.data

import com.example.scanpro.model.hasCurrentPdf
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * [DocumentRepository] on the JVM with a real Room database and real files: metadata, order, delete, duplicate,
 * undo and trash. Edits that redraw pages are in [DocumentRepositoryRedrawTest].
 */
class DocumentRepositoryTest : RepositoryTestBase() {

    /** F433: removing a folder says which documents it emptied out, so Undo can file exactly those again. */
    @Test fun removingAFolderReturnsItsDocumentsSoItCanBeUndone() = runBlocking {
        val inFolder = listOf(newDocument(1), newDocument(1))
        val other = newDocument(1)
        inFolder.forEach { repository.setFolder(it.id, "Bills") }
        repository.setFolder(other.id, "Work")
        val removed = repository.deleteFolder("bills")
        assertEquals(inFolder.map { it.id }.toSet(), removed.toSet())
        inFolder.forEach { assertEquals("", load(it.id)!!.folderName) }
        assertEquals("Work", load(other.id)!!.folderName)
        // Undo: the same documents go back, nothing else moves.
        assertEquals(removed.toSet(), repository.returnToFolder(removed, "Bills").toSet())
        inFolder.forEach { assertEquals("Bills", load(it.id)!!.folderName) }
        assertEquals("Work", load(other.id)!!.folderName)
        assertEquals(emptyList<String>(), repository.deleteFolder("No such folder"))
    }

    /** R213: Undo of a folder removal leaves alone a document moved to another folder within the Undo time. */
    @Test fun undoingAFolderRemovalKeepsALaterMove() = runBlocking {
        val kept = newDocument(1)
        val moved = newDocument(1)
        listOf(kept, moved).forEach { repository.setFolder(it.id, "Bills") }
        val removed = repository.deleteFolder("Bills")
        repository.setFolder(moved.id, "Work")
        assertEquals(listOf(kept.id), repository.returnToFolder(removed, "Bills"))
        assertEquals("Bills", load(kept.id)!!.folderName)
        assertEquals("Work", load(moved.id)!!.folderName)
    }

    /** Renaming, tagging, filing and favouriting a document trims and de-duplicates what was typed and leaves the page order as it was. */
    @Test fun metadataEditsAreSavedWithoutTouchingPages() = runBlocking {
        val doc = newDocument(2)
        repository.rename(doc.id, "  New name ")
        repository.setTags(doc.id, "Tax, #receipts, tax, ")
        repository.setFolder(doc.id, "  Work ")
        repository.toggleFavorite(doc.id)
        val saved = load(doc.id)!!
        assertEquals("New name", saved.title)
        assertEquals(listOf("Tax", "receipts"), saved.tags)
        assertEquals("Work", saved.folderName)
        assertTrue(saved.isFavorite)
        assertEquals(doc.order(), saved.order())
    }

    /** Starring is not an edit: the modified time stays, so the document does not jump to the top of a list sorted by it. */
    @Test fun favouritingDoesNotChangeTheModifiedTime() = runBlocking {
        val doc = newDocument(1)
        val before = load(doc.id)!!.updatedAt
        repository.setFavorite(doc.id, true)
        assertTrue(load(doc.id)!!.isFavorite)
        assertEquals(before, load(doc.id)!!.updatedAt)
        repository.toggleFavorite(doc.id)
        assertFalse(load(doc.id)!!.isFavorite)
        assertEquals(before, load(doc.id)!!.updatedAt)
    }

    @Test fun existingIdsLeavesOutTrashedAndUnknownDocuments() = runBlocking {
        val kept = newDocument(1)
        val trashed = newDocument(1)
        repository.moveToTrash(trashed.id)
        assertEquals(setOf(kept.id), repository.existingIds(setOf(kept.id, trashed.id, "no-such-document")))
    }

    @Test fun movePageReordersAndRenumbersAndMarksThePdfStale() = runBlocking {
        val doc = newDocument(3)
        val first = doc.order()
        repository.movePage(doc.id, first[0], delta = 2)
        val saved = load(doc.id)!!
        assertEquals(listOf(first[1], first[2], first[0]), saved.order())
        assertEquals(listOf(0, 1, 2), saved.pages.sortedBy { it.position }.map { it.position })
        assertFalse(saved.hasCurrentPdf())
    }

    @Test fun movePageBeyondTheEndStaysPutAndRecordsNothing() = runBlocking {
        val doc = newDocument(2)
        repository.movePage(doc.id, doc.order()[1], delta = 5)
        assertEquals(doc.order(), load(doc.id)!!.order())
        assertNull(repository.undoState.value[doc.id])
    }

    /** After a page is moved, undo puts the original order back, redo puts the move back, and a second redo has nothing left to do. */
    @Test fun undoAndRedoRestoreThePageOrder() = runBlocking {
        val doc = newDocument(3)
        val original = doc.order()
        repository.movePage(doc.id, original[0], delta = 1)
        val moved = load(doc.id)!!.order()
        assertEquals(1, repository.undoState.value[doc.id]?.undoSteps)

        assertTrue(repository.undo(doc.id))
        assertEquals(original, load(doc.id)!!.order())
        assertEquals(1, repository.undoState.value[doc.id]?.redoSteps)

        assertTrue(repository.redo(doc.id))
        assertEquals(moved, load(doc.id)!!.order())
        assertFalse(repository.redo(doc.id))
    }

    @Test fun undoWithNothingToUndoReturnsFalse() = runBlocking {
        assertFalse(repository.undo(newDocument(1).id))
    }

    /** Removing a page renumbers the rest and drops the undo history, but keeps the page's files so the "Page removed" message can still undo it; they go when the removal is purged. */
    @Test fun deletePageKeepsItsFilesUntilTheUndoWindowClosesAndClearsHistory() = runBlocking {
        val doc = newDocument(3)
        repository.movePage(doc.id, doc.order()[0], delta = 1)
        val target = load(doc.id)!!.pages.first { it.position == 1 }

        repository.deletePage(doc.id, target.id)

        val saved = load(doc.id)!!
        assertEquals(2, saved.pages.size)
        assertFalse(saved.pages.any { it.id == target.id })
        assertEquals(listOf(0, 1), saved.pages.sortedBy { it.position }.map { it.position })
        assertNull("history refers to a deleted page", repository.undoState.value[doc.id])
        // The files stay while the "Page removed" message can still undo the removal ...
        assertTrue(File(target.imagePath).exists())
        assertTrue(File(target.sourcePath).exists())
        // ... and go once the removal is purged (the message is dismissed or another page is removed).
        repository.purgeRemovedPage(doc.id, target.id)
        assertFalse(File(target.imagePath).exists())
        assertFalse(File(target.sourcePath).exists())
    }

    @Test fun aDeletedPageCanBeBroughtBackInPlace() = runBlocking {
        val doc = newDocument(3)
        val before = doc.order()

        repository.deletePage(doc.id, before[1])
        assertEquals(listOf(before[0], before[2]), load(doc.id)!!.order())

        assertTrue(repository.restoreRemovedPage(doc.id))
        assertEquals(before, load(doc.id)!!.order())
        assertFalse("nothing is left to restore", repository.restoreRemovedPage(doc.id))
    }

    @Test fun deletingTheOnlyPageMovesTheDocumentToTheTrash() = runBlocking {
        val doc = newDocument(1)
        repository.deletePage(doc.id, doc.pages.single().id)
        val saved = load(doc.id)!!
        assertTrue(saved.isTrashed)
        assertEquals(1, saved.pages.size)
        assertTrue(File(saved.pages.single().imagePath).exists())
    }

    @Test fun deletingAnUnknownPageFailsAndChangesNothing() = runBlocking {
        val doc = newDocument(2)
        try {
            repository.deletePage(doc.id, "nope")
            fail("expected an error")
        } catch (expected: IllegalArgumentException) {
        }
        assertEquals(doc.order(), load(doc.id)!!.order())
    }

    /** Duplicating a page puts a copy right after it, with a new id and its own image file but the same text. */
    @Test fun duplicatePageInsertsACopyWithItsOwnFiles() = runBlocking {
        val doc = newDocument(2)
        val original = doc.order()
        repository.duplicatePage(doc.id, original[0])
        val saved = load(doc.id)!!
        assertEquals(3, saved.pages.size)
        val ordered = saved.pages.sortedBy { it.position }
        assertEquals(original[0], ordered[0].id)
        assertEquals(original[1], ordered[2].id)
        val copy = ordered[1]
        assertTrue(copy.id !in original)
        assertEquals("text 0", copy.ocrText)
        assertEquals("page 0", File(copy.imagePath).readText())
        assertTrue(copy.imagePath != ordered[0].imagePath)
    }

    @Test fun trashRestoreRoundTrip() = runBlocking {
        val doc = newDocument(1)
        repository.moveToTrash(doc.id)
        assertEquals(listOf(doc.id), repository.loadTrashSummaries().map { it.id })
        repository.restore(doc.id)
        assertFalse(load(doc.id)!!.isTrashed)
        assertTrue(repository.loadTrashSummaries().isEmpty())
    }

    /** Undo of a delete puts the document back in its place: its modified time stays, while the bin orders and purges by deletion time. */
    @Test fun deletingAndRestoringKeepTheModifiedTime() = runBlocking {
        val older = newDocument(1).copy(updatedAt = 1_000L)
        val newer = newDocument(1).copy(updatedAt = 2_000L)
        withContext(Dispatchers.IO) { db.saveDocument(older); db.saveDocument(newer) }

        repository.moveToTrash(newer.id)
        Thread.sleep(5) // so the two deletion times differ
        repository.moveToTrash(older.id)
        assertEquals(1_000L, load(older.id)!!.updatedAt)
        assertEquals(listOf(older.id, newer.id), repository.loadTrashSummaries().map { it.id })
        assertEquals("a modified time long ago must not expire it", 0, repository.purgeExpiredTrash())

        repository.restore(newer.id)
        repository.restore(older.id)
        assertEquals(1_000L, load(older.id)!!.updatedAt)
        assertEquals(listOf(newer.id, older.id), withContext(Dispatchers.IO) { db.loadSummaries() }.map { it.id })
    }

    /** The purge removes documents trashed long enough ago, with their files, and leaves recently trashed and active documents alone. */
    @Test fun purgeDeletesOnlyExpiredTrashAndItsFiles() = runBlocking {
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        val old = newDocument(1, trashedAt = now - 40 * day)
        val recent = newDocument(1, trashedAt = now - 1 * day)
        val active = newDocument(1)

        assertEquals(1, repository.purgeExpiredTrash())

        assertNull(load(old.id))
        assertFalse(File(old.pdfPath).parentFile!!.exists())
        assertNotNull(load(recent.id))
        assertNotNull(load(active.id))
    }

    /** Documents restored from the trash while the expired-trash purge runs on another thread: every restore that succeeds must survive the purge. */
    @Test fun aDocumentRestoredDuringAPurgeIsNeverDeleted() {
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        val docs = (1..24).map { newDocument(1, trashedAt = now - 40 * day) }
        val outcome = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val purge = pool.submit { start.await(); runBlocking { repository.purgeExpiredTrash() } }
            val restore = pool.submit {
                start.await()
                runBlocking {
                    docs.forEach { doc ->
                        // A restore that loses the race fails with "Document not found"; one that wins must stick.
                        outcome[doc.id] = runCatching { repository.restore(doc.id) }.isSuccess
                    }
                }
            }
            start.countDown()
            purge.get(); restore.get()
        } finally {
            pool.shutdownNow()
        }
        docs.forEach { doc ->
            if (outcome.getValue(doc.id)) assertNotNull("restored ${doc.id} was purged", load(doc.id))
        }
    }

    @Test fun emptyTrashRemovesTrashedDocumentsOnly() = runBlocking {
        val trashed = newDocument(1, trashedAt = System.currentTimeMillis())
        val active = newDocument(1)
        repository.emptyTrash()
        assertNull(load(trashed.id))
        assertNotNull(load(active.id))
        withContext(Dispatchers.IO) { assertEquals(listOf(active.id), db.loadAll().map { it.id }) }
    }

    /** A name or folder longer than the limit is never cut in the middle of an emoji. */
    @Test fun longNamesAndFoldersAreCutAtAWholeCharacter() = runBlocking {
        val doc = newDocument(1)
        repository.rename(doc.id, "a".repeat(119) + "\uD83D\uDE00tail")
        repository.setFolder(doc.id, "b".repeat(79) + "\uD83D\uDE00tail")
        assertEquals("a".repeat(119), load(doc.id)!!.title)
        assertEquals("b".repeat(79), load(doc.id)!!.folderName)
        repository.renameFolder("b".repeat(79), "c".repeat(79) + "\uD83D\uDE00tail")
        assertEquals("c".repeat(79), load(doc.id)!!.folderName)
    }
}
