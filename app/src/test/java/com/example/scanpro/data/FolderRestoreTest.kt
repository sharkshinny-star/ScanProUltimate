package com.example.scanpro.data

import android.net.Uri
import android.provider.DocumentsContract
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric

/**
 * H12: a whole backup folder is read first (count, size, date, duplicates from its summary), then restored with
 * duplicates skipped or replaced; replaced documents go to the Recycle bin, and nothing is ever lost. A backup made
 * before the summary existed still restores and is counted afterwards.
 */
class FolderRestoreTest : RepositoryTestBase() {
    private val password = "correct horse"
    private lateinit var folder: FakeTreeProvider
    private val tree: Uri = DocumentsContract.buildTreeDocumentUri(FakeTreeProvider.AUTHORITY, "root")

    @Before fun setUpFolder() {
        folder = Robolectric.buildContentProvider(FakeTreeProvider::class.java).create(FakeTreeProvider.AUTHORITY).get()
        folder.dir = File(context.cacheDir, "picked-folder").apply { deleteRecursively(); mkdirs() }
    }

    /** The backup folder as the picker would list it. */
    private fun listed(): List<BackupFile> = folder.files.map { (id, name) ->
        val file = File(folder.dir, id)
        BackupFile(Uri.fromFile(file), name, file.length())
    }

    private fun activeTitles() = runBlocking(Dispatchers.IO) { db.loadSummaries() }.map { it.title }.sorted()
    private suspend fun active() = withContext(Dispatchers.IO) { db.loadSummaries() }

    /** Three documents backed up; the library then keeps two of them (and one has changed), the third was deleted. */
    private fun backedUpLibrary(): String {
        newDocument(2, title = "Alpha")
        newDocument(1, title = "Beta")
        val gamma = newDocument(3, title = "Gamma")
        val outcome = runBlocking(Dispatchers.IO) { repository.backupAll(tree, password) }
        assertEquals(3, outcome.written)
        runBlocking(Dispatchers.IO) { db.deleteDocument(gamma.id) }
        return gamma.id
    }

    @Test fun backupWritesASummaryNamedForTheRestore() {
        backedUpLibrary()
        val summaries = folder.files.values.filter { it.startsWith(BACKUP_INDEX_PREFIX) }
        assertEquals(1, summaries.size)
        assertEquals(4, folder.files.size)
    }

    @Test fun previewSaysHowManyHowBigFromWhenAndWhichAreHere() = runBlocking {
        backedUpLibrary()
        val preview = repository.previewBackupFolder(listed(), password)
        assertTrue(preview.hasSummary)
        assertEquals(3, preview.documents)
        assertEquals(2, preview.duplicates)
        assertEquals(3, preview.files.size)
        assertEquals(listed().filterNot { it.name.startsWith(BACKUP_INDEX_PREFIX) }.sumOf { it.size }, preview.bytes)
        assertTrue(preview.createdAt > 0)
        // Nothing was restored by reading it.
        assertEquals(listOf("Alpha", "Beta"), activeTitles())
    }

    @Test fun skipDuplicates_restoresOnlyTheMissingOne_andLosesNothing() = runBlocking {
        backedUpLibrary()
        val before = active().associate { it.id to it.title }
        val preview = repository.previewBackupFolder(listed(), password)

        val outcome = repository.restoreBackupFolder(preview.files, password, DuplicateChoice.SKIP)

        assertEquals(FolderRestoreOutcome(restored = 1, skippedDuplicates = 2, replaced = 0, failed = 0, toolResults = 0, folders = emptyList()), outcome)
        // The stated counts: 3 in the backup, 2 already here, so 1 new.
        assertEquals(preview.documents - preview.duplicates, outcome.restored)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
        // Every document that was there is still there, untouched.
        before.forEach { (id, title) -> assertEquals(title, withContext(Dispatchers.IO) { load(id) }?.title) }
        assertEquals(3, active().single { it.title == "Gamma" }.pageCount)
        assertTrue(repository.loadTrashSummaries().isEmpty())
    }

    @Test fun replace_keepsTheReplacedVersionsInTheRecycleBin() = runBlocking {
        backedUpLibrary()
        val oldIds = active().map { it.id }.toSet()

        val outcome = repository.restoreBackupFolder(listed(), password, DuplicateChoice.REPLACE)

        assertEquals(1, outcome.restored)
        assertEquals(2, outcome.replaced)
        assertEquals(0, outcome.skippedDuplicates)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
        // The two replaced documents are in the Recycle bin, whole, under their own ids.
        val trashed = repository.loadTrashSummaries()
        assertEquals(oldIds, trashed.map { it.id }.toSet())
        assertEquals(listOf("Alpha", "Beta"), trashed.map { it.title }.sorted())
        assertFalse(active().any { it.id in oldIds })
    }

    @Test fun restoringTwiceWithSkipAddsNothing() = runBlocking {
        backedUpLibrary()
        repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP)
        val again = repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP)
        assertEquals(0, again.restored)
        assertEquals(3, again.skippedDuplicates)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
    }

    @Test fun anOldBackupWithoutASummaryStillRestores_andIsCountedAfterwards() = runBlocking {
        backedUpLibrary()
        // A backup made before the summary existed: the same document packages, no summary file.
        val old = listed().filterNot { it.name.startsWith(BACKUP_INDEX_PREFIX) }
        val preview = repository.previewBackupFolder(old, password)
        assertFalse(preview.hasSummary)
        assertEquals(3, preview.files.size)

        val outcome = repository.restoreBackupFolder(preview.files, password, DuplicateChoice.SKIP)

        assertEquals(1, outcome.restored)
        assertEquals(2, outcome.skippedDuplicates)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
    }

    @Test fun aWrongPasswordStopsBeforeAnythingIsRestored() = runBlocking {
        backedUpLibrary()
        try {
            repository.restoreBackupFolder(listed(), "wrong password", DuplicateChoice.REPLACE)
            fail("Wrong password accepted")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_backup_wrong_password, expected.messageRes)
        }
        assertEquals(listOf("Alpha", "Beta"), activeTitles())
        assertTrue(repository.loadTrashSummaries().isEmpty())
    }

    @Test fun theSummaryFileAloneIsRefusedWithAPlainReason() = runBlocking {
        backedUpLibrary()
        val summary = listed().single { it.name.startsWith(BACKUP_INDEX_PREFIX) }
        try {
            repository.restoreBackup(summary.uri, password)
            fail("Summary restored as a document")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.r7_restore_err_summary_file, expected.messageRes)
        }
    }
}
