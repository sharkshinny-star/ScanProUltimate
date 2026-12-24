package com.example.scanpro.data

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric

/** [FakeTreeProvider] with folders in it, which it lists the way the phone's own storage does. */
class NestedTreeProvider : FakeTreeProvider() {
    val parents = mutableMapOf<String, String>()
    val folderIds = mutableSetOf<String>()
    var unreadable: String? = null

    @Suppress("DEPRECATION")
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val answer = super.call(method, arg, extras)
        if (method == "android:createDocument") answer?.getParcelable<Uri>("uri")?.lastPathSegment?.let { id ->
            parents[id] = extras!!.getParcelable<Uri>("uri")!!.lastPathSegment!!
            if (extras.getString("mime_type") == Document.MIME_TYPE_DIR) folderIds += id
        }
        return answer
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val parent = DocumentsContract.getDocumentId(uri)
        if (files[parent] != null && files[parent] == unreadable) throw SecurityException("cannot read $unreadable")
        val cursor = MatrixCursor(projection!!)
        files.filterKeys { parents[it] == parent }.forEach { (id, name) ->
            cursor.addRow(projection.map { column ->
                when (column) {
                    Document.COLUMN_DOCUMENT_ID -> id
                    Document.COLUMN_DISPLAY_NAME -> name
                    Document.COLUMN_SIZE -> File(dir, id).length()
                    Document.COLUMN_MIME_TYPE -> if (id in folderIds) Document.MIME_TYPE_DIR else "application/octet-stream"
                    else -> null
                }
            })
        }
        return cursor
    }
}

/** The folder chosen for automatic backup holds dated folders, one per run: picking it for a restore finds the newest run. */
class AutomaticBackupFolderRestoreTest : RepositoryTestBase() {
    private val password = "correct horse"
    private lateinit var folder: NestedTreeProvider
    private val tree: Uri = DocumentsContract.buildTreeDocumentUri(FakeTreeProvider.AUTHORITY, "root")

    @Before fun setUpFolder() {
        folder = Robolectric.buildContentProvider(NestedTreeProvider::class.java).create(FakeTreeProvider.AUTHORITY).get()
        folder.dir = File(context.cacheDir, "picked-folder").apply { deleteRecursively(); mkdirs() }
    }

    /** Backs the library up into [subfolder], or the picked folder itself, with the files dated [day]. */
    private fun backUp(subfolder: String?, day: String, summary: Boolean = true) = runBlocking(Dispatchers.IO) {
        val before = folder.files.keys.toSet()
        repository.backupAll(tree, password, subfolder = subfolder)
        for (id in folder.files.keys - before - folder.folderIds) {
            val name = folder.files.getValue(id)
            if (!summary && name.startsWith(BACKUP_INDEX_PREFIX)) folder.files.remove(id)
            else folder.files[id] = name.replace(Regex("_\\d{4}-\\d{2}-\\d{2}"), "_$day")
        }
    }

    private fun preview() = runBlocking { repository.previewBackupFolder(repository.listBackupFolder(tree), password) }

    private fun twoAutomaticRuns() {
        newDocument(1, title = "Alpha")
        backUp("ScanAnyTime backup 2026-12-10", "2026-12-10")
        newDocument(1, title = "Beta")
        backUp("ScanAnyTime backup 2026-12-17", "2026-12-17")
    }

    @Test fun theNewestRunInsideThePickedFolderIsFoundAndRestored() = runBlocking {
        twoAutomaticRuns()
        val preview = preview()
        assertTrue(preview.hasSummary)
        assertEquals(2, preview.documents)
        assertEquals(2, preview.files.size)
        runBlocking(Dispatchers.IO) { db.loadSummaries().forEach { db.deleteDocument(it.id) } }
        assertEquals(2, repository.restoreBackupFolder(preview.files, password, DuplicateChoice.SKIP).restored)
    }

    private fun emptyLibrary() = runBlocking(Dispatchers.IO) { db.loadSummaries().forEach { db.deleteDocument(it.id) } }
    private fun titles() = runBlocking(Dispatchers.IO) { db.loadSummaries().map { it.title }.sorted() }
    private fun restore() = runBlocking { repository.restoreBackupFolder(preview().files, password, DuplicateChoice.SKIP) }

