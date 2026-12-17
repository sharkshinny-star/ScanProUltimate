package com.example.scanpro.data

import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O15 (owner, 2026-12-17): half-finished imports are counted with their size for Settings > Backup and deleted only when
 * the user confirms; an import still being written, a folder with a record, or one mid-delete is never offered.
 */
class UnfinishedImportsTest : RepositoryTestBase() {
    private val root get() = File(context.filesDir, "documents")
    private val hoursAgo2 get() = System.currentTimeMillis() - 2 * LibraryRecovery.UNFINISHED_IMPORT_QUIET_MS

    /** A folder an import left behind: a page, the marker and no record. [touchedAt] sets every file's time. */
    private fun leftover(bytes: Int, touchedAt: Long = hoursAgo2, marker: String = ImportMarker.NAME): File {
        val folder = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
        File(folder, "rendered").mkdirs()
        File(folder, "rendered/page_000_${UUID.randomUUID()}.jpg").writeBytes(ByteArray(bytes))
        File(folder, marker).createNewFile()
        folder.walkBottomUp().forEach { it.setLastModified(touchedAt) }
        return folder
    }

    @Test fun countsOnlyQuietUnfinishedImportsWithNoRecord() = runBlocking {
        val old = leftover(1_000)
        leftover(2_000)
        // Still being written: touched a moment ago.
        val running = leftover(4_000, touchedAt = System.currentTimeMillis())
        // Being deleted for good: recovery finishes that delete, it is not an import.
        val deleting = leftover(8_000, marker = DeletingMarker.NAME)
        // A saved document whose marker was left over by mistake keeps its files.
        val saved = newDocument(1)
        val savedFolder = File(root, saved.id)
        ImportMarker.start(savedFolder)
        savedFolder.walkBottomUp().forEach { it.setLastModified(hoursAgo2) }

        val usage = repository.unfinishedImportUsage()
        assertEquals(2, usage.count)
        assertEquals(3_000L, usage.bytes)
        assertTrue(old.isDirectory)
        assertTrue(running.isDirectory && deleting.isDirectory)
    }

    @Test fun countingDeletesNothing() = runBlocking {
        val folder = leftover(1_000)
        repository.unfinishedImportUsage()
        repository.unfinishedImportUsage()
        assertTrue(folder.isDirectory)
    }

    @Test fun deleteRemovesOnlyTheUnfinishedImports() = runBlocking {
        val a = leftover(1_000)
        val b = leftover(1_000)
        val running = leftover(1_000, touchedAt = System.currentTimeMillis())
        val saved = newDocument(2)

        assertEquals(2, repository.deleteUnfinishedImports())

        assertFalse(a.exists())
        assertFalse(b.exists())
        assertTrue(running.isDirectory)
        assertEquals(2, load(saved.id)!!.pages.size)
        assertTrue(File(root, saved.id).isDirectory)
        assertEquals(0, repository.unfinishedImportUsage().count)
    }

    @Test fun recoverStillBringsThemBackWhenChosenInstead() = runBlocking {
        leftover(1_000)
        assertEquals(1, repository.recoverOrphanedDocuments())
        assertEquals(0, repository.unfinishedImportUsage().count)
    }
}
