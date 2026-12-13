package com.example.scanpro.data

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import android.net.Uri
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R188: steps that change the page set or order (append, undo) save into the document as it is now. */
class RepositoryStructureMergeTest : RepositoryTestBase() {
    private fun photo(name: String) = Uri.fromFile(File(context.cacheDir, name).apply { writeText("photo") })

    private fun savedNow(id: String) = runBlocking(Dispatchers.IO) { db.loadDocument(id)!! }

    @Test fun anAppendKeepsARenameAndAPageEditMadeWhileItWasReading() = runBlocking {
        val doc = newDocument(2, title = "Before")
        val gate = CompletableDeferred<Unit>().also { ocr.gate = it; ocr.started = CompletableDeferred() }
        val append = async(Dispatchers.IO) { repository.appendImages(doc.id, listOf(photo("r188a.jpg")), crops = listOf(CropQuad.DEFAULT)) }
        ocr.started.await()
        repository.rename(doc.id, "After")
        runBlocking(Dispatchers.IO) {
            val cur = db.loadDocument(doc.id)!!
            db.saveDocument(cur.copy(pages = cur.pages.map { if (it.position == 1) it.copy(filter = PageFilter.GRAY, ocrText = "corrected", ocrEdited = true, imageRevision = 1) else it }))
        }
        gate.complete(Unit)
        append.await()
        val after = load(doc.id)!!
        assertEquals("After", after.title)
        assertEquals(3, after.pages.size)
        assertEquals(PageFilter.GRAY, after.page(1).filter)
        assertEquals("corrected", after.page(1).ocrText)
    }

    @Test fun anAppendFailsRatherThanOverwriteAPageMovedMeanwhile() = runBlocking {
        val doc = newDocument(2)
        val gate = CompletableDeferred<Unit>().also { ocr.gate = it; ocr.started = CompletableDeferred() }
        val append = async(Dispatchers.IO) { runCatching { repository.appendImages(doc.id, listOf(photo("r188b.jpg")), crops = listOf(CropQuad.DEFAULT)) } }
        ocr.started.await()
        val swapped = runBlocking(Dispatchers.IO) {
            val cur = db.loadDocument(doc.id)!!
            cur.copy(pages = cur.pages.map { it.copy(position = 1 - it.position) }).also { db.saveDocument(it) }
        }
        gate.complete(Unit)
        assertTrue(append.await().isFailure)
        val after = load(doc.id)!!
        assertEquals(swapped.order(), after.order())
        assertEquals(2, after.pages.size)
        // The new page's files are not left behind.
        assertEquals(2, File(File(doc.pdfPath).parentFile, "rendered").listFiles().orEmpty().size)
    }

    @Test fun anUndoKeepsARenameAndAnotherPagesEditMadeWhileItWasDrawing() = runBlocking {
        val doc = newDocument(2, title = "Before")
        repository.applyFilter(doc.id, doc.page(0).id, PageFilter.BW)
        var fired = false
        renderFailure = {
            if (!fired) {
                fired = true
                val cur = db.loadDocument(doc.id)!!
                db.saveDocument(cur.copy(title = "Renamed", pages = cur.pages.map { if (it.position == 1) it.copy(filter = PageFilter.GRAY, imageRevision = 1) else it }))
            }
            null
        }
        assertTrue(repository.undo(doc.id))
        val after = load(doc.id)!!
        assertEquals("Renamed", after.title)
        assertEquals(PageFilter.ORIGINAL, after.page(0).filter)
        assertEquals(PageFilter.GRAY, after.page(1).filter)
        // The undone page's image was drawn again, so a slow read of the old one cannot commit.
        assertTrue(after.page(0).imageRevision > 1)
    }

    @Test fun anUndoOfAPageRedrawnMeanwhileFailsAndKeepsTheStepForLater() = runBlocking {
        val doc = newDocument(1)
        repository.applyFilter(doc.id, doc.page(0).id, PageFilter.BW)
        var fired = false
        renderFailure = {
            if (!fired) {
                fired = true
                val cur = db.loadDocument(doc.id)!!
                db.saveDocument(cur.copy(pages = cur.pages.map { it.copy(rotationDegrees = 90, imageRevision = it.imageRevision + 5) }))
            }
            null
        }
        val failed = runCatching { repository.undo(doc.id) }.isFailure
        assertTrue(failed)
        renderFailure = { null }
        val after = load(doc.id)!!.page(0)
        assertEquals(PageFilter.BW, after.filter)
        assertEquals(90, after.rotationDegrees)
        // The image was drawn again as saved now, not left as the failed undo drew it.
        assertEquals(PageFilter.BW, renders.last().filter)
        assertEquals(90, renders.last().rotation)
        // The undo step survives the failure and works once the page is quiet.
        assertTrue(repository.undo(doc.id))
        assertFalse(load(doc.id)!!.page(0).filter == PageFilter.BW)
    }
}
