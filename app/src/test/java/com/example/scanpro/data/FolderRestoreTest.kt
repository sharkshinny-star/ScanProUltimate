package com.example.scanpro.data

import android.net.Uri
import android.provider.DocumentsContract
import com.example.scanpro.backup.ChunkedAead
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.R
import com.example.scanpro.feature.settings.folderRestoreMessage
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

    /** Three documents backed up and then gone from the library, as on a new phone. */
    private fun backedUpAndEmptied() {
        backedUpLibrary()
        emptyLibrary()
    }

    private fun emptyLibrary() = runBlocking(Dispatchers.IO) { db.loadSummaries().forEach { db.deleteDocument(it.id) } }

    @Test fun aPhoneThatFillsUpStopsTheRunWithTheNoSpaceMessage_andASecondRunGoesOn() = runBlocking {
        backedUpAndEmptied()
        val roomy = StorageSpace.availableBytes
        val write = repository.pdfWriter
        // Full once the first document's PDF is written; RepositoryTestBase puts the real check back.
        repository.pdfWriter = { pages, destination, document -> write(pages, destination, document); StorageSpace.availableBytes = { 1L } }
        try {
            val outcome = repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP)
            fail("A full phone was reported as $outcome")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_backup_no_space, expected.messageRes)
        }
        assertEquals(1, active().size)

        repository.pdfWriter = write
        StorageSpace.availableBytes = roomy
        val again = repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP)
        assertEquals(2, again.restored)
        assertEquals(1, again.skippedDuplicates)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
    }

    /** A 256 MB package (sparse, so it costs nothing) of a later day, so it is read first. */
    private fun bigPackage(): BackupFile {
        val file = File(context.cacheDir, "big.scanpro").apply { java.io.RandomAccessFile(this, "rw").use { it.setLength(256L * 1024 * 1024) } }
        return BackupFile(Uri.fromFile(file), "Big_2099-01-01.scanpro", file.length())
    }

    @Test fun aPackageTooBigForTheSpaceLeftIsCounted_andTheSmallerOnesComeBack() = runBlocking {
        backedUpAndEmptied()
        StorageSpace.availableBytes = { 900L * 1024 * 1024 }

        val outcome = repository.restoreBackupFolder(listOf(bigPackage()) + listed(), password, DuplicateChoice.SKIP)

        assertEquals(FolderRestoreOutcome(restored = 3, skippedDuplicates = 0, replaced = 0, failed = 0, toolResults = 0, folders = emptyList(), noRoom = 1), outcome)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
        val message = folderRestoreMessage(context.resources, outcome)
        assertTrue(message, message.startsWith("Restored 3 documents.") && message.endsWith(context.getString(R.string.err_backup_no_space)))
    }

    @Test fun whenNoPackageFitsTheNoSpaceMessageIsShown() = runBlocking {
        StorageSpace.availableBytes = { 900L * 1024 * 1024 }
        try {
            val outcome = repository.restoreBackupFolder(listOf(bigPackage()), password, DuplicateChoice.SKIP)
            fail("Nothing fitted, reported as $outcome")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_backup_no_space, expected.messageRes)
        }
    }

    /** [count] documents backed up with another password, dated [day]. */
    private fun backedUpWithAnotherPassword(count: Int, day: String) = runBlocking(Dispatchers.IO) {
        val before = folder.files.keys.toSet()
        repeat(count) { newDocument(1, title = "Other $it") }
        assertEquals(count, repository.backupAll(tree, "another password").written)
        folder.files.keys.filterNot { it in before }.forEach { folder.files[it] = dated(day)(folder.files.getValue(it)) }
        emptyLibrary()
    }

    @Test fun aWrongPasswordIsReportedAfterAFewPackages_notAfterAllOfThem() = runBlocking {
        backedUpWithAnotherPassword(6, "2026-12-01")
        var tried = 0
        try {
            repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP) { _, _ -> tried++ }
            fail("Wrong password accepted")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_backup_wrong_password, expected.messageRes)
        }
        assertEquals(3, tried)
    }

    @Test fun manyNewerPackagesWithAnotherPasswordDoNotHideAnOlderBackup() = runBlocking {
        backedUpAndEmptied()
        backedUpWithAnotherPassword(6, "2099-01-01")
        val progress = mutableListOf<Int>()

        val outcome = repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP) { done, _ -> progress += done }

        assertEquals(3, outcome.restored)
        assertEquals(6, outcome.failed)
        assertEquals((1..9).toList(), progress)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
    }

    @Test fun aDocumentThatCannotBeRebuiltIsCounted_andTheOthersComeBack() = runBlocking {
        backedUpAndEmptied()
        val library = File(context.filesDir, "documents")
        val foldersBefore = library.list().orEmpty().toSet()
        val write = repository.pdfWriter
        repository.pdfWriter = { pages, destination, document ->
            if (document.title == "Alpha") userError(R.string.err_could_not_read_pdf_page, 1)
            write(pages, destination, document)
        }

        // Both orders, so that the failing document is not only the last one read.
        for (files in listOf(listed(), listed().reversed())) {
            val outcome = repository.restoreBackupFolder(files, password, DuplicateChoice.SKIP)
            assertEquals(2, outcome.restored)
            assertEquals(1, outcome.failed)
            val documents = active()
            assertEquals(listOf("Beta", "Gamma"), documents.map { it.title }.sorted())
            // Nothing half-restored is left behind for Alpha.
            assertEquals(documents.map { it.id }.toSet(), library.list().orEmpty().toSet() - foldersBefore)
            documents.forEach { File(library, it.id).deleteRecursively() }
            emptyLibrary()
        }
    }

    @Test fun packagesWithAnotherPasswordAreCounted_andTheMatchingOnesComeBack() = runBlocking {
        backedUpLibrary()
        val matching = folder.files.keys.toSet()
        withContext(Dispatchers.IO) {
            newDocument(2, title = "Delta")
            assertEquals(3, repository.backupAll(tree, "another password").written)
        }
        emptyLibrary()
        // The files of the other password first in the list, and dated later, so they are read first.
        folder.files.keys.filterNot { it in matching }.forEach { folder.files[it] = dated("2099-01-01")(folder.files.getValue(it)) }

        val outcome = repository.restoreBackupFolder(listed().reversed(), password, DuplicateChoice.SKIP)

        assertEquals(3, outcome.restored)
        assertEquals(3, outcome.failed)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), activeTitles())
    }

    @Test fun aPackageDamagedInItsFirstChunkIsCounted_andTheOthersComeBack() = runBlocking {
        backedUpAndEmptied()
        val id = folder.files.entries.single { it.value.startsWith("Alpha") }.key
        val file = File(folder.dir, id)
        // Magic, rounds, salt and nonce prefix, then the chunk's flag and length: this is inside the first sealed chunk.
        val offset = 4 + 4 + 16 + ChunkedAead.PREFIX_BYTES + 1 + 4 + 2
        file.writeBytes(file.readBytes().also { it[offset] = (it[offset].toInt() xor 1).toByte() })

        for (files in listOf(listed(), listed().reversed())) {
            val outcome = repository.restoreBackupFolder(files, password, DuplicateChoice.SKIP)
            assertEquals(2, outcome.restored)
            assertEquals(1, outcome.failed)
            assertEquals(listOf("Beta", "Gamma"), activeTitles())
            emptyLibrary()
        }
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

    /**
     * Two "Back up all" runs in one folder: "Alpha" had 1 page in the first and 3 in the second, and "Only old" is in the
     * first alone. [firstRunName] and [secondRunName] rename the runs' files (the test's clock gives both the same day);
     * the library is empty afterwards, as on a new phone.
     */
    private fun twoRunsInOneFolder(firstRunName: (String) -> String, secondRunName: (String) -> String = { it }) = runBlocking(Dispatchers.IO) {
        val alpha = newDocument(1, title = "Alpha")
        val onlyOld = newDocument(2, title = "Only old")
        assertEquals(2, repository.backupAll(tree, password).written)
        val firstRun = folder.files.keys.toSet()
        db.deleteDocument(onlyOld.id)
        val page = alpha.pages.single()
        db.saveDocument(alpha.copy(updatedAt = 5L, pages = List(3) { page.copy(id = "page$it", position = it) }))
        assertEquals(1, repository.backupAll(tree, password).written)
        folder.files.keys.toList().forEach { id ->
            folder.files[id] = (if (id in firstRun) firstRunName else secondRunName)(folder.files.getValue(id))
        }
        db.deleteDocument(alpha.id)
    }

    private fun dated(day: String): (String) -> String = { it.replace(Regex("_\\d{4}-\\d{2}-\\d{2}"), "_$day") }

    /** Restores [files] into the empty library and checks that the newest "Alpha" came back, once. */
    private suspend fun assertNewestAlphaRestored(files: List<BackupFile>, choice: DuplicateChoice) {
        val outcome = repository.restoreBackupFolder(files, password, choice)
        val case = "$choice, ${files.map { it.name }}"
        assertEquals(case, FolderRestoreOutcome(restored = 2, skippedDuplicates = 0, replaced = 0, failed = 0, toolResults = 0, folders = emptyList()), outcome)
        val documents = active()
        assertEquals(case, mapOf("Alpha" to 3, "Only old" to 2), documents.associate { it.title to it.pageCount })
        assertEquals(case, 2, documents.size)
        assertTrue(case, repository.loadTrashSummaries().isEmpty())
        withContext(Dispatchers.IO) { documents.forEach { db.deleteDocument(it.id) } }
    }

    @Test fun twoBackupsInOneFolder_restoreTheNewestVersionOnce_inAnyListOrder() = runBlocking {
        twoRunsInOneFolder(dated("2026-12-01"), dated("2026-12-24"))
        for (choice in DuplicateChoice.entries) {
            assertNewestAlphaRestored(listed(), choice)
            assertNewestAlphaRestored(listed().reversed(), choice)
        }
    }

    @Test fun twoBackupsOnOneDay_theNumberedOneIsTheNewer() = runBlocking {
        twoRunsInOneFolder({ it }, { it.replace(".scanpro", " (1).scanpro") })
        // The second run's summary is the one read: it lists Alpha alone.
        assertEquals(1, repository.previewBackupFolder(listed(), password).documents)
        for (choice in DuplicateChoice.entries) {
            assertNewestAlphaRestored(listed(), choice)
            assertNewestAlphaRestored(listed().reversed(), choice)
        }
    }

    @Test fun aNewerVersionUnderAnOlderDateStillWins_andTheOtherGoesToTheRecycleBin() = runBlocking {
        twoRunsInOneFolder(dated("2026-12-24"), dated("2026-12-01"))
        val outcome = repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP)
        assertEquals(2, outcome.restored)
        assertEquals(0, outcome.skippedDuplicates)
        assertEquals(mapOf("Alpha" to 3, "Only old" to 2), active().associate { it.title to it.pageCount })
        assertEquals(listOf(1), repository.loadTrashSummaries().map { it.pageCount })
    }

    @Test fun aDocumentInTheLibraryIsSkippedOrReplacedOnce_howeverManyBackupsHoldIt() = runBlocking {
        twoRunsInOneFolder(dated("2026-12-01"), dated("2026-12-24"))
        val own = newDocument(4, title = "Alpha")

        val skip = repository.restoreBackupFolder(listed(), password, DuplicateChoice.SKIP)
        assertEquals(1, skip.restored)
        assertEquals(1, skip.skippedDuplicates)
        assertEquals(4, active().single { it.title == "Alpha" }.pageCount)

        val replace = repository.restoreBackupFolder(listed(), password, DuplicateChoice.REPLACE)
        assertEquals(0, replace.restored)
        assertEquals(2, replace.replaced)
        assertEquals(3, active().single { it.title == "Alpha" }.pageCount)
        assertEquals(own.id, repository.loadTrashSummaries().single { it.title == "Alpha" }.id)
    }

    @Test fun backupStampReadsTheDayAndTheNumber() {
        assertEquals("2026-12-24" to 0, backupStamp("Lease_2026-12-24.scanpro"))
        assertEquals("2026-12-24" to 12, backupStamp("Lease_2025-01-01_2026-12-24 (12).scanpro"))
        assertEquals("" to 0, backupStamp("Lease.scanpro"))
    }
}
