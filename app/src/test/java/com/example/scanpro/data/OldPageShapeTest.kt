package com.example.scanpro.data

import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pages saved before tilted pages got their real proportions keep their shape, and with it the place of everything on them. */
class OldPageShapeTest : RepositoryTestBase() {
    private val outline = CropQuad(NormalizedPoint(0.2f, 0.2f), NormalizedPoint(0.8f, 0.2f), NormalizedPoint(0.9f, 0.9f), NormalizedPoint(0.1f, 0.9f))
    private val other = outline.copy(topLeft = NormalizedPoint(0.25f, 0.25f))
    private val redaction = PageAnnotation(type = AnnotationType.REDACT, x = 0.2f, y = 0.3f, width = 0.4f, height = 0.05f)
    private val eraser = PageAnnotation(
        type = AnnotationType.ERASE, x = 0.3f, y = 0.5f, width = 0.2f, height = 0.02f, brushSize = 0.03f,
        strokes = listOf(listOf(NormalizedPoint(0f, 0.5f), NormalizedPoint(1f, 0.5f)))
    )
    private val words = listOf(OcrWord("total", 0.2f, 0.6f, 0.3f, 0.63f))

    /** A one-page document as an earlier version saved it: its outline carries no word of a shape. */
    private fun oldDocument(vararg marks: PageAnnotation): ScanDocument {
        val doc = newDocument(1)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = doc.pages.map { it.copy(crop = outline.copy(asSeen = true), annotations = marks.toList(), ocrText = "total", ocrWords = words, ocrEdited = true) })) }
        return load(doc.id)!!
    }

    private fun page(id: String) = load(id)!!.pages.single()

    @Test
    fun `an outline saved without a shape is drawn as it was`() {
        val old = JsonCodec.decodeCrop("""{"tl":{"x":0.2,"y":0.2},"tr":{"x":0.8,"y":0.2},"br":{"x":0.9,"y":0.9},"bl":{"x":0.1,"y":0.9}}""")
        assertTrue(old.asSeen)
        assertEquals(old, JsonCodec.decodeCrop(JsonCodec.encodeCrop(old)))
        assertEquals(outline, JsonCodec.decodeCrop(JsonCodec.encodeCrop(outline)))
        assertEquals("a whole photo has no shape to keep", CropQuad.DEFAULT, JsonCodec.decodeCrop("""{"tl":{"x":0,"y":0},"tr":{"x":1,"y":0},"br":{"x":1,"y":1},"bl":{"x":0,"y":1}}"""))
    }

    @Test
    fun `another look leaves the shape, the marks and the word boxes`() = runBlocking {
        val doc = oldDocument(redaction, eraser)
        repository.applyFilter(doc.id, doc.pages[0].id, PageFilter.BW)
        assertTrue(renders.last().crop.asSeen)
        assertEquals(listOf(redaction, eraser), renders.last().annotations)
        assertEquals(words, page(doc.id).ocrWords)
        assertEquals("total", page(doc.id).ocrText)
    }

    @Test
    fun `a new outline gives the real shape, unless strokes depend on the old one, and undo goes back`() = runBlocking {
        val doc = oldDocument(redaction)
        repository.applyCrop(doc.id, doc.pages[0].id, outline)
        assertTrue("the same outline is no reason to change the shape", page(doc.id).crop.asSeen)
        repository.applyCrop(doc.id, doc.pages[0].id, other)
        assertFalse(renders.last().crop.asSeen)
        assertEquals(1, renders.last().annotations.size)
        assertTrue(repository.undo(doc.id))
        assertEquals("the old outline comes back with the old shape", outline.copy(asSeen = true), renders.last().crop)
        assertEquals(listOf(redaction), renders.last().annotations)

        val erased = oldDocument(redaction, eraser)
        repository.applyCrop(erased.id, erased.pages[0].id, other)
        assertTrue("an eraser stroke must stay as thick as it was", page(erased.id).crop.asSeen)
    }
}
