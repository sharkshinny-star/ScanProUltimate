package com.example.scanpro.data

import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Search against the real Room database, including the FTS4 `snippet()` query behind result snippets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocumentSearchSnippetTest {
    private val db = DocumentDatabase(ApplicationProvider.getApplicationContext())

    /** Room refuses the main thread, which is the test's thread under Robolectric. */
    private fun <T> io(block: () -> T): T {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            return executor.submit(java.util.concurrent.Callable(block)).get()
        } finally {
            executor.shutdown()
        }
    }

    private fun search(query: String) = io { db.search(query) }

    private fun save(id: String, title: String, text: String, updatedAt: Long = 1L) = io { db.saveDocument(
        ScanDocument(
            id = id, title = title, createdAt = 1L, updatedAt = updatedAt, pdfPath = "", sizeBytes = 0L,
            pages = listOf(ScanPage(id = "$id-p0", documentId = id, position = 0, sourcePath = "", imagePath = "", ocrText = text))
        )
    ) }

    @Test
    fun `a word found only in the page text comes with that text, the word marked`() {
        save("a", "Invoice 4471", "ACME SUPPLIES LTD\nBill to: Northwind Studio\nTotal due: 189.50")
        val hit = search("northwind").single()
        assertEquals("a", hit.id)
        assertNotNull(hit.matchSnippet)
        val snippet = hit.matchSnippet!!
        assertTrue(snippet, snippet.contains("${SNIPPET_MATCH_START}Northwind$SNIPPET_MATCH_END"))
        // Line breaks from OCR are folded into spaces, so the snippet reads as one line.
        assertTrue(snippet, '\n' !in snippet)
    }

    @Test
    fun `a word found in the page text names the page it is on, and a title match names none`() {
        io { db.saveDocument(
            ScanDocument(
                id = "c", title = "Tenancy", createdAt = 1L, updatedAt = 1L, pdfPath = "", sizeBytes = 0L,
                pages = listOf(
                    ScanPage(id = "c-p0", documentId = "c", position = 0, sourcePath = "", imagePath = "", ocrText = "Cover sheet"),
                    ScanPage(id = "c-p1", documentId = "c", position = 1, sourcePath = "", imagePath = "", ocrText = "Schedule of rent"),
                    ScanPage(id = "c-p2", documentId = "c", position = 2, sourcePath = "", imagePath = "", ocrText = "Deposit held by Kestrel Lettings")
                )
            )
        ) }
        val inside = search("kestrel").single()
        assertEquals(3, inside.matchPage)
        assertTrue(inside.matchSnippet!!.contains("${SNIPPET_MATCH_START}Kestrel$SNIPPET_MATCH_END"))
        val byName = search("tenancy").single()
        assertNull(byName.matchSnippet)
        assertNull(byName.matchPage)
    }

    /** F887: the snippets come together for all documents, whatever word each was found by, from the first page with the word. */
    @Test
    fun `every document found by its text quotes its own first page with the word`() {
        fun page(document: String, at: Int, text: String) =
            ScanPage(id = "$document-p$at", documentId = document, position = at, sourcePath = "", imagePath = "", ocrText = text)
        io {
            repeat(12) { i ->
                // The page with the word is read into the index after a later one that has it too (re-ordered pages).
                val pages = listOf(page("d$i", 2, "Kestrel copy $i"), page("d$i", 1, "Paid to Kestrel Lettings number $i"), page("d$i", 0, "Cover"))
                db.saveDocument(ScanDocument(id = "d$i", title = if (i % 3 == 0) "Rent $i" else "Paper $i", createdAt = 1L, updatedAt = i.toLong(), pdfPath = "", sizeBytes = 0L, pages = pages))
            }
        }
        val hits = search("kestrel")
        assertEquals((11 downTo 0).map { "d$it" }, hits.map { it.id })
        for (hit in hits) {
            assertEquals(hit.id, 2, hit.matchPage)
            assertEquals("Paid to ${SNIPPET_MATCH_START}Kestrel$SNIPPET_MATCH_END Lettings number ${hit.id.drop(1)}", hit.matchSnippet)
        }
        // Found by another word: the quote is that word's.
        val both = search("lettings rent")
        assertEquals(listOf("d9", "d6", "d3", "d0"), both.map { it.id })
        assertTrue(both.all { "${SNIPPET_MATCH_START}Lettings$SNIPPET_MATCH_END" in it.matchSnippet!! })
    }

    @Test
    fun `a title match needs no snippet`() {
        save("a", "Invoice 4471", "Bill to: Northwind Studio")
        assertNull(search("invoice").single().matchSnippet)
    }

    @Test
    fun `a prefix matches and every word must be found`() {
        save("a", "Lease agreement", "Tenant: Priya Raman, flat 3B")
        save("b", "Receipt", "Blue Bottle coffee", updatedAt = 2L)
        val hit = search("lease pri").single()
        assertEquals("a", hit.id)
        assertTrue(hit.matchSnippet!!.contains("${SNIPPET_MATCH_START}Priya$SNIPPET_MATCH_END"))
        assertTrue(search("lease coffee").isEmpty())
    }

    @Test
    fun `words in other scripts are found whatever their capitals`() {
        // F293: SQLite's LOWER, LIKE and the default FTS tokenizer folded ASCII only.
        save("a", "Österreich Reise", "Kein Text")
        save("b", "Contract", "ДОГОВОР аренды квартиры", updatedAt = 2L)
        assertEquals("a", search("österreich").single().id)
        assertEquals("b", search("договор").single().id)
    }

    private val formText = "कृपया दस्तावेज़ जमा करने के लिए नीचे दिए गए पते पर आएं"

    @Test
    fun `a Hindi word finds only documents that have it, marked whole`() {
        // FTS4 splits Hindi words at the vowel signs, so the form's loose द and ल used to match as well.
        save("a", "Tax", "नई दिल्ली नगर निगम 110002")
        save("b", "Form", formText, updatedAt = 2L)
        val hit = search("दिल्ली").single()
        assertEquals("a", hit.id)
        assertEquals("नई ${SNIPPET_MATCH_START}दिल्ली$SNIPPET_MATCH_END नगर निगम 110002", hit.matchSnippet)
        assertEquals(1, hit.matchPage)
        // The start of the word is enough, and an invisible joiner in the typed word makes no difference.
        assertEquals("a", search("दिल").single().id)
        assertEquals("a", search("दिल्\u200Dली").single().id)
        assertTrue(search("किराया").isEmpty())
        assertEquals("a", search("दिल्ली-110002").single().id)
        // Together with a word of the title.
        assertEquals("a", search("tax दिल्ली").single().id)
        assertTrue(search("form दिल्ली").isEmpty())
    }

    @Test
    fun `a Hindi word names the page that has it, not one with its loose letters`() {
        io { db.saveDocument(
            ScanDocument(
                id = "c", title = "Letters", createdAt = 1L, updatedAt = 1L, pdfPath = "", sizeBytes = 0L,
                pages = listOf(formText, "Cover sheet", "$formText $formText\nनई दिल्ली $formText").mapIndexed { i, text ->
                    ScanPage(id = "c-p$i", documentId = "c", position = i, sourcePath = "", imagePath = "", ocrText = text)
                }
            )
        ) }
        val hit = search("दिल्ली").single()
        assertEquals(3, hit.matchPage)
        assertEquals(
            "…गए पते पर आएं नई ${SNIPPET_MATCH_START}दिल्ली$SNIPPET_MATCH_END कृपया दस्तावेज़ जमा करने के लिए…",
            hit.matchSnippet,
        )
    }

    @Test
    fun `a Hindi word without vowel signs does not match inside another word`() {
        save("a", "Form", "विकल्प चुनें")
        assertTrue(search("कल").isEmpty())
        save("b", "Note", "बैठक कल होगी", updatedAt = 2L)
        assertEquals("b", search("कल").single().id)
    }

    // A letter with a nukta (the dot below) has two spellings: one character, or the letter and the dot. Both are written
    // as escapes here, so that no editor turns one into the other.

    @Test
    fun `a Hindi word with a nukta letter is found in either spelling`() {
        save("one", "First", "\u0938\u095C\u0915 मार्ग")
        save("two", "Second", "\u0938\u0921\u093C\u0915 मार्ग", updatedAt = 2L)
        // The snippet shows the spelling the check compares, the same for both.
        val marked = "${SNIPPET_MATCH_START}\u0938\u0921\u093C\u0915$SNIPPET_MATCH_END मार्ग"
        for (typed in listOf("\u0938\u095C\u0915", "\u0938\u0921\u093C\u0915", "\u0938\u095C", "\u0938\u0921\u093C")) {
            val hits = search(typed)
            assertEquals(typed, listOf("two", "one"), hits.map { it.id })
            if (typed.endsWith("\u0915")) hits.forEach { assertEquals(marked, it.matchSnippet) }
        }
        // Without the dot it is another letter.
        assertTrue(search("\u0938\u0921\u0915").isEmpty())
    }

    @Test
    fun `a nukta letter that composes is found in either spelling`() {
        // Unlike the others, U+0931 is what normalising makes of the letter and the dot.
        save("one", "First", "\u0915\u0931\u0915")
        save("two", "Second", "\u0915\u0930\u093C\u0915", updatedAt = 2L)
        for (typed in listOf("\u0915\u0931\u0915", "\u0915\u0930\u093C\u0915"))
            assertEquals(typed, listOf("two", "one"), search(typed).map { it.id })
    }

    @Test
    fun `a Bengali word with a nukta letter is found in either spelling`() {
        save("one", "First", "\u09B8\u09AE\u09DF")
        save("two", "Second", "\u09B8\u09AE\u09AF\u09BC", updatedAt = 2L)
        for (typed in listOf("\u09B8\u09AE\u09DF", "\u09B8\u09AE\u09AF\u09BC"))
            assertEquals(typed, listOf("two", "one"), search(typed).map { it.id })
    }

    @Test
    fun `a title with a nukta letter is found in either spelling`() {
        save("one", "\u0938\u095C\u0915", "")
        save("two", "\u0938\u0921\u093C\u0915", "", updatedAt = 2L)
        for (typed in listOf("\u0938\u095C\u0915", "\u0938\u0921\u093C\u0915"))
            assertEquals(typed, listOf("two", "one"), search(typed).map { it.id })
    }

    @Test
    fun `a symbol or a single letter in the query does not lose the page that has the words`() {
        save("a", "Bill 12", "Smith & Sons A/C No 1234 Vitamin C tablets")
        save("b", "Bill 13", "vitamin tablets and milk, plan a and option c 1234", updatedAt = 2L)
        // Its "&" is found by name, which must not make the symbol a condition for the others.
        save("t", "Tom & Jerry", "Cartoon", updatedAt = 3L)
        assertEquals("a", search("smith & sons").single().id)
        val hit = search("a/c 1234").single()
        assertEquals("a", hit.id)
        assertEquals(1, hit.matchPage)
        assertTrue(hit.matchSnippet, hit.matchSnippet!!.contains("${SNIPPET_MATCH_START}A$SNIPPET_MATCH_END"))
        // Nothing but symbols still looks for them in the names.
        assertEquals("t", search("&").single().id)
    }

    @Test
    fun `a single letter is found as a word of its own, not as the start of one`() {
        save("a", "Bill 12", "Vitamin C tablets")
        save("b", "Bill 13", "vitamin tablets and milk, cold", updatedAt = 2L)
        assertEquals("a", search("vitamin c").single().id)
        save("h", "Form", "खंड क देखें", updatedAt = 3L)
        save("i", "Note", "कल का काम", updatedAt = 4L)
        val hit = search("क").single()
        assertEquals("h", hit.id)
        assertEquals("खंड ${SNIPPET_MATCH_START}क$SNIPPET_MATCH_END देखें", hit.matchSnippet)
    }
}
