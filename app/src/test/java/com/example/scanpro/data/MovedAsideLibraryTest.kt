package com.example.scanpro.data

import com.example.scanpro.model.ScanDocument
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Offering a library that an older build set aside back to the newer build that can read it. */
class MovedAsideLibraryTest : RepositoryTestBase() {
    private val mainName = "scanpro-room.db"

    private fun file(name: String) = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }

    /** Writes [documents] into their own library file and moves it aside, as an older build does on a downgrade. */
    private fun moveAside(version: Int, vararg documents: ScanDocument) {
        val source = DocumentDatabase(context, "aside-source.db")
        runBlocking(Dispatchers.IO) {
            documents.forEach { source.saveDocument(it) }
            source.close()
        }
        renameDatabaseFiles(context, "aside-source.db", "$mainName.newer-v$version")
    }

    private fun forgetInCurrentLibrary(id: String) = runBlocking(Dispatchers.IO) { db.deleteDocument(id) }

    @Test fun onlyReadableMainFilesAreOfferedNewestFirst() {
        for (name in listOf("$mainName.newer-v2", "$mainName.newer-v3", "$mainName.newer-v4", "$mainName.newer-v3-wal", "$mainName.newer-vx")) {
            file(name).writeBytes(ByteArray(4))
        }
        val found = findMovedAsideLibraries(context, mainName, currentVersion = 3)
        assertEquals(listOf(3, 2), found.map { it.version })
        assertEquals(listOf("$mainName.newer-v3", "$mainName.newer-v2"), found.map { it.fileName })
    }

    @Test fun nothingIsOfferedWhenNothingWasMovedAside() = runBlocking {
        assertNull(repository.movedAsideLibrary())
    }

    @Test fun restoreBringsBackDocumentsTheLibraryDoesNotHave() = runBlocking {
        val lost = newDocument(2, title = "Lost")
        moveAside(3, lost)
        forgetInCurrentLibrary(lost.id)
        assertNull(load(lost.id))

        val offered = repository.movedAsideLibrary()
        assertNotNull(offered)
        assertEquals(1, repository.restoreMovedAsideLibrary(offered!!))

        val back = load(lost.id)!!
        assertEquals("Lost", back.title)
        assertEquals(lost.order(), back.order())
        // The restored file is renamed, not deleted, and no longer offered.
        assertNull(repository.movedAsideLibrary())
        assertTrue(file(mainName).parentFile!!.list().orEmpty().any { it.startsWith("$mainName.restored-v3") })
    }

    @Test fun anUneditedRecoveredCopyIsReplacedByTheMovedAsideRecord() = runBlocking {
        val made = newDocument(2, title = "Real title")
        // Rendered pictures named as the app writes them, which is what Library Recovery looks for.
        val lost = made.copy(pages = made.pages.map { page ->
            val named = File(File(page.imagePath).parentFile, "page_${page.position.toString().padStart(3, '0')}_${page.id}.jpg")
            File(page.imagePath).renameTo(named)
            page.copy(imagePath = named.absolutePath)
        })
        moveAside(5, lost)
        forgetInCurrentLibrary(lost.id)
        // Library Recovery rebuilds it from its files: a date for a title, no text.
        assertEquals(1, repository.recoverOrphanedDocuments())
        val recovered = load(lost.id)!!
        assertEquals(recovered.createdAt, recovered.updatedAt)
        val recoveryCopies = recovered.pages.map { File(it.sourcePath) }
        assertTrue(recoveryCopies.all { it.name.startsWith("recovered_") && it.isFile })

        assertEquals(1, repository.restoreMovedAsideLibrary(repository.movedAsideLibrary()!!))
        assertEquals("Real title", load(lost.id)!!.title)
        // The recovery's copies are no longer referenced by any record, so they are gone.
        assertTrue(recoveryCopies.none { it.exists() })
    }

    /** F888: filing and tagging leave the times alike, so the folder and the tags themselves keep a copy that was put in order. */
    @Test fun aRecoveredCopyThatWasFiledOrTaggedIsLeftAsItIs() = runBlocking {
        fun recovered(title: String): ScanDocument {
            val made = newDocument(1, title = title)
            return made.copy(pages = made.pages.map { page ->
                val copy = File(File(page.sourcePath).parentFile, "recovered_${page.id}.jpg")
                File(page.sourcePath).renameTo(copy)
                page.copy(sourcePath = copy.absolutePath)
            }).also { runBlocking(Dispatchers.IO) { db.saveDocument(it) } }
        }
        val filed = recovered("Filed")
        val tagged = recovered("Tagged")
        val untouched = recovered("Untouched")
        moveAside(5, filed.copy(title = "Old 1"), tagged.copy(title = "Old 2"), untouched.copy(title = "Old 3"))
        repository.setFolder(filed.id, "Bills")
        repository.setTags(tagged.id, "tax")

        assertEquals(1, repository.restoreMovedAsideLibrary(repository.movedAsideLibrary()!!))
        assertEquals("Filed", load(filed.id)!!.title)
        assertEquals("Bills", load(filed.id)!!.folderName)
        assertEquals("Tagged", load(tagged.id)!!.title)
        assertEquals("Old 3", load(untouched.id)!!.title)
    }

    /** Binning a recovered copy leaves its times alike, so the bin itself must keep it from coming back as an active document. */
    @Test fun aRecoveredCopyInTheBinStaysThere() = runBlocking {
        val made = newDocument(1, title = "Recovered")
        val recovered = made.copy(pages = made.pages.map { page ->
            val copy = File(File(page.sourcePath).parentFile, "recovered_${page.id}.jpg")
            File(page.sourcePath).renameTo(copy)
            page.copy(sourcePath = copy.absolutePath)
        })
        withContext(Dispatchers.IO) { db.saveDocument(recovered) }
        moveAside(5, made.copy(title = "Real title"))
        repository.moveToTrash(made.id)

        assertEquals(0, repository.restoreMovedAsideLibrary(repository.movedAsideLibrary()!!))
        assertTrue(load(made.id)!!.isTrashed)
        assertTrue(File(recovered.pages.single().sourcePath).isFile)
    }

    @Test fun restoreNeverOverwritesOrDuplicatesAnExistingDocument() = runBlocking {
        val current = newDocument(1, title = "Current title")
        moveAside(3, current.copy(title = "Old title"))

        assertEquals(0, repository.restoreMovedAsideLibrary(repository.movedAsideLibrary()!!))
        assertEquals("Current title", load(current.id)!!.title)
    }

    @Test fun aDocumentWhoseFilesAreGoneIsSkipped() = runBlocking {
        val gone = newDocument(1, title = "Gone")
        moveAside(3, gone)
        forgetInCurrentLibrary(gone.id)
        File(gone.pdfPath).parentFile!!.deleteRecursively()

        assertEquals(0, repository.restoreMovedAsideLibrary(repository.movedAsideLibrary()!!))
        assertNull(load(gone.id))
    }

    @Test fun decliningKeepsTheFilesButStopsTheOffer() = runBlocking {
        file("$mainName.newer-v3").writeBytes(ByteArray(8))
        file("$mainName.newer-v3-wal").writeBytes(ByteArray(2))
        repository.declineMovedAsideLibrary(repository.movedAsideLibrary()!!)

        assertNull(repository.movedAsideLibrary())
        val names = file(mainName).parentFile!!.list().orEmpty()
        assertTrue(names.any { it.startsWith("$mainName.declined-v3-") && !it.endsWith("-wal") })
        assertTrue(names.any { it.startsWith("$mainName.declined-v3-") && it.endsWith("-wal") })
        assertFalse(names.any { it.startsWith("$mainName.newer-v3") })
    }

    @Test fun notNowHidesTheOfferForTheRestOfTheSessionOnly() = runBlocking {
        file("$mainName.newer-v3").writeBytes(ByteArray(8))
        assertNotNull(repository.movedAsideLibrary())
        repository.deferMovedAsideLibrary()
        assertNull(repository.movedAsideLibrary())
        assertTrue(file("$mainName.newer-v3").exists())
    }
}