    @Test fun aNewerRunStoppedHalfWayIsRestoredTogetherWithTheWholeOneBeforeIt() {
        newDocument(1, title = "Alpha")
        backUp("ScanAnyTime backup 2026-12-10", "2026-12-10")
        newDocument(1, title = "Beta")
        backUp("ScanAnyTime backup 2026-12-17", "2026-12-17")
        emptyLibrary()
        newDocument(1, title = "Gamma")
        backUp("ScanAnyTime backup 2026-12-24", "2026-12-24", summary = false)
        val preview = preview()
        assertFalse("the older summary does not count the newer files", preview.hasSummary)
        assertTrue("no further back than the newest whole run", preview.files.none { "2026-12-10" in it.name })
        emptyLibrary()
        assertEquals(3, restore().restored)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), titles())
    }

    @Test fun aDocumentInBothTheNewerRunWithoutSummaryAndTheOlderOneComesBackOnce() {
        newDocument(1, title = "Alpha")
        backUp("ScanAnyTime backup 2026-12-17", "2026-12-17")
        newDocument(1, title = "Beta")
        backUp("ScanAnyTime backup 2026-12-24", "2026-12-24", summary = false)
        emptyLibrary()
        val outcome = restore()
        assertEquals(2, outcome.restored)
        assertEquals(0, outcome.failed)
        assertEquals(listOf("Alpha", "Beta"), titles())
    }

    @Test fun aRunWithoutSummaryIsUsedWhenItIsAllThereIs() {
        newDocument(1, title = "Alpha")
        backUp("ScanAnyTime backup 2026-12-24", "2026-12-24", summary = false)
        assertEquals(1, preview().files.size)
    }

    private val toolFiles get() = File(context.filesDir, "tool_results").apply { mkdirs() }

    /** A run with a document and a tool file, then the library is emptied and [subfolder]'s run holds tool files alone. */
    private fun documentsThenToolFilesAlone(subfolder: String?) {
        newDocument(1, title = "Alpha")
        File(toolFiles, "Old.pdf").writeText("old")
        backUp("ScanAnyTime backup 2026-12-10", "2026-12-10")
        emptyLibrary()
        File(toolFiles, "New.pdf").writeText("new")
        backUp(subfolder, "2026-12-17")
        toolFiles.deleteRecursively()
    }

    private fun assertDocumentAndToolFilesComeBack() {
        val outcome = restore()
        assertEquals(1, outcome.restored)
        assertEquals("a tool file in both runs is added once", 2, outcome.toolResults)
        assertEquals(0, outcome.failed)
        assertEquals(listOf("New.pdf", "Old.pdf"), toolFiles.list()!!.sorted())
        assertEquals(listOf("Alpha"), titles())
    }

    @Test fun aNewerRunOfToolFilesAloneIsRestoredWithTheDocumentsOfTheOlderOne() {
        documentsThenToolFilesAlone("ScanAnyTime backup 2026-12-17")
        assertDocumentAndToolFilesComeBack()
    }

    @Test fun toolFilesAloneInThePickedFolderItselfDoNotHideTheOlderRunEither() {
        documentsThenToolFilesAlone(null)
        assertDocumentAndToolFilesComeBack()
    }

    @Test fun aNewerRunThatCannotBeReadIsPassedOver() {
        twoAutomaticRuns()
        folder.unreadable = "ScanAnyTime backup 2026-12-17"
        assertEquals(1, preview().documents)
    }

    @Test fun backupFilesOfThePickedFolderItselfAreUsedWhenTheyAreAsNew() {
        twoAutomaticRuns()
        newDocument(1, title = "Gamma")
        backUp(null, "2026-12-17")
        assertEquals(3, preview().documents)
    }

    @Test fun aNewerAutomaticRunComesBeforeAnOlderBackupInThePickedFolderItself() {
        newDocument(1, title = "Gamma")
        backUp(null, "2026-12-01")
        twoAutomaticRuns()
        val preview = preview()
        assertEquals(3, preview.documents)
        assertTrue(preview.files.all { "2026-12-17" in it.name })
    }

    @Test fun aFolderTheAppDidNotMakeIsIgnored() = runBlocking {
        newDocument(1, title = "Alpha")
        backUp("My holiday", "2026-12-17")
        assertTrue(repository.listBackupFolder(tree).isEmpty())
    }
}
