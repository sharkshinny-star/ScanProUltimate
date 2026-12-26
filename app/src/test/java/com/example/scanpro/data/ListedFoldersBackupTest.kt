package com.example.scanpro.data

import android.net.Uri
import android.provider.DocumentsContract
import com.example.scanpro.R
import com.example.scanpro.backup.EncryptedDocumentPackage
import com.example.scanpro.core.text.UserFacingException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric

/**
 * Review round 4, m11: the names of the folders made with "New folder" (empty ones included) go into the backup as a package
 * of their own and come back on restore. Document packages are written and read exactly as before, and a reader that only
 * knows documents refuses the new package instead of making a document of it.
 */
class ListedFoldersBackupTest : RepositoryTestBase() {
    private val password = "correct horse"
    private lateinit var folder: FakeTreeProvider
    private val tree: Uri = DocumentsContract.buildTreeDocumentUri(FakeTreeProvider.AUTHORITY, "root")

    @Before fun setUpFolder() {
        folder = Robolectric.buildContentProvider(FakeTreeProvider::class.java).create(FakeTreeProvider.AUTHORITY).get()
        folder.dir = File(context.cacheDir, "picked-folder").apply { mkdirs() }
    }

    private fun packageUri(id: String): Uri {
        val copy = File(context.cacheDir, "pick_${id}_${System.nanoTime()}.scanpro")
        File(folder.dir, id).copyTo(copy, overwrite = true)
        return Uri.fromFile(copy)
    }

    private fun foldersPackage() = folder.files.filter { it.value.startsWith(context.getString(R.string.r4x_folders_file_name)) }

    @Test fun listedFolderNamesGoInTheirOwnPackageAndComeBack() = runBlocking {
        newDocument(1, title = "Letter")
        val progress = mutableListOf<Pair<Int, Int>>()
        val outcome = repository.backupAll(tree, password, listedFolders = listOf("Receipts", " taxes ", "RECEIPTS", "")) { d, t -> progress += d to t }

        assertEquals(BackupOutcome(written = 1, skipped = 0, toolResults = 0, folders = 2), outcome)
        assertEquals(listOf(1 to 2, 2 to 2), progress)
        assertEquals(2, folder.packages.size)
        val id = foldersPackage().keys.single()
        val restored = repository.restoreBackup(packageUri(id), password)
        assertEquals(RestoreOutcome.Folders(listOf("Receipts", "taxes")), restored)
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("restore_") || it.name.startsWith("backup_") })
    }

    @Test fun noListedFoldersMeansNoExtraPackageAndTheOutcomeIsAsBefore() = runBlocking {
        newDocument(1, title = "Letter")
        val outcome = repository.backupAll(tree, password)
        assertEquals(BackupOutcome(written = 1, skipped = 0), outcome)
        assertEquals(1, folder.packages.size)
        assertTrue(foldersPackage().isEmpty())
    }

    @Test fun documentPackagesAreUnchangedBesideTheFolderPackage() = runBlocking {
        val doc = newDocument(2, title = "Kept")
        repository.backupAll(tree, password, listedFolders = listOf("Empty"))
        val docPackage = folder.packages.entries.single { !it.value.startsWith(context.getString(R.string.r4x_folders_file_name)) }.key
        val restored = restoreDocumentBackup(packageUri(docPackage), password)
        assertEquals(doc.title, restored.title)
        assertEquals(2, restored.pages.size)
    }

    @Test fun aReaderThatOnlyKnowsDocumentsRefusesTheFolderPackageAndMakesNoDocument() = runBlocking {
        repository.backupAll(tree, password, listedFolders = listOf("Empty"))
        val before = repository.loadOverview(0).documentCount
        val id = foldersPackage().keys.single()
        try {
            // The document-only reader (what an older app's reader amounts to for a kind it does not know).
            EncryptedDocumentPackage(context).import(packageUri(id), password.toCharArray())
            fail("a folder package is not a document")
        } catch (expected: UserFacingException) {
            // refused with a plain message
        }
        assertEquals(before, repository.loadOverview(0).documentCount)
    }

    @Test fun aRestoredNameIsBoundedAndCleaned() {
        val long = "x".repeat(300)
        val temp = File(context.cacheDir, "lib_${System.nanoTime()}.scanpro")
        val key = EncryptedDocumentPackage.prepareKey(password.toCharArray())
        EncryptedDocumentPackage.writeLibraryState(listOf("Tab\tbed", long), key, temp)
        val restored = EncryptedDocumentPackage.readAny(temp, File(context.cacheDir, "restore_x"), password.toCharArray())
        restored as EncryptedDocumentPackage.RestoredLibraryState
        assertEquals(listOf("Tabbed", "x".repeat(80)), restored.listedFolders)
        restored.tempDir.deleteRecursively()
    }

    @Test fun restoredNamesAreNotCutInTheMiddleOfAnEmoji() {
        val smile = "\uD83D\uDE00" // one character, two UTF-16 units
        val key = EncryptedDocumentPackage.prepareKey(password.toCharArray())
        fun <T> roundTrip(write: (File) -> Unit, check: (EncryptedDocumentPackage.Restored) -> T): T {
            val temp = File(context.cacheDir, "emoji_${System.nanoTime()}.scanpro").also(write)
            val restored = EncryptedDocumentPackage.readAny(temp, File(context.cacheDir, "restore_emoji"), password.toCharArray())
            return check(restored).also { restored.tempDir.deleteRecursively() }
        }
        val folders = roundTrip({ EncryptedDocumentPackage.writeLibraryState(listOf("x".repeat(79) + smile + "y"), key, it) }) {
            (it as EncryptedDocumentPackage.RestoredLibraryState).listedFolders
        }
        assertEquals(listOf("x".repeat(79)), folders)
        val entry = EncryptedDocumentPackage.BackupIndexEntry("x".repeat(499) + smile + "y", createdAt = 1L, pages = 1)
        val index = roundTrip({ EncryptedDocumentPackage.writeBackupIndex(EncryptedDocumentPackage.BackupIndex(1L, listOf(entry)), key, it) }) {
            (it as EncryptedDocumentPackage.RestoredBackupIndex).index
        }
        assertEquals("x".repeat(499), index.documents.single().title)
        assertEquals("x".repeat(199), EncryptedDocumentPackage.safeResultName("x".repeat(199) + smile + "y", 0))
    }
}
