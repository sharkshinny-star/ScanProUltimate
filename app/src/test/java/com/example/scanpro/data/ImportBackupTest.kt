package com.example.scanpro.data

import com.example.scanpro.model.ScanDocument
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** restoreBackup (documents): a backup written by the app comes back as a new, complete document. */
class ImportBackupTest : RepositoryTestBase() {
    private val password = "correct horse"

    private fun documentFolders() = File(context.filesDir, "documents").list().orEmpty().toSet()

    private fun backupOf(doc: ScanDocument): Uri =
        Uri.fromFile(runBlocking { repository.exportEncryptedBackup(doc.id, password).first })

    @Test fun aBackupRestoresAsANewDocumentWithTitleTextAndPagesInOrder() = runBlocking {
        val original = newDocument(3, title = "Tax 2025")
        val backup = backupOf(original)
        val restored = restoreDocumentBackup(backup, password)
        assertNotEquals(original.id, restored.id)
        assertEquals("Tax 2025", restored.title)
        assertEquals(listOf("text 0", "text 1", "text 2"), restored.pages.sortedBy { it.position }.map { it.ocrText })
        assertTrue(restored.pages.all { File(it.imagePath).exists() && File(it.sourcePath).exists() })
        assertTrue(File(restored.pdfPath).exists())
        assertEquals(restored.id, load(restored.id)!!.id)
        // The original is untouched.
        assertEquals(original.order(), load(original.id)!!.order())
    }

    @Test fun restoringTwiceMakesTwoSeparateDocuments() = runBlocking {
        val backup = backupOf(newDocument(1))
        val first = restoreDocumentBackup(backup, password)
        val second = restoreDocumentBackup(backup, password)
        assertNotEquals(first.id, second.id)
        assertNotEquals(first.pages.single().imagePath, second.pages.single().imagePath)
    }

    /** A document last changed at [updatedAt], long before the restore. */
    private suspend fun datedDocument(title: String, createdAt: Long, updatedAt: Long): ScanDocument =
        newDocument(1, title = title).copy(createdAt = createdAt, updatedAt = updatedAt)
            .also { withContext(Dispatchers.IO) { db.saveDocument(it) } }

    @Test fun aRestoredDocumentKeepsItsCreatedAndChangedDates() = runBlocking {
        val original = datedDocument("Lease", createdAt = 1_600_000_000_000L, updatedAt = 1_650_000_000_000L)
        val restored = load(restoreDocumentBackup(backupOf(original), password).id)!!
        assertEquals(1_600_000_000_000L, restored.createdAt)
        assertEquals(1_650_000_000_000L, restored.updatedAt)
    }

    @Test fun restoredDocumentsKeepTheirLastChangedOrder() = runBlocking {
        val newer = backupOf(datedDocument("Newer", createdAt = 1_600_000_000_000L, updatedAt = 1_660_000_000_000L))
        val older = backupOf(datedDocument("Older", createdAt = 1_610_000_000_000L, updatedAt = 1_620_000_000_000L))
        // The more recently changed one is read first, so dating by the restore would put it last.
        val newerId = restoreDocumentBackup(newer, password).id
        Thread.sleep(5)
        val olderId = restoreDocumentBackup(older, password).id
        val listed = withContext(Dispatchers.IO) { db.loadSummaries() }.map { it.id }
        assertEquals(listOf(newerId, olderId), listed.filter { it == newerId || it == olderId })
    }

    @Test fun namesCutToTheirLimitKeepNoHalfEmoji() = runBlocking {
        fun tooLong(limit: Int) = "a".repeat(limit - 1) + "\uD83D\uDCC4"
        // Saved straight through the database: a rename in the app would already have shortened them.
        val original = newDocument(1).copy(
            title = tooLong(MAX_TITLE_LENGTH), tags = listOf(tooLong(MAX_TAG_LENGTH)), folderName = tooLong(MAX_FOLDER_LENGTH)
        )
        withContext(Dispatchers.IO) { db.saveDocument(original) }
        val restored = restoreDocumentBackup(backupOf(original), password)
        assertEquals("a".repeat(MAX_TITLE_LENGTH - 1), restored.title)
        assertEquals(listOf("a".repeat(MAX_TAG_LENGTH - 1)), restored.tags)
        assertEquals("a".repeat(MAX_FOLDER_LENGTH - 1), restored.folderName)
    }

    @Test fun aWrongPasswordRestoresNothingAndLeavesNoFolderBehind() = runBlocking {
        val backup = backupOf(newDocument(1))
        val foldersBefore = documentFolders()
        try {
            restoreDocumentBackup(backup, "another password")
            fail("expected a wrong-password error")
        } catch (expected: Exception) {
        }
        assertEquals(foldersBefore, documentFolders())
    }

    @Test fun aTooShortPasswordIsRefusedBeforeTheFileIsRead() = runBlocking {
        val foldersBefore = documentFolders()
        try {
            restoreDocumentBackup(Uri.fromFile(File(context.cacheDir, "missing.scanpro")), "short")
            fail("expected a password error")
        } catch (expected: Exception) {
            assertFalse(expected is java.io.FileNotFoundException)
        }
        assertEquals(foldersBefore, documentFolders())
    }

    @Test fun aFileThatIsNotABackupIsRefusedAndCleanedUp() = runBlocking {
        val junk = File(context.cacheDir, "junk.scanpro").apply { writeBytes(ByteArray(300) { it.toByte() }) }
        val foldersBefore = documentFolders()
        try {
            restoreDocumentBackup(Uri.fromFile(junk), password)
            fail("expected a bad-file error")
        } catch (expected: Exception) {
        }
        assertEquals(foldersBefore, documentFolders())
    }

    @Test fun aFailureWhileBuildingThePdfRemovesTheRestoredFolder() = runBlocking {
        val backup = backupOf(newDocument(1))
        val foldersBefore = documentFolders()
        repository.pdfWriter = { _, _, _ -> throw java.io.IOException("disk full") }
        try {
            restoreDocumentBackup(backup, password)
            fail("expected the PDF error")
        } catch (expected: java.io.IOException) {
        }
        assertEquals(foldersBefore, documentFolders())
    }
}
