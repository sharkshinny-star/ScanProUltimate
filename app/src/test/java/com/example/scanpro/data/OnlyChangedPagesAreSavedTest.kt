package com.example.scanpro.data

import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F887: an edit of one page writes that page. Saving used to take every page and its text out of the database and put them
 * all back, so a filter on one page of a long document wrote megabytes.
 */
class OnlyChangedPagesAreSavedTest : RepositoryTestBase() {
    private val words = listOf("alpha", "beta", "gamma", "delta")

    /** Four pages, each with its own word, and another document saved after it: a row written again gets a later number. */
    private fun document(): ScanDocument {
        val doc = newDocument(4).let { it.copy(pages = it.pages.map { p -> p.copy(ocrText = words[p.position]) }) }
        io { db.saveDocument(doc) }
        newDocument(1)
        return doc
    }

    private fun <T> io(block: () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun numbers(sql: String): Map<String, Long> = io {
        db.openHelperForTest().readableDatabase.query(sql).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) } }
    }
    private fun rows(id: String) = numbers("SELECT id, rowid FROM pages WHERE document_id = '$id'")
    private fun entries(id: String) = numbers("SELECT page_id, docid FROM page_fts WHERE document_id = '$id'")
    private fun found(word: String): List<String> = io { db.search(word) }.map { it.id }

    @Test fun anEditOfOnePageLeavesTheOthersWhereTheyAre() = runBlocking {
        val doc = document()
        val edited = doc.page(2).id
        val rows = rows(doc.id)
        val entries = entries(doc.id)
        repository.applyFilter(doc.id, edited, PageFilter.GRAY)

        assertEquals(rows - edited, rows(doc.id) - edited)
        assertEquals(entries - edited, entries(doc.id) - edited)
        assertNotEquals("the edited page is written", rows[edited], rows(doc.id)[edited])
        val after = load(doc.id)!!
        assertEquals(doc.order(), after.order())
        assertEquals(PageFilter.GRAY, after.page(2).filter)
        assertEquals("the text read again is found, the text before it is not", listOf(doc.id), found("fresh"))
        assertEquals(emptyList<String>(), found("gamma"))
        assertEquals(listOf(doc.id), found("delta"))
    }

    @Test fun aNewTitleComesWithNoPageAtAll() = runBlocking {
        val doc = document()
        val rows = rows(doc.id)
        io { db.saveDocument(load(doc.id)!!.copy(title = "Renamed")) }
        assertEquals("Renamed", load(doc.id)!!.title)
        assertEquals(rows, rows(doc.id))
    }

    /** Two pages that change places each want the place the other still has. */
    @Test fun pagesChangePlacesComeAndGo() = runBlocking {
        val doc = document()
        val before = doc.order()
        val rows = rows(doc.id)
        repository.movePage(doc.id, before[0], 1)
        assertEquals(listOf(before[1], before[0], before[2], before[3]), load(doc.id)!!.order())
        assertEquals("the two that stayed are not written", rows - before.take(2).toSet(), rows(doc.id) - before.take(2).toSet())
        assertEquals("nor is any text", listOf(doc.id), found("alpha"))

        repository.deletePage(doc.id, before[3])
        assertEquals(listOf(before[1], before[0], before[2]), load(doc.id)!!.order())
        assertEquals(before.take(3).toSet(), entries(doc.id).keys)
        assertEquals(emptyList<String>(), found("delta"))

        repository.duplicatePage(doc.id, before[2])
        val after = load(doc.id)!!
        assertEquals(4, after.pages.size)
        assertEquals(listOf(0, 1, 2, 3), after.pages.map { it.position }.sorted())
        assertEquals(after.pages.map { it.id }.toSet(), entries(doc.id).keys)
    }

    /** Whatever the caller believes is stored: a document that is gone is written with all its pages. */
    @Test fun aDocumentThatIsNotThereIsWrittenWhole() {
        val doc = document()
        io { db.deleteDocument(doc.id) }
        io { db.saveDocument(doc, stored = doc.pages) }
        assertEquals(doc.order(), load(doc.id)!!.order())
        assertEquals(listOf(doc.id), found("beta"))
    }

    @Test fun aPageMissingFromTheTextIndexIsPutBackWithTheNextSave() {
        val doc = document()
        val lost = doc.page(1).id
        io { db.openHelperForTest().writableDatabase.execSQL("DELETE FROM page_fts WHERE page_id = '$lost'") }
        assertEquals(emptyList<String>(), found("beta"))
        io { db.saveDocument(load(doc.id)!!.copy(title = "Again")) }
        assertEquals(listOf(doc.id), found("beta"))
        assertTrue(entries(doc.id).keys.containsAll(doc.order()))
    }
}
